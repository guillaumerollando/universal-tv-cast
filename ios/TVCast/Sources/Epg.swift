import Foundation
import Compression
import TVCastKit

/// Programme en cours et suivant d'une chaîne, d'après les guides (XMLTV) que déclarent les listes importées.
/// On ne télécharge que le guide du pays de la chaîne (quelques Mo), une fois toutes les 12 h, et on n'en garde
/// qu'un résumé : les programmes d'hier soir à demain, titre et horaires (Caches/epg). Port de `data/Epg.kt` d'Android.
actor Epg {
    static let shared = Epg()

    struct Prog: Hashable, Sendable {
        let title: String
        /// Début et fin, en secondes depuis 1970.
        let start: TimeInterval
        let stop: TimeInterval
        var startDate: Date { Date(timeIntervalSince1970: start) }
    }

    typealias Index = [String: [Prog]]

    private struct Loaded { let at: Date; let idx: Index }

    /// Guides gardés en mémoire : les 4 derniers servis (un guide complet pèse lourd), et pas plus longtemps que leur
    /// fraîcheur (12 h).
    private var mem: [String: Loaded] = [:]
    private var memOrder: [String] = []
    private var inflight: [String: Task<Index?, Never>] = [:]
    /// Guides injoignables : on ne réessaie qu'au bout d'une heure.
    private var failed: [String: Date] = [:]
    private static let fresh: TimeInterval = 12 * 3600
    private static let hour: TimeInterval = 3600

    private let dir: URL = {
        let d = FileManager.default.urls(for: .cachesDirectory, in: .userDomainMask)[0].appendingPathComponent("epg", isDirectory: true)
        try? FileManager.default.createDirectory(at: d, withIntermediateDirectories: true)
        return d
    }()

    nonisolated static func key(_ s: String) -> String { Iptv.key(s) }

    private static let skip = ["all_sources", "dummy"]

    /// Guide découpé par pays (« …_FR1.xml.gz ») : le pays qu'il couvre.
    private static func countryOf(_ file: String) -> String? {
        guard let r = file.range(of: #"_([a-z]{2})\d*\.xml"#, options: [.regularExpression, .caseInsensitive]) else { return nil }
        return String(file[r].dropFirst().prefix(2)).lowercased()
    }

    /// (en ce moment, ensuite) pour cette chaîne ; nil si aucun guide ne la connaît. Cherchée par son identifiant de
    /// guide, sinon par son nom.
    func nowNext(_ name: String, country: String?, tvgId: String? = nil) async -> (Prog, Prog?)? {
        let now = Date().timeIntervalSince1970
        guard let progs = await programmes(name, country, tvgId, ok: { Epg.pick($0, now) != nil }) else { return nil }
        return Epg.pick(progs, now)
    }

    /// Grille de la chaîne, d'hier soir à demain, sans les longs blocs « soirée » ; nil si aucun guide ne la connaît.
    func schedule(_ name: String, country: String?, tvgId: String? = nil) async -> [Prog]? {
        let now = Date().timeIntervalSince1970
        guard let progs = await programmes(name, country, tvgId, ok: { Epg.pick($0, now) != nil }) else { return nil }
        return Epg.withoutBlocks(progs)
    }

    /// Programmes de la chaîne dans le premier guide qui la connaît (et qui satisfait [ok]).
    private func programmes(_ name: String, _ country: String?, _ tvgId: String?, ok: ([Prog]) -> Bool) async -> [Prog]? {
        let cc = country.map { $0.lowercased() }.flatMap { $0.count == 2 ? $0 : nil }
        var guides = await IptvStore.shared.guideUrls().filter { g in
            let f = (g.url.split(separator: "/").last.map(String.init) ?? "").split(separator: "?").first.map { $0.lowercased() } ?? ""
            if Epg.skip.contains(where: { f.contains($0) }) { return false }
            // Collection découpée par pays : seulement le guide de ce pays. Sinon (guide unique) : toujours.
            return !g.byCountry || Epg.countryOf(f) == cc
        }.map(\.url)
        // Aucun guide déclaré ne connaît peut-être la chaîne : en dernier recours, le guide gratuit du pays.
        if let cc { let fb = Epg.fallbackGuide(cc); if !guides.contains(fb) { guides.append(fb) } }
        if guides.isEmpty { return nil }
        let keys = [tvgId.map { "id:" + $0.lowercased() }, Epg.key(name).isEmpty ? nil : Epg.key(name)].compactMap { $0 }
        for g in guides {
            guard let idx = await load(g) else { continue }
            guard let progs = keys.lazy.compactMap({ idx[$0] }).first else { continue }
            if ok(progs) { return progs }
        }
        return nil
    }

    /// Retire les programmes qui en recouvrent entièrement au moins deux autres (un bloc « soirée » et son détail).
    nonisolated static func withoutBlocks(_ progs: [Prog]) -> [Prog] {
        let kept = progs.filter { p in
            progs.filter { o in o != p && o.start >= p.start && o.stop <= p.stop && (o.start != p.start || o.stop != p.stop) }.count < 2
        }
        var seen = Set<String>()
        return kept.filter { seen.insert("\($0.start)|\(key($0.title))").inserted }
    }

    /// En ce moment : le programme commencé le plus récemment. Ensuite : le premier qui commence après maintenant.
    nonisolated static func pick(_ progs: [Prog], _ now: TimeInterval) -> (Prog, Prog?)? {
        guard let cur = progs.filter({ now >= $0.start && now < $0.stop }).max(by: { $0.start < $1.start }) else { return nil }
        let next = progs.filter { $0.start > now && $0.start >= cur.start }.min { $0.start < $1.start }
        return (cur, next)
    }

    /// Guide gratuit d'un pays (celui que déclare la liste Free-TV, « …_FR1.xml.gz »).
    nonisolated static func fallbackGuide(_ cc: String) -> String {
        let code = cc == "gb" ? "UK" : cc.uppercased()
        return "https://epgshare01.online/epgshare01/epg_ripper_\(code)1.xml.gz"
    }

    // MARK: - Chargement

    private func load(_ url: String) async -> Index? {
        if let l = mem[url], Date().timeIntervalSince(l.at) < Epg.fresh { touch(url); return l.idx }
        if let f = failed[url], Date().timeIntervalSince(f) < 3600 { return nil }
        if let t = inflight[url] { return await t.value }
        let name = String(UInt32(bitPattern: Iptv.javaHash(url)), radix: 16)
        let cache = dir.appendingPathComponent("\(name).v4.tsv")
        let dir = self.dir
        let task = Task.detached(priority: .utility) { () -> (Index?, Date) in
            let fm = FileManager.default
            let mod = (try? fm.attributesOfItem(atPath: cache.path))?[.modificationDate] as? Date
            if let mod, Date().timeIntervalSince(mod) < Epg.fresh, let idx = Epg.readCache(cache) { return (idx, mod) }
            if let idx = await Epg.download(url, cache: cache, dir: dir) { return (idx, Date()) }
            return (fm.fileExists(atPath: cache.path) ? Epg.readCache(cache) : nil, mod ?? Date())
        }
        let wrapped = Task<Index?, Never> {
            let (idx, at) = await task.value
            if let idx { self.store(url, idx, at) }
            return idx
        }
        inflight[url] = wrapped
        let idx = await wrapped.value
        inflight[url] = nil
        if idx == nil { failed[url] = Date() }
        return idx
    }

    private func store(_ url: String, _ idx: Index, _ at: Date) {
        mem[url] = Loaded(at: at, idx: idx)
        touch(url)
        while memOrder.count > 4 { mem[memOrder.removeFirst()] = nil }
    }

    private func touch(_ url: String) {
        memOrder.removeAll { $0 == url }
        memOrder.append(url)
    }

    private nonisolated static func readCache(_ f: URL) -> Index? {
        guard let data = try? Data(contentsOf: f) else { return nil }
        var out: Index = [:]
        for line in String(decoding: data, as: UTF8.self).split(separator: "\n") {
            let p = line.split(separator: "\t", maxSplits: 3, omittingEmptySubsequences: false)
            guard p.count == 4, let a = Double(p[1]), let b = Double(p[2]) else { continue }
            out[String(p[0]), default: []].append(Prog(title: String(p[3]), start: a, stop: b))
        }
        return out
    }

    private nonisolated static func download(_ url: String, cache: URL, dir: URL) async -> Index? {
        guard let u = URL(string: url) else { return nil }
        var req = URLRequest(url: u, cachePolicy: .reloadIgnoringLocalCacheData, timeoutInterval: 60)
        req.setValue(Http.userAgent, forHTTPHeaderField: "User-Agent")
        guard let result = try? await URLSession.shared.download(for: req) else { return nil }
        let (tmp, resp) = result
        guard ((resp as? HTTPURLResponse)?.statusCode ?? 200) < 400 else { try? FileManager.default.removeItem(at: tmp); return nil }
        let fm = FileManager.default
        let raw = dir.appendingPathComponent("dl.tmp")
        let xml = dir.appendingPathComponent("dl.xml")
        try? fm.removeItem(at: raw)
        try? fm.removeItem(at: xml)
        guard (try? fm.moveItem(at: tmp, to: raw)) != nil else { return nil }
        defer { try? fm.removeItem(at: raw); try? fm.removeItem(at: xml) }
        // Compressé (« .xml.gz ») : décompressé dans un fichier, puis lu au fil de l'eau (des dizaines de Mo).
        let source: URL
        var magic = Data()
        if let head = try? FileHandle(forReadingFrom: raw) {
            magic = (try? head.read(upToCount: 2)) ?? Data()
            try? head.close()
        }
        if magic.count == 2 && magic[magic.startIndex] == 0x1f && magic[magic.startIndex + 1] == 0x8b {
            guard gunzip(raw, to: xml) else { return nil }
            source = xml
        } else {
            source = raw
        }
        guard let idx = parse(source) else { return nil }
        // Anciennes versions du cache : effacées.
        for f in (try? fm.contentsOfDirectory(at: dir, includingPropertiesForKeys: nil)) ?? []
        where f.pathExtension == "tsv" && !f.lastPathComponent.hasSuffix(".v4.tsv") {
            try? fm.removeItem(at: f)
        }
        var text = ""
        for (k, list) in idx {
            for p in list {
                let t = p.title.replacingOccurrences(of: "\t", with: " ").replacingOccurrences(of: "\n", with: " ")
                text += "\(k)\t\(p.start)\t\(p.stop)\t\(t)\n"
            }
        }
        try? text.write(to: cache, atomically: true, encoding: .utf8)
        return idx
    }

    /// Décompresse un fichier gzip (en-tête sauté, puis DEFLATE brut) dans [dst].
    private nonisolated static func gunzip(_ src: URL, to dst: URL) -> Bool {
        guard let data = try? Data(contentsOf: src, options: .mappedIfSafe), data.count > 18 else { return false }
        let bytes = [UInt8](data.prefix(10))
        guard bytes[0] == 0x1f, bytes[1] == 0x8b, bytes[2] == 8 else { return false }
        let flags = bytes[3]
        var pos = 10
        let all = data
        func byte(_ i: Int) -> UInt8 { all[all.startIndex + i] }
        if flags & 4 != 0 { guard pos + 2 <= all.count else { return false }; pos += 2 + Int(byte(pos)) + Int(byte(pos + 1)) << 8 }
        if flags & 8 != 0 { while pos < all.count && byte(pos) != 0 { pos += 1 }; pos += 1 }
        if flags & 16 != 0 { while pos < all.count && byte(pos) != 0 { pos += 1 }; pos += 1 }
        if flags & 2 != 0 { pos += 2 }
        guard pos < all.count - 8 else { return false }
        FileManager.default.createFile(atPath: dst.path, contents: nil)
        guard let out = try? FileHandle(forWritingTo: dst) else { return false }
        defer { try? out.close() }

        let stream = UnsafeMutablePointer<compression_stream>.allocate(capacity: 1)
        defer { stream.deallocate() }
        guard compression_stream_init(stream, COMPRESSION_STREAM_DECODE, COMPRESSION_ZLIB) == COMPRESSION_STATUS_OK else { return false }
        defer { compression_stream_destroy(stream) }
        let chunk = 256 * 1024
        let buffer = UnsafeMutablePointer<UInt8>.allocate(capacity: chunk)
        defer { buffer.deallocate() }
        let body = all.subdata(in: (all.startIndex + pos)..<(all.endIndex - 8))
        return body.withUnsafeBytes { (raw: UnsafeRawBufferPointer) -> Bool in
            guard let base = raw.bindMemory(to: UInt8.self).baseAddress else { return false }
            stream.pointee.src_ptr = base
            stream.pointee.src_size = raw.count
            while true {
                stream.pointee.dst_ptr = buffer
                stream.pointee.dst_size = chunk
                let status = compression_stream_process(stream, Int32(COMPRESSION_STREAM_FINALIZE.rawValue))
                let produced = chunk - stream.pointee.dst_size
                if produced > 0 { out.write(Data(bytes: buffer, count: produced)) }
                switch status {
                case COMPRESSION_STATUS_OK: continue
                case COMPRESSION_STATUS_END: return true
                default: return false
                }
            }
        }
    }

    // MARK: - Lecture du XMLTV

    /// Heure écrite dans un titre : « Le 6h info », « Journal 20h00 », « 13h15, le dimanche ».
    private static let hourInTitle = try? NSRegularExpression(pattern: #"(?<![\d/])([01]?\d|2[0-3]) ?[hH]([0-5]\d)?(?![a-zA-Z])"#)

    /// Écart (en heures entières) entre l'heure annoncée par le guide et celle écrite dans le titre ; nil si le titre
    /// n'en contient pas, ou si l'écart n'est pas proche d'un nombre d'heures entier.
    nonisolated static func hourGap(_ title: String, _ start: TimeInterval, _ zone: TimeZone) -> Int? {
        guard start > 0, let re = hourInTitle else { return nil }
        let ns = title as NSString
        guard let m = re.firstMatch(in: title, range: NSRange(location: 0, length: ns.length)) else { return nil }
        let h = Int(ns.substring(with: m.range(at: 1))) ?? 0
        let mm = m.range(at: 2).location == NSNotFound ? 0 : Int(ns.substring(with: m.range(at: 2))) ?? 0
        let want = h * 60 + mm
        var cal = Calendar(identifier: .gregorian)
        cal.timeZone = zone
        let c = cal.dateComponents([.hour, .minute], from: Date(timeIntervalSince1970: start))
        let got = (c.hour ?? 0) * 60 + (c.minute ?? 0)
        var d = got - want
        if d > 12 * 60 { d -= 24 * 60 }
        if d < -12 * 60 { d += 24 * 60 }
        let hh = Int((Double(d) / 60).rounded())
        return abs(d - hh * 60) <= 20 && abs(hh) <= 3 ? hh : nil
    }

    /// Décalage d'une source : l'écart le plus fréquent, s'il est net (au moins 8 titres, et 2 sur 3 d'accord) ; sinon 0.
    nonisolated static func sourceShift(_ gaps: [Int]) -> Int {
        guard gaps.count >= 8 else { return 0 }
        var counts: [Int: Int] = [:]
        for g in gaps { counts[g, default: 0] += 1 }
        guard let (h, n) = counts.max(by: { $0.value < $1.value }) else { return 0 }
        return h != 0 && n * 3 >= gaps.count * 2 ? h : 0
    }

    /// Lecture en flux ; seuls les programmes autour de maintenant. Les heures des titres sont lues à l'heure du
    /// téléphone (Android prend le fuseau du pays de la chaîne).
    private nonisolated static func parse(_ file: URL) -> Index? {
        guard let parser = XMLParser(contentsOf: file) else { return nil }
        let d = XmlTv(zone: .current)
        parser.delegate = d
        parser.shouldResolveExternalEntities = false
        _ = parser.parse()
        let out = d.finish()
        return out.isEmpty ? nil : out
    }

    /// Le lecteur XMLTV (SAX).
    private final class XmlTv: NSObject, XMLParserDelegate {
        let zone: TimeZone
        let from: TimeInterval
        let to: TimeInterval
        var names: [String: Set<String>] = [:]
        var progs: [String: [Prog]] = [:]
        var source: [String: String] = [:]
        var samples: [String: [Int]] = [:]
        var chan: String?
        var pChan: String?
        var pStart: TimeInterval = 0
        var pStop: TimeInterval = 0
        var title: String?
        var text = ""
        var collecting = false
        let fmt: DateFormatter = {
            let f = DateFormatter()
            f.locale = Locale(identifier: "en_US_POSIX")
            f.dateFormat = "yyyyMMddHHmmss Z"
            return f
        }()

        init(zone: TimeZone) {
            self.zone = zone
            let now = Date().timeIntervalSince1970
            from = now - 6 * Epg.hour
            to = now + 30 * Epg.hour
        }

        func time(_ s: String?) -> TimeInterval? {
            guard var s else { return nil }
            if s.count > 14 {
                let i = s.index(s.startIndex, offsetBy: 14)
                if s[i] != " " { s.insert(" ", at: i) }
            }
            return fmt.date(from: s)?.timeIntervalSince1970
        }

        func parser(_ parser: XMLParser, didStartElement name: String, namespaceURI: String?, qualifiedName: String?,
                    attributes a: [String: String] = [:]) {
            switch name {
            case "channel":
                chan = a["id"]
                if let id = chan { names[id, default: []].insert(Epg.key(Epg.beforeLastDot(id))) }
            case "display-name", "url":
                if chan != nil { text = ""; collecting = true }
            case "programme":
                pChan = a["channel"]
                pStart = time(a["start"]) ?? 0
                pStop = time(a["stop"]) ?? 0
                title = nil
            case "title":
                if pChan != nil && title == nil { text = ""; collecting = true }
            default: break
            }
        }

        func parser(_ parser: XMLParser, foundCharacters string: String) {
            if collecting { text += string }
        }

        func parser(_ parser: XMLParser, didEndElement name: String, namespaceURI: String?, qualifiedName: String?) {
            switch name {
            case "display-name":
                if let id = chan, collecting { names[id, default: []].insert(Epg.key(text)) }
            case "url":
                if let id = chan, collecting {
                    let t = text.trimmingCharacters(in: .whitespacesAndNewlines)
                    let afterScheme = t.range(of: "//").map { String(t[$0.upperBound...]) } ?? t
                    source[id] = afterScheme.split(separator: "/").first.map(String.init) ?? afterScheme
                }
            case "title":
                if pChan != nil && collecting && title == nil { title = text.trimmingCharacters(in: .whitespacesAndNewlines) }
            case "channel":
                chan = nil
            case "programme":
                if let c = pChan, let t = title {
                    if let g = Epg.hourGap(t, pStart, zone) { samples[c, default: []].append(g) }
                    // Fenêtre large (± 3 h de plus) : une source décalée est recalée après coup.
                    if pStop > from - 3 * Epg.hour && pStart < to + 3 * Epg.hour && pStop > pStart {
                        progs[c, default: []].append(Prog(title: t, start: pStart, stop: pStop))
                    }
                }
                pChan = nil
            default: break
            }
            collecting = false
        }

        func finish() -> Index {
            // Décalage de chaque source (un même guide en mélange plusieurs, et certaines se trompent d'une heure).
            var bySource: [String: [Int]] = [:]
            for (id, s) in samples { bySource[source[id] ?? "", default: []] += s }
            let shift = bySource.mapValues { Epg.sourceShift($0) }
            // Par nom de chaîne : la source qui a le plus de programmes l'emporte.
            var out: Index = [:]
            for (id, raw) in progs {
                let fix = TimeInterval(shift[source[id] ?? ""] ?? 0) * Epg.hour
                let sorted = raw.map { fix == 0 ? $0 : Prog(title: $0.title, start: $0.start - fix, stop: $0.stop - fix) }
                    .filter { $0.stop > from && $0.start < to }.sorted { $0.start < $1.start }
                if sorted.isEmpty { continue }
                var keys = names[id] ?? []
                keys.insert(Epg.key(Epg.beforeLastDot(id)))
                keys.insert("id:" + id.lowercased())
                for k in keys where !k.isEmpty {
                    if (out[k]?.count ?? 0) < sorted.count { out[k] = sorted }
                }
            }
            return out
        }
    }

    nonisolated static func beforeLastDot(_ s: String) -> String {
        s.lastIndex(of: ".").map { String(s[..<$0]) } ?? s
    }
}

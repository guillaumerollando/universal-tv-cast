import Foundation
import TVCastKit

/// Films et séries d'un abonnement IPTV « Xtream » (la plupart des fournisseurs), lus par son interface standard
/// (`player_api.php`), comme le font les lecteurs IPTV du Store. L'appli ne fournit aucun contenu : elle présente ce
/// que le fournisseur de l'utilisateur lui sert avec ses propres identifiants (ceux de la liste qu'il a importée).
/// Port de `data/Xtream.kt` d'Android, sans la partie « Films libres » (déjà dans FreeFilms.swift).
///
/// Les catalogues sont gros (des dizaines de milliers de films) : gardés 12 h en cache (Caches/xtream).
enum Xtream {
    /// Un compte : l'adresse du serveur et les identifiants pris dans l'adresse de la liste « …/get.php?username=…&password=… ».
    struct Account: Hashable, Sendable {
        let base: String
        let user: String
        let pass: String
        var key: String { String(UInt32(bitPattern: Iptv.javaHash("\(base)|\(user)")), radix: 16) }
        func api(_ action: String, _ extra: String = "") -> String {
            "\(base)player_api.php?username=\(Xtream.enc(user))&password=\(Xtream.enc(pass))&action=\(action)\(extra)"
        }
    }

    struct Category: Hashable, Sendable { let id: String; let name: String }

    struct Movie: Hashable, Sendable {
        let id: String
        let name: String
        let poster: String?
        let rating: Double?
        let category: String?
        let ext: String
        let added: Int
    }

    struct Series: Hashable, Sendable {
        let id: String
        let name: String
        let cover: String?
        let rating: Double?
        let category: String?
        let plot: String?
        let year: String?
    }

    struct Episode: Hashable, Sendable {
        let id: String
        let season: Int
        let number: Int
        let title: String
        let ext: String
        let image: String?
        let plot: String?
    }

    struct SeriesInfo: Sendable {
        let plot: String?
        let backdrop: String?
        let episodes: [Episode]
    }

    enum Kind: String, Sendable { case movies = "MOVIES", series = "SERIES" }

    static func enc(_ s: String) -> String {
        var allowed = CharacterSet.alphanumerics
        allowed.insert(charactersIn: "-._~")
        return s.addingPercentEncoding(withAllowedCharacters: allowed) ?? s
    }

    static func accountOf(_ source: String) -> Account? {
        guard let c = URLComponents(string: source) else { return nil }
        let path = c.path
        guard path.hasSuffix("/get.php") || path.hasSuffix("/player_api.php") else { return nil }
        let q = c.queryItems ?? []
        guard let user = q.first(where: { $0.name == "username" })?.value, !user.isEmpty,
              let pass = q.first(where: { $0.name == "password" })?.value else { return nil }
        let last = path.split(separator: "/").last.map(String.init) ?? ""
        guard let r = source.range(of: last) else { return nil }
        return Account(base: String(source[..<r.lowerBound]), user: user, pass: pass)
    }

    /// Les comptes Xtream parmi les listes importées (un seul par serveur et identifiant).
    static func accounts(_ lists: [IptvStore.Playlist]) -> [Account] {
        var seen = Set<String>()
        return lists.compactMap { accountOf($0.source) }.filter { seen.insert($0.key).inserted }
    }

    static func movieUrl(_ a: Account, _ m: Movie) -> String { "\(a.base)movie/\(a.user)/\(a.pass)/\(m.id).\(m.ext)" }
    static func episodeUrl(_ a: Account, _ e: Episode) -> String { "\(a.base)series/\(a.user)/\(a.pass)/\(e.id).\(e.ext)" }

    // MARK: - Cache

    private static let ttl: TimeInterval = 12 * 3600
    private static let lock = NSLock()
    private static var memory: [String: Any] = [:]

    private static func remembered<T>(_ key: String) -> T? {
        lock.lock(); defer { lock.unlock() }
        return memory[key] as? T
    }

    private static func remember(_ key: String, _ v: Any) {
        lock.lock(); memory[key] = v; lock.unlock()
    }

    private static var dir: URL {
        let base = FileManager.default.urls(for: .cachesDirectory, in: .userDomainMask)[0].appendingPathComponent("xtream", isDirectory: true)
        try? FileManager.default.createDirectory(at: base, withIntermediateDirectories: true)
        return base
    }

    /// Le corps de la réponse, depuis le cache s'il a moins de 12 h, sinon depuis le serveur (et gardé).
    private static func cached(_ name: String, _ url: String, fresh: Bool) async throws -> Data {
        let f = dir.appendingPathComponent(name)
        if !fresh, let attrs = try? FileManager.default.attributesOfItem(atPath: f.path),
           let date = attrs[.modificationDate] as? Date, Date().timeIntervalSince(date) < ttl,
           let data = try? Data(contentsOf: f, options: .mappedIfSafe) {
            return data
        }
        let r = try await Http.request(url, timeout: 60)
        guard (200...299).contains(r.code) else { throw HttpError.status(r.code) }
        try? r.body.write(to: f, options: .atomic)
        return r.body
    }

    /// Valeur simple d'un champ JSON (texte ou nombre) en texte.
    private static func str(_ v: Any?) -> String? {
        switch v {
        case let s as String: return s
        case let n as NSNumber: return n.stringValue
        default: return nil
        }
    }

    private static func objects(_ data: Data) -> [[String: Any]] {
        (try? JSONSerialization.jsonObject(with: data)) as? [[String: Any]] ?? []
    }

    static func categories(_ a: Account, _ kind: Kind, fresh: Bool = false) async throws -> [Category] {
        let key = "\(a.key)-\(kind.rawValue)-cat"
        if !fresh, let c: [Category] = remembered(key) { return c }
        let action = kind == .movies ? "get_vod_categories" : "get_series_categories"
        let data = try await cached("\(key).json", a.api(action), fresh: fresh)
        let out: [Category] = objects(data).compactMap { o in
            guard let id = str(o["category_id"]) else { return nil }
            let n = (str(o["category_name"]) ?? "").trimmingCharacters(in: .whitespaces)
            return Category(id: id, name: n.isEmpty ? id : n)
        }
        remember(key, out)
        return out
    }

    static func movies(_ a: Account, fresh: Bool = false) async throws -> [Movie] {
        let key = "\(a.key)-movies"
        if !fresh, let c: [Movie] = remembered(key) { return c }
        let data = try await cached("\(key).json", a.api("get_vod_streams"), fresh: fresh)
        let out: [Movie] = objects(data).compactMap { o in
            guard let id = str(o["stream_id"]) else { return nil }
            let ext = str(o["container_extension"]) ?? ""
            return Movie(id: id, name: (str(o["name"]) ?? "").trimmingCharacters(in: .whitespaces),
                         poster: str(o["stream_icon"]).flatMap { $0.hasPrefix("http") ? $0 : nil },
                         rating: str(o["rating"]).flatMap { Double($0) }.flatMap { $0 > 0 ? $0 : nil },
                         category: str(o["category_id"]), ext: ext.isEmpty ? "mp4" : ext,
                         added: str(o["added"]).flatMap { Int($0) } ?? 0)
        }
        remember(key, out)
        return out
    }

    static func series(_ a: Account, fresh: Bool = false) async throws -> [Series] {
        let key = "\(a.key)-series"
        if !fresh, let c: [Series] = remembered(key) { return c }
        let data = try await cached("\(key).json", a.api("get_series"), fresh: fresh)
        let out: [Series] = objects(data).compactMap { o in
            guard let id = str(o["series_id"]) else { return nil }
            let y = (str(o["releaseDate"]) ?? str(o["release_date"]) ?? str(o["year"])).map { String($0.prefix(4)) }
            return Series(id: id, name: (str(o["name"]) ?? "").trimmingCharacters(in: .whitespaces),
                          cover: str(o["cover"]).flatMap { $0.hasPrefix("http") ? $0 : nil },
                          rating: str(o["rating"]).flatMap { Double($0) }.flatMap { $0 > 0 ? $0 : nil },
                          category: str(o["category_id"]),
                          plot: str(o["plot"]).flatMap { $0.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ? nil : $0 },
                          year: y.flatMap { $0.count == 4 && $0.allSatisfy(\.isNumber) ? $0 : nil })
        }
        remember(key, out)
        return out
    }

    /// Saisons et épisodes d'une série (petit : lu d'un bloc).
    static func seriesInfo(_ a: Account, _ s: Series) async throws -> SeriesInfo {
        let data = try await cached("\(a.key)-s\(s.id).json", a.api("get_series_info", "&series_id=\(s.id)"), fresh: false)
        guard let root = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any] else {
            return SeriesInfo(plot: nil, backdrop: nil, episodes: [])
        }
        let info = root["info"] as? [String: Any]
        let backdrop = (info?["backdrop_path"] as? [Any])?.first.flatMap { str($0) }.flatMap { $0.hasPrefix("http") ? $0 : nil }
        var eps: [Episode] = []
        func take(_ arr: [Any]?, _ seasonHint: Int) {
            guard let arr else { return }
            for (i, item) in arr.enumerated() {
                guard let e = item as? [String: Any], let id = str(e["id"]), !id.isEmpty else { continue }
                let ei = e["info"] as? [String: Any]
                let ext = str(e["container_extension"]) ?? ""
                eps.append(Episode(
                    id: id,
                    season: str(e["season"]).flatMap { Int($0) } ?? seasonHint,
                    number: str(e["episode_num"]).flatMap { Int($0) } ?? (i + 1),
                    title: (str(e["title"]) ?? "").trimmingCharacters(in: .whitespaces),
                    ext: ext.isEmpty ? "mp4" : ext,
                    image: str(ei?["movie_image"]).flatMap { $0.hasPrefix("http") ? $0 : nil },
                    plot: str(ei?["plot"]).flatMap { $0.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ? nil : $0 }
                ))
            }
        }
        // « episodes » : { "1": [ … ], "2": [ … ] } (parfois une liste de listes).
        if let byKey = root["episodes"] as? [String: Any] {
            for (k, v) in byKey { take(v as? [Any], Int(k) ?? 1) }
        } else if let byIndex = root["episodes"] as? [Any] {
            for (i, v) in byIndex.enumerated() { take(v as? [Any], i + 1) }
        }
        eps.sort { ($0.season, $0.number) < ($1.season, $1.number) }
        let plot = str(info?["plot"]).flatMap { $0.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ? nil : $0 }
        return SeriesInfo(plot: plot, backdrop: backdrop, episodes: eps)
    }

    /// Un film du service, prêt à lancer.
    static func movieMedia(_ a: Account, _ m: Movie) -> MediaItem {
        MediaItem(url: movieUrl(a, m), title: m.name, image: m.poster)
    }

    /// Les épisodes d'une série, prêts à lancer (même ordre que [SeriesInfo.episodes]).
    static func episodeMedias(_ a: Account, _ s: Series, _ info: SeriesInfo) -> [MediaItem] {
        info.episodes.map { e in
            let t = e.title
            let title = (!t.isEmpty && t.range(of: s.name, options: .caseInsensitive) == nil)
                ? "\(s.name) – \(t)" : String(format: "%@ S%02dE%02d", s.name, e.season, e.number)
            return MediaItem(url: episodeUrl(a, e), title: title, image: s.cover ?? info.backdrop ?? e.image)
        }
    }
}

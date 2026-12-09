import Foundation
import SwiftUI

/// Sources ouvertes qu'on ajoute d'un toucher (écran « Sources »), comme `OpenSources` d'Android : des catalogues
/// publics, sans clé ni compte, et légaux :
/// - PeerTube : vidéos libres, par le moteur Sepia Search (Framasoft, instances modérées) ;
/// - Internet Archive : seulement ses collections tenues, sous licence domaine public ou Creative Commons.
enum OpenSources {
    enum Source: String { case peertube, archive }

    /// Un résultat : de quoi l'afficher, et de quoi le lancer (adresse trouvée au toucher).
    struct Hit: Identifiable {
        let id: String
        let title: String
        let image: String?
        let sub: String?
        let wide: Bool
        let open: () async -> MediaItem?
    }

    struct Row: Identifiable {
        let title: String
        let hits: [Hit]
        var id: String { title }
    }

    private static let unsafe = try! NSRegularExpression(pattern: "(?i)\\b(sex|nude|nudi|naked|erotic|porn|xxx|nazi)")
    private static func isUnsafe(_ s: String) -> Bool {
        unsafe.firstMatch(in: s, range: NSRange(s.startIndex..., in: s)) != nil
    }

    private static func json(_ url: String) async throws -> [String: Any] {
        guard let u = URL(string: url) else { return [:] }
        var r = URLRequest(url: u, timeoutInterval: 12)
        r.setValue("UniversalTVCast-iOS", forHTTPHeaderField: "User-Agent")
        let (data, _) = try await URLSession.shared.data(for: r)
        return (try JSONSerialization.jsonObject(with: data)) as? [String: Any] ?? [:]
    }

    private static func enc(_ s: String) -> String {
        s.addingPercentEncoding(withAllowedCharacters: .alphanumerics) ?? s
    }

    // MARK: PeerTube

    static func peertube(_ query: String) async -> [Hit] {
        // Licence libre obligatoire, et pas la catégorie « Films » (là se glissent les films sans droits).
        let licences = (1...7).map { "&licenceOneOf=\($0)" }.joined()
        let base = "https://sepiasearch.org/api/v1/search/videos?search=\(enc(query))&count=40&nsfw=false&isLive=false\(licences)"
        let lang = Locale.current.language.languageCode?.identifier ?? "en"
        var data = (try? await json("\(base)&languageOneOf=\(lang)&languageOneOf=_unknown"))?["data"] as? [[String: Any]] ?? []
        if data.count < 6 { data = (try? await json(base))?["data"] as? [[String: Any]] ?? [] }
        return data.compactMap { v in
            if (v["category"] as? [String: Any])?["id"] as? Int == 2 { return nil }
            let name = (v["name"] as? String ?? "").trimmingCharacters(in: .whitespaces)
            let uuid = v["uuid"] as? String ?? ""
            guard let host = (v["account"] as? [String: Any])?["host"] as? String, !host.isEmpty,
                  !name.isEmpty, !uuid.isEmpty, !isUnsafe(name) else { return nil }
            let channel = (v["channel"] as? [String: Any])?["displayName"] as? String
            let dur = (v["duration"] as? Int).flatMap { $0 > 0 ? String(format: "%d:%02d", $0 / 60, $0 % 60) : nil }
            let thumb = (v["thumbnailUrl"] as? String).flatMap { $0.isEmpty ? nil : $0 }
            let page = v["url"] as? String
            return Hit(id: "pt:\(uuid)", title: name, image: thumb, sub: [channel, dur].compactMap { $0 }.joined(separator: " · "), wide: true) {
                await peertubeMedia(host: host, uuid: uuid, name: name, thumb: thumb, page: page)
            }
        }
    }

    /// L'adresse de la vidéo chez son instance : la liste HLS (toutes qualités), sinon le meilleur fichier.
    private static func peertubeMedia(host: String, uuid: String, name: String, thumb: String?, page: String?) async -> MediaItem? {
        guard let v = try? await json("https://\(host)/api/v1/videos/\(uuid)") else { return nil }
        let hls = ((v["streamingPlaylists"] as? [[String: Any]])?.first?["playlistUrl"] as? String).flatMap { $0.isEmpty ? nil : $0 }
        let file = (v["files"] as? [[String: Any]])?.max { a, b in
            ((a["resolution"] as? [String: Any])?["id"] as? Int ?? 0) < ((b["resolution"] as? [String: Any])?["id"] as? Int ?? 0)
        }?["fileUrl"] as? String
        guard let src = hls ?? file else { return nil }
        return MediaItem(url: src, title: name, image: thumb, mime: hls != nil ? "application/vnd.apple.mpegurl" : nil, pageUrl: page)
    }

    private static func peertubeChannel(host: String, path: String) async -> [Hit] {
        let data = (try? await json("https://\(host)\(path)"))?["data"] as? [[String: Any]] ?? []
        return data.compactMap { v in
            guard let uuid = v["uuid"] as? String, !uuid.isEmpty else { return nil }
            let name = (v["name"] as? String ?? "").trimmingCharacters(in: .whitespaces)
            let thumb = (v["thumbnailPath"] as? String).flatMap { $0.hasPrefix("/") ? "https://\(host)\($0)" : nil }
            return Hit(id: "pt:\(uuid)", title: name, image: thumb, sub: nil, wide: true) {
                await peertubeMedia(host: host, uuid: uuid, name: name, thumb: thumb, page: "https://\(host)/w/\(uuid)")
            }
        }
    }

    // MARK: Internet Archive

    private static let archiveScope = "mediatype:movies AND collection:(feature_films OR short_films OR prelinger OR silent_films OR " +
        "classic_cartoons OR animationandcartoons) AND (licenseurl:*publicdomain* OR licenseurl:*creativecommons* OR " +
        "collection:(prelinger OR silent_films OR classic_cartoons))"

    static func archive(_ query: String) async -> [Hit] {
        let clean = query.replacingOccurrences(of: "[():\"]", with: " ", options: .regularExpression)
        return await archiveSearch("title:(\(clean)) AND \(archiveScope)", rows: 30)
    }

    private static func archiveCollection(_ c: String) async -> [Hit] {
        await archiveSearch("collection:\(c) AND mediatype:movies AND (licenseurl:*publicdomain* OR licenseurl:*creativecommons*)", rows: 24)
    }

    private static func archiveSearch(_ q: String, rows: Int) async -> [Hit] {
        let url = "https://archive.org/advancedsearch.php?q=\(enc(q))&fl[]=identifier&fl[]=title&fl[]=year&sort[]=downloads+desc&rows=\(rows)&output=json"
        let docs = ((try? await json(url))?["response"] as? [String: Any])?["docs"] as? [[String: Any]] ?? []
        return docs.compactMap { d in
            guard let id = d["identifier"] as? String, !id.isEmpty else { return nil }
            let title = ((d["title"] as? [String])?.first ?? d["title"] as? String ?? "").trimmingCharacters(in: .whitespaces)
            guard !title.isEmpty, !isUnsafe(title) else { return nil }
            let yearRaw = d["year"].map { "\($0)" }.map { String($0.prefix(4)) }
            let year = yearRaw.flatMap { $0.allSatisfy(\.isNumber) ? $0 : nil }
            let full = title + (year.map { " (\($0))" } ?? "")
            return Hit(id: "ia:\(id)", title: title, image: "https://archive.org/services/img/\(id)", sub: year, wide: false) {
                await archiveMedia(id: id, title: full)
            }
        }
    }

    /// La vidéo MP4 la plus légère qui reste correcte (h.264, sinon 512 kb/s).
    private static func archiveMedia(id: String, title: String) async -> MediaItem? {
        guard let files = (try? await json("https://archive.org/metadata/\(id)"))?["files"] as? [[String: Any]] else { return nil }
        let mp4 = files.filter { ($0["name"] as? String ?? "").lowercased().hasSuffix(".mp4") }
        func rank(_ f: [String: Any]) -> Int {
            let fmt = (f["format"] as? String ?? "").lowercased()
            return fmt.contains("h.264") && !fmt.contains("hd") ? 0 : fmt.contains("512kb") ? 1 : 2
        }
        guard let best = mp4.min(by: { rank($0) < rank($1) }), let name = best["name"] as? String else { return nil }
        let path = name.split(separator: "/").map { $0.addingPercentEncoding(withAllowedCharacters: .urlPathAllowed) ?? String($0) }.joined(separator: "/")
        return MediaItem(url: "https://archive.org/download/\(id)/\(path)", title: title, image: "https://archive.org/services/img/\(id)",
                         pageUrl: "https://archive.org/details/\(id)")
    }

    // MARK: Accueil

    nonisolated(unsafe) private static var cache: [String: (Date, [Hit])] = [:]

    /// Rangées de l'accueil pour les sources ajoutées (gardées 6 h ; une rangée injoignable est sautée).
    static func homeRows(peertube: Bool, archive: Bool) async -> [Row] {
        var wanted: [(String, String, () async -> [Hit])] = []
        if peertube { wanted.append(("pt-blender", tr("open_peertube"), { await peertubeChannel(host: "video.blender.org", path: "/api/v1/videos?sort=-publishedAt&count=24&isLocal=true") })) }
        if archive {
            wanted.append(("ia-feature", tr("open_ia_feature"), { await archiveCollection("feature_films") }))
            wanted.append(("ia-cartoons", tr("open_ia_cartoons"), { await archiveCollection("classic_cartoons") }))
            wanted.append(("ia-silent", tr("open_ia_silent"), { await archiveCollection("silent_films") }))
            wanted.append(("ia-prelinger", tr("open_ia_prelinger"), { await archiveCollection("prelinger") }))
        }
        var rows: [Row] = []
        for (key, title, load) in wanted {
            var hits: [Hit]
            if let c = cache[key], Date().timeIntervalSince(c.0) < 6 * 3600 { hits = c.1 }
            else { hits = await load(); if !hits.isEmpty { cache[key] = (Date(), hits) } }
            if !hits.isEmpty { rows.append(Row(title: title, hits: hits)) }
        }
        return rows
    }
}

/// Carte d'une vidéo d'une source ouverte (vignette 16:9 ou affiche 2:3) : un toucher cherche l'adresse et lance.
struct HitCard: View {
    @EnvironmentObject var cast: CastController
    let hit: OpenSources.Hit
    @State private var busy = false
    @State private var failed = false

    var body: some View {
        let w: CGFloat = hit.wide ? 200 : 112
        Button {
            guard !busy else { return }
            busy = true
            Task {
                if let m = await hit.open() { cast.playNow(m) } else { failed = true }
                busy = false
            }
        } label: {
            VStack(alignment: .leading, spacing: 4) {
                ZStack {
                    RemoteImage(url: hit.image)
                    if busy { Color.black.opacity(0.55); ProgressView().tint(.white) }
                }
                .frame(width: w, height: hit.wide ? w * 9 / 16 : w * 3 / 2)
                .clipShape(RoundedRectangle(cornerRadius: Radius.tile))
                if hit.wide {
                    Text(hit.title).font(AppFont.labelMedium).foregroundStyle(Palette.onSurface).lineLimit(2)
                        .multilineTextAlignment(.leading)
                }
            }
            .frame(width: w, alignment: .leading)
        }
        .buttonStyle(PressStyle())
        .accessibilityLabel(hit.title)
        .alert(tr("search_unavailable"), isPresented: $failed) { Button(tr("action_close")) {} }
    }
}

/// Rangées PeerTube / Internet Archive sur l'accueil (une par chaîne ou collection).
struct OpenSourceRows: View {
    @EnvironmentObject var library: Library
    @State private var rows: [OpenSources.Row] = []

    var body: some View {
        VStack(alignment: .leading, spacing: Metrics.section) {
            ForEach(rows) { row in
                VStack(alignment: .leading, spacing: 0) {
                    SectionTitle(row.title)
                    ScrollView(.horizontal, showsIndicators: false) {
                        LazyHStack(alignment: .top, spacing: Metrics.tileGap) {
                            ForEach(row.hits) { h in HitCard(hit: h) }
                        }
                        .padding(.horizontal, Metrics.edge)
                    }
                }
            }
        }
        .task(id: "\(library.peertube)-\(library.archive)") {
            rows = await OpenSources.homeRows(peertube: library.peertube, archive: library.archive)
        }
    }
}

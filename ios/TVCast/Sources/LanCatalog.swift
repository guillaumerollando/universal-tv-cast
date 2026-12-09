import Foundation
import TVCastKit

/// Les vidéos du réseau présentées comme une vidéothèque (`lan/Catalog.kt`) : le nom du fichier donne le titre
/// (« Dune.Part.Two.2024.MULTi.1080p.mkv » → « Dune Part Two », 2024) ; TMDB donne l'affiche, le vrai titre dans la
/// langue du téléphone, les genres et la note. Seul le titre nettoyé part en ligne, jamais le fichier ni l'adresse.
enum Catalog {
    /// Ce qu'on sait d'un film, d'une série ou d'un épisode.
    struct Info: Hashable {
        var title: String
        var year: Int?
        var season: Int?
        var episode: Int?
        var poster: String?
        var backdrop: String?
        var logo: String?
        /// Titre de l'épisode (« Ozymandias »), s'il est connu.
        var episodeTitle: String?
        /// Image de l'épisode (16:9).
        var still: String?
        /// Genres (codes anglais : « Drama », « Sci-Fi »…) et note sur 10.
        var genres: [String] = []
        var rating: Double?
        var imdb: String?
        var tmdb: Int?
        var isEpisode: Bool { season != nil && episode != nil }
    }

    /// Réglage « Affiches des films » (allumé par défaut, comme sur Android).
    static var online: Bool {
        get { UserDefaults.standard.object(forKey: "catalog_online") as? Bool ?? true }
        set { UserDefaults.standard.set(newValue, forKey: "catalog_online") }
    }

    /// Ce qu'on lit dans le nom seul, sans réseau (affichage immédiat).
    static func parse(_ fileName: String) -> Info {
        let p = FileName.parse(fileName)
        return Info(title: prettify(p.title), year: p.year, season: p.season, episode: p.episode)
    }

    /// Le titre à afficher, tiré d'un nom (« Big Buck Bunny (2008) » → « Big Buck Bunny »).
    static func displayTitle(_ name: String) -> String {
        let t = parse(name).title
        return t.trimmingCharacters(in: .whitespaces).isEmpty ? name : t
    }

    /// « dune part two » → « Dune Part Two » (les noms de fichiers sont souvent en minuscules).
    private static func prettify(_ t: String) -> String {
        if t.contains(where: { $0.isUppercase }) { return t }
        return t.split(separator: " ", omittingEmptySubsequences: false).map { w in
            w.prefix(1).uppercased() + w.dropFirst()
        }.joined(separator: " ")
    }

    /// Titre, année, affiche… : le nom du fichier, puis TMDB pour ce qui manque (si le réglage le permet).
    static func info(_ fileName: String, asSeries: Bool? = nil) async -> Info {
        let base = parse(fileName)
        guard online, base.title.count >= 2, Tmdb.enabled else { return base }
        let series = asSeries ?? base.isEpisode
        // TMDB injoignable : rien de plus ; on réessaiera.
        guard let t = try? await Tmdb.find(base.title, base.year, series: series) else { return base }
        var out = base
        out.title = t.title.isEmpty ? base.title : t.title
        out.poster = t.poster
        out.backdrop = t.backdrop
        out.logo = t.logo
        out.imdb = t.imdb
        out.tmdb = t.id
        if base.isEpisode, let s = base.season, let e = base.episode {
            let ep = await Tmdb.episode(tvId: t.id, season: s, episode: e)
            out.episodeTitle = ep?.name
            out.still = ep?.still ?? t.backdrop
        } else {
            out.year = base.year ?? t.year
            out.genres = t.genres
            out.rating = t.rating
        }
        return out
    }

    /// Une série d'après le nom de son dossier (« Breaking Bad »), pour l'affiche du dossier.
    static func series(_ folderName: String) async -> Info? {
        let base = parse(folderName)
        guard online, base.title.count >= 2, Tmdb.enabled,
              let t = try? await Tmdb.find(base.title, base.year, series: true) else { return nil }
        return Info(title: t.title, year: t.year, poster: t.poster, backdrop: t.backdrop, logo: t.logo, genres: t.genres,
                    rating: t.rating, imdb: t.imdb, tmdb: t.id)
    }

    /// Ce que montre la fiche d'un film ou d'une série : résumé, durée, genres, année, note, titre dans la langue du
    /// téléphone ; série : saisons et épisodes qui existent en tout ; fond et logo.
    struct Overview: Hashable {
        var description: String?
        var runtime: String?
        var genres: [String]
        var year: Int?
        var rating: Double?
        var title: String?
        var seasons: Int?
        var episodes: Int?
        var backdrop: String?
        var logo: String?
    }

    static func overview(_ title: String, _ year: Int?, series: Bool) async -> Overview? {
        guard online, title.count >= 2, Tmdb.enabled,
              let t = try? await Tmdb.find(title, year, series: series) else { return nil }
        return Overview(description: t.overview, runtime: t.runtime.map { "\($0) min" }, genres: t.genres, year: year ?? t.year,
                        rating: t.rating, title: t.title, seasons: t.seasons, episodes: t.episodes, backdrop: t.backdrop, logo: t.logo)
    }
}

/// Fiche « .nfo » posée à côté d'un film ou dans le dossier d'une série (Kodi, Jellyfin, tinyMediaManager…) : on en tire
/// l'identifiant TMDB ou IMDb (le bon film, même au titre ambigu), le titre et l'année (`lan/Nfo.kt`).
enum Nfo {
    struct Info: Hashable {
        var title: String?
        var year: Int?
        var tmdb: Int?
        var imdb: String?
        var hasId: Bool { tmdb != nil || imdb != nil }
    }

    private static let titleRx = LanRx("<title>\\s*(.*?)\\s*</title>", [.caseInsensitive, .dotMatchesLineSeparators])
    private static let yearRx = LanRx("<(?:year|premiered|aired|releasedate)>\\s*((?:18|19|20)\\d\\d)", [.caseInsensitive])
    private static let tmdbRx = [
        LanRx("<uniqueid[^>]*type=\"tmdb\"[^>]*>\\s*(\\d+)", [.caseInsensitive]),
        LanRx("<tmdbid>\\s*(\\d+)", [.caseInsensitive]),
        LanRx("themoviedb\\.org/(?:movie|tv)/(\\d+)", [.caseInsensitive]),
    ]
    private static let imdbRx = LanRx("\\b(tt\\d{7,9})\\b")

    static func parse(_ text: String) -> Info? {
        func g(_ rx: LanRx) -> String? { rx.first(text).flatMap { LanRx.group($0, 1, in: text) } }
        let title = g(titleRx).map(unescape)?.trimmingCharacters(in: .whitespacesAndNewlines)
        let t = (title?.isEmpty == false && (title?.count ?? 0) < 200) ? title : nil
        let year = g(yearRx).flatMap { Int($0) }
        let tmdb = tmdbRx.lazy.compactMap { g($0).flatMap { Int($0) } }.first.flatMap { $0 > 0 ? $0 : nil }
        let info = Info(title: t, year: year, tmdb: tmdb, imdb: g(imdbRx))
        return info.hasId || info.title != nil ? info : nil
    }

    private static func unescape(_ s: String) -> String {
        var x = s.replacingOccurrences(of: "<![CDATA[", with: "").replacingOccurrences(of: "]]>", with: "")
        let ent = LanRx("&#(x?)([0-9a-fA-F]+);")
        for m in ent.matches(x).reversed() {
            guard let r = Range(m.range, in: x), let num = LanRx.group(m, 2, in: x) else { continue }
            let hex = LanRx.group(m, 1, in: x) == "x"
            let ch = UInt32(num, radix: hex ? 16 : 10).flatMap { Unicode.Scalar($0) }.map { String(Character($0)) } ?? ""
            x.replaceSubrange(r, with: ch)
        }
        return x.replacingOccurrences(of: "&lt;", with: "<").replacingOccurrences(of: "&gt;", with: ">")
            .replacingOccurrences(of: "&quot;", with: "\"").replacingOccurrences(of: "&apos;", with: "'")
            .replacingOccurrences(of: "&amp;", with: "&")
    }

    /// Lit la fiche (adresse smb:// ou http), 512 Ko au plus ; nil si illisible.
    static func read(_ url: String) async -> Info? {
        let data: Data?
        if LanPlayback.isSmb(url) { data = try? await LanSmb.readSmall(url) }
        else { data = try? await Http.fetch(url, headers: ["Range": "bytes=0-524287"], timeout: 8).body }
        guard let data else { return nil }
        return parse(String(decoding: data, as: UTF8.self))
    }
}

import SwiftUI

// Un dossier du réseau en vidéothèque (`ui/LanLibrary.kt`) : dossiers d'abord, puis les films en mur d'affiches ;
// un dossier d'épisodes devient une série (affiche, saisons, épisodes avec leur image et leur titre). Musique et
// autres fichiers à la fin, en liste.

/// Images posées à côté des vidéos (conventions Kodi / Jellyfin / Plex) : des affiches, pas des photos à montrer.
private let artNames: Set<String> = ["poster", "folder", "cover", "fanart", "banner", "thumb", "backdrop", "landscape",
                                      "clearlogo", "logo", "clearart", "disc", "background", "movie", "show", "season"]
private let seasonRx = LanRx("(?i)^(?:saison|season|staffel|temporada|stagione|seizoen|sezon|s)\\s*0*(\\d{1,2})$")
private let seriesParentRx = LanRx("(?i)s[ée]ries|series|\\btv\\b|shows?|anim[eé]s?|dessins?|cartoons?")

/// Numéro d'un dossier de saison (« Saison 2 » → 2), nil sinon.
func lanSeasonNumber(_ name: String) -> Int? {
    let n = name.trimmingCharacters(in: .whitespaces)
    guard let m = seasonRx.first(n) else { return nil }
    return Int(LanRx.group(m, 1, in: n) ?? "")
}

/// L'ordre des vidéos qu'on lira à la suite (épisode suivant) : saison, épisode, puis nom.
func lanPlayOrder(_ videos: [LanFile]) -> [LanFile] {
    videos.sorted { a, b in
        let pa = Catalog.parse(a.name), pb = Catalog.parse(b.name)
        if (pa.season ?? 0) != (pb.season ?? 0) { return (pa.season ?? 0) < (pb.season ?? 0) }
        if (pa.episode ?? 0) != (pb.episode ?? 0) { return (pa.episode ?? 0) < (pb.episode ?? 0) }
        return Lan.natural(a.name, b.name)
    }
}

struct LanFolderView: View {
    let entries: [LanFile]
    /// Noms des dossiers au-dessus (le dernier est le parent), pour reconnaître « Séries › Breaking Bad › Saison 1 ».
    let parents: [String]
    let onFolder: (LanFile) -> Void
    let onPlay: (LanFile, [LanFile], [String: Catalog.Info]) -> Void

    @ObservedObject private var store = LanStore.shared
    @State private var infos: [String: Catalog.Info] = [:]
    @State private var genre: String?
    @State private var seasonEps: [String: [LanFile]] = [:]
    @State private var expanded: [String: Bool] = [:]
    @State private var seriesInfo: Catalog.Info?
    @State private var detailFor: LanFile?

    // MARK: Ce que contient le dossier

    private var videos0: [LanFile] { entries.filter { !$0.folder && $0.kind == .video } }
    private var art: [LanFile] {
        let v = videos0
        guard !v.isEmpty else { return [] }
        let bases = Set(v.map(\.base))
        return entries.filter { e in
            guard !e.folder && e.kind == .photo else { return false }
            let b = e.base
            return artNames.contains(b) || bases.contains(b) || bases.contains { b.hasPrefix($0 + "-") } || artNames.contains { b.hasSuffix("-" + $0) }
        }
    }
    private var folderPoster: LanFile? { art.first { ["poster", "folder", "cover", "show", "movie"].contains($0.base) } }

    private func sidecar(_ v: LanFile, in art: [LanFile]) -> LanFile? {
        let b = v.base
        return art.first { $0.base == b + "-poster" } ?? art.first { $0.base == b } ?? art.first { $0.base == b + "-thumb" }
    }

    private func info(_ v: LanFile) -> Catalog.Info { infos[v.name] ?? Catalog.parse(v.name) }

    private var episodesMode: Bool {
        let v = videos0
        return !v.isEmpty && v.filter { Catalog.parse($0.name).isEpisode }.count * 2 >= v.count
    }

    private var seasonFolders: [LanFile] {
        entries.filter { $0.folder && lanSeasonNumber($0.name) != nil }
            .sorted { (lanSeasonNumber($0.name) ?? 0) < (lanSeasonNumber($1.name) ?? 0) }
    }

    private var seriesRoot: Bool {
        let s = seasonFolders
        return !s.isEmpty && s.count * 2 >= entries.filter(\.folder).count && videos0.count <= 2
    }

    private func isSeen(_ v: LanFile) -> Bool { store.watched[LanBrowser.playUrl(v)]?.finished == true }

    /// Croissant : A→Z, plus ancien, plus petite note ; « décroissant » inverse. Sans valeur : toujours à la fin.
    private var videos: [LanFile] {
        let visible = videos0.filter { (!store.hideWatched || !isSeen($0)) && (genre == nil || info($0).genres.contains(genre!)) }
        if episodesMode { return lanPlayOrder(visible) }
        let desc = store.sortDesc
        func byTitle(_ a: LanFile, _ b: LanFile) -> Bool { Lan.natural(info(a).title, info(b).title) }
        func by(_ key: @escaping (LanFile) -> Double?) -> (LanFile, LanFile) -> Bool {
            { a, b in
                switch (key(a), key(b)) {
                case (nil, nil): return byTitle(a, b)
                case (nil, _): return false
                case (_, nil): return true
                case let (x?, y?): return x == y ? byTitle(a, b) : (desc ? x > y : x < y)
                }
            }
        }
        switch store.sort {
        case "recent": return visible.sorted(by: by { $0.date?.timeIntervalSince1970 })
        case "year": return visible.sorted(by: by { info($0).year.map { Double($0) } })
        case "rating": return visible.sorted(by: by { info($0).rating })
        default: return visible.sorted { desc ? byTitle($1, $0) : byTitle($0, $1) }
        }
    }

    private var folders: [LanFile] {
        let f = entries.filter(\.folder)
        if store.sort == "recent" {
            let asc = f.sorted { ($0.date ?? .distantPast) < ($1.date ?? .distantPast) }
            return store.sortDesc ? asc.reversed() : asc
        }
        if store.sort == "name" && store.sortDesc { return f.reversed() }
        return f
    }

    private var genres: [String] {
        if episodesMode || seriesRoot { return [] }
        var counts: [String: Int] = [:]
        for v in videos0 { for g in info(v).genres { counts[g, default: 0] += 1 } }
        return counts.sorted { $0.value > $1.value }.map { $0.key }
    }

    /// L'affiche posée à côté du film (serveur multimédia : adresse http) part avec lui : lecteur, « Reprendre ».
    private func withArt() -> [String: Catalog.Info] {
        let a = art
        var out: [String: Catalog.Info] = [:]
        for v in videos0 {
            var i = info(v)
            if let s = sidecar(v, in: a), let u = LanBrowser.imageUrl(s), u.hasPrefix("http") { i.poster = u }
            out[v.name] = i
        }
        return out
    }

    private func play(_ v: LanFile) { onPlay(v, lanPlayOrder(videos0), withArt()) }

    // MARK: Écran

    var body: some View {
        let art = self.art
        let others = entries.filter { e in !e.folder && e.kind != .video && !art.contains(e) }
        let shownFolders = seriesRoot ? folders.filter { !seasonFolders.contains($0) } : folders
        ScrollView {
            LazyVStack(alignment: .leading, spacing: Metrics.tileGap) {
                if episodesMode, let first = videos0.first {
                    SeriesHeader(info: info(first), local: folderPoster.flatMap(LanBrowser.imageUrl))
                }
                if !episodesMode && videos0.count >= 2 { chips }
                if seriesRoot { seriesBlock }
                if !shownFolders.isEmpty {
                    LazyVGrid(columns: LanTiles.grid, spacing: store.showDetails ? Metrics.gapUnderText : Metrics.tileGap) {
                        ForEach(shownFolders) { f in FolderPosterCard(f: f, parents: parents, details: store.showDetails) { onFolder(f) } }
                    }
                }
                if episodesMode { episodesBlock(art) } else if !videos.isEmpty { postersBlock(art) }
                if !others.isEmpty {
                    if !videos0.isEmpty {
                        Text(tr("lan_other_files")).font(AppFont.titleSmall).foregroundStyle(Palette.muted).padding(.top, 8)
                    }
                    ForEach(others) { e in LanEntryRow(e: e) { onPlay(e, others, [:]) } }
                }
            }
            .padding(.horizontal, Metrics.edge)
            .padding(.top, 4)
            .padding(.bottom, 24)
        }
        .scrollDismissesKeyboard(.immediately)
        .task(id: entries.map(\.ref)) { await load() }
        .sheet(item: $detailFor) { v in DetailSheet(d: detail(v)) }
    }

    /// « Au hasard » (un film pas encore vu, parmi ceux affichés) et les genres présents dans le dossier.
    private var chips: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: Metrics.chipGap) {
                Chip(label: tr("lan_random"), icon: "shuffle", selected: false) {
                    let list = videos
                    let pool = list.filter { !isSeen($0) }
                    if let v = (pool.isEmpty ? list : pool).randomElement() { play(v) }
                }
                let g = genres
                if g.count >= 2 {
                    Rectangle().fill(Palette.outlineVariant).frame(width: 1, height: 22)
                    Chip(label: tr("lan_all"), selected: genre == nil) { genre = nil }
                    ForEach(g, id: \.self) { x in
                        Chip(label: LanText.genre(x), selected: genre == x) { genre = genre == x ? nil : x }
                    }
                }
            }
            .padding(.horizontal, Metrics.edge)
            .padding(.vertical, 6)
        }
        .padding(.horizontal, -Metrics.edge)
    }

    /// Badge sur l'affiche : ce qui sert au tri en cours (année, note).
    private func badge(_ i: Catalog.Info) -> String? {
        switch store.sort {
        case "year": return i.year.map { String($0) }
        case "rating": return i.rating.map { LanText.rating($0) }
        default: return nil
        }
    }

    private func postersBlock(_ art: [LanFile]) -> some View {
        LazyVGrid(columns: LanTiles.grid, spacing: store.showDetails ? Metrics.gapUnderText : Metrics.tileGap) {
            ForEach(videos) { v in
                let i = info(v)
                let w = store.watched[LanBrowser.playUrl(v)]
                let sub = [i.year.map { String($0) }, i.rating.map { LanText.rating($0) }].compactMap { $0 }.joined(separator: "  ·  ")
                MediaCard(title: i.title, image: i.poster ?? v.thumb, badge: store.showDetails ? nil : badge(i),
                          local: sidecar(v, in: art).flatMap(LanBrowser.imageUrl), progress: w?.progress, seen: w?.finished == true,
                          below: store.showDetails ? i.title : nil, belowSub: store.showDetails && !sub.isEmpty ? sub : nil) {
                    detailFor = v
                }
            }
        }
    }

    private func episodesBlock(_ art: [LanFile]) -> some View {
        let groups = Dictionary(grouping: videos) { info($0).season ?? 0 }
        return VStack(alignment: .leading, spacing: 4) {
            ForEach(groups.keys.sorted(), id: \.self) { season in
                Text(tr("lan_season", season)).font(AppFont.titleMedium).foregroundStyle(Palette.onSurface).padding(.top, 6)
                    .accessibilityAddTraits(.isHeader)
                ForEach(groups[season] ?? []) { v in
                    EpisodeRow(v: v, info: info(v), local: sidecar(v, in: art).flatMap(LanBrowser.imageUrl),
                               watch: store.watched[LanBrowser.playUrl(v)]) { play(v) }
                }
            }
        }
    }

    /// Dossier d'une série (« Breaking Bad » avec « Saison 1 », « Saison 2 ») : saisons dépliables.
    private var seriesBlock: some View {
        let seasons = seasonFolders
        // Toute la série dans l'ordre : « Épisode suivant » passe de la saison 1 à la saison 2.
        let allEps = lanPlayOrder(seasons.flatMap { seasonEps[$0.ref] ?? [] })
        return VStack(alignment: .leading, spacing: 4) {
            if let i = seriesInfo ?? allEps.first.map(info) {
                SeriesHeader(info: i, local: folderPoster.flatMap(LanBrowser.imageUrl))
            }
            ForEach(seasons) { s in
                let eps = lanPlayOrder(seasonEps[s.ref] ?? [])
                let open = expanded[s.ref] == true
                SeasonHeader(title: s.name.trimmingCharacters(in: .whitespaces), count: seasonEps[s.ref]?.count,
                             seen: eps.filter(isSeen).count, open: open) { expanded[s.ref] = !open }
                if open {
                    ForEach(eps.filter { !store.hideWatched || !isSeen($0) }) { v in
                        EpisodeRow(v: v, info: info(v), local: nil, watch: store.watched[LanBrowser.playUrl(v)]) {
                            onPlay(v, allEps, infos)
                        }
                    }
                }
            }
        }
    }

    private func detail(_ v: LanFile) -> LibDetail {
        let i = info(v)
        let side = sidecar(v, in: art).flatMap(LanBrowser.imageUrl)
        return LibDetail(title: i.title, year: i.year, image: i.backdrop ?? i.poster ?? side, logo: i.logo, genres: i.genres,
                         durationSec: v.duration, rating: i.rating, watchUrl: LanBrowser.playUrl(v),
                         lookup: i.poster != nil ? (i.title, i.year) : nil, onPlay: { play(v) })
    }

    // MARK: Chargement

    /// Titres et affiches : d'abord le nom du fichier (tout de suite), puis l'annuaire, au fil de l'eau.
    private func load() async {
        var start: [String: Catalog.Info] = [:]
        for v in videos0 { start[v.name] = Catalog.parse(v.name) }
        infos = start
        seasonEps = [:]
        expanded = [:]
        seriesInfo = nil
        genre = nil
        if seriesRoot {
            if let p = parents.last { seriesInfo = await Catalog.series(p) ?? Catalog.Info(title: p) }
            for s in seasonFolders {
                let eps = await LanBrowser.children(s).filter { !$0.folder && $0.kind == .video }
                seasonEps[s.ref] = eps
                for v in eps where infos[v.name] == nil { infos[v.name] = Catalog.parse(v.name) }
            }
            // Saison ouverte d'office : la première qui a encore des épisodes à voir.
            if let first = seasonFolders.first(where: { s in (seasonEps[s.ref] ?? []).contains { !isSeen($0) } }) ?? seasonFolders.first {
                expanded[first.ref] = true
            }
        }
        let all = videos0 + seasonEps.values.flatMap { $0 }
        await withTaskGroup(of: (String, Catalog.Info).self) { g in
            for v in all { g.addTask { (v.name, await Catalog.info(v.name)) } }
            for await (name, i) in g { infos[name] = i }
        }
    }
}

/// Dossier en tuile : l'affiche de la série ou du film quand on la reconnaît, sinon une jaquette « dossier ».
struct FolderPosterCard: View {
    let f: LanFile
    let parents: [String]
    var details = false
    let action: () -> Void
    @State private var art: Catalog.Info?

    var body: some View {
        let season = lanSeasonNumber(f.name) != nil
        let title = season ? f.name : (art?.title ?? f.name)
        // Sous l'affiche : le nom, sauf sur une affiche reconnue (le titre y est) ; toujours pour une saison.
        MediaCard(title: f.name, image: art?.poster, icon: "folder.fill", marker: art?.poster != nil ? "folder.fill" : nil,
                  below: details || season || art?.poster == nil ? title : nil, action: action)
            .task(id: f.ref) {
                guard Catalog.online else { return }
                if season { if let p = parents.last { art = await Catalog.series(p) } }
                else if Catalog.parse(f.name).year != nil {
                    let i = await Catalog.info(f.name, asSeries: false)
                    if i.poster != nil { art = i }
                } else if let p = parents.last, seriesParentRx.test(p) {
                    art = await Catalog.series(f.name)
                }
            }
    }
}

/// En-tête d'une série : affiche et titre.
struct SeriesHeader: View {
    let info: Catalog.Info
    let local: String?

    var body: some View {
        HStack(spacing: 14) {
            MediaArt(title: info.title, image: info.poster, local: local).frame(width: 92, height: 138)
            Text(info.title).font(AppFont.headlineSmall).displayTracking(24).foregroundStyle(Palette.onSurface).lineLimit(3)
                .accessibilityAddTraits(.isHeader)
            Spacer(minLength: 0)
        }
        .padding(.bottom, 4)
    }
}

/// Titre d'une saison, touché pour la déplier ; nombre d'épisodes et combien sont vus.
struct SeasonHeader: View {
    let title: String
    let count: Int?
    let seen: Int
    let open: Bool
    let toggle: () -> Void

    var body: some View {
        Button(action: toggle) {
            HStack {
                VStack(alignment: .leading, spacing: 2) {
                    Text(title).font(AppFont.titleMedium).foregroundStyle(Palette.onSurface)
                    if let count {
                        Text(seen > 0 ? trp("lan_episodes", count) + " · \(seen) ✓" : trp("lan_episodes", count))
                            .font(AppFont.bodySmall).foregroundStyle(Palette.muted)
                    }
                }
                Spacer()
                if count == nil { ProgressView() }
                else { Image(systemName: open ? "chevron.up" : "chevron.down").foregroundStyle(Palette.muted) }
            }
            .padding(.horizontal, 16).padding(.vertical, 14)
            .background(Palette.surfaceHigh, in: RoundedRectangle(cornerRadius: Radius.row))
            .contentShape(Rectangle())
        }
        .buttonStyle(PressStyle())
        .padding(.top, 6)
        .accessibilityAddTraits(.isHeader)
    }
}

/// Un épisode : son image (16:9) avec l'avancement, « S01E03 » ou son titre, durée, taille, format.
struct EpisodeRow: View {
    let v: LanFile
    let info: Catalog.Info
    let local: String?
    let watch: LanStore.Watch?
    let action: () -> Void

    var body: some View {
        let label: String = info.episode.map { n in
            info.episodeTitle.map { "\(n). \($0)" } ?? String(format: "S%02dE%02d", info.season ?? 0, n)
        } ?? info.title
        let sub = [LanText.runtime(v.duration), v.size.flatMap { $0 > 0 ? LanText.size($0) : nil },
                   Lan.ext(v.name).isEmpty ? nil : Lan.ext(v.name).uppercased()].compactMap { $0 }
        Button(action: action) {
            HStack(spacing: 12) {
                MediaArt(title: "", image: info.still ?? v.thumb, wide: true, local: local)
                    .frame(width: 140, height: 140 * 9 / 16)
                    .overlay(alignment: .bottom) { if let p = watch?.progress { WatchStrip(value: p).padding(6) } }
                    .overlay(alignment: .topTrailing) { if watch?.finished == true { SeenMark() } }
                VStack(alignment: .leading, spacing: 2) {
                    Text(label).font(AppFont.titleSmall).lineLimit(2).multilineTextAlignment(.leading)
                        .foregroundStyle(watch?.finished == true ? Palette.muted : Palette.onSurface)
                    if !sub.isEmpty { Text(sub.joined(separator: " · ")).font(AppFont.bodySmall).foregroundStyle(Palette.muted) }
                }
                .frame(maxWidth: .infinity, alignment: .leading)
            }
            .padding(.vertical, 4)
            .contentShape(Rectangle())
        }
        .buttonStyle(PressStyle())
    }
}

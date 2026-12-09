import SwiftUI

// Films et séries des abonnements IPTV (Xtream), dans l'écran « Chaînes » (puces Chaînes / Films / Séries).
// Port de `ui/XtreamCatalog.kt` ; les « Films libres » (FreeFilms.swift) y figurent aussi quand la source est ajoutée,
// comme sur Android.

/// Un film ou une série d'un des comptes (ou un film libre), pour la mosaïque.
struct VodItem: Identifiable, Hashable {
    let account: Xtream.Account?
    let movie: Xtream.Movie?
    let series: Xtream.Series?
    let free: FreeMovie?

    var name: String { free?.title ?? movie?.name ?? series?.name ?? "" }
    var image: String? { free?.poster ?? movie?.poster ?? series?.cover }
    var rating: Double? { movie?.rating ?? series?.rating }
    var isSeries: Bool { series != nil }
    var id: String {
        if let free { return "free-" + free.id }
        let k = account?.key ?? ""
        if let movie { return k + "m" + movie.id }
        return k + "s" + (series?.id ?? "")
    }
    /// Clé de catégorie : compte + genre (les identifiants de catégorie ne valent que pour leur compte).
    var categoryKey: String? {
        if let free { return "free|" + free.category }
        guard let a = account else { return nil }
        if let c = movie?.category { return a.key + "|m" + c }
        if let c = series?.category { return a.key + "|s" + c }
        return nil
    }
}

/// Films ou séries ([kind]) des abonnements, en mur d'affiches : catégories du fournisseur (puces gérées par l'écran
/// Chaînes, rendues par [onCategories]), recherche, et une série ouvre ses saisons et épisodes.
struct XtreamCatalog: View {
    @EnvironmentObject var cast: CastController
    let kind: Xtream.Kind
    let accounts: [Xtream.Account]
    var includeFree = false
    let query: String
    let category: String?
    let onCategories: ([String]) -> Void
    let onClose: () -> Void

    @State private var loaded: (items: [VodItem], names: [String: String])?
    @State private var attempt = 0
    @State private var open: VodItem?

    var body: some View {
        Group {
            if let l = loaded {
                let shown = filtered(l)
                if l.items.isEmpty {
                    VStack(spacing: 12) {
                        Text(tr("xtream_empty")).font(AppFont.bodyMedium).foregroundStyle(Palette.muted).multilineTextAlignment(.center)
                        BigButton(text: tr("web_retry"), icon: "arrow.clockwise", kind: .tonal) { attempt += 1 }
                    }
                    .padding(Metrics.edge).padding(.top, 24)
                } else if shown.isEmpty {
                    Text(tr("iptv_none_found")).font(AppFont.bodyMedium).foregroundStyle(Palette.muted).padding(Metrics.edge)
                } else {
                    LazyVGrid(columns: [GridItem(.adaptive(minimum: 104), spacing: Metrics.tileGap)], spacing: Metrics.tileGap) {
                        ForEach(shown) { v in VodTile(item: v) { tap(v) } }
                    }
                    .padding(.horizontal, Metrics.edge)
                }
            } else {
                VStack(spacing: 12) {
                    ProgressView().tint(Palette.amber)
                    Text(tr("xtream_loading")).font(AppFont.bodyMedium).foregroundStyle(Palette.muted)
                }
                .frame(maxWidth: .infinity).padding(.top, 32)
            }
        }
        .task(id: "\(kind.rawValue)|\(accounts.map { $0.key }.joined(separator: ","))|\(includeFree)|\(attempt)") { await load() }
        .sheet(item: $open) { v in
            if let a = v.account, let s = v.series {
                SeriesSheet(account: a, series: s, onPlayed: { open = nil; onClose() })
            }
        }
    }

    private func filtered(_ l: (items: [VodItem], names: [String: String])) -> [VodItem] {
        let q = Iptv.fold(query.trimmingCharacters(in: .whitespaces))
        return l.items.filter { v in
            (category == nil || v.categoryKey.flatMap { l.names[$0] } == category) && (q.isEmpty || Iptv.fold(v.name).contains(q))
        }
    }

    private func tap(_ v: VodItem) {
        if let f = v.free {
            cast.playNow(MediaItem(url: f.url, title: f.title, image: f.poster)); onClose()
        } else if let a = v.account, let m = v.movie {
            cast.playNow(Xtream.movieMedia(a, m)); onClose()
        } else {
            open = v
        }
    }

    /// Le catalogue (tous les comptes) et le nom de chaque catégorie, chargés une fois.
    private func load() async {
        loaded = nil
        var items: [VodItem] = []
        var names: [String: String] = [:]
        var order: [String] = []
        let fresh = attempt > 0
        for a in accounts {
            if kind == .movies {
                for c in (try? await Xtream.categories(a, .movies, fresh: fresh)) ?? [] { names[a.key + "|m" + c.id] = c.name }
                var ms = (try? await Xtream.movies(a, fresh: fresh)) ?? []
                // Nouveautés d'abord.
                ms.sort { $0.added > $1.added }
                items += ms.map { VodItem(account: a, movie: $0, series: nil, free: nil) }
            } else {
                for c in (try? await Xtream.categories(a, .series, fresh: fresh)) ?? [] { names[a.key + "|s" + c.id] = c.name }
                let ss = (try? await Xtream.series(a, fresh: fresh)) ?? []
                items += ss.map { VodItem(account: a, movie: nil, series: $0, free: nil) }
            }
        }
        if includeFree && kind == .movies {
            for g in FreeCatalog.genres { names["free|" + g.key] = g.label }
            items += FreeCatalog.movies.map { VodItem(account: nil, movie: nil, series: nil, free: $0) }
        }
        if Task.isCancelled { return }
        // Catégories : dans l'ordre du fournisseur, sans celles restées vides.
        var seen = Set<String>()
        for v in items { if let k = v.categoryKey, let n = names[k], seen.insert(n).inserted { order.append(n) } }
        loaded = (items, names)
        onCategories(order)
    }
}

/// Une affiche du mur (film ou série) : l'image 2:3, le titre dessous, la note s'il y en a une.
struct VodTile: View {
    let item: VodItem
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            VStack(alignment: .leading, spacing: 4) {
                ZStack {
                    Palette.surfaceHigh
                    Image(systemName: item.isSeries ? "rectangle.stack" : "film").font(.system(size: 22)).foregroundStyle(Palette.muted)
                    if item.image != nil { RemoteImage(url: item.image) }
                }
                .aspectRatio(2 / 3, contentMode: .fit)
                .clipShape(RoundedRectangle(cornerRadius: Radius.tile))
                .overlay(alignment: .topTrailing) {
                    if let r = item.rating {
                        Text(String(format: "★ %.1f", r)).font(AppFont.labelSmall).foregroundStyle(.white)
                            .padding(.horizontal, 6).padding(.vertical, 3)
                            .background(.black.opacity(0.6), in: Capsule()).padding(5)
                    }
                }
                Text(item.name).font(AppFont.labelMedium).foregroundStyle(Palette.onSurface).lineLimit(2)
                    .multilineTextAlignment(.leading)
                    .frame(maxWidth: .infinity, alignment: .leading)
            }
        }
        .buttonStyle(PressStyle())
        .accessibilityLabel(item.name)
    }
}

/// Une série : son affiche, son résumé, ses saisons (puces) et leurs épisodes ; toucher un épisode le lance.
struct SeriesSheet: View {
    @EnvironmentObject var cast: CastController
    let account: Xtream.Account
    let series: Xtream.Series
    let onPlayed: () -> Void

    @State private var info: Xtream.SeriesInfo?
    @State private var failed = false
    @State private var attempt = 0
    @State private var season: Int?

    var body: some View {
        AppSheet(title: series.name, large: true) {
            header
            if let si = info, !si.episodes.isEmpty {
                episodes(si)
            } else if failed {
                VStack(alignment: .leading, spacing: 8) {
                    Text(tr("xtream_error")).font(AppFont.bodyMedium).foregroundStyle(Palette.muted)
                    BigButton(text: tr("web_retry"), icon: "arrow.clockwise", kind: .tonal) { attempt += 1 }
                }
            } else {
                ProgressView().tint(Palette.amber).frame(maxWidth: .infinity).padding(.top, 24)
            }
        }
        .task(id: attempt) {
            failed = false
            do {
                let si = try await Xtream.seriesInfo(account, series)
                info = si
                failed = si.episodes.isEmpty
            } catch {
                failed = true
            }
        }
    }

    private var header: some View {
        HStack(alignment: .top, spacing: 14) {
            ZStack {
                Palette.surfaceHigh
                Image(systemName: "rectangle.stack").font(.system(size: 24)).foregroundStyle(Palette.muted)
                if series.cover != nil { RemoteImage(url: series.cover) }
            }
            .frame(width: 96, height: 144)
            .clipShape(RoundedRectangle(cornerRadius: Radius.tile))
            VStack(alignment: .leading, spacing: 6) {
                Text(series.name).font(AppFont.titleLarge).displayTracking(22).lineLimit(3)
                let meta = [series.year, series.rating.map { String(format: "★ %.1f", $0) }].compactMap { $0 }.joined(separator: " · ")
                if !meta.isEmpty { Text(meta).font(AppFont.bodyMedium).foregroundStyle(Palette.muted) }
                if let plot = info?.plot ?? series.plot {
                    Text(plot).font(AppFont.bodySmall).foregroundStyle(Palette.muted).lineLimit(6)
                }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
        }
        .padding(.bottom, Metrics.stack)
    }

    @ViewBuilder
    private func episodes(_ si: Xtream.SeriesInfo) -> some View {
        let seasons = si.episodes.map(\.season).reduce(into: [Int]()) { if !$0.contains($1) { $0.append($1) } }
        let current = season ?? seasons.first
        let medias = Xtream.episodeMedias(account, series, si)
        if seasons.count > 1 {
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: Metrics.chipGap) {
                    ForEach(seasons, id: \.self) { n in
                        Chip(label: tr("lan_season", n), selected: n == current) { season = n }
                    }
                }
                .padding(.horizontal, Metrics.sheetEdge)
            }
            .padding(.horizontal, -Metrics.sheetEdge)
            .padding(.bottom, Metrics.chipGap)
        }
        ForEach(si.episodes.indices.filter { si.episodes[$0].season == current }, id: \.self) { i in
            let e = si.episodes[i]
            Button {
                if medias.indices.contains(i) { cast.playNow(medias[i]); onPlayed() }
            } label: {
                HStack(spacing: 12) {
                    ZStack {
                        Palette.surfaceHighest
                        Image(systemName: "play.fill").foregroundStyle(Palette.amber)
                        if e.image != nil { RemoteImage(url: e.image) }
                    }
                    .frame(width: 112, height: 63)
                    .clipShape(RoundedRectangle(cornerRadius: Radius.badge))
                    VStack(alignment: .leading, spacing: 2) {
                        Text(tr("browser_next_episode", e.number)).font(AppFont.labelMedium).foregroundStyle(Palette.amber)
                        if !e.title.isEmpty {
                            Text(e.title).font(AppFont.bodyMedium).foregroundStyle(Palette.onSurface).lineLimit(2)
                                .multilineTextAlignment(.leading)
                        }
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                }
                .padding(8)
                .background(Palette.surface, in: RoundedRectangle(cornerRadius: Radius.row))
            }
            .buttonStyle(PressStyle())
        }
    }
}

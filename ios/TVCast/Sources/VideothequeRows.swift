import SwiftUI

/// La vidéothèque sur l'accueil (`ui/VideothequeRows.kt`) : ajoutés récemment, films, séries, genres, au hasard,
/// autres vidéos. Un toucher ouvre la fiche (résumé, grand bouton « Lire ») ; « Tout voir » ouvre la rangée en grille.
/// À insérer dans l'accueil (VStack de RegularHome), là où vont les rangées des sources.
struct VideothequeRows: View {
    @EnvironmentObject var cast: CastController
    @ObservedObject private var lib = Videotheque.shared
    @ObservedObject private var store = LanStore.shared
    @ObservedObject private var profiles = Profiles.shared
    @State private var detail: LibDetail?
    @State private var full: Videotheque.Row?

    private static let rowMax = 20

    var body: some View {
        // Les rangées ne dépendent que de ce qui est vu ou pas (le « déjà vu » sort des récents) et du profil.
        let rows = lib.homeRows(store.watched)
        VStack(alignment: .leading, spacing: Metrics.section) {
            if rows.isEmpty && lib.scanning && lib.roots.contains(where: \.on) {
                HStack(spacing: 10) {
                    ProgressView()
                    Text(tr("home_lib_scanning")).font(AppFont.bodyMedium).foregroundStyle(Palette.muted)
                }
                .padding(.horizontal, Metrics.edge)
            }
            ForEach(rows) { row in
                VStack(alignment: .leading, spacing: 0) {
                    SectionTitle(row.title, action: row.tiles.count > Self.rowMax ? tr("home_see_all") : nil) { full = row }
                    ScrollView(.horizontal, showsIndicators: false) {
                        LazyHStack(alignment: .top, spacing: Metrics.tileGap) {
                            ForEach(row.tiles.prefix(Self.rowMax)) { t in
                                card(t).frame(width: LanTiles.card)
                            }
                            if row.tiles.count > Self.rowMax {
                                Button { full = row } label: {
                                    VStack(spacing: 6) {
                                        Image(systemName: "square.grid.2x2").font(.system(size: 22))
                                        Text(tr("home_see_all")).font(AppFont.labelLarge)
                                    }
                                    .foregroundStyle(Palette.amber)
                                    .frame(width: LanTiles.card, height: LanTiles.card * 3 / 2)
                                    .background(Palette.surfaceHigh, in: RoundedRectangle(cornerRadius: Radius.tile))
                                }
                                .buttonStyle(PressStyle())
                            }
                        }
                        .padding(.horizontal, Metrics.edge)
                    }
                }
            }
        }
        .task { lib.refresh() }
        .sheet(item: $detail) { d in DetailSheet(d: d) }
        .fullScreenCover(item: $full) { r in VideothequeGrid(row: r) }
    }

    private func card(_ t: Videotheque.Tile) -> some View {
        MediaCard(title: t.title, image: t.poster, icon: t.isSeries ? "rectangle.stack" : "film",
                  seen: lib.seen(t, store.watched)) {
            detail = LibDetail.of(t, cast: cast)
        }
    }
}

/// Toute une rangée en grille (« Tout voir »), plein écran.
struct VideothequeGrid: View {
    let row: Videotheque.Row
    @EnvironmentObject var cast: CastController
    @Environment(\.dismiss) private var dismiss
    @ObservedObject private var store = LanStore.shared
    @ObservedObject private var nav = Nav.shared
    @State private var detail: LibDetail?

    var body: some View {
        VStack(spacing: 0) {
            HStack(spacing: 4) {
                Button { dismiss() } label: {
                    Image(systemName: "chevron.left").font(.system(size: 18, weight: .semibold)).frame(width: 44, height: 44)
                }
                .accessibilityLabel(tr("cd_back"))
                Text(row.title).font(AppFont.titleLarge).displayTracking(22).lineLimit(1)
                Spacer()
            }
            .foregroundStyle(Palette.onSurface)
            .padding(.horizontal, 8)
            ScrollView {
                LazyVGrid(columns: LanTiles.grid, spacing: Metrics.tileGap) {
                    ForEach(row.tiles) { t in
                        MediaCard(title: t.title, image: t.poster, icon: t.isSeries ? "rectangle.stack" : "film",
                                  seen: Videotheque.shared.seen(t, store.watched)) {
                            detail = LibDetail.of(t, cast: cast)
                        }
                    }
                }
                .padding(.horizontal, Metrics.edge)
                .padding(.bottom, 24)
            }
        }
        .background(Palette.background.ignoresSafeArea())
        // « Lire » (ou les épisodes) mène ailleurs : la grille se ferme pour ne pas rester par-dessus.
        .onChange(of: nav.tab) { _, _ in dismiss() }
        .onChange(of: nav.showNetwork) { _, on in if on { dismiss() } }
        .sheet(item: $detail) { d in DetailSheet(d: d) }
    }
}

/// « Mes vidéos » dans l'écran Sources : les dossiers du réseau qui remplissent l'accueil, un interrupteur chacun,
/// « Actualiser » et « Retirer ». À insérer dans SourcesSheet (sous « Les tiennes »).
struct VideothequeSources: View {
    @ObservedObject private var lib = Videotheque.shared
    var onAdd: () -> Void = { Nav.shared.showNetwork = true }

    var body: some View {
        VStack(alignment: .leading, spacing: Metrics.stack) {
            Text(tr("sources_videos")).font(AppFont.titleSmall).foregroundStyle(Palette.amber).padding(.top, 12)
            Text(tr("sources_videos_sub")).font(AppFont.bodySmall).foregroundStyle(Palette.muted)
            if lib.roots.isEmpty {
                Text(tr("sources_videos_empty")).font(AppFont.bodyMedium).foregroundStyle(Palette.muted).padding(.vertical, 4)
            }
            ForEach(lib.roots) { r in
                SwitchRow(icon: r.ref.isEmpty ? (r.kind == .mediaServer ? "server.rack" : "desktopcomputer") : "folder",
                          title: r.title, sub: r.deviceName + " · " + tr("sources_videos_count", lib.count(r)),
                          on: Binding(get: { r.on }, set: { lib.setOn(r.key, $0) }))
                    .padding(.horizontal, 14)
                    .background(Palette.surface, in: RoundedRectangle(cornerRadius: Radius.card))
                    .contextMenu {
                        Button(role: .destructive) { lib.remove(r.key) } label: { Label(tr("sources_videos_remove"), systemImage: "trash") }
                    }
            }
            HStack(spacing: 16) {
                Button { onAdd() } label: { Label(tr("sources_videos_add"), systemImage: "plus") }
                if !lib.roots.isEmpty {
                    Button { lib.refresh(force: true) } label: { Label(tr("sources_videos_refresh"), systemImage: "arrow.clockwise") }
                        .disabled(lib.scanning)
                }
                if lib.scanning { ProgressView().controlSize(.small) }
            }
            .font(AppFont.labelLarge)
            .padding(.top, 4)
        }
    }
}

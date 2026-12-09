import SwiftUI

/// L'onglet Rechercher (présent seulement avec une source active) : mur d'affiches, genres, « Au hasard », recherche.
struct SearchScreen: View {
    @State private var query = ""
    @State private var genre: String?
    @State private var chosen: FreeMovie?
    @FocusState private var focused: Bool

    private var results: [FreeMovie] {
        let q = query.trimmingCharacters(in: .whitespaces).folding(options: [.caseInsensitive, .diacriticInsensitive], locale: nil)
        return FreeCatalog.movies.filter { m in
            (genre == nil || m.category == genre) &&
            (q.isEmpty || m.name.folding(options: [.caseInsensitive, .diacriticInsensitive], locale: nil).contains(q))
        }
    }

    var body: some View {
        VStack(spacing: 0) {
            HStack(spacing: 10) {
                Image(systemName: "magnifyingglass").foregroundStyle(Palette.muted)
                TextField(tr("search_hint"), text: $query)
                    .focused($focused)
                    .submitLabel(.search)
                    .autocorrectionDisabled()
                if !query.isEmpty {
                    Button { query = "" } label: { Image(systemName: "xmark.circle.fill").foregroundStyle(Palette.muted) }
                        .accessibilityLabel(tr("cd_clear"))
                }
            }
            .font(AppFont.bodyLarge)
            .padding(.horizontal, 16).frame(height: 48)
            .background(Palette.surfaceHigh.opacity(0.9), in: Capsule())
            .padding(.horizontal, Metrics.edge).padding(.top, 4)

            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: Metrics.chipGap) {
                    Chip(label: tr("lan_random"), icon: "shuffle", selected: false) {
                        chosen = results.randomElement()
                    }
                    Chip(label: tr("xtream_all"), selected: genre == nil) { genre = nil }
                    ForEach(FreeCatalog.genres, id: \.key) { g in
                        Chip(label: g.label, selected: genre == g.key) { genre = genre == g.key ? nil : g.key }
                    }
                }
                .padding(.horizontal, Metrics.edge).padding(.vertical, 10)
            }

            ScrollView {
                if results.isEmpty {
                    Text(tr("search_none")).font(AppFont.bodyLarge).foregroundStyle(Palette.muted).padding(.top, 40)
                } else {
                    LazyVGrid(columns: [GridItem(.adaptive(minimum: 104), spacing: Metrics.tileGap)], spacing: Metrics.tileGap) {
                        ForEach(results) { m in
                            Button { chosen = m } label: {
                                Poster(url: m.poster, title: m.name).frame(maxWidth: .infinity)
                            }
                            .buttonStyle(PressStyle())
                        }
                    }
                    .padding(.horizontal, Metrics.edge)
                }
            }
            .scrollDismissesKeyboard(.immediately)
            .contentMargins(.bottom, Metrics.tabBarSpace, for: .scrollContent)
        }
        .sheet(item: $chosen) { m in FreeMovieSheet(movie: m) }
    }
}

/// Pastille de filtre (genres, tri) : pleine quand elle est choisie.
struct Chip: View {
    let label: String
    var icon: String?
    var selected: Bool
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            HStack(spacing: 6) {
                if let icon { Image(systemName: icon).font(.system(size: 13, weight: .semibold)) }
                Text(label).font(AppFont.labelLarge).lineLimit(1)
            }
            .padding(.horizontal, 14).frame(height: 34)
            .foregroundStyle(selected ? Palette.onSecondaryContainer : Palette.onSurface)
            .background(selected ? Palette.secondaryContainer : Palette.surfaceHigh.opacity(0.9), in: Capsule())
            .overlay(Capsule().strokeBorder(selected ? .clear : Palette.outlineVariant, lineWidth: 1))
        }
        .buttonStyle(PressStyle())
        .accessibilityAddTraits(selected ? .isSelected : [])
    }
}

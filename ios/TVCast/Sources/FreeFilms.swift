import SwiftUI
import TVCastKit

/// Catalogue « Films libres » (core/src/main/assets/free-catalog.json, même fichier que l'appli Android) :
/// films ouverts de la Blender Foundation et longs métrages du domaine public d'Internet Archive.
struct FreeMovie: Decodable, Identifiable, Hashable {
    let id: String
    let name: String
    let year: Int?
    let category: String
    let poster: String?
    let url: String
    let dur: Int?
    let plot: String?

    var title: String { year.map { "\(name) (\($0))" } ?? name }
}

enum FreeCatalog {
    static let movies: [FreeMovie] = {
        struct Root: Decodable { let movies: [FreeMovie] }
        guard let u = Bundle.main.url(forResource: "free-catalog", withExtension: "json"),
              let d = try? Data(contentsOf: u), let r = try? JSONDecoder().decode(Root.self, from: d) else { return [] }
        return r.movies
    }()

    /// Genres dans l'ordre de l'appli Android, avec leur nom traduit.
    static let genres: [(key: String, label: String)] = [
        ("blender", tr("free_cat_blender")), ("classic", tr("free_cat_classic")), ("comedy", tr("free_cat_comedy")),
        ("noir", tr("free_cat_noir")), ("horror", tr("free_cat_horror")), ("scifi", tr("free_cat_scifi")),
        ("western", tr("free_cat_western")), ("adventure", tr("free_cat_adventure")), ("drama", tr("free_cat_drama")),
        ("animation", tr("free_cat_animation")),
    ]
}

/// Rangées d'affiches par genre.
struct FreeFilmsSection: View {
    @State private var chosen: FreeMovie?

    var body: some View {
        VStack(alignment: .leading, spacing: 14) {
            Text(tr("free_title")).font(.title3.weight(.semibold))
            ForEach(FreeCatalog.genres, id: \.key) { g in
                let list = FreeCatalog.movies.filter { $0.category == g.key }
                if !list.isEmpty {
                    VStack(alignment: .leading, spacing: 8) {
                        Text(g.label).font(.subheadline).foregroundStyle(Palette.muted)
                        ScrollView(.horizontal, showsIndicators: false) {
                            LazyHStack(spacing: 10) {
                                ForEach(list) { m in
                                    Button { chosen = m } label: { Poster(url: m.poster, title: m.name) }
                                        .buttonStyle(.plain)
                                }
                            }
                        }
                    }
                }
            }
        }
        .sheet(item: $chosen) { m in FreeMovieSheet(movie: m) }
    }
}

struct Poster: View {
    let url: String?
    let title: String

    var body: some View {
        AsyncImage(url: url.flatMap(URL.init(string:))) { img in
            img.resizable().aspectRatio(contentMode: .fill)
        } placeholder: {
            ZStack {
                Palette.surfaceHigh
                Text(title).font(.caption).multilineTextAlignment(.center).padding(6).foregroundStyle(Palette.muted)
            }
        }
        .frame(width: 104, height: 156)
        .clipShape(RoundedRectangle(cornerRadius: 10))
        .accessibilityLabel(title)
    }
}

/// Fiche d'un film : affiche, résumé, lire sur la télé ou sur le téléphone.
struct FreeMovieSheet: View {
    @EnvironmentObject var cast: CastController
    @Environment(\.dismiss) private var dismiss
    let movie: FreeMovie
    @State private var phone = false
    @State private var showTvs = false

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 16) {
                HStack(alignment: .top, spacing: 14) {
                    Poster(url: movie.poster, title: movie.name)
                    VStack(alignment: .leading, spacing: 6) {
                        Text(movie.name).font(.title3.weight(.semibold))
                        Text([movie.year.map(String.init), movie.dur.map { "\($0 / 60) min" }].compactMap { $0 }.joined(separator: " · "))
                            .font(.subheadline).foregroundStyle(Palette.muted)
                    }
                }
                Button {
                    if cast.selected == nil { showTvs = true; return }
                    cast.cast(url: movie.url, title: movie.title)
                    dismiss()
                } label: {
                    Label(cast.selected.map { tr("action_cast_to", $0.name) } ?? tr("tv_choose"), systemImage: "tv")
                        .frame(maxWidth: .infinity).padding(.vertical, 6)
                }
                .buttonStyle(.borderedProminent)
                Button { phone = true } label: {
                    Label(tr("phone_play_here"), systemImage: "iphone").frame(maxWidth: .infinity).padding(.vertical, 6)
                }
                .buttonStyle(.bordered)
                if let p = movie.plot { Text(p).font(.body).foregroundStyle(Palette.onSurface) }
            }
            .padding(20)
        }
        .background(Palette.background.ignoresSafeArea())
        .presentationDetents([.medium, .large])
        .fullScreenCover(isPresented: $phone) { PhoneVideo(url: movie.url, headers: [:]) }
        .sheet(isPresented: $showTvs) { TvPicker() }
    }
}

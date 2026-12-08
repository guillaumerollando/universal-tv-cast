import SwiftUI
import TVCastKit

@main
struct TVCastApp: App {
    @StateObject private var cast = CastController()
    /// Captures d'écran automatiques (build « verifier ») : « -tab 1 » ouvre directement le navigateur.
    @State private var tab = Int(UserDefaults.standard.string(forKey: "tab") ?? "") ?? 0

    var body: some Scene {
        WindowGroup {
            TabView(selection: $tab) {
                HomeView().tabItem { Label(tr("tab_home"), systemImage: "house") }.tag(0)
                BrowserView().tabItem { Label(tr("tab_browser"), systemImage: "globe") }.tag(1)
                SettingsView().tabItem { Label(tr("settings_title"), systemImage: "gearshape") }.tag(2)
            }
                .environmentObject(cast)
                .preferredColorScheme(.dark)
                .tint(Palette.amber)
                .task { await Demo.run(cast) }
        }
    }
}

struct HomeView: View {
    @EnvironmentObject var cast: CastController
    @State private var link = ""
    @State private var showTvs = Demo.screen == "tvs"
    @State private var demoFilm: FreeMovie? = Demo.screen == "film" ? FreeCatalog.movies.first : nil
    @State private var demoNetwork = Demo.screen == "network"

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 16) {
                    TvButton { showTvs = true }

                    if cast.nowTitle != nil { RemoteCard() }

                    VStack(alignment: .leading, spacing: 10) {
                        Text(tr("home_link")).font(.headline)
                        TextField(tr("ios_link_placeholder"), text: $link)
                            .textInputAutocapitalization(.never)
                            .autocorrectionDisabled()
                            .keyboardType(.URL)
                            .padding(12)
                            .background(Palette.surfaceHigh, in: RoundedRectangle(cornerRadius: 12))
                        Text(tr("link_dialog_note")).font(.footnote).foregroundStyle(Palette.muted)
                        Button {
                            let url = link.trimmingCharacters(in: .whitespacesAndNewlines)
                            guard !url.isEmpty else { return }
                            if cast.selected == nil { showTvs = true; return }
                            cast.cast(url: url, title: Media.titleFromUrl(url))
                        } label: {
                            Label(tr("intent_cast_label"), systemImage: "tv")
                                .frame(maxWidth: .infinity)
                                .padding(.vertical, 6)
                        }
                        .buttonStyle(.borderedProminent)
                        .disabled(link.trimmingCharacters(in: .whitespaces).isEmpty || cast.busy)
                    }
                    .padding(16)
                    .background(Palette.surface, in: RoundedRectangle(cornerRadius: 18))

                    if let e = cast.error {
                        Text(e).font(.callout).foregroundStyle(Palette.error)
                            .padding(12)
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .background(Palette.surface, in: RoundedRectangle(cornerRadius: 12))
                    }

                    ResumeSection { showTvs = true }

                    PhotosButton { showTvs = true }

                    NetworkButton()

                    FreeFilmsSection()
                }
                .padding(16)
            }
            .background(Palette.background.ignoresSafeArea())
            .navigationTitle(tr("app_name"))
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    Button { showTvs = true } label: { Image(systemName: "tv.badge.wifi") }
                        .accessibilityLabel(tr("cd_choose_tv"))
                }
            }
            .sheet(isPresented: $showTvs) { TvPicker() }
            .sheet(item: $demoFilm) { m in FreeMovieSheet(movie: m) }
            .navigationDestination(isPresented: $demoNetwork) { NetworkView() }
            .onAppear { if cast.selected == nil && !UserDefaults.standard.bool(forKey: "captures") { showTvs = true } }
        }
    }
}

/// Bouton « télé choisie » en haut de l'accueil.
struct TvButton: View {
    @EnvironmentObject var cast: CastController
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            HStack(spacing: 12) {
                Image(systemName: "tv").font(.title2).foregroundStyle(Palette.amber)
                VStack(alignment: .leading, spacing: 2) {
                    Text(cast.selected?.name ?? tr("tv_choose")).font(.headline).foregroundStyle(Palette.onSurface)
                    if let tv = cast.selected {
                        Text(tv.subtitle)
                            .font(.footnote).foregroundStyle(Palette.muted)
                    }
                }
                Spacer()
                Image(systemName: "chevron.right").foregroundStyle(Palette.muted)
            }
            .padding(16)
            .background(Palette.surface, in: RoundedRectangle(cornerRadius: 18))
        }
        .buttonStyle(.plain)
    }
}

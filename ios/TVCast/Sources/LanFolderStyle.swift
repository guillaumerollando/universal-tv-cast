import SwiftUI

/// Icônes et couleurs proposées pour un favori du réseau (`ui/FolderStyle.kt`).
enum FolderStyle {
    /// Une icône : clé enregistrée, symbole, nom pour l'accessibilité.
    struct Icon: Hashable { let key: String; let symbol: String; let label: String }

    static let icons: [Icon] = [
        Icon(key: "folder", symbol: "folder.fill", label: "fav_icon_folder"),
        Icon(key: "movie", symbol: "film", label: "fav_icon_movie"),
        Icon(key: "series", symbol: "tv", label: "fav_icon_series"),
        Icon(key: "videos", symbol: "play.rectangle.on.rectangle", label: "fav_icon_videos"),
        Icon(key: "kids", symbol: "figure.and.child.holdinghands", label: "fav_icon_kids"),
        Icon(key: "music", symbol: "music.note", label: "fav_icon_music"),
        Icon(key: "photo", symbol: "photo", label: "fav_icon_photo"),
        Icon(key: "sport", symbol: "soccerball", label: "fav_icon_sport"),
        Icon(key: "star", symbol: "star.fill", label: "fav_icon_star"),
        Icon(key: "ambiance", symbol: "sparkles", label: "amb_title"),
        Icon(key: "radio", symbol: "radio", label: "amb_mood_myradio"),
    ]

    /// Couleurs proposées (la première, nil, est celle de l'appli) : la palette commune des tuiles.
    static let colors: [UInt32?] = [nil, 0xE53950, 0xF08A24, 0xF2C230, 0x13A86F, 0x16A3B8, 0x2F7BF5, 0x7C4DFF, 0xE0457B, 0x4E7396]

    /// Icône d'origine : un dossier, ou l'appareil entier (serveur multimédia, ordinateur).
    static func defaultIcon(_ f: LanStore.Folder) -> String {
        if !f.ref.isEmpty { return "folder.fill" }
        return f.kind == .mediaServer ? "server.rack" : "desktopcomputer"
    }

    static func icon(_ f: LanStore.Folder) -> String {
        icons.first { $0.key == f.icon }?.symbol ?? defaultIcon(f)
    }

    /// Couleur de la tuile sur l'accueil : celle choisie, sinon celle du réseau.
    static func color(_ f: LanStore.Folder) -> Color {
        f.color.map { Color(hex: $0) } ?? ActionColors.network
    }
}

/// Personnaliser un favori du réseau : son nom (celui du dossier par défaut), une icône et une couleur. Proposé à
/// l'ajout ([justAdded]) et à l'appui long sur le favori ; tout reste facultatif.
struct FolderStyleSheet: View {
    let folder: LanStore.Folder
    var justAdded = false
    @Environment(\.dismiss) private var dismiss
    @State private var name = ""
    @State private var icon: String?
    @State private var color: UInt32?
    @State private var ready = false

    var body: some View {
        let tint = color.map { Color(hex: $0) } ?? Palette.amber
        let symbol = FolderStyle.icons.first { $0.key == icon }?.symbol ?? FolderStyle.defaultIcon(folder)
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 14) {
                    // Aperçu de la tuile, comme sur l'accueil.
                    HStack(spacing: 12) {
                        Image(systemName: symbol).font(.system(size: 26)).foregroundStyle(tint)
                            .frame(width: 52, height: 52).background(tint.opacity(0.16), in: RoundedRectangle(cornerRadius: Radius.card))
                        Text(name.trimmingCharacters(in: .whitespaces).isEmpty ? folder.title : name)
                            .font(AppFont.titleMedium).lineLimit(2)
                    }
                    TextField(tr("fav_name"), text: $name)
                        .textInputAutocapitalization(.sentences)
                        .submitLabel(.done)
                        .padding(.horizontal, 14).frame(height: 52)
                        .background(Palette.surfaceHighest, in: RoundedRectangle(cornerRadius: Radius.row))
                        .onChange(of: name) { _, v in if v.count > 40 { name = String(v.prefix(40)) } }
                    Text(tr("fav_icon")).font(AppFont.labelLarge).foregroundStyle(Palette.muted)
                    FlowLayout(spacing: 8) {
                        ForEach(FolderStyle.icons, id: \.key) { it in
                            let on = icon == it.key || (icon == nil && it.key == "folder" && !folder.ref.isEmpty)
                            Button { icon = it.key } label: {
                                Image(systemName: it.symbol).font(.system(size: 20))
                                    .foregroundStyle(on ? tint : Palette.muted)
                                    .frame(width: 44, height: 44)
                                    .background(on ? tint.opacity(0.22) : Palette.surfaceHighest, in: RoundedRectangle(cornerRadius: Radius.tile))
                            }
                            .buttonStyle(PressStyle())
                            .accessibilityLabel(tr(it.label))
                            .accessibilityAddTraits(on ? .isSelected : [])
                        }
                    }
                    Text(tr("style_color")).font(AppFont.labelLarge).foregroundStyle(Palette.muted)
                    FlowLayout(spacing: 10) {
                        ForEach(FolderStyle.colors.indices, id: \.self) { n in
                            let c = FolderStyle.colors[n]
                            let on = c == color
                            Button { color = c } label: {
                                Circle().fill(c.map { Color(hex: $0) } ?? Palette.amber).frame(width: 34, height: 34)
                                    .overlay { if on { Circle().strokeBorder(Palette.onSurface, lineWidth: 3) } }
                                    .overlay { if on { Image(systemName: "checkmark").font(.system(size: 13, weight: .bold)).foregroundStyle(.white) } }
                            }
                            .buttonStyle(PressStyle())
                            .accessibilityAddTraits(on ? .isSelected : [])
                        }
                    }
                }
                .padding(Metrics.sheetEdge)
            }
            .background(Palette.surfaceLow.ignoresSafeArea())
            .navigationTitle(tr(justAdded ? "fav_added_title" : "fav_customize_title"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                // À l'ajout, le favori est déjà enregistré tel quel : seul « Enregistrer » a un sens.
                if !justAdded {
                    ToolbarItem(placement: .cancellationAction) { Button(tr("action_cancel")) { dismiss() } }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button(tr("action_save")) {
                        LanStore.shared.customizeFolder(folder.key, label: name, icon: icon, color: color)
                        dismiss()
                    }
                }
            }
        }
        .presentationDetents([.medium, .large])
        .presentationBackground(Palette.surfaceLow)
        .onAppear {
            guard !ready else { return }
            ready = true
            name = folder.name
            icon = folder.icon
            color = folder.color
        }
    }
}

/// Tuile d'un dossier favori sur l'accueil (« Mes favoris ») : à sa couleur, son icône et son nom. Un toucher ouvre
/// le dossier ; appui long : personnaliser, retirer.
struct FolderFavTile: View {
    let folder: LanStore.Folder
    @State private var styling = false

    var body: some View {
        Button { LanNav.shared.open(folder) } label: {
            FavTileFrame(label: folder.name, background: tileGradient(FolderStyle.color(folder))) {
                Image(systemName: FolderStyle.icon(folder)).font(.system(size: 22, weight: .semibold)).foregroundStyle(.white)
                    .padding(.bottom, 14)
            }
        }
        .buttonStyle(PressStyle())
        .accessibilityLabel(folder.name)
        .contextMenu {
            Button { styling = true } label: { Label(tr("fav_customize"), systemImage: "paintbrush") }
            Button(role: .destructive) { LanStore.shared.removeFolder(folder.key) } label: {
                Label(tr("cd_bookmark_remove"), systemImage: "star.slash")
            }
        }
        .sheet(isPresented: $styling) { FolderStyleSheet(folder: folder) }
    }
}

/// Les dossiers favoris, à mettre dans la rangée « Mes favoris » de l'accueil (dans son HStack).
struct FolderFavTiles: View {
    @ObservedObject private var store = LanStore.shared
    var body: some View {
        ForEach(Array(store.folders.reversed())) { f in FolderFavTile(folder: f) }
    }
}

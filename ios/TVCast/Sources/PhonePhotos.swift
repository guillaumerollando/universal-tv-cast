import SwiftUI
import PhotosUI
import UniformTypeIdentifiers
import TVCastKit

/// Vidéo choisie dans la photothèque, copiée dans un fichier temporaire que le relais sert à la télé.
struct PickedMovie: Transferable {
    let url: URL
    static var transferRepresentation: some TransferRepresentation {
        FileRepresentation(contentType: .movie) { m in SentTransferredFile(m.url) } importing: { received in
            let dir = FileManager.default.temporaryDirectory.appendingPathComponent("envoi", isDirectory: true)
            try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
            let dest = dir.appendingPathComponent(String(UUID().uuidString.prefix(8)) + "-" + received.file.lastPathComponent)
            try FileManager.default.copyItem(at: received.file, to: dest)
            return PickedMovie(url: dest)
        }
    }
}

/// L'album (comme Android) : une vidéo seule se lit comme une vidéo ; des photos font un diaporama.
enum AlbumImport {
    @MainActor
    static func open(_ picked: [PhotosPickerItem], cast: CastController) async {
        // Une vidéo seule : envoyée telle quelle.
        if picked.count == 1, let v = picked.first, v.supportedContentTypes.contains(where: { $0.conforms(to: .movie) }),
           let movie = try? await v.loadTransferable(type: PickedMovie.self) {
            let ext = movie.url.pathExtension.lowercased()
            cast.playNow(MediaItem(url: movie.url.absoluteString, title: movie.url.deletingPathExtension().lastPathComponent,
                                   filePath: movie.url.path, mime: ext == "mov" ? "video/quicktime" : "video/mp4"))
            return
        }
        // Des photos : converties en JPEG (les télés ne lisent pas le HEIC), puis diaporama.
        var paths: [String] = []
        let dir = FileManager.default.temporaryDirectory.appendingPathComponent("envoi", isDirectory: true)
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        for item in picked where !item.supportedContentTypes.contains(where: { $0.conforms(to: .movie) }) {
            guard let data = try? await item.loadTransferable(type: Data.self), let img = UIImage(data: data),
                  let jpeg = fitted(img).jpegData(compressionQuality: 0.88) else { continue }
            let dest = dir.appendingPathComponent(String(UUID().uuidString.prefix(8)) + ".jpg")
            if (try? jpeg.write(to: dest)) != nil { paths.append(dest.path) }
        }
        guard !paths.isEmpty else { return }
        cast.openPhotos(paths)
        Nav.shared.tab = .player
    }

    /// Ramène la photo à la taille d'une télé 4K au plus (les très grandes images font échouer certaines télés).
    static func fitted(_ img: UIImage, max side: CGFloat = 3840) -> UIImage {
        let s = img.size
        let scale = min(1, side / max(s.width, s.height))
        guard scale < 1 else { return img }
        let size = CGSize(width: s.width * scale, height: s.height * scale)
        let format = UIGraphicsImageRendererFormat()
        format.scale = 1
        return UIGraphicsImageRenderer(size: size, format: format).image { _ in img.draw(in: CGRect(origin: .zero, size: size)) }
    }
}

/// « Colle un lien » : une vidéo ou un direct (les listes de chaînes arrivent avec l'écran Chaînes).
struct LinkDialog: ViewModifier {
    @EnvironmentObject var nav: Nav
    @EnvironmentObject var cast: CastController
    @State private var text = ""

    func body(content: Content) -> some View {
        content.alert(tr("link_dialog_title"), isPresented: $nav.showLink) {
            TextField("https://…", text: $text)
                .textInputAutocapitalization(.never)
                .autocorrectionDisabled()
                .keyboardType(.URL)
            Button(tr("action_cancel"), role: .cancel) { text = "" }
            Button(tr("bookmark_open")) {
                let url = text.trimmingCharacters(in: .whitespacesAndNewlines)
                text = ""
                guard url.hasPrefix("http") else { return }
                // Fichier vidéo évident : il part tout de suite. Sinon, on regarde d'abord si c'est une liste de chaînes.
                if ["mp4", "mkv", "webm", "avi", "mov", "ts", "mp3", "m4v", "flv"].contains(URL(string: url)?.pathExtension.lowercased() ?? "") {
                    cast.playNow(MediaItem(url: url, title: Media.titleFromUrl(url)))
                    return
                }
                Task {
                    do { if try await IptvStore.shared.openFromLink(url) { return } } catch { cast.error = tr("iptv_err_load"); return }
                    cast.playNow(MediaItem(url: url, title: Media.titleFromUrl(url)))
                }
            }
        } message: {
            Text(tr("link_dialog_note"))
        }
    }
}

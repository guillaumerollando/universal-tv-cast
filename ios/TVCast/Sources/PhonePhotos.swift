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

/// Bouton « Photos et vidéos » : une vidéo part à la télé, plusieurs photos lancent un diaporama.
struct PhotosButton: View {
    @EnvironmentObject var cast: CastController
    @State private var items: [PhotosPickerItem] = []
    @State private var loading = false
    var onNeedTv: () -> Void

    var body: some View {
        PhotosPicker(selection: $items, maxSelectionCount: 50, matching: .any(of: [.images, .videos])) {
            HStack(spacing: 12) {
                Image(systemName: "photo.on.rectangle").font(.title2).foregroundStyle(Palette.teal)
                Text(tr("home_photos_short")).font(.headline).foregroundStyle(Palette.onSurface)
                Spacer()
                if loading { ProgressView() } else { Image(systemName: "chevron.right").foregroundStyle(Palette.muted) }
            }
            .padding(16)
            .background(Palette.surface, in: RoundedRectangle(cornerRadius: 18))
        }
        .onChange(of: items) { _, picked in
            guard !picked.isEmpty else { return }
            if cast.selected == nil { items = []; onNeedTv(); return }
            loading = true
            Task {
                defer { loading = false; items = [] }
                await send(picked)
            }
        }
    }

    private func send(_ picked: [PhotosPickerItem]) async {
        // Une vidéo : envoyée telle quelle.
        if let v = picked.first(where: { $0.supportedContentTypes.contains { $0.conforms(to: .movie) } }),
           let movie = try? await v.loadTransferable(type: PickedMovie.self) {
            let ext = movie.url.pathExtension.lowercased()
            cast.castFile(path: movie.url.path, mime: ext == "mov" ? "video/quicktime" : "video/mp4",
                          title: movie.url.deletingPathExtension().lastPathComponent)
            return
        }
        // Des photos : converties en JPEG (les télés ne lisent pas le HEIC), puis diaporama.
        var paths: [String] = []
        let dir = FileManager.default.temporaryDirectory.appendingPathComponent("envoi", isDirectory: true)
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        for item in picked {
            guard let data = try? await item.loadTransferable(type: Data.self), let img = UIImage(data: data),
                  let jpeg = Self.fitted(img).jpegData(compressionQuality: 0.88) else { continue }
            let dest = dir.appendingPathComponent(String(UUID().uuidString.prefix(8)) + ".jpg")
            if (try? jpeg.write(to: dest)) != nil { paths.append(dest.path) }
        }
        if !paths.isEmpty { cast.slideshow(paths) }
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

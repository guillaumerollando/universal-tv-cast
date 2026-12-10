import Foundation
import SwiftUI
import WidgetKit
import UniformTypeIdentifiers
import TVCastKit

/// Ce que l'appli partage avec l'extension de partage et les widgets (dossier commun du groupe d'applis).
enum AppGroup {
    static let id = "group.com.rollandostudio.universaltvcast"
    static var defaults: UserDefaults? { UserDefaults(suiteName: id) }

    /// Les vidéos à reprendre, pour le widget « Reprendre ».
    @MainActor private static var lastPublish = Date.distantPast

    @MainActor
    static func publishResume() {
        // L'avancement s'écrit souvent pendant la lecture : le widget est mis à jour au plus toutes les 30 s.
        guard Date().timeIntervalSince(lastPublish) > 30 else { return }
        lastPublish = Date()
        struct Item: Codable { let title: String; let url: String; let progress: Double; let host: String }
        let items = History.shared.resumable.prefix(6).map { Item(title: $0.title, url: $0.url, progress: $0.progress, host: Bookmark.host($0.url)) }
        if let data = try? JSONEncoder().encode(Array(items)) { defaults?.set(data, forKey: "widget_resume") }
        WidgetCenter.shared.reloadTimelines(ofKind: "resume")
    }

    /// Lien ouvert par l'appli (extension de partage, widgets, Contrechamp) : « universaltvcast://… ».
    @MainActor
    static func handle(_ url: URL, cast: CastController, nav: Nav) {
        guard url.scheme == "universaltvcast" else { return }
        let query = URLComponents(url: url, resolvingAgainstBaseURL: false)?.queryItems ?? []
        switch url.host {
        case "share": takeShare(cast: cast, nav: nav)
        case "photos": nav.pickPhotos = true
        case "resume":
            if let u = query.first(where: { $0.name == "url" })?.value, let it = History.shared.items.first(where: { $0.url == u }) {
                cast.playNow(MediaItem(url: it.url, title: it.title, headers: it.headers, image: it.image, startAt: it.position))
            } else { nav.tab = .home }
        case "title":
            // Contrechamp : « universaltvcast://title/movie/603 » ou « …/show/1396 » (identifiant TMDB). La fiche s'ouvre
            // si le titre est dans la vidéothèque ; sinon on passe à Rechercher.
            let parts = url.pathComponents.filter { $0 != "/" }
            if parts.count >= 2, let id = Int(parts[1]),
               let tile = Videotheque.shared.browse().first(where: { $0.first?.tmdb == id && $0.isSeries == (parts[0] == "show") }) {
                nav.openTitle = LibDetail.of(tile, cast: cast)
            } else {
                nav.tab = Library.shared.anySource || LanSearch.hasLan ? .search : .home
            }
        case "open":
            if let u = query.first(where: { $0.name == "url" })?.value { open(u, cast: cast, nav: nav) }
        default: break
        }
    }

    /// Ce que l'extension de partage a laissé (un lien, ou une vidéo copiée dans le dossier commun).
    @MainActor
    static func takeShare(cast: CastController, nav: Nav) {
        guard let d = defaults, let p = d.dictionary(forKey: "pending_share") as? [String: String] else { return }
        d.removeObject(forKey: "pending_share")
        if let f = p["file"] {
            let u = URL(fileURLWithPath: f)
            let mime = UTType(filenameExtension: u.pathExtension)?.preferredMIMEType ?? "video/mp4"
            cast.playNow(MediaItem(url: u.absoluteString, title: p["title"] ?? u.lastPathComponent, filePath: f, mime: mime), toTv: true)
        } else if let u = p["url"] {
            open(u, cast: cast, nav: nav)
        }
    }

    /// Une vidéo (fichier, flux) part sur la télé ; une page web s'ouvre dans le navigateur de l'appli, qui y repère
    /// la vidéo (comme « Caster sur la télé » d'Android).
    @MainActor
    static func open(_ u: String, cast: CastController, nav: Nav) {
        let ext = (URL(string: u)?.pathExtension ?? "").lowercased()
        if ["mp4", "m4v", "mov", "mkv", "webm", "avi", "ts", "m3u8", "mp3", "aac", "m4a"].contains(ext) {
            cast.playNow(MediaItem(url: u, title: Media.titleFromUrl(u)), toTv: true)
        } else {
            nav.browse(u)
        }
    }
}

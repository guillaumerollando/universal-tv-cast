import Foundation
import SwiftUI

/// Une vidéo regardée : de quoi la relancer là où on s'était arrêté (« Reprendre »).
struct HistoryItem: Codable, Identifiable, Hashable {
    var url: String
    var title: String
    var headers: [String: String]
    var image: String?
    var position: Double
    var duration: Double
    var date: Date
    var id: String { url }

    var progress: Double { duration > 0 ? min(1, position / duration) : 0 }
}

/// Historique local (rien ne quitte le téléphone), 30 vidéos au plus, la plus récente d'abord.
@MainActor
final class History: ObservableObject {
    static let shared = History()
    @Published private(set) var items: [HistoryItem] = []
    /// Chaque profil a son « Reprendre ».
    private var key: String { Profiles.shared.key("history") }

    init() {
        load()
        Profiles.shared.onSwitch { [weak self] in self?.load() }
    }

    private func load() {
        items = UserDefaults.standard.data(forKey: key).flatMap { try? JSONDecoder().decode([HistoryItem].self, from: $0) } ?? []
    }

    func started(url: String, title: String, headers: [String: String], image: String?) {
        var it = items.first { $0.url == url } ?? HistoryItem(url: url, title: title, headers: headers, image: image, position: 0, duration: 0, date: Date())
        it.title = title
        it.headers = headers
        it.image = image ?? it.image
        it.date = Date()
        items.removeAll { $0.url == url }
        items.insert(it, at: 0)
        if items.count > 30 { items.removeLast(items.count - 30) }
        save()
    }

    /// Position atteinte (appelée régulièrement pendant la lecture, et à l'arrêt).
    func progress(url: String, position: Double, duration: Double) {
        guard let i = items.firstIndex(where: { $0.url == url }), position > 5 else { return }
        items[i].position = position
        if duration > 0 { items[i].duration = duration }
        save()
    }

    func remove(_ url: String) { items.removeAll { $0.url == url }; save() }

    /// « Effacer l'historique de lecture ».
    func clear() { items = []; save() }

    /// À reprendre : commencées, pas finies (moins de 95 %).
    var resumable: [HistoryItem] { items.filter { $0.position > 30 && ($0.duration == 0 || $0.progress < 0.95) } }

    private func save() {
        if let d = try? JSONEncoder().encode(items) { UserDefaults.standard.set(d, forKey: key) }
        AppGroup.publishResume()
    }
}

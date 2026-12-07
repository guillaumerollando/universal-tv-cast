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
    private let key = "history"

    init() {
        if let d = UserDefaults.standard.data(forKey: key), let v = try? JSONDecoder().decode([HistoryItem].self, from: d) { items = v }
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

    /// À reprendre : commencées, pas finies (moins de 95 %).
    var resumable: [HistoryItem] { items.filter { $0.position > 30 && ($0.duration == 0 || $0.progress < 0.95) } }

    private func save() {
        if let d = try? JSONEncoder().encode(items) { UserDefaults.standard.set(d, forKey: key) }
    }
}

/// Rangée « Reprendre » de l'accueil.
struct ResumeSection: View {
    @EnvironmentObject var cast: CastController
    @ObservedObject var history = History.shared
    var onNeedTv: () -> Void

    var body: some View {
        if !history.resumable.isEmpty {
            VStack(alignment: .leading, spacing: 10) {
                Text(tr("home_resume")).font(.title3.weight(.semibold))
                ForEach(history.resumable.prefix(5)) { it in
                    Button {
                        if cast.selected == nil { onNeedTv(); return }
                        cast.cast(url: it.url, title: it.title, headers: it.headers, image: it.image, startAt: it.position)
                    } label: {
                        VStack(alignment: .leading, spacing: 6) {
                            Text(it.title).lineLimit(1).foregroundStyle(Palette.onSurface)
                            ProgressView(value: it.progress).tint(Palette.amber)
                        }
                        .padding(14)
                        .background(Palette.surface, in: RoundedRectangle(cornerRadius: 14))
                    }
                    .buttonStyle(.plain)
                    .contextMenu {
                        Button(role: .destructive) { history.remove(it.url) } label: { Text(tr("resume_remove")) }
                    }
                }
            }
        }
    }
}

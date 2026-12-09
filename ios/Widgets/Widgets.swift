import WidgetKit
import SwiftUI

/// Widgets de l'écran d'accueil (comme ceux d'Android) : « Reprendre » (les vidéos en cours, un toucher et elles
/// repartent) et « Photos et vidéos » (ouvre l'album pour caster). Les données viennent de l'appli (dossier commun).
@main
struct TVCastWidgets: WidgetBundle {
    var body: some Widget {
        ResumeWidget()
        PhotosWidget()
    }
}

private let group = "group.com.rollandostudio.universaltvcast"
private let amber = Color(red: 1, green: 0xB8 / 255, blue: 0x6B / 255)
private let night = Color(red: 0x0F / 255, green: 0x11 / 255, blue: 0x15 / 255)
private let pink = Color(red: 0xE0 / 255, green: 0x45 / 255, blue: 0x7B / 255)

struct ResumeEntry: TimelineEntry {
    struct Item: Codable, Hashable { let title: String; let url: String; let progress: Double; let host: String }
    let date: Date
    let items: [Item]
}

struct ResumeProvider: TimelineProvider {
    func load() -> [ResumeEntry.Item] {
        guard let d = UserDefaults(suiteName: group)?.data(forKey: "widget_resume"),
              let v = try? JSONDecoder().decode([ResumeEntry.Item].self, from: d) else { return [] }
        return v
    }
    func placeholder(in context: Context) -> ResumeEntry {
        ResumeEntry(date: Date(), items: [.init(title: "Big Buck Bunny", url: "", progress: 0.4, host: "blender.org")])
    }
    func getSnapshot(in context: Context, completion: @escaping (ResumeEntry) -> Void) {
        let items = load()
        completion(items.isEmpty ? placeholder(in: context) : ResumeEntry(date: Date(), items: items))
    }
    func getTimeline(in context: Context, completion: @escaping (Timeline<ResumeEntry>) -> Void) {
        completion(Timeline(entries: [ResumeEntry(date: Date(), items: load())], policy: .never))
    }
}

struct ResumeWidget: Widget {
    var body: some WidgetConfiguration {
        StaticConfiguration(kind: "resume", provider: ResumeProvider()) { e in
            ResumeView(entry: e).containerBackground(night, for: .widget)
        }
        .configurationDisplayName(String(localized: "widget_name_resume"))
        .description(String(localized: "widget_desc_resume"))
        .supportedFamilies([.systemSmall, .systemMedium])
    }
}

struct ResumeView: View {
    @Environment(\.widgetFamily) private var family
    let entry: ResumeEntry

    var body: some View {
        let items = Array(entry.items.prefix(family == .systemSmall ? 1 : 3))
        VStack(alignment: .leading, spacing: 8) {
            Text(String(localized: "home_resume")).font(.system(size: 14, weight: .heavy)).foregroundStyle(amber)
            if items.isEmpty {
                Text(String(localized: "widget_empty")).font(.footnote).foregroundStyle(.white.opacity(0.7))
                Spacer(minLength: 0)
            }
            ForEach(items, id: \.self) { it in
                Link(destination: URL(string: "universaltvcast://resume?url=" + (it.url.addingPercentEncoding(withAllowedCharacters: .alphanumerics) ?? ""))!) {
                    VStack(alignment: .leading, spacing: 3) {
                        Text(it.title).font(.system(size: 13, weight: .semibold)).foregroundStyle(.white).lineLimit(1)
                        GeometryReader { g in
                            ZStack(alignment: .leading) {
                                Capsule().fill(.white.opacity(0.25))
                                Capsule().fill(amber).frame(width: g.size.width * it.progress)
                            }
                        }
                        .frame(height: 3)
                    }
                }
            }
            Spacer(minLength: 0)
        }
    }
}

struct PhotosWidget: Widget {
    var body: some WidgetConfiguration {
        StaticConfiguration(kind: "photos", provider: StaticProvider()) { _ in
            VStack(alignment: .leading) {
                Image(systemName: "photo.on.rectangle.angled").font(.system(size: 28, weight: .semibold)).foregroundStyle(.white)
                Spacer()
                Text(String(localized: "home_photos")).font(.system(size: 16, weight: .heavy)).foregroundStyle(.white)
                Text(String(localized: "home_photos_short")).font(.caption).foregroundStyle(.white.opacity(0.85))
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .widgetURL(URL(string: "universaltvcast://photos"))
            .containerBackground(LinearGradient(colors: [pink, pink.opacity(0.45)], startPoint: .topLeading, endPoint: .bottomTrailing), for: .widget)
        }
        .configurationDisplayName(String(localized: "home_photos"))
        .description(String(localized: "home_photos_short"))
        .supportedFamilies([.systemSmall])
    }
}

struct StaticProvider: TimelineProvider {
    struct E: TimelineEntry { let date: Date }
    func placeholder(in context: Context) -> E { E(date: Date()) }
    func getSnapshot(in context: Context, completion: @escaping (E) -> Void) { completion(E(date: Date())) }
    func getTimeline(in context: Context, completion: @escaping (Timeline<E>) -> Void) { completion(Timeline(entries: [E(date: Date())], policy: .never)) }
}

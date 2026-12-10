import Foundation

/// Une vidéo envoyée à la télé reliée : mêmes champs et mêmes noms que `link/MediaJson.kt` (et `cast/Media.kt`)
/// d'Android, que l'appli de la télé lit telle quelle.
public struct LinkMedia: Equatable {
    public struct Sub: Equatable {
        public var uri: String
        public var name: String
        public init(uri: String, name: String) { self.uri = uri; self.name = name }
    }

    public var url: String
    public var title: String
    public var mime: String?
    public var headers: [String: String]
    public var subs: [Sub]
    /// Sous-titre montré d'office (indice dans [subs]), -1 : aucun.
    public var defaultSub: Int
    public var pageUrl: String?
    public var startSec: Double
    public var fileName: String?
    public var posterUrl: String?
    public var backdropUrl: String?
    public var logoUrl: String?
    public var season: Int?
    public var episode: Int?
    public var audioUrl: String?
    public var channel: String?
    public var nextUrl: String?

    public init(url: String, title: String, mime: String? = nil, headers: [String: String] = [:], subs: [Sub] = [],
                defaultSub: Int = -1, pageUrl: String? = nil, startSec: Double = 0, fileName: String? = nil,
                posterUrl: String? = nil, backdropUrl: String? = nil, logoUrl: String? = nil, season: Int? = nil,
                episode: Int? = nil, audioUrl: String? = nil, channel: String? = nil, nextUrl: String? = nil) {
        self.url = url; self.title = title; self.mime = mime; self.headers = headers; self.subs = subs
        self.defaultSub = defaultSub; self.pageUrl = pageUrl; self.startSec = startSec; self.fileName = fileName
        self.posterUrl = posterUrl; self.backdropUrl = backdropUrl; self.logoUrl = logoUrl; self.season = season
        self.episode = episode; self.audioUrl = audioUrl; self.channel = channel; self.nextUrl = nextUrl
    }

    /// `MediaJson.write` : les champs absents ne sont pas écrits ; headers, subs, defaultSub et startSec toujours.
    public func json() -> [String: Any] {
        var o: [String: Any] = [
            "url": url, "title": title, "headers": headers,
            "subs": subs.map { ["uri": $0.uri, "name": $0.name] }, "defaultSub": defaultSub, "startSec": startSec,
        ]
        let optional: [(String, Any?)] = [
            ("mime", mime), ("pageUrl", pageUrl), ("fileName", fileName), ("posterUrl", posterUrl),
            ("backdropUrl", backdropUrl), ("logoUrl", logoUrl), ("season", season), ("episode", episode),
            ("audioUrl", audioUrl), ("channel", channel), ("nextUrl", nextUrl),
        ]
        for (k, v) in optional { if let v { o[k] = v } }
        return o
    }

    /// `MediaJson.read` (pour les essais et une éventuelle réception).
    public init?(json o: [String: Any]) {
        guard let url = o["url"] as? String else { return nil }
        func s(_ k: String) -> String? { LinkWire.string(o[k]) }
        let h = (o["headers"] as? [String: Any])?.compactMapValues { $0 as? String } ?? [:]
        let subs = (o["subs"] as? [[String: Any]])?.compactMap { j -> Sub? in
            guard let u = j["uri"] as? String, let n = j["name"] as? String else { return nil }
            return Sub(uri: u, name: n)
        } ?? []
        self.init(url: url, title: s("title") ?? "", mime: s("mime"), headers: h, subs: subs,
                  defaultSub: LinkWire.int(o["defaultSub"]) ?? -1, pageUrl: s("pageUrl"), startSec: LinkWire.double(o["startSec"]),
                  fileName: s("fileName"), posterUrl: s("posterUrl"), backdropUrl: s("backdropUrl"), logoUrl: s("logoUrl"),
                  season: LinkWire.int(o["season"]), episode: LinkWire.int(o["episode"]), audioUrl: s("audioUrl"),
                  channel: s("channel"), nextUrl: s("nextUrl"))
    }
}

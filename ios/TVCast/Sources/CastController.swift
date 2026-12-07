import Foundation
import SwiftUI
import TVCastKit

/// Le chef d'orchestre côté iPhone : télés trouvées, télé choisie, vidéo en cours et télécommande.
/// Équivalent (réduit) de `cast/TvCast.kt` côté Android.
@MainActor
final class CastController: ObservableObject {
    @Published var tvs: [Renderer] = []
    @Published var searching = false
    @Published var selected: Renderer?
    @Published var nowTitle: String?
    @Published var transport: String?
    @Published var position: Double = 0
    @Published var duration: Double = 0
    @Published var volume: Int = 0
    @Published var error: String?
    @Published var busy = false

    private var poll: Task<Void, Never>?
    /// Flux HLS recollé en cours : la télé ne peut pas s'y déplacer, on relance le flux au bon endroit.
    private var hls: (url: String, title: String, mime: String)?
    /// Début du flux HLS relancé (la télé compte à partir de 0).
    private var offset: Double = 0
    private let store = UserDefaults.standard

    init() {
        try? RelayServer.shared.start()
        if let data = store.data(forKey: "selected_tv"), let r = try? JSONDecoder().decode(Renderer.self, from: data) {
            selected = r
            tvs = [r]
        }
    }

    var isPlaying: Bool { transport == "PLAYING" || transport == "TRANSITIONING" }

    // MARK: - Télés

    func search() {
        guard !searching else { return }
        searching = true
        let known = tvs.map(\.location).filter { !$0.isEmpty }
        Task {
            await Discovery.discover(known: known, timeout: 5, multicast: true) { r in
                Task { @MainActor in self.add(r) }
            }
            searching = false
        }
    }

    private func add(_ r: Renderer) {
        if let i = tvs.firstIndex(where: { $0.udn == r.udn }) {
            var merged = r
            merged.awake = r.awake || tvs[i].awake
            tvs[i] = merged
        } else {
            tvs.append(r)
        }
        if selected?.udn == r.udn { selected = r }
    }

    func select(_ r: Renderer) {
        selected = r
        if let data = try? JSONEncoder().encode(r) { store.set(data, forKey: "selected_tv") }
    }

    func addByIp(_ ip: String) async -> Bool {
        guard let r = await Dlna.probe(ip.trimmingCharacters(in: .whitespaces)) else {
            error = tr("err_ip_not_found", ip)
            return false
        }
        add(r)
        select(r)
        return true
    }

    // MARK: - Lecture

    /// Envoie une vidéo à la télé, toujours par le relais du téléphone : en-têtes du site, HLS recollé en un flux.
    /// - headers : en-têtes que le site exige (Referer, cookies, User-Agent du navigateur).
    func cast(url: String, title: String, headers: [String: String] = [:]) {
        guard let tv = selected else { return }
        stopSlides()
        error = nil
        busy = true
        nowTitle = title
        position = 0
        duration = 0
        let relay = RelayServer.shared
        relay.onSourceError = { code in Task { @MainActor in self.error = tr("err_source", String(code)) } }
        Task {
            defer { busy = false }
            do {
                // Type réel annoncé par le site si l'adresse ne le dit pas (« /video?id=… »).
                var mime = Media.guessMime(url)
                if mime == "video/mp4", let probe = try? await Http.request(url, headers: headers.merging(["Range": "bytes=0-1023"]) { a, _ in a }, timeout: 8),
                   Hls.isPlaylist(probe.body) || (probe.header("Content-Type") ?? "").lowercased().contains("mpegurl") {
                    mime = "application/vnd.apple.mpegurl"
                }
                let hls = Media.isHls(url, mime: mime)
                if hls { mime = "video/mp2t" }
                relay.reset()
                let sinks = (try? await Dlna.sinkMimes(tv)) ?? []
                let m = Dlna.adaptMime(mime, sinks: sinks)
                let path = relay.register(url: url, headers: headers, mime: m, hls: hls)
                let relayed = relay.baseUrl() + path
                self.hls = hls ? (relayed, title, m) : nil
                offset = 0
                if hls, let plan = try? await Hls.load(url, headers: headers), plan.endList { duration = plan.duration }
                try? await Dlna.stop(tv)
                try await Dlna.setUri(tv, url: relayed, meta: Dlna.didl(title: title, url: relayed, mime: m, seekable: !hls,
                                                                         durationSec: hls ? duration : 0))
                try await Dlna.play(tv)
                startPolling()
            } catch {
                show(error)
            }
        }
    }

    /// Envoie un fichier du téléphone (vidéo de la photothèque, fichier ouvert).
    func castFile(path: String, mime: String, title: String) {
        guard let tv = selected else { return }
        stopSlides()
        error = nil
        busy = true
        nowTitle = title
        position = 0
        duration = 0
        hls = nil
        offset = 0
        Task {
            defer { busy = false }
            do {
                let relay = RelayServer.shared
                relay.reset()
                let sinks = (try? await Dlna.sinkMimes(tv)) ?? []
                let m = Dlna.adaptMime(mime, sinks: sinks)
                let u = relay.baseUrl() + relay.registerFile(path: path, mime: m)
                try? await Dlna.stop(tv)
                try await Dlna.setUri(tv, url: u, meta: Dlna.didl(title: title, url: u, mime: m))
                try await Dlna.play(tv)
                startPolling()
            } catch { show(error) }
        }
    }

    private var slides: Task<Void, Never>?
    @Published var slideIndex = 0
    @Published var slideCount = 0

    /// Diaporama de photos (JPEG) sur la télé, une toutes les [seconds] secondes, en boucle.
    func slideshow(_ paths: [String], seconds: Double = 7) {
        guard let tv = selected, !paths.isEmpty else { return }
        stopSlides()
        poll?.cancel()
        error = nil
        hls = nil
        nowTitle = tr("home_photos_short")
        duration = 0
        slideCount = paths.count
        transport = "PLAYING"
        let relay = RelayServer.shared
        relay.reset()
        let urls = paths.map { relay.baseUrl() + relay.registerFile(path: $0, mime: "image/jpeg") }
        slides = Task { [weak self] in
            var i = 0
            while !Task.isCancelled {
                let u = urls[i % urls.count]
                await MainActor.run { self?.slideIndex = i % urls.count }
                do {
                    try await Dlna.setUri(tv, url: u, meta: Dlna.didl(title: tr("home_photos_short"), url: u, mime: "image/jpeg"), quick: true)
                    try? await Dlna.play(tv, quick: true)
                } catch {
                    await MainActor.run { self?.show(error) }
                }
                if urls.count == 1 { return }
                try? await Task.sleep(nanoseconds: UInt64(seconds * 1e9))
                while await MainActor.run(body: { self?.transport == "PAUSED_PLAYBACK" }) && !Task.isCancelled {
                    try? await Task.sleep(nanoseconds: 300_000_000)
                }
                i += 1
            }
        }
    }

    var isSlideshow: Bool { slides != nil }

    private func stopSlides() {
        slides?.cancel()
        slides = nil
        slideCount = 0
    }

    func togglePause() {
        if isSlideshow {
            transport = transport == "PAUSED_PLAYBACK" ? "PLAYING" : "PAUSED_PLAYBACK"
            return
        }
        guard let tv = selected else { return }
        Task {
            do {
                if isPlaying { try await Dlna.pause(tv); transport = "PAUSED_PLAYBACK" }
                else { try await Dlna.play(tv); transport = "PLAYING" }
            } catch { show(error) }
        }
    }

    func stop() {
        guard let tv = selected else { return }
        poll?.cancel()
        stopSlides()
        Task {
            try? await Dlna.stop(tv)
            nowTitle = nil
            transport = nil
            position = 0
            duration = 0
        }
    }

    func seek(to seconds: Double) {
        guard let tv = selected else { return }
        position = seconds
        if let h = hls {
            // Flux recollé : relancé à partir de la bonne seconde.
            offset = seconds
            let u = h.url + "?start=\(Int(seconds))"
            Task {
                do {
                    try await Dlna.setUri(tv, url: u, meta: Dlna.didl(title: h.title, url: u, mime: h.mime, seekable: false))
                    try await Dlna.play(tv)
                } catch { show(error) }
            }
            return
        }
        Task { do { try await Dlna.seek(tv, seconds: seconds) } catch { show(error) } }
    }

    func changeVolume(by delta: Int) {
        guard let tv = selected else { return }
        let v = max(0, min(100, volume + delta))
        volume = v
        Task { try? await Dlna.setVolume(tv, v) }
    }

    private func startPolling() {
        poll?.cancel()
        poll = Task { [weak self] in
            if let tv = self?.selected, let v = try? await Dlna.volume(tv) { self?.volume = v }
            while !Task.isCancelled {
                guard let self, let tv = self.selected else { return }
                if let (p, d) = try? await Dlna.position(tv) {
                    self.position = p + self.offset
                    if d > 0 && self.hls == nil { self.duration = d }
                }
                if let s = try? await Dlna.transportState(tv) { self.transport = s }
                try? await Task.sleep(nanoseconds: 1_000_000_000)
            }
        }
    }

    private func show(_ e: Error) {
        switch e {
        case TvError.busy: error = tr("err_tv_busy")
        case TvError.upnp(let d): error = tr("err_tv", d)
        default: error = tr("err_generic", "\(e)")
        }
    }
}

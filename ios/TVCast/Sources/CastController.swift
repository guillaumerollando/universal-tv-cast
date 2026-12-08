import Foundation
import SwiftUI
import TVCastKit
import GoogleCast

/// Une télé du Wi-Fi : lecteur DLNA, ou appareil Google Cast.
struct TvTarget: Identifiable, Hashable, Codable {
    enum Kind: String, Codable { case dlna, cast }
    var id: String
    var name: String
    var kind: Kind
    var manufacturer: String?
    var awake: Bool = true
    var renderer: Renderer?

    init(_ r: Renderer) {
        id = r.udn; name = r.name; kind = .dlna; manufacturer = r.manufacturer; awake = r.awake; renderer = r
    }

    init(cast d: GCKDevice) {
        id = d.deviceID; name = d.friendlyName ?? d.modelName ?? "Chromecast"; kind = .cast; manufacturer = d.modelName
    }

    var subtitle: String {
        if !awake { return tr("tv_asleep") }
        return kind == .cast ? tr("tv_type_cast") : [tr("tv_type_dlna"), manufacturer].compactMap { $0 }.joined(separator: " · ")
    }
}

/// Le chef d'orchestre côté iPhone : télés trouvées, télé choisie, vidéo en cours et télécommande.
/// Équivalent (réduit) de `cast/TvCast.kt` côté Android.
@MainActor
final class CastController: ObservableObject {
    @Published var tvs: [TvTarget] = []
    @Published var searching = false
    @Published var selected: TvTarget?
    /// Vidéo en cours. Tant qu'il y en a une, l'écran reste allumé : iOS endort l'appli (et le relais que la télé
    /// lit) quand l'écran s'éteint.
    @Published var nowTitle: String? {
        didSet { UIApplication.shared.isIdleTimerDisabled = nowTitle != nil }
    }
    @Published var transport: String?
    @Published var position: Double = 0
    @Published var duration: Double = 0
    @Published var volume: Int = 0
    @Published var error: String?
    @Published var busy = false

    private var poll: Task<Void, Never>?
    /// Flux HLS recollé en cours (DLNA) : la télé ne peut pas s'y déplacer, on relance le flux au bon endroit.
    private var hls: (url: String, title: String, mime: String)?
    /// Début du flux HLS relancé (la télé compte à partir de 0).
    private var offset: Double = 0
    private let store = UserDefaults.standard
    private let gcast = GoogleCastControl.shared

    init() {
        try? RelayServer.shared.start()
        if let data = store.data(forKey: "selected_tv2"), let t = try? JSONDecoder().decode(TvTarget.self, from: data) {
            selected = t
            tvs = [t]
        }
        gcast.onDevices = { [weak self] devices in
            guard let self else { return }
            for d in devices { self.add(TvTarget(cast: d)) }
        }
        gcast.onStatus = { [weak self] state, pos, dur in
            guard let self, self.selected?.kind == .cast, !self.isSlideshow else { return }
            if let state { self.transport = state == "ERROR" ? "STOPPED" : state }
            if state == "ERROR" { self.error = tr("err_cast_format") }
            self.position = pos
            if dur > 0 { self.duration = dur }
        }
        gcast.onError = { [weak self] e in self?.error = tr("err_generic", e) }
        gcast.start()
    }

    var isPlaying: Bool { transport == "PLAYING" || transport == "TRANSITIONING" }

    // MARK: - Télés

    func search() {
        guard !searching else { return }
        searching = true
        for d in gcast.devices { add(TvTarget(cast: d)) }
        let known = tvs.compactMap { $0.renderer?.location }.filter { !$0.isEmpty }
        Task {
            await Discovery.discover(known: known, timeout: 5, multicast: true) { r in
                Task { @MainActor in self.add(TvTarget(r)) }
            }
            searching = false
        }
    }

    private func add(_ t: TvTarget) {
        if let i = tvs.firstIndex(where: { $0.id == t.id }) {
            var merged = t
            merged.awake = t.awake || tvs[i].awake
            tvs[i] = merged
        } else {
            tvs.append(t)
        }
        if selected?.id == t.id { selected = t }
    }

    func select(_ t: TvTarget) {
        selected = t
        if let data = try? JSONEncoder().encode(t) { store.set(data, forKey: "selected_tv2") }
    }

    func addByIp(_ ip: String) async -> Bool {
        guard var r = await Dlna.probe(ip.trimmingCharacters(in: .whitespaces)) else {
            error = tr("err_ip_not_found", ip)
            return false
        }
        // Elle vient de répondre : allumée (le sondage direct, lui, ne le prouve pas).
        r.awake = true
        add(TvTarget(r))
        select(TvTarget(r))
        return true
    }

    // MARK: - Lecture

    /// Adresse de la vidéo en cours (pour « Reprendre »), nil pour un fichier ou un diaporama.
    private var current: String?

    private func begin(_ title: String) {
        saveProgress()
        current = nil
        stopSlides()
        error = nil
        busy = true
        nowTitle = title
        position = 0
        duration = 0
        hls = nil
        offset = 0
        let relay = RelayServer.shared
        relay.reset()
        relay.onSourceError = { code in Task { @MainActor in self.error = tr("err_source", String(code)) } }
    }

    /// Envoie une vidéo à la télé par le relais du téléphone (en-têtes du site ; HLS recollé en un flux pour le DLNA).
    /// - headers : en-têtes que le site exige (Referer, cookies, User-Agent du navigateur).
    /// - subtitles : adresse d'un fichier de sous-titres (SRT, WebVTT, ASS), converti en SRT pour la télé.
    func cast(url: String, title: String, headers: [String: String] = [:], image: String? = nil, subtitles: String? = nil,
              startAt: Double = 0) {
        guard let tv = selected else { return }
        begin(title)
        current = url
        History.shared.started(url: url, title: title, headers: headers, image: image)
        let relay = RelayServer.shared
        Task {
            defer { busy = false }
            do {
                // Type réel annoncé par le site si l'adresse ne le dit pas (« /video?id=… »).
                var mime = Media.guessMime(url)
                if mime == "video/mp4", let probe = try? await Http.request(url, headers: headers.merging(["Range": "bytes=0-1023"]) { a, _ in a }, timeout: 8),
                   Hls.isPlaylist(probe.body) || (probe.header("Content-Type") ?? "").lowercased().contains("mpegurl") {
                    mime = "application/vnd.apple.mpegurl"
                }
                let isHls = Media.isHls(url, mime: mime)
                var plan: Hls.Plan?
                if isHls { plan = try? await Hls.load(url, headers: headers) }

                if tv.kind == .cast {
                    guard let d = gcast.device(id: tv.id) else { error = tr("err_tv_busy"); return }
                    // Le lecteur Cast lit le HLS lui-même ; les autres vidéos passent par le relais (en-têtes du site).
                    let u = isHls ? url : relay.baseUrl() + relay.register(url: url, headers: headers, mime: mime, hls: false)
                    gcast.load(device: d, url: u, mime: isHls ? "application/x-mpegURL" : mime, title: title, image: image,
                               live: plan.map { !$0.endList } ?? false, start: startAt)
                    transport = "TRANSITIONING"
                    startPolling()
                    return
                }

                guard let r = tv.renderer else { return }
                if isHls { mime = "video/mp2t" }
                let sinks = (try? await Dlna.sinkMimes(r)) ?? []
                let m = Dlna.adaptMime(mime, sinks: sinks)
                let base = relay.baseUrl() + relay.register(url: url, headers: headers, mime: m, hls: isHls)
                hls = isHls ? (base, title, m) : nil
                // Reprise d'un flux recollé : il part directement de la bonne seconde.
                let relayed = isHls && startAt > 0 ? base + "?start=\(Int(startAt))" : base
                if isHls { offset = startAt }
                var subUrl: String?
                if let subtitles, let raw = try? await Http.fetch(subtitles, headers: headers, timeout: 10).body {
                    subUrl = relay.baseUrl() + relay.registerBytes(Subtitles.toSrt(raw), mime: "text/srt", ext: "srt")
                }
                if let plan, plan.endList { duration = plan.duration }
                try? await Dlna.stop(r)
                try await Dlna.setUri(r, url: relayed, meta: Dlna.didl(title: title, url: relayed, mime: m, subtitleUrl: subUrl, seekable: !isHls,
                                                                        artUrl: image, durationSec: isHls ? duration : 0))
                try await Dlna.play(r)
                startPolling()
                if !isHls && startAt > 0 {
                    // La télé n'accepte souvent le déplacement qu'une fois la lecture partie.
                    try? await Task.sleep(nanoseconds: 3_000_000_000)
                    try? await Dlna.seek(r, seconds: startAt)
                }
            } catch {
                show(error)
            }
        }
    }

    /// Envoie un fichier du téléphone (vidéo de la photothèque, fichier ouvert).
    func castFile(path: String, mime: String, title: String) {
        guard let tv = selected else { return }
        begin(title)
        let relay = RelayServer.shared
        Task {
            defer { busy = false }
            do {
                if tv.kind == .cast {
                    guard let d = gcast.device(id: tv.id) else { error = tr("err_tv_busy"); return }
                    let u = relay.baseUrl() + relay.registerFile(path: path, mime: mime)
                    gcast.load(device: d, url: u, mime: mime, title: title, image: nil, live: false)
                    startPolling()
                    return
                }
                guard let r = tv.renderer else { return }
                let sinks = (try? await Dlna.sinkMimes(r)) ?? []
                let m = Dlna.adaptMime(mime, sinks: sinks)
                let u = relay.baseUrl() + relay.registerFile(path: path, mime: m)
                try? await Dlna.stop(r)
                try await Dlna.setUri(r, url: u, meta: Dlna.didl(title: title, url: u, mime: m))
                try await Dlna.play(r)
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
        begin(tr("home_photos_short"))
        busy = false
        poll?.cancel()
        slideCount = paths.count
        transport = "PLAYING"
        let relay = RelayServer.shared
        let urls = paths.map { relay.baseUrl() + relay.registerFile(path: $0, mime: "image/jpeg") }
        let title = tr("home_photos_short")
        let device = tv.kind == .cast ? gcast.device(id: tv.id) : nil
        slides = Task { [weak self] in
            var i = 0
            while !Task.isCancelled {
                let u = urls[i % urls.count]
                await MainActor.run { self?.slideIndex = i % urls.count }
                if let device {
                    await MainActor.run { self?.gcast.load(device: device, url: u, mime: "image/jpeg", title: title, image: nil, live: false) }
                } else if let r = tv.renderer {
                    do {
                        try await Dlna.setUri(r, url: u, meta: Dlna.didl(title: title, url: u, mime: "image/jpeg"), quick: true)
                        try? await Dlna.play(r, quick: true)
                    } catch {
                        await MainActor.run { self?.show(error) }
                    }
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
        if tv.kind == .cast {
            if isPlaying { gcast.pause(); transport = "PAUSED_PLAYBACK" } else { gcast.play(); transport = "PLAYING" }
            return
        }
        guard let r = tv.renderer else { return }
        Task {
            do {
                if isPlaying { try await Dlna.pause(r); transport = "PAUSED_PLAYBACK" }
                else { try await Dlna.play(r); transport = "PLAYING" }
            } catch { show(error) }
        }
    }

    private func saveProgress() {
        if let u = current { History.shared.progress(url: u, position: position, duration: duration) }
    }

    func stop() {
        guard let tv = selected else { return }
        saveProgress()
        current = nil
        poll?.cancel()
        stopSlides()
        nowTitle = nil
        transport = nil
        position = 0
        duration = 0
        if tv.kind == .cast { gcast.stop(); return }
        if let r = tv.renderer { Task { try? await Dlna.stop(r) } }
    }

    func seek(to seconds: Double) {
        guard let tv = selected else { return }
        position = seconds
        if tv.kind == .cast { gcast.seek(seconds); return }
        guard let r = tv.renderer else { return }
        if let h = hls {
            // Flux recollé : relancé à partir de la bonne seconde.
            offset = seconds
            let u = h.url + "?start=\(Int(seconds))"
            Task {
                do {
                    try await Dlna.setUri(r, url: u, meta: Dlna.didl(title: h.title, url: u, mime: h.mime, seekable: false))
                    try await Dlna.play(r)
                } catch { show(error) }
            }
            return
        }
        Task { do { try await Dlna.seek(r, seconds: seconds) } catch { show(error) } }
    }

    func changeVolume(by delta: Int) {
        guard let tv = selected else { return }
        let v = max(0, min(100, volume + delta))
        volume = v
        if tv.kind == .cast { gcast.setVolume(v); return }
        if let r = tv.renderer { Task { try? await Dlna.setVolume(r, v) } }
    }

    private func startPolling() {
        poll?.cancel()
        poll = Task { [weak self] in
            guard let tv = self?.selected else { return }
            if tv.kind == .cast {
                // Google Cast prévient lui-même ; on suit seulement la position entre deux nouvelles.
                while !Task.isCancelled {
                    guard let self else { return }
                    self.volume = self.gcast.volume
                    if self.isPlaying { self.position = self.gcast.position }
                    self.saveProgress()
                    try? await Task.sleep(nanoseconds: 1_000_000_000)
                }
                return
            }
            guard let r = tv.renderer else { return }
            if let v = try? await Dlna.volume(r) { self?.volume = v }
            while !Task.isCancelled {
                guard let self else { return }
                if let (p, d) = try? await Dlna.position(r) {
                    self.position = p + self.offset
                    if d > 0 && self.hls == nil { self.duration = d }
                }
                if let s = try? await Dlna.transportState(r) { self.transport = s }
                self.saveProgress()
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

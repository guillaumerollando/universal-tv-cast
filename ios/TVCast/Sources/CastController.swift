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
    private let store = UserDefaults.standard

    init() {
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

    func cast(url: String, title: String) {
        guard let tv = selected else { return }
        error = nil
        busy = true
        nowTitle = title
        let mime = Media.guessMime(url)
        Task {
            defer { busy = false }
            do {
                let sinks = (try? await Dlna.sinkMimes(tv)) ?? []
                let m = Dlna.adaptMime(mime, sinks: sinks)
                try? await Dlna.stop(tv)
                try await Dlna.setUri(tv, url: url, meta: Dlna.didl(title: title, url: url, mime: m))
                try await Dlna.play(tv)
                startPolling()
            } catch {
                show(error)
            }
        }
    }

    func togglePause() {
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
                    self.position = p
                    if d > 0 { self.duration = d }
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

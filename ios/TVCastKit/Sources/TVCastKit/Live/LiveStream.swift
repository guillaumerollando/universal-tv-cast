import Foundation

/// Multiplexeur MPEG-TS minimal (même logique que `TsMuxer` d'Android) : une piste vidéo H.264 (PID 0x100), et une
/// piste son facultative (PID 0x101, MP3 ou AAC déjà encodés : la radio de l'ambiance), PAT/PMT, PTS et PCR.
public final class TsMuxer: @unchecked Sendable {
    private var cc = [UInt8](repeating: 0, count: 0x2000)
    /// Type de la piste son (0 : pas de son ; 0x03 MP3 ; 0x0F AAC ADTS).
    public var audioType: UInt8 = 0

    public init() {}

    public func tables() -> Data {
        let a = audioType
        var streams: [UInt8] = [0x1B, 0xE1, 0x00, 0xF0, 0x00] // H.264 sur PID 0x100
        if a != 0 { streams += [a, 0xE1, 0x01, 0xF0, 0x00] } // son sur PID 0x101
        let len = UInt8(9 + streams.count + 4)
        var out = section(0, [0x00, 0xB0, 0x0D, 0x00, 0x01, 0xC1, 0x00, 0x00, 0x00, 0x01, 0xF0, 0x00])
        out.append(section(0x1000, [0x02, 0xB0, len, 0x00, 0x01, 0xC1 | (a != 0 ? 2 : 0), 0x00, 0x00, 0xE1, 0x00, 0xF0, 0x00] + streams))
        return out
    }

    private static func ptsBytes(_ pts: Int64) -> [UInt8] {
        [UInt8(truncatingIfNeeded: 0x21 | ((pts >> 29) & 0x0E)), UInt8(truncatingIfNeeded: pts >> 22),
         UInt8(truncatingIfNeeded: (pts >> 14) | 1), UInt8(truncatingIfNeeded: pts >> 7), UInt8(truncatingIfNeeded: (pts << 1) | 1)]
    }

    /// Une trame son (déjà encodée) → paquets TS (PES borné, PTS seul).
    public func audio(_ frame: Data, pts: Int64) -> Data {
        let pesLen = 8 + frame.count
        var pes: [UInt8] = [0, 0, 1, 0xC0, UInt8(truncatingIfNeeded: pesLen >> 8), UInt8(truncatingIfNeeded: pesLen), 0x80, 0x80, 5]
        pes += Self.ptsBytes(pts)
        pes += frame
        return packetize(pes, pid: 0x101, pcr: nil, key: false)
    }

    /// Une image (Annex-B) → paquets TS (PCR 100 ms avant l'affichage, accès aléatoire sur une image clé).
    public func frame(_ annexB: Data, pts: Int64, key: Bool) -> Data {
        var pes: [UInt8] = [0, 0, 1, 0xE0, 0, 0, 0x80, 0x80, 5] // longueur 0 : non bornée (vidéo)
        pes += Self.ptsBytes(pts)
        pes += [0, 0, 0, 1, 0x09, 0xF0] // délimiteur d'unité d'accès
        pes += annexB
        return packetize(pes, pid: 0x100, pcr: max(0, pts - 9000), key: key)
    }

    private func packetize(_ pes: [UInt8], pid: Int, pcr: Int64?, key: Bool) -> Data {
        var out = Data(capacity: pes.count + pes.count / 184 * 4 + 376)
        var off = 0
        var first = true
        while off < pes.count {
            var p = [UInt8](repeating: 0, count: 188)
            p[0] = 0x47
            p[1] = UInt8((first ? 0x40 : 0) | ((pid >> 8) & 0x1F))
            p[2] = UInt8(pid & 0xFF)
            let left = pes.count - off
            var af: [UInt8] = []
            if first, let pcr {
                af = [7, 0x10 | (key ? 0x40 : 0),
                      UInt8(truncatingIfNeeded: pcr >> 25), UInt8(truncatingIfNeeded: pcr >> 17), UInt8(truncatingIfNeeded: pcr >> 9),
                      UInt8(truncatingIfNeeded: pcr >> 1), UInt8(truncatingIfNeeded: ((pcr & 1) << 7) | 0x7E), 0]
            }
            var room = 184 - af.count
            if left < room {
                // Bourrage dans le champ d'adaptation pour remplir le dernier paquet.
                let stuff = room - left
                if af.isEmpty {
                    af = stuff == 1 ? [0] : [UInt8(stuff - 1), 0] + [UInt8](repeating: 0xFF, count: stuff - 2)
                } else {
                    af = [af[0] + UInt8(stuff)] + af[1...] + [UInt8](repeating: 0xFF, count: stuff)
                }
                room = left
            }
            p[3] = (af.isEmpty ? 0x10 : 0x30) | next(pid)
            p.replaceSubrange(4..<(4 + af.count), with: af)
            p.replaceSubrange((4 + af.count)..<(4 + af.count + room), with: pes[off..<(off + room)])
            off += room
            first = false
            out.append(contentsOf: p)
        }
        return out
    }

    private func section(_ pid: Int, _ body: [UInt8]) -> Data {
        let crc = Self.crc32(body)
        let payload: [UInt8] = [0] + body + [UInt8(crc >> 24), UInt8((crc >> 16) & 0xFF), UInt8((crc >> 8) & 0xFF), UInt8(crc & 0xFF)]
        var p = [UInt8](repeating: 0xFF, count: 188)
        p[0] = 0x47; p[1] = UInt8(0x40 | (pid >> 8)); p[2] = UInt8(pid & 0xFF); p[3] = 0x10 | next(pid)
        p.replaceSubrange(4..<(4 + payload.count), with: payload)
        return Data(p)
    }

    private func next(_ pid: Int) -> UInt8 { let c = cc[pid]; cc[pid] = (c + 1) & 0x0F; return c }

    static func crc32(_ data: [UInt8]) -> UInt32 {
        var crc: UInt32 = 0xFFFF_FFFF
        for b in data {
            crc ^= UInt32(b) << 24
            for _ in 0..<8 { crc = crc & 0x8000_0000 != 0 ? (crc << 1) ^ 0x04C1_1DB7 : crc << 1 }
        }
        return crc
    }
}

/// Vidéo en direct fabriquée sur le téléphone (Ambiance, écran d'attente), servie à la télé de deux façons
/// (comme `SlideStream` d'Android) : HLS en direct (segments d'environ une seconde) pour Google Cast, et un flux
/// MPEG-TS continu pour les télés DLNA. On lui donne les images H.264 (Annex-B) et les trames son déjà encodées.
public final class LiveStream: @unchecked Sendable {
    public let mux = TsMuxer()
    private let lock = NSLock()
    private var segments: [(Int, Data)] = []
    private var durations: [Int: Double] = [:]
    private var seq = 0
    private var segStartPts: Int64 = -1
    private var seg = Data()
    private var subscribers: [UUID: Subscriber] = [:]
    public private(set) var running = true
    /// Fin (90 kHz) de la dernière trame son envoyée : la radio suivante reprend de là.
    public var audioEnd: Int64 = -1
    private static let keep = 4

    final class Subscriber: @unchecked Sendable {
        let continuation: AsyncStream<Data>.Continuation
        /// Commence sur une image clé.
        var waiting = true
        var queued = 0
        init(_ c: AsyncStream<Data>.Continuation) { continuation = c }
    }

    public init() {}

    /// Télés branchées sur le flux continu en ce moment.
    public var clients: Int { lock.lock(); defer { lock.unlock() }; return subscribers.count }

    /// Une image encodée (Annex-B, avec SPS/PPS devant les images clés), à l'instant [pts] (90 kHz).
    public func frame(_ annexB: Data, pts: Int64, key: Bool) {
        let tables = key ? mux.tables() : nil
        let packets = mux.frame(annexB, pts: pts, key: key)
        var live = Data()
        if let tables { live.append(tables) }
        live.append(packets)
        lock.lock()
        if key {
            if segStartPts >= 0 && !seg.isEmpty {
                segments.append((seq, seg))
                durations[seq] = Double(pts - segStartPts) / 90_000
                seq += 1
                while segments.count > Self.keep { durations.removeValue(forKey: segments.removeFirst().0) }
            }
            seg = Data()
            segStartPts = pts
            seg.append(tables!)
        }
        if segStartPts >= 0 { seg.append(packets) }
        let subs = Array(subscribers.values)
        lock.unlock()
        for s in subs {
            if s.waiting { if !key { continue }; s.waiting = false }
            s.continuation.yield(live)
        }
    }

    /// Une trame son (déjà encodée) à l'instant [pts] (90 kHz).
    public func audio(_ frame: Data, pts: Int64) {
        guard running, mux.audioType != 0 else { return }
        let packets = mux.audio(frame, pts: pts)
        lock.lock()
        if segStartPts >= 0 { seg.append(packets) }
        let subs = Array(subscribers.values)
        lock.unlock()
        for s in subs where !s.waiting { s.continuation.yield(packets) }
    }

    public func playlist() -> String {
        lock.lock(); defer { lock.unlock() }
        var s = "#EXTM3U\n#EXT-X-VERSION:3\n#EXT-X-TARGETDURATION:2\n#EXT-X-MEDIA-SEQUENCE:\(segments.first?.0 ?? 0)\n"
        for (n, _) in segments {
            s += "#EXTINF:" + String(format: "%.3f", durations[n] ?? 1.0) + ",\nseg\(n).ts\n"
        }
        return s
    }

    public func segment(_ n: Int) -> Data? {
        lock.lock(); defer { lock.unlock() }
        return segments.first { $0.0 == n }?.1
    }

    public var segmentCount: Int { lock.lock(); defer { lock.unlock() }; return segments.count }

    /// Flux continu : les paquets arrivent, en commençant à la prochaine image clé ; fini quand le flux s'arrête.
    /// Une télé en retard (plus de ~30 s en attente) perd l'ancien et repart sur une image clé.
    public func subscribe() -> (UUID, AsyncStream<Data>) {
        let id = UUID()
        let stream = AsyncStream<Data>(bufferingPolicy: .bufferingNewest(2000)) { c in
            lock.lock()
            subscribers[id] = Subscriber(c)
            lock.unlock()
            c.onTermination = { [weak self] _ in self?.unsubscribe(id) }
        }
        return (id, stream)
    }

    public func unsubscribe(_ id: UUID) {
        lock.lock()
        let s = subscribers.removeValue(forKey: id)
        lock.unlock()
        s?.continuation.finish()
    }

    public func stop() {
        lock.lock()
        running = false
        let subs = Array(subscribers.values)
        subscribers.removeAll()
        lock.unlock()
        subs.forEach { $0.continuation.finish() }
    }
}

import XCTest
import Foundation
#if canImport(FoundationNetworking)
import FoundationNetworking
#endif
@testable import TVCastKit

/// Vidéo en direct fabriquée sur le téléphone (Ambiance) : images H.264 mises en MPEG-TS, relues par ffprobe ;
/// segments HLS et flux continu servis par le relais.
final class LiveStreamTests: XCTestCase {
    /// Images H.264 (Annex-B, une unité d'accès chacune) d'une vidéo de test de 3 s à 25 i/s, image clé chaque seconde.
    static func frames() throws -> [(Data, Bool)] {
        guard let ffmpeg = RelayTests.which("ffmpeg") else { throw XCTSkip("ffmpeg absent") }
        let dir = NSTemporaryDirectory() + "tvcast-live-\(UUID().uuidString.prefix(6))"
        try FileManager.default.createDirectory(atPath: dir, withIntermediateDirectories: true)
        RelayTests.run(ffmpeg, ["-loglevel", "error", "-y", "-f", "lavfi", "-i", "testsrc2=size=320x240:rate=25", "-t", "3",
                     "-c:v", "libx264", "-g", "25", "-bf", "0", "-x264-params", "aud=1", "-f", "h264", "raw.h264"], cwd: dir)
        let raw = [UInt8](try Data(contentsOf: URL(fileURLWithPath: dir + "/raw.h264")))
        // Découpe aux délimiteurs d'unité d'accès (00 00 00 01 09), retirés : le multiplexeur remet le sien.
        var starts: [Int] = []
        var i = 0
        while i + 4 < raw.count {
            if raw[i] == 0, raw[i + 1] == 0, raw[i + 2] == 0, raw[i + 3] == 1, raw[i + 4] & 0x1F == 9 { starts.append(i) }
            i += 1
        }
        var out: [(Data, Bool)] = []
        for (k, s) in starts.enumerated() {
            let end = k + 1 < starts.count ? starts[k + 1] : raw.count
            var body = Array(raw[s..<end])
            body.removeFirst(6) // 00 00 00 01 09 xx
            // Image clé : une NAL IDR (type 5) dans l'unité.
            var key = false
            var j = 0
            while j + 3 < body.count {
                if body[j] == 0, body[j + 1] == 0, body[j + 2] == 1, body[j + 3] & 0x1F == 5 { key = true; break }
                j += 1
            }
            out.append((Data(body), key))
        }
        return out
    }

    static func output(_ exe: String, _ args: [String]) -> String {
        let p = Process()
        p.executableURL = URL(fileURLWithPath: exe)
        p.arguments = args
        let pipe = Pipe()
        p.standardOutput = pipe
        try? p.run()
        let data = pipe.fileHandleForReading.readDataToEndOfFile()
        p.waitUntilExit()
        return String(decoding: data, as: UTF8.self)
    }

    func testMuxedStreamIsReadable() throws {
        guard let ffprobe = RelayTests.which("ffprobe") else { throw XCTSkip("ffprobe absent") }
        let frames = try Self.frames()
        XCTAssertEqual(frames.count, 75)
        let mux = TsMuxer()
        var ts = Data()
        for (n, (f, key)) in frames.enumerated() {
            if key { ts.append(mux.tables()) }
            ts.append(mux.frame(f, pts: 90_000 + Int64(n) * 3600, key: key))
        }
        XCTAssertEqual(ts.count % 188, 0)
        XCTAssertTrue(stride(from: 0, to: ts.count, by: 188).allSatisfy { ts[$0] == 0x47 })
        let path = NSTemporaryDirectory() + "live-\(UUID().uuidString.prefix(6)).ts"
        try ts.write(to: URL(fileURLWithPath: path))
        let out = Self.output(ffprobe, ["-v", "error", "-count_frames", "-select_streams", "v:0", "-show_entries",
                                "stream=codec_name,width,nb_read_frames", "-of", "csv=p=0", path])
        // Les 75 images sont relues comme de la vidéo H.264 de 320 de large.
        XCTAssertTrue(out.contains("h264,320,75"), out)
    }

    func testPlaylistAndContinuousStream() async throws {
        let frames = try Self.frames()
        let live = LiveStream()
        let relay = RelayServer()
        try relay.start()
        defer { relay.stop(); live.stop() }
        let paths = relay.registerLive(live)
        let base = relay.baseUrl(host: "127.0.0.1")

        // Une télé DLNA se branche sur le flux continu pendant qu'il est fabriqué.
        let reader = Task { () -> Data in
            var got = Data()
            let (stream, _) = try await HttpStream.open(base + paths.ts, headers: [:], timeout: 10)
            while let c = try await stream.next() { got.append(c); if got.count > 60_000 { stream.cancel(); break } }
            return got
        }
        try await Task.sleep(nanoseconds: 300_000_000)
        for (n, (f, key)) in frames.enumerated() {
            live.frame(f, pts: 90_000 + Int64(n) * 3600, key: key)
            if n % 5 == 0 { try await Task.sleep(nanoseconds: 5_000_000) }
        }
        let got = try await reader.value
        XCTAssertGreaterThan(got.count, 10_000)
        XCTAssertEqual(got.first, 0x47)

        // HLS en direct : les segments terminés (une seconde chacun) sont listés et servis.
        let list = try await Http.fetch(base + paths.hls).text
        XCTAssertTrue(list.contains("#EXT-X-TARGETDURATION:2"))
        XCTAssertTrue(list.contains("seg0.ts") || list.contains("seg1.ts"))
        let segName = list.split(separator: "\n").first { $0.hasPrefix("seg") }.map(String.init) ?? "seg1.ts"
        let seg = try await Http.fetch(base + paths.hls.replacingOccurrences(of: "index.m3u8", with: segName)).body
        XCTAssertGreaterThan(seg.count, 188 * 10)
        XCTAssertEqual(seg.first, 0x47)
    }
}

/// Fichier lu par morceaux (partage SMB…) : la télé peut demander une plage.
final class ProviderTests: XCTestCase {
    func testRangesFromProvider() async throws {
        let bytes = Data((0..<200_000).map { UInt8($0 % 251) })
        let relay = RelayServer()
        try relay.start()
        defer { relay.stop() }
        let path = relay.registerProvider(ByteProvider(size: bytes.count) { off, len in
            bytes.subdata(in: off..<min(bytes.count, off + len))
        }, name: "Film.mkv", mime: "video/x-matroska")
        let base = relay.baseUrl(host: "127.0.0.1")
        let all = try await Http.fetch(base + path)
        XCTAssertEqual(all.body, bytes)
        let part = try await Http.request(base + path, headers: ["Range": "bytes=1000-1999"])
        XCTAssertEqual(part.code, 206)
        XCTAssertEqual(part.body, bytes.subdata(in: 1000..<2000))
        XCTAssertEqual(part.header("Content-Range"), "bytes 1000-1999/200000")
    }
}

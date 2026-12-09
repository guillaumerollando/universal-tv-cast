import XCTest
import Foundation
@testable import TVCastKit

/// Radio de l'ambiance : découpage des trames MP3 / AAC (fabriquées par ffmpeg) et titres « ICY » retirés du son.
final class RadioTests: XCTestCase {
    func sound(_ codec: [String], ext: String) throws -> [UInt8] {
        guard let ffmpeg = RelayTests.which("ffmpeg") else { throw XCTSkip("ffmpeg absent") }
        let dir = NSTemporaryDirectory() + "tvcast-radio-\(UUID().uuidString.prefix(6))"
        try FileManager.default.createDirectory(atPath: dir, withIntermediateDirectories: true)
        RelayTests.run(ffmpeg, ["-loglevel", "error", "-y", "-f", "lavfi", "-i", "sine=frequency=440:sample_rate=44100", "-t", "2"]
                       + codec + ["out.\(ext)"], cwd: dir)
        return [UInt8](try Data(contentsOf: URL(fileURLWithPath: dir + "/out.\(ext)")))
    }

    func frames(_ b: [UInt8], _ type: UInt8) -> [Radio.Frames.Frame] {
        var out: [Radio.Frames.Frame] = []
        var off = 0
        while let f = Radio.Frames.next(b, from: off, to: b.count, type: type), f.start + f.length <= b.count {
            out.append(f); off = f.start + f.length
        }
        return out
    }

    func testMp3() throws {
        let b = try sound(["-c:a", "libmp3lame", "-b:a", "128k", "-id3v2_version", "0", "-write_xing", "0"], ext: "mp3")
        XCTAssertEqual(Radio.Frames.detect(b, min(b.count, 8192)), 0x03)
        let f = frames(b, 0x03)
        XCTAssertEqual(f.first?.rate, 44100)
        XCTAssertEqual(f.first?.samples, 1152)
        // 2 s à 44,1 kHz : environ 77 trames de 1152 échantillons.
        XCTAssertGreaterThan(f.count, 70)
    }

    func testAdts() throws {
        let b = try sound(["-c:a", "aac", "-b:a", "128k", "-f", "adts"], ext: "aac")
        XCTAssertEqual(Radio.Frames.detect(b, min(b.count, 8192)), 0x0F)
        let f = frames(b, 0x0F)
        XCTAssertEqual(f.first?.rate, 44100)
        XCTAssertGreaterThan(f.count, 80)
    }

    func testIcyTitlesRemovedFromSound() {
        let icy = Radio.IcyReader(every: 8)
        var titles: [String] = []
        icy.onTitle = { titles.append($0) }
        let text = Array("StreamTitle='Artiste - Morceau';".utf8)
        let blocks = (text.count + 15) / 16
        let meta = [UInt8(blocks)] + text + [UInt8](repeating: 0, count: blocks * 16 - text.count)
        let sound1 = [UInt8](1...8), sound2 = [UInt8](9...16)
        let all = sound1 + meta + sound2 + [0] + [UInt8](17...20)
        // Reçu en petits morceaux, coupés n'importe où.
        var out: [UInt8] = []
        var i = 0
        while i < all.count { let n = min(5, all.count - i); out += icy.feed(Data(all[i..<(i + n)])); i += n }
        XCTAssertEqual(out, [UInt8](1...20))
        XCTAssertEqual(titles, ["Artiste - Morceau"])
    }
}

import XCTest
import Foundation
import Crypto
#if canImport(Glibc)
import Glibc
#elseif canImport(Darwin)
import Darwin
#endif
@testable import TVCastKit

/// « Relier une télé » : le protocole de l'iPhone contre celui d'Android.
///  - vecteur produit par Tests/LinkInterop/FakeTv.java (copie de Wire.kt, javax.crypto) : mêmes clés, même preuve,
///    message Java ouvert ici ;
///  - fausse télé en Swift sur une vraie prise TCP (liaison, mauvais code, vidéo, état, commandes, téléphone oublié) ;
///  - de bout en bout contre la fausse télé Java si TVCAST_LINK_TV=hôte:port est donné.
final class LinkTests: XCTestCase {

    // MARK: - Vecteur Java (java -cp json.jar FakeTv.java vector)

    static let phonePriv = "MEECAQAwEwYHKoZIzj0CAQYIKoZIzj0DAQcEJzAlAgEBBCCrAVcftaCkzqwm7eIt/D5bKnYqcx58XFzTg8uKDXjbVQ=="
    static let phonePub = "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAELOMW9CCwLnHECXJJ1VBOwlzN2tfyUgeIIuc3KHGy7PWPTDZUlXNJYHSSnLKEDvaWX6FhCubiA0GXoQJf5vL3dA=="
    static let tvPub = "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAE7MV1TDndAwFaI+K10GqR/w7Fcr7bzbEUgAaf6nPvgQgsYWvth5s4kshps758ER1aJxfaCCY9TH7GLCwUAGLnSw=="
    static let key = "J6r2VBEzUkGeh5YmKMoQ4cDwbvqwDU0FhOP9BIcx0xI="
    static let proof4821 = "qaSUnuB2OUJB5BXv8CDHcWzvzajh+ppjXar/0h4oRv8="
    static let sealed = ["ct": "90mwO5ke9tEsM4tPkuNejKlshcpkfx5tIuT3T2AKR4J/y/vJQvwdQpKOCGWlXpr2ww==", "iv": "aZFYEEK0vLdn52ml"]

    func testJavaVector() throws {
        // Clé privée PKCS#8 de Java : les 32 derniers octets sont le scalaire.
        let der = try XCTUnwrap(LinkWire.unb64(Self.phonePriv))
        let mine = try P256.KeyAgreement.PrivateKey(rawRepresentation: der.suffix(32))
        // Notre forme de clé publique est celle de Java (X.509), octet pour octet.
        XCTAssertEqual(LinkWire.b64(LinkWire.publicDer(mine)), Self.phonePub)
        // ECDH + HKDF : même clé commune.
        let key = try LinkWire.shared(mine, theirs: XCTUnwrap(LinkWire.unb64(Self.tvPub)))
        XCTAssertEqual(LinkWire.b64(key), Self.key)
        // Preuve du code : même texte (la télé compare les chaînes).
        XCTAssertEqual(LinkWire.proof(key: key, code: "4821"), Self.proof4821)
        // Message chiffré par Java (AES-GCM, étiquette au bout) : ouvert ici.
        let o = try LinkWire.open(key: key, Self.sealed)
        XCTAssertEqual(o["name"] as? String, "Salon Télé")
        XCTAssertTrue(LinkWire.bool(o["ok"]))
    }

    func testSealOpen() throws {
        let key = Data((0..<32).map { UInt8($0) })
        let s = try LinkWire.seal(key: key, ["t": "ctl", "a": "seek", "v": 12.5])
        XCTAssertEqual(LinkWire.unb64(s["iv"] as! String)?.count, 12)
        XCTAssertEqual(LinkWire.unb64(s["ct"] as! String)?.count, try LinkWire.json(["t": "ctl", "a": "seek", "v": 12.5]).count + 16)
        let o = try LinkWire.open(key: key, s)
        XCTAssertEqual(o["a"] as? String, "seek")
        XCTAssertEqual(LinkWire.double(o["v"]), 12.5)
        // Mauvaise clé, message abîmé : refusé.
        XCTAssertThrowsError(try LinkWire.open(key: Data(repeating: 7, count: 32), s))
        var bad = s
        var ct = LinkWire.unb64(s["ct"] as! String)!
        ct[0] ^= 1
        bad["ct"] = LinkWire.b64(ct)
        XCTAssertThrowsError(try LinkWire.open(key: key, bad))
    }

    func testFrameAndIds() throws {
        let f = try LinkWire.frame(["t": "status"])
        XCTAssertEqual(try LinkWire.frameLength(f.prefix(4)), f.count - 4)
        XCTAssertEqual([UInt8](f.prefix(4)), [0, 0, 0, UInt8(f.count - 4)])
        XCTAssertThrowsError(try LinkWire.frameLength(Data([0x7f, 0, 0, 0])))
        XCTAssertThrowsError(try LinkWire.frameLength(Data([0, 0, 0, 0])))
        let id = LinkWire.randomId()
        XCTAssertEqual(id.count, 12)
        XCTAssertNil(id.firstIndex { $0 == "/" || $0 == "+" })
    }

    func testMediaJson() throws {
        let m = LinkMedia(url: "https://site.example/v/film.m3u8", title: "Film d'essai", mime: "application/vnd.apple.mpegurl",
                          headers: ["Referer": "https://site.example/"], subs: [.init(uri: "https://site.example/fr.vtt", name: "Sous-titres")],
                          defaultSub: 0, pageUrl: "https://site.example/page", startSec: 61, posterUrl: "https://img.example/p.jpg", season: 2)
        let o = m.json()
        XCTAssertNil(o["episode"])
        XCTAssertNil(o["fileName"])
        XCTAssertEqual(o["season"] as? Int, 2)
        // Ce qui part sur le fil, relu comme la télé (MediaJson.read).
        let back = try XCTUnwrap(LinkMedia(json: LinkWire.parse(LinkWire.json(o))))
        XCTAssertEqual(back, m)
        // Sans rien de facultatif : headers / subs / defaultSub / startSec toujours là, comme Android.
        let bare = LinkMedia(url: "http://a/b.mp4", title: "b").json()
        XCTAssertEqual(Set(bare.keys), ["url", "title", "headers", "subs", "defaultSub", "startSec"])
    }

    // MARK: - Fausse télé Swift sur une vraie prise TCP

    func testFakeTvOverTcp() async throws {
        let tv = try FakeSwiftTv(code: "2468")
        defer { tv.stop() }
        func ch() async throws -> SocketChannel { try await SocketChannel.connect(host: "127.0.0.1", port: tv.port, connectTimeout: 2, readTimeout: 5) }

        // Mauvais code, puis le bon.
        var c = try await ch()
        let wrong = try await LinkClient.pair(over: c, phoneId: "ph1", phoneName: "iPhone", code: "1111")
        c.close()
        XCTAssertEqual(wrong, .wrongCode)
        c = try await ch()
        let ok = try await LinkClient.pair(over: c, phoneId: "ph1", phoneName: "iPhone", code: "2468")
        c.close()
        guard case .ok(let key, let name) = ok else { return XCTFail("pas reliée : \(ok)") }
        XCTAssertEqual(name, "Télé Swift")
        // La liaison est refermée : un nouvel essai est « closed ».
        c = try await ch()
        let again = try await LinkClient.pair(over: c, phoneId: "ph2", phoneName: "iPhone", code: "2468")
        c.close()
        XCTAssertEqual(again, .closed)

        // Une vidéo, l'état, les commandes.
        let media = LinkMedia(url: "https://site.example/v.mp4", title: "Vidéo", headers: ["User-Agent": "x"], startSec: 30)
        c = try await ch()
        let r = try await LinkClient.request(over: c, key: key, phoneId: "ph1", LinkClient.playMessage(media))
        c.close()
        XCTAssertTrue(LinkWire.bool(r["ok"]))
        XCTAssertEqual(tv.played, media)
        c = try await ch()
        _ = try await LinkClient.request(over: c, key: key, phoneId: "ph1", LinkClient.controlMessage("seek", 95))
        c.close()
        c = try await ch()
        let st = LinkClient.status(from: try await LinkClient.request(over: c, key: key, phoneId: "ph1", LinkClient.statusMessage()))
        c.close()
        XCTAssertEqual(st, .init(active: true, playing: true, position: 95, duration: 5400, live: false))

        // Téléphone inconnu de la télé (elle l'a oublié).
        c = try await ch()
        do {
            _ = try await LinkClient.request(over: c, key: key, phoneId: "inconnu", LinkClient.statusMessage())
            XCTFail("aurait dû être refusé")
        } catch LinkClient.LinkError.unknownPhone {}
        c.close()
    }

    // MARK: - De bout en bout contre la fausse télé Java (copie de Wire.kt / TvLink.kt)

    func testAgainstJavaTv() async throws {
        guard let spec = ProcessInfo.processInfo.environment["TVCAST_LINK_TV"] else { throw XCTSkip("TVCAST_LINK_TV non donné") }
        let parts = spec.split(separator: ":")
        let host = String(parts[0]), port = Int(parts[1])!
        let code = ProcessInfo.processInfo.environment["TVCAST_LINK_CODE"] ?? "4821"
        func ch() async throws -> SocketChannel { try await SocketChannel.connect(host: host, port: port) }
        var c = try await ch()
        let wrong = try await LinkClient.pair(over: c, phoneId: "iphone-essai", phoneName: "iPhone d'essai", code: "0000")
        XCTAssertEqual(wrong, .wrongCode)
        c.close()
        c = try await ch()
        let res = try await LinkClient.pair(over: c, phoneId: "iphone-essai", phoneName: "iPhone d'essai", code: code)
        c.close()
        guard case .ok(let key, let name) = res else { return XCTFail("pas reliée : \(res)") }
        XCTAssertEqual(name, "Télé d'essai")
        let media = LinkMedia(url: "https://site.example/film.m3u8?a=1&b=é", title: "Film « essai »", mime: "application/vnd.apple.mpegurl",
                              headers: ["Referer": "https://site.example/"], subs: [.init(uri: "https://site.example/fr.srt", name: "Sous-titres")],
                              defaultSub: 0, pageUrl: "https://site.example/", startSec: 42.5, posterUrl: "https://img.example/a.jpg", season: 1)
        for msg in [LinkClient.playMessage(media), LinkClient.controlMessage("toggle"), LinkClient.controlMessage("seek", 120)] {
            c = try await ch()
            let r = try await LinkClient.request(over: c, key: key, phoneId: "iphone-essai", msg)
            XCTAssertTrue(LinkWire.bool(r["ok"]))
            c.close()
        }
        c = try await ch()
        let st = LinkClient.status(from: try await LinkClient.request(over: c, key: key, phoneId: "iphone-essai", LinkClient.statusMessage()))
        c.close()
        XCTAssertEqual(st, .init(active: true, playing: false, position: 120, duration: 5400, live: false))
        c = try await ch()
        _ = try await LinkClient.request(over: c, key: key, phoneId: "iphone-essai", LinkClient.controlMessage("stop"))
        c.close()
        c = try await ch()
        let end = try await LinkClient.request(over: c, key: key, phoneId: "iphone-essai", LinkClient.statusMessage())
        XCTAssertFalse(LinkClient.status(from: end).active)
        c.close()
    }
}

/// Côté télé de TvLink.kt, en Swift, sur 127.0.0.1 (port au hasard).
final class FakeSwiftTv {
    private let listenFd: Int32
    let port: Int
    private var code: String?
    private var tries = 0
    private var peers: [String: Data] = [:]
    private let lock = NSLock()
    private var _played: LinkMedia?
    private var pos = 0.0, playing = false, active = false
    var played: LinkMedia? { lock.withLock { _played } }

    init(code: String) throws {
        self.code = code
        #if canImport(Glibc)
        listenFd = socket(AF_INET, Int32(SOCK_STREAM.rawValue), 0)
        #else
        listenFd = socket(AF_INET, SOCK_STREAM, 0)
        #endif
        var yes: Int32 = 1
        setsockopt(listenFd, SOL_SOCKET, SO_REUSEADDR, &yes, socklen_t(MemoryLayout<Int32>.size))
        var addr = sockaddr_in()
        addr.sin_family = sa_family_t(AF_INET)
        addr.sin_port = 0
        inet_pton(AF_INET, "127.0.0.1", &addr.sin_addr)
        var len = socklen_t(MemoryLayout<sockaddr_in>.size)
        let fd = listenFd
        guard withUnsafePointer(to: &addr, { $0.withMemoryRebound(to: sockaddr.self, capacity: 1) { bind(fd, $0, len) } }) == 0,
              listen(fd, 8) == 0 else { throw LinkWire.WireError.closed }
        _ = withUnsafeMutablePointer(to: &addr) { $0.withMemoryRebound(to: sockaddr.self, capacity: 1) { getsockname(fd, $0, &len) } }
        port = Int(UInt16(bigEndian: addr.sin_port))
        Thread.detachNewThread { [weak self] in
            while true {
                let s = accept(fd, nil, nil)
                if s < 0 { return }
                guard let self else { _ = posixClose(s); return }
                let ch = SocketChannel(fd: s, readTimeout: 5)
                let done = DispatchSemaphore(value: 0)
                Task { await self.handle(ch); ch.close(); done.signal() }
                done.wait()
            }
        }
    }

    func stop() { shutdown(listenFd, Int32(SHUT_RDWR)); _ = posixClose(listenFd) }

    private func handle(_ ch: SocketChannel) async {
        do {
            let first = try await ch.readFrame()
            switch first["t"] as? String {
            case "hello": try await pair(first, ch)
            case "msg": try await message(first, ch)
            default: break
            }
        } catch {}
    }

    private func pair(_ hello: [String: Any], _ ch: SocketChannel) async throws {
        let mine = LinkWire.keyPair()
        try await ch.writeFrame(["pub": LinkWire.b64(LinkWire.publicDer(mine)), "id": "tv-swift", "name": "Télé Swift"])
        let key = try LinkWire.shared(mine, theirs: LinkWire.unb64(hello["pub"] as! String)!)
        let proof = try await ch.readFrame()["proof"] as? String ?? ""
        let (ok, c) = lock.withLock { () -> (Bool, String?) in
            let c = code
            let ok = c != nil && tries < 5 && proof == LinkWire.proof(key: key, code: c!)
            if !ok { tries += 1; if tries >= 5 { code = nil } } else { peers[hello["id"] as! String] = key; code = nil }
            return (ok, c)
        }
        let reply: [String: Any] = ok ? ["ok": true, "name": "Télé Swift"] : ["ok": false, "why": c == nil ? "closed" : "code"]
        try await ch.writeFrame(try LinkWire.seal(key: key, reply))
    }

    private func message(_ first: [String: Any], _ ch: SocketChannel) async throws {
        let key = lock.withLock { peers[first["id"] as? String ?? ""] }
        guard let key else { try await ch.writeFrame(["ok": false, "why": "unknown"]); return }
        let m = try LinkWire.open(key: key, first)
        let reply = lock.withLock { () -> [String: Any] in
        var reply: [String: Any] = ["ok": true, "name": "Télé Swift"]
        switch m["t"] as? String {
        case "play":
            _played = LinkMedia(json: m["media"] as? [String: Any] ?? [:]); active = true; playing = true; pos = _played?.startSec ?? 0
        case "ctl":
            switch m["a"] as? String {
            case "toggle": playing.toggle()
            case "seek": pos = LinkWire.double(m["v"])
            case "stop": active = false; playing = false
            default: break
            }
        case "status":
            reply.merge(["active": active, "playing": playing, "pos": pos, "dur": 5400.0, "live": false]) { a, _ in a }
        default: break
        }
        return reply
        }
        try await ch.writeFrame(try LinkWire.seal(key: key, reply))
    }
}

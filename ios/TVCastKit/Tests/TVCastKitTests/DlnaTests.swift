import XCTest
@testable import TVCastKit

final class DlnaTests: XCTestCase {
    static let desc = """
    <?xml version="1.0"?><root xmlns="urn:schemas-upnp-org:device-1-0"><device><deviceType>urn:schemas-upnp-org:device:MediaRenderer:1</deviceType>
    <friendlyName>55OLED760/12 Test(10.0.2.2)</friendlyName><manufacturer>Smart TV</manufacturer><modelName>Smart TV</modelName><UDN>uuid:fake-philips</UDN><serviceList>
    <service><serviceType>urn:schemas-upnp-org:service:RenderingControl:1</serviceType><controlURL>/rcr_control</controlURL></service>
    <service><serviceType>urn:schemas-upnp-org:service:ConnectionManager:1</serviceType><controlURL>/cmr_control</controlURL></service>
    <service><serviceType>urn:schemas-upnp-org:service:AVTransport:1</serviceType><controlURL>/avt_control</controlURL></service></serviceList></device></root>
    """

    func testParseDescription() throws {
        let r = try XCTUnwrap(Dlna.parseDescription(Self.desc, finalUrl: "http://10.0.2.2:49152/description.xml"))
        XCTAssertEqual(r.name, "55OLED760/12 Test")
        XCTAssertEqual(r.udn, "uuid:fake-philips")
        XCTAssertEqual(r.avUrl, "http://10.0.2.2:49152/avt_control")
        XCTAssertEqual(r.rcUrl, "http://10.0.2.2:49152/rcr_control")
        XCTAssertEqual(r.cmUrl, "http://10.0.2.2:49152/cmr_control")
        XCTAssertEqual(r.host, "10.0.2.2")
    }

    func testNotARenderer() {
        let x = "<root><device><serviceList><service><serviceType>urn:schemas-upnp-org:service:ContentDirectory:1</serviceType><controlURL>/cd</controlURL></service></serviceList></device></root>"
        XCTAssertNil(Dlna.parseDescription(x, finalUrl: "http://1.2.3.4/d.xml"))
    }

    func testTags() {
        XCTAssertEqual(Upnp.tag("<s:Body><u:R><CurrentVolume>12</CurrentVolume></u:R></s:Body>", "CurrentVolume"), "12")
        XCTAssertEqual(Upnp.tag("<a:errorCode attr=\"1\"> 701 </a:errorCode>", "errorCode"), "701")
        XCTAssertNil(Upnp.tag("<RelTimeX>1</RelTimeX>", "RelTime"))
        XCTAssertEqual(Upnp.tags("<x><i>1</i><i>2</i></x>", "i"), ["1", "2"])
    }

    func testSsdpHeaders() {
        let m = "HTTP/1.1 200 OK\r\nST: urn:schemas-upnp-org:device:MediaRenderer:1\r\nLocation: http://192.168.1.20:49152/description.xml\r\n\r\n"
        XCTAssertEqual(Upnp.location(m), "http://192.168.1.20:49152/description.xml")
        XCTAssertTrue(Dlna.isRendererMessage(m))
        XCTAssertFalse(Dlna.isRendererMessage("HTTP/1.1 200 OK\r\nST: upnp:rootdevice\r\n\r\n"))
    }

    func testHms() {
        XCTAssertEqual(Dlna.hms(3725), "1:02:05")
        XCTAssertEqual(Dlna.parseHms("1:02:05"), 3725)
        XCTAssertEqual(Dlna.parseHms("0:00:12.500"), 12.5)
        XCTAssertEqual(Dlna.parseHms("NOT_IMPLEMENTED"), 0)
    }

    func testMime() {
        let sinks = Dlna.parseSinks("http-get:*:video/mpeg:*,http-get:*:video/mp4:*,http-get:*:*:*")
        XCTAssertEqual(sinks, ["video/mpeg", "video/mp4"])
        XCTAssertEqual(Dlna.adaptMime("video/mp2t", sinks: sinks), "video/mpeg")
        XCTAssertEqual(Dlna.adaptMime("video/mp4", sinks: sinks), "video/mp4")
        XCTAssertEqual(Dlna.adaptMime("video/x-matroska", sinks: []), "video/x-matroska")
    }

    func testDidl() {
        let d = Dlna.didl(title: "Big & Buck", url: "http://h/v.mp4?a=1&b=2", mime: "video/mp4", subtitleUrl: "http://h/s.srt", durationSec: 61)
        XCTAssertTrue(d.contains("<dc:title>Big &amp; Buck</dc:title>"))
        XCTAssertTrue(d.contains(">http://h/v.mp4?a=1&amp;b=2</res>"))
        XCTAssertTrue(d.contains("duration=\"0:01:01.000\""))
        XCTAssertTrue(d.contains("sec:CaptionInfoEx"))
        XCTAssertTrue(d.contains("object.item.videoItem"))
    }

    /// Contre la fausse télé de tools/test-tele (python3 faketv.py, ADB=true) si elle tourne.
    func testFakeTv() async throws {
        try XCTSkipUnless(LocalNet.portOpen("127.0.0.1", 49152, timeoutMs: 300), "fausse télé absente")
        let found = Found()
        await Discovery.discover(timeout: 2, multicast: false, hosts: ["127.0.0.1"], probePorts: [49152]) { r in
            found.add(r)
        }
        let r = try XCTUnwrap(found.all.first)
        XCTAssertEqual(r.udn, "uuid:fake-philips")
        let vol = try await Dlna.volume(r)
        XCTAssertEqual(vol, 12)
        try await Dlna.setVolume(r, 20)
        let sinks = try await Dlna.sinkMimes(r)
        XCTAssertTrue(sinks.contains("video/mp4"))
        _ = try await Dlna.transportState(r)
    }
}

final class Found: @unchecked Sendable {
    private let lock = NSLock()
    private var items: [Renderer] = []
    func add(_ r: Renderer) { lock.lock(); items.append(r); lock.unlock() }
    var all: [Renderer] { lock.lock(); defer { lock.unlock() }; return items }
}

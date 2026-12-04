package com.rollandostudio.universaltvcast.net

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NetHelpersTest {
    @Test fun encodeQueryOrPath() {
        assertEquals("Le+Bureau+%26+co", Http.enc("Le Bureau & co"))
        assertEquals("Le%20Bureau%20%26%20co", Http.enc("Le Bureau & co", pathSafe = true))
        assertEquals("%C3%A9t%C3%A9", Http.enc("été"))
    }

    @Test fun resolveRelative() {
        assertEquals("https://cdn.x/v/seg1.ts", Http.resolve("https://cdn.x/v/index.m3u8", "seg1.ts"))
        assertEquals("https://cdn.x/a/b.ts", Http.resolve("https://cdn.x/v/index.m3u8", " /a/b.ts "))
        assertEquals("http://o/s.ts", Http.resolve("https://cdn.x/v/index.m3u8", "http://o/s.ts"))
    }

    @Test fun mimeOfFiles() {
        assertEquals("video/x-matroska", Mime.guess("http://x/Film.mkv?t=1"))
        assertEquals("video/mp4", Mime.guess("http://x/sans-extension"))
        assertEquals("image/jpeg", Mime.forFile("Affiche.JPG"))
        assertEquals("video/x-ms-wmv", Mime.forFile("vieux.wmv"))
        assertEquals("video/mp2t", Mime.forFile("direct.m2ts"))
        assertEquals("application/octet-stream", Mime.forFile("notes.txt"))
        assertTrue("mkv" in Mime.VIDEO && "flac" in Mime.AUDIO && "heic" in Mime.PHOTO)
    }

    @Test fun upnpMessages() {
        val reply = "HTTP/1.1 200 OK\r\nCACHE-CONTROL: max-age=1800\r\nLocation: http://192.168.1.20:49152/description.xml \r\nST: upnp:rootdevice\r\n"
        assertEquals("http://192.168.1.20:49152/description.xml", Upnp.location(reply))
        assertNull(Upnp.location("NOTIFY * HTTP/1.1\r\nNT: upnp:rootdevice\r\n"))
        assertEquals("<DIDL-Lite><item>Tom & Jerry</item></DIDL-Lite>",
            Upnp.unescape("&lt;DIDL-Lite&gt;&lt;item&gt;Tom &amp; Jerry&lt;/item&gt;&lt;/DIDL-Lite&gt;"))
        assertEquals("a &lt; b &amp; &quot;c&quot;", Upnp.esc("a < b & \"c\""))
        assertEquals("Tom & Jerry", Upnp.unescape(Upnp.esc("Tom & Jerry")))
    }

    @Test fun upnpDescription() {
        val doc = Upnp.xml("""<?xml version="1.0"?><root xmlns="urn:schemas-upnp-org:device-1-0"><device>
            <friendlyName> Salon </friendlyName><UDN>uuid:1</UDN><serviceList><service>
            <serviceType>urn:schemas-upnp-org:service:AVTransport:1</serviceType><controlURL>/av/control</controlURL>
            </service></serviceList></device></root>""".toByteArray())
        val root = doc.documentElement
        assertEquals(" Salon ", Upnp.text(root, "friendlyName"))
        assertEquals("/av/control", Upnp.text(root, "controlURL"))
        assertNull(Upnp.text(root, "URLBase"))
        assertFalse(Upnp.text(root, "UDN").isNullOrEmpty())
    }
}

package com.rollandostudio.universaltvcast.net

import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.net.ServerSocket
import kotlin.concurrent.thread
import java.util.concurrent.atomic.AtomicInteger

/** Une source interrogée une seule fois à l'ouverture, quel que soit le nombre de sondes. */
class ProbeTest {
    private lateinit var server: ServerSocket
    private val requests = AtomicInteger()
    private val body = ByteArray(3_000_000) { (it * 31 % 251).toByte() }

    /** Petit serveur HTTP : la vidéo (avec plages) sur toutes les adresses, sauf « /gone » (404). */
    @Before fun start() {
        server = ServerSocket(0)
        thread(isDaemon = true) {
            while (!server.isClosed) {
                val s = runCatching { server.accept() }.getOrNull() ?: break
                thread(isDaemon = true) {
                    s.use {
                        val r = s.getInputStream().bufferedReader(Charsets.ISO_8859_1)
                        val lines = generateSequence { r.readLine()?.takeIf { it.isNotEmpty() } }.toList()
                        requests.incrementAndGet()
                        val out = s.getOutputStream()
                        if (lines.first().contains("/gone")) {
                            out.write("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray()); return@use
                        }
                        val m = lines.firstNotNullOfOrNull { Regex("(?i)^range: bytes=(\\d+)-(\\d+)").find(it) }
                        val (a, b) = if (m != null) m.groupValues[1].toInt() to minOf(m.groupValues[2].toInt(), body.size - 1) else 0 to body.size - 1
                        val head = StringBuilder(if (m != null) "HTTP/1.1 206 Partial Content\r\n" else "HTTP/1.1 200 OK\r\n")
                            .append("Content-Type: video/x-matroska\r\nContent-Length: ${b - a + 1}\r\nConnection: close\r\n")
                        if (m != null) head.append("Content-Range: bytes $a-$b/${body.size}\r\n")
                        runCatching { out.write(head.append("\r\n").toString().toByteArray()); out.write(body, a, b - a + 1); out.flush() }
                    }
                }
            }
        }
    }

    @After fun stop() = server.close()

    private fun url(name: String) = "http://127.0.0.1:${server.localPort}/$name.mkv"

    @Test fun infoThenHeadsShareRequests() {
        val u = url("a")
        val i = Probe.info(u, emptyMap())
        assertEquals(206, i.code)
        assertEquals(body.size.toLong(), i.total)
        assertTrue(i.ranges)
        assertArrayEquals(body.copyOf(1024), i.first)
        // Deuxième sonde (détection HLS, taille pour les sous-titres) : aucune nouvelle demande.
        Probe.info(u, emptyMap())
        assertEquals(1, requests.get())
        // En-tête MP4 (16 octets) : dans ce qui est déjà lu.
        assertArrayEquals(body.copyOf(16), Probe.cached(u, 0, 16))
        // Pistes du MKV (2 Mo), puis chapitres et en-tête à corriger : une seule demande de plus.
        assertArrayEquals(body.copyOf(Probe.HEAD_MAX), Probe.head(u, emptyMap(), Probe.HEAD_MAX))
        assertArrayEquals(body.copyOf(256 * 1024), Probe.head(u, emptyMap(), 256 * 1024))
        assertArrayEquals(body.copyOfRange(100, 200), Probe.cached(u, 100, 100))
        assertEquals(2, requests.get())
        assertEquals(null, Probe.cached(u, Probe.HEAD_MAX.toLong(), 10))
    }

    @Test fun refusalIsNotKept() {
        val u = "http://127.0.0.1:${server.localPort}/gone"
        assertEquals(404, Probe.info(u, emptyMap()).code)
        assertEquals(0, Probe.info(u, emptyMap()).first.size)
    }
}

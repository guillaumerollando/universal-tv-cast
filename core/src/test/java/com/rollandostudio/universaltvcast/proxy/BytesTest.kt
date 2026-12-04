package com.rollandostudio.universaltvcast.proxy

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer

class BytesTest {
    private fun box(type: String, body: ByteArray) =
        ByteBuffer.allocate(8 + body.size).putInt(8 + body.size).put(type.toByteArray()).put(body).array()

    @Test fun integers() {
        val b = byteArrayOf(0xFF.toByte(), 0, 0, 1, 0, 0, 0, 2)
        assertEquals(0xFF000001L, Bytes.u32(b, 0))
        assertEquals((0xFF000001L shl 32) or 2L, Bytes.u64(b, 0))
    }

    @Test fun boxesInARow() {
        val out = ByteArrayOutputStream()
        out.write(box("ftyp", ByteArray(4)))
        out.write(box("moov", box("trak", ByteArray(2))))
        // Taille sur 64 bits (« 1 » puis la vraie taille).
        out.write(ByteBuffer.allocate(20).putInt(1).put("mdat".toByteArray()).putLong(20).putInt(7).array())
        val b = out.toByteArray()
        val top = Bytes.boxes(b)
        assertEquals(listOf("ftyp", "moov", "mdat"), top.map { it.type })
        assertEquals(16, top[2].header)
        assertEquals(b.size, top[2].end)
        val moov = top[1]
        assertEquals(listOf("trak"), Bytes.boxes(b, moov.body, moov.end).map { it.type })
        // Boîte coupée : on s'arrête avant elle.
        assertEquals(listOf("ftyp", "moov"), Bytes.boxes(b.copyOf(b.size - 3)).map { it.type })
        // Taille 0 : jusqu'au bout.
        val last = ByteBuffer.allocate(12).putInt(0).put("mdat".toByteArray()).putInt(5).array()
        assertEquals(12, Bytes.boxes(last).single().size)
    }

    @Test fun tsResync() {
        val packets = ByteArray(188 * 3) { if (it % 188 == 0) 0x47 else 0 }
        val junk = byteArrayOf(1, 0x47, 2) // un faux octet de synchro dans le bruit
        val d = junk + packets
        assertEquals(1, Bytes.tsStart(d, 752))
        assertEquals(3, Bytes.tsStart(d, 752, confirm = 1))
        assertEquals(3, Bytes.tsStart(d, 752, confirm = 2))
        assertNull(Bytes.tsStart(d, 3, confirm = 1))
        // Le premier paquet de confirmation doit être là.
        assertNull(Bytes.tsStart(byteArrayOf(0x47, 0, 0), 3, confirm = 1))
        assertArrayEquals(packets, Hls.syncTs(d))
        assertArrayEquals(packets, Hls.syncTs(packets))
    }
}

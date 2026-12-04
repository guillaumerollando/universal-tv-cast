package com.rollandostudio.universaltvcast.proxy

/** Lecture des formats vidéo : entiers gros-boutistes, boîtes MP4, synchro MPEG-TS. Une seule version pour le relais. */
object Bytes {
    fun u32(b: ByteArray, p: Int): Long =
        ((b[p].toLong() and 0xFF) shl 24) or ((b[p + 1].toLong() and 0xFF) shl 16) or
            ((b[p + 2].toLong() and 0xFF) shl 8) or (b[p + 3].toLong() and 0xFF)

    fun u64(b: ByteArray, p: Int): Long = (u32(b, p) shl 32) or u32(b, p + 4)

    /** Une boîte MP4 : type (« moov »…), début, fin, et début de son contenu (après l'en-tête de 8 ou 16 octets). */
    class Box(val type: String, val start: Int, val end: Int, val body: Int) {
        val size: Int get() = end - start
        val header: Int get() = body - start
    }

    /**
     * Les boîtes à la suite entre [from] et [to] (taille sur 64 bits, ou « jusqu'au bout » quand elle vaut 0).
     * S'arrête à la première boîte coupée ou incohérente.
     */
    inline fun forEachBox(b: ByteArray, from: Int, to: Int, f: (Box) -> Unit) {
        var p = from
        while (p + 8 <= to) {
            var size = u32(b, p)
            var h = 8
            if (size == 1L && p + 16 <= to) { size = u64(b, p + 8); h = 16 }
            if (size == 0L) size = (to - p).toLong()
            if (size < h || p + size > to) return
            f(Box(String(b, p + 4, 4, Charsets.ISO_8859_1), p, (p + size).toInt(), p + h))
            p += size.toInt()
        }
    }

    fun boxes(b: ByteArray, from: Int = 0, to: Int = b.size): List<Box> =
        mutableListOf<Box>().also { out -> forEachBox(b, from, to) { out += it } }

    /** Octet de synchro d'un paquet MPEG-TS (188 octets). */
    const val TS_SYNC: Byte = 0x47

    /**
     * Début du flux MPEG-TS : premier octet de synchro parmi les [within] premiers, confirmé par [confirm] paquets
     * suivants (le premier doit être là ; les autres, seulement s'ils sont dans les données).
     */
    fun tsStart(d: ByteArray, within: Int, confirm: Int = 0): Int? {
        for (i in 0 until minOf(within, d.size)) {
            if (d[i] != TS_SYNC) continue
            var ok = true
            for (k in 1..confirm) {
                val q = i + 188 * k
                if (q >= d.size) { if (k == 1) ok = false; break }
                if (d[q] != TS_SYNC) { ok = false; break }
            }
            if (ok) return i
        }
        return null
    }
}

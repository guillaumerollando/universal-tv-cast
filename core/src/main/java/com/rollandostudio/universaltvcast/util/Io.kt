package com.rollandostudio.universaltvcast.util

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream

/** Lectures bornées d'un flux (début d'un fichier, morceau d'une vidéo) : une seule version pour tout le moteur. */
object Io {
    /** Copie au plus [max] octets de [ins] vers [out] ; renvoie le nombre d'octets copiés (moins à la fin du flux). */
    fun copyUpTo(ins: InputStream, out: OutputStream, max: Long): Long {
        val buf = ByteArray(64 * 1024)
        var done = 0L
        while (done < max) {
            val n = ins.read(buf, 0, minOf(buf.size.toLong(), max - done).toInt())
            if (n < 0) break
            out.write(buf, 0, n)
            done += n
        }
        return done
    }

    /** Lit au plus [max] octets (`readNBytes` n'existe qu'à partir d'Android 13). */
    fun readUpTo(ins: InputStream, max: Int): ByteArray =
        ByteArrayOutputStream(minOf(max, 256 * 1024)).also { copyUpTo(ins, it, max.toLong()) }.toByteArray()
}

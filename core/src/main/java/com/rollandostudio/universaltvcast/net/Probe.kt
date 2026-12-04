package com.rollandostudio.universaltvcast.net

import android.content.Context
import android.net.Uri
import com.rollandostudio.universaltvcast.util.Io
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Le début d'une source, lu une fois pour tous ceux qui en ont besoin à l'ouverture d'une vidéo : le relais (taille,
 * type, plages acceptées), la détection HLS / DASH, les voix et sous-titres intégrés, les chapitres, l'en-tête MKV
 * à corriger. Sans cela, la même source était interrogée six ou sept fois, et le début d'un MKV lu trois fois.
 */
object Probe {
    /** Ce qu'il faut lire du début d'un fichier pour ses pistes et ses chapitres (MKV). */
    const val HEAD_MAX = 2_097_152
    /** Premiers octets demandés avec la première réponse (assez pour reconnaître une liste HLS ou un manifeste). */
    private const val FIRST = 1024

    /** Première réponse de la source : code, type, taille totale (-1 inconnue), plages acceptées, premiers octets. */
    class Info(val code: Int, val type: String?, val total: Long, val ranges: Boolean, val first: ByteArray, val at: Long) {
        /** Une réponse correcte vaut 10 min ; un refus seulement quelques secondes (il peut être passager). */
        val fresh: Boolean get() = System.currentTimeMillis() - at < if (code < 400) 600_000 else 5_000
    }

    private class Entry {
        @Volatile var info: CompletableFuture<Info>? = null
        /** Début du fichier déjà lu, et s'il s'agit du fichier entier (plus court que ce qui était demandé). */
        @Volatile var head: ByteArray? = null
        @Volatile var whole = false
        val at = System.currentTimeMillis()
    }

    /** Les dernières sources ouvertes (quelques-unes, pour dix minutes) ; une par adresse. */
    private val entries = object : LinkedHashMap<String, Entry>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Entry>?) = size > 6
    }

    private fun entry(key: String): Entry = synchronized(entries) {
        entries[key]?.takeIf { System.currentTimeMillis() - it.at < 600_000 } ?: Entry().also { entries[key] = it }
    }

    private val pool = Executors.newCachedThreadPool { r -> Thread(r, "tvcast-probe").apply { isDaemon = true } }

    /**
     * Première réponse de la source (un seul échange par adresse, partagé). Chacun attend au plus [waitMs] : une
     * source lente (torrent qui démarre) ne retient que ceux qui ont le temps. Lève l'erreur réseau s'il y en a une.
     */
    fun info(url: String, headers: Map<String, String>, waitMs: Long = 75_000): Info {
        val e = entry(url)
        val f = synchronized(e) {
            e.info?.takeIf { !it.isDone || it.isCompletedExceptionally.not() && it.get().fresh }
                ?: CompletableFuture.supplyAsync({ fetchInfo(url, headers) }, pool).also { e.info = it }
        }
        return try {
            f.get(waitMs, TimeUnit.MILLISECONDS)
        } catch (x: ExecutionException) {
            synchronized(e) { if (e.info === f) e.info = null } // erreur : le prochain réessaie
            throw x.cause ?: x
        }
    }

    /** Réponse déjà connue et récente, sans rien demander à la source. */
    fun recentInfo(url: String): Info? {
        val f = synchronized(entries) { entries[url] }?.info ?: return null
        if (!f.isDone || f.isCompletedExceptionally) return null
        return f.get().takeIf { it.fresh }
    }

    private fun fetchInfo(url: String, headers: Map<String, String>): Info {
        val c = Http.open(url, headers, "bytes=0-${FIRST - 1}", readTimeout = 60_000)
        try {
            val code = c.responseCode
            val type = c.contentType?.substringBefore(';')?.trim()
            val total = when (code) {
                206 -> c.getHeaderField("Content-Range")?.substringAfterLast('/')?.toLongOrNull() ?: -1
                else -> c.getHeaderField("Content-Length")?.toLongOrNull() ?: -1
            }
            val first = if (code >= 400) ByteArray(0) else runCatching { c.inputStream.use { readUpTo(it, FIRST, keepPartial = true) } }
                .getOrDefault(ByteArray(0))
            return Info(code, type, total, code == 206, first, System.currentTimeMillis())
        } finally {
            c.disconnect()
        }
    }

    /**
     * Les [n] premiers octets d'une source distante (moins si le fichier est plus court, ou si la source coupe en
     * route). Servis depuis ce qui a déjà été lu quand c'est assez ; sinon une demande « bytes=0-… ».
     */
    fun head(url: String, headers: Map<String, String>, n: Int, connectTimeout: Int = 5000, readTimeout: Int = 8000): ByteArray =
        cachedHead(url, n) { Http.open(url, headers, "bytes=0-${n - 1}", connectTimeout = connectTimeout, readTimeout = readTimeout).let { c ->
            try { c.inputStream.use { read(it, n, keepPartial = true) } } finally { c.disconnect() }
        } }

    /** Les [n] premiers octets d'un fichier du téléphone ou du réseau (partage SMB : lent, d'où la mémoire). */
    fun localHead(ctx: Context, uri: Uri, n: Int): ByteArray? = runCatching {
        cachedHead(uri.toString(), n) {
            ctx.contentResolver.openInputStream(uri)?.use { read(it, n, keepPartial = false) } ?: throw IOException("unreadable")
        }
    }.getOrNull()

    /** Plage [off, off+len) déjà lue (début du fichier), ou null : à demander à la source. */
    fun cached(url: String, off: Long, len: Int): ByteArray? {
        val e = synchronized(entries) { entries[url] } ?: return null
        val h = e.head ?: recentInfo(url)?.first ?: return null
        if (off + len > h.size && !(e.whole && off <= h.size)) return null
        return h.copyOfRange(off.toInt(), minOf(h.size.toLong(), off + len).toInt())
    }

    private fun cachedHead(key: String, n: Int, fetch: () -> Read): ByteArray {
        val e = entry(key)
        synchronized(e) {
            e.head?.let { h -> if (h.size >= n || e.whole) return h.copyOf(minOf(n, h.size)) }
            recentInfo(key)?.first?.let { f -> if (f.size >= n) return f.copyOf(n) }
            val r = fetch()
            if (r.bytes.size >= (e.head?.size ?: 0)) { e.head = r.bytes; e.whole = r.bytes.size < n && !r.cut }
            return r.bytes
        }
    }

    /** Octets lus ; [cut] : la lecture s'est arrêtée sur une erreur (pas à la fin du fichier). */
    private class Read(val bytes: ByteArray, val cut: Boolean)

    private fun read(ins: InputStream, max: Int, keepPartial: Boolean): Read {
        val out = java.io.ByteArrayOutputStream(minOf(max, 256 * 1024))
        val cut = try {
            Io.copyUpTo(ins, out, max.toLong()); false
        } catch (e: IOException) {
            if (!keepPartial || out.size() == 0) throw e
            true
        }
        return Read(out.toByteArray(), cut)
    }

    /** Lit au plus [max] octets (`readNBytes` n'existe qu'à partir d'Android 13). */
    fun readUpTo(ins: InputStream, max: Int, keepPartial: Boolean = false): ByteArray = read(ins, max, keepPartial).bytes
}

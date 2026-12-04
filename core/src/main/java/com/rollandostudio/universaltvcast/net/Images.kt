package com.rollandostudio.universaltvcast.net

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/**
 * Chargement d'images (logos, affiches, fonds) : réduites à la taille utile, gardées en mémoire (24 Mo au plus) et
 * sur le téléphone (dossier cache, 30 Mo au plus) : un logo déjà vu s'affiche aussitôt, même après un redémarrage.
 */
object Images {
    private val cache = object : LruCache<String, Bitmap>(24 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }
    private val missing = HashSet<String>()
    /**
     * Pas plus de 3 téléchargements par serveur à la fois : un mur d'affiches en demande des dizaines d'un coup, et
     * certains (Wikimedia) refusent alors en « trop de demandes ».
     */
    private val gates = java.util.concurrent.ConcurrentHashMap<String, kotlinx.coroutines.sync.Semaphore>()
    private fun gate(url: String) = gates.getOrPut(runCatching { java.net.URI(url).host }.getOrNull() ?: "") { kotlinx.coroutines.sync.Semaphore(3) }
    @Volatile private var dir: java.io.File? = null
    private const val DISK_MAX = 30L * 1024 * 1024

    @Volatile private var app: android.content.Context? = null

    fun init(ctx: android.content.Context) {
        app = ctx.applicationContext
        if (dir != null) return
        dir = java.io.File(ctx.cacheDir, "images").apply { mkdirs() }
        // Ménage au démarrage : on garde les plus récemment utilisées.
        Thread { trim() }.start()
    }

    private fun trim() {
        val files = dir?.listFiles()?.sortedByDescending { it.lastModified() } ?: return
        var total = 0L
        files.forEach { f -> total += f.length(); if (total > DISK_MAX) f.delete() }
    }

    private fun fileFor(url: String, maxSide: Int): java.io.File? = dir?.let { d ->
        val h = java.security.MessageDigest.getInstance("SHA-1").digest("$maxSide|$url".toByteArray())
        java.io.File(d, h.joinToString("") { "%02x".format(it) } + ".webp")
    }

    fun peek(url: String?): Bitmap? = url?.let { cache.get(it) }

    suspend fun load(url: String, maxSide: Int = 1280): Bitmap? = withContext(Dispatchers.IO) {
        cache.get(url)?.let { return@withContext it }
        if (synchronized(missing) { url in missing }) return@withContext null
        val file = fileFor(url, maxSide)
        if (file != null && file.exists()) {
            BitmapFactory.decodeFile(file.path)?.let { b ->
                file.setLastModified(System.currentTimeMillis())
                cache.put(url, b)
                return@withContext b
            }
        }
        // Erreur passagère (serveur occupé, réseau lent) : on réessaiera plus tard ; seule une vraie absence est retenue.
        var transient = false
        val bmp = runCatching {
            // Image rangée sur le NAS à côté du film (« poster.jpg ») : lue par le partage, comme la vidéo.
            val bytes = if (url.startsWith("content:")) gate(url).withPermit {
                app!!.contentResolver.openInputStream(android.net.Uri.parse(url))!!.use { it.readBytes() }
            } else {
                val f = gate(url).withPermit { Http.fetch(url, emptyMap(), connectTimeout = 8000) }
                // Image supprimée chez Imgur : il renvoie une image « n'existe plus » à la place ; on la traite comme absente.
                if (f.finalUrl.contains("imgur.com/removed")) return@runCatching null
                f.bytes
            }
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSide) sample *= 2
            val raw = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
            // Réduite à la taille utile (un logo de 2000 px n'occupe pas 16 Mo pour une tuile de 96 dp).
            val big = maxOf(raw.width, raw.height)
            if (big > maxSide) Bitmap.createScaledBitmap(raw, raw.width * maxSide / big, raw.height * maxSide / big, true) else raw
        }.onFailure { e ->
            // 404 & co : absente pour de bon ; 429 (trop de demandes), 5xx, coupure réseau : passager.
            transient = e is java.io.IOException && !(e is com.rollandostudio.universaltvcast.net.HttpError && e.code in 400..499 && e.code != 429)
        }.getOrNull()
        if (bmp == null) { if (!transient) synchronized(missing) { missing += url } } else {
            cache.put(url, bmp)
            if (file != null) runCatching {
                @Suppress("DEPRECATION")
                // Logos : sans perte (traits nets) ; affiches et fonds : compressées.
                val fmt = when {
                    android.os.Build.VERSION.SDK_INT < 30 -> Bitmap.CompressFormat.WEBP
                    maxSide <= 400 -> Bitmap.CompressFormat.WEBP_LOSSLESS
                    else -> Bitmap.CompressFormat.WEBP_LOSSY
                }
                val tmp = java.io.File(file.path + ".tmp")
                tmp.outputStream().use { bmp.compress(fmt, if (maxSide <= 400) 100 else 85, it) }
                tmp.renameTo(file)
            }
        }
        bmp
    }
}

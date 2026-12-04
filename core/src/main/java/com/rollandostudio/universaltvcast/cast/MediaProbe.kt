package com.rollandostudio.universaltvcast.cast

import android.content.Context
import android.net.Uri
import com.rollandostudio.universaltvcast.net.Http
import com.rollandostudio.universaltvcast.net.Mime
import com.rollandostudio.universaltvcast.net.Probe
import com.rollandostudio.universaltvcast.util.Io
import com.rollandostudio.universaltvcast.proxy.Hls

/** Petites lectures du début d'une source : est-ce une liste HLS, a-t-elle des sous-titres intégrés ? */
internal object MediaProbe {
    /**
     * Ce qu'un fichier contient déjà : langues des sous-titres (MKV) et voix (MKV, MP4 / MOV, TS).
     */
    class Inside(val subs: List<String>, val voices: List<com.rollandostudio.universaltvcast.proxy.Voices.Voice>)

    fun embedded(app: Context, m: Media): Inside {
        val V = com.rollandostudio.universaltvcast.proxy.Voices
        val ext = Mime.ext(m.fileName ?: m.title).ifEmpty { Mime.ext(m.url) }
        val mime = m.mime.orEmpty()
        val none = Inside(emptyList(), emptyList())
        return when {
            ext in setOf("mkv", "webm") || mime.contains("matroska") || mime.contains("webm") -> {
                val head = mkvHead(app, m) ?: return none
                val audio = com.rollandostudio.universaltvcast.proxy.MkvProbe.audioTracks(head)
                Inside(com.rollandostudio.universaltvcast.proxy.MkvProbe.subtitleLanguages(head), audio.mapIndexed { i, a ->
                    com.rollandostudio.universaltvcast.proxy.Voices.Voice("mkv:${a.number}", a.name.ifBlank { V.langName(a.lang) ?: "#${i + 1}" }, a.lang, a.default)
                })
            }
            ext in setOf("mp4", "m4v", "mov") || mime.contains("mp4") || mime.contains("quicktime") -> {
                val r = reader(app, m) ?: return none
                val tracks = V.mp4Tracks(r.first, r.second)
                Inside(emptyList(), V.mp4Voices(tracks))
            }
            ext in setOf("ts", "m2t", "mts") || mime.contains("mp2t") || mime == "video/mpeg" -> {
                val r = reader(app, m) ?: return none
                val info = V.tsInfo(r.second(0, minOf(r.first, 2_000_000L).toInt())) ?: return none
                Inside(emptyList(), V.tsVoices(info))
            }
            else -> none
        }
    }

    /** Lecture d'une plage du fichier (taille, lecteur), sur le téléphone ou par le réseau. */
    private fun reader(app: Context, m: Media): Pair<Long, (Long, Int) -> ByteArray>? {
        if (m.isLocal) {
            val uri = Uri.parse(m.url)
            val size = runCatching { app.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } }.getOrNull() ?: return null
            if (size <= 0) return null
            return size to { off, len ->
                app.contentResolver.openInputStream(uri)?.use { ins ->
                    var left = off
                    while (left > 0) { val k = ins.skip(left); if (k <= 0) break; left -= k }
                    Io.readUpTo(ins, len)
                } ?: ByteArray(0)
            }
        }
        // Taille connue par la première réponse de la source (partagée avec le relais), si elle accepte les plages.
        val info = Probe.info(m.url, m.headers, waitMs = 10_000)
        val size = if (info.ranges) info.total else -1L
        if (size <= 0) return null
        return size to { off, len ->
            // Début du fichier déjà lu (en-tête MP4, début d'un TS) : servi sans redemander.
            Probe.cached(m.url, off, len) ?: if (off == 0L && len <= Probe.HEAD_MAX) Probe.head(m.url, m.headers, len) else {
                val h = Http.open(m.url, m.headers, "bytes=$off-${off + len - 1}", connectTimeout = 5000, readTimeout = 8000)
                try { if (h.responseCode == 206 || off == 0L) h.inputStream.use { Io.readUpTo(it, len) } else ByteArray(0) } finally { h.disconnect() }
            }
        }
    }

    /** Début d'un MKV : de quoi lire ses pistes, et ses chapitres ensuite ([Skips]) sans relire la source. */
    private fun mkvHead(app: Context, m: Media): ByteArray? =
        if (m.isLocal) Probe.localHead(app, Uri.parse(m.url), Probe.HEAD_MAX)
        else Probe.head(m.url, m.headers, Probe.HEAD_MAX)

    fun sniffHls(m: Media): Boolean = runCatching {
        // Première réponse de la source, partagée avec le relais (qui la demande au même moment).
        val i = Probe.info(m.url, m.headers, waitMs = 38_000)
        if (i.code >= 400) return@runCatching false
        if (i.type?.contains("mpegurl", true) == true || i.type?.contains("dash+xml", true) == true) return@runCatching true
        val b = i.first.copyOf(minOf(i.first.size, 512))
        // Liste HLS, ou manifeste DASH (traité de la même façon).
        b.isNotEmpty() && (Hls.isPlaylist(b) || com.rollandostudio.universaltvcast.proxy.Dash.isDash("", b))
    }.getOrDefault(false)
}

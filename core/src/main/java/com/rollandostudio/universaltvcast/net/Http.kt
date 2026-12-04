package com.rollandostudio.universaltvcast.net

import java.io.IOException
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket
import java.net.URL
import java.net.URLEncoder

class HttpError(val code: Int) : IOException("HTTP $code")

/** Petites aides HTTP : redirections suivies à la main (y compris http ↔ https). */
object Http {
    const val DEFAULT_UA =
        "Mozilla/5.0 (Linux; Android 14; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

    /** Nom de l'appli auprès des services publics qui demandent qui les interroge (Wikimedia, Radio Browser…). */
    const val APP_UA = "UniversalTVCast/1.0 (+https://rollandostudio.com)"

    /**
     * Encode un texte pour une adresse. [pathSafe] : les espaces en « %20 » (dans un chemin, « + » resterait un « + ») ;
     * sinon « + », comme dans un paramètre de recherche.
     */
    fun enc(s: String, pathSafe: Boolean = false): String =
        URLEncoder.encode(s, "UTF-8").let { if (pathSafe) it.replace("+", "%20") else it }

    /** Adresse [ref] (relative ou non) lue depuis la page ou la liste [base]. */
    fun resolve(base: String, ref: String): String = URL(URL(base), ref.trim()).toString()

    private val SKIPPED = setOf("range", "host", "accept-encoding", "connection", "content-length")

    fun open(
        url: String,
        headers: Map<String, String>,
        range: String? = null,
        connectTimeout: Int = 15_000,
        readTimeout: Int = 30_000,
    ): HttpURLConnection {
        var current = url
        repeat(8) {
            val c = URL(current).openConnection() as HttpURLConnection
            c.instanceFollowRedirects = false
            c.connectTimeout = connectTimeout
            c.readTimeout = readTimeout
            var hasUa = false
            for ((k, v) in headers) {
                if (k.lowercase() in SKIPPED) continue
                c.setRequestProperty(k, v)
                if (k.equals("user-agent", true)) hasUa = true
            }
            if (!hasUa) c.setRequestProperty("User-Agent", DEFAULT_UA)
            if (range != null) c.setRequestProperty("Range", range)
            c.setRequestProperty("Accept-Encoding", "identity")
            val code = c.responseCode
            if (code in 300..399 && code != 304) {
                val loc = c.getHeaderField("Location")
                c.disconnect()
                if (loc.isNullOrBlank()) throw IOException("redirect without location")
                current = URL(URL(current), loc).toString()
                return@repeat
            }
            return c
        }
        throw IOException("too many redirects")
    }

    class Fetched(val bytes: ByteArray, val finalUrl: String, val contentType: String?)

    /** Tout le corps de la réponse ([range] : une plage seulement, « bytes=a-b »). Erreur HTTP : [HttpError]. */
    fun fetch(url: String, headers: Map<String, String>, connectTimeout: Int = 15_000, range: String? = null): Fetched {
        val c = open(url, headers, range, connectTimeout = connectTimeout)
        try {
            if (c.responseCode >= 400) throw HttpError(c.responseCode)
            val bytes = c.inputStream.use { it.readBytes() }
            return Fetched(bytes, c.url.toString(), c.contentType)
        } finally {
            c.disconnect()
        }
    }

    /**
     * Envoie [body] (POST) et renvoie le code et le texte de la réponse (corps d'erreur compris). Pour les appareils
     * du réseau (commandes UPnP) : pas de redirection, l'appli se présente sous son nom.
     */
    fun post(url: String, body: ByteArray, headers: Map<String, String>, connectTimeout: Int = 5000, readTimeout: Int = 8000): Pair<Int, String> {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.requestMethod = "POST"
            c.doOutput = true
            c.instanceFollowRedirects = false
            c.connectTimeout = connectTimeout
            c.readTimeout = readTimeout
            c.setRequestProperty("User-Agent", APP_UA)
            for ((k, v) in headers) c.setRequestProperty(k, v)
            c.setFixedLengthStreamingMode(body.size)
            c.outputStream.use { it.write(body) }
            val code = c.responseCode
            val text = (if (code >= 400) c.errorStream else c.inputStream)?.use { String(it.readBytes(), Charsets.UTF_8) } ?: ""
            return code to text
        } finally {
            c.disconnect()
        }
    }
}

object Net {
    /** Adresse IPv4 du téléphone sur le réseau local (Wi-Fi en priorité). */
    fun localIp(): String? {
        val ifs = runCatching { NetworkInterface.getNetworkInterfaces()?.toList().orEmpty() }.getOrDefault(emptyList())
            .filter { runCatching { it.isUp && !it.isLoopback }.getOrDefault(false) }
            .sortedBy {
                when {
                    it.name.startsWith("wlan") -> 0
                    it.name.startsWith("eth") -> 1
                    it.name.startsWith("ap") || it.name.startsWith("swlan") -> 2
                    else -> 3
                }
            }
        for (i in ifs) for (a in i.inetAddresses) {
            if (a is Inet4Address && a.isSiteLocalAddress) return a.hostAddress
        }
        return null
    }

    /** Un appareil du réseau écoute-t-il sur ce port ? (Réponse en [timeout] ms au plus.) */
    fun portOpen(host: String, port: Int, timeout: Int): Boolean = try {
        Socket().use { it.connect(InetSocketAddress(host, port), timeout); true }
    } catch (_: Exception) {
        false
    }
}

object Mime {
    fun ext(url: String): String =
        url.substringBefore('?').substringBefore('#').substringAfterLast('/').substringAfterLast('.', "").lowercase()

    fun guess(url: String): String = when (ext(url)) {
        "mp4", "m4v" -> "video/mp4"
        "mkv" -> "video/x-matroska"
        "webm" -> "video/webm"
        "ts", "m2ts", "mts" -> "video/mp2t"
        "avi" -> "video/x-msvideo"
        "mov" -> "video/quicktime"
        "m3u8" -> "application/vnd.apple.mpegurl"
        "mp3" -> "audio/mpeg"
        "m4a", "aac" -> "audio/mp4"
        "flac" -> "audio/flac"
        "ogg", "opus" -> "audio/ogg"
        "wav" -> "audio/wav"
        else -> "video/mp4"
    }

    fun isMedia(ct: String?) = ct != null && (ct.startsWith("video/") || ct.startsWith("audio/"))

    /** Extensions des vidéos, musiques et photos qu'on propose dans les dossiers du réseau. */
    val VIDEO = setOf("mp4", "m4v", "mkv", "webm", "ts", "m2ts", "mts", "avi", "mov", "wmv", "flv", "mpg", "mpeg", "vob", "3gp", "ogv", "divx")
    val AUDIO = setOf("mp3", "m4a", "aac", "flac", "ogg", "opus", "wav", "wma", "alac", "aiff")
    val PHOTO = setOf("jpg", "jpeg", "png", "heic", "heif", "webp", "gif", "bmp")

    /**
     * Type d'un fichier d'après son nom, pour les dossiers partagés qui ne le donnent pas : photos et formats moins
     * courants en plus de [guess] ; ce qui n'est ni vidéo, ni musique, ni photo reste « application/octet-stream ».
     */
    fun forFile(name: String): String = when (val ext = ext(name)) {
        "jpg", "jpeg" -> "image/jpeg"
        "png", "webp", "gif", "bmp", "heic", "heif" -> "image/$ext"
        "wmv" -> "video/x-ms-wmv"
        "flv" -> "video/x-flv"
        "mpg", "mpeg", "vob" -> "video/mpeg"
        "3gp" -> "video/3gpp"
        "wma" -> "audio/x-ms-wma"
        else -> if (ext in AUDIO || ext in VIDEO) guess(name) else "application/octet-stream"
    }
}

/** Images des films et séries de l'annuaire de Stremio (metahub), d'après l'identifiant IMDb. */
object Metahub {
    /** [kind] : « poster », « background » ou « logo ». */
    fun image(kind: String, imdbId: String) = "https://images.metahub.space/$kind/medium/$imdbId/img"
}

package com.rollandostudio.universaltvcast.lan

/**
 * Fiche « .nfo » posée à côté d'un film (« Film.nfo », « movie.nfo ») ou dans le dossier d'une série
 * (« tvshow.nfo ») par Kodi, Jellyfin, Emby, tinyMediaManager… : celui qui a rangé sa collection y a déjà dit de quel
 * film il s'agit. On en tire l'identifiant TMDB ou IMDb (le bon film, même au titre ambigu), le titre et l'année.
 * Marche aussi pour une fiche réduite à un lien (« https://www.themoviedb.org/movie/603 ») et pour les fiches des
 * versions du commerce, qui donnent souvent le lien IMDb.
 */
object Nfo {
    data class Info(val title: String?, val year: Int?, val tmdb: Int?, val imdb: String?) {
        val hasId: Boolean get() = tmdb != null || imdb != null
    }

    private val TITLE = Regex("<title>\\s*(.*?)\\s*</title>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val YEAR = Regex("<(?:year|premiered|aired|releasedate)>\\s*((?:18|19|20)\\d\\d)", RegexOption.IGNORE_CASE)
    private val TMDB = listOf(
        Regex("<uniqueid[^>]*type=\"tmdb\"[^>]*>\\s*(\\d+)", RegexOption.IGNORE_CASE),
        Regex("<tmdbid>\\s*(\\d+)", RegexOption.IGNORE_CASE),
        Regex("themoviedb\\.org/(?:movie|tv)/(\\d+)", RegexOption.IGNORE_CASE),
    )
    private val IMDB = Regex("\\b(tt\\d{7,9})\\b")

    fun parse(text: String): Info? {
        val title = TITLE.find(text)?.groupValues?.get(1)?.let(::unescape)?.trim()?.takeIf { it.isNotEmpty() && it.length < 200 }
        val year = YEAR.find(text)?.groupValues?.get(1)?.toIntOrNull()
        val tmdb = TMDB.firstNotNullOfOrNull { it.find(text)?.groupValues?.get(1)?.toIntOrNull() }?.takeIf { it > 0 }
        val imdb = IMDB.find(text)?.groupValues?.get(1)
        return Info(title, year, tmdb, imdb).takeIf { it.hasId || it.title != null }
    }

    private fun unescape(s: String) = s.replace("<![CDATA[", "").replace("]]>", "")
        .replace(Regex("&#(x?)([0-9a-fA-F]+);")) { m ->
            runCatching { String(Character.toChars(m.groupValues[2].toInt(if (m.groupValues[1].isEmpty()) 10 else 16))) }.getOrDefault("")
        }
        .replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&apos;", "'").replace("&amp;", "&")

    /** Lit la fiche (adresse « content:// » du partage), 512 Ko au plus ; null si illisible. */
    fun read(ctx: android.content.Context, url: String): Info? = runCatching {
        ctx.contentResolver.openInputStream(android.net.Uri.parse(url))!!.use { inp ->
            val buf = ByteArray(512 * 1024)
            var n = 0
            while (n < buf.size) { val r = inp.read(buf, n, buf.size - n); if (r < 0) break; n += r }
            parse(String(buf, 0, n, Charsets.UTF_8))
        }
    }.getOrNull()
}

package com.rollandostudio.universaltvcast.lan

import android.content.Context
import android.util.Log
import com.rollandostudio.universaltvcast.core.BuildConfig
import com.rollandostudio.universaltvcast.net.Http
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * TMDB (The Movie Database) : titre, affiche, logo, fond, résumé, durée, genres et note d'un film ou d'une série, dans
 * la langue du téléphone (affiche et logo de la langue s'il y en a, sinon l'anglais). Séries : saisons, épisodes,
 * durée d'un épisode, et titre et image de chaque épisode. La clé vient de la compilation (gradle.properties, ou local.properties) : sans
 * clé, [enabled] est faux et l'appli garde l'annuaire Cinemeta et Wikidata/Wikipédia.
 * « This product uses the TMDB API but is not endorsed or certified by TMDB » (mention dans l'appli).
 */
object Tmdb {
    private const val TAG = "TvCastTmdb"
    private const val IMG = "https://image.tmdb.org/t/p/"
    val enabled: Boolean get() = BuildConfig.TMDB_KEY.isNotEmpty()

    /** Ce qu'on sait d'un film ou d'une série. [runtime] : minutes (film) ou minutes d'un épisode (série). */
    data class Meta(
        val id: Int, val series: Boolean, val title: String, val year: Int?, val poster: String?, val backdrop: String?,
        val logo: String?, val overview: String?, val runtime: Int?, val genres: List<String>, val rating: Double?,
        val imdb: String?, val seasons: Int?, val episodes: Int?,
    )

    private lateinit var app: Context
    private val gate = Semaphore(4)
    private val cache = ConcurrentHashMap<String, JSONObject>()
    @Volatile private var loaded = false
    fun init(ctx: Context) { app = ctx.applicationContext }

    /** « fr-FR » pour les textes, « fr » pour les images. */
    private val locale: String get() = Locale.getDefault().let { l -> l.language.let { if (it == "in") "id" else it } + (l.country.takeIf { it.isNotEmpty() }?.let { "-$it" } ?: "") }
    private val lang: String get() = locale.substringBefore('-')
    /** Marque de ce qui a été fait avec TMDB dans cette langue (pour refaire ce qui ne l'a pas été). */
    val tag: String get() = "tmdb3-$locale"

    /** Erreur de réseau (TMDB injoignable) : à distinguer de « rien trouvé » (on ne retombe pas sur l'annuaire anglais). */
    class Unreachable(cause: Throwable) : Exception(cause)

    private val prefs get() = app.getSharedPreferences("tmdb", Context.MODE_PRIVATE)
    private fun load() {
        if (loaded || !::app.isInitialized) return
        loaded = true
        runCatching { val o = JSONObject(prefs.getString("v3-$locale", "{}")!!); o.keys().forEach { cache[it] = o.getJSONObject(it) } }
    }
    @Synchronized private fun save() {
        val o = JSONObject(); cache.entries.toList().takeLast(8000).forEach { (k, v) -> o.put(k, v) }
        prefs.edit().putString("v3-$locale", o.toString()).remove(locale).apply()
    }

    private fun get(path: String): JSONObject {
        val sep = if (path.contains('?')) "&" else "?"
        return JSONObject(String(Http.fetch("https://api.themoviedb.org/3/$path${sep}api_key=${BuildConfig.TMDB_KEY}", emptyMap(), connectTimeout = 8000).bytes))
    }
    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    /** Genres de TMDB → codes de l'appli (ceux qu'elle sait traduire : « Drama », « Sci-Fi »…). */
    private val GENRES = mapOf(28 to "Action", 12 to "Adventure", 16 to "Animation", 35 to "Comedy", 80 to "Crime", 99 to "Documentary",
        18 to "Drama", 10751 to "Family", 14 to "Fantasy", 36 to "History", 27 to "Horror", 10402 to "Music", 9648 to "Mystery",
        10749 to "Romance", 878 to "Sci-Fi", 53 to "Thriller", 10752 to "War", 37 to "Western",
        10759 to "Action", 10762 to "Family", 10765 to "Sci-Fi", 10768 to "War")

    /** L'image dans la langue du téléphone, sinon sans texte (affiche) ou en anglais, sinon la première. */
    private fun pick(a: JSONArray?, size: String, noTextFirst: Boolean = false): String? {
        if (a == null || a.length() == 0) return null
        val all = (0 until a.length()).map { a.getJSONObject(it) }
        fun of(l: String?) = all.firstOrNull { (it.optString("iso_639_1").ifEmpty { null }) == l }
        // Fond : sans texte d'abord (une affiche écrite ne fait pas un fond) ; affiche, logo : la langue d'abord.
        val best = (if (noTextFirst) of(null) else null) ?: of(lang) ?: of("en") ?: all.first()
        return IMG + size + best.getString("file_path")
    }

    /**
     * Le film ou la série [title] ([year] si connue) : cherché, puis sa fiche complète. Gardé (même « rien trouvé »,
     * pour ne pas redemander) ; une erreur de réseau n'est pas gardée.
     */
    private fun keyOf(title: String, year: Int?, series: Boolean) = "${if (series) "s" else "m"}|${title.lowercase()}|${year ?: ""}"

    /** Déjà demandé (trouvé ou non) : [cached] répond sans réseau. */
    fun known(title: String, year: Int?, series: Boolean): Boolean { load(); return cache.containsKey(keyOf(title, year, series)) }
    fun cached(title: String, year: Int?, series: Boolean): Meta? { load(); return cache[keyOf(title, year, series)]?.toMeta() }

    suspend fun find(title: String, year: Int?, series: Boolean): Meta? {
        if (!enabled || title.length < 2) return null
        load()
        val key = keyOf(title, year, series)
        cache[key]?.let { return it.toMeta() }
        return withContext(Dispatchers.IO) {
            gate.withPermit {
                cache[key]?.let { return@withPermit it.toMeta() }
                runCatching {
                    val kind = if (series) "tv" else "movie"
                    fun search(y: Int?) = get("search/$kind?language=$locale&query=${enc(title)}" +
                        (y?.let { if (series) "&first_air_date_year=$it" else "&year=$it" } ?: "")).optJSONArray("results")
                    // Avec l'année d'abord ; sans, si rien (année du fichier parfois fausse d'un an).
                    val res = search(year)?.takeIf { it.length() > 0 } ?: if (year != null) search(null) else null
                    val hit = res?.takeIf { it.length() > 0 }?.getJSONObject(0)
                    val o = hit?.let { sheet(series, it.getInt("id"), it.optString("poster_path").ifEmpty { null }) } ?: JSONObject()
                    cache[key] = o; save()
                    o.toMeta()
                }.getOrElse { Log.i(TAG, "« $title » : ${it.message}"); throw Unreachable(it) }
            }
        }
    }

    /** Fiche complète du film ou de la série [id] ([searchPoster] : l'affiche de la recherche, déjà dans la langue). */
    private fun sheet(series: Boolean, id: Int, searchPoster: String?): JSONObject {
        val kind = if (series) "tv" else "movie"
        val o = JSONObject()
        val d = get("$kind/$id?language=$locale&append_to_response=images,external_ids&include_image_language=$lang,null,en")
        o.put("id", id).put("tv", series)
            .put("title", d.optString(if (series) "name" else "title"))
            .put("year", d.optString(if (series) "first_air_date" else "release_date").take(4))
            .put("overview", d.optString("overview"))
            .put("rating", d.optDouble("vote_average", 0.0))
            .put("imdb", d.optJSONObject("external_ids")?.optString("imdb_id").orEmpty())
            .put("genres", JSONArray((0 until (d.optJSONArray("genres")?.length() ?: 0))
                .mapNotNull { GENRES[d.getJSONArray("genres").getJSONObject(it).getInt("id")] }.distinct()))
        val img = d.optJSONObject("images")
        // Affiche : celle de la recherche (ou de la fiche) est déjà celle de la langue ; sinon la meilleure des images.
        ((searchPoster ?: d.optString("poster_path").ifEmpty { null })?.let { IMG + "w500" + it }
            ?: pick(img?.optJSONArray("posters"), "w500"))?.let { o.put("poster", it) }
        (pick(img?.optJSONArray("backdrops"), "w1280", noTextFirst = true)
            ?: d.optString("backdrop_path").ifEmpty { null }?.let { IMG + "w1280" + it })?.let { o.put("backdrop", it) }
        pick(img?.optJSONArray("logos"), "w500")?.let { o.put("logo", it) }
        if (series) {
            o.put("seasons", d.optInt("number_of_seasons")).put("episodes", d.optInt("number_of_episodes"))
            d.optJSONArray("episode_run_time")?.takeIf { it.length() > 0 }?.let { o.put("runtime", it.getInt(0)) }
        } else d.optInt("runtime").takeIf { it > 0 }?.let { o.put("runtime", it) }
        return o
    }

    /**
     * Le film ou la série désigné sans ambiguïté par une fiche « .nfo » (identifiant TMDB ou IMDb) : retenu pour
     * tous les [names] (titre et année sous lesquels l'appli le cherchera ensuite, aussi avec l'année trouvée), au
     * lieu de ce que la recherche par titre aurait choisi. Déjà fait : rien de plus.
     */
    suspend fun pin(tmdbId: Int?, imdb: String?, series: Boolean, names: List<Pair<String, Int?>>): Meta? {
        if (!enabled || (tmdbId == null && imdb == null)) return null
        load()
        val mark = "id|${if (series) "s" else "m"}|${tmdbId ?: imdb}"
        val o = cache[mark] ?: withContext(Dispatchers.IO) {
            gate.withPermit {
                cache[mark] ?: runCatching {
                    val id = tmdbId ?: get("find/$imdb?external_source=imdb_id").optJSONArray(if (series) "tv_results" else "movie_results")
                        ?.takeIf { it.length() > 0 }?.getJSONObject(0)?.getInt("id")
                    val o = id?.let { sheet(series, it, null) } ?: JSONObject()
                    cache[mark] = o; o
                }.onFailure { Log.i(TAG, "fiche $tmdbId $imdb : ${it.message}") }.getOrNull()
            }
        } ?: return null
        val meta = o.toMeta() ?: return null
        for ((t, y) in names) for (yy in setOf(y, meta.year)) if (t.length >= 2) cache[keyOf(t, yy, series)] = o
        save()
        return meta
    }

    /** Titre et image d'un épisode (saison demandée une fois). */
    suspend fun episode(tvId: Int, season: Int, episode: Int): Pair<String?, String?>? {
        if (!enabled) return null
        load()
        val key = "e|$tvId|$season"
        val o = cache[key] ?: withContext(Dispatchers.IO) {
            gate.withPermit {
                cache[key] ?: runCatching {
                    val eps = get("tv/$tvId/season/$season?language=$locale").optJSONArray("episodes") ?: JSONArray()
                    val m = JSONObject()
                    for (i in 0 until eps.length()) eps.getJSONObject(i).let { e ->
                        m.put(e.optInt("episode_number").toString(), JSONObject().put("n", e.optString("name")).put("s", e.optString("still_path")))
                    }
                    cache[key] = m; save(); m
                }.getOrNull()
            }
        } ?: return null
        val e = o.optJSONObject(episode.toString()) ?: return null
        return e.optString("n").ifEmpty { null } to e.optString("s").ifEmpty { null }?.let { IMG + "w780" + it }
    }

    private fun JSONObject.toMeta(): Meta? {
        if (!has("id")) return null
        fun s(k: String) = optString(k).ifEmpty { null }
        val g = optJSONArray("genres")
        return Meta(getInt("id"), optBoolean("tv"), getString("title"), s("year")?.toIntOrNull(), s("poster"), s("backdrop"), s("logo"),
            s("overview"), optInt("runtime").takeIf { it > 0 }, (0 until (g?.length() ?: 0)).map { g!!.getString(it) },
            optDouble("rating").takeIf { !it.isNaN() && it > 0 }, s("imdb"), optInt("seasons").takeIf { it > 0 }, optInt("episodes").takeIf { it > 0 })
    }
}

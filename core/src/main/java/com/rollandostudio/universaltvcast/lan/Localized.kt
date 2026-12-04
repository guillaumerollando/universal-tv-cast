package com.rollandostudio.universaltvcast.lan

import android.content.Context
import android.util.Log
import com.rollandostudio.universaltvcast.net.Http
import com.rollandostudio.universaltvcast.util.JsonFileCache
import com.rollandostudio.universaltvcast.util.JsonFileCacheByKey
import com.rollandostudio.universaltvcast.util.entryList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.URLEncoder
import java.util.Locale

/**
 * Titre et résumé d'un film ou d'une série dans la langue du téléphone, à partir de son identifiant IMDb : le titre
 * vient de Wikidata (« Les Évadés » pour The Shawshank Redemption), le résumé de la section « Synopsis » de l'article
 * Wikipédia (premier paragraphe, pour ne pas tout raconter), sinon du début de l'article. Gratuit, sans compte.
 * Gardé sur le téléphone : une seule demande par film.
 */
object Localized {
    private const val UA = "UniversalTVCast/1.0 (+https://rollandostudio.com)"
    private lateinit var app: Context
    private val gate = Semaphore(3)

    fun init(ctx: Context) { app = ctx.applicationContext }

    /** Langue du téléphone (« fr ») ; l'anglais n'a besoin de rien (l'annuaire est déjà en anglais). */
    val lang: String get() = Locale.getDefault().language.let { if (it == "in") "id" else it }
    /** Avec TMDB, titres et résumés arrivent déjà dans la langue : plus besoin de Wikidata ni de Wikipédia. */
    val needed: Boolean get() = lang != "en" && !Tmdb.enabled
    /** Marque de la langue des titres (et de leur source) : ce qui ne la porte pas est à refaire. */
    val tag: String get() = if (Tmdb.enabled) Tmdb.tag else lang

    /** Titres et résumés déjà demandés, une langue par fichier (avant : une clé des préférences, reprise une fois). */
    private val prefs get() = app.getSharedPreferences("localized", Context.MODE_PRIVATE)
    private val caches = JsonFileCacheByKey { l ->
        JsonFileCache({ if (::app.isInitialized) File(app.filesDir, "localized-$l.json") else null }, max = 6000,
            legacy = { JSONObject(prefs.getString(l, "{}")!!).entryList() },
            dropLegacy = { prefs.edit().remove(l).apply() })
    }
    private val cache: JsonFileCache get() = caches.of(lang)

    private fun json(url: String) = JSONObject(String(Http.fetch(url, mapOf("User-Agent" to UA), connectTimeout = 8000).bytes))
    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    /** Wikidata : l'élément du film (Q…), son titre dans la langue, sa page Wikipédia. */
    private suspend fun entity(imdb: String): JSONObject? {
        cache[imdb]?.let { return it }
        if (!::app.isInitialized || !Regex("tt\\d+").matches(imdb)) return null
        return withContext(Dispatchers.IO) {
            gate.withPermit {
                cache[imdb]?.let { return@withPermit it }
                runCatching {
                    val search = json("https://www.wikidata.org/w/api.php?action=query&list=search&format=json&srsearch=" +
                        enc("haswbstatement:P345=$imdb")).getJSONObject("query").getJSONArray("search")
                    val o = JSONObject()
                    if (search.length() > 0) {
                        val q = search.getJSONObject(0).getString("title")
                        val labelLangs = if (lang == "zh") "zh|zh-hans|zh-hant" else lang
                        val e = json("https://www.wikidata.org/w/api.php?action=wbgetentities&format=json&props=labels|sitelinks&ids=$q" +
                            "&languages=${enc(labelLangs)}&sitefilter=${lang}wiki").getJSONObject("entities").getJSONObject(q)
                        val labels = e.optJSONObject("labels")
                        val label = labels?.keys()?.asSequence()?.firstNotNullOfOrNull { labels.getJSONObject(it).optString("value").ifEmpty { null } }
                        label?.let { o.put("t", it) }
                        e.optJSONObject("sitelinks")?.optJSONObject("${lang}wiki")?.optString("title")?.ifEmpty { null }?.let { o.put("w", it) }
                    }
                    cache[imdb] = o; o
                }.onFailure { Log.i("TvCastLocal", "wikidata $imdb : ${it.message}") }.getOrNull()
            }
        }
    }

    /** Titre du film ou de la série dans la langue du téléphone ; null : on garde celui de l'annuaire. */
    suspend fun title(imdb: String?): String? = if (!needed || imdb == null) null else entity(imdb)?.optString("t")?.ifEmpty { null }

    /** Nom de la section qui raconte l'histoire, selon la langue de Wikipédia. */
    private val PLOT = mapOf(
        "fr" to "Synopsis|Résumé|Intrigue|Histoire|Scénario", "es" to "Argumento|Sinopsis|Trama", "de" to "Handlung|Inhalt",
        "it" to "Trama", "nl" to "Verhaal|Plot|Synopsis", "pt" to "Enredo|Sinopse|Trama", "pl" to "Fabuła", "ru" to "Сюжет",
        "uk" to "Сюжет", "cs" to "Děj|Obsah", "sv" to "Handling", "tr" to "Konu|Özet", "ro" to "Rezumat|Subiect|Acțiune",
        "ja" to "あらすじ|ストーリー", "ko" to "줄거리", "zh" to "剧情|劇情|故事", "ar" to "القصة|الحبكة", "hi" to "कथानक",
        "id" to "Alur|Sinopsis", "th" to "เรื่องย่อ", "vi" to "Nội dung|Cốt truyện", "en" to "Plot|Synopsis|Premise",
    )

    /** Résumé dans la langue du téléphone : le premier paragraphe du synopsis de Wikipédia, sinon le début de l'article. */
    suspend fun synopsis(imdb: String?): String? {
        if (!needed || imdb == null) return null
        val e = entity(imdb) ?: return null
        e.optString("s").ifEmpty { null }?.let { return it }
        val page = e.optString("w").ifEmpty { return null }
        return withContext(Dispatchers.IO) {
            gate.withPermit {
                runCatching {
                    val variant = when (Locale.getDefault().country) { "TW", "HK", "MO" -> "&variant=zh-tw"; else -> if (lang == "zh") "&variant=zh-cn" else "" }
                    val pages = json("https://$lang.wikipedia.org/w/api.php?action=query&prop=extracts&explaintext=1&format=json$variant&titles=${enc(page)}")
                        .getJSONObject("query").getJSONObject("pages")
                    val text = pages.getJSONObject(pages.keys().next()).optString("extract")
                    val names = PLOT[lang] ?: PLOT.getValue("en")
                    val section = Regex("\\n==+\\s*($names)\\s*==+\\n(.*?)(\\n==[^=]|\\z)", RegexOption.DOT_MATCHES_ALL).find(text)?.groupValues?.get(2)
                    // Le premier paragraphe (assez long), coupé à la fin d'une phrase : de quoi donner envie, sans tout raconter.
                    val src = (section ?: text.substringBefore("\n==")).trim()
                    val paras = src.split(Regex("\\n+")).map { it.trim() }.filter { it.length > 40 }
                    var out = paras.firstOrNull().orEmpty()
                    if (out.length < 220 && paras.size > 1) out += "\n\n" + paras[1]
                    if (out.length > 700) out = out.take(700).let { t -> t.substring(0, (t.lastIndexOf(". ").takeIf { it > 200 } ?: t.length - 1) + 1) }
                    out.ifBlank { null }?.also { e.put("s", it); cache.changed() }
                }.onFailure { Log.i("TvCastLocal", "wikipédia $page : ${it.message}") }.getOrNull()
            }
        }
    }
}

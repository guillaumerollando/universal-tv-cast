package com.rollandostudio.universaltvcast.cast

import android.net.Uri
import android.util.Log
import com.rollandostudio.universaltvcast.browser.Episodes
import com.rollandostudio.universaltvcast.browser.PageTitle
import com.rollandostudio.universaltvcast.net.Http
import com.rollandostudio.universaltvcast.net.Mime
import com.rollandostudio.universaltvcast.net.Probe
import com.rollandostudio.universaltvcast.proxy.MkvProbe
import com.rollandostudio.universaltvcast.subs.SubtitleFinder
import org.json.JSONObject

/**
 * Où sont le générique de début, le récapitulatif et le générique de fin d'un épisode, pour un bouton « Passer ».
 * Trois sources, dans l'ordre :
 * 1. les chapitres du fichier (MKV : « Opening », « OP », « Ending », « Générique »… très courants pour les animés) ;
 * 2. TheIntroDB (séries, d'après l'identifiant IMDb, la saison et l'épisode) ;
 * 3. AniSkip (animés, d'après l'identifiant MyAnimeList trouvé par Kitsu et le numéro de l'épisode), retenu
 *    seulement si la durée de l'épisode concorde (sinon ce n'est sans doute pas le même).
 * Seuls le titre nettoyé et les numéros partent en ligne, jamais le fichier ni l'adresse.
 */
object Skips {
    enum class Kind { INTRO, RECAP, CREDITS }
    /** Passage à sauter, en secondes ; [end] null : jusqu'à la fin de la vidéo. */
    data class Segment(val kind: Kind, val start: Double, val end: Double?)

    /**
     * Le bouton « Passer » à montrer maintenant : [segment] le passage en cours ; [next] l'épisode suivant à lancer à
     * la place (pendant le générique de fin d'un épisode dont on connaît la suite), sinon null.
     */
    data class Offer(val segment: Segment, val next: String?)

    /**
     * Le passage en cours, la même règle sur le téléphone et la télé : montré dès une demi-seconde avant son début,
     * caché 1,5 s avant sa fin (le saut ne servirait plus à rien) ; jamais pendant un direct ; pas pendant le générique
     * de fin d'un film (rien à passer vers). [next] : l'épisode suivant (calculé une fois par vidéo par l'écran).
     */
    fun current(s: CastState, next: String? = s.nextEpisodeUrl()): Offer? {
        if (s.live) return null
        val pos = s.position
        val dur = s.duration
        val seg = s.skips.firstOrNull { g ->
            val end = g.end ?: dur
            pos >= g.start - 0.5 && end > 0 && pos < end - 1.5
        } ?: return null
        if (seg.kind == Kind.CREDITS && next == null && seg.end.let { e -> e == null || e >= dur - 5 }) return null
        return Offer(seg, next?.takeIf { seg.kind == Kind.CREDITS })
    }

    private const val TAG = "TvCastSkip"
    private fun enc(s: String) = Http.enc(s, pathSafe = true)

    private val INTRO = Regex("(?i)^(op|op\\s*\\d+|opening|intro|introduction|générique( de début)?|generique( de debut)?|title sequence|main title)$")
    private val CREDITS = Regex("(?i)^(ed|ed\\s*\\d+|ending|outro|credits|end credits|générique( de fin)?|generique( de fin)?|fin)$")
    private val RECAP = Regex("(?i)^(recap|résumé|resume|previously|précédemment|precedemment|avant\\s*-?\\s*première|preview|next episode|aperçu|apercu)$")

    /** Tous les passages trouvés pour cette vidéo ([duration] : durée connue, ou 0). */
    fun find(app: android.content.Context, m: Media, duration: Double): List<Segment> {
        chapters(app, m).takeIf { it.isNotEmpty() }?.let { Log.i(TAG, "chapitres : $it"); return it }
        val (title, season, episode) = episodeOf(m) ?: return emptyList()
        runCatching { introDb(title, season, episode) }.onFailure { Log.i(TAG, "TheIntroDB : ${it.message}") }
            .getOrNull()?.takeIf { it.isNotEmpty() }?.let { Log.i(TAG, "TheIntroDB : $it"); return it }
        runCatching { aniSkip(title, season, episode, duration) }.onFailure { Log.i(TAG, "AniSkip : ${it.message}") }
            .getOrNull()?.takeIf { it.isNotEmpty() }?.let { Log.i(TAG, "AniSkip : $it"); return it }
        return emptyList()
    }

    // ------------------------------------------------------------------ 1. chapitres du fichier

    private fun chapters(app: android.content.Context, m: Media): List<Segment> {
        // Le nom affiché a pu perdre son extension : on regarde aussi l'adresse du fichier.
        val exts = listOfNotNull(m.fileName, m.title, m.url.substringBefore('?')).map { Mime.ext(it) }
        if (exts.none { it in setOf("mkv", "webm", "mka") } && m.mime?.contains("matroska") != true) return emptyList()
        // Début du fichier, déjà lu à l'ouverture pour ses pistes (voir MediaProbe) : pas de nouvelle demande.
        // Serveur qui coupe avant la taille annoncée : on garde ce qui est arrivé (les chapitres sont au début).
        val head = runCatching {
            if (m.isLocal) Probe.localHead(app, Uri.parse(m.url), Probe.HEAD_MAX)
            else Probe.head(m.url, m.headers, Probe.HEAD_MAX)
        }.getOrNull() ?: return emptyList()
        val ch = MkvProbe.chapters(head)
        Log.i(TAG, "chapitres du fichier (${head.size} octets lus) : ${ch.map { it.name }}")
        return ch.mapIndexedNotNull { i, c ->
            val kind = when {
                INTRO.matches(c.name) -> Kind.INTRO
                CREDITS.matches(c.name) -> Kind.CREDITS
                RECAP.matches(c.name) -> Kind.RECAP
                else -> return@mapIndexedNotNull null
            }
            Segment(kind, c.start, c.end ?: ch.getOrNull(i + 1)?.start)
        }
    }

    // ------------------------------------------------------------------ quel épisode ?

    /** (titre de la série, saison, épisode), d'après le nom du fichier ou le titre de la page ; null pour un film. */
    internal fun episodeOf(m: Media): Triple<String, Int, Int>? {
        m.fileName?.let { f ->
            val p = SubtitleFinder.parse(f)
            if (p.isSeries) return Triple(p.title, p.season!!, p.episode!!)
        }
        if (m.season != null && m.episode != null) {
            val t = m.fileName?.let { SubtitleFinder.parse(it).title } ?: PageTitle.series(m.title)
            return Triple(t, m.season, m.episode)
        }
        // Page d'un site (« Jujutsu Kaisen – Épisode 5 ») : numéro d'épisode dans le titre ou l'adresse.
        val ep = PageTitle.episode(m.title)
            ?: m.pageUrl?.let { Episodes.find(it)?.number } ?: return null
        val series = PageTitle.series(m.title).trim()
        if (series.length < 2) return null
        val season = Regex("(?i)(?:saison|season|s)\\s*0*(\\d{1,2})").find(m.title)?.groupValues?.get(1)?.toIntOrNull() ?: 1
        return Triple(series, season, ep)
    }

    // ------------------------------------------------------------------ 2. TheIntroDB (séries)

    private fun introDb(title: String, season: Int, episode: Int): List<Segment> {
        val meta = SubtitleFinder.imdb(SubtitleFinder.Parsed(title, null, season, episode)) ?: return emptyList()
        val url = "https://api.theintrodb.org/v2/media?imdb_id=${enc(meta.id)}&season=$season&episode=$episode"
        val j = JSONObject(String(Http.fetch(url, emptyMap(), connectTimeout = 6000).bytes))
        fun list(key: String, kind: Kind) = j.optJSONArray(key)?.let { a ->
            (0 until a.length()).mapNotNull { i ->
                val o = a.getJSONObject(i)
                val s = o.optLong("start_ms", -1).takeIf { it >= 0 } ?: return@mapNotNull null
                Segment(kind, s / 1000.0, if (o.isNull("end_ms")) null else o.optLong("end_ms") / 1000.0)
            }
        }.orEmpty()
        return list("recap", Kind.RECAP) + list("intro", Kind.INTRO) + list("credits", Kind.CREDITS)
    }

    // ------------------------------------------------------------------ 3. AniSkip (animés)

    private fun malId(title: String, season: Int): Long? {
        val queries = if (season > 1) listOf("$title Season $season", "$title $season") else listOf(title)
        for (q in queries) {
            val j = JSONObject(String(Http.fetch("https://kitsu.io/api/edge/anime?filter%5Btext%5D=${enc(q)}&page%5Blimit%5D=1&include=mappings",
                emptyMap(), connectTimeout = 6000).bytes))
            // L'animé trouvé doit ressembler au titre cherché (sinon un autre animé : mauvais passages).
            val data = j.optJSONArray("data")?.optJSONObject(0)?.optJSONObject("attributes") ?: continue
            val names = listOf(data.optString("canonicalTitle"), data.optJSONObject("titles")?.toString().orEmpty(),
                data.optJSONArray("abbreviatedTitles")?.toString().orEmpty())
            if (names.none { SubtitleFinder.similar(title, it) }) continue
            val inc = j.optJSONArray("included") ?: continue
            for (i in 0 until inc.length()) {
                val a = inc.getJSONObject(i).optJSONObject("attributes") ?: continue
                if (a.optString("externalSite") == "myanimelist/anime") return a.optString("externalId").toLongOrNull()
            }
        }
        return null
    }

    private fun aniSkip(title: String, season: Int, episode: Int, duration: Double): List<Segment> {
        val mal = malId(title, season) ?: return emptyList()
        val len = if (duration > 0) "%.3f".format(java.util.Locale.ROOT, duration) else "0"
        val url = "https://api.aniskip.com/v2/skip-times/$mal/$episode?types=op&types=ed&types=recap&types=mixed-op&types=mixed-ed&episodeLength=$len"
        val j = JSONObject(String(Http.fetch(url, emptyMap(), connectTimeout = 6000).bytes))
        if (!j.optBoolean("found")) return emptyList()
        val r = j.optJSONArray("results") ?: return emptyList()
        return (0 until r.length()).mapNotNull { i ->
            val o = r.getJSONObject(i)
            // Durée de l'épisode trop différente : sans doute une autre version, ou un autre animé du même nom.
            val l = o.optDouble("episodeLength", 0.0)
            if (duration > 0 && l > 0 && kotlin.math.abs(l - duration) > 45) return@mapNotNull null
            val iv = o.optJSONObject("interval") ?: return@mapNotNull null
            val kind = when (o.optString("skipType")) {
                "op", "mixed-op" -> Kind.INTRO
                "ed", "mixed-ed" -> Kind.CREDITS
                "recap" -> Kind.RECAP
                else -> return@mapNotNull null
            }
            Segment(kind, iv.optDouble("startTime"), iv.optDouble("endTime"))
        }
    }
}

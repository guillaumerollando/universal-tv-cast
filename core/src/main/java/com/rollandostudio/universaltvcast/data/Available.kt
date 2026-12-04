package com.rollandostudio.universaltvcast.data

import android.content.Context
import android.util.Log
import com.rollandostudio.universaltvcast.lan.Catalog
import com.rollandostudio.universaltvcast.lan.Tmdb
import com.rollandostudio.universaltvcast.lan.Videotheque
import com.rollandostudio.universaltvcast.util.Disk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Les films et séries qu'on peut regarder avec l'appli, par identifiant TMDB, pour Contrechamp (autre appli du
 * studio, qui les lit par le fournisseur `TitlesProvider`). Calculé sur le téléphone, à partir de ce qui est déjà
 * connu ; rien ne part du téléphone.
 *
 * Ce qui compte :
 * - un abonnement Xtream : l'identifiant TMDB donné par le serveur, sinon le titre ET l'année (cache TMDB, puis une
 *   recherche en tâche de fond, plafonnée) ; recalculé quand sa liste (gardée 12 h) est relue ;
 * - les films libres : rattachés à TMDB par leur titre et leur année (comme leurs affiches) ;
 * - la vidéothèque du réseau : les films et séries reconnus. Sans date d'expiration : un NAS éteint garde ses titres.
 *
 * Ne compte pas : PeerTube, Internet Archive (des recherches, pas des catalogues), les sites du navigateur.
 * Une série compte en entier, pas épisode par épisode. La liste vaut pour l'appareil : pas de filtre des profils
 * enfants ici (Contrechamp a ses propres règles).
 */
object Available {
    private const val TAG = "TvCastAvailable"

    /** Les mots du contrat avec Contrechamp (les mêmes que ses routes `media/[type]/[tmdbId]`). */
    enum class Type(val word: String) {
        MOVIE("movie"), SHOW("show");
        companion object { fun of(w: String?): Type? = entries.firstOrNull { it.word == w } }
    }

    /** Ce que lit le fournisseur : les identifiants triés (recherche par dichotomie), et la date du dernier calcul. */
    class Snapshot(val movies: IntArray, val shows: IntArray, val updatedAt: Long) {
        val count: Int get() = movies.size + shows.size
        fun ids(t: Type): IntArray = if (t == Type.MOVIE) movies else shows
        fun has(t: Type, id: Int): Boolean = java.util.Arrays.binarySearch(ids(t), id) >= 0
        companion object { val EMPTY = Snapshot(IntArray(0), IntArray(0), 0L) }
    }

    /** Une source : ses films et ses séries, et sa marque (date de la liste lue) ; 0 si sans marque. */
    data class Source(val movies: Set<Int>, val shows: Set<Int>, val stamp: Long = 0L)

    /**
     * Le registre des sources et des correspondances déjà cherchées, gardés dans deux fichiers JSON (les
     * correspondances à part : le fournisseur n'a pas à les lire). Sans Android (testé sur la JVM) ; fichier null :
     * en mémoire seulement. Lus au premier usage.
     */
    class Store(private val file: () -> File?, private val matchFile: () -> File? = { null },
                private val now: () -> Long = System::currentTimeMillis) {
        private val sources = HashMap<String, Source>()
        /** « m|titre|année » → identifiant TMDB (0 : cherché, rien trouvé). */
        private val matches = HashMap<String, Int>()
        private var updatedAt = 0L
        private var loaded = false
        private var matchesLoaded = false
        @Volatile private var snap: Snapshot? = null

        /** La liste à servir, tout de suite (calculée une fois par changement). */
        fun snapshot(): Snapshot = snap ?: synchronized(this) { load(); snap ?: build().also { snap = it } }

        @Synchronized fun source(key: String): Source? { load(); return sources[key] }
        @Synchronized fun keys(): Set<String> { load(); return sources.keys.toSet() }
        @Synchronized fun match(key: String): Int? { loadMatches(); return matches[key] }

        /** Remplace une source (son calcul vient d'être refait). */
        @Synchronized fun put(key: String, s: Source) {
            load(); sources[key] = s; updatedAt = now(); changed()
        }

        /** Oublie les sources que [keep] refuse (abonnement retiré, films libres retirés…). */
        @Synchronized fun retain(keep: (String) -> Boolean) {
            load()
            if (sources.keys.removeAll { !keep(it) }) { updatedAt = now(); changed() }
        }

        @Synchronized fun putMatches(m: Map<String, Int>) {
            if (m.isEmpty()) return
            loadMatches(); matches.putAll(m)
            val f = matchFile() ?: return
            val text = JSONObject(matches as Map<*, *>).toString()
            runCatching { Disk.writeAtomic(f, text) }.onFailure { Log.w(TAG, "correspondances non écrites : ${it.message}") }
        }

        private fun loadMatches() {
            if (matchesLoaded) return
            matchesLoaded = true
            val f = matchFile()?.takeIf { it.exists() } ?: return
            runCatching { JSONObject(f.readText()).let { all -> all.keys().forEach { k -> matches[k] = all.getInt(k) } } }
        }

        private fun changed() { snap = null; write() }

        private fun build(): Snapshot {
            val m = HashSet<Int>(); val s = HashSet<Int>()
            sources.values.forEach { m += it.movies; s += it.shows }
            return Snapshot(m.toIntArray().apply { sort() }, s.toIntArray().apply { sort() }, updatedAt)
        }

        private fun load() {
            if (loaded) return
            loaded = true
            val f = file() ?: return
            runCatching {
                if (!f.exists()) return
                val o = JSONObject(f.readText())
                updatedAt = o.optLong("updated")
                o.optJSONObject("sources")?.let { all ->
                    all.keys().forEach { k ->
                        val x = all.getJSONObject(k)
                        sources[k] = Source(ints(x.optJSONArray("m")), ints(x.optJSONArray("s")), x.optLong("stamp"))
                    }
                }
            }.onFailure { Log.w(TAG, "liste illisible : ${it.message}") }
        }

        private fun ints(a: JSONArray?): Set<Int> = if (a == null) emptySet() else (0 until a.length()).mapTo(HashSet()) { a.getInt(it) }

        private fun write() {
            val f = file() ?: return
            val all = JSONObject()
            sources.forEach { (k, s) ->
                all.put(k, JSONObject().put("stamp", s.stamp).put("m", JSONArray(s.movies.sorted())).put("s", JSONArray(s.shows.sorted())))
            }
            val text = JSONObject().put("v", 1).put("updated", updatedAt).put("sources", all).toString()
            runCatching { Disk.writeAtomic(f, text) }.onFailure { Log.w(TAG, "liste non écrite : ${it.message}") }
        }
    }

    // ------------------------------------------------------------------ correspondances (sans Android)

    /** « FR - Titre », « |FR| Titre », « [VF] Titre » : le préfixe de langue que mettent beaucoup de fournisseurs. */
    private val PREFIX = Regex("^\\s*(\\|[^|]{1,8}\\||\\[[^]]{1,8}]|[A-Z]{2,4}\\s*[-:|]\\s)\\s*")

    /** Le titre et l'année à chercher d'après le nom donné par le service (« FR - Inception (2010) »). */
    fun titleYear(name: String, year: Int?): Pair<String, Int?> {
        val p = Catalog.parse(name.replace(PREFIX, ""))
        return p.title to (year ?: p.year)
    }

    fun matchKey(title: String, year: Int, series: Boolean) = "${if (series) "s" else "m"}|${title.lowercase()}|$year"

    /** Une année trouvée vaut celle du service à un an près (sortie en fin d'année, dates selon les pays). */
    fun sameYear(a: Int, b: Int?): Boolean = b != null && kotlin.math.abs(a - b) <= 1

    /**
     * L'identifiant TMDB d'un titre d'un service : celui du serveur s'il le donne ; sinon le titre ET l'année
     * ([lookup] : identifiant et année trouvés, sans réseau). Sans année : rien (un titre seul est trop ambigu).
     */
    fun idFor(serverId: Int?, name: String, year: Int?, series: Boolean, lookup: (String, Int, Boolean) -> Pair<Int, Int?>?): Int? {
        serverId?.takeIf { it > 0 }?.let { return it }
        val (title, y) = titleYear(name, year)
        if (title.length < 2 || y == null) return null
        val (id, found) = lookup(title, y, series) ?: return null
        return id.takeIf { it > 0 && sameYear(y, found) }
    }

    /** Ce qui reste à chercher en ligne : titre et année connus, jamais cherchés ([known]). */
    fun toAsk(names: List<Triple<String, Int?, Int?>>, series: Boolean, known: (String, Int, Boolean) -> Boolean): List<Pair<String, Int>> =
        names.asSequence().filter { (_, _, server) -> server == null || server <= 0 }
            .map { (n, y, _) -> titleYear(n, y) }
            .filter { (t, y) -> t.length >= 2 && y != null }
            .map { (t, y) -> t to y!! }
            .distinctBy { (t, y) -> matchKey(t, y, series) }
            .filter { (t, y) -> !known(t, y, series) }
            .toList()

    // ------------------------------------------------------------------ l'appli

    private var app: Context? = null
    private val store = Store({ app?.let { File(it.filesDir, "available.json") } }, { app?.let { File(it.filesDir, "available-match.json") } })
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    /** Une seule recherche en ligne à la fois, pour toutes les sources. */
    private val asking = Mutex()
    /** Au plus tant de recherches en ligne par passage (le reste au prochain : liste relue, appli rouverte). */
    private const val ASK_MAX = 300

    /** Appelé par Engine.init et par le fournisseur (qui peut être créé avant tout écran). Rien n'est lu ici. */
    fun init(ctx: Context) { if (app == null) app = ctx.applicationContext }

    /** La liste à servir, depuis la mémoire (ou le fichier au premier appel) ; jamais de réseau. */
    fun snapshot(): Snapshot = if (app == null) Snapshot.EMPTY else store.snapshot()

    /** Sans réseau : la correspondance déjà cherchée, sinon le cache de TMDB. */
    private fun lookup(title: String, year: Int, series: Boolean): Pair<Int, Int?>? {
        store.match(matchKey(title, year, series))?.let { return if (it > 0) it to year else null }
        return Tmdb.cached(title, year, series)?.let { it.id to it.year }
    }

    private fun known(title: String, year: Int, series: Boolean) =
        store.match(matchKey(title, year, series)) != null || Tmdb.known(title, year, series)

    // ---- Xtream et films libres

    private fun keyOf(a: Xtream.Account, kind: Xtream.Kind) = "x:${a.key}:${if (kind == Xtream.Kind.MOVIES) "m" else "s"}"

    /** Les films d'un service viennent d'être lus ([stamp] : date de sa liste). En tâche de fond. */
    fun onMovies(a: Xtream.Account, list: List<Xtream.Movie>, stamp: Long) = onVod(a, Xtream.Kind.MOVIES,
        list.map { Triple(it.name, it.year ?: it.releaseYear, it.tmdb) }, stamp)

    fun onSeries(a: Xtream.Account, list: List<Xtream.Series>, stamp: Long) = onVod(a, Xtream.Kind.SERIES,
        list.map { Triple(it.name, it.year?.toIntOrNull(), it.tmdb) }, stamp)

    /** Une source dont on connaît déjà les identifiants (films libres). */
    fun onIds(a: Xtream.Account, kind: Xtream.Kind, ids: List<Int>) {
        if (app == null) return
        val s = ids.toSet()
        scope.launch { store.put(keyOf(a, kind), if (kind == Xtream.Kind.SERIES) Source(emptySet(), s) else Source(s, emptySet())) }
    }

    private fun onVod(a: Xtream.Account, kind: Xtream.Kind, names: List<Triple<String, Int?, Int?>>, stamp: Long) {
        if (app == null) return
        val series = kind == Xtream.Kind.SERIES
        val key = keyOf(a, kind)
        scope.launch {
            fun compute() {
                val ids = names.mapNotNullTo(HashSet()) { (n, y, server) -> idFor(server, n, y, series, ::lookup) }
                store.put(key, if (series) Source(emptySet(), ids, stamp) else Source(ids, emptySet(), stamp))
            }
            runCatching { compute() }.onFailure { Log.w(TAG, "$key : ${it.message}") }
            // Ce qui n'a jamais été cherché : une recherche par titre, plafonnée, puis on recompte.
            if (!Tmdb.enabled) return@launch
            val todo = toAsk(names, series, ::known).take(ASK_MAX)
            if (todo.isEmpty()) return@launch
            asking.withLock {
                val got = HashMap<String, Int>()
                for ((t, y) in todo) {
                    if (store.source(key) == null) break // abonnement retiré entre-temps
                    val hit = try { Tmdb.searchId(t, y, series) } catch (e: Tmdb.Unreachable) { break }
                    got[matchKey(t, y, series)] = hit?.takeIf { sameYear(y, it.second) }?.first ?: 0
                    if (got.size % 50 == 0) { store.putMatches(got); got.clear() }
                }
                store.putMatches(got)
            }
            if (store.source(key) != null) runCatching { compute() }
            Log.i(TAG, "$key : ${todo.size} titres cherchés, ${snapshot().count} disponibles en tout")
        }
    }

    /** Garde seulement les services encore là ([accounts] : abonnements importés, et films libres s'ils sont ajoutés). */
    fun retainAccounts(accounts: List<Xtream.Account>) {
        if (app == null) return
        val keep = accounts.flatMap { a -> Xtream.Kind.entries.map { keyOf(a, it) } }.toSet()
        scope.launch { store.retain { !it.startsWith("x:") || it in keep } }
    }

    // ---- Ouvrir un titre (lien « universaltvcast://title/{type}/{tmdbId} »)

    /**
     * Le film ou la série [id] parmi ce qu'on a, pour ouvrir sa fiche : la vidéothèque d'abord (vidéos à soi), puis
     * les services (pas pour un profil enfant, comme l'accueil). Null : plus disponible. Peut lire la liste d'un
     * service (gardée 12 h, sinon demandée) : à l'ouverture d'un lien, jamais pour le fournisseur.
     */
    suspend fun locate(t: Type, id: Int): HomeFeed.Item? {
        val series = t == Type.SHOW
        // Appli tout juste lancée par le lien : la vidéothèque se lit encore sur le disque.
        if (Videotheque.roots.value.any { it.on } && Videotheque.items.value.isEmpty())
            kotlinx.coroutines.withTimeoutOrNull(3000) { Videotheque.items.first { it.isNotEmpty() } }
        val cached = { title: String, y: Int?, s: Boolean -> Tmdb.cached(title, y, s)?.id }
        Videotheque.browse(Videotheque.items.value, Videotheque.roots.value).firstOrNull { tile ->
            if (series) tile.episodes?.any { lanId(it, cached) == id } == true else tile.movie?.let { lanId(it, cached) } == id
        }?.let { return HomeFeed.Lib(it) }
        if (Profiles.kid) return null
        for (a in Xtream.accounts(IptvStore.lists.value)) {
            val hit = runCatching {
                if (series) Xtream.series(a).firstOrNull { idFor(it.tmdb, it.name, it.year?.toIntOrNull(), true, ::lookup) == id }
                    ?.let { HomeFeed.Vod(a, null, it, null) }
                else Xtream.movies(a).firstOrNull { idFor(it.tmdb, it.name, it.year ?: it.releaseYear, false, ::lookup) == id }
                    ?.let { HomeFeed.Vod(a, it, null, null) }
            }.getOrNull()
            if (hit != null) return hit
        }
        return null
    }

    /** Le titre du film ou de la série [id] dans la langue du téléphone (pour le chercher) ; réseau, null si inconnu. */
    suspend fun titleOf(t: Type, id: Int): String? = runCatching {
        kotlinx.coroutines.withTimeoutOrNull(6000) { Tmdb.pin(id, null, t == Type.SHOW, emptyList())?.title }
    }.getOrNull()

    // ---- « Voir dans Contrechamp » (fiche, fin d'un film ou d'un épisode)

    /** Les vidéos d'un service ouvertes depuis le lancement : de quoi retrouver leur titre (calcul fait à la demande). */
    private val opened = java.util.concurrent.ConcurrentHashMap<String, () -> Pair<Type, Int>?>()

    /** Un film d'un service vient d'être ouvert (son adresse de lecture, [url]). */
    fun openedMovie(url: String, m: Xtream.Movie) { opened[url] = { movieId(m)?.let { Type.MOVIE to it } } }
    /** Les épisodes d'une série d'un service : ils renvoient à la série entière. */
    fun openedEpisodes(urls: List<String>, s: Xtream.Series) {
        val f = { seriesId(s)?.let { Type.SHOW to it } }
        urls.forEach { opened[it] = f }
    }

    /** Identifiant TMDB d'un film ou d'une série d'un service, sans réseau. */
    fun movieId(m: Xtream.Movie): Int? = idFor(m.tmdb, m.name, m.year ?: m.releaseYear, false, ::lookup)
    fun seriesId(s: Xtream.Series): Int? = idFor(s.tmdb, s.name, s.year?.toIntOrNull(), true, ::lookup)

    /**
     * Le titre (film, ou série entière pour un épisode) de la vidéo [m] en cours, sans réseau : service ouvert depuis
     * le lancement, vidéothèque du réseau, sinon d'après le nom (cache de TMDB). Null : inconnu (vidéo d'un site…).
     */
    fun forMedia(m: com.rollandostudio.universaltvcast.cast.Media): Pair<Type, Int>? {
        if (m.channel != null) return null
        opened[m.url]?.let { f -> return f() }
        val cached = { title: String, y: Int?, s: Boolean -> Tmdb.cached(title, y, s)?.id }
        Videotheque.items.value.firstOrNull { it.url == m.url }?.let { i ->
            return lanId(i, cached)?.let { (if (i.series != null) Type.SHOW else Type.MOVIE) to it }
        }
        val name = m.fileName ?: m.title
        val p = Catalog.parse(name)
        val series = m.season != null || p.isEpisode
        if (p.title.length < 2) return null
        return Tmdb.cached(p.title, p.year, series)?.id?.let { (if (series) Type.SHOW else Type.MOVIE) to it }
    }

    // ---- Vidéothèque du réseau

    /**
     * L'identifiant TMDB d'une vidéo du réseau : retenu à sa reconnaissance, sinon celui du cache de TMDB sous le
     * nom du fichier (vidéothèque reconnue avant que l'identifiant ne soit gardé).
     */
    fun lanId(i: Videotheque.Item, cached: (String, Int?, Boolean) -> Int?): Int? {
        i.tmdb?.let { return it }
        if (!i.known) return null
        val series = i.series != null
        val names = if (series) listOfNotNull(i.seriesTitle, i.name) else listOf(i.name)
        for (n in names) {
            val p = Catalog.parse(n)
            if (p.title.length < 2) continue
            cached(p.title, p.year, series)?.let { return it }
        }
        return null
    }

    /** Films et séries d'une liste de vidéos du réseau (une série compte une fois). */
    fun lanSource(items: List<Videotheque.Item>, cached: (String, Int?, Boolean) -> Int?): Source {
        val movies = HashSet<Int>(); val shows = HashSet<Int>()
        // Une série : un seul calcul par série (le premier épisode qui donne un identifiant).
        items.filter { it.series == null }.forEach { i -> lanId(i, cached)?.let { movies += it } }
        items.filter { it.series != null }.groupBy { it.root + "|" + it.series }.values.forEach { eps ->
            eps.firstNotNullOfOrNull { lanId(it, cached) }?.let { shows += it }
        }
        return Source(movies, shows)
    }

    /**
     * La vidéothèque vient d'être lue ou mise à jour : ses dossiers allumés comptent. Un appareil éteint garde ses
     * vidéos dans la vidéothèque, donc ici aussi.
     */
    fun onLan(items: List<Videotheque.Item>, roots: List<Videotheque.Root>) {
        if (app == null) return
        val on = roots.filter { it.on }.map { it.key }.toSet()
        scope.launch {
            runCatching {
                store.put("lan", lanSource(items.filter { it.root in on }) { t, y, s -> Tmdb.cached(t, y, s)?.id })
            }.onFailure { Log.w(TAG, "vidéothèque : ${it.message}") }
        }
    }
}

package com.rollandostudio.universaltvcast.data

import com.rollandostudio.universaltvcast.lan.Catalog
import com.rollandostudio.universaltvcast.lan.LanStore
import com.rollandostudio.universaltvcast.lan.Videotheque
import com.rollandostudio.universaltvcast.util.Text

/**
 * Le contenu de l'accueil, toutes sources mêlées, comme Canal+ : la vidéothèque du réseau (NAS, ordinateur), les
 * films libres et les services de chaînes nourrissent les mêmes rangées (récents, films, séries, genres…). Une seule
 * logique pour le téléphone et la télé ; l'écran ne fait que dessiner, et donne le nom des genres dans sa langue.
 */
object HomeFeed {
    /** Une tuile : un film ou une série, de la vidéothèque ([Lib]) ou d'un catalogue ([Vod]). */
    sealed interface Item {
        val key: String; val title: String; val poster: String?; val rating: Double?
        /** Date d'ajout (ms), 0 si inconnue. */
        val date: Long
        /** Une série (de la vidéothèque ou d'un service) plutôt qu'un film. */
        val isSeries: Boolean get() = when (this) {
            is Lib -> tile.episodes != null
            is Vod -> series != null
        }
        /** Note sur 10 ([Ratings]) ; null si absente. */
        val rating10: Double? get() = Ratings.normalize(rating)
    }
    data class Lib(val tile: Videotheque.Tile) : Item {
        override val key get() = "l" + tile.key
        override val title get() = tile.title
        override val poster get() = tile.poster
        override val rating get() = tile.rating
        override val date get() = tile.date
    }
    data class Vod(val account: Xtream.Account, val movie: Xtream.Movie?, val series: Xtream.Series?, val categoryName: String?) : Item {
        override val key get() = "v" + account.key + (movie?.id?.let { "m$it" } ?: "s${series?.id}")
        override val title get() = movie?.name ?: series?.name.orEmpty()
        override val poster get() = movie?.poster ?: series?.cover
        override val rating get() = movie?.rating ?: series?.rating
        // Les services donnent la date en secondes ; la vidéothèque en millisecondes.
        override val date get() = (movie?.added ?: 0L).let { if (it in 1 until 100_000_000_000L) it * 1000 else it }
    }

    enum class Kind { RECENT, MOVIES, SERIES, GENRE, CATEGORY, RANDOM, OTHER }
    /** Une rangée : [genre] code de l'annuaire (« Comedy ») ; [label] nom d'une catégorie d'un service. */
    data class Row(val kind: Kind, val items: List<Item>, val genre: String? = null, val label: String? = null) {
        val key: String get() = kind.name + (genre ?: label ?: "")
    }

    /** Les films et séries des services de chaînes et des films libres, avec le nom de leur catégorie. */
    data class VodData(val movies: List<Vod>, val series: List<Vod>) {
        companion object { val EMPTY = VodData(emptyList(), emptyList()) }
    }

    suspend fun vod(accounts: List<Xtream.Account>): VodData {
        val movies = ArrayList<Vod>(); val series = ArrayList<Vod>()
        for (a in accounts) runCatching {
            val mc = Xtream.categories(a, Xtream.Kind.MOVIES).associate { it.id to it.name }
            val sc = Xtream.categories(a, Xtream.Kind.SERIES).associate { it.id to it.name }
            Xtream.movies(a).forEach { movies += Vod(a, it, null, mc[it.category]) }
            Xtream.series(a).forEach { series += Vod(a, null, it, sc[it.category]) }
        }
        return VodData(movies, series)
    }

    private fun fold(s: String) = Text.fold(s).trim()

    /**
     * Les rangées, dans l'ordre : ajoutés récemment, films, séries (toutes sources), genres (ceux de la vidéothèque,
     * mêlés à la catégorie du même nom d'un service), les autres catégories des services (4 titres au moins), au hasard,
     * puis les vidéos non reconnues. [genreName] : nom d'un genre dans la langue de l'écran (« Comedy » → « Comédie »).
     */
    fun rows(lib: List<Videotheque.Row>, vod: VodData, genreName: (String) -> String): List<Row> {
        fun libOf(k: Videotheque.RowKind) = lib.filter { it.kind == k }.flatMap { r -> r.tiles.map { Lib(it) } }
        val byDate = compareByDescending<Item> { it.date }
        val out = ArrayList<Row>()
        // Récents : la vidéothèque (sans le déjà vu) et les nouveautés datées des services, mêlées par date.
        (libOf(Videotheque.RowKind.RECENT) + vod.movies.filter { it.date > 0 }.sortedWith(byDate).take(20))
            .sortedWith(byDate).take(30).takeIf { it.isNotEmpty() }?.let { out += Row(Kind.RECENT, it) }
        (libOf(Videotheque.RowKind.MOVIES) + vod.movies).let { mix(it) }.takeIf { it.isNotEmpty() }?.let { out += Row(Kind.MOVIES, it) }
        (libOf(Videotheque.RowKind.SERIES) + vod.series).let { mix(it) }.takeIf { it.isNotEmpty() }?.let { out += Row(Kind.SERIES, it) }
        // Genres : « Comédie » de la vidéothèque et la catégorie « Comédie » d'un service ne font qu'une rangée.
        val cats = (vod.movies + vod.series).filter { it.categoryName != null }.groupBy { fold(it.categoryName!!) }.toMutableMap()
        for (r in lib.filter { it.kind == Videotheque.RowKind.GENRE }) {
            val g = r.genre ?: continue
            val same = cats.remove(fold(genreName(g))).orEmpty() + cats.remove(fold(g)).orEmpty()
            out += Row(Kind.GENRE, mix(r.tiles.map { Lib(it) } + same), genre = g)
        }
        // Les autres catégories des services (les plus fournies d'abord, 4 titres au moins).
        cats.values.filter { it.size >= 4 }.sortedByDescending { it.size }.forEach { l ->
            out += Row(Kind.CATEGORY, l.sortedWith(byDate), label = l.first().categoryName)
        }
        val random = libOf(Videotheque.RowKind.RANDOM)
        if (random.isNotEmpty()) {
            val day = System.currentTimeMillis() / 86_400_000L
            out += Row(Kind.RANDOM, (random + (vod.movies + vod.series).shuffled(java.util.Random(day)).take(10)).shuffled(java.util.Random(day)))
        }
        libOf(Videotheque.RowKind.OTHER).takeIf { it.isNotEmpty() }?.let { out += Row(Kind.OTHER, it) }
        return out
    }

    /** Les mieux notés d'abord (puis les plus récents) : « Films » ne répète pas « Ajoutés récemment ». */
    private val BEST = compareByDescending<Item> { it.rating ?: 0.0 }.thenByDescending { it.date }

    /**
     * Une rangée de plusieurs sources : les mieux notés d'abord, mais les sources se relaient (une tuile de chacune
     * à tour de rôle) pour qu'aucune ne cache les autres au début de la rangée.
     */
    private fun mix(items: List<Item>, order: Comparator<Item> = BEST): List<Item> {
        val groups = items.groupBy { if (it is Lib) "lib" else (it as Vod).account.key }.values
            .map { g -> ArrayDeque(g.sortedWith(order)) }
        if (groups.size <= 1) return groups.firstOrNull()?.toList().orEmpty()
        val out = ArrayList<Item>(items.size)
        while (groups.any { it.isNotEmpty() }) for (g in groups) g.removeFirstOrNull()?.let { out += it }
        return out
    }

    // --- Parcourir (onglet « Rechercher » avant de taper) : trier, choisir un genre, comme dans un dossier du réseau. ---

    /**
     * Année d'un film ou d'une série : celle de l'annuaire ou du service, sinon celle écrite dans le titre
     * (« Big Buck Bunny (2008) »), sinon la date de sortie d'une série d'un service (« 2008-05-20 »).
     */
    fun year(i: Item): Int? = when (i) {
        is Lib -> i.tile.movie?.year ?: i.tile.episodes?.firstNotNullOfOrNull { it.year }
        is Vod -> i.movie?.year ?: Catalog.parse(i.title).year ?: i.series?.year?.take(4)?.toIntOrNull()
    }

    /** Genres d'une tuile, dans la langue de l'écran : ceux de l'annuaire (vidéothèque), la catégorie (services, films libres). */
    fun genres(i: Item, genreName: (String) -> String): List<String> = when (i) {
        is Lib -> (i.tile.movie?.genres ?: i.tile.episodes?.firstOrNull()?.genres).orEmpty().map(genreName)
        is Vod -> listOfNotNull(i.categoryName?.trim()?.takeIf { it.isNotEmpty() })
    }

    /** Les genres présents (deux titres au moins), les plus fournis d'abord ; « Comédie » de deux sources n'en fait qu'un. */
    fun genreList(items: List<Item>, genreName: (String) -> String): List<String> =
        items.flatMap { i -> genres(i, genreName).distinctBy(::fold) }.groupBy(::fold).values
            .filter { it.size >= 2 }.sortedByDescending { it.size }.map { it.first() }

    fun hasGenre(i: Item, genre: String, genreName: (String) -> String): Boolean = genres(i, genreName).any { fold(it) == fold(genre) }

    /**
     * Trié par [sort] : « recent » (ajout), « name », « year », « rating » ; [desc] inverse (les plus récents, les mieux
     * notés d'abord par défaut). Ce qui n'a pas la valeur (pas d'année, pas de note) va à la fin, dans les deux sens.
     */
    fun sorted(items: List<Item>, sort: String, desc: Boolean): List<Item> {
        // Clés calculées une fois par élément (pas à chaque comparaison : des milliers de titres à replier).
        class Keyed(val item: Item, val title: String, val value: Double?)
        val value: (Item) -> Double? = when (sort) {
            "recent" -> { i -> i.date.takeIf { d -> d > 0 }?.toDouble() }
            "year" -> { i -> year(i)?.toDouble() }
            "rating" -> { i -> i.rating?.let(Ratings::scale) }
            else -> { _ -> null }
        }
        val keyed = items.map { Keyed(it, fold(it.title), value(it)) }
        val byTitle = compareBy<Keyed> { it.title }
        val order: Comparator<Keyed> = when (sort) {
            "recent", "year", "rating" -> Comparator { a, b ->
                val x = a.value; val y = b.value
                when {
                    x == null && y == null -> byTitle.compare(a, b)
                    x == null -> 1
                    y == null -> -1
                    x == y -> byTitle.compare(a, b)
                    else -> if (desc) y.compareTo(x) else x.compareTo(y)
                }
            }
            else -> if (desc) byTitle.reversed() else byTitle
        }
        return keyed.sortedWith(order).map { it.item }
    }

    /** Une série de la vidéothèque est vue quand tous ses épisodes le sont (pour l'écran : coche, rangée des récents). */
    fun seen(i: Item, watched: Map<String, LanStore.Watch>): Boolean = (i as? Lib)?.tile?.let { t ->
        t.movie?.let { watched[it.url]?.finished == true } ?: t.episodes.orEmpty().all { watched[it.url]?.finished == true }
    } ?: false
}

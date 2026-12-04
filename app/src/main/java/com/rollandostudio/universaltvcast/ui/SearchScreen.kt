package com.rollandostudio.universaltvcast.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridItemSpanScope
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Casino
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rollandostudio.universaltvcast.R
import com.rollandostudio.universaltvcast.data.Epg
import com.rollandostudio.universaltvcast.data.HomeFeed
import com.rollandostudio.universaltvcast.data.Iptv
import com.rollandostudio.universaltvcast.data.IptvStore
import com.rollandostudio.universaltvcast.data.OpenSources
import com.rollandostudio.universaltvcast.data.Profiles
import com.rollandostudio.universaltvcast.data.Xtream
import com.rollandostudio.universaltvcast.lan.LanStore
import com.rollandostudio.universaltvcast.lan.Videotheque
import com.rollandostudio.universaltvcast.util.Text.fold
import kotlinx.coroutines.launch

// L'onglet « Rechercher » : parcourir (tri, filtres, genres) avant de taper, puis les résultats de chaque source.

/**
 * Onglet « Rechercher » : pour qui a une source (abonnement IPTV, Films libres, PeerTube, Internet Archive) ou un
 * appareil du réseau. Sans texte : découvrir le catalogue (abonnements, Films libres). Avec un texte : une rangée par
 * source (tes films et séries, ton réseau, PeerTube, Internet Archive), chacune arrivant à son rythme. Tout vient des
 * sources que l'utilisateur a ajoutées.
 */
@Composable
internal fun SearchScreen(accounts: List<Xtream.Account>) {
    var query by rememberSaveable { mutableStateOf("") }
    var kind by rememberSaveable { mutableStateOf<String?>(null) }
    var cats by remember(kind) { mutableStateOf<List<String>>(emptyList()) }
    var cat by rememberSaveable(kind) { mutableStateOf<String?>(null) }
    val open by OpenSources.on.collectAsState()
    // Profil enfant : lu comme un flux, la page se refait au changement de profil.
    val kid by Profiles.isKid.collectAsState()
    val k = kind?.let { Xtream.Kind.valueOf(it) }
    val c = MaterialTheme.colorScheme
    val grid = rememberLazyGridState()
    // Petite pause après la frappe avant d'interroger les sources en ligne.
    var settled by remember { mutableStateOf("") }
    LaunchedEffect(query) { kotlinx.coroutines.delay(if (query.isBlank()) 0 else 450); settled = query.trim() }
    Column(Modifier.fillMaxSize()) {
        // Bouton de filtre à côté de la recherche (le classique) : « Chercher dans » une source, ou partout. Il ne
        // retire rien de l'appli ; il reste allumé tant qu'un filtre est choisi.
        // Sources cochées (vide : partout). Plusieurs à la fois ; la page suit à chaque case, sans refaire la recherche.
        var picked by rememberSaveable { mutableStateOf(listOf<String>()) }
        val libOn = Videotheque.roots.collectAsState().value.any { it.on }
        val tvOn = IptvStore.lists.collectAsState().value.isNotEmpty()
        val lanOn = remember { OpenSources.hasLan() }
        val choices = buildList {
            add("all" to stringResource(R.string.search_all))
            if (libOn || lanOn) add("videos" to stringResource(R.string.search_src_videos))
            if (Xtream.FREE in accounts) add("free" to stringResource(R.string.free_title))
            if (accounts.any { it != Xtream.FREE }) add("services" to stringResource(R.string.search_src_services))
            if (tvOn) add("tv" to stringResource(R.string.search_src_tv))
            if (OpenSources.Source.PEERTUBE in open) add("pt" to "PeerTube")
            if (OpenSources.Source.ARCHIVE in open) add("ia" to "Internet Archive")
        }
        val avail = choices.map { it.first }.toSet()
        if (picked.any { it !in avail }) picked = picked.filter { it in avail }
        // Parcourir (avant de taper) : trier, un genre, masquer les vus, au hasard — comme dans un dossier du réseau.
        val ctx = LocalContext.current
        val prefs = remember { ctx.getSharedPreferences("search", android.content.Context.MODE_PRIVATE) }
        var sort by remember { mutableStateOf(prefs.getString("sort", "source") ?: "source") }
        var desc by remember { mutableStateOf(prefs.getBoolean("desc", true)) }
        var hideWatched by remember { mutableStateOf(prefs.getBoolean("hide_watched", false)) }
        val browsing = settled.length < 2 && (accounts.isNotEmpty() || libOn)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { SearchPill(query, { query = it }, R.string.search_hint) }
            // Un seul bouton « Trier et filtrer » (la recherche tient sur une ligne) : le tri et « Masquer les vus » quand
            // on parcourt, puis « Chercher dans » une ou plusieurs sources. Il reste allumé tant qu'un réglage est changé.
            val sorting = browsing
            val filtering = choices.size > 2
            if (sorting || filtering) Box(Modifier.padding(end = 8.dp)) {
                var menu by remember { mutableStateOf(false) }
                val active = picked.isNotEmpty() || (sorting && (sort != "source" || hideWatched))
                IconButton(onClick = { menu = true },
                    colors = if (active) IconButtonDefaults.filledTonalIconButtonColors() else IconButtonDefaults.iconButtonColors()) {
                    Icon(Icons.Rounded.Tune, stringResource(R.string.search_filter), tint = if (active) c.primary else c.onSurface)
                }
                // Le menu reste ouvert : chaque choix s'applique tout de suite à la page derrière.
                DropdownMenu(menu, onDismissRequest = { menu = false }, shape = MenuShape) {
                    if (sorting) {
                        // Trier, comme dans un dossier du réseau : par source (sections), ajout, nom, année, note ; retoucher
                        // le tri choisi en inverse le sens.
                        Text(stringResource(R.string.lan_sort), style = MaterialTheme.typography.labelLarge, color = c.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
                        listOf("source" to R.string.search_sort_source, "recent" to R.string.lan_sort_recent, "name" to R.string.lan_sort_name,
                            "year" to R.string.lan_sort_year, "rating" to R.string.lan_sort_rating).forEach { (key, label) ->
                            DropdownMenuItem(
                                text = { Text(stringResource(label)) },
                                leadingIcon = { if (sort == key) Icon(Icons.Rounded.Check, null) else Spacer(Modifier.size(24.dp)) },
                                trailingIcon = {
                                    if (sort == key && key != "source") Icon(if (desc) Icons.Rounded.ArrowUpward else Icons.Rounded.ArrowDownward,
                                        stringResource(if (desc) R.string.lan_sort_desc else R.string.lan_sort_asc), tint = c.primary)
                                },
                                onClick = {
                                    if (sort == key) desc = !desc else { sort = key; desc = key != "name" }
                                    prefs.edit().putString("sort", sort).putBoolean("desc", desc).apply()
                                })
                        }
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.lan_hide_watched)) },
                            leadingIcon = { Checkbox(hideWatched, null) },
                            onClick = { hideWatched = !hideWatched; prefs.edit().putBoolean("hide_watched", hideWatched).apply() })
                    }
                    if (sorting && filtering) HorizontalDivider()
                    if (filtering) {
                        Text(stringResource(R.string.search_filter), style = MaterialTheme.typography.labelLarge, color = c.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
                        choices.forEach { (k, label) ->
                            val on = if (k == "all") picked.isEmpty() else k in picked
                            DropdownMenuItem(
                                text = { Text(label) },
                                leadingIcon = { Checkbox(checked = on, onCheckedChange = null) },
                                onClick = {
                                    picked = when {
                                        k == "all" -> emptyList()
                                        k in picked -> picked - k
                                        else -> (picked + k).let { if (it.size == avail.size - 1) emptyList() else it }
                                    }
                                })
                        }
                    }
                }
            }
        }
        if (settled.length >= 2) {
            MixedResults(settled, accounts, open, picked.toSet())
        } else if (browsing) {
            // Profil enfant : seulement la vidéothèque (filtrée par âge), pas les services ni les sources ouvertes.
            fun on(k: String) = (picked.isEmpty() || k in picked) && (!kid || k == "videos")
            val browseLib = libOn && on("videos")
            val vodAccs = accounts.filter { if (it == Xtream.FREE) on("free") else on("services") }
            val libItems by Videotheque.items.collectAsState()
            val libRoots by Videotheque.roots.collectAsState()
            val lib = remember(libItems, libRoots, browseLib) {
                if (!browseLib) emptyList()
                else Videotheque.browse(libItems, libRoots).map { HomeFeed.Lib(it) }
            }
            val vod by produceState(HomeFeed.VodData.EMPTY, vodAccs) {
                value = if (vodAccs.isEmpty()) HomeFeed.VodData.EMPTY else HomeFeed.vod(vodAccs)
            }
            val watched by LanStore.watched.collectAsState()
            val everything = remember(lib, vod) { lib + vod.movies + vod.series }
            val all = remember(everything, k) {
                everything.filter { when (k) { Xtream.Kind.MOVIES -> !it.isSeries; Xtream.Kind.SERIES -> it.isSeries; else -> true } }
            }
            // Nom d'un genre dans la langue de l'appli (« Comedy » → « Comédie »), pour le mêler aux catégories des services.
            val gName: (String) -> String = remember(ctx) { { code: String -> Labels.genre(ctx, code) } }
            val genres = remember(all) { HomeFeed.genreList(all, gName) }
            var genre by rememberSaveable(kind) { mutableStateOf<String?>(null) }
            val shown = remember(all, genre, sort, desc, hideWatched, watched) {
                all.filter { i -> genre.let { g -> g == null || HomeFeed.hasGenre(i, g, gName) } }
                    .filter { !hideWatched || !HomeFeed.seen(it, watched) }
                    .let { if (sort == "source") it else HomeFeed.sorted(it, sort, desc) }
            }
            var detail by remember { mutableStateOf<Detail?>(null) }
            var series by remember { mutableStateOf<VodItem?>(null) }
            detail?.let { d -> DetailSheet(d) { detail = null } }
            series?.series?.let { sr -> SeriesSheet(series!!.account, sr, onDismiss = { series = null }, onPlayed = { series = null }) }
            val openItem = { i: HomeFeed.Item ->
                detail = detailOf(i) { v -> series = VodItem(v.account, null, v.series) }
            }
            LazyRow(contentPadding = PaddingValues(horizontal = Screen.edge), horizontalArrangement = Arrangement.spacedBy(Gaps.chip),
                verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 10.dp)) {
                // Au hasard : un titre pas encore vu parmi ceux affichés, sa fiche s'ouvre.
                if (shown.size >= 2) item {
                    Pill(stringResource(R.string.lan_random), false, icon = Icons.Rounded.Casino) {
                        val pool = shown.filter { !HomeFeed.seen(it, watched) }.ifEmpty { shown }
                        pool.randomOrNull()?.let(openItem)
                    }
                }
                item { Pill(stringResource(R.string.xtream_all), kind == null) { kind = null } }
                item { Pill(stringResource(R.string.fav_icon_movie), kind == "MOVIES", icon = Icons.Rounded.Movie) { kind = "MOVIES" } }
                if (everything.any { it.isSeries }) item {
                    Pill(stringResource(R.string.fav_icon_series), kind == "SERIES", icon = Icons.Rounded.VideoLibrary) { kind = "SERIES" }
                }
                if (genres.size >= 2) {
                    item { PillDivider() }
                    items(genres) { g -> Pill(g, genre == g) { genre = if (genre == g) null else g } }
                }
            }
            // Sur l'affiche : ce qui sert au tri (l'année, la note), comme dans un dossier du réseau.
            val badge: (HomeFeed.Item) -> String? = when (sort) {
                "year" -> { i -> HomeFeed.year(i)?.toString() }
                "rating" -> { i -> i.rating?.let { Labels.rating(it) } }
                else -> { _ -> null }
            }
            BrowseGrid(shown, sections = sort == "source", badge = badge, state = grid, open = openItem)
        } else {
            // Rien à découvrir sans catalogue : on dit où l'on cherche, et comment ajouter une source.
            EmptyState(Icons.Rounded.Search, stringResource(R.string.tab_search), stringResource(R.string.search_empty),
                Modifier.padding(horizontal = 32.dp, vertical = 24.dp))
        }
    }
}

/**
 * La page « Rechercher » avant qu'on tape : les films et séries des sources cochées, triés ([sections] : par source,
 * « Mes vidéos », « Films libres », « Mes services », sinon tout mêlé dans l'ordre du tri). Toucher ouvre la fiche.
 */
@Composable
internal fun BrowseGrid(items: List<HomeFeed.Item>, sections: Boolean,
                       badge: (HomeFeed.Item) -> String?,
                       state: LazyGridState, open: (HomeFeed.Item) -> Unit) {
    val full: LazyGridItemSpanScope.() -> GridItemSpan =
        { GridItemSpan(maxLineSpan) }
    val tLib = stringResource(R.string.sources_videos); val tFree = stringResource(R.string.free_title); val tServ = stringResource(R.string.search_src_services)
    val c = MaterialTheme.colorScheme
    LazyVerticalGrid(state = state, columns = GridCells.Adaptive(Tiles.poster),
        contentPadding = PaddingValues(start = Tiles.edge, end = Tiles.edge, bottom = 16.dp + LocalBottomInset.current),
        horizontalArrangement = Arrangement.spacedBy(Tiles.gap), verticalArrangement = Arrangement.spacedBy(Tiles.gap)) {
        if (sections) {
            val groups = items.groupBy { i ->
                when { i is HomeFeed.Lib -> 0
                    (i as HomeFeed.Vod).account == Xtream.FREE -> 1; else -> 2 }
            }
            listOf(0 to tLib, 1 to tFree, 2 to tServ).forEach { (g, title) ->
                val list = groups[g].orEmpty()
                if (list.isEmpty()) return@forEach
                item(span = full, key = "h$g") {
                    SectionTitle(title, inset = 0.dp)
                }
                items(list, key = { it.key }) { i -> FeedCard(i, badge(i)) { open(i) } }
            }
        } else items(items, key = { it.key }) { i -> FeedCard(i, badge(i)) { open(i) } }
        if (items.isEmpty()) item(span = full) {
            EmptyText(stringResource(R.string.search_none), inset = 0.dp)
        }
    }
}

/**
 * Résultats pour [q], en une grille qui défile comme le reste de la page : un titre par source (tes films et séries,
 * à la télé, ton réseau, PeerTube, Internet Archive), chacune arrivant à son rythme ; une source vide ne s'affiche pas.
 */
@Composable
internal fun MixedResults(q: String, accounts: List<Xtream.Account>, open: Set<OpenSources.Source>, picked: Set<String> = emptySet()) {
    // [src] : une seule source (« videos » : NAS et ordinateurs ; « free » : films libres ; « services » : services de
    // chaînes ; « tv », « pt », « ia ») ou toutes ; les autres ne sont pas interrogées.
    // Toutes les sources sont cherchées une fois ; le filtre ne fait que montrer ou cacher (immédiat).
    val kid by Profiles.isKid.collectAsState()
    fun on(k: String) = (picked.isEmpty() || k in picked) && (!kid || k == "videos")
    val freeAcc = accounts.filter { it == Xtream.FREE }; val servAcc = accounts.filter { it != Xtream.FREE }
    val free0 by produceState<List<VodItem>?>(null, q, accounts) { value = if (freeAcc.isEmpty()) emptyList() else vodSearch(freeAcc, q) }
    val vod0 by produceState<List<VodItem>?>(null, q, accounts) { value = if (servAcc.isEmpty()) emptyList() else vodSearch(servAcc, q) }
    val tv0 by produceState<List<TvHit>?>(null, q) { value = runCatching { tvSearch(q) }.getOrDefault(emptyList()) }
    val lan0 by produceState<List<OpenSources.Hit>?>(null, q) { value = if (OpenSources.hasLan()) runCatching { OpenSources.lan(q) }.getOrDefault(emptyList()) else emptyList() }
    val pt0 by produceState<List<OpenSources.Hit>?>(null, q, open) {
        value = if (OpenSources.Source.PEERTUBE in open) runCatching { OpenSources.peertube(q) }.getOrDefault(emptyList()) else emptyList()
    }
    val ia0 by produceState<List<OpenSources.Hit>?>(null, q, open) {
        value = if (OpenSources.Source.ARCHIVE in open) runCatching { OpenSources.archive(q) }.getOrDefault(emptyList()) else emptyList()
    }
    // Une source décochée compte comme vide (ni affichée, ni attendue).
    val free = if (on("free")) free0 else emptyList(); val vod = if (on("services")) vod0 else emptyList()
    val tv = if (on("tv")) tv0 else emptyList(); val lan = if (on("videos") && !kid) lan0 else emptyList()
    val pt = if (on("pt")) pt0 else emptyList(); val ia = if (on("ia")) ia0 else emptyList()
    var series by remember { mutableStateOf<VodItem?>(null) }
    series?.series?.let { sr -> SeriesSheet(series!!.account, sr, onDismiss = { series = null }, onPlayed = { series = null }) }
    // Vidéothèque du réseau (inventaire gardé sur le téléphone) : tout de suite, avec les affiches, et la fiche au toucher.
    val libItems by Videotheque.items.collectAsState()
    val libRoots by Videotheque.roots.collectAsState()
    val libHits = remember(q, libItems, libRoots, picked) {
        if (!on("videos")) emptyList() else Videotheque.search(q, libItems, libRoots).map { HomeFeed.Lib(it) }
    }
    val libRefs = remember(libItems) { libItems.map { it.ref }.toSet() }
    var detail by remember { mutableStateOf<Detail?>(null) }
    detail?.let { d -> DetailSheet(d) { detail = null } }
    val sections = listOf(free, vod, tv, lan, pt, ia)
    val c = MaterialTheme.colorScheme
    val full: LazyGridItemSpanScope.() -> GridItemSpan =
        { GridItemSpan(maxLineSpan) }
    // Vignette large (vidéo, chaîne) : toute la largeur sur un téléphone (pas de trou à côté), deux affiches au-delà.
    val wide: LazyGridItemSpanScope.() -> GridItemSpan =
        { GridItemSpan(if (maxLineSpan <= 3) maxLineSpan else 2) }
    fun LazyGridScope.header(title: String) = item(span = full) {
        SectionTitle(title, Modifier.padding(top = 4.dp), inset = 0.dp)
    }
    fun LazyGridScope.hits(title: String, list: List<OpenSources.Hit>) {
        header(title)
        items(list, key = { it.key }, span = { if (it.wide) wide() else GridItemSpan(1) }) { h -> HitCard(h) }
    }
    val tLib = stringResource(R.string.sources_videos); val tFree = stringResource(R.string.free_title)
    val tYours = stringResource(R.string.search_src_services); val tTv = stringResource(R.string.search_tv); val tLan = stringResource(R.string.search_lan)
    val tNone = stringResource(R.string.search_none)
    // On fait défiler les résultats : le clavier s'en va (toute la place aux résultats).
    val gridState = rememberLazyGridState()
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    LaunchedEffect(gridState.isScrollInProgress) { if (gridState.isScrollInProgress) { keyboard?.hide(); focus.clearFocus() } }
    LazyVerticalGrid(
        state = gridState,
        columns = GridCells.Adaptive(Tiles.poster),
        contentPadding = PaddingValues(start = Tiles.edge, end = Tiles.edge, bottom = 16.dp + LocalBottomInset.current),
        horizontalArrangement = Arrangement.spacedBy(Tiles.gap), verticalArrangement = Arrangement.spacedBy(Tiles.gap),
    ) {
        // Mes vidéos : la vidéothèque (avec affiches et fiche), puis ce que les autres appareils du réseau ont trouvé.
        val lanRest = lan?.filter { it.key.removePrefix("lan:") !in libRefs }.orEmpty()
        if (libHits.isNotEmpty() || lanRest.isNotEmpty()) header(tLib)
        items(libHits, key = { it.key }) { i -> FeedCard(i) { detail = detailOf(i) { } } }
        items(lanRest, key = { it.key }, span = { if (it.wide) wide() else GridItemSpan(1) }) { h -> HitCard(h) }
        if (!free.isNullOrEmpty()) {
            header(tFree)
            items(free!!, key = { it.key }) { v ->
                VodTile(v) { if (v.movie != null) { playNow(Xtream.movieMedia(v.account, v.movie)) } else series = v }
            }
        }
        if (!vod.isNullOrEmpty()) {
            header(tYours)
            items(vod!!, key = { it.key }) { v ->
                VodTile(v) { if (v.movie != null) { playNow(Xtream.movieMedia(v.account, v.movie)) } else series = v }
            }
        }
        if (!tv.isNullOrEmpty()) {
            header(tTv)
            items(tv!!, key = { "tv" + it.channel.url }) { t -> TvHitCard(t) }
        }
        if (!pt.isNullOrEmpty()) hits("PeerTube", pt!!)
        if (!ia.isNullOrEmpty()) hits("Internet Archive", ia!!)
        when {
            sections.any { it == null } -> item(span = full) {
                LoadingBlock()
            }
            sections.all { it.isNullOrEmpty() } && libHits.isEmpty() -> item(span = full) {
                EmptyText(tNone, inset = 0.dp)
            }
        }
    }
}

/** Une chaîne trouvée par la recherche : par son nom, ou par ce qu'elle diffuse en ce moment ([now]). */
internal data class TvHit(val channel: Iptv.Channel, val now: String?)

/**
 * « À la télé » : les chaînes des listes importées dont le nom, ou le programme en cours (guide des programmes),
 * contient [query]. Le guide est relu au plus pour 400 chaînes (les premières des listes, pays du téléphone d'abord).
 */
internal suspend fun tvSearch(query: String): List<TvHit> = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
    val q = fold(query.trim())
    val all = IptvStore.allChannels()
    if (all.isEmpty()) return@withContext emptyList()
    val here = java.util.Locale.getDefault().country.lowercase()
    val pool = all.distinctBy { fold(it.name) }.sortedByDescending { it.country == here }.take(400)
    // Par le nom d'abord (tout de suite), puis par le programme en cours : le guide (téléchargé la première fois) a
    // 8 secondes au plus ; ce qui n'est pas prêt est laissé de côté.
    val byName = pool.filter { fold(it.name).contains(q) }.take(24)
    val now = HashMap<String, String>()
    val more = ArrayList<TvHit>()
    kotlinx.coroutines.withTimeoutOrNull(8000) {
        for (ch in pool) {
            val title = runCatching { Epg.nowNext(ch.name, ch.country, ch.tvgId) }.getOrNull()?.first?.title ?: continue
            now[ch.url] = title
            if (ch !in byName && fold(title).contains(q) && more.size < 24) more += TvHit(ch, title)
        }
    }
    byName.map { TvHit(it, now[it.url]) } + more
}

/** Carte d'une chaîne trouvée : son logo (format des chaînes), et ce qui passe en ce moment dessous. */
@Composable
internal fun TvHitCard(t: TvHit) {
    val c = MaterialTheme.colorScheme
    Column(Modifier.clip(RoundedCornerShape(ChannelTiles.corner)).clickable { playChannel(t.channel) }) {
        ChannelArt(
            name = t.channel.name, logo = t.channel.logo, streamUrl = null,
            modifier = Modifier.fillMaxWidth().aspectRatio(16f / 10f).clip(RoundedCornerShape(ChannelTiles.corner)),
        )
        t.now?.let {
            Spacer(Modifier.height(4.dp))
            Text(it, style = MaterialTheme.typography.labelMedium, color = c.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 2.dp))
        }
    }
}

/** La carte d'une vidéo de source ouverte ou du réseau : toucher cherche l'adresse de la vidéo, puis la lance. */
@Composable
internal fun HitCard(h: OpenSources.Hit, modifier: Modifier = Modifier) {
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current
    var busy by remember { mutableStateOf(false) }
    MediaCard(h.title, h.image, modifier, wide = h.wide, caption = h.caption, busy = busy) {
        busy = true
        scope.launch {
            val m = runCatching { h.open() }.getOrNull()
            busy = false
            if (m != null) { playNow(m) }
            else android.widget.Toast.makeText(ctx, R.string.search_unavailable, android.widget.Toast.LENGTH_SHORT).show()
        }
    }
}

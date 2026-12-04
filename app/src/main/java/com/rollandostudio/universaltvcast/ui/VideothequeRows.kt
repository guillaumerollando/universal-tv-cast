package com.rollandostudio.universaltvcast.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.rollandostudio.universaltvcast.R
import com.rollandostudio.universaltvcast.cast.Media
import com.rollandostudio.universaltvcast.cast.TvCast
import com.rollandostudio.universaltvcast.lan.Lan
import com.rollandostudio.universaltvcast.lan.LanStore
import com.rollandostudio.universaltvcast.lan.Videotheque
import com.rollandostudio.universaltvcast.data.HomeFeed

/**
 * Le contenu de l'accueil, toutes sources mêlées (vidéothèque du réseau, films libres, services de chaînes), comme
 * Canal+ : les rangées viennent de [HomeFeed] ; ici, on les dessine. Une série d'un service s'ouvre par [onVodSeries].
 */
@Composable
internal fun FeedRows(vod: HomeFeed.VodData, onVodSeries: (HomeFeed.Vod) -> Unit) {
    val all by Videotheque.items.collectAsState()
    val roots by Videotheque.roots.collectAsState()
    val scanning by Videotheque.scanning.collectAsState()
    val watched by LanStore.watched.collectAsState()
    val ctx = androidx.compose.ui.platform.LocalContext.current
    // Autre profil (enfant : la vidéothèque de son âge) : rangées refaites.
    val profileNow by com.rollandostudio.universaltvcast.data.Profiles.current.collectAsState()
    val rows = remember(all, roots, watched, vod, profileNow) {
        val name = { code: String ->
            val id = ctx.resources.getIdentifier("genre_" + code.replace("-", "").replace(" ", "").lowercase(), "string", ctx.packageName)
            if (id != 0) ctx.getString(id) else code
        }
        HomeFeed.rows(Videotheque.homeRows(all, roots, watched), vod, name)
    }
    var full by remember { mutableStateOf<HomeFeed.Row?>(null) }
    // Un toucher ouvre la fiche (titre, résumé, grand bouton « Lire »), comme toutes les applis de films.
    var detail by remember { mutableStateOf<Detail?>(null) }
    val open = { i: HomeFeed.Item -> detail = detailOf(i, onVodSeries) }
    detail?.let { d -> DetailSheet(d) { detail = null } }
    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
        if (rows.isEmpty() && scanning && roots.any { it.on }) Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            Spacer(Modifier.width(10.dp))
            Text(stringResource(R.string.home_lib_scanning), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        DownloadedRow(all, roots, open)
        rows.forEach { row ->
            Column {
                LibHeader(rowTitle(row), row.items.size > ROW) { full = row }
                LazyRow(contentPadding = PaddingValues(horizontal = Tiles.edge), horizontalArrangement = Arrangement.spacedBy(Tiles.gap)) {
                    items(row.items.take(ROW), key = { it.key }) { t -> Box(Modifier.width(CARD_WIDTH)) { FeedCard(t) { open(t) } } }
                    if (row.items.size > ROW) item(key = "all") {
                        SeeAllTile(stringResource(R.string.home_see_all), Modifier.width(CARD_WIDTH).aspectRatio(2f / 3f), 12.dp) { full = row }
                    }
                }
            }
        }
    }
    full?.let { r -> FeedGrid(r, onVodSeries) { full = null } }
}

private const val ROW = 20

/**
 * « Téléchargés » : ce qui est gardé sur le téléphone (ou en train de l'être), en tête, pour le train. Un film, ou
 * une série par carte ; un toucher ouvre sa fiche (lecture de la copie, retrait), sinon lance la copie directement.
 */
@Composable
private fun DownloadedRow(all: List<Videotheque.Item>, roots: List<Videotheque.Root>, open: (HomeFeed.Item) -> Unit) {
    val dls by com.rollandostudio.universaltvcast.data.Downloads.list.collectAsState()
    if (dls.isEmpty()) return
    val profileNow by com.rollandostudio.universaltvcast.data.Profiles.current.collectAsState()
    val tiles = remember(all, roots, profileNow) { Videotheque.browse(all, roots) }
    // Profil enfant : seulement les téléchargements de son âge.
    val groups = dls.groupBy { it.series ?: it.source }.values.toList().filter { g ->
        !com.rollandostudio.universaltvcast.data.Profiles.kid ||
            tiles.any { t -> t.movie?.url == g.first().source || t.episodes?.any { e -> e.url == g.first().source } == true }
    }
    if (groups.isEmpty()) return
    Column {
        LibHeader(stringResource(R.string.home_downloads), false) {}
        LazyRow(contentPadding = PaddingValues(horizontal = Tiles.edge), horizontalArrangement = Arrangement.spacedBy(Tiles.gap)) {
            items(groups, key = { "dl" + it.first().source }) { g ->
                val d = g.first()
                val tile = tiles.firstOrNull { t -> t.movie?.url == d.source || t.episodes?.any { e -> e.url == d.source } == true }
                val busy = g.firstOrNull { it.state == com.rollandostudio.universaltvcast.data.Downloads.State.RUNNING }
                val badge = busy?.let { "${(it.fraction * 100).toInt()} %" }
                    ?: g.count { it.done }.takeIf { d.series != null && it > 0 }?.let { "$it ↓" }
                Box(Modifier.width(CARD_WIDTH)) {
                    MediaCard(tile?.title ?: d.series ?: d.title, tile?.poster ?: d.poster, badge = badge,
                        icon = if (d.series != null) Icons.Rounded.VideoLibrary else Icons.Rounded.Movie) {
                        if (tile != null) open(HomeFeed.Lib(tile))
                        else g.firstOrNull { it.done }?.let { x ->
                            val w = LanStore.watched.value[x.source]
                            TvCast.open(com.rollandostudio.universaltvcast.cast.Media(url = x.url, title = x.title, fileName = java.io.File(x.file).name,
                                posterUrl = x.poster, backdropUrl = x.backdrop, season = x.season, episode = x.episode,
                                startSec = if (w?.progress != null) w.pos - 5 else 0.0))
                            Nav.tab.value = Tab.PLAYER
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun rowTitle(r: HomeFeed.Row): String = when (r.kind) {
    HomeFeed.Kind.RECENT -> stringResource(R.string.home_lib_recent)
    HomeFeed.Kind.MOVIES -> stringResource(R.string.fav_icon_movie)
    HomeFeed.Kind.SERIES -> stringResource(R.string.fav_icon_series)
    HomeFeed.Kind.GENRE -> genreLabel(r.genre.orEmpty())
    HomeFeed.Kind.CATEGORY -> r.label.orEmpty()
    HomeFeed.Kind.RANDOM -> stringResource(R.string.lan_random)
    HomeFeed.Kind.OTHER -> stringResource(R.string.home_lib_other)
}

@Composable
private fun LibHeader(title: String, more: Boolean, onMore: () -> Unit) {
    Row(Modifier.padding(start = 16.dp, end = 4.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
        if (more) androidx.compose.material3.TextButton(onClick = onMore) { Text(stringResource(R.string.home_see_all)) }
    }
}

@Composable
internal fun FeedCard(i: HomeFeed.Item, badge: String? = null, onClick: () -> Unit) {
    val series = (i as? HomeFeed.Lib)?.tile?.episodes != null || (i as? HomeFeed.Vod)?.series != null
    // Film libre dont l'« affiche » est une image tirée du film (Internet Archive) : le titre est écrit dessus,
    // sinon on ne sait pas ce que c'est. Pas de note : sans source affichée, elle n'apprend rien.
    val v = i as? HomeFeed.Vod
    val frame = v != null && i.poster != null && v.movie?.url?.contains("archive.org/download") == true &&
        i.poster?.contains("wikimedia") != true && i.poster?.contains("tmdb.org") != true
    MediaCard(i.title, i.poster, caption = frame, badge = badge, icon = if (series) Icons.Rounded.VideoLibrary else Icons.Rounded.Movie, onClick = onClick)
}

/** Toute une rangée en grille (« Tout voir »), plein écran. */
@Composable
private fun FeedGrid(row: HomeFeed.Row, onVodSeries: (HomeFeed.Vod) -> Unit, onClose: () -> Unit) {
    var detail by remember { mutableStateOf<Detail?>(null) }
    // Une série d'un service ouvre ses épisodes à l'accueil : la grille se ferme d'abord.
    val open = { i: HomeFeed.Item -> detail = detailOf(i) { v -> onClose(); onVodSeries(v) } }
    // « Lire » (ou les épisodes) mène ailleurs : la grille se ferme pour ne pas rester par-dessus.
    val tab by Nav.tab.collectAsState()
    val net by Nav.network.collectAsState()
    val start = remember { tab to net }
    LaunchedEffect(tab, net) { if ((tab to net) != start) onClose() }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.statusBarsPadding()) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(4.dp)) {
                    IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.cd_back)) }
                    Text(rowTitle(row), style = MaterialTheme.typography.titleLarge)
                }
                // Mêmes écarts que partout ([Tiles]) ; la fiche s'ouvre par-dessus la grille (le retour y ramène).
                LazyVerticalGrid(GridCells.Adaptive(Tiles.poster), contentPadding = PaddingValues(start = Tiles.edge, end = Tiles.edge, top = 4.dp, bottom = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(Tiles.gap), verticalArrangement = Arrangement.spacedBy(Tiles.gap)) {
                    items(row.items, key = { it.key }) { t -> FeedCard(t) { open(t) } }
                }
            }
        }
        detail?.let { d -> DetailSheet(d) { detail = null } }
    }
}

/** La fiche d'une tuile de l'accueil (vidéothèque ou service). */
internal fun detailOf(i: HomeFeed.Item, onVodSeries: (HomeFeed.Vod) -> Unit): Detail = when (i) {
    is HomeFeed.Lib -> {
        val t = i.tile
        val m = t.movie
        val f = m ?: t.episodes!!.first()
        Detail(title = t.title, year = m?.year, image = f.backdrop ?: f.poster, logo = f.logo, genres = m?.genres.orEmpty(), rating = m?.rating,
            // L'annuaire se cherche avec le titre tiré du fichier (le titre affiché peut être traduit).
            series = m == null, watchUrl = m?.url,
            lookup = if (f.known) com.rollandostudio.universaltvcast.lan.Catalog.parse(f.name).let { p -> p.title to (m?.year ?: p.year) } else null,
            onPlay = { openTile(t) },
            seriesInfo = if (m == null) libSeries(t) else null,
            onEpisodes = if (m == null) ({ openTile(t) }) else null,
            dlItem = m, dlTile = t.takeIf { m == null })
    }
    is HomeFeed.Vod -> {
        val mv = i.movie
        // « Big Buck Bunny (2008) » : l'année va sur la ligne d'infos, pas dans le titre.
        val parsed = com.rollandostudio.universaltvcast.lan.Catalog.parse(i.title)
        val sr = i.series
        Detail(title = parsed.title.ifBlank { i.title }, year = mv?.year ?: parsed.year ?: sr?.year?.take(4)?.toIntOrNull(), image = i.poster, plot = mv?.plot ?: sr?.plot,
            durationSec = mv?.durSec?.toDouble(),
            // Film d'un service ou film libre : « vu » et reprise comme pour ceux du NAS.
            watchUrl = mv?.let { com.rollandostudio.universaltvcast.data.Xtream.movieUrl(i.account, it) },
            series = mv == null, lookup = parsed.title to (mv?.year ?: parsed.year),
            onPlay = { openVod(i, onVodSeries) },
            // Série d'un service : ses épisodes sont demandés à l'ouverture de la fiche, pour lancer le premier.
            loadSeries = sr?.let { s -> { vodSeries(i.account, s) } },
            onEpisodes = if (sr != null) ({ onVodSeries(i) }) else null)
    }
}

/** Une série de la vidéothèque : saisons, épisodes, durée moyenne, et l'épisode à lancer. */
private fun libSeries(t: Videotheque.Tile): SeriesInfo {
    val f = Videotheque.facts(t)
    val watched = LanStore.watched.value
    val next = Videotheque.nextEpisode(t, watched)
    val p = next?.let { com.rollandostudio.universaltvcast.lan.Catalog.parse(it.name) }
    return SeriesInfo(f.seasons, f.episodes, f.avgSec, p?.let { (it.season ?: 1) to (it.episode ?: 1) },
        resume = next?.let { watched[it.url]?.progress } != null,
        started = t.episodes.orEmpty().any { watched[it.url]?.let { w -> w.finished || w.progress != null } == true },
        play = {
            val from = next ?: return@SeriesInfo
            val (medias, at, d) = Videotheque.playEpisodes(t, from) ?: return@SeriesInfo
            medias.forEach { LanStore.remember(it, d) }
            TvCast.open(medias[at]); Nav.tab.value = Tab.PLAYER
        })
}

/** Une série d'un service : ses saisons et épisodes (demandés au service), le premier épisode à lancer. */
private suspend fun vodSeries(a: com.rollandostudio.universaltvcast.data.Xtream.Account, s: com.rollandostudio.universaltvcast.data.Xtream.Series): SeriesInfo? {
    val si = com.rollandostudio.universaltvcast.data.Xtream.seriesInfo(a, s)
    if (si.episodes.isEmpty()) return null
    val medias = com.rollandostudio.universaltvcast.data.Xtream.episodeMedias(a, s, si)
    val first = si.episodes.first()
    return SeriesInfo(si.episodes.map { it.season }.distinct().size, si.episodes.size, null, first.season to first.number,
        resume = false, started = false, play = { TvCast.open(medias[0]); Nav.tab.value = Tab.PLAYER })
}

/** Un film d'un service : lu tout de suite ; une série : sa fiche (saisons, épisodes). */
private fun openVod(v: HomeFeed.Vod, onSeries: (HomeFeed.Vod) -> Unit) {
    val m = v.movie
    if (m != null) { TvCast.open(com.rollandostudio.universaltvcast.data.Xtream.movieMedia(v.account, m)); Nav.tab.value = Tab.PLAYER }
    else onSeries(v)
}

/** Un film : lu tout de suite (reprise où on en était) ; une série : son dossier s'ouvre (saisons, épisodes). */
private fun openTile(t: Videotheque.Tile) {
    val movie = t.movie
    if (movie != null) {
        val (m, d) = Videotheque.play(movie) ?: return
        LanStore.remember(m, d)
        TvCast.open(m)
        Nav.tab.value = Tab.PLAYER
    } else Videotheque.seriesFolder(t)?.let { Nav.networkFolder.value = it; Nav.network.value = true }
}

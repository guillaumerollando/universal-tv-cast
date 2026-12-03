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
    val rows = remember(all, roots, watched, vod) {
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
        rows.forEach { row ->
            Column {
                LibHeader(rowTitle(row), row.items.size > ROW) { full = row }
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(ChannelTiles.gap)) {
                    items(row.items.take(ROW), key = { it.key }) { t -> Box(Modifier.width(CARD_WIDTH)) { FeedCard(t) { open(t) } } }
                    if (row.items.size > ROW) item(key = "all") {
                        SeeAllTile(stringResource(R.string.home_see_all), Modifier.width(CARD_WIDTH).aspectRatio(2f / 3f), 12.dp) { full = row }
                    }
                }
            }
        }
    }
    full?.let { r -> FeedGrid(r, open) { full = null } }
}

private const val ROW = 20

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
internal fun FeedCard(i: HomeFeed.Item, onClick: () -> Unit) {
    val series = (i as? HomeFeed.Lib)?.tile?.episodes != null || (i as? HomeFeed.Vod)?.series != null
    // Film libre dont l'« affiche » est une image tirée du film (Internet Archive) : le titre est écrit dessus,
    // sinon on ne sait pas ce que c'est. Pas de note : sans source affichée, elle n'apprend rien.
    val v = i as? HomeFeed.Vod
    val frame = v != null && i.poster != null && v.movie?.url?.contains("archive.org/download") == true && i.poster?.contains("wikimedia") != true
    MediaCard(i.title, i.poster, caption = frame, icon = if (series) Icons.Rounded.VideoLibrary else Icons.Rounded.Movie, onClick = onClick)
}

/** Toute une rangée en grille (« Tout voir »), plein écran. */
@Composable
private fun FeedGrid(row: HomeFeed.Row, open: (HomeFeed.Item) -> Unit, onClose: () -> Unit) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.statusBarsPadding()) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(4.dp)) {
                    IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.cd_back)) }
                    Text(rowTitle(row), style = MaterialTheme.typography.titleLarge)
                }
                LazyVerticalGrid(GridCells.Adaptive(108.dp), contentPadding = PaddingValues(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(row.items, key = { it.key }) { t -> FeedCard(t) { onClose(); open(t) } }
                }
            }
        }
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
            onPlay = { openTile(t) })
    }
    is HomeFeed.Vod -> {
        val mv = i.movie
        // « Big Buck Bunny (2008) » : l'année va sur la ligne d'infos, pas dans le titre.
        val parsed = com.rollandostudio.universaltvcast.lan.Catalog.parse(i.title)
        Detail(title = parsed.title.ifBlank { i.title }, year = mv?.year ?: parsed.year ?: i.series?.year?.take(4)?.toIntOrNull(), image = i.poster, plot = i.series?.plot,
            series = mv == null, lookup = com.rollandostudio.universaltvcast.lan.Catalog.parse(i.title).let { p -> p.title to (mv?.year ?: p.year) },
            onPlay = { openVod(i, onVodSeries) })
    }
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

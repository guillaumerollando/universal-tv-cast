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

/**
 * Les rangées de la vidéothèque sur l'accueil, comme Netflix : ajoutés récemment (sans ce qui est déjà vu), films,
 * séries, les genres les plus fournis, au hasard (change chaque jour), et les autres vidéos (non reconnues) à la fin.
 */
@Composable
internal fun VideothequeRows() {
    val all by Videotheque.items.collectAsState()
    val roots by Videotheque.roots.collectAsState()
    val scanning by Videotheque.scanning.collectAsState()
    val watched by LanStore.watched.collectAsState()
    if (roots.none { it.on }) return
    val rows = remember(all, roots, watched) { Videotheque.homeRows(all, roots, watched) }
    var full by remember { mutableStateOf<Videotheque.Row?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
        if (rows.isEmpty() && scanning) Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            Spacer(Modifier.width(10.dp))
            Text(stringResource(R.string.home_lib_scanning), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        rows.forEach { row ->
            Column {
                LibHeader(rowTitle(row), row.tiles.size > ROW) { full = row }
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(ChannelTiles.gap)) {
                    items(row.tiles.take(ROW), key = { it.key }) { t -> Box(Modifier.width(CARD_WIDTH)) { LibCard(t) } }
                    if (row.tiles.size > ROW) item(key = "all") {
                        SeeAllTile(stringResource(R.string.home_see_all), Modifier.width(CARD_WIDTH).aspectRatio(2f / 3f), 12.dp) { full = row }
                    }
                }
            }
        }
    }
    full?.let { r -> LibGrid(r) { full = null } }
}

private const val ROW = 20

@Composable
private fun rowTitle(r: Videotheque.Row): String = when (r.kind) {
    Videotheque.RowKind.RECENT -> stringResource(R.string.home_lib_recent)
    Videotheque.RowKind.MOVIES -> stringResource(R.string.fav_icon_movie)
    Videotheque.RowKind.SERIES -> stringResource(R.string.fav_icon_series)
    Videotheque.RowKind.GENRE -> genreLabel(r.genre.orEmpty())
    Videotheque.RowKind.RANDOM -> stringResource(R.string.lan_random)
    Videotheque.RowKind.OTHER -> stringResource(R.string.home_lib_other)
}

@Composable
private fun LibHeader(title: String, more: Boolean, onMore: () -> Unit) {
    Row(Modifier.padding(start = 16.dp, end = 4.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
        if (more) androidx.compose.material3.TextButton(onClick = onMore) { Text(stringResource(R.string.home_see_all)) }
    }
}

@Composable
private fun LibCard(t: Videotheque.Tile) {
    MediaCard(t.title, t.poster, rating = t.rating, icon = if (t.episodes != null) Icons.Rounded.VideoLibrary else Icons.Rounded.Movie) { openTile(t) }
}

/** Toute une rangée en grille (« Tout voir »), plein écran. */
@Composable
private fun LibGrid(row: Videotheque.Row, onClose: () -> Unit) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.statusBarsPadding()) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(4.dp)) {
                    IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.cd_back)) }
                    Text(rowTitle(row), style = MaterialTheme.typography.titleLarge)
                }
                LazyVerticalGrid(GridCells.Adaptive(108.dp), contentPadding = PaddingValues(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(row.tiles, key = { it.key }) { t -> LibCard(t) }
                }
            }
        }
    }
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

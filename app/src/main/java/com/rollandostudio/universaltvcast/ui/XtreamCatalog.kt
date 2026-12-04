package com.rollandostudio.universaltvcast.ui

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rollandostudio.universaltvcast.R
import com.rollandostudio.universaltvcast.cast.Media
import com.rollandostudio.universaltvcast.data.Xtream
import com.rollandostudio.universaltvcast.util.Text.fold

/** Un film ou une série d'un des comptes, pour la mosaïque. */
internal data class VodItem(val account: Xtream.Account, val movie: Xtream.Movie?, val series: Xtream.Series?) {
    val name get() = movie?.name ?: series?.name.orEmpty()
    val image get() = movie?.poster ?: series?.cover
    val rating get() = movie?.rating ?: series?.rating
    val category get() = movie?.category ?: series?.category
    val key get() = account.key + (movie?.id?.let { "m$it" } ?: "s${series?.id}")
}

/**
 * Films ou séries ([kind] null : les deux) des abonnements IPTV (Xtream), en mur d'affiches comme la vidéothèque du réseau : catégories du
 * fournisseur (puces au-dessus, gérées par l'écran Chaînes), recherche, et une série ouvre ses saisons et épisodes.
 * [onCategories] : les catégories trouvées, pour les puces ; [category] : celle choisie (son nom), ou null.
 */
@Composable
internal fun XtreamCatalog(
    kind: Xtream.Kind?,
    accounts: List<Xtream.Account>,
    query: String,
    category: String?,
    onCategories: (List<String>) -> Unit,
    state: LazyGridState,
    contentPadding: PaddingValues,
    onClose: () -> Unit,
) {
    var attempt by remember { mutableIntStateOf(0) }
    // Le catalogue (tous les comptes) et le nom de chaque catégorie, chargés une fois.
    val loaded by produceState<Pair<List<VodItem>, Map<String, String>>?>(null, kind, accounts, attempt) {
        value = null
        value = runCatching {
            val items = ArrayList<VodItem>()
            val names = HashMap<String, String>()
            val fresh = attempt > 0
            for (a in accounts) runCatching {
                if (kind != Xtream.Kind.SERIES) {
                    Xtream.categories(a, Xtream.Kind.MOVIES, fresh).forEach { names[a.key + "|m" + it.id] = it.name }
                    Xtream.movies(a, fresh).forEach { items += VodItem(a, it, null) }
                }
                if (kind != Xtream.Kind.MOVIES) {
                    Xtream.categories(a, Xtream.Kind.SERIES, fresh).forEach { names[a.key + "|s" + it.id] = it.name }
                    Xtream.series(a, fresh).forEach { items += VodItem(a, null, it) }
                }
            }
            // Nouveautés d'abord (les séries n'ont pas de date d'ajout : après les films récents, dans l'ordre du fournisseur).
            if (kind != Xtream.Kind.SERIES) items.sortByDescending { it.movie?.added ?: 0L }
            items to names
        }.getOrElse { android.util.Log.i("TvCastIptv", "catalogue Xtream illisible : $it"); emptyList<VodItem>() to emptyMap() }
    }
    val catOf = { v: VodItem -> loaded?.second?.get(v.account.key + (if (v.movie != null) "|m" else "|s") + v.category) }
    // Catégories : dans l'ordre du fournisseur, sans celles restées vides.
    LaunchedEffect(loaded) {
        val l = loaded ?: return@LaunchedEffect
        onCategories(l.first.mapNotNull(catOf).distinct())
    }
    val shown = remember(loaded, query, category) {
        val q = fold(query.trim())
        loaded?.first.orEmpty().filter { (category == null || catOf(it) == category) && (q.isEmpty() || fold(it.name).contains(q)) }
    }
    var open by remember { mutableStateOf<VodItem?>(null) }
    val c = MaterialTheme.colorScheme
    when {
        loaded == null -> LoadingBlock(stringResource(R.string.xtream_loading), Modifier.padding(contentPadding))
        loaded!!.first.isEmpty() -> RetryText(stringResource(R.string.xtream_empty), onRetry = { attempt++ }, Modifier.padding(contentPadding))
        shown.isEmpty() -> EmptyText(stringResource(R.string.iptv_none_found), Modifier.padding(contentPadding))
        else -> LazyVerticalGrid(
            columns = GridCells.Adaptive(Tiles.poster),
            state = state,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = Tiles.edge, end = Tiles.edge, top = contentPadding.calculateTopPadding(),
                bottom = contentPadding.calculateBottomPadding()),
            horizontalArrangement = Arrangement.spacedBy(Tiles.gap),
            verticalArrangement = Arrangement.spacedBy(Tiles.gap),
        ) {
            items(shown, key = { it.key }) { v ->
                VodTile(v) {
                    if (v.movie != null) {
                        playNow(Xtream.movieMedia(v.account, v.movie)); onClose()
                    } else open = v
                }
            }
        }
    }
    open?.series?.let { s -> SeriesSheet(open!!.account, s, onDismiss = { open = null }, onPlayed = { open = null; onClose() }) }
}

@Composable
internal fun VodTile(v: VodItem, onClick: () -> Unit) {
    // Image tirée du film (catalogue libre sans vraie affiche) : le titre dans l'image.
    val frame = v.image != null && v.movie?.url?.contains("archive.org/download") == true && v.image?.contains("wikimedia") != true
    MediaCard(v.name, v.image, caption = frame, rating = v.rating,
        icon = if (v.movie != null) Icons.Rounded.Movie else Icons.Rounded.VideoLibrary, onClick = onClick)
}

/** Une série : son affiche, son résumé, ses saisons (puces) et leurs épisodes ; toucher un épisode le lance. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SeriesSheet(a: Xtream.Account, s: Xtream.Series, onDismiss: () -> Unit, onPlayed: () -> Unit) {
    val c = MaterialTheme.colorScheme
    var attempt by remember { mutableIntStateOf(0) }
    val info by produceState<Result<Xtream.SeriesInfo>?>(null, s.id, attempt) { value = runCatching { Xtream.seriesInfo(a, s) } }
    var season by remember { mutableStateOf<Int?>(null) }
    val r = info
    val si = r?.getOrNull()?.takeIf { it.episodes.isNotEmpty() }
    // Hors de la composition : episodeMedias retient les épisodes (préférences écrites).
    val medias by produceState(emptyList<Media>(), si) { value = si?.let { Xtream.episodeMedias(a, s, it) }.orEmpty() }
    val seasons = remember(si) { si?.episodes?.map { it.season }?.distinct().orEmpty() }
    val current = season ?: seasons.firstOrNull()
    // Les épisodes sont des rangées de la fenêtre elle-même : elle défile d'un seul tenant, sans liste de hauteur fixe dedans.
    AppSheet(onDismiss, gap = Gaps.chip) {
        item(key = "head") {
            Row(Modifier.padding(bottom = Gaps.stack), verticalAlignment = Alignment.Top) {
                MediaArt(s.name, s.cover, Modifier.width(96.dp).aspectRatio(2f / 3f), icon = Icons.Rounded.VideoLibrary)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(s.name, style = MaterialTheme.typography.titleLarge, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    listOfNotNull(s.year, s.rating?.let { Labels.rating(it) }).joinToString(" · ").takeIf { it.isNotEmpty() }?.let {
                        Text(it, style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant)
                    }
                    (info?.getOrNull()?.plot ?: s.plot)?.let {
                        Spacer(Modifier.height(6.dp))
                        Text(it, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, maxLines = 6, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        when {
            r == null -> item(key = "loading") { LoadingBlock() }
            si == null -> item(key = "error") { RetryText(stringResource(R.string.xtream_error), onRetry = { attempt++ }, inset = 0.dp) }
            else -> {
                if (seasons.size > 1) item(key = "seasons") {
                    LazyRow(Modifier.bleed(Sheet.edge).padding(bottom = Gaps.chip), contentPadding = PaddingValues(horizontal = Sheet.edge),
                        horizontalArrangement = Arrangement.spacedBy(Gaps.chip)) {
                        items(seasons) { n -> Pill(stringResource(R.string.lan_season, n), n == current) { season = n } }
                    }
                }
                items(si.episodes.withIndex().filter { it.value.season == current }, key = { it.value.id }) { (i, e) ->
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(Radius.row)).background(c.surfaceContainerLow)
                        .clickable { medias.getOrNull(i)?.let { playNow(it); onPlayed() } }.padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.width(112.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(Radius.badge)).background(c.surfaceContainerHighest),
                            contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.PlayArrow, null, tint = c.primary)
                            RemoteImage(e.image, Modifier.fillMaxSize(), maxSide = 400)
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.browser_next_episode, e.number), style = MaterialTheme.typography.labelMedium, color = c.primary)
                            if (e.title.isNotEmpty()) Text(e.title, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}

/** Les films et séries des comptes dont le titre contient [query] (catalogues déjà en cache : instantané). */
internal suspend fun vodSearch(accounts: List<Xtream.Account>, query: String): List<VodItem> {
    val q = fold(query.trim())
    val out = ArrayList<VodItem>()
    for (a in accounts) runCatching {
        Xtream.movies(a).filter { fold(it.name).contains(q) }.forEach { out += VodItem(a, it, null) }
        Xtream.series(a).filter { fold(it.name).contains(q) }.forEach { out += VodItem(a, null, it) }
    }
    return out.take(80)
}

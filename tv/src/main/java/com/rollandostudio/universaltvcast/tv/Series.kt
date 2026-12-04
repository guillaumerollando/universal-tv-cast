package com.rollandostudio.universaltvcast.tv

import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rollandostudio.universaltvcast.ui.runtimeLabel

/** Un épisode sur la page d'une série : d'où qu'il vienne (NAS, service), ce qu'on en montre et comment le lancer. */
data class EpisodeCard(
    val season: Int, val number: Int, val title: String?, val still: String?, val plot: String?,
    val durSec: Double?, val progress: Float?, val done: Boolean, val play: () -> Unit,
)

/**
 * La partie « épisodes » de la fiche d'une série, comme Netflix : les saisons (passer sur une saison l'affiche), puis
 * ses épisodes en rangée (image, numéro et titre, durée, avancement), et le résumé de l'épisode sélectionné dessous.
 * En arrivant dans la rangée, la sélection va sur [next] (l'épisode où l'on en est).
 */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
fun SeriesEpisodes(cards: List<EpisodeCard>, next: EpisodeCard?, modifier: Modifier = Modifier) {
    if (cards.isEmpty()) return
    val seasons = remember(cards) { cards.map { it.season }.distinct().sorted() }
    var season by remember(cards) { mutableStateOf(next?.season ?: seasons.first()) }
    val list = remember(cards, season) { cards.filter { it.season == season } }
    var focused by remember(season) { mutableStateOf<EpisodeCard?>(null) }
    val startAt = list.indexOf(next).coerceAtLeast(0)
    val target = remember(season) { FocusRequester() }
    Column(modifier) {
        if (seasons.size > 1) Row(Modifier.padding(start = TvDims.edge, bottom = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            seasons.forEach { s -> Pill(null, stringResource(R.string.lan_season, s), on = s == season, onFocus = { season = s }) { season = s } }
        }
        val state = rememberLazyListState(initialFirstVisibleItemIndex = (startAt - 1).coerceAtLeast(0))
        LazyRow(Modifier.focusProperties { enter = { target } }, state = state, contentPadding = PaddingValues(horizontal = TvDims.edge),
            horizontalArrangement = Arrangement.spacedBy(TvDims.gap)) {
            itemsIndexed(list, key = { _, e -> "${e.season}-${e.number}" }) { k, e ->
                EpisodeTile(e, if (k == startAt) Modifier.focusRequester(target) else Modifier) { focused = e }
            }
        }
        // Le résumé de l'épisode sélectionné (hauteur fixe : rien ne bouge en passant d'un épisode à l'autre).
        Text(focused?.plot.orEmpty(), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f),
            maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = TvDims.edge, end = TvDims.textEnd, top = 14.dp).height(42.dp))
    }
}

/** Un épisode : son image (ou son numéro en grand), l'avancement ou « vu », puis « 3. Titre » et la durée. */
@Composable
private fun EpisodeTile(e: EpisodeCard, modifier: Modifier, onFocus: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Column(Modifier.width(TvDims.wideW)) {
        TvCard(TvDims.wideW, TvDims.wideH, TvDims.cardCorner, modifier, onFocus = onFocus, onClick = e.play) {
            Box(Modifier.fillMaxSize().background(TvColors.emptyCard), contentAlignment = Alignment.Center) {
                Text(e.number.toString(), style = MaterialTheme.typography.displaySmall, color = Color.White.copy(alpha = 0.35f))
            }
            NetImage(e.still, Modifier.fillMaxSize(), maxSide = 500)
            if (e.done) Icon(Icons.Rounded.CheckCircle, null, tint = Color.White, modifier = Modifier.align(Alignment.TopEnd).padding(8.dp).size(22.dp))
            e.progress?.let { ProgressBar(it, Modifier.align(Alignment.BottomStart)) }
        }
        Text(listOfNotNull("${e.number}.", e.title).joinToString(" "), style = MaterialTheme.typography.titleSmall, maxLines = 1,
            overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = TvDims.nameGap))
        runtimeLabel(e.durSec)?.let { d ->
            Text(d,
                style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
        }
    }
}

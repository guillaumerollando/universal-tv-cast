package com.rollandostudio.universaltvcast.tv

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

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
        if (seasons.size > 1) Row(Modifier.padding(start = 40.dp, bottom = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            seasons.forEach { s -> SeasonChip(stringResource(R.string.lan_season, s), s == season) { season = s } }
        }
        val state = rememberLazyListState(initialFirstVisibleItemIndex = (startAt - 1).coerceAtLeast(0))
        LazyRow(Modifier.focusProperties { enter = { target } }, state = state, contentPadding = PaddingValues(horizontal = 40.dp),
            horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            itemsIndexed(list, key = { _, e -> "${e.season}-${e.number}" }) { k, e ->
                EpisodeTile(e, if (k == startAt) Modifier.focusRequester(target) else Modifier) { focused = e }
            }
        }
        // Le résumé de l'épisode sélectionné (hauteur fixe : rien ne bouge en passant d'un épisode à l'autre).
        Text(focused?.plot.orEmpty(), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f),
            maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 40.dp, end = 200.dp, top = 14.dp).height(42.dp))
    }
}

/** Une saison : la passer la montre (pas besoin d'OK). */
@Composable
private fun SeasonChip(label: String, on: Boolean, show: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Box(Modifier.height(40.dp).tvSelectable(corner = 20.dp, scale = 1.05f, onFocus = show, onClick = show).clip(RoundedCornerShape(20.dp))
        .background(if (on) c.primary else Color.White.copy(alpha = 0.12f)).padding(horizontal = 18.dp), contentAlignment = Alignment.Center) {
        Text(label, style = MaterialTheme.typography.titleSmall, color = if (on) c.onPrimary else Color.White, maxLines = 1)
    }
}

/** Un épisode : son image (ou son numéro en grand), l'avancement ou « vu », puis « 3. Titre » et la durée. */
@Composable
private fun EpisodeTile(e: EpisodeCard, modifier: Modifier, onFocus: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Column(Modifier.width(240.dp)) {
        TvCard(240.dp, 135.dp, 12.dp, modifier, onFocus = onFocus, onClick = e.play) {
            Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(0xFF22303A), Color(0xFF15181D)))), contentAlignment = Alignment.Center) {
                Text(e.number.toString(), style = MaterialTheme.typography.displaySmall, color = Color.White.copy(alpha = 0.35f))
            }
            NetImage(e.still, Modifier.fillMaxSize(), maxSide = 500)
            if (e.done) Icon(Icons.Rounded.CheckCircle, null, tint = Color.White, modifier = Modifier.align(Alignment.TopEnd).padding(8.dp).size(22.dp))
            e.progress?.let { p ->
                Box(Modifier.align(Alignment.BottomStart).padding(10.dp).fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(Color.White.copy(alpha = 0.3f))) {
                    Box(Modifier.fillMaxWidth(p.coerceIn(0f, 1f)).fillMaxHeight().background(c.primary))
                }
            }
        }
        Text(listOfNotNull("${e.number}.", e.title).joinToString(" "), style = MaterialTheme.typography.titleSmall, maxLines = 1,
            overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 14.dp))
        e.durSec?.takeIf { it > 60 }?.let { s ->
            val m = (s / 60).toInt()
            Text(if (m >= 60) stringResource(R.string.detail_hm, m / 60, m % 60) else stringResource(R.string.detail_m, m),
                style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
        }
    }
}

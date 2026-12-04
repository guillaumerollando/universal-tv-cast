package com.rollandostudio.universaltvcast.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.CalendarViewDay
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rollandostudio.universaltvcast.R
import com.rollandostudio.universaltvcast.cast.Media
import com.rollandostudio.universaltvcast.data.Epg
import com.rollandostudio.universaltvcast.data.Iptv
import com.rollandostudio.universaltvcast.data.IptvStore
import com.rollandostudio.universaltvcast.data.Library
import com.rollandostudio.universaltvcast.util.Text.fold

// Le direct depuis l'écran de lecture : ce qui passe (« En ce moment », « Ensuite ») et de quoi zapper.

/**
 * « En ce moment » et « Ensuite » pour la chaîne en cours, d'après le guide des programmes que déclare la liste
 * importée. Rien n'est affiché si aucun guide ne connaît la chaîne.
 */
@Composable
fun NowNext(media: Media, modifier: Modifier = Modifier, compact: Boolean = false) {
    val pool = rememberAllChannels().orEmpty()
    val wanted = Epg.key(media.channel ?: media.title)
    val ch = remember(pool, media.url) {
        pool.firstOrNull { it.url == media.url } ?: pool.firstOrNull { Epg.key(it.name) == wanted }
    }
    val name = ch?.name ?: media.channel ?: media.title
    val country = ch?.country ?: java.util.Locale.getDefault().country.lowercase()
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { while (true) { kotlinx.coroutines.delay(60_000); tick++ } }
    // Remis à zéro à chaque changement de chaîne : jamais le programme de la chaîne d'avant.
    var nn by remember(name, country) { mutableStateOf<Pair<Epg.Prog, Epg.Prog?>?>(null) }
    var source by remember(name, country) { mutableStateOf<GuideKey?>(null) }
    LaunchedEffect(name, country, tick) {
        // Chaque fiche de la chaîne (elle peut venir de plusieurs listes, chacune avec son guide) ; la première qui répond.
        runCatching {
            val cands = (listOfNotNull(ch) + IptvStore.entries(media.url, name)).distinctBy { Triple(it.name, it.tvgId, it.country) }
                .map { GuideKey(it.name, it.country ?: country, it.tvgId) } + GuideKey(name, country, null)
            cands.firstNotNullOfOrNull { k -> Epg.nowNext(k.name, k.country, k.tvgId)?.let { k to it } }
        }.getOrNull().let { found -> nn = found?.second; source = found?.first }
    }
    val (now, next) = nn ?: return
    val c = MaterialTheme.colorScheme
    val fmt = remember { java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT) }
    var guide by remember { mutableStateOf(false) }
    val guideLabel = stringResource(R.string.epg_schedule)
    // Un appui sur le programme ouvre la grille de la chaîne (pas dans la version réduite du plein écran).
    // Sans coins arrondis : ils rogneraient le texte, qui va jusqu'au bord.
    val tap = if (compact) Modifier else Modifier.clickable(role = Role.Button, onClickLabel = guideLabel) { guide = true }
    Column(modifier.then(tap), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        if (!compact) Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.epg_now).uppercase(), style = MaterialTheme.typography.labelSmall, color = c.primary,
                modifier = Modifier.weight(1f))
            // Discret : dit qu'il y a une suite, sans ajouter de bouton.
            Icon(Icons.Rounded.CalendarViewDay, null, Modifier.size(14.dp), tint = c.onSurfaceVariant)
        }
        Text(now.title, style = if (compact) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium,
            maxLines = if (compact) 1 else 2, overflow = TextOverflow.Ellipsis)
        if (!compact) {
            ProgBar(now, System.currentTimeMillis(), Modifier.padding(vertical = 4.dp))
            next?.let {
                Text(stringResource(R.string.epg_next) + " · " + fmt.format(java.util.Date(it.start)) + "  " + it.title,
                    style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
    if (guide) source?.let { k -> ScheduleSheet(k, ch?.logo ?: media.posterUrl, onDismiss = { guide = false }) }
}

/**
 * Sous l'écran de lecture d'un direct : zapper sans repasser par la liste. Les chaînes proches (même catégorie,
 * dans la même liste), une chaîne au hasard, et toutes les chaînes.
 */
@Composable
fun ZapSection(media: Media) {
    val lists by IptvStore.lists.collectAsState()
    val hidden by IptvStore.hidden.collectAsState()
    val recents by Library.recents.collectAsState()
    // Toutes les chaînes, d'où qu'elles viennent ; la chaîne en cours retrouvée par son flux ou son nom.
    val pool = rememberAllChannels().orEmpty()
    val currentName = fold(media.channel ?: media.title)
    val current = remember(pool, media.url) { pool.firstOrNull { it.url == media.url } ?: pool.firstOrNull { fold(it.name) == currentName } }
    val suggestions = remember(pool, current, hidden, recents) {
        val ok = pool.filter { it.url !in hidden && it.url != media.url }
        if (ok.isEmpty()) return@remember emptyList()
        // Même catégorie, à partir de la chaîne en cours (comme « chaîne suivante »), sinon les voisines dans la liste.
        val same = current?.group?.let { g -> ok.filter { it.group == g } }.orEmpty()
        val base = same.ifEmpty { ok }
        val start = current?.let { c -> pool.indexOf(c) }?.coerceAtLeast(0) ?: 0
        val after = base.filter { pool.indexOf(it) > start } + base.filter { pool.indexOf(it) <= start }
        // Les chaînes regardées récemment passent devant.
        val recentUrls = recents.filter { it.live }.map { it.url }.toSet()
        (after.filter { it.url in recentUrls } + after.filterNot { it.url in recentUrls }).take(12)
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.zap_title), style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f).semantics { heading() })
            TextButton(onClick = { Nav.iptv.value = "" }) {
                Text(stringResource(if (lists.isEmpty()) R.string.iptv_title else R.string.iptv_all_channels))
                Spacer(Modifier.width(4.dp))
                Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, Modifier.size(IconSize.small))
            }
        }
        if (suggestions.isNotEmpty()) {
            // Bord à bord : la rangée déborde de la marge de l'écran, les chaînes défilent jusqu'au bord sans être coupées net.
            LazyRow(
                Modifier.bleed(Tiles.edge),
                contentPadding = PaddingValues(horizontal = Tiles.edge),
                horizontalArrangement = Arrangement.spacedBy(Tiles.gap),
            ) {
                items(suggestions, key = { "z" + it.url }) { ch ->
                    ChannelArt(
                        name = ch.name, logo = ch.logo, streamUrl = null,
                        modifier = Modifier.width(ChannelTiles.width).aspectRatio(16f / 10f).clip(RoundedCornerShape(ChannelTiles.corner))
                            .clickable(role = Role.Button, onClickLabel = ch.name) { playChannel(ch) }
                            .semantics { contentDescription = ch.name },
                    )
                }
            }
            BigButton(stringResource(R.string.zap_random), icon = Icons.Rounded.Shuffle, kind = ButtonKind.Outlined,
                onClick = { pool.filter { it.url !in hidden && it.url != media.url }.randomOrNull()?.let(::playChannel) })
        }
    }
}

/** Lance une chaîne d'une liste sur la télé et passe à l'écran de lecture. */
fun playChannel(ch: Iptv.Channel) {
    playNow(Media(
        url = ch.url, title = ch.name, headers = ch.headers, posterUrl = ch.logo, channel = ch.name,
        mime = if (ch.url.substringBefore('?').endsWith(".m3u8", true)) "application/vnd.apple.mpegurl" else null,
    ))
}

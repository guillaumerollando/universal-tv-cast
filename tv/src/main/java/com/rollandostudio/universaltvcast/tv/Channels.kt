package com.rollandostudio.universaltvcast.tv

import androidx.compose.runtime.getValue
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.Icons
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rollandostudio.universaltvcast.cast.Media
import com.rollandostudio.universaltvcast.data.Iptv
import com.rollandostudio.universaltvcast.data.IptvStore

/**
 * Toutes les chaînes, en mosaïque de logos : les favorites d'abord, puis celles déjà regardées, puis celles des listes
 * du téléphone (recopiées sur la télé) ; OK lance la chaîne. Aucune : comment en ajouter, et relier le téléphone.
 */
private data class Ch(val url: String, val name: String, val logo: String?, val headers: Map<String, String>, val page: String? = null)

@Composable
fun ChannelsScreen() {
    val lists by IptvStore.lists.collectAsState()
    val hidden by IptvStore.hidden.collectAsState()
    val all by produceState<List<Iptv.Channel>?>(null, lists) { value = IptvStore.allChannels() }
    val favs by com.rollandostudio.universaltvcast.data.Library.favChannels.collectAsState()
    val recents by com.rollandostudio.universaltvcast.data.Library.recents.collectAsState()
    val peers by com.rollandostudio.universaltvcast.link.TvLink.peers.collectAsState()
    val kid = kidProfile()
    val shown = remember(all, hidden, favs, recents, kid) {
        if (kid) return@remember emptyList()
        all?.let { lists ->
            (favs.map { Ch(it.url, it.name, it.logo, it.headers, it.page) } +
                recents.filter { it.live }.map { Ch(it.url, it.channelName, it.poster, it.headers, it.pageUrl) } +
                lists.filter { it.url !in hidden }.map { Ch(it.url, it.name, it.logo, it.headers) }).distinctBy { it.url }
        }
    }
    val first = remember { FocusRequester() }
    LaunchedEffect(shown?.size) { if (shown != null) { kotlinx.coroutines.delay(150); runCatching { first.requestFocus() } } }
    Column(Modifier.fillMaxSize().padding(top = TvDims.top)) {
        PageTitle(stringResource(R.string.home_channels))
        when {
            shown == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = MaterialTheme.colorScheme.primary) }
            shown.isEmpty() -> Column(Modifier.padding(start = TvDims.edge, top = 14.dp, end = TvDims.textEnd)) {
                Text(stringResource(if (kid) R.string.profile_kid_sub else R.string.tv_channels_empty), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                // Un bouton qui reçoit la sélection (sinon le menu restait ouvert sur un écran vide).
                if (peers.isEmpty() && !kid) Box(Modifier.padding(top = 24.dp)) {
                    Pill(Icons.Rounded.PhoneAndroid, stringResource(R.string.tv_link_phone), Modifier.focusRequester(first)) { TvNav.go(Screen.Link) }
                }
            }
            else -> LazyVerticalGrid(
                columns = GridCells.FixedSize(TvDims.tileW),
                contentPadding = PaddingValues(start = TvDims.edge, end = TvDims.edge, top = 26.dp, bottom = TvDims.bottom),
                horizontalArrangement = Arrangement.spacedBy(TvDims.gap), verticalArrangement = Arrangement.spacedBy(TvDims.gridRowGap),
            ) {
                items(shown.size, key = { shown[it].url }) { i ->
                    val c = shown[i]
                    Column(Modifier.width(TvDims.tileW)) {
                        ChannelTileFor(c.name, c.logo, if (i == 0) Modifier.focusRequester(first) else Modifier) {
                            play(Media(url = c.url, title = c.name, headers = c.headers, posterUrl = c.logo, channel = c.name, pageUrl = c.page))
                        }
                        // Le nom sous le logo (sans logo, il est déjà écrit dans la vignette).
                        if (c.logo != null) Text(c.name, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = TvDims.nameGap))
                    }
                }
            }
        }
    }
}

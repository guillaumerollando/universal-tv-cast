package com.rollandostudio.universaltvcast.tv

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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rollandostudio.universaltvcast.cast.Media
import com.rollandostudio.universaltvcast.data.Iptv
import com.rollandostudio.universaltvcast.data.IptvStore

/** Toutes les chaînes des listes du téléphone (recopiées sur la télé), en mosaïque de logos ; OK lance la chaîne. */
@Composable
fun ChannelsScreen() {
    val lists by IptvStore.lists.collectAsState()
    val hidden by IptvStore.hidden.collectAsState()
    val all by produceState<List<Iptv.Channel>?>(null, lists) { value = IptvStore.allChannels() }
    val shown = remember(all, hidden) { all?.filter { it.url !in hidden } }
    val first = remember { FocusRequester() }
    LaunchedEffect(shown?.isNotEmpty()) { if (shown?.isNotEmpty() == true) runCatching { first.requestFocus() } }
    Column(Modifier.fillMaxSize().padding(top = 54.dp)) {
        Text(stringResource(R.string.home_channels), style = MaterialTheme.typography.displaySmall, modifier = Modifier.padding(start = 40.dp))
        when {
            shown == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = MaterialTheme.colorScheme.primary) }
            shown.isEmpty() -> Text(stringResource(R.string.tv_empty_body), style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 40.dp, top = 14.dp, end = 300.dp))
            else -> LazyVerticalGrid(
                columns = GridCells.Adaptive(132.dp),
                contentPadding = PaddingValues(start = 40.dp, end = 40.dp, top = 26.dp, bottom = 60.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                items(shown.size) { i ->
                    val c = shown[i]
                    Column(Modifier.width(132.dp)) {
                        ChannelTileFor(c.name, c.logo, if (i == 0) Modifier.focusRequester(first) else Modifier) {
                            play(Media(url = c.url, title = c.name, headers = c.headers, posterUrl = c.logo, channel = c.name))
                        }
                        Text(c.name, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
                    }
                }
            }
        }
    }
}

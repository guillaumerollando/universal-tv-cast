package com.rollandostudio.universaltvcast.tv

import androidx.compose.runtime.getValue
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rollandostudio.universaltvcast.cast.Media
import com.rollandostudio.universaltvcast.lan.LanDevice
import com.rollandostudio.universaltvcast.lan.LanEntry
import com.rollandostudio.universaltvcast.lan.LanStore
import com.rollandostudio.universaltvcast.lan.MediaServers
import com.rollandostudio.universaltvcast.lan.Smb
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Un dossier du réseau ouvert depuis « Mes favoris » (NAS, ordinateur) : sous-dossiers et vidéos en grille ;
 * un sous-dossier s'ouvre par-dessus (Retour remonte).
 */
@Composable
fun FolderScreen(s: Screen.Folder) {
    val f = s.folder
    val d = f.device()
    val ref = s.path.lastOrNull()?.second ?: f.ref
    val title = s.path.lastOrNull()?.first ?: f.name
    val entries by produceState<List<LanEntry>?>(null, d, ref) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                if (d.kind == LanDevice.Kind.MEDIA_SERVER) {
                    // Serveur multimédia : on le retrouve d'abord (sa description donne l'adresse de commande).
                    val dev = if (d.controlUrl != null) d else d.location?.let { runCatching { MediaServers.describe(it) }.getOrNull() }
                        ?: MediaServers.probe(d.host, d.port.takeIf { it > 0 }) ?: error("introuvable")
                    MediaServers.browse(dev, ref)
                } else Smb.list(d, ref)
            }.getOrDefault(emptyList())
        }.filter { (it.folder && !com.rollandostudio.universaltvcast.lan.Videotheque.technicalFolder(it.name)) || it.kind == LanEntry.Kind.VIDEO }
    }
    Column(Modifier.fillMaxSize().padding(top = TvDims.top)) {
        PageTitle(title)
        Text((listOf(f.name) + s.path.map { it.first }).dropLast(1).joinToString(" › ").ifEmpty { f.deviceName },
            style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = TvDims.edge, top = 4.dp))
        val list = entries
        val first = androidx.compose.runtime.remember { androidx.compose.ui.focus.FocusRequester() }
        androidx.compose.runtime.LaunchedEffect(list?.isNotEmpty()) { if (list?.isNotEmpty() == true) { kotlinx.coroutines.delay(100); runCatching { first.requestFocus() } } }
        if (list == null) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = MaterialTheme.colorScheme.primary) }
        else LazyVerticalGrid(
            columns = GridCells.FixedSize(TvDims.posterW),
            contentPadding = PaddingValues(start = TvDims.edge, end = TvDims.edge, top = 24.dp, bottom = TvDims.bottom),
            horizontalArrangement = Arrangement.spacedBy(TvDims.gap), verticalArrangement = Arrangement.spacedBy(TvDims.gridRowGap),
        ) {
            items(list.size) { i ->
                val e = list[i]
                Entry(e, if (i == 0) Modifier.focusRequester(first) else Modifier) {
                    if (e.folder) TvNav.go(s.copy(path = s.path + (e.name to e.ref)))
                    else {
                        val dev = e.device ?: d
                        val url = if (dev.kind == LanDevice.Kind.SHARE) Smb.contentUri(dev, e.ref).toString() else e.ref
                        val m = Media(url = url, title = e.name.substringBeforeLast('.'), mime = e.mime, fileName = e.name, posterUrl = e.thumb)
                        LanStore.remember(m, dev)
                        play(m)
                    }
                }
            }
        }
    }
}

@Composable
private fun Entry(e: LanEntry, modifier: Modifier, onClick: () -> Unit) {
    Column {
        TvCard(TvDims.posterW, if (e.folder) TvDims.tileH else TvDims.posterH, TvDims.posterCorner, modifier, onClick = onClick) {
            Icon(if (e.folder) Icons.Rounded.Folder else Icons.Rounded.Movie, null, tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.align(Alignment.Center).size(28.dp))
            if (!e.folder) NetImage(e.thumb, Modifier.fillMaxSize())
        }
        Text(e.name, style = MaterialTheme.typography.labelLarge, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = TvDims.nameGap).width(TvDims.posterW))
    }
}

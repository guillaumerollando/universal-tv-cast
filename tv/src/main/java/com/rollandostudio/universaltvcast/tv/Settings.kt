package com.rollandostudio.universaltvcast.tv

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.rollandostudio.universaltvcast.data.Xtream
import com.rollandostudio.universaltvcast.link.TvLink

/** Réglages de la télé : le strict nécessaire ; tout le reste se règle sur le téléphone et arrive ici. */
@Composable
fun SettingsScreen() {
    val peers by TvLink.peers.collectAsState()
    val free by Xtream.freeOn.collectAsState()
    val c = MaterialTheme.colorScheme
    var qr by remember { mutableStateOf<Qr?>(null) }
    Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 40.dp, top = 54.dp, end = 200.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(stringResource(R.string.settings_title), style = MaterialTheme.typography.displaySmall)
        Text(stringResource(R.string.tv_linked_phones), style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 18.dp))
        if (peers.isEmpty()) Text(stringResource(R.string.tv_no_phone), style = MaterialTheme.typography.bodyLarge, color = c.onSurfaceVariant)
        peers.forEach { p ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(p.name, style = MaterialTheme.typography.titleMedium)
                Pill(null, stringResource(R.string.tv_forget)) { TvLink.forget(p.id) }
            }
        }
        Row { Pill(Icons.Rounded.PhoneAndroid, stringResource(R.string.tv_link_phone)) { TvNav.go(Screen.Link) } }
        Text(stringResource(R.string.tv_content), style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 18.dp))
        Row { Pill(Icons.Rounded.Movie, stringResource(if (free) R.string.tv_free_films_on else R.string.tv_free_films)) { Xtream.setFree(!free) } }
        Row {
            Pill(if (UiSounds.on) Icons.AutoMirrored.Rounded.VolumeUp else Icons.AutoMirrored.Rounded.VolumeOff,
                stringResource(if (UiSounds.on) R.string.tv_sounds_on else R.string.tv_sounds_off)) { UiSounds.toggle(!UiSounds.on) }
        }
        AboutSection { qr = it }
    }
    qr?.let { q -> QrDialog(q) { qr = null } }
    }
}

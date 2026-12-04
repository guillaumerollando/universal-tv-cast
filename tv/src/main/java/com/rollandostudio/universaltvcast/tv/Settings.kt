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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.rounded.Favorite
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
        ProfileSection()
        SupportSection()
        AboutSection { qr = it }
    }
    qr?.let { q -> QrDialog(q) { qr = null } }
    }
}

/**
 * Le pack soutien sur la télé : déjà pris (sur le téléphone relié ou ici) → merci ; sinon, l'acheter ici (Google
 * Play de la télé). Les touches de style qu'il ouvre se règlent sur le téléphone et arrivent ici.
 */
@Composable
private fun SupportSection() {
    val owned by com.rollandostudio.universaltvcast.data.Supporter.unlocked.collectAsState()
    val price by com.rollandostudio.universaltvcast.data.Supporter.price.collectAsState()
    val activity = androidx.compose.ui.platform.LocalContext.current as? android.app.Activity
    var failed by remember { mutableStateOf(false) }
    Text(stringResource(R.string.pack_title), style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 18.dp))
    if (owned) {
        Text(stringResource(R.string.pack_thanks), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    Text(stringResource(R.string.pack_body), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Pill(Icons.Rounded.Favorite, price?.let { stringResource(R.string.pack_buy, it) } ?: stringResource(R.string.pack_buy_noprice)) {
            failed = activity?.let { !com.rollandostudio.universaltvcast.data.SupportStore.buy(it) } ?: true
        }
        Text(stringResource(if (failed) R.string.pack_unavailable else R.string.pack_once), style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/**
 * Le profil de cette télé (chacun son « Reprendre » et ses « vu » ; un profil enfant ne voit que les films et séries de
 * son âge). Les profils se créent et se règlent sur le téléphone, et arrivent ici ; la télé en choisit un.
 */
@Composable
private fun ProfileSection() {
    val all by com.rollandostudio.universaltvcast.data.Profiles.all.collectAsState()
    val now by com.rollandostudio.universaltvcast.data.Profiles.current.collectAsState()
    val c = MaterialTheme.colorScheme
    Text(stringResource(R.string.profile_title), style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 18.dp))
    val list = all.filter { !it.gone }
    if (list.isEmpty()) {
        Text(stringResource(R.string.profile_explain), style = MaterialTheme.typography.bodyLarge, color = c.onSurfaceVariant)
        return
    }
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        ProfilePill(stringResource(R.string.profile_main), null, now == com.rollandostudio.universaltvcast.data.Profiles.MAIN) {
            com.rollandostudio.universaltvcast.data.Profiles.switchTo(com.rollandostudio.universaltvcast.data.Profiles.MAIN)
        }
        list.forEach { p ->
            ProfilePill(p.name, p.maxAge?.let { stringResource(R.string.profile_kid_until, it) }, now == p.id, Color(p.color)) {
                com.rollandostudio.universaltvcast.data.Profiles.switchTo(p.id)
            }
        }
    }
}

/** Un profil : son nom (et « Enfant · jusqu'à 10 ans »), plein à la couleur de l'appli quand c'est celui de la télé. */
@Composable
private fun ProfilePill(name: String, sub: String?, on: Boolean, dot: Color? = null, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Row(Modifier.height(52.dp).tvSelectable(corner = 26.dp, scale = 1.06f, onClick = onClick).clip(RoundedCornerShape(26.dp))
        .background(if (on) c.primary else Color.White.copy(alpha = 0.16f)).padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
        dot?.let { androidx.compose.foundation.layout.Box(Modifier.size(12.dp).clip(androidx.compose.foundation.shape.CircleShape).background(it)); androidx.compose.foundation.layout.Spacer(Modifier.width(10.dp)) }
        Column {
            Text(name, color = if (on) c.onPrimary else Color.White, style = MaterialTheme.typography.titleSmall, maxLines = 1)
            sub?.let { Text(it, color = (if (on) c.onPrimary else Color.White).copy(alpha = 0.75f), style = MaterialTheme.typography.labelSmall, maxLines = 1) }
        }
    }
}

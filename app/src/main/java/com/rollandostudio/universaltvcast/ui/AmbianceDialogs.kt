package com.rollandostudio.universaltvcast.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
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
import com.rollandostudio.universaltvcast.cast.AMBIANCE_IDEAS
import com.rollandostudio.universaltvcast.cast.Ambiance
import com.rollandostudio.universaltvcast.cast.RadioPreview
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.rollandostudio.universaltvcast.cast.Radio as CastRadio

// Les fenêtres de l'Ambiance : choisir une radio, gérer sa musique, garder une ambiance en favori ; l'écoute d'essai.

/**
 * « Choisir une radio » : chercher par son nom dans l'annuaire libre Radio Browser, ou coller l'adresse d'un flux.
 * Sans recherche : « Mes radios », les dernières choisies.
 */
@Composable
internal fun RadioPickerDialog(onDismiss: () -> Unit) {
    val c = MaterialTheme.colorScheme
    var query by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    val mine by Ambiance.myRadios.collectAsState()
    val found by produceState<List<CastRadio.Station>?>(emptyList(), query) {
        if (query.trim().length < 2) { value = emptyList(); return@produceState }
        value = null
        kotlinx.coroutines.delay(450)
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { CastRadio.search(query) }
    }
    fun pick(st: CastRadio.Station) { Ambiance.pickRadio(st); onDismiss() }
    DisposableEffect(Unit) { onDispose { RadioPreview.stop() } }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.amb_pick_radio)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(query, { query = it }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    leadingIcon = { Icon(Icons.Rounded.Search, null) }, label = { Text(stringResource(R.string.amb_radio_search)) })
                val list = if (query.trim().length < 2) mine else found.orEmpty()
                if (query.trim().length < 2 && mine.isNotEmpty())
                    Text(stringResource(R.string.amb_my_radios), style = MaterialTheme.typography.titleSmall, color = c.primary)
                LazyColumn(Modifier.fillMaxWidth().height(260.dp)) {
                    if (found == null) item { LoadingBlock() }
                    items(list.size) { i ->
                        val st = list[i]
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(Radius.row)).clickable { pick(st) }.padding(horizontal = 8.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Radio, null, tint = c.onSurfaceVariant, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(st.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                st.country?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant) }
                            }
                            PreviewButton(st.url)
                            if (query.trim().length < 2) IconButton(onClick = { Ambiance.forgetRadio(st) }) {
                                Icon(Icons.Rounded.Close, stringResource(R.string.amb_radio_forget), Modifier.size(18.dp))
                            }
                        }
                    }
                }
                // Ou l'adresse d'un flux (MP3 ou AAC), pour une radio absente de l'annuaire.
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(url, { url = it.trim() }, singleLine = true, modifier = Modifier.weight(1f),
                        label = { Text(stringResource(R.string.amb_radio_url)) }, placeholder = { Text("https://…") })
                    TextButton(enabled = url.startsWith("http"), onClick = {
                        pick(CastRadio.Station(android.net.Uri.parse(url).host?.removePrefix("www.") ?: url, url))
                    }) { Text(stringResource(R.string.action_add)) }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

/** « Gérer » : les styles à garder (cases à cocher) et « Mes radios » (retirer). */
@Composable
internal fun ManageMusicDialog(onDismiss: () -> Unit, onAddRadio: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val hidden by Ambiance.hiddenMoods.collectAsState()
    val mine by Ambiance.myRadios.collectAsState()
    DisposableEffect(Unit) { onDispose { RadioPreview.stop() } }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.amb_manage)) },
        text = {
            LazyColumn(Modifier.heightIn(max = 460.dp)) {
                item { Text(stringResource(R.string.amb_my_radios), style = MaterialTheme.typography.titleSmall, color = c.primary, modifier = Modifier.padding(vertical = 4.dp)) }
                if (mine.isEmpty()) item { Text(stringResource(R.string.amb_no_radio_chosen), color = c.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium) }
                items(mine.size) { i ->
                    val st = mine[i]
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Radio, null, tint = c.onSurfaceVariant, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(10.dp))
                        Text(st.name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        PreviewButton(st.url)
                        IconButton(onClick = { Ambiance.forgetRadio(st) }) {
                            Icon(Icons.Rounded.Close, stringResource(R.string.amb_radio_forget), Modifier.size(18.dp))
                        }
                    }
                }
                item { TextButton(onClick = onAddRadio) { Text(stringResource(R.string.amb_add_radio)) } }
                item { Text(stringResource(R.string.amb_styles), style = MaterialTheme.typography.titleSmall, color = c.primary, modifier = Modifier.padding(top = 8.dp, bottom = 4.dp)) }
                val styles = Ambiance.Mood.entries.filter { it != Ambiance.Mood.MY_RADIO && it != Ambiance.Mood.NONE }
                items(styles.size) { i ->
                    val m = styles[i]
                    Row(Modifier.fillMaxWidth().clickable { Ambiance.setHidden(m, m !in hidden) }, verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(m !in hidden, { Ambiance.setHidden(m, !it) })
                        Text(stringResource(m.label))
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_close)) } },
    )
}

/** « Garder cette ambiance » : son nom (proposé d'après les réglages). */
@Composable
internal fun SavePresetDialog(onDismiss: () -> Unit) {
    var name by remember { mutableStateOf(Ambiance.suggestedName()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.amb_save_preset)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.amb_save_preset_sub), style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(name, { name = it.take(40) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.amb_preset_name)) })
            }
        },
        // Gardée depuis une idée : elle en garde la couleur (sur l'accueil aussi).
        confirmButton = { TextButton(onClick = {
            val c = AMBIANCE_IDEAS.firstOrNull { it.matches(Ambiance.theme.value, Ambiance.mood.value, Ambiance.vizSet.value) }?.color
            Ambiance.savePreset(name, c); onDismiss()
        }) { Text(stringResource(R.string.action_save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

/** Écouter la radio sur le téléphone avant de la choisir : ▶ / ■ (un cercle qui tourne pendant la connexion). */
@Composable
internal fun PreviewButton(url: String) {
    val playing by RadioPreview.playing.collectAsState()
    val loading by RadioPreview.loading.collectAsState()
    val c = MaterialTheme.colorScheme
    IconButton(onClick = { RadioPreview.toggle(url) }) {
        when {
            loading == url -> InlineSpinner()
            playing == url -> Icon(Icons.Rounded.Stop, stringResource(R.string.amb_preview_stop), tint = c.primary)
            else -> Icon(Icons.Rounded.PlayArrow, stringResource(R.string.amb_preview))
        }
    }
}

/** Écouter le style choisi (une de ses radios) sur le téléphone : ▶ / ■, avec son nom. */
@Composable
internal fun StylePreviewButton(m: Ambiance.Mood) {
    val playing by RadioPreview.playing.collectAsState()
    val loading by RadioPreview.loading.collectAsState()
    val key = "style:" + m.name
    val c = MaterialTheme.colorScheme
    DisposableEffect(Unit) { onDispose { RadioPreview.stop() } }
    TextButton(onClick = { RadioPreview.toggleStyle(key, m) }) {
        when {
            loading == key -> InlineSpinner()
            playing == key -> Icon(Icons.Rounded.Stop, null, Modifier.size(18.dp), tint = c.primary)
            else -> Icon(Icons.Rounded.PlayArrow, null, Modifier.size(18.dp))
        }
        Spacer(Modifier.width(6.dp))
        Text(stringResource(if (playing == key) R.string.amb_preview_stop else R.string.amb_preview_style, stringResource(m.label)))
    }
}

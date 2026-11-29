package com.rollandostudio.universaltvcast.ui

import android.widget.Toast
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BatteryAlert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.foundation.combinedClickable
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Add
import androidx.compose.foundation.clickable
import com.rollandostudio.universaltvcast.cast.MyMusic
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rollandostudio.universaltvcast.R
import com.rollandostudio.universaltvcast.cast.Ambiance
import com.rollandostudio.universaltvcast.cast.CastState
import com.rollandostudio.universaltvcast.cast.Phase
import com.rollandostudio.universaltvcast.cast.TvCast
import com.rollandostudio.universaltvcast.data.Look
import com.rollandostudio.universaltvcast.data.SupportStore
import com.rollandostudio.universaltvcast.data.Supporter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Couleur du mode Ambiance (tuile, fenêtre) : un bleu-vert profond, à part des actions. */
internal const val AMBIANCE_COLOR = 0xFF16A3B8

/**
 * Mode Ambiance (pack soutien) : photos (les miennes ou un thème), musique (une radio par style), heure, durée de
 * chaque photo, puis « Lancer sur la télé ». Sans le pack : tout se voit, et l'invitation à soutenir remplace le bouton.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AmbianceSheet(onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val activity = LocalActivity.current
    val scope = rememberCoroutineScope()
    val unlocked by Supporter.unlocked.collectAsState()
    val price by Supporter.price.collectAsState()
    val theme by Ambiance.theme.collectAsState()
    val mood by Ambiance.mood.collectAsState()
    val clock by Ambiance.clock.collectAsState()
    val seconds by Ambiance.seconds.collectAsState()
    val photos by Look.photos.collectAsState()
    val tv by TvCast.state.collectAsState()
    var busy by remember { mutableStateOf(false) }
    var radioPicker by remember { mutableStateOf(false) }
    var manage by remember { mutableStateOf(false) }
    // Une radio qui ne se laisse pas écouter : on le dit (au lieu d'un bouton qui ne fait rien).
    androidx.compose.runtime.LaunchedEffect(Unit) {
        com.rollandostudio.universaltvcast.cast.RadioPreview.failed.collect {
            android.widget.Toast.makeText(ctx, R.string.amb_preview_failed, android.widget.Toast.LENGTH_SHORT).show()
        }
    }
    var saving by remember { mutableStateOf(false) }
    if (saving) SavePresetDialog(onDismiss = { saving = false })
    if (manage) ManageMusicDialog(onDismiss = { manage = false }, onAddRadio = { manage = false; radioPicker = true })
    if (radioPicker) RadioPickerDialog(onDismiss = { radioPicker = false })
    val pickMusic = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) scope.launch(kotlinx.coroutines.Dispatchers.IO) { MyMusic.add(ctx, uris); Ambiance.setMood(Ambiance.Mood.MY_MUSIC) }
    }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(Look.MAX_PHOTOS)) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        busy = true
        scope.launch { withContext(Dispatchers.IO) { Look.setPhotos(uris) }; Ambiance.setTheme(Ambiance.Theme.MINE); busy = false }
    }
    val c = MaterialTheme.colorScheme
    ModalBottomSheet(onDismissRequest = onDismiss, modifier = Modifier.statusBarsPadding()) {
        LazyColumn(contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            item {
                // En-tête à la couleur de l'ambiance.
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(favBrush(Color(AMBIANCE_COLOR))).padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.AutoAwesome, null, tint = Color.White)
                        Spacer(Modifier.width(10.dp))
                        Text(stringResource(R.string.amb_title), style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold), color = Color.White)
                    }
                    Text(stringResource(R.string.amb_sub), style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.9f))
                }
            }
            // Mes ambiances : une ambiance gardée se relance d'un toucher (appui long : la retirer).
            item {
                val presets by Ambiance.presets.collectAsState()
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SectionTitle(stringResource(R.string.amb_presets))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        presets.forEach { p -> PresetChip(p, enabled = unlocked) {
                            if (TvCast.state.value.renderer == null) { Ambiance.applyPreset(p, start = false); onDismiss(); Nav.tvs.value = true }
                            else { Ambiance.applyPreset(p, start = true); Nav.tab.value = Tab.PLAYER; onDismiss() }
                        } }
                        androidx.compose.material3.AssistChip(onClick = { saving = true }, enabled = unlocked,
                            leadingIcon = { Icon(Icons.Rounded.StarBorder, null, Modifier.size(16.dp)) },
                            label = { Text(stringResource(R.string.amb_save_preset)) })
                    }
                    if (presets.isEmpty()) Text(stringResource(R.string.amb_presets_hint), style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
                }
            }
            item { SectionTitle(stringResource(R.string.amb_photos)) }
            item {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Ambiance.Theme.entries.forEach { t ->
                        FilterChip(selected = theme == t, onClick = {
                            if (t == Ambiance.Theme.MINE && photos.isEmpty()) pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            else Ambiance.setTheme(t)
                        }, label = { Text(stringResource(t.label)) })
                    }
                }
            }
            // Visualiseur : son style, et la consommation dite franchement.
            if (theme == Ambiance.Theme.VISUALIZER) item {
                val viz by Ambiance.vizStyle.collectAsState()
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        com.rollandostudio.universaltvcast.cast.Visualizer.Style.entries.forEach { v ->
                            FilterChip(selected = viz == v, onClick = { Ambiance.setVizStyle(v) }, label = { Text(stringResource(v.label)) },
                                leadingIcon = if (v == com.rollandostudio.universaltvcast.cast.Visualizer.Style.AUTO) ({ Icon(Icons.Rounded.AutoAwesome, null, Modifier.size(16.dp)) }) else null)
                        }
                    }
                    // Ce que donne le style choisi (réactif ou calme).
                    Text(stringResource(viz.desc), style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(c.tertiaryContainer.copy(alpha = 0.5f)).padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.BatteryAlert, null, tint = c.tertiary, modifier = Modifier.size(22.dp))
                        Spacer(Modifier.width(10.dp))
                        Text(stringResource(R.string.amb_viz_battery), style = MaterialTheme.typography.bodySmall)
                    }
                    if (mood == Ambiance.Mood.NONE) Text(stringResource(R.string.amb_viz_need_music), style = MaterialTheme.typography.bodySmall, color = c.error)
                }
            }
            if (theme == Ambiance.Theme.MINE) item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(enabled = !busy, onClick = { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) {
                        Icon(Icons.Rounded.PhotoLibrary, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.style_photos))
                    }
                    Spacer(Modifier.width(12.dp))
                    if (photos.isNotEmpty()) Text(pluralStringResource(R.plurals.style_photos_count, photos.size, photos.size),
                        style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant)
                }
            }
            item { SectionTitle(stringResource(R.string.amb_music)) }
            // Mes radios : chacune d'un toucher ; « + » pour en ajouter. Puis les styles gardés, « Ma musique » et « Gérer ».
            item {
                val mine by Ambiance.myRadios.collectAsState()
                val current by Ambiance.myRadio.collectAsState()
                val hidden by Ambiance.hiddenMoods.collectAsState()
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(stringResource(R.string.amb_my_radios), style = MaterialTheme.typography.labelLarge, color = c.onSurfaceVariant)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        mine.forEach { st ->
                            FilterChip(selected = mood == Ambiance.Mood.MY_RADIO && current?.url == st.url, onClick = { Ambiance.useRadio(st) },
                                leadingIcon = { Icon(Icons.Rounded.Radio, null, Modifier.size(16.dp)) },
                                label = { Text(st.name, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 180.dp)) })
                        }
                        androidx.compose.material3.AssistChip(onClick = { radioPicker = true },
                            leadingIcon = { Icon(Icons.Rounded.Add, null, Modifier.size(16.dp)) },
                            label = { Text(stringResource(if (mine.isEmpty()) R.string.amb_add_radio_first else R.string.amb_add_radio)) })
                    }
                    // « Radios par style » ; ▶ fait écouter le style choisi sur le téléphone (sans lancer la télé).
                    Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.amb_styles), style = MaterialTheme.typography.labelLarge, color = c.onSurfaceVariant,
                            modifier = Modifier.weight(1f))
                        if (mood.tags.isNotEmpty()) StylePreviewButton(mood)
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Ambiance.Mood.entries.filter { it != Ambiance.Mood.MY_RADIO && it !in hidden }.forEach { m ->
                            FilterChip(selected = mood == m, onClick = {
                                Ambiance.setMood(m)
                                if (m == Ambiance.Mood.MY_MUSIC && MyMusic.tracks.value.isEmpty()) pickMusic.launch(arrayOf("audio/*"))
                            }, label = { Text(stringResource(m.label)) })
                        }
                        androidx.compose.material3.AssistChip(onClick = { manage = true },
                            leadingIcon = { Icon(Icons.Rounded.Tune, null, Modifier.size(16.dp)) },
                            label = { Text(stringResource(R.string.amb_manage)) })
                    }
                }
            }
            // « Ma musique » : les morceaux choisis, en ajouter, tout retirer.
            if (mood == Ambiance.Mood.MY_MUSIC) item {
                val tracks by MyMusic.tracks.collectAsState()
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.LibraryMusic, null, tint = c.primary, modifier = Modifier.size(22.dp))
                        Spacer(Modifier.width(10.dp))
                        Text(androidx.compose.ui.res.pluralStringResource(R.plurals.amb_music_count, tracks.size, tracks.size),
                            style = MaterialTheme.typography.bodyLarge)
                    }
                    Row {
                        androidx.compose.material3.TextButton(onClick = { pickMusic.launch(arrayOf("audio/*")) }) { Text(stringResource(R.string.amb_pick_music)) }
                        if (tracks.isNotEmpty()) androidx.compose.material3.TextButton(onClick = { MyMusic.clear() }) { Text(stringResource(R.string.amb_music_clear)) }
                    }
                    Text(stringResource(R.string.amb_music_note), style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
                }
            }
            item {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.amb_clock), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                    Switch(clock, { Ambiance.setClock(it) })
                }
            }
            item {
                // Durée de chaque photo : des choix tout faits, ou « Autre » (de 10 s à 1 h).
                val presets = listOf(30, 60, 120, 300)
                var custom by remember { mutableStateOf(false) }
                // Visualiseur : la durée sert à passer d'un visualiseur à l'autre (« Jamais » : on garde celui choisi).
                val vizMode = theme == Ambiance.Theme.VISUALIZER
                val vizNow by Ambiance.vizStyle.collectAsState()
                val rotating = !vizMode || vizNow == com.rollandostudio.universaltvcast.cast.Visualizer.Style.AUTO
                fun pick(v: Int) {
                    Ambiance.setSeconds(v)
                    if (vizMode && !rotating) Ambiance.setVizStyle(com.rollandostudio.universaltvcast.cast.Visualizer.Style.AUTO)
                }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(stringResource(if (vizMode) R.string.amb_viz_switch else R.string.amb_each), style = MaterialTheme.typography.bodyLarge)
                    androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (vizMode) item {
                            FilterChip(selected = !rotating, onClick = { if (rotating) Ambiance.setVizStyle(Ambiance.lastFixedViz()) },
                                label = { Text(stringResource(R.string.amb_never)) })
                        }
                        items(presets.size) { i ->
                            val v = presets[i]
                            FilterChip(selected = rotating && seconds == v, onClick = { pick(v) }, label = { Text(durationLabel(v)) })
                        }
                        item {
                            FilterChip(selected = rotating && seconds !in presets, onClick = { custom = true },
                                label = { Text(if (seconds in presets || !rotating) stringResource(R.string.amb_custom) else durationLabel(seconds)) })
                        }
                    }
                }
                if (custom) DurationDialog(seconds, onDismiss = { custom = false }) { pick(it); custom = false }
            }
            item {
                if (unlocked) {
                    Button(
                        onClick = {
                            // Pas encore de télé choisie : on la choisit d'abord (sinon l'écran de lecture serait vide).
                            if (TvCast.state.value.renderer == null) { onDismiss(); Nav.tvs.value = true }
                            else { Ambiance.start(); Nav.tab.value = Tab.PLAYER; onDismiss() }
                        },
                        enabled = !busy, modifier = Modifier.fillMaxWidth().height(52.dp),
                    ) {
                        Icon(Icons.Rounded.Tv, null)
                        Spacer(Modifier.width(10.dp))
                        Text(stringResource(R.string.amb_start))
                    }
                } else {
                    // Fonction du pack soutien : l'invitation à la place du bouton.
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(c.primaryContainer.copy(alpha = 0.55f)).padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Favorite, null, tint = c.primary)
                            Spacer(Modifier.width(10.dp))
                            Text(stringResource(R.string.pack_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        }
                        Text(stringResource(R.string.pack_body), style = MaterialTheme.typography.bodyMedium)
                        Button(onClick = {
                            val ok = activity?.let { SupportStore.buy(it) } ?: false
                            if (!ok) Toast.makeText(ctx, R.string.pack_unavailable, Toast.LENGTH_LONG).show()
                        }) { Text(price?.let { stringResource(R.string.pack_buy, it) } ?: stringResource(R.string.pack_buy_noprice)) }
                    }
                }
            }
            if (unlocked && tv.renderer == null) item {
                Text(stringResource(R.string.notice_pick_tv), style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
            }
            item {
                Text(stringResource(R.string.amb_credits_note), style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
            }
        }
    }
}

/**
 * Écran de lecture pendant l'ambiance : la photo affichée sur la télé (avec le halo qui respire), le thème et la
 * radio, « Photo suivante » et « Arrêter ».
 */
@Composable
fun AmbiancePlayer(state: CastState) {
    val now = state.ambiance ?: return
    val c = MaterialTheme.colorScheme
    val preview by Ambiance.preview.collectAsState()
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(28.dp)).background(favBrush(Color(AMBIANCE_COLOR))),
            contentAlignment = Alignment.Center) {
            val bmp = preview
            if (bmp != null) Image(bmp.asImageBitmap(), null, Modifier.fillMaxWidth().aspectRatio(16f / 9f), contentScale = ContentScale.Crop)
            else Box(Modifier.size(88.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
                // En préparation : un indicateur qui tourne autour de l'icône.
                if (state.phase == Phase.SENDING) androidx.compose.material3.CircularProgressIndicator(Modifier.size(88.dp), color = Color.White, strokeWidth = 3.dp)
                Icon(Icons.Rounded.AutoAwesome, null, tint = Color.White, modifier = Modifier.size(40.dp))
            }
            Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(Brush.verticalGradient(0.55f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.7f))))
            Column(Modifier.align(Alignment.BottomStart).padding(18.dp)) {
                Text(stringResource(R.string.amb_title) + " · " + stringResource(now.theme.label),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = Color.White)
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    EqualizerBars(active = state.phase == Phase.PLAYING, color = c.primary)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        // En préparation : on le dit (et pas « pas de radio » alors qu'on la cherche encore).
                        if (state.phase == Phase.SENDING) stringResource(R.string.amb_preparing)
                        else (now.station?.let { stringResource(R.string.amb_radio, it) }
                            ?: if (now.mood == Ambiance.Mood.NONE) stringResource(R.string.amb_mood_none) else stringResource(R.string.amb_no_radio)) +
                            (state.renderer?.let { " · " + it.name } ?: ""),
                        style = MaterialTheme.typography.labelLarge, color = Color.White.copy(alpha = 0.92f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (state.phase == Phase.SENDING) androidx.compose.material3.LinearProgressIndicator(Modifier.fillMaxWidth().align(Alignment.BottomCenter))
        }
        // Le morceau qui passe (quand la radio le dit).
        now.track?.let {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.MusicNote, null, tint = c.primary, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(it, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        now.credit?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis) }
        TvVolume(state)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            FilledTonalButton(onClick = { Ambiance.skip() }, modifier = Modifier.weight(1f).height(52.dp)) {
                Icon(Icons.Rounded.SkipNext, null)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(if (now.theme == Ambiance.Theme.VISUALIZER) R.string.viz_next else R.string.amb_next), maxLines = 1)
            }
            OutlinedButton(onClick = { TvCast.stop() }, modifier = Modifier.weight(1f).height(52.dp)) {
                Icon(Icons.Rounded.Stop, null)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.action_stop), maxLines = 1)
            }
        }
        var settings by remember { mutableStateOf(false) }
        if (settings) AmbianceSheet(onDismiss = { settings = false })
        androidx.compose.material3.TextButton(onClick = { settings = true }) { Text(stringResource(R.string.amb_change)) }
    }
}


/** « 30 s », « 1 min », « 1 min 30 », « 1 h ». */
private fun durationLabel(s: Int): String = when {
    s >= 3600 -> "1 h"
    s >= 60 && s % 60 == 0 -> "${s / 60} min"
    s >= 60 -> "${s / 60} min ${s % 60}"
    else -> "$s s"
}

/** Durée au choix : un curseur de 10 secondes à 1 heure (pas de plus en plus larges). */
@Composable
private fun DurationDialog(current: Int, onDismiss: () -> Unit, onPick: (Int) -> Unit) {
    val steps = remember { (listOf(10, 15, 20, 30, 45) + (1..9).map { it * 60 } + listOf(600, 900, 1200, 1800, 2700, 3600)) }
    var i by remember { mutableStateOf(steps.indexOfFirst { it >= current }.takeIf { it >= 0 } ?: 3) }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.amb_each)) },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(durationLabel(steps[i]), style = MaterialTheme.typography.headlineMedium)
                androidx.compose.material3.Slider(value = i.toFloat(), onValueChange = { i = it.toInt() },
                    valueRange = 0f..(steps.size - 1).toFloat(), steps = steps.size - 2)
            }
        },
        confirmButton = { androidx.compose.material3.TextButton(onClick = { onPick(steps[i]) }) { Text(stringResource(R.string.action_save)) } },
        dismissButton = { androidx.compose.material3.TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}


/**
 * « Choisir une radio » : chercher par son nom dans l'annuaire libre Radio Browser, ou coller l'adresse d'un flux.
 * Sans recherche : « Mes radios », les dernières choisies.
 */
@Composable
private fun RadioPickerDialog(onDismiss: () -> Unit) {
    val c = MaterialTheme.colorScheme
    var query by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    val mine by Ambiance.myRadios.collectAsState()
    val found by androidx.compose.runtime.produceState<List<com.rollandostudio.universaltvcast.cast.Radio.Station>?>(emptyList(), query) {
        if (query.trim().length < 2) { value = emptyList(); return@produceState }
        value = null
        kotlinx.coroutines.delay(450)
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.rollandostudio.universaltvcast.cast.Radio.search(query) }
    }
    fun pick(st: com.rollandostudio.universaltvcast.cast.Radio.Station) { Ambiance.pickRadio(st); onDismiss() }
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { com.rollandostudio.universaltvcast.cast.RadioPreview.stop() } }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.amb_pick_radio)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                androidx.compose.material3.OutlinedTextField(query, { query = it }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    leadingIcon = { Icon(Icons.Rounded.Search, null) }, label = { Text(stringResource(R.string.amb_radio_search)) })
                val list = if (query.trim().length < 2) mine else found.orEmpty()
                if (query.trim().length < 2 && mine.isNotEmpty())
                    Text(stringResource(R.string.amb_my_radios), style = MaterialTheme.typography.titleSmall, color = c.primary)
                androidx.compose.foundation.lazy.LazyColumn(Modifier.fillMaxWidth().height(260.dp)) {
                    if (found == null) item { Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) { androidx.compose.material3.CircularProgressIndicator(Modifier.size(24.dp)) } }
                    items(list.size) { i ->
                        val st = list[i]
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { pick(st) }.padding(horizontal = 8.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Radio, null, tint = c.onSurfaceVariant, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(st.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                st.country?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant) }
                            }
                            PreviewButton(st.url)
                            if (query.trim().length < 2) androidx.compose.material3.IconButton(onClick = { Ambiance.forgetRadio(st) }) {
                                Icon(Icons.Rounded.Close, stringResource(R.string.amb_radio_forget), Modifier.size(18.dp))
                            }
                        }
                    }
                }
                // Ou l'adresse d'un flux (MP3 ou AAC), pour une radio absente de l'annuaire.
                Row(verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.material3.OutlinedTextField(url, { url = it.trim() }, singleLine = true, modifier = Modifier.weight(1f),
                        label = { Text(stringResource(R.string.amb_radio_url)) }, placeholder = { Text("https://…") })
                    androidx.compose.material3.TextButton(enabled = url.startsWith("http"), onClick = {
                        pick(com.rollandostudio.universaltvcast.cast.Radio.Station(android.net.Uri.parse(url).host?.removePrefix("www.") ?: url, url))
                    }) { Text(stringResource(R.string.action_add)) }
                }
            }
        },
        confirmButton = {},
        dismissButton = { androidx.compose.material3.TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}


/** « Gérer » : les styles à garder (cases à cocher) et « Mes radios » (retirer). */
@Composable
private fun ManageMusicDialog(onDismiss: () -> Unit, onAddRadio: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val hidden by Ambiance.hiddenMoods.collectAsState()
    val mine by Ambiance.myRadios.collectAsState()
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { com.rollandostudio.universaltvcast.cast.RadioPreview.stop() } }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.amb_manage)) },
        text = {
            androidx.compose.foundation.lazy.LazyColumn(Modifier.heightIn(max = 460.dp)) {
                item { Text(stringResource(R.string.amb_my_radios), style = MaterialTheme.typography.titleSmall, color = c.primary, modifier = Modifier.padding(vertical = 4.dp)) }
                if (mine.isEmpty()) item { Text(stringResource(R.string.amb_no_radio_chosen), color = c.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium) }
                items(mine.size) { i ->
                    val st = mine[i]
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Radio, null, tint = c.onSurfaceVariant, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(10.dp))
                        Text(st.name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        PreviewButton(st.url)
                        androidx.compose.material3.IconButton(onClick = { Ambiance.forgetRadio(st) }) {
                            Icon(Icons.Rounded.Close, stringResource(R.string.amb_radio_forget), Modifier.size(18.dp))
                        }
                    }
                }
                item { androidx.compose.material3.TextButton(onClick = onAddRadio) { Text(stringResource(R.string.amb_add_radio)) } }
                item { Text(stringResource(R.string.amb_styles), style = MaterialTheme.typography.titleSmall, color = c.primary, modifier = Modifier.padding(top = 8.dp, bottom = 4.dp)) }
                val styles = Ambiance.Mood.entries.filter { it != Ambiance.Mood.MY_RADIO && it != Ambiance.Mood.NONE }
                items(styles.size) { i ->
                    val m = styles[i]
                    Row(Modifier.fillMaxWidth().clickable { Ambiance.setHidden(m, m !in hidden) }, verticalAlignment = Alignment.CenterVertically) {
                        androidx.compose.material3.Checkbox(m !in hidden, { Ambiance.setHidden(m, !it) })
                        Text(stringResource(m.label))
                    }
                }
            }
        },
        confirmButton = { androidx.compose.material3.TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_close)) } },
    )
}


/** Une ambiance favorite : toucher la lance ; appui long propose de la retirer. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun PresetChip(p: Ambiance.Preset, enabled: Boolean, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    var menu by remember { mutableStateOf(false) }
    Box {
        Row(Modifier.clip(RoundedCornerShape(50)).background(favBrush(Color(AMBIANCE_COLOR)))
            .combinedClickable(enabled = enabled, onClick = onClick, onLongClick = { menu = true })
            .padding(horizontal = 14.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.AutoAwesome, null, tint = Color.White, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(p.name, color = Color.White, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 220.dp))
        }
        androidx.compose.material3.DropdownMenu(menu, onDismissRequest = { menu = false }) {
            androidx.compose.material3.DropdownMenuItem(text = { Text(stringResource(R.string.amb_radio_forget)) },
                leadingIcon = { Icon(Icons.Rounded.Close, null) }, onClick = { menu = false; Ambiance.deletePreset(p) })
        }
    }
}

/** « Garder cette ambiance » : son nom (proposé d'après les réglages). */
@Composable
private fun SavePresetDialog(onDismiss: () -> Unit) {
    var name by remember { mutableStateOf(Ambiance.suggestedName()) }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.amb_save_preset)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.amb_save_preset_sub), style = MaterialTheme.typography.bodyMedium)
                androidx.compose.material3.OutlinedTextField(name, { name = it.take(40) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.amb_preset_name)) })
            }
        },
        confirmButton = { androidx.compose.material3.TextButton(onClick = { Ambiance.savePreset(name); onDismiss() }) { Text(stringResource(R.string.action_save)) } },
        dismissButton = { androidx.compose.material3.TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}


/** Écouter la radio sur le téléphone avant de la choisir : ▶ / ■ (un cercle qui tourne pendant la connexion). */
@Composable
private fun PreviewButton(url: String) {
    val playing by com.rollandostudio.universaltvcast.cast.RadioPreview.playing.collectAsState()
    val loading by com.rollandostudio.universaltvcast.cast.RadioPreview.loading.collectAsState()
    val c = MaterialTheme.colorScheme
    androidx.compose.material3.IconButton(onClick = { com.rollandostudio.universaltvcast.cast.RadioPreview.toggle(url) }) {
        when {
            loading == url -> androidx.compose.material3.CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            playing == url -> Icon(Icons.Rounded.Stop, stringResource(R.string.amb_preview_stop), tint = c.primary)
            else -> Icon(Icons.Rounded.PlayArrow, stringResource(R.string.amb_preview))
        }
    }
}


/** Écouter le style choisi (une de ses radios) sur le téléphone : ▶ / ■, avec son nom. */
@Composable
private fun StylePreviewButton(m: Ambiance.Mood) {
    val playing by com.rollandostudio.universaltvcast.cast.RadioPreview.playing.collectAsState()
    val loading by com.rollandostudio.universaltvcast.cast.RadioPreview.loading.collectAsState()
    val key = "style:" + m.name
    val c = MaterialTheme.colorScheme
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { com.rollandostudio.universaltvcast.cast.RadioPreview.stop() } }
    androidx.compose.material3.TextButton(onClick = { com.rollandostudio.universaltvcast.cast.RadioPreview.toggleStyle(key, m.tags) }) {
        when {
            loading == key -> androidx.compose.material3.CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
            playing == key -> Icon(Icons.Rounded.Stop, null, Modifier.size(18.dp), tint = c.primary)
            else -> Icon(Icons.Rounded.PlayArrow, null, Modifier.size(18.dp))
        }
        Spacer(Modifier.width(6.dp))
        Text(stringResource(if (playing == key) R.string.amb_preview_stop else R.string.amb_preview_style, stringResource(m.label)))
    }
}

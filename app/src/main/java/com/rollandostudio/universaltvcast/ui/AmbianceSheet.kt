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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.verticalScroll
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
import com.rollandostudio.universaltvcast.cast.Visualizer
import androidx.compose.foundation.border
import androidx.compose.animation.togetherWith
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.ui.draw.alpha
import androidx.compose.material.icons.rounded.Forest
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Landscape
import androidx.compose.material.icons.rounded.Texture
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.LocationCity
import androidx.compose.material.icons.rounded.NightsStay
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Terrain
import androidx.compose.material.icons.rounded.Water
import com.rollandostudio.universaltvcast.data.Look
import com.rollandostudio.universaltvcast.data.SupportStore
import com.rollandostudio.universaltvcast.data.Supporter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Couleur du mode Ambiance (tuile, fenêtre) : un bleu-vert profond, à part des actions. */
internal const val AMBIANCE_COLOR = 0xFF16A3B8

/**
 * Mode Ambiance (pack soutien). Quatre rubriques de même allure (carte, pastille d'icône, titre) : les ambiances
 * (gardées et idées toutes faites), les images (photos ou visualiseurs), la musique, l'affichage (heure, durée) ; puis
 * « Garder cette ambiance » et « Lancer sur la télé ». Sans le pack : tout se voit, et l'invitation à soutenir
 * remplace le bouton.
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
    val photos by Look.photos.collectAsState()
    val vizSet by Ambiance.vizSet.collectAsState()
    val tv by TvCast.state.collectAsState()
    // Une ambiance passe déjà : les réglages ne changent la télé qu'avec « Appliquer sur la télé ».
    val running = tv.ambiance != null && Ambiance.running()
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
    // Sans le pack soutien : seules les idées toutes faites ; le reste se voit, grisé, et présente le pack au toucher.
    val buy: () -> Unit = {
        val ok = activity?.let { SupportStore.buy(it) } ?: false
        if (!ok) Toast.makeText(ctx, R.string.pack_unavailable, Toast.LENGTH_LONG).show()
    }
    // Sans le pack, l'ambiance réglée est toujours une des idées, avec sa durée (sinon : la première).
    androidx.compose.runtime.LaunchedEffect(unlocked) {
        if (!unlocked) (IDEAS.firstOrNull { it.matches(Ambiance.theme.value, Ambiance.mood.value, Ambiance.vizSet.value) } ?: IDEAS.first()).apply()
    }
    val sheet = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet, modifier = Modifier.statusBarsPadding()) {
        val list = androidx.compose.foundation.lazy.rememberLazyListState()
        LazyColumn(Modifier.sheetScroll(list), state = list, contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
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
            // Ambiances : celles gardées (toucher : la lancer ; appui long : la retirer), puis des idées toutes faites
            // (toucher : règle photos, musique et visualiseurs ; on lance ensuite avec le bouton du bas).
            item {
                val presets by Ambiance.presets.collectAsState()
                AmbCard(Icons.Rounded.Favorite, stringResource(if (unlocked) R.string.amb_presets else R.string.amb_ideas)) {
                    if (!unlocked) AmbNote(stringResource(R.string.amb_free_hint))
                    else if (presets.isEmpty()) AmbNote(stringResource(R.string.amb_presets_hint))
                    else androidx.compose.foundation.lazy.LazyRow(Modifier.bleed(16.dp), contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(presets.size) { i ->
                            val p = presets[i]
                            PresetCard(p, enabled = true) {
                                if (TvCast.state.value.renderer == null) { Ambiance.applyPreset(p, start = false); onDismiss(); Nav.tvs.value = true }
                                else { Ambiance.applyPreset(p, start = true); Nav.tab.value = Tab.PLAYER; onDismiss() }
                            }
                        }
                    }
                    if (unlocked) AmbLabel(stringResource(R.string.amb_ideas))
                    androidx.compose.foundation.lazy.LazyRow(Modifier.bleed(16.dp), contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(IDEAS.size) { i ->
                            val idea = IDEAS[i]
                            IdeaCard(idea, selected = idea.matches(theme, mood, vizSet)) { idea.apply() }
                        }
                    }
                }
            }
            // Images : photos (les miennes ou un thème) ou visualiseurs de la musique.
            item {
                AmbCard(Icons.Rounded.PhotoLibrary, stringResource(R.string.amb_photos), locked = !unlocked, onLocked = buy) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Ambiance.Theme.entries.forEach { t ->
                            FilterChip(selected = theme == t, onClick = {
                                if (t == Ambiance.Theme.MINE && photos.isEmpty()) pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                else Ambiance.setTheme(t)
                            }, label = { Text(stringResource(t.label)) })
                        }
                    }
                    if (theme == Ambiance.Theme.MINE) Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedButton(enabled = !busy, onClick = { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) {
                            Icon(Icons.Rounded.PhotoLibrary, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.style_photos))
                        }
                        Spacer(Modifier.width(12.dp))
                        if (photos.isNotEmpty()) Text(pluralStringResource(R.plurals.style_photos_count, photos.size, photos.size),
                            style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant)
                    }
                    if (theme == Ambiance.Theme.VISUALIZER) VizPicker(vizSet, needMusic = mood == Ambiance.Mood.NONE)
                }
            }
            // Musique : mes radios (« + » pour en ajouter), les styles gardés, « Ma musique » et « Gérer ».
            item {
                val mine by Ambiance.myRadios.collectAsState()
                val current by Ambiance.myRadio.collectAsState()
                val hidden by Ambiance.hiddenMoods.collectAsState()
                AmbCard(Icons.Rounded.MusicNote, stringResource(R.string.amb_music), locked = !unlocked, onLocked = buy) {
                    AmbLabel(stringResource(R.string.amb_my_radios))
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
                    Row(Modifier.fillMaxWidth().heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
                        AmbLabel(stringResource(R.string.amb_styles), Modifier.weight(1f))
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
                    // « Ma musique » : les morceaux choisis, en ajouter, tout retirer.
                    if (mood == Ambiance.Mood.MY_MUSIC) {
                        val tracks by MyMusic.tracks.collectAsState()
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.LibraryMusic, null, tint = Color(AMBIANCE_COLOR), modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(10.dp))
                            Text(pluralStringResource(R.plurals.amb_music_count, tracks.size, tracks.size),
                                style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                            androidx.compose.material3.TextButton(onClick = { pickMusic.launch(arrayOf("audio/*")) }) { Text(stringResource(R.string.amb_pick_music)) }
                        }
                        if (tracks.isNotEmpty()) androidx.compose.material3.TextButton(onClick = { MyMusic.clear() }) { Text(stringResource(R.string.amb_music_clear)) }
                        AmbNote(stringResource(R.string.amb_music_note))
                    }
                }
            }
            // Affichage : l'heure, et la durée de chaque photo (ou de chaque visualiseur quand plusieurs sont choisis).
            item {
                AmbCard(Icons.Rounded.Schedule, stringResource(R.string.amb_display), locked = !unlocked, onLocked = buy) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.amb_clock), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                        Switch(clock || !unlocked, { Ambiance.setClock(it) })
                    }
                    val vizMode = theme == Ambiance.Theme.VISUALIZER
                    if (!vizMode || vizSet.size > 1) DurationSlider(if (vizMode) R.string.amb_viz_switch else R.string.amb_each)
                }
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            // Pas encore de télé choisie : on la choisit d'abord (sinon l'écran de lecture serait vide).
                            if (TvCast.state.value.renderer == null) { onDismiss(); Nav.tvs.value = true }
                            else { if (running) Ambiance.apply() else Ambiance.start(); Nav.tab.value = Tab.PLAYER; onDismiss() }
                        },
                        enabled = !busy, modifier = Modifier.fillMaxWidth().height(52.dp),
                    ) {
                        Icon(Icons.Rounded.Tv, null)
                        Spacer(Modifier.width(10.dp))
                        Text(stringResource(if (running) R.string.amb_apply else R.string.amb_start))
                    }
                    if (unlocked) OutlinedButton(onClick = { saving = true }, modifier = Modifier.fillMaxWidth().height(48.dp)) {
                        Icon(Icons.Rounded.StarBorder, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.amb_save_preset))
                    }
                }
            }
            if (tv.renderer == null) item { AmbNote(stringResource(R.string.notice_pick_tv)) }
            // Sans le pack : l'invitation à soutenir, sous le bouton (l'ambiance, elle, se lance quand même).
            if (!unlocked) item {
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(c.primaryContainer.copy(alpha = 0.55f)).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Favorite, null, tint = c.primary)
                        Spacer(Modifier.width(10.dp))
                        Text(stringResource(R.string.pack_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    }
                    Text(stringResource(R.string.amb_pack_body), style = MaterialTheme.typography.bodyMedium)
                    Button(onClick = buy) { Text(price?.let { stringResource(R.string.pack_buy, it) } ?: stringResource(R.string.pack_buy_noprice)) }
                }
            }
            item { AmbNote(stringResource(R.string.amb_credits_note)) }
        }
    }
}

/**
 * Une rubrique de la fenêtre Ambiance : carte arrondie, pastille d'icône à la couleur de l'ambiance, titre, contenu.
 * [locked] (sans le pack soutien) : le contenu se voit, grisé, avec « Pack soutien » et un cadenas ; un toucher
 * n'importe où sur la carte présente le pack ([onLocked]) au lieu de changer un réglage.
 */
@Composable
private fun AmbCard(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, locked: Boolean = false, onLocked: () -> Unit = {},
                    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    val c = MaterialTheme.colorScheme
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(c.surfaceContainerHigh)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(32.dp).clip(CircleShape).background(Color(AMBIANCE_COLOR).copy(alpha = 0.2f)), contentAlignment = Alignment.Center) {
                    Icon(icon, null, tint = Color(AMBIANCE_COLOR), modifier = Modifier.size(18.dp))
                }
                Spacer(Modifier.width(10.dp))
                Text(title, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), modifier = Modifier.weight(1f))
                if (locked) Row(Modifier.clip(RoundedCornerShape(50)).background(c.primary.copy(alpha = 0.16f)).padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Lock, null, tint = c.primary, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(stringResource(R.string.pack_title), style = MaterialTheme.typography.labelMedium, color = c.primary)
                }
            }
            Column(Modifier.alpha(if (locked) 0.38f else 1f), verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
        }
        // Couvre la carte : les réglages ne se touchent pas, le toucher présente le pack.
        if (locked) Box(Modifier.matchParentSize().clickable(onClick = onLocked))
    }
}

/** Sous-titre dans une rubrique (« Mes radios », « Radios par style »…). */
@Composable
private fun AmbLabel(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)

/** Petite note grise (aide, avertissement doux). */
@Composable
private fun AmbNote(text: String) =
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

/** Une idée d'ambiance toute faite : des images, un style de musique, et pour le visualiseur, ceux qui vont avec. */
/**
 * Une idée d'ambiance toute faite : des images, un style de musique, pour le visualiseur ceux qui vont avec, et la
 * durée de chaque photo ou visualiseur ([seconds]) : longue pour les ambiances calmes, courte pour les rythmées.
 */
private class Idea(val theme: Ambiance.Theme, val mood: Ambiance.Mood, val seconds: Int, val color: Long, val viz: List<Visualizer.Style>? = null) {
    fun matches(t: Ambiance.Theme, m: Ambiance.Mood, v: List<Visualizer.Style>) = t == theme && m == mood && (viz == null || v == viz)
    fun apply() { Ambiance.setTheme(theme); Ambiance.setMood(mood); viz?.let { Ambiance.setVizSet(it) }; Ambiance.setSeconds(seconds) }
}

/**
 * La couleur de l'ambiance réglée : celle de l'idée d'où elle vient (Électro : magenta…), sinon celle du favori
 * qui lui correspond, sinon la couleur de l'Ambiance.
 */
@Composable
internal fun ambianceColor(theme: Ambiance.Theme, mood: Ambiance.Mood): Color {
    // Lus ici pour que la couleur suive les changements (visualiseurs choisis, favoris).
    Ambiance.vizSet.collectAsState().value; Ambiance.presets.collectAsState().value
    return Color(ambianceColorOf(theme, mood))
}

/** La même couleur, hors de l'écran (notification). */
internal fun ambianceColorOf(theme: Ambiance.Theme, mood: Ambiance.Mood): Long =
    IDEAS.firstOrNull { it.matches(theme, mood, Ambiance.vizSet.value) }?.color
        ?: IDEAS.firstOrNull { it.theme == theme && it.mood == mood }?.color
        ?: Ambiance.presets.value.firstOrNull { it.theme == theme && it.mood == mood && it.color != null }?.color
        ?: AMBIANCE_COLOR

// Par ordre d'intérêt probable, en alternant visualiseur et photos (choix de Guillaume, 2026-12-03).
private val IDEAS = listOf(
    Idea(Ambiance.Theme.VISUALIZER, Ambiance.Mood.LOFI, 90, 0xFF8E5BD6, listOf(Visualizer.Style.JAPAN_SEA, Visualizer.Style.CUTOUTS, Visualizer.Style.LAVA, Visualizer.Style.JELLYFISH)),
    Idea(Ambiance.Theme.MUSEUM, Ambiance.Mood.CLASSICAL, 180, 0xFFB8862F),
    Idea(Ambiance.Theme.VISUALIZER, Ambiance.Mood.HIPHOP, 60, 0xFFE0603A, listOf(Visualizer.Style.BARS, Visualizer.Style.CIRCLE, Visualizer.Style.GROOVY, Visualizer.Style.SYNTHWAVE, Visualizer.Style.MEMPHIS)),
    Idea(Ambiance.Theme.CITIES, Ambiance.Mood.JAZZ, 120, 0xFF2E5FB8),
    // Psyché et hypnotique (choix de Guillaume).
    Idea(Ambiance.Theme.VISUALIZER, Ambiance.Mood.ELECTRO, 60, 0xFFD6338F, listOf(Visualizer.Style.KALEIDO, Visualizer.Style.TUNNEL, Visualizer.Style.MANDALA, Visualizer.Style.LIGHT_HEART)),
    Idea(Ambiance.Theme.LANDSCAPES, Ambiance.Mood.REGGAE, 90, 0xFF2E9E57),
    Idea(Ambiance.Theme.LAKES, Ambiance.Mood.PIANO, 180, 0xFF4F6E8F),
    Idea(Ambiance.Theme.FORESTS, Ambiance.Mood.AMBIENT, 180, 0xFF2F8C7A),
    Idea(Ambiance.Theme.SPACE, Ambiance.Mood.LOUNGE, 120, 0xFFC25A7C),
)

/** L'icône d'un thème d'images (cartes d'ambiance). */
private fun themeIcon(t: Ambiance.Theme) = when (t) {
    Ambiance.Theme.MINE -> Icons.Rounded.PhotoLibrary
    Ambiance.Theme.LANDSCAPES -> Icons.Rounded.Landscape
    Ambiance.Theme.MOUNTAINS -> Icons.Rounded.Terrain
    Ambiance.Theme.LAKES -> Icons.Rounded.Water
    Ambiance.Theme.FORESTS -> Icons.Rounded.Forest
    Ambiance.Theme.CITIES -> Icons.Rounded.LocationCity
    Ambiance.Theme.SPACE -> Icons.Rounded.NightsStay
    Ambiance.Theme.TEXTURES -> Icons.Rounded.Texture
    Ambiance.Theme.MUSEUM -> Icons.Rounded.Palette
    Ambiance.Theme.MIX -> Icons.Rounded.Shuffle
    Ambiance.Theme.VISUALIZER -> Icons.Rounded.GraphicEq
}

/**
 * Carte d'ambiance (gardée ou idée), même allure pour les deux : dégradé à la couleur de l'ambiance (ou la sienne),
 * icône, nom, puis la musique en petit. [selected] : un liseré blanc (les réglages actuels sont ceux-là).
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun AmbTile(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, sub: String, color: Color = Color(AMBIANCE_COLOR),
                    selected: Boolean = false, enabled: Boolean = true, onLongClick: (() -> Unit)? = null, onClick: () -> Unit) {
    Column(Modifier.width(140.dp).height(92.dp).clip(RoundedCornerShape(16.dp)).background(favBrush(color))
        .then(if (selected) Modifier.border(2.dp, Color.White, RoundedCornerShape(16.dp)) else Modifier)
        .combinedClickable(enabled = enabled, onClick = onClick, onLongClick = onLongClick).padding(12.dp),
        verticalArrangement = Arrangement.SpaceBetween) {
        Icon(icon, null, tint = Color.White, modifier = Modifier.size(22.dp))
        Column {
            Text(title, color = Color.White, style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(sub, color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun IdeaCard(idea: Idea, selected: Boolean, onClick: () -> Unit) =
    // Toujours la musique en titre, puis ce qu'on voit (« Électro » / « Visualiseur », « Jazz » / « Villes ») :
    // c'est elle qui distingue les idées, et on sait à quoi s'attendre d'une tuile à l'autre.
    AmbTile(themeIcon(idea.theme), stringResource(idea.mood.label), stringResource(idea.theme.label), color = Color(idea.color), selected = selected, onClick = onClick)

/** Une ambiance gardée : toucher la lance ; appui long propose de la retirer. */
@Composable
private fun PresetCard(p: Ambiance.Preset, enabled: Boolean, onClick: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    val sub = if (p.mood == Ambiance.Mood.MY_RADIO) p.radio?.name ?: stringResource(p.mood.label) else stringResource(p.mood.label)
    Box {
        AmbTile(FolderStyle.icons.firstOrNull { it.first == p.icon }?.second ?: themeIcon(p.theme), p.name, sub,
            color = Color(p.color ?: AMBIANCE_COLOR),
            enabled = enabled, onLongClick = { menu = true }, onClick = onClick)
        androidx.compose.material3.DropdownMenu(menu, onDismissRequest = { menu = false }) {
            androidx.compose.material3.DropdownMenuItem(text = { Text(stringResource(R.string.amb_radio_forget)) },
                leadingIcon = { Icon(Icons.Rounded.Close, null) }, onClick = { menu = false; Ambiance.deletePreset(p) })
        }
    }
}

/**
 * Les visualiseurs : en cocher un (il reste affiché) ou plusieurs (ils passent à tour de rôle) ; « Tous ».
 * Sous la liste : ce que fait le dernier touché, et la consommation dite franchement.
 */
@Composable
private fun VizPicker(set: List<Visualizer.Style>, needMusic: Boolean) {
    val c = MaterialTheme.colorScheme
    var last by remember { mutableStateOf(set.first()) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        AmbNoteWeighted(stringResource(R.string.amb_viz_hint))
        androidx.compose.material3.TextButton(onClick = {
            if (set.size == Visualizer.Style.entries.size) Ambiance.setVizSet(listOf(last)) else Ambiance.setVizSet(Visualizer.Style.entries)
        }) { Text(stringResource(if (set.size == Visualizer.Style.entries.size) R.string.amb_viz_one else R.string.amb_viz_all)) }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Visualizer.Style.entries.forEach { v ->
            val on = v in set
            FilterChip(selected = on, onClick = { last = v; Ambiance.toggleViz(v) }, label = { Text(stringResource(v.label)) },
                leadingIcon = if (on) ({ Icon(Icons.Rounded.Check, null, Modifier.size(16.dp)) }) else null)
        }
    }
    Text(stringResource(last.label) + " · " + stringResource(last.desc), style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(c.tertiaryContainer.copy(alpha = 0.5f)).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Rounded.BatteryAlert, null, tint = c.tertiary, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(10.dp))
        Text(stringResource(R.string.amb_viz_battery), style = MaterialTheme.typography.bodySmall)
    }
    if (needMusic) Text(stringResource(R.string.amb_viz_need_music), style = MaterialTheme.typography.bodySmall, color = c.error)
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.AmbNoteWeighted(text: String) =
    Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

/**
 * Écran de lecture pendant l'ambiance : la photo affichée sur la télé (avec le halo qui respire), le thème et la
 * radio, « Photo suivante » et « Arrêter ».
 */
@Composable
fun AmbiancePlayer(state: CastState) {
    val now = state.ambiance ?: return
    val c = MaterialTheme.colorScheme
    val preview by Ambiance.preview.collectAsState()
    val col = ambianceColor(now.theme, now.mood)
    // L'aperçu de ce qui passe sur la télé.
    val previewBox: @Composable (Modifier) -> Unit = { m ->
        Box(m.aspectRatio(16f / 9f).clip(RoundedCornerShape(28.dp)).background(favBrush(col)), contentAlignment = Alignment.Center) {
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
                    EqualizerBars(active = state.phase == Phase.PLAYING, color = col)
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
    }
    // Le morceau, la radio et les commandes.
    val controls: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit = {
        // Le morceau qui passe (quand la radio le dit).
        // Changement de morceau : l'ancien glisse vers le bas en s'effaçant, le nouveau monte en apparaissant.
        androidx.compose.animation.AnimatedContent(now.track, label = "morceau", transitionSpec = {
            (androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(500, 150)) +
                androidx.compose.animation.slideInVertically(androidx.compose.animation.core.tween(500, 150)) { -it / 2 })
                .togetherWith(androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(250)) +
                    androidx.compose.animation.slideOutVertically(androidx.compose.animation.core.tween(250)) { it / 3 })
        }) { t ->
            if (t != null) Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.MusicNote, null, tint = col, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(t, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        now.credit?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis) }
        // « Choisir une radio » : la liste des radios du style (ou de « Mes radios »), celle qui joue cochée ; un toucher
        // y passe (sans couper l'image si elle est au même format).
        if (state.phase == Phase.PLAYING && now.station != null && Ambiance.canSwitchRadio()) {
            val busyRadio by Ambiance.radioBusy.collectAsState()
            var open by remember { mutableStateOf(false) }
            val ctx = LocalContext.current
            androidx.compose.runtime.LaunchedEffect(Unit) {
                Ambiance.radioFailed.collect { Toast.makeText(ctx, R.string.amb_preview_failed, Toast.LENGTH_SHORT).show() }
            }
            Box {
                androidx.compose.material3.AssistChip(onClick = { open = true }, enabled = !busyRadio,
                    leadingIcon = {
                        if (busyRadio) androidx.compose.material3.CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        else Icon(Icons.Rounded.Radio, null, Modifier.size(16.dp))
                    },
                    label = { Text(stringResource(R.string.amb_pick_radio)) })
                androidx.compose.material3.DropdownMenu(open, onDismissRequest = { open = false }, modifier = Modifier.heightIn(max = 420.dp)) {
                    val choices by androidx.compose.runtime.produceState<List<com.rollandostudio.universaltvcast.cast.Radio.Station>?>(null, open) {
                        value = if (open) withContext(Dispatchers.IO) { Ambiance.radioChoices() } else null
                    }
                    val list = choices
                    if (list == null) Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                        androidx.compose.material3.CircularProgressIndicator(Modifier.size(24.dp))
                    } else list.forEach { st ->
                        val on = st.url == Ambiance.currentRadioUrl
                        androidx.compose.material3.DropdownMenuItem(
                            text = { Text(st.name, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = if (on) FontWeight.SemiBold else null,
                                modifier = Modifier.widthIn(max = 260.dp)) },
                            leadingIcon = { if (on) Icon(Icons.Rounded.Check, null, tint = c.primary) else Icon(Icons.Rounded.Radio, null) },
                            onClick = { open = false; Ambiance.switchRadio(st) })
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            FilledTonalButton(onClick = { Ambiance.skip() }, modifier = Modifier.weight(1f).height(52.dp)) {
                Icon(Icons.Rounded.SkipNext, null)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(if (now.theme == Ambiance.Theme.VISUALIZER) R.string.viz_next else R.string.amb_next), maxLines = 1)
            }
            // En préparation : on annule le départ (sinon l’arrêt attendait la fin du départ, puis coupait l’ambiance qui venait de démarrer).
            OutlinedButton(onClick = { if (state.phase == Phase.SENDING) TvCast.cancel() else TvCast.stop() }, modifier = Modifier.weight(1f).height(52.dp)) {
                Icon(Icons.Rounded.Stop, null)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.action_stop), maxLines = 1)
            }
        }
        var settings by remember { mutableStateOf(false) }
        if (settings) AmbianceSheet(onDismiss = { settings = false })
        androidx.compose.material3.TextButton(onClick = { settings = true }) { Text(stringResource(R.string.amb_change)) }
    }
    val landscape = androidx.compose.ui.platform.LocalConfiguration.current.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
    if (landscape) {
        // Téléphone couché : l'aperçu à gauche (à la hauteur de l'écran), les commandes à droite, qu'on peut faire défiler.
        Row(Modifier.fillMaxSize().padding(bottom = LocalBottomInset.current).padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.foundation.layout.BoxWithConstraints(Modifier.weight(1.15f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                // Le plus grand 16/9 qui tienne dans la place (ni sous l'en-tête, ni sous la barre d'onglets).
                val w = minOf(maxWidth, maxHeight * 16f / 9f)
                previewBox(Modifier.width(w))
            }
            Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(androidx.compose.foundation.rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically), content = controls)
        }
    } else {
        Column(Modifier.fillMaxSize().verticalScroll(androidx.compose.foundation.rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 8.dp + LocalBottomInset.current),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            previewBox(Modifier.fillMaxWidth())
            controls()
        }
    }
}


/** « 30 s », « 1 min », « 1 min 30 », « 1 h ». */
private fun durationLabel(s: Int): String = when {
    s >= 3600 -> "1 h"
    s >= 60 && s % 60 == 0 -> "${s / 60} min"
    s >= 60 -> "${s / 60} min ${s % 60}"
    else -> "$s s"
}

/** Les durées du curseur : de 10 secondes à 1 heure, pas de plus en plus larges. */
private val DURATIONS = listOf(10, 15, 20, 30, 45, 60, 90) + (2..9).map { it * 60 } + listOf(600, 900, 1200, 1800, 2700, 3600)

/** Durée de chaque photo (ou de chaque visualiseur) : un curseur, la valeur à droite du titre. */
@Composable
private fun DurationSlider(@androidx.annotation.StringRes title: Int) {
    val seconds by Ambiance.seconds.collectAsState()
    var i by remember(seconds) { mutableStateOf(DURATIONS.indexOfFirst { it >= seconds }.takeIf { it >= 0 } ?: DURATIONS.lastIndex) }
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(title), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Text(durationLabel(DURATIONS[i]), style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = Color(AMBIANCE_COLOR))
        }
        androidx.compose.material3.Slider(value = i.toFloat(), onValueChange = { i = it.toInt() },
            onValueChangeFinished = { Ambiance.setSeconds(DURATIONS[i]) },
            valueRange = 0f..DURATIONS.lastIndex.toFloat(), steps = DURATIONS.size - 2)
    }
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
        // Gardée depuis une idée : elle en garde la couleur (sur l'accueil aussi).
        confirmButton = { androidx.compose.material3.TextButton(onClick = {
            val c = IDEAS.firstOrNull { it.matches(Ambiance.theme.value, Ambiance.mood.value, Ambiance.vizSet.value) }?.color
            Ambiance.savePreset(name, c); onDismiss()
        }) { Text(stringResource(R.string.action_save)) } },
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
    androidx.compose.material3.TextButton(onClick = { com.rollandostudio.universaltvcast.cast.RadioPreview.toggleStyle(key, m) }) {
        when {
            loading == key -> androidx.compose.material3.CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
            playing == key -> Icon(Icons.Rounded.Stop, null, Modifier.size(18.dp), tint = c.primary)
            else -> Icon(Icons.Rounded.PlayArrow, null, Modifier.size(18.dp))
        }
        Spacer(Modifier.width(6.dp))
        Text(stringResource(if (playing == key) R.string.amb_preview_stop else R.string.amb_preview_style, stringResource(m.label)))
    }
}

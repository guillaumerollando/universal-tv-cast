package com.rollandostudio.universaltvcast.tv

import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.rollandostudio.universaltvcast.cast.AMBIANCE_IDEAS
import com.rollandostudio.universaltvcast.cast.AmbianceIdea
import com.rollandostudio.universaltvcast.cast.Ambiance
import com.rollandostudio.universaltvcast.cast.PhoneEngine
import com.rollandostudio.universaltvcast.cast.TvCast
import com.rollandostudio.universaltvcast.data.Supporter
import kotlinx.coroutines.delay

/**
 * L'Ambiance sur la télé : les idées toutes faites (et les ambiances favorites, pack soutien), en grandes tuiles à
 * leur couleur. OK lance l'ambiance, dessinée et lue par la télé elle-même (photos, heure, radio, visualiseurs).
 */
@Composable
fun AmbianceScreen() {
    val presets by Ambiance.presets.collectAsState()
    val pack by Supporter.unlocked.collectAsState()
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(150); runCatching { first.requestFocus() } }
    fun go(start: () -> Unit) { start(); TvNav.go(Screen.AmbiancePlay) }
    Column(Modifier.fillMaxSize().padding(top = 54.dp)) {
        Text(stringResource(R.string.amb_title), style = MaterialTheme.typography.displaySmall, modifier = Modifier.padding(start = 40.dp))
        LazyVerticalGrid(
            columns = GridCells.Adaptive(190.dp),
            contentPadding = PaddingValues(start = 40.dp, end = 40.dp, top = 28.dp, bottom = 60.dp),
            horizontalArrangement = Arrangement.spacedBy(22.dp), verticalArrangement = Arrangement.spacedBy(22.dp),
        ) {
            if (pack) items(presets.size) { i -> val p = presets[i]
                IdeaTile(Icons.Rounded.AutoAwesome, p.name, stringResource(p.mood.label), p.color ?: com.rollandostudio.universaltvcast.cast.AMBIANCE_COLOR,
                    if (i == 0) Modifier.focusRequester(first) else Modifier) { go { Ambiance.applyPreset(p, start = true) } }
            }
            items(AMBIANCE_IDEAS.size) { i -> val idea = AMBIANCE_IDEAS[i]
                IdeaTile(if (idea.theme == Ambiance.Theme.VISUALIZER) Icons.Rounded.GraphicEq else Icons.Rounded.Image,
                    stringResource(idea.mood.label), stringResource(idea.theme.label), idea.color,
                    if (i == 0 && (!pack || presets.isEmpty())) Modifier.focusRequester(first) else Modifier) { go { idea.apply(); Ambiance.start() } }
            }
        }
    }
}

@Composable
private fun IdeaTile(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, sub: String, color: Long, modifier: Modifier, onClick: () -> Unit) {
    val c = Color(color)
    AuraCard(null, 190.dp, 110.dp, 16.dp, modifier, color = c, onClick = onClick) {
        Column(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(c, c.copy(red = c.red * 0.55f, green = c.green * 0.55f, blue = c.blue * 0.55f))))
            .padding(16.dp), verticalArrangement = Arrangement.SpaceBetween) {
            androidx.compose.material3.Icon(icon, null, tint = Color.White, modifier = Modifier.size(26.dp))
            Column {
                Text(title, style = MaterialTheme.typography.titleMedium, color = Color.White, maxLines = 1)
                Text(sub, style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.8f), maxLines = 1)
            }
        }
    }
}

/** L'ambiance en plein écran ; à la première touche, « Suivant » et « Arrêter » apparaissent puis s'effacent. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
fun AmbiancePlayScreen() {
    val s by TvCast.state.collectAsState()
    val player by PhoneEngine.playerFlow.collectAsState()
    var shown by remember { mutableStateOf(false) }
    var poke by remember { mutableIntStateOf(0) }
    LaunchedEffect(shown, poke) { if (shown) { delay(4500); shown = false } }
    val root = remember { FocusRequester() }
    val next = remember { FocusRequester() }
    LaunchedEffect(shown) { delay(60); runCatching { if (shown) next.requestFocus() else root.requestFocus() } }
    fun stop() { Ambiance.stopOnThisDevice(); TvNav.back() }
    BackHandler { stop() }
    Box(Modifier.fillMaxSize().background(Color.Black).focusRequester(root).onPreviewKeyEvent { e ->
        if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
        poke++
        if (!shown && e.nativeKeyEvent.keyCode != KeyEvent.KEYCODE_BACK) { shown = true; true } else false
    }.focusable()) {
        AndroidView(factory = { ctx -> PlayerView(ctx).apply { useController = false; resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT } },
            update = { it.player = player }, modifier = Modifier.fillMaxSize())
        if (s.ambiance == null || player == null) CircularProgressIndicator(Modifier.align(Alignment.Center).size(48.dp), color = MaterialTheme.colorScheme.primary)
        AnimatedVisibility(shown, enter = fadeIn(tween(250)), exit = fadeOut(tween(400)), modifier = Modifier.align(Alignment.TopEnd)) {
            Row(Modifier.padding(48.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Pill(Icons.Rounded.SkipNext, stringResource(if (s.ambiance?.theme == Ambiance.Theme.VISUALIZER) R.string.viz_next else R.string.amb_next), Modifier.focusRequester(next)) { Ambiance.skip() }
                Pill(Icons.Rounded.Stop, stringResource(R.string.action_stop)) { stop() }
            }
        }
    }
}

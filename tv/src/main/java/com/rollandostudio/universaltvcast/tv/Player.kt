package com.rollandostudio.universaltvcast.tv

import android.view.KeyEvent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ClosedCaption
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.rollandostudio.universaltvcast.cast.Phase
import com.rollandostudio.universaltvcast.cast.PhoneEngine
import com.rollandostudio.universaltvcast.cast.Skips
import com.rollandostudio.universaltvcast.cast.TvCast
import kotlinx.coroutines.delay

/**
 * Le lecteur de la télé : la vidéo en plein écran ; les commandes apparaissent à la première touche et s'effacent
 * seules. Gauche / droite sans les commandes : reculer / avancer de 10 s. « Passer le générique » comme dans toutes
 * les applis : au-dessus de la barre, à droite, sélectionné d'office.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
fun PlayerScreen() {
    val s by TvCast.state.collectAsState()
    val player by PhoneEngine.playerFlow.collectAsState()
    var shown by remember { mutableStateOf(true) }
    var poke by remember { mutableIntStateOf(0) }
    val playing = s.phase == Phase.PLAYING
    LaunchedEffect(shown, poke, playing) { if (shown && playing) { delay(4500); shown = false } }

    val seg = s.skips.firstOrNull { s.position >= it.start && s.position < (it.end ?: s.duration) - 1 }
    val skipFocus = remember { FocusRequester() }
    val pauseFocus = remember { FocusRequester() }
    val rootFocus = remember { FocusRequester() }
    LaunchedEffect(seg?.kind) { if (seg != null) runCatching { skipFocus.requestFocus() } }
    LaunchedEffect(shown) {
        kotlinx.coroutines.delay(60) // le temps que les boutons apparaissent
        runCatching { if (shown && seg == null) pauseFocus.requestFocus() else if (!shown && seg == null) rootFocus.requestFocus() }
    }

    // Rien ne démarre (vidéo de site qui ne répond plus…) : on le dit au lieu d'un écran noir.
    // 10 s après l'ouverture, si la vidéo n'a jamais démarré.
    var stuck by remember(s.media?.url) { mutableStateOf(false) }
    var started by remember(s.media?.url) { mutableStateOf(false) }
    // Démarrée : elle joue vraiment (la position, elle, vaut déjà l'endroit de la reprise avant toute lecture).
    if (s.phase == Phase.PLAYING) started = true
    // Le message fermé (Réessayer), la télécommande revient au lecteur (le bouton qui avait le focus a disparu).
    LaunchedEffect(stuck) { if (!stuck) runCatching { rootFocus.requestFocus() } }
    val finding = SiteResume.finding
    LaunchedEffect(s.media?.url, finding) { stuck = false; if (finding != null) return@LaunchedEffect; delay(10_000); if (!started) stuck = true }

    Box(
        Modifier.fillMaxSize().background(Color.Black)
            .focusRequester(rootFocus)
            .onPreviewKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                poke++
                when (e.nativeKeyEvent.keyCode) {
                    KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> { TvCast.togglePlay(); true }
                    KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> { TvCast.skip(30.0); true }
                    KeyEvent.KEYCODE_MEDIA_REWIND -> { TvCast.skip(-10.0); true }
                    KeyEvent.KEYCODE_DPAD_LEFT -> if (!shown && seg == null) { TvCast.skip(-10.0); shown = true; true } else false
                    KeyEvent.KEYCODE_DPAD_RIGHT -> if (!shown && seg == null) { TvCast.skip(10.0); shown = true; true } else false
                    KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN ->
                        if (!shown) { shown = true; true } else false
                    else -> false
                }
            }.focusable()
    ) {
        AndroidView(factory = { ctx ->
            PlayerView(ctx).apply { useController = false; resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT; setKeepContentOnPlayerReset(true) }
        }, update = { it.player = player }, modifier = Modifier.fillMaxSize())

        if (finding != null) Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator(Modifier.size(48.dp), color = MaterialTheme.colorScheme.primary)
            Text(stringResource(R.string.tv_finding, finding), style = MaterialTheme.typography.titleMedium, color = Color.White,
                modifier = Modifier.padding(top = 20.dp))
        } else if (s.phase == Phase.LOADING || s.phase == Phase.BUFFERING || s.phase == Phase.SENDING)
            CircularProgressIndicator(Modifier.align(Alignment.Center).size(48.dp), color = MaterialTheme.colorScheme.primary)

        AnimatedVisibility(shown, enter = fadeIn(tween(250)), exit = fadeOut(tween(400)), modifier = Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.45f), 0.3f to Color.Transparent,
                0.55f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.88f))))
        }

        Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(horizontal = 48.dp, vertical = 30.dp)) {
            Row(verticalAlignment = Alignment.Bottom) {
                AnimatedVisibility(shown, enter = fadeIn(tween(250)), exit = fadeOut(tween(300)), modifier = Modifier.weight(1f)) {
                    Text(cleanTitle(s.media?.title.orEmpty()), style = MaterialTheme.typography.headlineMedium, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                // Passer le générique : visible même sans les commandes, et sélectionné d'office.
                AnimatedVisibility(seg != null, enter = fadeIn(tween(300)) + slideInHorizontally(tween(300)) { it / 3 }, exit = fadeOut(tween(200))) {
                    val label = when (seg?.kind) { Skips.Kind.RECAP -> R.string.skip_recap; Skips.Kind.CREDITS -> R.string.skip_credits; else -> R.string.skip_intro }
                    Pill(null, stringResource(label), Modifier.focusRequester(skipFocus)) {
                        seg?.let { TvCast.seekTo(it.end ?: s.duration, 0) }
                    }
                }
            }
            AnimatedVisibility(shown, enter = fadeIn(tween(250)) + slideInVertically(tween(300)) { it / 4 }, exit = fadeOut(tween(300)) + slideOutVertically(tween(300)) { it / 4 }) {
                Column {
                    Spacer(Modifier.height(16.dp))
                    Progress(s.position, s.duration, s.live)
                    Spacer(Modifier.height(18.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        Round(Icons.Rounded.Replay10) { TvCast.skip(-10.0) }
                        Round(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, Modifier.focusRequester(pauseFocus), big = true) { TvCast.togglePlay() }
                        Round(Icons.Rounded.Forward10) { TvCast.skip(10.0) }
                        Spacer(Modifier.width(24.dp))
                        val subs = s.media?.subs.orEmpty()
                        if (subs.isNotEmpty()) {
                            val cur = subs.getOrNull(s.subIndex)?.name ?: stringResource(R.string.subs_none)
                            Pill(Icons.Rounded.ClosedCaption, cur) { TvCast.selectSubtitle(if (s.subIndex + 1 >= subs.size) -1 else s.subIndex + 1) }
                        }
                        if (s.audioTracks.size > 1) {
                            val cur = s.audioTracks.getOrNull(s.audioIndex)?.name ?: s.audioTracks.first().name
                            Pill(Icons.Rounded.GraphicEq, cur) { TvCast.selectAudio((s.audioIndex + 1) % s.audioTracks.size) }
                        }
                    }
                }
            }
        }

        val activity = androidx.compose.ui.platform.LocalContext.current as? android.app.Activity
        if (stuck) Stuck(onRetry = {
            val m = s.media
            // Vidéo de site : on la recherche de nouveau dans sa page (son adresse a pu expirer) ; sinon on la relance.
            if (m != null && activity != null && m.pageUrl?.startsWith("http") == true) SiteResume.retry(activity, m) else m?.let { TvCast.open(it) }
            stuck = false
        }, onBack = { SiteResume.cancel(); TvCast.stop(); TvNav.back() })
    }
}

@Composable
private fun Progress(pos: Double, dur: Double, live: Boolean) {
    val c = MaterialTheme.colorScheme
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(time(pos), color = Color.White, style = MaterialTheme.typography.titleSmall)
        Box(Modifier.weight(1f).padding(horizontal = 16.dp).height(5.dp).clip(RoundedCornerShape(3.dp)).background(Color.White.copy(alpha = 0.25f))) {
            val f = if (live) 1f else if (dur <= 0) 0f else (pos / dur).toFloat().coerceIn(0f, 1f)
            Box(Modifier.fillMaxWidth(f).fillMaxHeight().background(c.primary))
        }
        Text(if (live) "LIVE" else if (dur > 0) time(dur) else "", color = Color.White, style = MaterialTheme.typography.titleSmall)
    }
}

private fun time(s: Double): String {
    val t = s.toLong().coerceAtLeast(0); val h = t / 3600; val m = t % 3600 / 60; val x = t % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, x) else "%d:%02d".format(m, x)
}

@Composable
private fun Round(icon: ImageVector, modifier: Modifier = Modifier, big: Boolean = false, onClick: () -> Unit) {
    val d = if (big) 58.dp else 46.dp
    Box(modifier.size(d).tvSelectable(corner = d / 2, scale = 1.12f, onClick = onClick).clip(CircleShape)
        .background(Color.White.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = Color.White, modifier = Modifier.size(if (big) 30.dp else 24.dp))
    }
}

@Composable
fun Pill(icon: ImageVector?, label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Row(modifier.height(44.dp).tvSelectable(corner = 22.dp, scale = 1.06f, onClick = onClick).clip(RoundedCornerShape(22.dp))
        .background(Color.White.copy(alpha = 0.16f)).padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
        icon?.let { Icon(it, null, tint = Color.White, modifier = Modifier.size(20.dp)); Spacer(Modifier.width(10.dp)) }
        Text(label, color = Color.White, style = MaterialTheme.typography.titleSmall, maxLines = 1)
    }
}

/** La vidéo ne démarre pas : message clair, « Réessayer » ou « Retour ». */
@Composable
private fun Stuck(onRetry: () -> Unit, onBack: () -> Unit) {
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.7f)), contentAlignment = Alignment.Center) {
        Column(Modifier.width(500.dp).clip(RoundedCornerShape(22.dp)).background(MaterialTheme.colorScheme.surfaceContainer).padding(36.dp)) {
            Icon(Icons.Rounded.PhoneAndroid, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(30.dp))
            Text(stringResource(R.string.tv_stuck_title), style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(top = 12.dp))
            Text(stringResource(R.string.tv_stuck_body), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 10.dp))
            Row(Modifier.padding(top = 24.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Pill(null, stringResource(R.string.tv_retry), Modifier.focusRequester(first), onClick = onRetry)
                Pill(null, stringResource(R.string.action_close), onClick = onBack)
            }
        }
    }
}

package com.rollandostudio.universaltvcast.tv

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.rollandostudio.universaltvcast.link.TvLink

/** Relier un téléphone : le code à 4 chiffres à taper dans l'appli du téléphone, et les trois étapes. */
@Composable
fun PairScreen() {
    DisposableEffect(Unit) { TvLink.openPairing(); onDispose { TvLink.closePairing() } }
    val code by TvLink.code.collectAsState()
    val later = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { later.requestFocus() } }
    val c = MaterialTheme.colorScheme
    Box(Modifier.fillMaxSize().background(Brush.radialGradient(listOf(Color(0xFF164944), c.background), radius = 1400f, center = androidx.compose.ui.geometry.Offset(500f, 200f)))) {
        Column(Modifier.padding(start = 76.dp, top = 110.dp).width(440.dp)) {
            Text(stringResource(R.string.tv_empty_title), style = MaterialTheme.typography.displayMedium)
            Text(stringResource(R.string.tv_empty_body), style = MaterialTheme.typography.titleMedium, color = c.onSurfaceVariant, modifier = Modifier.padding(top = 14.dp))
            Column(Modifier.padding(top = 30.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                listOf(R.string.tv_pair_step1, R.string.tv_pair_step2, R.string.tv_pair_step3).forEachIndexed { i, s ->
                    Row { Text("${i + 1}.", color = c.primary, style = MaterialTheme.typography.titleMedium, modifier = Modifier.width(22.dp)); Text(stringResource(s), style = MaterialTheme.typography.titleMedium) }
                }
            }
            Box(Modifier.padding(top = 40.dp)) { Pill(null, stringResource(R.string.tv_pair_later), Modifier.focusRequester(later)) { TvNav.back() } }
        }
        Column(Modifier.align(Alignment.CenterEnd).padding(end = 80.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            AnimatedContent(code, transitionSpec = { (fadeIn(tween(300)) + slideInVertically(tween(300)) { it / 5 }) togetherWith fadeOut(tween(150)) }, label = "code") { k ->
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    (k ?: "····").forEach { d ->
                        Box(Modifier.width(74.dp).height(96.dp).clip(RoundedCornerShape(16.dp)).background(c.surfaceContainerHigh)
                            .border(1.5.dp, c.primary.copy(alpha = 0.5f), RoundedCornerShape(16.dp)), contentAlignment = Alignment.Center) {
                            Text(d.toString(), style = MaterialTheme.typography.displayMedium)
                        }
                    }
                }
            }
            Row(Modifier.padding(top = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Lock, null, tint = c.onSurfaceVariant, modifier = Modifier.size(14.dp))
                Text(stringResource(R.string.tv_pair_secure), style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant, modifier = Modifier.padding(start = 6.dp))
            }
        }
    }
}

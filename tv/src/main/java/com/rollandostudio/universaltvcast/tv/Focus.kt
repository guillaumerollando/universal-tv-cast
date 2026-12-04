package com.rollandostudio.universaltvcast.tv

import android.view.KeyEvent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.focusable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.nativeKeyCode
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.material3.MaterialTheme

/**
 * La sélection à la télécommande, partout la même : l'élément choisi grandit un peu et s'allume d'une lueur à la
 * couleur de l'appli, en douceur (ressort), et revient de même quand on le quitte. OK (ou Entrée) l'ouvre.
 */
fun Modifier.tvSelectable(
    corner: Dp = 14.dp,
    scale: Float = 1.08f,
    /** Halo à la couleur de l'appli autour du liseré (false : liseré seul, voir TvCard). */
    glow: Boolean = true,
    /** Liseré de la sélection : sa couleur (null : celle de l'appli) ; [border] false : pas de liseré. */
    border: Boolean = true,
    borderColor: Color? = null,
    onFocusChange: ((Boolean) -> Unit)? = null,
    onFocus: (() -> Unit)? = null,
    onClick: () -> Unit,
): Modifier = composed {
    var focused by remember { mutableStateOf(false) }
    val t by animateFloatAsState(if (focused) 1f else 0f, spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow), label = "focus")
    val accent = borderColor ?: MaterialTheme.colorScheme.primary
    this
        .graphicsLayer { val s = 1f + (scale - 1f) * t; scaleX = s; scaleY = s; shadowElevation = 0f }
        .drawBehind {
            if (t > 0.01f) {
                val r = corner.toPx()
                // Lueur : quelques halos de plus en plus larges et pâles, puis le liseré net.
                if (glow) for (i in 3 downTo 1) {
                    val g = i * 3.dp.toPx()
                    drawRoundRect(accent.copy(alpha = 0.09f * t), topLeft = Offset(-g, -g), size = Size(size.width + 2 * g, size.height + 2 * g),
                        cornerRadius = CornerRadius(r + g))
                }
                val w = 3.dp.toPx()
                // Le liseré, en dégradé de la couleur de l'appli (plus claire en haut à gauche) : il ressort sur les
                // affiches claires comme sombres, et reste dans les dégradés de l'appli.
                if (border) drawRoundRect(
                    Brush.linearGradient(listOf(androidx.compose.ui.graphics.lerp(accent, Color.White, 0.55f), accent, accent.copy(alpha = 0.85f)),
                        start = Offset.Zero, end = Offset(size.width, size.height)),
                    topLeft = Offset(-w / 2, -w / 2), size = Size(size.width + w, size.height + w),
                    cornerRadius = CornerRadius(r + w / 2), style = Stroke(w), alpha = t)
            }
        }
        .onFocusChanged { val f = it.isFocused; if (f && !focused) { UiSounds.move(); onFocus?.invoke() }; if (f != focused) onFocusChange?.invoke(f); focused = f }
        .onKeyEvent { e ->
            val k = e.nativeKeyEvent.keyCode
            if (e.type == KeyEventType.KeyUp && (k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER)) {
                UiSounds.select(); onClick(); true
            } else false
        }
        .focusable()
}

/** Transparent → couleur : pour les fondus des fonds et des voiles. */
fun Color.fade(a: Float) = copy(alpha = alpha * a)

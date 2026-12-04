package com.rollandostudio.universaltvcast.tv

import android.graphics.Bitmap
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.ui.Alignment
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.zIndex
import com.rollandostudio.universaltvcast.net.Images
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * L'aura de la sélection (choix de Guillaume) : autour de la vignette sélectionnée, ses propres couleurs, très
 * floutées, débordent doucement, comme le fond flouté d'une vidéo verticale sur le téléphone. Rien en fond d'écran.
 *
 * Fabrication, pareille sur toutes les versions d'Android : l'affiche réduite à quelques pixels (ses couleurs
 * seulement), étirée sur une zone plus grande que la vignette (le lissage fait le flou), bords effacés par un fondu
 * circulaire calculé dans la petite image. Pas de flou système ni de calque hors écran (rectangle visible, plantage
 * de l'émulateur). Elle apparaît et s'efface au rythme de la sélection (même ressort).
 */
@Composable
fun AuraCard(
    image: String?,
    width: Dp, height: Dp, corner: Dp,
    modifier: Modifier = Modifier,
    color: Color? = null,
    onFocus: () -> Unit = {},
    onClick: () -> Unit,
    content: @Composable BoxScope.() -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val t by animateFloatAsState(if (focused) 1f else 0f, spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessLow), label = "aura")
    val (tiny, dominant) = rememberTiny(image)
    val tint = dominant ?: color
    val style = TvLook.style
    // E : un reflet traverse la vignette au moment où elle est sélectionnée.
    val sheen by animateFloatAsState(if (focused) 1f else 0f, if (focused) androidx.compose.animation.core.tween(900) else androidx.compose.animation.core.snap(), label = "sheen")
    // I : les autres vignettes de la rangée en cours s'assombrissent (la sélection reste en pleine lumière).
    val dim by animateFloatAsState(if (style == TvLook.Style.I && LocalRowFocused.current && !focused) 0.38f else 1f,
        androidx.compose.animation.core.tween(260), label = "dim")
    // J : le liseré lumineux tourne autour de l'affiche sélectionnée.
    val spin = if (style == TvLook.Style.J && focused) androidx.compose.animation.core.rememberInfiniteTransition(label = "neon")
        .animateFloat(0f, 360f, androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween(3200, easing = androidx.compose.animation.core.LinearEasing)), label = "spin").value else 0f
    // La vignette sélectionnée passe devant ses voisines (son aura déborde sur elles).
    Box(Modifier.width(width).height(height).zIndex(if (focused || t > 0.05f) 1f else 0f).graphicsLayer { alpha = dim }) {
        when (style) {
            TvLook.Style.F, TvLook.Style.G, TvLook.Style.I -> Unit
            // H : la lueur de A (les vignettes sans image horizontale ne s'ouvrent pas).
            TvLook.Style.H -> AuraLayer(tiny, color, t * 0.8f, width, height, 1.4f, 1.32f)
            TvLook.Style.J -> AuraLayer(tiny, color, t * 0.55f, width, height, 1.4f, 1.3f)
            TvLook.Style.A, TvLook.Style.D -> AuraLayer(tiny, color, t, width, height, 1.5f, 1.42f)
            TvLook.Style.B -> AuraLayer(tiny, color, t, width, height, 1.8f, 1.62f)
            TvLook.Style.C -> AuraLayer(tiny, color, t * 0.8f, width, height, 1.45f, 1.36f)
            // E : une aura légère ; l'ombre portée est celle d'Android (élévation), sous la vignette soulevée.
            TvLook.Style.E -> AuraLayer(tiny, color, t * 0.45f, width, height, 1.4f, 1.3f)
        }
        Box(modifier.matchParentSize()
            .then(if (style == TvLook.Style.E && t > 0.01f) Modifier.graphicsLayer {
                shadowElevation = 22f * density * t; shape = RoundedCornerShape(corner); clip = false; translationY = -4f * density * t
            } else Modifier)
            .tvSelectable(corner = corner, glow = false,
                scale = when (style) { TvLook.Style.B, TvLook.Style.I -> 1.1f; TvLook.Style.E -> 1.12f; TvLook.Style.H -> 1.04f; else -> 1.08f },
                border = style != TvLook.Style.B && style != TvLook.Style.J,
                borderColor = when (style) {
                    TvLook.Style.C -> tint?.let { brighten(it) }
                    TvLook.Style.E, TvLook.Style.F, TvLook.Style.G, TvLook.Style.H, TvLook.Style.I -> Color.White.copy(alpha = 0.92f)
                    else -> null
                },
                onFocusChange = { focused = it; if (it && style == TvLook.Style.D) TvLook.ambient = tint },
                onFocus = onFocus, onClick = onClick)
            .then(if (style == TvLook.Style.J && t > 0.01f) Modifier.drawWithContent {
                drawContent()
                // Néon : un anneau en dégradé (couleurs de l'affiche et blanc) qui tourne autour de la vignette.
                val c1 = tint?.let { brighten(it) } ?: Color(0xFFFFB86B)
                val w = 3.5f * density
                // Dégradé en rond qui pivote (le cadre, lui, reste droit).
                val sweep = android.graphics.SweepGradient(center.x, center.y,
                    intArrayOf(c1.toArgb(), Color.White.toArgb(), c1.copy(alpha = 0.25f).toArgb(), c1.toArgb()), null)
                    .apply { setLocalMatrix(android.graphics.Matrix().apply { postRotate(spin, center.x, center.y) }) }
                drawRoundRect(androidx.compose.ui.graphics.ShaderBrush(sweep),
                    topLeft = androidx.compose.ui.geometry.Offset(w / 2, w / 2), size = androidx.compose.ui.geometry.Size(size.width - w, size.height - w),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(corner.toPx()), style = androidx.compose.ui.graphics.drawscope.Stroke(w), alpha = t)
            } else Modifier)
            .clip(RoundedCornerShape(corner)).background(MaterialTheme.colorScheme.surfaceContainerHigh)) {
            content()
            // E : un reflet qui traverse la vignette (dessiné ici, pas avec un dégradé en mouvement : celui-ci faisait
            // planter l'émulateur) — une bande claire qui glisse en diagonale, une fois.
            if (style == TvLook.Style.E && sheen in 0.01f..0.99f) Box(Modifier.fillMaxSize().drawWithContent {
                val x = -size.width * 0.6f + size.width * 2.2f * sheen
                drawRect(Color.White.copy(alpha = 0.16f), topLeft = androidx.compose.ui.geometry.Offset(x, 0f),
                    size = androidx.compose.ui.geometry.Size(size.width * 0.18f, size.height))
            })
        }
    }
}

/**
 * Aura fixe (toujours allumée) autour d'une image qui n'est pas sélectionnable : la grande image de la fiche d'un
 * film. Mêmes couleurs, même fondu que [AuraCard].
 */
@Composable
fun AuraGlow(image: String?, width: Dp, height: Dp, corner: Dp, modifier: Modifier = Modifier) {
    val (tiny, _) = rememberTiny(image)
    Box(modifier.width(width).height(height)) {
        AuraLayer(tiny, null, 1f, width, height, 1.5f, 1.42f)
        Box(Modifier.matchParentSize().clip(RoundedCornerShape(corner)).background(MaterialTheme.colorScheme.surfaceContainerHigh)) {
            NetImage(image, Modifier.fillMaxSize(), maxSide = 1280)
        }
    }
}

/** L'aura elle-même : une zone plus grande que la vignette, centrée sur elle, qui déborde tout autour. */
@Composable
private fun BoxScope.AuraLayer(tiny: ImageBitmap?, color: Color?, t: Float, width: Dp, height: Dp, sx: Float, sy: Float) {
    if (t > 0.01f && (tiny != null || color != null)) Box(
        Modifier.align(Alignment.Center).wrapContentSize(unbounded = true).requiredSize(width * sx, height * sy)
            .graphicsLayer { alpha = t; scaleX = 0.85f + 0.15f * t; scaleY = 0.85f + 0.15f * t }
    ) {
        if (tiny != null) Image(tiny, null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds,
            filterQuality = androidx.compose.ui.graphics.FilterQuality.High)
        // Sans image (tuile de couleur) : un halo de sa couleur, plein au centre, effacé sur les bords.
        else Box(Modifier.fillMaxSize().background(Brush.radialGradient(0f to color!!, 0.5f to color.copy(alpha = 0.7f), 1f to Color.Transparent)))
    }
}

/** L'affiche réduite à ses couleurs (une dizaine de pixels de large), pour l'aura. */
@Composable
private fun rememberTiny(url: String?): Pair<ImageBitmap?, Color?> {
    val v by produceState<Pair<ImageBitmap?, Color?>>(null to null, url) {
        value = url?.let { Images.load(it, 160) }?.let { tiny(it) to dominant(it) } ?: (null to null)
    }
    return v
}

/** La couleur la plus vive de l'affiche (pas la moyenne, souvent grise) : liseré du style C, lumière du style D. */
private fun dominant(b: Bitmap): Color {
    val s = Bitmap.createScaledBitmap(b, 8, 12, true)
    val hsv = FloatArray(3); var best = 0; var score = -1f
    for (y in 0 until s.height) for (x in 0 until s.width) {
        val c = s.getPixel(x, y); android.graphics.Color.colorToHSV(c, hsv)
        val sc = hsv[1] * hsv[2]
        if (sc > score) { score = sc; best = c }
    }
    return Color(best)
}

/** Une couleur rendue lumineuse (liseré lisible sur fond sombre). */
fun brighten(c: Color): Color {
    val hsv = FloatArray(3); android.graphics.Color.colorToHSV(android.graphics.Color.rgb((c.red * 255).toInt(), (c.green * 255).toInt(), (c.blue * 255).toInt()), hsv)
    hsv[2] = maxOf(hsv[2], 0.9f); hsv[1] = minOf(1f, hsv[1] * 1.1f)
    return Color(android.graphics.Color.HSVToColor(hsv))
}

/**
 * Les couleurs de l'affiche (réduite à 6 pixels de large), agrandies en douceur à 40 pixels, avec les bords effacés
 * dans l'image même (plein au centre, transparent aux bords) : rien d'autre à faire au dessin, aucun calque spécial
 * (un calque hors écran faisait planter l'émulateur, et pèserait sur les petites télés).
 */
private fun tiny(b: Bitmap): ImageBitmap {
    val w0 = 6
    val h0 = max(1, (w0 * b.height.toFloat() / b.width).roundToInt())
    val small = Bitmap.createScaledBitmap(b, w0, h0, true)
    val w = 40
    val h = max(1, (w * h0.toFloat() / w0).roundToInt())
    val big = Bitmap.createScaledBitmap(small, w, h, true).copy(Bitmap.Config.ARGB_8888, true)
    val px = IntArray(w * h)
    big.getPixels(px, 0, w, 0, 0, w, h)
    val hsv = FloatArray(3)
    for (y in 0 until h) for (x in 0 until w) {
        val dx = (x + 0.5f) / w * 2 - 1; val dy = (y + 0.5f) / h * 2 - 1
        // 0 au centre, 1 au bord de la zone. La vignette couvre le centre ; l'aura, forte à son bord, s'efface vers l'extérieur.
        val d = kotlin.math.sqrt(dx * dx + dy * dy)
        val k = ((1f - d) / 0.36f).coerceIn(0f, 1f)
        val a = k * k * (3 - 2 * k) // fondu doux (smoothstep)
        val i = y * w + x
        // Une lumière, pas une ombre : couleurs éclaircies et un peu plus vives (une affiche sombre éclaire aussi).
        android.graphics.Color.colorToHSV(px[i], hsv)
        hsv[1] = (hsv[1] * 1.25f).coerceAtMost(1f)
        hsv[2] = (0.58f + hsv[2] * 0.5f).coerceAtMost(1f)
        px[i] = android.graphics.Color.HSVToColor((a * 255).toInt(), hsv)
    }
    // Une image tirée d'un JPEG est marquée « sans transparence » : sans ceci, le fondu serait ignoré.
    big.setHasAlpha(true)
    big.setPixels(px, 0, w, 0, 0, w, h)
    return big.asImageBitmap()
}

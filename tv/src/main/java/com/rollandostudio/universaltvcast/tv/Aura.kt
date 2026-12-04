package com.rollandostudio.universaltvcast.tv

import android.graphics.Bitmap
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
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
    val tiny = rememberTiny(image)
    // La vignette sélectionnée passe devant ses voisines (son aura déborde sur elles).
    Box(Modifier.width(width).height(height).zIndex(if (focused || t > 0.05f) 1f else 0f)) {
        AuraLayer(tiny, color, t, width, height)
        Box(modifier.matchParentSize()
            .tvSelectable(corner = corner, glow = false, onFocusChange = { focused = it }, onFocus = onFocus, onClick = onClick)
            .clip(RoundedCornerShape(corner)).background(MaterialTheme.colorScheme.surfaceContainerHigh), content = content)
    }
}

/**
 * Aura fixe (toujours allumée) autour d'une image qui n'est pas sélectionnable : la grande image de la fiche d'un
 * film. Mêmes couleurs, même fondu que [AuraCard].
 */
@Composable
fun AuraGlow(image: String?, width: Dp, height: Dp, corner: Dp, modifier: Modifier = Modifier) {
    val tiny = rememberTiny(image)
    Box(modifier.width(width).height(height)) {
        AuraLayer(tiny, null, 1f, width, height)
        Box(Modifier.matchParentSize().clip(RoundedCornerShape(corner)).background(MaterialTheme.colorScheme.surfaceContainerHigh)) {
            NetImage(image, Modifier.fillMaxSize(), maxSide = 1280)
        }
    }
}

/** L'aura elle-même : une zone plus grande que la vignette, centrée sur elle, qui déborde tout autour. */
@Composable
private fun BoxScope.AuraLayer(tiny: ImageBitmap?, color: Color?, t: Float, width: Dp, height: Dp) {
    if (t > 0.01f && (tiny != null || color != null)) Box(
        Modifier.align(Alignment.Center).wrapContentSize(unbounded = true).requiredSize(width * 1.5f, height * 1.42f)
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
private fun rememberTiny(url: String?): ImageBitmap? {
    val v by produceState<ImageBitmap?>(null, url) { value = url?.let { Images.load(it, 160) }?.let { tiny(it) } }
    return v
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

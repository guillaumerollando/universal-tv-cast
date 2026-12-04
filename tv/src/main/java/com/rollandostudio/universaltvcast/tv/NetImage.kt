package com.rollandostudio.universaltvcast.tv

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import com.rollandostudio.universaltvcast.net.Images

/** Image du réseau (affiche, fond, logo) chargée par le moteur ; elle apparaît en fondu une fois prête. */
@Composable
fun NetImage(url: String?, modifier: Modifier = Modifier, maxSide: Int = 720, scale: ContentScale = ContentScale.Crop) {
    val img: ImageBitmap? by produceState(remember(url) { Images.peek(url)?.asImageBitmap() }, url) {
        value = url?.let { Images.load(it, maxSide)?.asImageBitmap() }
    }
    val a by animateFloatAsState(if (img != null) 1f else 0f, tween(260), label = "img")
    img?.let { Image(it, null, modifier.alpha(a), contentScale = scale) }
}

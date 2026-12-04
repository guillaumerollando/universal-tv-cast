package com.rollandostudio.universaltvcast.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import com.rollandostudio.universaltvcast.net.Images
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext


/** Vignette d'une photo ou vidéo du téléphone. */
suspend fun loadLocalThumb(ctx: android.content.Context, uri: android.net.Uri, side: Int): Bitmap? = withContext(Dispatchers.IO) {
    runCatching {
        if (android.os.Build.VERSION.SDK_INT >= 29) ctx.contentResolver.loadThumbnail(uri, android.util.Size(side, side), null)
        else {
            val b = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, b) }
            var k = 1
            while (maxOf(b.outWidth, b.outHeight) / (k * 2) >= side) k *= 2
            ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = k }) }
        }
    }.getOrNull()
}

@Composable
fun LocalImage(uri: String, modifier: Modifier = Modifier, side: Int = 512, contentScale: ContentScale = ContentScale.Crop) {
    // Image d'un serveur multimédia du réseau : adresse http, chargée comme une image distante.
    if (uri.startsWith("http")) { RemoteImage(uri, modifier, contentScale, maxSide = side); return }
    val ctx = LocalContext.current
    val img: ImageBitmap? by produceState<ImageBitmap?>(null, uri) {
        value = loadLocalThumb(ctx, android.net.Uri.parse(uri), side)?.asImageBitmap()
    }
    AnimatedVisibility(img != null, modifier = modifier, enter = fadeIn(tween(250))) {
        img?.let { Image(it, contentDescription = null, contentScale = contentScale) }
    }
}

/** Image distante qui apparaît en fondu une fois chargée ; rien n'est affiché si elle est introuvable. */
@Composable
fun RemoteImage(
    url: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    alignment: Alignment = Alignment.Center,
    maxSide: Int = 1280,
    onState: ((Boolean) -> Unit)? = null,
) {
    // Déjà en mémoire : affichée tout de suite, sans fondu.
    val img: ImageBitmap? by produceState(remember(url) { Images.peek(url)?.asImageBitmap() }, url) {
        value = url?.let { Images.load(it, maxSide)?.asImageBitmap() }
        onState?.invoke(value != null)
    }
    AnimatedVisibility(img != null, modifier = modifier, enter = fadeIn(tween(350))) {
        img?.let { Image(it, contentDescription = null, contentScale = contentScale, alignment = alignment) }
    }
}

/** Jaquette déjà réduite et rangée dans le cache de l'appli. */
@Composable
internal fun FileImage(path: String, modifier: Modifier) {
    val img by produceState<ImageBitmap?>(null, path) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching { android.graphics.BitmapFactory.decodeFile(path)?.asImageBitmap() }.getOrNull()
        }
    }
    AnimatedVisibility(img != null, modifier = modifier, enter = fadeIn()) {
        img?.let { Image(it, null, contentScale = ContentScale.Crop) }
    }
}

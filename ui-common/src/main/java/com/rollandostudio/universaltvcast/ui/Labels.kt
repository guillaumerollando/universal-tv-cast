package com.rollandostudio.universaltvcast.ui

import android.content.Context
import android.text.format.Formatter
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.rollandostudio.universaltvcast.data.Ratings
import com.rollandostudio.universaltvcast.uicommon.R
import java.util.Locale

/** Les libellés communs au téléphone et à la télé : une seule façon de nommer un genre ou d'écrire une durée. */
object Labels {
    /** Nom d'un genre dans la langue de l'appli (« Comedy », « Sci-Fi » → « Comédie », « Science-fiction ») ; inconnu : tel quel. */
    fun genre(ctx: Context, code: String): String {
        val id = ctx.resources.getIdentifier("genre_" + code.replace("-", "").replace(" ", "").lowercase(), "string", ctx.packageName)
        return if (id != 0) ctx.getString(id) else code
    }

    /** Durée d'un film ou d'un épisode : « 1 h 05 », « 45 min » ; null sous une minute. */
    fun runtime(ctx: Context, sec: Double?): String? {
        val m = ((sec ?: return null) / 60).toInt()
        if (m < 1) return null
        return if (m >= 60) ctx.getString(R.string.detail_hm, m / 60, m % 60) else ctx.getString(R.string.detail_m, m)
    }

    /** Note sur 10 : certaines sources la donnent sur 100 (« 74 » → 7,4) ; null si absente ou nulle. */
    fun ratingValue(r: Double?): Double? = Ratings.normalize(r)

    /** Note sans l'étoile, dans la langue du téléphone, une décimale : « 7,4 ». */
    fun ratingNumber(r: Double): String = String.format(Locale.getDefault(), "%.1f", ratingValue(r) ?: r)

    /** Note écrite comme partout dans l'appli : « ★ 7,4 ». */
    fun rating(r: Double): String = "★ " + ratingNumber(r)
}

/** Nom d'un genre dans la langue de l'appli, dans un composable. */
@Composable
fun genreLabel(code: String): String {
    val ctx = LocalContext.current
    return remember(code, ctx) { Labels.genre(ctx, code) }
}

/** Durée d'un film ou d'un épisode : « 1 h 05 », « 45 min » ; null sous une minute. */
@Composable
fun runtimeLabel(sec: Double?): String? = Labels.runtime(LocalContext.current, sec)

/** Taille d'un fichier dans les unités de la langue du téléphone (« 1,4 Go », « 1.4 GB »). */
@Composable
fun sizeLabel(bytes: Long): String = Formatter.formatShortFileSize(LocalContext.current, bytes)

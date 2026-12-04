package com.rollandostudio.universaltvcast.ui

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.rollandostudio.universaltvcast.uicommon.R

/** Les libellés communs au téléphone et à la télé : une seule façon de nommer un genre ou d'écrire une durée. */
object Labels {
    /** Nom d'un genre dans la langue de l'appli (« Comedy », « Sci-Fi » → « Comédie », « Science-fiction ») ; inconnu : tel quel. */
    fun genre(ctx: Context, code: String): String {
        val id = ctx.resources.getIdentifier("genre_" + code.replace("-", "").replace(" ", "").lowercase(), "string", ctx.packageName)
        return if (id != 0) ctx.getString(id) else code
    }
}

/** Nom d'un genre dans la langue de l'appli, dans un composable. */
@Composable
fun genreLabel(code: String): String {
    val ctx = LocalContext.current
    return remember(code, ctx) { Labels.genre(ctx, code) }
}

/** Durée d'un film ou d'un épisode : « 1 h 05 », « 45 min » ; null sous une minute. */
@Composable
fun runtimeLabel(sec: Double?): String? {
    val m = ((sec ?: return null) / 60).toInt()
    if (m < 1) return null
    return if (m >= 60) stringResource(R.string.detail_hm, m / 60, m % 60) else stringResource(R.string.detail_m, m)
}

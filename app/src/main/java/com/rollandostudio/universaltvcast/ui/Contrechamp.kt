package com.rollandostudio.universaltvcast.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.RateReview
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.clickable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import com.rollandostudio.universaltvcast.R
import com.rollandostudio.universaltvcast.data.Available
import com.rollandostudio.universaltvcast.data.Callers

// Le lien avec Contrechamp, autre appli du studio (avis et notes sur les films et séries) : dans les deux sens.

/**
 * La fiche d'un titre demandé par Contrechamp (lien « universaltvcast://title/… ») : la même que depuis l'accueil
 * ([detailOf]), par-dessus l'écran en cours. Une série d'un service ouvre ses épisodes comme sur l'accueil.
 */
@Composable
internal fun LinkedTitle() {
    val item by Nav.openTitle.collectAsState()
    var vodSeries by remember { mutableStateOf<VodItem?>(null) }
    val d = remember(item) { item?.let { detailOf(it) { v -> vodSeries = VodItem(v.account, null, v.series) } } }
    // Un autre lien pendant qu'une fiche est ouverte : une fiche neuve (son état ne passe pas de l'une à l'autre).
    d?.let { key(it) { DetailSheet(it) { Nav.openTitle.value = null } } }
    vodSeries?.series?.let { sr -> SeriesSheet(vodSeries!!.account, sr, onDismiss = { vodSeries = null }, onPlayed = { vodSeries = null }) }
}

/**
 * « Voir dans Contrechamp » : avis et notes du film ou de la série [id]. Seulement si Contrechamp est installé
 * (décision de Guillaume : pas de promo sur la fiche ; pour ceux qui ne l'ont pas, une ligne dans « À propos »).
 * Le nom « Contrechamp » ne se traduit pas.
 */
@Composable
internal fun ContrechampRow(type: Available.Type, id: Int, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val installed = remember { Callers.installed(ctx) }
    if (!installed) return
    SettingRow(
        title = stringResource(R.string.contrechamp_see),
        sub = stringResource(R.string.contrechamp_reviews),
        icon = Icons.Rounded.RateReview,
        modifier = modifier,
        onClick = { openContrechamp(ctx, type, id) },
    )
}

/** « À propos » : « Par les mêmes développeurs · Contrechamp », discret ; ouvre l'appli, sinon sa page du Play Store. */
@Composable
internal fun ContrechampAbout(modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    Text(
        stringResource(R.string.contrechamp_same_devs) + " · Contrechamp",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier.clickable(role = Role.Button) {
            val launch = ctx.packageManager.getLaunchIntentForPackage(Callers.CONTRECHAMP)
            runCatching { ctx.startActivity(launch ?: Intent(Intent.ACTION_VIEW, Uri.parse(CONTRECHAMP_STORE))) }
        },
    )
}

private const val CONTRECHAMP_STORE = "https://play.google.com/store/apps/details?id=${Callers.CONTRECHAMP}"

/** Ouvre le titre dans Contrechamp (`contrechamp://media/{type}/{tmdbId}`), sinon sa page du Play Store. */
internal fun openContrechamp(ctx: Context, type: Available.Type, id: Int) {
    val open = Intent(Intent.ACTION_VIEW, Uri.parse("contrechamp://media/${type.word}/$id")).setPackage(Callers.CONTRECHAMP)
    try {
        ctx.startActivity(open)
    } catch (e: ActivityNotFoundException) {
        runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(CONTRECHAMP_STORE))) }
    }
}

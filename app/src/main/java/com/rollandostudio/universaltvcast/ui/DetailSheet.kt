package com.rollandostudio.universaltvcast.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rollandostudio.universaltvcast.R
import com.rollandostudio.universaltvcast.lan.Catalog
import com.rollandostudio.universaltvcast.lan.LanStore

/**
 * Ce que montre la fiche d'un film ou d'une série. [watchUrl] : vidéo du réseau (reprise, « vu ») ; [lookup] : titre
 * et année à chercher dans l'annuaire pour le résumé, la durée et les genres qui manquent.
 */
internal data class Detail(
    val title: String,
    val year: Int? = null,
    val image: String? = null,
    val logo: String? = null,
    val genres: List<String> = emptyList(),
    val durationSec: Double? = null,
    /** Note sur 10 (encadré sur l'image ; la source, TMDB, est citée dans « À propos »). */
    val rating: Double? = null,
    val plot: String? = null,
    val series: Boolean = false,
    val watchUrl: String? = null,
    val lookup: Pair<String, Int?>? = null,
    /** Lire le film. Série : sans [seriesPlay], ouvre les épisodes. */
    val onPlay: () -> Unit,
    /** Série : saisons, épisodes, épisode à lancer ; donné tout de suite, ou chargé à l'ouverture ([loadSeries]). */
    val seriesInfo: SeriesInfo? = null,
    val loadSeries: (suspend () -> SeriesInfo?)? = null,
    /** Série : la liste des épisodes (bouton « Épisodes »). */
    val onEpisodes: (() -> Unit)? = null,
    /** Vidéo du NAS (film) ou série du NAS : bouton « Télécharger » (pour la regarder sans réseau). */
    val dlItem: com.rollandostudio.universaltvcast.lan.Videotheque.Item? = null,
    val dlTile: com.rollandostudio.universaltvcast.lan.Videotheque.Tile? = null,
)

/** Une série vue de la fiche : [next] épisode à lancer (saison, épisode), [resume] s'il est commencé, [started] si on a déjà vu un épisode. */
internal data class SeriesInfo(val seasons: Int, val episodes: Int, val avgSec: Double?, val next: Pair<Int, Int>?,
                               val resume: Boolean, val started: Boolean, val play: () -> Unit)

/**
 * Fiche rapide d'un film ou d'une série : une fenêtre qui monte du bas (la moitié de l'écran au plus), l'image et le
 * titre, l'année, la durée, les genres, le résumé, et un grand bouton « Lire » (ou « Reprendre à … ») sous le pouce.
 * Note de l'annuaire. Pour une vidéo du réseau : « vu / pas vu ».
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DetailSheet(d: Detail, onDismiss: () -> Unit) {
    val c = MaterialTheme.colorScheme
    // L'annuaire (TMDB) : demandé à l'ouverture ; [looked] quand la réponse est là (ou qu'il n'y a rien à demander).
    var looked by remember(d) { mutableStateOf(d.lookup == null) }
    val extra by produceState<Catalog.Overview?>(null, d) {
        value = d.lookup?.let { (t, y) -> runCatching { Catalog.overview(t, y, d.series) }.getOrNull() }
        looked = true
    }
    val watched by LanStore.watched.collectAsState()
    val si by produceState(d.seriesInfo, d) { d.loadSeries?.let { l -> runCatching { l() }.getOrNull()?.let { value = it } } }
    val w = d.watchUrl?.let { watched[it] }
    val year = d.year ?: extra?.year
    val genres = d.genres.ifEmpty { extra?.genres.orEmpty() }.take(3).map { genreLabel(it) }
    // Série : saisons, épisodes, durée moyenne d'un épisode (celle du serveur, sinon celle de l'annuaire).
    // Ce qu'on a peut n'être qu'une partie de la série (3 épisodes de Game of Thrones sur le NAS) : on montre la série
    // entière d'après l'annuaire, et combien d'épisodes sont là (« 8 saisons · 73 épisodes (3 disponibles) »).
    val seriesMeta = si?.let { info ->
        val avg = info.avgSec?.let { (it / 60).toInt() }
        val allEps = extra?.episodes?.takeIf { it > info.episodes }
        val allSeasons = extra?.seasons?.takeIf { allEps != null && it >= info.seasons } ?: info.seasons
        listOfNotNull(androidx.compose.ui.res.pluralStringResource(R.plurals.lan_seasons, allSeasons, allSeasons),
            if (allEps == null) androidx.compose.ui.res.pluralStringResource(R.plurals.lan_episodes, info.episodes, info.episodes)
            else androidx.compose.ui.res.pluralStringResource(R.plurals.lan_episodes, allEps, allEps) + " (" +
                androidx.compose.ui.res.pluralStringResource(R.plurals.detail_available, info.episodes, info.episodes) + ")",
            avg?.let { stringResource(R.string.detail_avg, it) } ?: extra?.runtime?.let { "≈ $it" })
    }
    val duration = if (d.series) null else d.durationSec?.takeIf { it > 60 }?.let { s ->
        val m = (s / 60).toInt(); if (m >= 60) stringResource(R.string.detail_hm, m / 60, m % 60) else stringResource(R.string.detail_m, m)
    } ?: extra?.runtime
    // Résumé de l'annuaire d'abord (dans la langue du téléphone) ; celui de la source (souvent en anglais) sinon, et
    // seulement une fois l'annuaire répondu, pour ne pas voir un texte anglais remplacé sous les yeux.
    val plot = extra?.description?.takeIf { it.isNotBlank() } ?: d.plot?.takeIf { it.isNotBlank() && looked }
    // Titre dans la langue du téléphone ; s'il diffère, le logo (le titre d'origine dessiné) n'est pas montré.
    val title = extra?.title ?: d.title
    val logo = d.logo?.takeIf { extra?.title == null || extra?.title.equals(d.title, ignoreCase = true) }
    val rating = (d.rating ?: extra?.rating)?.let { if (it > 10) it / 10 else it }?.takeIf { it > 0 }
    // Sur l'image, sous le titre : année, puis la durée (film) ou les saisons (série).
    val onImage = (listOfNotNull(year?.toString()) + listOfNotNull(if (d.series) seriesMeta?.firstOrNull() else duration)).joinToString("  ·  ")
    var open by remember { mutableStateOf(false) }
    val maxH = (LocalConfiguration.current.screenHeightDp * 0.62f).dp
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        dragHandle = null) {
        // Hauteur fixe : le résumé qui arrive après l'ouverture (annuaire en ligne) ne la fait pas grandir, ce qui
        // laissait la fiche à moitié ouverte, les boutons hors de l'écran.
        Column(Modifier.height(maxH).navigationBarsPadding()) {
            // L'image, assombrie en bas, avec le logo du titre (ou le titre écrit) par-dessus.
            Box(Modifier.fillMaxWidth().height(170.dp).background(c.surfaceContainerHigh)) {
                RemoteImage(d.image, Modifier.fillMaxWidth().height(170.dp))
                Box(Modifier.fillMaxWidth().height(170.dp).background(Brush.verticalGradient(0.35f to Color.Transparent, 1f to c.surfaceContainerLow)))
                Column(Modifier.align(Alignment.BottomStart).padding(horizontal = 18.dp, vertical = 10.dp)) {
                    var logoOk by remember(logo) { mutableStateOf(false) }
                    if (logo != null) RemoteImage(logo, Modifier.height(if (logoOk) 54.dp else 0.dp).width(220.dp),
                        contentScale = androidx.compose.ui.layout.ContentScale.Fit, alignment = Alignment.BottomStart, onState = { logoOk = it })
                    if (!logoOk || logo == null) Text(title, style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold,
                        shadow = androidx.compose.ui.graphics.Shadow(Color.Black.copy(alpha = 0.6f), blurRadius = 12f)), maxLines = 2,
                        overflow = TextOverflow.Ellipsis)
                    // Sous le titre, sur l'image : l'année et la durée (ou les saisons), en petit.
                    if (onImage.isNotEmpty()) Text(onImage, style = MaterialTheme.typography.labelLarge.copy(
                        shadow = androidx.compose.ui.graphics.Shadow(Color.Black.copy(alpha = 0.7f), blurRadius = 10f)),
                        color = c.onSurface.copy(alpha = 0.85f), modifier = Modifier.padding(top = 2.dp))
                }
                // La note, dans un petit encadré en haut à droite de l'image (elle vient de l'annuaire, cité dans « À propos »).
                if (rating != null) Row(Modifier.align(Alignment.TopEnd).padding(12.dp).clip(RoundedCornerShape(10.dp))
                    .background(Color.Black.copy(alpha = 0.55f)).padding(horizontal = 9.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Star, null, tint = Color(0xFFFFC94D), modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(String.format(java.util.Locale.getDefault(), "%.1f", rating), style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = Color.White)
                }
            }
            Column(Modifier.padding(horizontal = 18.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                // Sous l'image : les épisodes de la série, puis les genres ; le reste est déjà sur l'image.
                val meta = (seriesMeta.orEmpty().drop(1) + listOfNotNull(genres.joinToString(", ").ifEmpty { null })).joinToString("  ·  ")
                if (meta.isNotEmpty()) Text(meta, style = MaterialTheme.typography.labelLarge, color = c.onSurfaceVariant)
                // Résumé : quatre lignes, le reste d'un toucher.
                if (plot != null) Text(plot, style = MaterialTheme.typography.bodyMedium, maxLines = if (open) 30 else 4,
                    overflow = TextOverflow.Ellipsis, modifier = Modifier.clickable { open = !open })
            }
            Spacer(Modifier.weight(1f))
            // Le bouton sous le pouce : grand, en bas de la fiche.
            Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                // Série : on lance l'épisode qui va bien (le premier, celui en cours, ou le suivant) ; la liste est à côté.
                val info = si
                // Film : le bouton ▶ seul (« Lire » ne tenait pas à côté de « Marquer vu » et du téléchargement).
                val iconOnly = !d.series
                Button(onClick = { onDismiss(); info?.play?.invoke() ?: d.onPlay() }, modifier = Modifier.weight(1f).height(58.dp),
                    shape = RoundedCornerShape(18.dp)) {
                    val resume = w?.progress?.let { (w.pos / 60).toInt() }
                    if (iconOnly) Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Rounded.PlayArrow, if (resume != null && resume >= 1) stringResource(R.string.detail_resume, resume)
                            else stringResource(R.string.detail_play), Modifier.size(34.dp))
                        // Déjà commencé : une petite barre dit où la lecture reprendra.
                        w?.progress?.let { p ->
                            androidx.compose.material3.LinearProgressIndicator(progress = { p }, modifier = Modifier.width(44.dp).height(3.dp),
                                color = c.onPrimary, trackColor = c.onPrimary.copy(alpha = 0.3f), drawStopIndicator = {})
                        }
                    } else Icon(if (d.series && info == null) Icons.Rounded.VideoLibrary else Icons.Rounded.PlayArrow, null, Modifier.size(26.dp))
                    val n = info?.next
                    if (!iconOnly) Spacer(Modifier.width(8.dp))
                    if (!iconOnly) Text(when {
                        d.series && n != null && info.resume -> stringResource(R.string.detail_resume_ep, n.first, n.second)
                        d.series && n != null && info.started -> stringResource(R.string.detail_next_ep, n.first, n.second)
                        d.series && n != null -> stringResource(R.string.detail_play_ep, n.first, n.second)
                        d.series -> stringResource(R.string.detail_episodes)
                        resume != null && resume >= 1 -> stringResource(R.string.detail_resume, resume)
                        else -> stringResource(R.string.detail_play)
                    }, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                }
                if (d.series && d.onEpisodes != null && info != null) {
                    OutlinedButton(onClick = { onDismiss(); d.onEpisodes.invoke() }, modifier = Modifier.height(58.dp), shape = RoundedCornerShape(18.dp)) {
                        Icon(Icons.Rounded.VideoLibrary, null, tint = c.onSurfaceVariant)
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.detail_ep_list))
                    }
                }
                if (d.watchUrl != null && !d.series) {
                    val seen = w?.finished == true
                    OutlinedButton(onClick = {
                        if (seen) LanStore.unmark(d.watchUrl) else LanStore.finished(d.watchUrl)
                    }, modifier = Modifier.height(58.dp), shape = RoundedCornerShape(18.dp)) {
                        Icon(if (seen) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked, null,
                            tint = if (seen) c.primary else c.onSurfaceVariant)
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(if (seen) R.string.detail_seen else R.string.detail_mark_seen))
                    }
                }
                // Garder sur le téléphone : le film, ou (série) le prochain épisode et la suite de la saison.
                val scopes = d.dlTile?.let { seriesScopes(it, com.rollandostudio.universaltvcast.lan.Videotheque.nextEpisode(it, watched)) }
                    ?: d.dlItem?.let { dlReqOf(it) }?.let { listOf(DlScope(null, listOf(it))) }.orEmpty()
                DownloadButton(scopes)
            }
        }
    }
}

package com.rollandostudio.universaltvcast.tv

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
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
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rollandostudio.universaltvcast.cast.Media
import com.rollandostudio.universaltvcast.data.HomeFeed
import com.rollandostudio.universaltvcast.data.Xtream
import com.rollandostudio.universaltvcast.lan.Catalog
import com.rollandostudio.universaltvcast.lan.LanStore
import com.rollandostudio.universaltvcast.lan.Videotheque

/**
 * La fiche d'un film ou d'une série, sur la télé : la même que la petite fiche du téléphone, en grand. Le fond à
 * droite, le titre, l'année, la durée, la note, les genres, le résumé (dans la langue de la télé, d'après TMDB), et
 * le bouton « Lire » déjà sélectionné : OK lance tout de suite. Série : saisons et épisodes de la série entière, et
 * combien sont là (« 73 épisodes (3 disponibles) ») ; le bouton lance l'épisode où l'on en est ; « Épisodes » ouvre
 * le dossier. Film du réseau : « Vu / Marquer comme vu ».
 */
@Composable
fun DetailScreen(s: Screen.Detail) {
    val i = s.item
    val ctx = LocalContext.current
    val c = MaterialTheme.colorScheme
    val watched by LanStore.watched.collectAsState()
    val lib = i as? HomeFeed.Lib
    val vod = i as? HomeFeed.Vod
    val movie = lib?.tile?.movie
    val firstEp = lib?.tile?.episodes?.firstOrNull()
    val series = (lib != null && movie == null) || vod?.series != null
    val parsed = remember(i) { Catalog.parse(i.title) }
    // L'annuaire se cherche avec le titre tiré du fichier (le titre affiché peut être déjà traduit).
    val lookup: Pair<String, Int?>? = remember(i) {
        if (lib != null) (movie ?: firstEp)?.takeIf { it.known }?.let { f -> Catalog.parse(f.name).let { p -> p.title to (movie?.year ?: p.year) } }
        else parsed.title.takeIf { it.isNotBlank() }?.let { it to (vod?.movie?.year ?: parsed.year) }
    }
    var looked by remember(i) { mutableStateOf(lookup == null) }
    val extra by produceState<Catalog.Overview?>(null, i) {
        value = lookup?.let { (t, y) -> runCatching { Catalog.overview(t, y, series) }.getOrNull() }
        looked = true
    }
    // Série d'un service : ses épisodes, demandés au service (pour lancer le premier).
    val vodEps by produceState<Pair<Xtream.SeriesInfo, List<Media>>?>(null, i) {
        val sr = vod?.series ?: return@produceState
        value = runCatching { Xtream.seriesInfo(vod.account, sr).let { si -> si to Xtream.episodeMedias(vod.account, sr, si) } }.getOrNull()
            ?.takeIf { it.first.episodes.isNotEmpty() && it.second.isNotEmpty() }
    }

    val title = extra?.title ?: if (vod != null) parsed.title.ifBlank { i.title } else i.title
    val image = (movie ?: firstEp)?.let { it.backdrop ?: it.poster } ?: extra?.backdrop ?: i.poster
    val year = movie?.year ?: HomeFeed.year(i) ?: extra?.year
    val durSec = movie?.dur ?: vod?.movie?.durSec?.toDouble()
    val duration = if (series) null else durSec?.takeIf { it > 60 }?.let { sec ->
        val m = (sec / 60).toInt(); if (m >= 60) stringResource(R.string.detail_hm, m / 60, m % 60) else stringResource(R.string.detail_m, m)
    } ?: if (series) null else extra?.runtime
    val rating = (movie?.rating ?: i.rating ?: extra?.rating)?.let { if (it > 10) it / 10 else it }?.takeIf { it > 0 }
    val genres = (movie?.genres ?: firstEp?.genres).orEmpty().ifEmpty { extra?.genres.orEmpty() }.take(3).map { code ->
        val id = ctx.resources.getIdentifier("genre_" + code.replace("-", "").replace(" ", "").lowercase(), "string", ctx.packageName)
        if (id != 0) ctx.getString(id) else code
    }
    // Série : ce qu'on a (saisons, épisodes) et la série entière d'après l'annuaire, sans faire croire qu'elle est courte.
    val have: Pair<Int, Int>? = when {
        lib != null && movie == null -> Videotheque.facts(lib.tile).let { it.seasons to it.episodes }
        vodEps != null -> vodEps!!.first.episodes.let { e -> e.map { it.season }.distinct().size to e.size }
        else -> null
    }
    val avgMin = lib?.tile?.takeIf { movie == null }?.let { Videotheque.facts(it).avgSec }?.let { (it / 60).toInt() }
    val seriesMeta = have?.let { (hs, he) ->
        val allEps = extra?.episodes?.takeIf { it > he }
        val allSeasons = extra?.seasons?.takeIf { allEps != null && it >= hs } ?: hs
        listOfNotNull(pluralStringResource(R.plurals.lan_seasons, allSeasons, allSeasons),
            if (allEps == null) pluralStringResource(R.plurals.lan_episodes, he, he)
            else pluralStringResource(R.plurals.lan_episodes, allEps, allEps) + " (" + pluralStringResource(R.plurals.detail_available, he, he) + ")",
            avgMin?.let { stringResource(R.string.detail_avg, it) } ?: extra?.runtime?.let { "≈ $it" })
    }.orEmpty()
    val meta = (listOfNotNull(year?.toString()) + seriesMeta + listOfNotNull(duration, genres.joinToString(", ").ifEmpty { null }))
        .joinToString("   ·   ")
    // Résumé de l'annuaire (dans la langue de la télé) ; celui de la source sinon, une fois l'annuaire répondu.
    val plot = extra?.description?.takeIf { it.isNotBlank() }
        ?: (vod?.movie?.plot ?: vod?.series?.plot)?.takeIf { it.isNotBlank() && looked }

    // Le bouton principal : ce qu'il lance, et ce qu'il dit.
    val next = lib?.tile?.takeIf { movie == null }?.let { Videotheque.nextEpisode(it, watched) }
    val nextP = next?.let { Catalog.parse(it.name) }
    val w = movie?.let { watched[it.url] }
    val resumeMin = w?.progress?.let { (w.pos / 60).toInt() }?.takeIf { it >= 1 }
    val started = lib?.tile?.episodes.orEmpty().any { watched[it.url]?.let { x -> x.finished || x.progress != null } == true }
    val vodFirst = vodEps?.first?.episodes?.firstOrNull()
    val playLabel = when {
        nextP != null && next?.let { watched[it.url]?.progress } != null -> stringResource(R.string.detail_resume_ep, nextP.season ?: 1, nextP.episode ?: 1)
        nextP != null && started -> stringResource(R.string.detail_next_ep, nextP.season ?: 1, nextP.episode ?: 1)
        nextP != null -> stringResource(R.string.detail_play_ep, nextP.season ?: 1, nextP.episode ?: 1)
        vodFirst != null -> stringResource(R.string.detail_play_ep, vodFirst.season, vodFirst.number)
        resumeMin != null -> stringResource(R.string.detail_resume, resumeMin)
        else -> stringResource(R.string.detail_play)
    }
    val canPlay = !(vod?.series != null && vodEps == null)
    val onPlay = {
        val eps = vodEps
        if (vod?.series != null && eps != null) play(eps.second[0]) else playFeed(i)
    }

    val first = remember { FocusRequester() }
    LaunchedEffect(canPlay) { kotlinx.coroutines.delay(150); runCatching { first.requestFocus() } }
    Box(Modifier.fillMaxSize()) {
        // L'image, encadrée à droite (pas en fond : le texte reste net sur un fond calme).
        if (image != null) Box(Modifier.align(Alignment.CenterEnd).padding(end = 84.dp, bottom = 40.dp).width(360.dp).height(203.dp)
            .clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh)) {
            NetImage(image, Modifier.fillMaxSize(), maxSide = 1280)
        }
        Column(Modifier.align(Alignment.CenterStart).padding(start = 56.dp, bottom = 40.dp).width(if (image != null) 420.dp else 640.dp)) {
            Text(title, style = MaterialTheme.typography.headlineLarge, maxLines = 3, overflow = TextOverflow.Ellipsis)
            // La note dans un petit encadré (elle vient de l'annuaire, cité dans les réglages), puis le reste en une ligne.
            Row(Modifier.padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                if (rating != null) Row(Modifier.padding(end = 14.dp).clip(RoundedCornerShape(10.dp)).background(Color.White.copy(alpha = 0.14f))
                    .padding(horizontal = 10.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Star, null, tint = Color(0xFFFFC94D), modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(String.format(java.util.Locale.getDefault(), "%.1f", rating), style = MaterialTheme.typography.titleSmall, color = Color.White)
                }
                if (meta.isNotEmpty()) Text(meta, style = MaterialTheme.typography.titleMedium, color = c.onSurfaceVariant)
            }
            if (plot != null) Text(plot, style = MaterialTheme.typography.bodyLarge, maxLines = 6, overflow = TextOverflow.Ellipsis,
                color = c.onSurface.copy(alpha = 0.9f), modifier = Modifier.padding(top = 18.dp))
            Row(Modifier.padding(top = 30.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                if (canPlay) MainButton(Icons.Rounded.PlayArrow, playLabel, Modifier.focusRequester(first), onClick = onPlay)
                // Série du réseau : tous les épisodes, rangés par saison (le dossier).
                if (lib != null && movie == null) Videotheque.seriesFolder(lib.tile)?.let { f ->
                    Pill(Icons.Rounded.VideoLibrary, stringResource(R.string.detail_ep_list), if (canPlay) Modifier else Modifier.focusRequester(first)) {
                        TvNav.go(Screen.Folder(f))
                    }
                }
                if (movie != null) {
                    val seen = w?.finished == true
                    Pill(if (seen) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                        stringResource(if (seen) R.string.detail_seen else R.string.detail_mark_seen)) {
                        if (seen) LanStore.progress(movie.url, 0.0, w?.dur ?: 0.0, done = false) else LanStore.finished(movie.url)
                    }
                }
            }
        }
    }
}

/** Le grand bouton de la fiche, à la couleur de l'appli (« Lire »). */
@Composable
private fun MainButton(icon: ImageVector, label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Row(modifier.height(52.dp).tvSelectable(corner = 26.dp, scale = 1.06f, onClick = onClick).clip(RoundedCornerShape(26.dp))
        .background(c.primary).padding(horizontal = 26.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = c.onPrimary, modifier = Modifier.size(26.dp))
        Spacer(Modifier.width(10.dp))
        Text(label, color = c.onPrimary, style = MaterialTheme.typography.titleMedium, maxLines = 1)
    }
}

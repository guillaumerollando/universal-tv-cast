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
import kotlinx.coroutines.launch
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.ui.graphics.Brush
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
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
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
    // Ce que la fiche ajoute (accroche, bande-annonce, âge conseillé, distribution), d'après l'annuaire.
    val more by produceState<com.rollandostudio.universaltvcast.lan.Tmdb.Extras?>(null, i) {
        val (t, y) = lookup ?: return@produceState
        value = runCatching { com.rollandostudio.universaltvcast.lan.Tmdb.find(t, y, series)?.let { com.rollandostudio.universaltvcast.lan.Tmdb.extras(it.id, series) } }.getOrNull()
    }
    // Série d'un service : ses épisodes, demandés au service (pour lancer le premier).
    val vodEps by produceState<Pair<Xtream.SeriesInfo, List<Media>>?>(null, i) {
        val sr = vod?.series ?: return@produceState
        value = runCatching { Xtream.seriesInfo(vod.account, sr).let { si -> si to Xtream.episodeMedias(vod.account, sr, si) } }.getOrNull()
            ?.takeIf { it.first.episodes.isNotEmpty() && it.second.isNotEmpty() }
    }

    val title = extra?.title ?: if (vod != null) parsed.title.ifBlank { i.title } else i.title
    // Image horizontale seulement (jamais une affiche verticale étirée), comme le bandeau de l'accueil.
    val image = (movie ?: firstEp)?.backdrop ?: vod?.movie?.backdrop ?: extra?.backdrop ?: lookup?.let { (t, y) -> bannerBackdrop(t, y, series) }
    val year = movie?.year ?: HomeFeed.year(i) ?: extra?.year
    val durSec = movie?.dur ?: vod?.movie?.durSec?.toDouble()
    val duration = if (series) null else durSec?.takeIf { it > 60 }?.let { sec ->
        val m = (sec / 60).toInt(); if (m >= 60) stringResource(R.string.detail_hm, m / 60, m % 60) else stringResource(R.string.detail_m, m)
    } ?: if (series) null else extra?.runtime
    val rating = (movie?.rating ?: i.rating ?: extra?.rating)?.let { if (it > 10) it / 10 else it }?.takeIf { it > 0 }
    val genres = (movie?.genres ?: firstEp?.genres).orEmpty().ifEmpty { extra?.genres.orEmpty() }.take(2).map { code ->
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
    // Série : ses épisodes, pour la rangée façon Netflix (titres, images et résumés de l'annuaire, saison par saison).
    val tvId by produceState<Int?>(null, i) {
        if (!series) return@produceState
        val (t, y) = lookup ?: return@produceState
        value = runCatching { com.rollandostudio.universaltvcast.lan.Tmdb.find(t, y, true)?.id }.getOrNull()
    }
    val libEps = remember(i) { lib?.tile?.takeIf { movie == null }?.let { Videotheque.episodes(it) }.orEmpty() }
    val tmdbEps = remember(i) { androidx.compose.runtime.mutableStateMapOf<Int, Map<Int, com.rollandostudio.universaltvcast.lan.Tmdb.Ep>>() }
    LaunchedEffect(tvId, vodEps) {
        val id = tvId ?: return@LaunchedEffect
        val seasons = (libEps.map { Catalog.parse(it.name).season ?: 1 } + vodEps?.first?.episodes.orEmpty().map { it.season }).distinct()
        seasons.forEach { s -> if (s !in tmdbEps) tmdbEps[s] = com.rollandostudio.universaltvcast.lan.Tmdb.season(id, s) }
    }
    val cards: List<EpisodeCard> = if (lib != null) libEps.mapIndexed { k, e ->
        val p = Catalog.parse(e.name); val sn = p.season ?: 1; val n = p.episode ?: (k + 1)
        val t = tmdbEps[sn]?.get(n); val wt = watched[e.url]
        EpisodeCard(sn, n, t?.name, t?.still, t?.overview, e.dur ?: t?.runtime?.let { it * 60.0 }, wt?.progress, wt?.finished == true) {
            val tile = lib.tile
            Videotheque.playEpisodes(tile, e)?.let { (list, at, d) -> list.getOrNull(at)?.let { m -> LanStore.remember(m, d); play(m) } }
        }
    } else vodEps?.let { (si, medias) -> si.episodes.mapIndexedNotNull { k, ep ->
        val t = tmdbEps[ep.season]?.get(ep.number)
        val m = medias.getOrNull(k) ?: return@mapIndexedNotNull null
        EpisodeCard(ep.season, ep.number, ep.title.takeIf { it.isNotBlank() && !it.contains(i.title, true) } ?: t?.name, ep.image ?: t?.still,
            ep.plot?.takeIf { it.isNotBlank() } ?: t?.overview, t?.runtime?.let { it * 60.0 }, null, false) { play(m) }
    } }.orEmpty()
    val nextCard = lib?.tile?.let { Videotheque.nextEpisode(it, watched) }?.let { e -> Catalog.parse(e.name).let { p ->
        cards.firstOrNull { it.season == (p.season ?: 1) && it.number == p.episode } } } ?: cards.firstOrNull()

    val canPlay = !(vod?.series != null && vodEps == null)
    val onPlay = {
        val eps = vodEps
        if (vod?.series != null && eps != null) play(eps.second[0]) else playFeed(i)
    }

    val first = remember { FocusRequester() }
    LaunchedEffect(canPlay) { kotlinx.coroutines.delay(150); runCatching { first.requestFocus() } }
    Box(Modifier.fillMaxSize()) {
        // Le fond du bandeau de l'accueil, tel quel : en ouvrant le film, l'image reste où elle était.
        Banner(image)
        // La page défile quand la sélection descend vers les épisodes (série) ; le fond reste en place.
        androidx.compose.runtime.CompositionLocalProvider(androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides ScrollWhenHidden) {
        val scroll = androidx.compose.foundation.rememberScrollState()
        val scope = androidx.compose.runtime.rememberCoroutineScope()
        Column(Modifier.fillMaxSize().verticalScroll(scroll)) {
        Column(Modifier.padding(start = 40.dp, top = 54.dp).width(500.dp)) {
            TitleArt(title, (movie ?: firstEp)?.logo ?: extra?.logo)
            // La note dans un petit encadré (elle vient de l'annuaire, cité dans les réglages), puis le reste en une ligne.
            Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                if (rating != null) Row(Modifier.padding(end = 14.dp).clip(RoundedCornerShape(10.dp)).background(Color.White.copy(alpha = 0.14f))
                    .padding(horizontal = 10.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Star, null, tint = Color(0xFFFFC94D), modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(String.format(java.util.Locale.getDefault(), "%.1f", rating), style = MaterialTheme.typography.titleSmall, color = Color.White)
                }
                more?.age?.let { AgeBadge(it) }
                if (meta.isNotEmpty()) Text(meta, style = MaterialTheme.typography.titleMedium, color = c.onSurfaceVariant, maxLines = 2)
            }
            more?.tagline?.let { Text(it, style = MaterialTheme.typography.titleMedium.copy(fontStyle = androidx.compose.ui.text.font.FontStyle.Italic),
                color = c.onSurface.copy(alpha = 0.85f), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 16.dp)) }
            if (plot != null) Text(plot, style = MaterialTheme.typography.bodyLarge, maxLines = if (more?.cast.isNullOrEmpty() && cards.isEmpty()) 5 else 3, overflow = TextOverflow.Ellipsis,
                color = c.onSurface.copy(alpha = 0.9f), modifier = Modifier.padding(top = 18.dp))
            // Revenir sur les boutons remonte la fiche tout en haut (titre et infos de nouveau visibles).
            Row(Modifier.padding(top = 30.dp).onFocusChanged { if (it.hasFocus && scroll.value > 0) scope.launch { scroll.animateScrollTo(0) } },
                horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                if (canPlay) MainButton(Icons.Rounded.PlayArrow, playLabel, Modifier.focusRequester(first), onClick = onPlay)
                // Série du réseau sans épisodes reconnus : le dossier de ses saisons (sinon, la rangée des épisodes dessous).
                if (lib != null && movie == null && cards.isEmpty()) Videotheque.seriesFolder(lib.tile)?.let { f ->
                    Pill(Icons.Rounded.VideoLibrary, stringResource(R.string.detail_ep_list), if (canPlay) Modifier else Modifier.focusRequester(first)) {
                        TvNav.go(Screen.Folder(f))
                    }
                }
                // Bande-annonce : dans l'appli YouTube de la télé (ou le navigateur, sinon).
                more?.trailer?.takeIf { canOpenTrailer(ctx, it) }?.let { key -> Pill(Icons.Rounded.Movie, stringResource(R.string.tv_trailer)) { openTrailer(ctx, key) } }
                if (movie != null) {
                    val seen = w?.finished == true
                    Pill(if (seen) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                        stringResource(if (seen) R.string.detail_seen else R.string.detail_mark_seen)) {
                        if (seen) LanStore.progress(movie.url, 0.0, w?.dur ?: 0.0, done = false) else LanStore.finished(movie.url)
                    }
                }
            }
        }
            if (cards.isNotEmpty()) SeriesEpisodes(cards, nextCard, Modifier.padding(top = 34.dp))
            // Distribution : réalisation ou création d'abord, puis les premiers rôles (sans sélection : rien à ouvrir).
            more?.cast?.takeIf { it.isNotEmpty() }?.let { cast ->
                Row(Modifier.padding(start = 40.dp, top = 28.dp, bottom = 40.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) { cast.take(7).forEach { CastFace(it) } }
            }
        }
        }
    }
}

/**
 * Défilement de la fiche : rien tant que l'élément sélectionné se voit (sur télé, Compose le place sinon d'office au
 * tiers de l'écran : la fiche s'ouvrait déjà défilée, titre caché) ; en descendant vers les épisodes, juste assez pour
 * voir aussi leur titre et le résumé dessous.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
private object ScrollWhenHidden : androidx.compose.foundation.gestures.BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
        val below = 150 * android.content.res.Resources.getSystem().displayMetrics.density
        val above = 40 * android.content.res.Resources.getSystem().displayMetrics.density
        return when {
            offset < 0 -> offset - above
            offset + size + below > containerSize -> offset + size + below - containerSize
            else -> 0f
        }
    }
}

/** Âge conseillé (« 12+ », ou la mention du pays : « PG-13 ») ; rien pour « tous publics ». */
@Composable
private fun AgeBadge(age: String) {
    val label = age.trim().let { a -> if (a.all { it.isDigit() }) "$a+" else a }
    if (label.uppercase() in setOf("U", "TP", "G", "0+", "AL", "ALL", "TV-G", "TV-Y")) return
    Text(label, style = MaterialTheme.typography.titleSmall, color = Color.White, modifier = Modifier.padding(end = 14.dp)
        .border(1.5.dp, Color.White.copy(alpha = 0.7f), RoundedCornerShape(6.dp)).padding(horizontal = 8.dp, vertical = 3.dp))
}

/** Une personne de la distribution : sa photo en rond, son nom (et « Réalisation » ou « Création »). */
@Composable
private fun CastFace(p: com.rollandostudio.universaltvcast.lan.Tmdb.Person) {
    // Pas le nom du personnage (il peut révéler l'intrigue, surtout dans une série) : seulement réalisation ou création.
    val role = when (p.role) { "director" -> stringResource(R.string.tv_director); "creator" -> stringResource(R.string.tv_creator); else -> null }
    Column(Modifier.width(104.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(64.dp).clip(androidx.compose.foundation.shape.CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center) {
            Text(p.name.split(' ').mapNotNull { it.firstOrNull()?.uppercase() }.take(2).joinToString(""), style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            NetImage(p.photo, Modifier.fillMaxSize(), maxSide = 200)
        }
        Text(p.name, style = MaterialTheme.typography.labelLarge, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            modifier = Modifier.padding(top = 6.dp))
        role?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis) }
    }
}

/** La bande-annonce [key] (YouTube) : l'appli YouTube de la télé, sinon le navigateur ; null si la télé n'a ni l'un ni l'autre. */
private fun trailerIntent(ctx: android.content.Context, key: String): android.content.Intent? =
    listOf("vnd.youtube:$key", "https://www.youtube.com/watch?v=$key")
        .map { android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(it)) }
        // Android TV sans navigateur a un faux (« frameworkpackagestubs ») qui dit seulement « pas d'appli » : écarté.
        .firstOrNull { i -> ctx.packageManager.queryIntentActivities(i, 0).any { it.activityInfo.packageName != "com.android.tv.frameworkpackagestubs" } }

private fun canOpenTrailer(ctx: android.content.Context, key: String) = trailerIntent(ctx, key) != null
private fun openTrailer(ctx: android.content.Context, key: String) { trailerIntent(ctx, key)?.let { runCatching { ctx.startActivity(it) } } }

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

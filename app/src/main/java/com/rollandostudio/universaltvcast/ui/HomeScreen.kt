package com.rollandostudio.universaltvcast.ui

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Lan
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rollandostudio.universaltvcast.R
import com.rollandostudio.universaltvcast.browser.Episodes
import com.rollandostudio.universaltvcast.cast.AMBIANCE_COLOR
import com.rollandostudio.universaltvcast.cast.Ambiance
import com.rollandostudio.universaltvcast.cast.TvCast
import com.rollandostudio.universaltvcast.data.Bookmark
import com.rollandostudio.universaltvcast.data.HomeFeed
import com.rollandostudio.universaltvcast.data.Iptv
import com.rollandostudio.universaltvcast.data.IptvStore
import com.rollandostudio.universaltvcast.data.Library
import com.rollandostudio.universaltvcast.data.OpenSources
import com.rollandostudio.universaltvcast.data.Profiles
import com.rollandostudio.universaltvcast.data.Recent
import com.rollandostudio.universaltvcast.data.ResumeItem
import com.rollandostudio.universaltvcast.data.SiteItem
import com.rollandostudio.universaltvcast.data.Supporter
import com.rollandostudio.universaltvcast.data.Xtream
import com.rollandostudio.universaltvcast.data.orderedFavorites
import com.rollandostudio.universaltvcast.data.resumeItems
import com.rollandostudio.universaltvcast.data.siteItems
import com.rollandostudio.universaltvcast.lan.LanStore
import com.rollandostudio.universaltvcast.lan.Videotheque
import kotlinx.coroutines.launch
import androidx.compose.foundation.lazy.grid.items as gridItems
import com.rollandostudio.universaltvcast.core.R as CoreR

@Composable
fun HomeScreen(
    onBrowse: (String?) -> Unit,
    onPickFile: () -> Unit,
    onNetwork: () -> Unit,
    onPickPhotos: () -> Unit,
    onPasteLink: () -> Unit,
) {
    val recents by Library.recents.collectAsState()
    val bookmarks by Library.bookmarks.collectAsState()
    val c = MaterialTheme.colorScheme
    // Profil enfant : son « Reprendre » et la vidéothèque de son âge ; ni favoris, ni chaînes, ni services.
    val profileNow by Profiles.current.collectAsState()
    val profiles by Profiles.all.collectAsState()
    val kid = remember(profileNow, profiles) { Profiles.kid }

    val resume = remember(recents, bookmarks) { resumeItems(recents, bookmarks) }
    val sites = remember(bookmarks) { siteItems(bookmarks) }
    val channels = remember(recents) { recents.filter { it.live } }
    // Carte « Reprendre » en cours de réouverture (sa roue) : lu une fois ici, pas dans chaque carte.
    val resuming by Nav.resuming.collectAsState()
    val folders by LanStore.folders.collectAsState()
    val favChannels by Library.favChannels.collectAsState()
    // « Mes favoris » : un seul ordre pour dossiers du réseau, chaînes et sites ; le dernier ajouté à gauche.
    val order by Library.favOrder.collectAsState()
    // Ambiances favorites (pack soutien) : des favoris comme les autres.
    val presetsAll by Ambiance.presets.collectAsState()
    val packOn by Supporter.unlocked.collectAsState()
    val presets = if (packOn) presetsAll else emptyList()
    val favs = remember(folders, favChannels, sites, order, presets) {
        orderedFavorites(folders, favChannels, sites, presets, order)
    }
    LaunchedEffect(favs) {
        val keys = favs.map { it.first }
        if (keys != order.filter { k -> keys.contains(k) } || order.isEmpty()) Library.setFavOrder(keys)
    }
    val leftLabel = stringResource(R.string.fav_move_left)
    val rightLabel = stringResource(R.string.fav_move_right)
    val favTile: @Composable (Int) -> Unit = { i ->
        fun move(d: Int): () -> Unit = {
            val keys = favs.map { it.first }.toMutableList()
            java.util.Collections.swap(keys, i, i + d)
            Library.setFavOrder(keys)
        }
        val moves = buildList {
            if (i > 0) add(leftLabel to move(-1))
            if (i < favs.size - 1) add(rightLabel to move(1))
        }
        when (val x = favs[i].second) {
            is LanStore.Folder -> FolderTile(x, extraMenu = moves)
            is Library.FavChannel -> FavChannelTile(x, onBrowse, moves)
            is SiteItem -> SiteTile(x, extraMenu = moves, tile = true) { onBrowse(it) }
            is Ambiance.Preset -> PresetTile(x, moves)
        }
    }
    // « Tout voir » : 1 = tout « Reprendre », 2 = tous les favoris.
    var showAll by rememberSaveable { mutableIntStateOf(0) }
    if (showAll == 1 && resume.isNotEmpty() || showAll == 2 && favs.isNotEmpty()) {
        BackHandler { showAll = 0 }
        if (showAll == 1) AllResume(resume, resuming, onBrowse) { showAll = 0 }
        else Column(Modifier.fillMaxSize()) {
            ScreenHeader(stringResource(R.string.home_favorites), onBack = { showAll = 0 })
            // Tous les favoris en grille, mêmes tuiles ; les déplacements s'y animent aussi.
            LazyVerticalGrid(
                columns = GridCells.Adaptive(ChannelTiles.width),
                contentPadding = PaddingValues(start = Tiles.edge, end = Tiles.edge, top = 4.dp, bottom = 16.dp + LocalBottomInset.current),
                horizontalArrangement = Arrangement.spacedBy(Tiles.gap, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(Tiles.gapUnderText),
            ) {
                items(favs.size, key = { favs[it].first }) { i -> Box(Modifier.animateItem()) { favTile(i) } }
            }
        }
        return
    }

    // Abonnement IPTV « Xtream » : ses films et séries en rangées d'affiches, sous les chaînes (comme Netflix).
    val iptvLists by IptvStore.lists.collectAsState()
    val freeFilms by Xtream.freeOn.collectAsState()
    val vodAccounts = remember(iptvLists, freeFilms) { Xtream.accounts(iptvLists, freeFilms) }
    val vodData by produceState(HomeFeed.VodData.EMPTY, vodAccounts) {
        value = if (vodAccounts.isEmpty()) HomeFeed.VodData.EMPTY
            else HomeFeed.vod(vodAccounts)
    }
    val libRoots by Videotheque.roots.collectAsState()
    val hasLib = libRoots.any { it.on }
    // Sources ouvertes ajoutées (PeerTube, Internet Archive) : leurs rangées à elles, sous les films.
    val openOn by OpenSources.on.collectAsState()
    val openRows by produceState(emptyList<OpenSources.Row>(), openOn) {
        value = if (openOn.isEmpty()) emptyList() else OpenSources.homeRows()
    }
    var vodSeries by remember { mutableStateOf<VodItem?>(null) }
    vodSeries?.series?.let { sr -> SeriesSheet(vodSeries!!.account, sr, onDismiss = { vodSeries = null }, onPlayed = { vodSeries = null }) }

    // Habitué (des séries en cours, des sites en favori, un abonnement) : ce qu'il regarde d'abord, les façons de
    // caster en une rangée compacte. Nouveau venu : la présentation et les grandes tuiles.
    if (resume.isNotEmpty() || sites.isNotEmpty() || channels.isNotEmpty() || folders.isNotEmpty() || favChannels.isNotEmpty() || vodAccounts.isNotEmpty() || openOn.isNotEmpty() || presets.isNotEmpty() || hasLib) {
        // « Coller un lien » de la carte des chaînes gratuites : l'accueil remonte jusqu'à la tuile « Lien » et la fait
        // briller, comme pour un nouveau venu (on saura où la trouver la prochaine fois).
        val guideScope = rememberCoroutineScope()
        val linkSpot = remember { BringIntoViewRequester() }
        var showLink by remember { mutableStateOf(false) }
        LaunchedEffect(showLink) { if (showLink) { kotlinx.coroutines.delay(3200); showLink = false } }
        // Autre profil : un autre accueil, vu depuis le haut.
        val homeList = rememberLazyListState()
        LaunchedEffect(profileNow) { homeList.scrollToItem(0) }
        LazyColumn(
            state = homeList,
            contentPadding = PaddingValues(top = 2.dp, bottom = 16.dp + LocalBottomInset.current),
            verticalArrangement = Arrangement.spacedBy(Gaps.section),
        ) {
            // Chaque rubrique : son titre collé à son contenu ; l'espace entre rubriques marque la hiérarchie.
            // Chaque rangée : 8 éléments au plus, puis une tuile « Tout voir » à leur format (comme Netflix, Canal+).
            if (resume.isNotEmpty()) item {
                Column {
                    SectionTitle(stringResource(R.string.home_resume))
                    // Même écart entre cartes que toutes les autres rangées.
                    LazyRow(contentPadding = PaddingValues(horizontal = Tiles.edge), horizontalArrangement = Arrangement.spacedBy(Tiles.gap)) {
                        items(resume.take(ROW_MAX), key = { "r" + it.key }) { r -> ResumeCard(r, resuming, onBrowse) }
                        if (resume.size > ROW_MAX) item(key = "r-all") {
                            SeeAllTile(stringResource(R.string.home_see_all), Modifier.width(RESUME_WIDTH), Radius.row, captioned = true) { showAll = 1 }
                        }
                    }
                }
            }
            // « Mes favoris » juste sous « Reprendre » : dossiers du réseau mis en ★ (NAS, ordinateur), chaînes en ★, sites.
            if (favs.isNotEmpty() && !kid) item {
                Column {
                    SectionTitle(stringResource(if (folders.isEmpty() && favChannels.isEmpty() && presets.isEmpty()) R.string.home_sites else R.string.home_favorites))
                    // Même rangée que les chaînes : tuiles 16:10 serrées ; un favori déplacé glisse à sa nouvelle place.
                    LazyRow(contentPadding = PaddingValues(horizontal = Tiles.edge), horizontalArrangement = Arrangement.spacedBy(Tiles.gap)) {
                        items(minOf(favs.size, ROW_MAX), key = { favs[it].first }) { i -> Box(Modifier.animateItem()) { favTile(i) } }
                        if (favs.size > ROW_MAX) item(key = "f-all") {
                            SeeAllTile(stringResource(R.string.home_see_all), Modifier.width(ChannelTiles.width).aspectRatio(16f / 10f), ChannelTiles.corner) { showAll = 2 }
                        }
                    }
                }
            }
            if (channels.isNotEmpty() && !kid) item {
                Column {
                    SectionTitle(stringResource(R.string.home_channels))
                    LazyRow(contentPadding = PaddingValues(horizontal = Tiles.edge), horizontalArrangement = Arrangement.spacedBy(Tiles.gap)) {
                        items(channels.take(ROW_MAX), key = { "c" + it.key }) { ch -> ChannelTile(ch, favChannels, onBrowse) }
                        // Toujours au bout : toutes les chaînes des listes importées (bien plus que les récentes).
                        item(key = "c-all") {
                            SeeAllTile(stringResource(R.string.home_see_all), Modifier.width(ChannelTiles.width).aspectRatio(16f / 10f), ChannelTiles.corner) {
                                Nav.iptv.value = ""
                            }
                        }
                    }
                }
            }
            // Reprendre, favoris, chaînes (une rangée de petites tuiles), puis le contenu, toutes sources mêlées comme
            // Canal+ : vidéothèque du réseau, films libres, services de chaînes dans les mêmes rangées.
            item(key = "feed") { FeedRows(if (kid) HomeFeed.VodData.EMPTY else vodData) { v -> vodSeries = VodItem(v.account, null, v.series) } }
            // Sources ouvertes (PeerTube, Internet Archive) : une rangée par chaîne ou collection.
            items(if (kid) 0 else openRows.size, key = { "o" + openRows[it].title }) { i ->
                val row = openRows[i]
                Column {
                    SectionTitle(stringResource(row.title))
                    LazyRow(contentPadding = PaddingValues(horizontal = Tiles.edge), horizontalArrangement = Arrangement.spacedBy(Tiles.gap)) {
                        items(row.hits, key = { it.key }) { h -> HitCard(h, Modifier.width(if (h.wide) CARD_WIDE_WIDTH else CARD_WIDTH)) }
                    }
                }
            }
            // Sous le contenu : de quoi choisir ses sources (vidéothèque, films libres, services…), toujours à portée.
            if (hasLib || vodAccounts.isNotEmpty() || openOn.isNotEmpty()) item {
                TextButton(onClick = { Nav.sources.value = true }, modifier = Modifier.padding(start = 8.dp)) {
                    Icon(Icons.Rounded.Tune, null, Modifier.size(Buttons.icon))
                    Spacer(Modifier.width(Buttons.iconGap))
                    Text(stringResource(R.string.sources_change))
                }
            }
            item { Column(Modifier.bringIntoViewRequester(linkSpot)) {
                SectionTitle(stringResource(R.string.home_cast_more))
                CastActionsRow(onBrowse = { onBrowse(null) }, onPickPhotos = onPickPhotos, onNetwork = onNetwork,
                    onPasteLink = { showLink = false; onPasteLink() }, onPickFile = onPickFile, showLists = channels.isEmpty(), highlightLink = showLink)
            } }
            // La découverte continue pas à pas : ce qui n'a pas encore été essayé reste proposé (une liste de chaînes,
            // un site), et disparaît une fois fait. Toujours en bas, même avec des sources : du contenu en plus.
            item {
                val lists by IptvStore.lists.collectAsState()
                // Sites gratuits suggérés tant que l'accueil n'est pas chargé (moins de 6 sites), sauf ceux déjà connus.
                StarterSection(onBrowse = { onBrowse(it) }, onPasteLink = {
                    guideScope.launch { linkSpot.bringIntoView(); showLink = true }
                },
                    showChannels = lists.isEmpty(), showSites = sites.size < 6, known = sites.map { it.host }.toSet())
            }
            // L'astuce reste utile après les premiers essais : en bas de page, discrète.
            item { OtherAppTip() }
        }
        return
    }

    // « Coller un lien » de la carte des chaînes gratuites : on remonte jusqu'à la tuile et on la met en surbrillance,
    // pour montrer où elle se trouve (on la touchera soi-même la prochaine fois).
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var showLinkTile by remember { mutableStateOf(false) }
    LaunchedEffect(showLinkTile) { if (showLinkTile) { kotlinx.coroutines.delay(3200); showLinkTile = false } }
    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(top = 8.dp, bottom = 16.dp + LocalBottomInset.current),
        verticalArrangement = Arrangement.spacedBy(Gaps.section),
    ) {
        item {
            Box(
                Modifier
                    .padding(horizontal = Screen.edge)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(Radius.hero))
                    .background(Brush.linearGradient(listOf(c.primaryContainer, c.secondaryContainer)))
                    .castArcs(c.onPrimaryContainer)
                    .padding(22.dp)
            ) {
                Column {
                    Icon(painterResource(CoreR.drawable.ic_logo), null, Modifier.size(36.dp), tint = c.onPrimaryContainer)
                    Spacer(Modifier.height(10.dp))
                    Text(stringResource(R.string.home_title), style = MaterialTheme.typography.headlineSmall,
                        color = c.onPrimaryContainer, modifier = Modifier.semantics { heading() })
                    Spacer(Modifier.height(4.dp))
                    Text(stringResource(R.string.home_subtitle), style = MaterialTheme.typography.bodyLarge,
                        color = c.onPrimaryContainer.copy(alpha = Alpha.onColorSecondary))
                }
            }
        }

        // Les quatre façons de caster, en grandes tuiles aux couleurs des actions (les mêmes que « Caster autre chose »).
        item {
            Column(Modifier.padding(horizontal = Tiles.edge), verticalArrangement = Arrangement.spacedBy(Tiles.gap)) {
                Row(horizontalArrangement = Arrangement.spacedBy(Tiles.gap)) {
                    BigActionTile(Icons.Rounded.Public, stringResource(R.string.home_browse_tile), stringResource(R.string.home_browse_short), ActionColors.WEB, Modifier.weight(1f)) { onBrowse(null) }
                    BigActionTile(Icons.Rounded.PhotoLibrary, stringResource(CoreR.string.home_photos), stringResource(R.string.home_photos_short), ActionColors.ALBUM, Modifier.weight(1f), onClick = onPickPhotos)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(Tiles.gap)) {
                    BigActionTile(Icons.Rounded.Lan, stringResource(R.string.home_network), stringResource(R.string.home_network_short), ActionColors.NETWORK, Modifier.weight(1f), onClick = onNetwork)
                    BigActionTile(Icons.Rounded.Link, stringResource(R.string.home_link), stringResource(R.string.home_link_short), ActionColors.LINK, Modifier.weight(1f),
                        highlight = showLinkTile, onClick = { showLinkTile = false; onPasteLink() })
                }
            }
        }
        // Les autres sources (listes de chaînes, fichiers) : en tuiles, comme sur l'accueil d'un habitué.
        item {
            LazyRow(contentPadding = PaddingValues(horizontal = Tiles.edge), horizontalArrangement = Arrangement.spacedBy(Tiles.gap)) {
                item { ActionTile(Icons.Rounded.LiveTv, stringResource(R.string.home_lists_tile), ActionColors.LISTS) { Nav.iptv.value = "" } }
                item { ActionTile(Icons.Rounded.FolderOpen, stringResource(R.string.home_files_tile), ActionColors.FILES, onClick = onPickFile) }
                item { AmbianceTile() }
            }
        }

        // Nouveau venu : du contenu gratuit et légal pour essayer l'appli tout de suite.
        item {
            StarterSection(onBrowse = { onBrowse(it) }, onPasteLink = {
                scope.launch { listState.animateScrollToItem(1); showLinkTile = true }
            })
        }

        // Astuce : ouvrir une vidéo depuis une autre appli (« Partager », « Ouvrir avec »).
        item { OtherAppTip() }
        item { Spacer(Modifier.height(16.dp)) }
    }
}

/** « Tout voir » : toutes les séries et vidéos à reprendre, en grille. */
@Composable
private fun AllResume(items: List<ResumeItem>, resuming: String?, onBrowse: (String?) -> Unit, onClose: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        ScreenHeader(stringResource(R.string.home_resume), onBack = onClose)
        LazyVerticalGrid(
            columns = GridCells.Adaptive(160.dp),
            contentPadding = PaddingValues(start = Tiles.edge, end = Tiles.edge, top = 4.dp, bottom = 16.dp + LocalBottomInset.current),
            horizontalArrangement = Arrangement.spacedBy(Tiles.gap),
            verticalArrangement = Arrangement.spacedBy(Tiles.gapUnderText),
        ) {
            gridItems(items, key = { "a" + it.key }) { r -> ResumeCard(r, resuming, onBrowse, Modifier.fillMaxWidth()) }
        }
    }
}

@Composable
private fun ResumeCard(r: ResumeItem, resuming: String?, onBrowse: (String?) -> Unit, modifier: Modifier = Modifier.width(RESUME_WIDTH)) {
    val season = r.season; val episode = r.episode
    val badge = when {
        season != null && episode != null -> stringResource(R.string.resume_season_episode, season, episode)
        episode != null -> stringResource(R.string.bookmark_episode, episode)
        else -> null
    }
    // « Reprendre » n'est pas un lieu de favoris : seulement « Retirer » (série finie, film vu…).
    val menu = listOf(stringResource(if (r.episode != null) R.string.resume_series_done else R.string.resume_remove) to {
        if (r.recent != null) Library.removeRecent(r.key)
        r.bookmark?.let { Library.removeBookmark(it) }; Unit
    })
    PosterCard(
        title = r.title, image = r.image, host = r.host, badge = badge, starred = false,
        onClick = {
            val page = r.openUrl
            // Vidéo trouvée sur un site : son lien a souvent expiré. La page de l'épisode est rouverte en
            // arrière-plan, sa vidéo repérée et lancée là où on s'était arrêté, sans passer par le site (ses pubs,
            // son lecteur). Introuvable : le navigateur montre la page.
            if (page != null) {
                if (Nav.resuming.value == null) { Nav.resuming.value = page; Nav.nextEpisode.value = page }
            } else r.recent?.let {
                // Vidéo du NAS ou de l'ordinateur : vérifiée (appareil allumé ?) avant d'être relancée.
                if (LanStore.isLan(it.url)) { Nav.nextEpisode.value = it.url; return@let }
                playNow(it.toMedia())
            }
        },
        menu = menu, modifier = modifier, progress = r.progress,
        loading = resuming != null && resuming == r.openUrl,
    )
}

/** Chaîne en favori : son logo, ouverte d'un appui (sur son site si elle en vient), retirée par appui long. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FavChannelTile(ch: Library.FavChannel, onBrowse: (String?) -> Unit, extraMenu: List<Pair<String, () -> Unit>> = emptyList()) {
    var rename by remember { mutableStateOf(false) }
    if (rename) RenameDialog(ch.name, onDismiss = { rename = false }) { Library.renameFavChannel(ch.url, it) }
    val menu = listOf(stringResource(R.string.fav_rename) to { rename = true }) + extraMenu +
        listOf(stringResource(R.string.cd_bookmark_remove) to { Library.toggleFavChannel(ch) })
    // La chaîne telle quelle : son logo sur son fond, comme dans « Chaînes ».
    FavTileFrame(ch.name, menu, showLabel = false, onClick = {
        if (ch.page != null) onBrowse(ch.page)
        else playChannel(Iptv.Channel(ch.name, ch.url, ch.logo, headers = ch.headers))
    }) {
        ChannelArt(name = ch.name, logo = ch.logo, streamUrl = ch.url, pad = ChannelTiles.logoPad, modifier = Modifier.matchParentSize())
    }
}

/**
 * Chaîne en direct : son logo (ou son nom sur sa couleur), au format des favoris. Un toucher la relance au direct ;
 * appui long : favori, renommer, retirer.
 */
@Composable
private fun ChannelTile(r: Recent, favChannels: List<Library.FavChannel>, onBrowse: (String?) -> Unit) {
    val name = r.channelName
    var rename by remember { mutableStateOf(false) }
    val renameLabel = stringResource(R.string.channel_rename)
    val fav = favChannels.any { it.url == r.url }
    val menu = listOf(
        stringResource(if (fav) R.string.cd_bookmark_remove else R.string.cd_bookmark_add) to {
            Library.toggleFavChannel(Library.FavChannel(r.url, name, r.poster, r.headers, r.pageUrl?.takeIf { it.startsWith("http") }))
        },
        renameLabel to { rename = true },
        stringResource(R.string.channel_remove) to { Library.removeRecent(r.key) },
    )
    FavTileFrame("$name, ${stringResource(R.string.player_live)}", menu, showLabel = false, onClick = {
        val page = r.pageUrl
        if (page != null && page.startsWith("http")) onBrowse(page)
        else playNow(r.toMedia().copy(startSec = 0.0, title = name))
    }) {
        ChannelArt(name = name, logo = r.poster, streamUrl = r.url, pad = ChannelTiles.logoPad, modifier = Modifier.matchParentSize())
    }
    if (rename) RenameDialog(name, onDismiss = { rename = false }, title = renameLabel,
        label = stringResource(R.string.channel_name)) { Library.renameChannel(r.key, it) }
}


/** Largeur d'une carte « Reprendre » (image 16:9, titre dessous). */
private val RESUME_WIDTH = 220.dp

/** Nombre d'éléments d'une rangée de l'accueil avant la tuile « Tout voir ». */
private const val ROW_MAX = 8


/** Couleur de chaque façon de caster : la même partout (tuiles de l'accueil, grandes tuiles du nouveau venu). */
internal object ActionColors {
    // La palette commune (celle des favoris personnalisés) : couleurs franches, une par façon de caster.
    const val WEB = Palette.BLUE
    const val ALBUM = Palette.PINK
    const val NETWORK = Palette.GREEN
    const val LINK = Palette.ORANGE
    const val LISTS = Palette.VIOLET
    const val FILES = Palette.SLATE
    const val MOVIES = Palette.RED
}

/**
 * « Caster autre chose » : une rangée de tuiles au format des favoris et des chaînes, une couleur par action.
 * [highlightLink] : la tuile « Lien » s'allume (on vient de copier le lien des chaînes gratuites).
 */
@Composable
private fun CastActionsRow(
    onBrowse: () -> Unit, onPickPhotos: () -> Unit, onNetwork: () -> Unit, onPasteLink: () -> Unit, onPickFile: () -> Unit,
    showLists: Boolean, highlightLink: Boolean,
) {
    // Ambiance : gratuite (les idées toutes faites ; le pack soutien ouvre la personnalisation), toujours en deuxième.
    LazyRow(contentPadding = PaddingValues(horizontal = Tiles.edge), horizontalArrangement = Arrangement.spacedBy(Tiles.gap)) {
        // Pas de « Sites web » ici : l'onglet Navigateur est là pour ça (il reste dans les grandes tuiles du nouveau venu).
        item { ActionTile(Icons.Rounded.PhotoLibrary, stringResource(CoreR.string.home_photos), ActionColors.ALBUM, onClick = onPickPhotos) }
        item(key = "amb") { AmbianceTile() }
        // Ambiances favorites, juste après : un toucher et elles partent sur la télé.
        item { ActionTile(Icons.Rounded.Lan, stringResource(R.string.home_network), ActionColors.NETWORK, onClick = onNetwork) }
        item { ActionTile(Icons.Rounded.Link, stringResource(R.string.home_link_tile), ActionColors.LINK, highlight = highlightLink, onClick = onPasteLink) }
        if (showLists) item { ActionTile(Icons.Rounded.LiveTv, stringResource(R.string.home_lists_tile), ActionColors.LISTS) { Nav.iptv.value = "" } }
        item { ActionTile(Icons.Rounded.FolderOpen, stringResource(R.string.home_files_tile), ActionColors.FILES, onClick = onPickFile) }
    }
}

/** Une tuile d'action, au format des favoris : fond à sa couleur, icône et nom en blanc. [locked] : petit cadenas. */
@Composable
private fun ActionTile(icon: ImageVector, label: String, color: Long, highlight: Boolean = false, locked: Boolean = false, onClick: () -> Unit) {
    FavTileFrame(label, emptyList(), onClick, background = favBrush(Color(color)),
        modifier = Modifier.highlightGlow(highlight, ChannelTiles.corner)) {
        Icon(icon, null, tint = Color.White, modifier = Modifier.align(Alignment.Center).padding(bottom = 14.dp).size(24.dp))
        if (locked) Icon(Icons.Rounded.Lock, stringResource(R.string.pack_locked), tint = Color.White.copy(alpha = Alpha.onColorSecondary),
            modifier = Modifier.align(Alignment.TopEnd).padding(6.dp).size(14.dp))
    }
}

/** Une ambiance favorite : sa tuile à la couleur de l'Ambiance ; sans télé choisie, on la choisit d'abord. */
@Composable
private fun PresetTile(p: Ambiance.Preset, extraMenu: List<Pair<String, () -> Unit>> = emptyList()) {
    val A = Ambiance
    var edit by remember { mutableStateOf(false) }
    if (edit) PresetStyleDialog(p) { edit = false }
    // Le nom en entier (sur deux lignes) : c'est lui qui distingue les ambiances. Appui long : personnaliser, déplacer, retirer.
    val menu = listOf(stringResource(R.string.fav_customize) to { edit = true }) + extraMenu +
        listOf(stringResource(R.string.cd_bookmark_remove) to { A.deletePreset(p) })
    FavTileFrame(p.name, menu, onClick = {
        if (TvCast.state.value.renderer == null) { A.applyPreset(p, start = false); Nav.tvs.value = true }
        else { A.applyPreset(p, start = true); Nav.tab.value = Tab.PLAYER }
    }, background = favBrush(Color(p.color ?: AMBIANCE_COLOR)), showLabel = false) {
        Column(Modifier.fillMaxSize().padding(horizontal = 8.dp, vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center) {
            Icon(FolderStyle.icons.firstOrNull { it.first == p.icon }?.second ?: Icons.Rounded.AutoAwesome, null,
                tint = Color.White.copy(alpha = Alpha.onColorSecondary), modifier = Modifier.size(16.dp))
            Spacer(Modifier.height(3.dp))
            Text(p.name, style = AppType.tileLabel.copy(lineHeight = 13.sp),
                color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
        }
    }
}

/** La tuile Ambiance (gratuite : sans le pack soutien, les idées toutes faites ; avec, toute la personnalisation). */
@Composable
private fun AmbianceTile() {
    ActionTile(Icons.Rounded.AutoAwesome, stringResource(CoreR.string.amb_title), AMBIANCE_COLOR) { Nav.ambiance.value = true }
}

/** Grande tuile du nouveau venu : la même couleur que la petite, avec une ligne d'explication. */
@Composable
private fun BigActionTile(icon: ImageVector, title: String, sub: String, color: Long, modifier: Modifier, highlight: Boolean = false, onClick: () -> Unit) {
    Surface(onClick = onClick, shape = RoundedCornerShape(Radius.panel), color = Color.Transparent,
        modifier = modifier.height(118.dp).highlightGlow(highlight, Radius.panel)) {
        Column(Modifier.background(favBrush(Color(color))).padding(16.dp), verticalArrangement = Arrangement.SpaceBetween) {
            IconBadge(icon, color = Color.White)
            Column {
                Text(title, style = MaterialTheme.typography.titleMedium,
                    color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(sub, style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = Alpha.onColorSecondary), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/**
 * « C'est ici » : une lueur ambrée qui pulse autour de la tuile (sans contour), allumée et éteinte en fondu.
 */
private fun Modifier.highlightGlow(highlight: Boolean, corner: Dp): Modifier = composed {
    val c = MaterialTheme.colorScheme
    val level by animateFloatAsState(
        if (highlight) 1f else 0f,
        tween(if (highlight) 450 else 1100, easing = FastOutSlowInEasing),
        label = "repère",
    )
    val pulse = rememberInfiniteTransition(label = "repère")
    val beat by pulse.animateFloat(0.25f, 1f, infiniteRepeatable(
        tween(650), RepeatMode.Reverse), label = "repère")
    val glow = beat * level
    if (level <= 0f) this else this
        .drawBehind {
            val r = size.maxDimension * (0.95f + 0.35f * glow)
            drawCircle(
                Brush.radialGradient(
                    listOf(c.primary.copy(alpha = 0.85f * glow), c.primary.copy(alpha = 0.35f * glow), Color.Transparent),
                    center = center, radius = r,
                ),
                radius = r, center = center,
            )
        }
        .shadow((18 * glow).dp, RoundedCornerShape(corner), clip = false, ambientColor = c.primary, spotColor = c.primary)
}

/** Astuce « Depuis une autre appli » : partager ou « Ouvrir avec » une vidéo vers Universal TV Cast. */
@Composable
private fun OtherAppTip() {
    InfoCard(stringResource(R.string.home_other_title), stringResource(R.string.home_other_body), Icons.AutoMirrored.Rounded.OpenInNew,
        modifier = Modifier.padding(horizontal = Screen.edge))
}

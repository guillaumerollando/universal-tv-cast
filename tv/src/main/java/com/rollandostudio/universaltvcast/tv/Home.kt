package com.rollandostudio.universaltvcast.tv

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.ui.focus.focusRequester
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rollandostudio.universaltvcast.cast.AMBIANCE_COLOR
import com.rollandostudio.universaltvcast.cast.Ambiance
import com.rollandostudio.universaltvcast.cast.Media
import com.rollandostudio.universaltvcast.cast.TvCast
import com.rollandostudio.universaltvcast.data.HomeFeed
import com.rollandostudio.universaltvcast.data.Library
import com.rollandostudio.universaltvcast.data.Recent
import com.rollandostudio.universaltvcast.data.ResumeItem
import com.rollandostudio.universaltvcast.data.Supporter
import com.rollandostudio.universaltvcast.data.Xtream
import com.rollandostudio.universaltvcast.data.orderedFavorites
import com.rollandostudio.universaltvcast.data.resumeItems
import com.rollandostudio.universaltvcast.lan.LanStore
import com.rollandostudio.universaltvcast.lan.Videotheque
import kotlinx.coroutines.launch

/** Le haut de l'écran : titre et infos de l'élément sélectionné (son image, elle, fait l'aura de la vignette). */
data class Hero(val title: String, val sub: String?, val image: String?, val color: Long? = null,
                /** Image horizontale du film (jamais une affiche étirée) : fonds des styles F et G. */
                val backdrop: String? = null)

private const val ROW_MAX = 12

/**
 * L'accueil de la télé : le même que celui du téléphone (Reprendre, Mes favoris, Chaînes, puis les films et séries
 * de toutes les sources), dessiné pour la télécommande. Le haut de l'écran montre l'élément sélectionné.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun HomeScreen() {
    val recents by Library.recents.collectAsState()
    val bookmarks by Library.bookmarks.collectAsState()
    val folders by LanStore.folders.collectAsState()
    val favChannels by Library.favChannels.collectAsState()
    val order by Library.favOrder.collectAsState()
    val presetsAll by Ambiance.presets.collectAsState()
    val packOn by Supporter.unlocked.collectAsState()
    val resume = remember(recents, bookmarks) { resumeItems(recents, bookmarks).filter { it.recent != null } }
    val channels = remember(recents) { recents.filter { it.live } }
    // Pas de navigateur sur la télé : les sites en favori restent sur le téléphone.
    val favs = remember(folders, favChannels, order, presetsAll, packOn) {
        orderedFavorites(folders, favChannels, emptyList(), if (packOn) presetsAll else emptyList(), order)
    }
    val feed = feedRows()

    var hero by remember { mutableStateOf<Hero?>(null) }
    // À l'arrivée sur l'accueil (ou quand le contenu apparaît), la sélection va sur la première vignette.
    val first = remember { androidx.compose.ui.focus.FocusRequester() }
    val hasContent = resume.isNotEmpty() || favs.isNotEmpty() || channels.isNotEmpty() || feed.isNotEmpty()
    // En revenant (lecteur, fiche), la sélection retourne sur la vignette qu'on avait quittée.
    val spot = remember { TvNav.homeSpot }
    val back = remember { androidx.compose.ui.focus.FocusRequester() }
    LaunchedEffect(hasContent) {
        if (!hasContent) return@LaunchedEffect
        kotlinx.coroutines.delay(150)
        if (spot == null || runCatching { back.requestFocus() }.isFailure) runCatching { first.requestFocus() }
    }
    fun f(row: Int, k: Int): Modifier = Modifier
        .onFocusChanged { if (it.isFocused) TvNav.homeSpot = row to k }
        .then(if (spot == row to k) Modifier.focusRequester(back) else if (row == 0 && k == 0) Modifier.focusRequester(first) else Modifier)
    fun startAt(row: Int) = spot?.takeIf { it.first == row }?.second?.let { (it - 1).coerceAtLeast(0) } ?: 0
    val list = rememberLazyListState(initialFirstVisibleItemIndex = spot?.first ?: 0)
    val scope = rememberCoroutineScope()
    // La rangée sélectionnée remonte juste sous le haut de l'écran (voir PinStart : un seul défilement, en douceur).
    fun rowFocused(@Suppress("UNUSED_PARAMETER") i: Int) {}

    Box(Modifier.fillMaxSize()) {
        Cinema(hero)
        if (resume.isEmpty() && favs.isEmpty() && channels.isEmpty() && feed.isEmpty()) {
            Welcome()
            return@Box
        }
        // Les rangées défilent sous le haut de l'écran, qui reste à l'élément sélectionné.
        androidx.compose.runtime.CompositionLocalProvider(androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides PinStart(58f)) {
        LazyColumn(
            state = list,
            // Le haut de la zone des rangées s'efface en fondu : la rangée d'avant disparaît sous le titre sans bord net.
            modifier = Modifier.fillMaxSize().padding(top = 206.dp)
                .graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    drawRect(Brush.verticalGradient(0f to Color.Transparent, 26.dp.toPx() / size.height to Color.Black),
                        blendMode = androidx.compose.ui.graphics.BlendMode.DstIn)
                },
            contentPadding = PaddingValues(top = 6.dp, bottom = 300.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            var idx = 0
            if (resume.isNotEmpty()) { val i = idx++; item(key = "resume") {
                TvRow(stringResource(R.string.home_resume), Modifier.onFocusChanged { if (it.hasFocus) rowFocused(i) }, startAt(i)) {
                    items(resume.take(ROW_MAX).size) { k -> val r = resume[k]; ResumeCard(r, f(i, k), onFocus = { hero = r.hero() }) { openResume(r) } }
                }
            } }
            if (favs.isNotEmpty()) { val i = idx++; item(key = "favs") {
                TvRow(stringResource(R.string.home_favorites), Modifier.onFocusChanged { if (it.hasFocus) rowFocused(i) }, startAt(i)) {
                    items(favs.size) { k -> FavTile(favs[k].second, f(i, k)) { hero = it } }
                }
            } }
            if (channels.isNotEmpty()) { val i = idx++; item(key = "channels") {
                TvRow(stringResource(R.string.home_channels), Modifier.onFocusChanged { if (it.hasFocus) rowFocused(i) }, startAt(i)) {
                    items(channels.take(ROW_MAX).size) { k -> val ch = channels[k]
                        ChannelTile(ch, f(i, k), onFocus = { hero = Hero(ch.channelName, null, null, 0xFF2E5FB8) }) { play(ch.toMedia()) }
                    }
                    item { SeeAllTile(stringResource(R.string.home_see_all)) { TvNav.menu(Screen.Channels) } }
                }
            } }
            feed.forEach { row ->
                val i = idx++
                item(key = row.key) {
                    TvRow(rowTitle(row), Modifier.onFocusChanged { if (it.hasFocus) rowFocused(i) }, startAt(i)) {
                        items(row.items.take(24).size) { k -> val it0 = row.items[k]
                            PosterCard(it0.poster, it0.title, f(i, k), backdrop = it0.hero().backdrop, onFocus = { hero = it0.hero() }) { openFeed(it0) }
                        }
                    }
                }
            }
        }
        }
    }
}

/**
 * Défilement des applis de télé : l'élément sélectionné se cale au début (rangée en haut sous le titre, affiche à
 * gauche de sa rangée) et le reste glisse derrière lui, en douceur. Remplace le défilement par défaut, qui amène
 * seulement l'élément à l'écran (on voyait alors le bas de la rangée d'avant).
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
private class PinStart(private val startDp: Float) : androidx.compose.foundation.gestures.BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float =
        offset - startDp * android.content.res.Resources.getSystem().displayMetrics.density
}

// ------------------------------------------------------------------ haut de l'écran

/** L'image de l'élément sélectionné, à droite, fondue dans le fond ; elle change en fondu enchaîné. */
@Composable
internal fun Cinema(hero: Hero?) {
    // Pas d'image en fond (une affiche verticale étalée sur un écran horizontal ne marche pas : Guillaume) ; le fond
    // de l'appli, avec le même dégradé vert sombre que l'en-tête du téléphone. L'image est dans l'aura de la vignette.
    val bg = MaterialTheme.colorScheme.background
    // Style D (essai) : le haut de l'écran prend doucement la couleur de la sélection, assombrie (jamais d'image).
    val amb = TvLook.ambient.takeIf { TvLook.style == TvLook.Style.D }
    val top by androidx.compose.animation.animateColorAsState(
        amb?.let { androidx.compose.ui.graphics.lerp(Color(0xFF0F1115), it, 0.42f) } ?: Color(0xFF123B37),
        androidx.compose.animation.core.tween(700), label = "ambient")
    // F : l'image horizontale du film en grand, en haut à droite ; G : en fond de tout l'écran, assombrie.
    val st = TvLook.style
    if (st == TvLook.Style.F || st == TvLook.Style.G) androidx.compose.animation.Crossfade(hero?.backdrop, animationSpec = androidx.compose.animation.core.tween(450), label = "backdrop") { b ->
        if (b != null) Box(if (st == TvLook.Style.G) Modifier.fillMaxSize() else Modifier.fillMaxWidth().height(400.dp)) {
            if (st == TvLook.Style.F) {
                NetImage(b, Modifier.align(Alignment.TopEnd).fillMaxHeight().aspectRatio(16f / 9f), maxSide = 1280)
                Box(Modifier.matchParentSize().background(Brush.horizontalGradient(0.32f to bg, 0.62f to bg.copy(alpha = 0.35f), 1f to Color.Transparent)))
                Box(Modifier.matchParentSize().background(Brush.verticalGradient(0.55f to Color.Transparent, 1f to bg)))
            } else {
                NetImage(b, Modifier.fillMaxSize(), maxSide = 1280)
                Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = 0.62f)))
                Box(Modifier.matchParentSize().background(Brush.horizontalGradient(0f to bg.copy(alpha = 0.85f), 0.5f to Color.Transparent)))
            }
        }
    }
    Box(Modifier.fillMaxWidth().height(if (amb != null) 520.dp else 330.dp).background(
        if (st == TvLook.Style.F || st == TvLook.Style.G) Brush.verticalGradient(0f to Color.Transparent, 1f to Color.Transparent)
        else Brush.verticalGradient(0f to top, 1f to bg))) {
        AnimatedContent(hero, transitionSpec = {
            (fadeIn(tween(380, delayMillis = 120)) + slideInVertically(tween(380, delayMillis = 120)) { it / 6 }) togetherWith fadeOut(tween(160))
        }, label = "heroText", modifier = Modifier.padding(start = 40.dp, top = 54.dp, end = 360.dp)) { h ->
            Column {
                if (h == null) {
                    Text("UNIVERSAL", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium.copy(letterSpacing = MaterialTheme.typography.labelMedium.fontSize * 0.35f))
                    Text("TV Cast", style = MaterialTheme.typography.displaySmall)
                } else {
                    Text(h.title, style = MaterialTheme.typography.displaySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    h.sub?.let { Text(it, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp)) }
                }
            }
        }
    }
}

/** Rien encore sur la télé : relier le téléphone, ou commencer tout de suite avec les films libres. */
@Composable
private fun Welcome() {
    val first = remember { androidx.compose.ui.focus.FocusRequester() }
    LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
    Column(Modifier.padding(start = 40.dp, top = 200.dp, end = 300.dp)) {
        Text(stringResource(R.string.tv_empty_title), style = MaterialTheme.typography.headlineMedium)
        Text(stringResource(R.string.tv_empty_body), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 12.dp))
        androidx.compose.foundation.layout.Row(Modifier.padding(top = 28.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Pill(androidx.compose.material.icons.Icons.Rounded.PhoneAndroid, stringResource(R.string.tv_link_phone),
                androidx.compose.ui.Modifier.focusRequester(first)) { TvNav.go(Screen.Link) }
            Pill(Icons.Rounded.Movie, stringResource(R.string.tv_free_films)) { Xtream.setFree(true) }
        }
    }
}

// ------------------------------------------------------------------ rangées et tuiles

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun TvRow(title: String, modifier: Modifier = Modifier, startAt: Int = 0, content: androidx.compose.foundation.lazy.LazyListScope.() -> Unit) {
    val state = rememberLazyListState(initialFirstVisibleItemIndex = startAt)
    var has by remember { mutableStateOf(false) }
    Column(modifier.onFocusChanged { has = it.hasFocus }) {
        Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(start = 40.dp, bottom = 12.dp))
        androidx.compose.runtime.CompositionLocalProvider(LocalRowFocused provides has,
            androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides PinStart(40f)) {
            LazyRow(state = state, contentPadding = PaddingValues(horizontal = 40.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), content = content)
        }
    }
}

@Composable
private fun ResumeCard(r: ResumeItem, modifier: Modifier, onFocus: () -> Unit, onClick: () -> Unit) {
    Column(Modifier.width(220.dp)) {
        AuraCard(r.image, 220.dp, 124.dp, 14.dp, modifier, onFocus = onFocus, onClick = onClick) {
            NetImage(r.image, Modifier.fillMaxSize())
            r.progress?.let { p ->
                Box(Modifier.align(Alignment.BottomStart).padding(10.dp).fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(Color.White.copy(alpha = 0.3f))) {
                    Box(Modifier.fillMaxWidth(p.coerceIn(0f, 1f)).fillMaxHeight().background(MaterialTheme.colorScheme.primary))
                }
            }
        }
        // Le titre garde ses distances avec la vignette, même agrandie par la sélection.
        Text(cleanTitle(r.title), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 16.dp))
        resumeSub(r)?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1) }
    }
}

@Composable
private fun resumeSub(r: ResumeItem): String? {
    val s = r.season; val e = r.episode
    return when {
        s != null && e != null -> stringResource(R.string.resume_season_episode, s, e)
        e != null -> stringResource(R.string.bookmark_episode, e)
        else -> r.host.takeIf { it.isNotEmpty() }
    }
}

private fun ResumeItem.hero() = Hero(cleanTitle(title), null, image)

/** « Big Buck Bunny (2008) » → « Big Buck Bunny » (l'année n'a rien à faire dans un titre affiché en grand). */
fun cleanTitle(t: String): String = com.rollandostudio.universaltvcast.lan.Catalog.parse(t).title.ifBlank { t }

private val TILE_W = 132.dp
private val TILE_H = 82.dp

@Composable
private fun ColorTile(icon: ImageVector, label: String, color: Long, modifier: Modifier, onFocus: () -> Unit, onClick: () -> Unit) {
    val c = Color(color)
    // Sans image : l'aura prend la couleur de la tuile.
    AuraCard(null, TILE_W, TILE_H, 14.dp, modifier, color = c, onFocus = onFocus, onClick = onClick) {
        Column(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(c, c.copy(red = c.red * 0.6f, green = c.green * 0.6f, blue = c.blue * 0.6f)))),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Icon(icon, null, tint = Color.White, modifier = Modifier.size(24.dp))
            Text(label, color = Color.White, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 6.dp, start = 8.dp, end = 8.dp))
        }
    }
}

@Composable
private fun FavTile(f: Any, modifier: Modifier, setHero: (Hero) -> Unit) {
    when (f) {
        is LanStore.Folder -> {
            val col = f.color ?: 0xFF6D3FD8
            ColorTile(if (f.icon == "series") Icons.Rounded.VideoLibrary else if (f.icon == "movie") Icons.Rounded.Movie else Icons.Rounded.Folder,
                f.name, col, modifier, { setHero(Hero(f.name, f.deviceName, null, col)) }) { TvNav.go(Screen.Folder(f)) }
        }
        is Library.FavChannel -> ChannelLike(f.name, f.logo, modifier, { setHero(Hero(f.name, null, null, 0xFF2E5FB8)) }) {
            play(Media(url = f.url, title = f.name, headers = f.headers, pageUrl = f.page, posterUrl = f.logo, channel = f.name))
        }
        is Ambiance.Preset -> {
            val col = f.color ?: AMBIANCE_COLOR
            ColorTile(Icons.Rounded.AutoAwesome, f.name, col, modifier, { setHero(Hero(f.name, null, null, col)) }) {
                // Ambiance favorite : elle se lance tout de suite, sur la télé.
                Ambiance.applyPreset(f, start = true); TvNav.go(Screen.AmbiancePlay)
            }
        }
    }
}

@Composable
private fun ChannelTile(r: Recent, modifier: Modifier, onFocus: () -> Unit, onClick: () -> Unit) = ChannelLike(r.channelName, r.poster, modifier, onFocus, onClick)

/** Tuile de chaîne, pour d'autres écrans (toutes les chaînes). */
@Composable
fun ChannelTileFor(name: String, logo: String?, modifier: Modifier, onClick: () -> Unit) = ChannelLike(name, logo, modifier, {}, onClick)

/** Une chaîne : son logo sur fond sombre, sinon son nom. */
@Composable
private fun ChannelLike(name: String, logo: String?, modifier: Modifier, onFocus: () -> Unit, onClick: () -> Unit) {
    Box(modifier.width(TILE_W).height(TILE_H).tvSelectable(onFocus = onFocus, onClick = onClick).clip(RoundedCornerShape(14.dp))
        .background(Brush.linearGradient(listOf(Color(0xFF22262D), Color(0xFF15181D)))), contentAlignment = Alignment.Center) {
        if (logo != null) NetImage(logo, Modifier.fillMaxSize().padding(14.dp), maxSide = 300, scale = ContentScale.Fit)
        else Text(name, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(8.dp))
    }
}

@Composable
private fun SeeAllTile(label: String, onClick: () -> Unit) {
    Box(Modifier.width(TILE_W).height(TILE_H).tvSelectable(onClick = onClick).clip(RoundedCornerShape(14.dp))
        .background(MaterialTheme.colorScheme.surfaceContainerHigh), contentAlignment = Alignment.Center) {
        Row2(Icons.Rounded.LiveTv, label)
    }
}

@Composable
private fun Row2(icon: ImageVector, label: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
        Text(label, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 6.dp))
    }
}

@Composable
fun PosterCard(poster: String?, title: String, modifier: Modifier = Modifier, badge: String? = null, backdrop: String? = null,
               onFocus: () -> Unit, onClick: () -> Unit) {
    // H (essai) : sélectionnée, l'affiche s'ouvre en format cinéma et montre l'image du film ; les voisines se poussent.
    var open by remember { mutableStateOf(false) }
    val opens = TvLook.style == TvLook.Style.H && backdrop != null
    val w by androidx.compose.animation.core.animateDpAsState(if (opens && open) 277.dp else 104.dp,
        androidx.compose.animation.core.spring(dampingRatio = 0.85f, stiffness = androidx.compose.animation.core.Spring.StiffnessMediumLow), label = "open")
    AuraCard(poster, w, 156.dp, 12.dp, modifier.onFocusChanged { open = it.isFocused }, onFocus = onFocus, onClick = onClick) {
        Text(title, style = MaterialTheme.typography.labelLarge, maxLines = 4, overflow = TextOverflow.Ellipsis, modifier = Modifier.align(Alignment.Center).padding(10.dp))
        NetImage(poster, Modifier.fillMaxSize(), maxSide = 480)
        if (opens) {
            val a by androidx.compose.animation.core.animateFloatAsState(if (open) 1f else 0f, androidx.compose.animation.core.tween(380), label = "openImg")
            if (a > 0.01f) Box(Modifier.fillMaxSize().graphicsLayer { alpha = a }) {
                NetImage(backdrop, Modifier.fillMaxSize(), maxSide = 960)
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.45f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.85f))))
                Text(cleanTitle(title), style = MaterialTheme.typography.titleMedium, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.align(Alignment.BottomStart).padding(12.dp))
            }
        }
        // Ce qui sert au tri (l'année, la note), en haut à droite (recherche).
        badge?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = Color.White, modifier = Modifier.align(Alignment.TopEnd).padding(5.dp)
            .clip(RoundedCornerShape(8.dp)).background(Color.Black.copy(alpha = 0.6f)).padding(horizontal = 6.dp, vertical = 2.dp)) }
    }
}

// ------------------------------------------------------------------ contenu (films, séries, toutes sources)

@Composable
private fun feedRows(): List<HomeFeed.Row> {
    val iptvLists by com.rollandostudio.universaltvcast.data.IptvStore.lists.collectAsState()
    val freeFilms by Xtream.freeOn.collectAsState()
    val accounts = remember(iptvLists, freeFilms) { Xtream.accounts(iptvLists, freeFilms) }
    val vod by produceState(HomeFeed.VodData.EMPTY, accounts) { value = if (accounts.isEmpty()) HomeFeed.VodData.EMPTY else HomeFeed.vod(accounts) }
    val all by Videotheque.items.collectAsState()
    val roots by Videotheque.roots.collectAsState()
    val watched by LanStore.watched.collectAsState()
    val ctx = LocalContext.current
    return remember(all, roots, watched, vod) {
        val name = { code: String ->
            val id = ctx.resources.getIdentifier("genre_" + code.replace("-", "").replace(" ", "").lowercase(), "string", ctx.packageName)
            if (id != 0) ctx.getString(id) else code
        }
        HomeFeed.rows(Videotheque.homeRows(all, roots, watched), vod, name)
    }
}

@Composable
private fun rowTitle(r: HomeFeed.Row): String = when (r.kind) {
    HomeFeed.Kind.RECENT -> stringResource(R.string.home_lib_recent)
    HomeFeed.Kind.MOVIES -> stringResource(R.string.fav_icon_movie)
    HomeFeed.Kind.SERIES -> stringResource(R.string.fav_icon_series)
    HomeFeed.Kind.GENRE -> genreName(r.genre.orEmpty())
    HomeFeed.Kind.CATEGORY -> r.label.orEmpty()
    HomeFeed.Kind.RANDOM -> stringResource(R.string.lan_random)
    HomeFeed.Kind.OTHER -> stringResource(R.string.home_lib_other)
}

@Composable
private fun genreName(code: String): String {
    val ctx = LocalContext.current
    val id = ctx.resources.getIdentifier("genre_" + code.replace("-", "").replace(" ", "").lowercase(), "string", ctx.packageName)
    return if (id != 0) stringResource(id) else code
}

internal fun HomeFeed.Item.hero(): Hero = when (this) {
    is HomeFeed.Lib -> {
        val m = tile.movie ?: tile.episodes?.firstOrNull()
        val bits = listOfNotNull(m?.year?.toString(), m?.genres?.take(2)?.joinToString(" · ")?.takeIf { it.isNotEmpty() },
            m?.rating?.let { "★ %.1f".format(it) })
        Hero(title, bits.joinToString("  ·  ").ifEmpty { null }, m?.backdrop ?: poster, backdrop = m?.backdrop)
    }
    is HomeFeed.Vod -> {
        // « Big Buck Bunny (2008) » : l'année va sur la ligne d'infos, pas dans le titre (comme sur le téléphone).
        val p = com.rollandostudio.universaltvcast.lan.Catalog.parse(title)
        Hero(p.title.ifBlank { title }, (movie?.year ?: p.year)?.toString(), poster, backdrop = movie?.backdrop)
    }
}

// ------------------------------------------------------------------ ouvrir

fun play(m: Media) { TvCast.open(m); TvNav.go(Screen.Player) }

/** Reprendre : la vidéo là où on s'est arrêté (une vidéo de site peut ne plus répondre : le lecteur le dira). */
private fun openResume(r: ResumeItem) {
    val rec = r.recent ?: return
    play(rec.toMedia().copy(startSec = if (rec.finished) 0.0 else rec.pos))
}

/** Un film ou une série : sa fiche (résumé, durée, note ; « Lire », « Reprendre », l'épisode suivant). */
private fun openFeed(i: HomeFeed.Item) = TvNav.go(Screen.Detail(i))

/** Lire tout de suite (depuis la fiche) : un film, ou l'épisode où l'on en est d'une série. */
internal fun playFeed(i: HomeFeed.Item) {
    when (i) {
        is HomeFeed.Lib -> {
            val t = i.tile
            val movie = t.movie
            if (movie != null) {
                val (m, d) = Videotheque.play(movie) ?: return
                LanStore.remember(m, d)
                play(m)
            } else {
                // Série : l'épisode où l'on en est (ou le premier), puis les suivants.
                val from = Videotheque.nextEpisode(t, LanStore.watched.value) ?: t.episodes?.firstOrNull() ?: return
                val (list, at, d) = Videotheque.playEpisodes(t, from) ?: return
                val m = list.getOrNull(at) ?: return
                LanStore.remember(m, d)
                play(m)
            }
        }
        is HomeFeed.Vod -> i.movie?.let { play(Xtream.movieMedia(i.account, it)) }
    }
}

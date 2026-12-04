package com.rollandostudio.universaltvcast.ui

import com.rollandostudio.universaltvcast.core.R as CoreR
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.background
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.CastConnected
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.StarRate
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.WifiFind
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import kotlinx.coroutines.launch
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.layout.statusBars
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.asPaddingValues
import dev.chrisbanes.haze.hazeSource
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.MutableStateFlow
import com.rollandostudio.universaltvcast.BuildConfig
import com.rollandostudio.universaltvcast.R
import com.rollandostudio.universaltvcast.browser.BrowserController
import com.rollandostudio.universaltvcast.browser.BrowserScreen
import com.rollandostudio.universaltvcast.cast.TvCast
import com.rollandostudio.universaltvcast.cast.Intake
import com.rollandostudio.universaltvcast.cast.Media
import com.rollandostudio.universaltvcast.data.Library

enum class Tab { HOME, SEARCH, BROWSER, PLAYER }

/** Onglet affiché ; les intentions venues d'autres applis basculent sur « Lecture ». */
object Nav {
    val tab = MutableStateFlow(Tab.HOME)
    val openUrl = MutableStateFlow<String?>(null)
    /** Épisode suivant à charger en arrière-plan (sa vidéo part sans repasser par le navigateur). */
    val nextEpisode = MutableStateFlow<String?>(null)
    /** Épisode suivant en cours de recherche (le bouton le montre). */
    val nextLoading = MutableStateFlow(false)
    /** Page d'une carte « Reprendre » rouverte en arrière-plan : sa vidéo part seule, sans montrer le site. */
    val resuming = MutableStateFlow<String?>(null)
    /** Choix demandé par le widget « Photos et vidéos » : "photos" ou "videos". */
    val pick = MutableStateFlow<String?>(null)
    /** Panneau d'aide ouvert (bouton « ? », secousse, lien dans une erreur). */
    val help = MutableStateFlow(false)
    /** Fenêtre du mode Ambiance ouverte (depuis l'accueil ou la Personnalisation). */
    val ambiance = MutableStateFlow(false)
    /** Demande d'ouvrir le choix de la télé (depuis l'aide). */
    val tvs = MutableStateFlow(false)
    /** Écran des listes de chaînes ouvert : id de la liste à montrer ("" : la première). */
    val iptv = MutableStateFlow<String?>(null)
    /** Ouvrir l'écran Chaînes directement sur les films ou les séries (« MOVIES » / « SERIES ») d'une catégorie (ou null). */
    val vodStart = MutableStateFlow<Pair<String, String?>?>(null)
    /** Écran « Sources » ouvert. */
    val sources = MutableStateFlow(false)
    /** Ouvrir la fenêtre « Colle un lien » depuis un autre écran (abonnement IPTV de l'écran Sources). */
    val pasteLink = MutableStateFlow(false)
    /** Fenêtre « Source ajoutée » (première source ou premier abonnement). */
    val sourceAdded = MutableStateFlow(false)
    /** L'appli est réduite en petite fenêtre « image dans l'image » : seule la vidéo est montrée. */
    val pip = MutableStateFlow(false)
    /** Page « Réseau » (ordinateurs, NAS) ouverte par-dessus l'accueil. */
    val network = MutableStateFlow(false)
    /** Dossier favori à ouvrir directement en arrivant sur « Réseau ». */
    val networkFolder = MutableStateFlow<com.rollandostudio.universaltvcast.lan.LanStore.Folder?>(null)
    /** Le navigateur affiche son bouton « N vidéos » (en bas à droite). */
    val browserVideoButton = MutableStateFlow(false)
}

/** Lance une vidéo (sur la télé ou le téléphone, selon le choix en cours) et montre l'écran de lecture. */
fun playNow(m: Media, toTv: Boolean = false) {
    TvCast.open(m, toTv = toTv)
    Nav.tab.value = Tab.PLAYER
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TvCastApp() {
    val context = LocalContext.current
    val state by TvCast.state.collectAsState()
    val tab by Nav.tab.collectAsState()
    var showTvs by rememberSaveable { mutableStateOf(false) }
    val tvsRequest by Nav.tvs.collectAsState()
    LaunchedEffect(tvsRequest) { if (tvsRequest) { showTvs = true; Nav.tvs.value = false } }
    var showSettings by rememberSaveable { mutableStateOf(false) }
    var showLink by rememberSaveable { mutableStateOf(false) }
    val linkRequest by Nav.pasteLink.collectAsState()
    LaunchedEffect(linkRequest) { if (linkRequest) { showLink = true; Nav.pasteLink.value = false } }
    val browser = remember { BrowserController(context) }
    // Ce qui défile sous la barre d'onglets, flouté derrière elle.
    val haze = remember { dev.chrisbanes.haze.HazeState() }
    // Ouvrir une page dans le navigateur depuis un autre écran (épisode à reprendre…).
    // Vidéo lancée dans le navigateur (ou épisode suivant trouvé) : on passe à l'écran de lecture.
    LaunchedEffect(browser) {
        browser.onAutoCast = { Nav.nextLoading.value = false; Nav.resuming.value = null; Nav.tab.value = Tab.PLAYER }
        browser.onAutoGiveUp = { Nav.nextLoading.value = false; Nav.resuming.value = null; Nav.tab.value = Tab.BROWSER }
        browser.onAutoShowPage = { Nav.nextLoading.value = false; Nav.resuming.value = null; Nav.tab.value = Tab.BROWSER }
    }
    // « Épisode suivant » depuis l'écran de lecture : chargé en arrière-plan, la vidéo part toute seule.
    val nextRequest by Nav.nextEpisode.collectAsState()
    LaunchedEffect(nextRequest) {
        nextRequest?.let { url ->
            // Film ou épisode d'un abonnement IPTV (épisode suivant) : rouvert directement, sans le navigateur.
            com.rollandostudio.universaltvcast.data.Xtream.mediaFor(url)?.let { m ->
                playNow(m)
                Nav.nextEpisode.value = null; Nav.resuming.value = null; Nav.nextLoading.value = false
                return@LaunchedEffect
            }
            // Vidéo du réseau (épisode suivant d'un dossier, « Reprendre ») : rouverte directement, sans le navigateur.
            val lan = com.rollandostudio.universaltvcast.lan.LanStore.mediaFor(url)
            if (lan != null) {
                // L'appareil d'abord : éteint ou hors du Wi-Fi, on le dit clairement plutôt qu'un échec de lecture.
                val ok = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.rollandostudio.universaltvcast.lan.LanStore.reachable(url) }
                if (ok) { playNow(lan) }
                // Message là où l'on a touché (accueil ou lecture), sans changer d'écran.
                else android.widget.Toast.makeText(context, context.getString(R.string.net_unreachable,
                    com.rollandostudio.universaltvcast.lan.LanStore.deviceName(url)), android.widget.Toast.LENGTH_LONG).show()
                Nav.nextEpisode.value = null; Nav.resuming.value = null; Nav.nextLoading.value = false
                return@LaunchedEffect
            }
            Nav.nextLoading.value = true; browser.playNextInBackground(url); Nav.nextEpisode.value = null
        }
    }
    val urlRequest by Nav.openUrl.collectAsState()
    LaunchedEffect(urlRequest) {
        urlRequest?.let { browser.load(it); Nav.tab.value = Tab.BROWSER; Nav.openUrl.value = null }
    }

    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        uri ?: return@rememberLauncherForActivityResult
        runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        playNow(Media(url = uri.toString(), title = Intake.nameOf(context, uri), mime = context.contentResolver.getType(uri)))
    }
    // Sélecteur de photos et vidéos d'Android : fiable sur tous les téléphones, sans autorisation à demander.
    val pickVideo = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        uri ?: return@rememberLauncherForActivityResult
        playNow(Media(url = uri.toString(), title = Intake.nameOf(context, uri), mime = context.contentResolver.getType(uri)))
    }
    // L'album : une vidéo seule se lit comme une vidéo (reprise, sous-titres…) ; plusieurs éléments font un diaporama.
    val pickPhotos = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(100)) { uris: List<Uri> ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        val one = uris.singleOrNull()
        if (one != null && context.contentResolver.getType(one)?.startsWith("video/") == true) {
            TvCast.open(Media(url = one.toString(), title = Intake.nameOf(context, one), mime = context.contentResolver.getType(one)))
        } else {
            TvCast.openPhotos(uris)
            if (uris.size > 1) TvCast.toggleSlideshow()
        }
        Nav.tab.value = Tab.PLAYER
    }

    // Proposer de noter l'appli (version Play) : en revenant sur l'accueil, rien en lecture, après de bons moments.
    val reviewActivity = androidx.activity.compose.LocalActivity.current
    LaunchedEffect(tab, state.active) {
        if (tab != Tab.HOME || state.active || !StoreReview.AVAILABLE) return@LaunchedEffect
        kotlinx.coroutines.delay(1500) // le temps d'arriver : pas de fenêtre en plein mouvement
        if (com.rollandostudio.universaltvcast.data.ReviewPrompt.due()) {
            com.rollandostudio.universaltvcast.data.ReviewPrompt.asked()
            reviewActivity?.let { StoreReview.ask(it) }
        }
    }

    val pickRequest by Nav.pick.collectAsState()
    LaunchedEffect(pickRequest) {
        when (pickRequest) {
            "photos" -> pickPhotos.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
            "videos" -> pickVideo.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
        }
        Nav.pick.value = null
    }

    // Ambiance derrière l'en-tête : l'image floutée du film en cours, sinon un dégradé vert sombre.
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
    Ambient(state.media?.backdropUrl?.takeIf { tab == Tab.PLAYER && state.slides == null })
    // Vidéo sur le téléphone : sa lumière éclaire le haut de l'écran, en-tête compris, comme un éclairage d'ambiance.
    val glowArgb by com.rollandostudio.universaltvcast.cast.PhoneEngine.glow.collectAsState()
    val iptvNow by Nav.iptv.collectAsState()
    val glowColor by androidx.compose.animation.animateColorAsState(
        if (state.onPhone && tab == Tab.PLAYER && iptvNow == null && glowArgb != null && !com.rollandostudio.universaltvcast.data.Power.saving.collectAsState().value) androidx.compose.ui.graphics.Color(glowArgb!!)
        else androidx.compose.ui.graphics.Color.Transparent,
        // Court : la lueur suit l'image presque en direct (une couleur toutes les 0,4 s, fondue en 0,45 s).
        androidx.compose.animation.core.tween(450), label = "lueur",
    )
    val statusTop = androidx.compose.foundation.layout.WindowInsets.statusBars.getTop(androidx.compose.ui.platform.LocalDensity.current)
    if (glowColor.alpha > 0f) Box(
        Modifier.fillMaxWidth().height(700.dp).drawBehind {
            // Centrée sur la vidéo : barre d'état + en-tête (64 dp) + marge, puis le milieu de la vidéo (16:9).
            val videoH = (size.width - 32.dp.toPx()) * 9f / 16f
            val cy = statusTop + 72.dp.toPx() + videoH / 2
            drawRect(androidx.compose.ui.graphics.Brush.radialGradient(
                listOf(glowColor.copy(alpha = 0.6f * glowColor.alpha), glowColor.copy(alpha = 0.22f * glowColor.alpha), androidx.compose.ui.graphics.Color.Transparent),
                center = androidx.compose.ui.geometry.Offset(size.width / 2, cy),
                radius = size.width * 1.05f,
            ))
        },
    )
    // En-tête qui se cache quand on fait défiler vers le bas et revient dès qu'on remonte (comme les grandes applis) :
    // il rend sa hauteur au contenu. Le défilement est d'abord « pris » par l'en-tête tant qu'il bouge.
    val headerPx = with(androidx.compose.ui.platform.LocalDensity.current) { 64.dp.toPx() }
    var headerHidden by remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    // Barre d'onglets : comme sur le navigateur, elle s'escamote quand on descend et revient dès qu'on remonte
    // (plus de place pour le contenu), partout. Elle suit le doigt sans prendre le défilement.
    val tabBarPx = with(androidx.compose.ui.platform.LocalDensity.current) { 96.dp.toPx() }
    var tabBarHidden by remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    LaunchedEffect(tab) { headerHidden = 0f; tabBarHidden = 0f }
    val headerScroll = remember(headerPx, tabBarPx) {
        object : androidx.compose.ui.input.nestedscroll.NestedScrollConnection {
            override fun onPreScroll(available: androidx.compose.ui.geometry.Offset, source: androidx.compose.ui.input.nestedscroll.NestedScrollSource): androidx.compose.ui.geometry.Offset {
                val before = headerHidden
                tabBarHidden = (tabBarHidden - available.y).coerceIn(0f, tabBarPx)
                headerHidden = (headerHidden - available.y).coerceIn(0f, headerPx)
                return androidx.compose.ui.geometry.Offset(0f, before - headerHidden)
            }
        }
    }
    val headerDp = with(androidx.compose.ui.platform.LocalDensity.current) { (headerPx - headerHidden).toDp() }
    // Onglet « Rechercher » : seulement avec un abonnement IPTV (films, séries) ou le catalogue libre.
    val iptvLists by com.rollandostudio.universaltvcast.data.IptvStore.lists.collectAsState()
    val freeFilms by com.rollandostudio.universaltvcast.data.Xtream.freeOn.collectAsState()
    val vodAccounts = remember(iptvLists, freeFilms) { com.rollandostudio.universaltvcast.data.Xtream.accounts(iptvLists, freeFilms) }
    // … ou une source ouverte (PeerTube, Internet Archive), ou un appareil du réseau (chercher dans son NAS).
    val openSources by com.rollandostudio.universaltvcast.data.OpenSources.on.collectAsState()
    val lanFolders by com.rollandostudio.universaltvcast.lan.LanStore.folders.collectAsState()
    val hasLan = remember(tab, lanFolders) { com.rollandostudio.universaltvcast.data.OpenSources.hasLan() }
    val showSearch = vodAccounts.isNotEmpty() || openSources.isNotEmpty() || hasLan
    LaunchedEffect(showSearch) { if (!showSearch && Nav.tab.value == Tab.SEARCH) Nav.tab.value = Tab.HOME }
    // Part visible des barres du navigateur (adresse en haut, onglets en bas), qui suivent le doigt ensemble.
    val browserBars = browser.barShown
    Scaffold(
        containerColor = androidx.compose.ui.graphics.Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onBackground,
        topBar = {
            // Barre maison : le nom en deux étages (« UNIVERSAL » au-dessus de « TV Cast ») reste compact ;
            // c'est le nom de la télé qui se raccourcit.
            // Navigateur : pas d'en-tête d'appli, toute la place pour le site (la barre d'onglets permet d'en sortir).
            if (tab != Tab.BROWSER) {
            Surface(color = androidx.compose.ui.graphics.Color.Transparent, contentColor = MaterialTheme.colorScheme.onSurface) {
                // Hauteur qui suit le défilement ; la barre glisse vers le haut et s'efface.
                Box(Modifier.fillMaxWidth().statusBarsPadding().height(headerDp).clipToBounds()
                    .graphicsLayer { alpha = 1f - headerHidden / headerPx }, contentAlignment = Alignment.BottomStart) {
                Row(
                    Modifier.fillMaxWidth().requiredHeight(64.dp).padding(start = 16.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(painterResource(CoreR.drawable.ic_logo), null, Modifier.size(30.dp), tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(8.dp))
                    val appName = stringResource(CoreR.string.app_name)
                    Column(Modifier.clearAndSetSemantics { heading(); contentDescription = appName }) {
                        Text(
                            "UNIVERSAL", maxLines = 1, softWrap = false,
                            color = MaterialTheme.colorScheme.primary,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.sp, lineHeight = 11.sp, letterSpacing = 2.2.sp, fontWeight = FontWeight.Bold,
                            ),
                        )
                        Text(
                            "TV Cast", maxLines = 1, softWrap = false,
                            style = MaterialTheme.typography.headlineSmall.copy(fontSize = 23.sp, lineHeight = 24.sp),
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                        // Télé reliée choisie (appli sur la télé) : son nom, comme une télé ordinaire.
                        val appTv by com.rollandostudio.universaltvcast.link.PhoneLink.selected.collectAsState()
                        val linkedTvs by com.rollandostudio.universaltvcast.link.PhoneLink.linked.collectAsState()
                        val appName = appTv?.let { id -> linkedTvs.firstOrNull { it.id == id }?.name }
                        TvChip(appName ?: state.renderer?.name, state.searching && appName == null, casting = state.active && !state.onPhone) { showTvs = true }
                    }
                    IconButton(onClick = { Nav.help.value = true }) {
                        Icon(Icons.AutoMirrored.Rounded.HelpOutline, stringResource(R.string.cd_help))
                    }
                    IconButton(onClick = { showSettings = true }) {
                        Icon(Icons.Rounded.Settings, stringResource(R.string.cd_settings))
                    }
                }
                }
            }
            }
        },
        bottomBar = {
            // Sur le navigateur, la barre d'onglets part et revient avec la barre d'adresse (toute la place au site).
            Box(Modifier.graphicsLayer {
                val f = if (tab == Tab.BROWSER) browserBars else 1f - tabBarHidden / tabBarPx
                translationY = size.height * (1f - f); alpha = f
            }) { PillTabBar(tab, state.active, haze, search = showSearch, solid = tab == Tab.BROWSER) { Nav.iptv.value = null; Nav.tab.value = it } }
        },
    ) { padding ->
        // Les écrans défilent sous la barre d'onglets (sauf le navigateur) et finissent au-dessus d'elle.
        val bottom = padding.calculateBottomPadding()
        Box(Modifier.padding(top = padding.calculateTopPadding()).fillMaxSize()
            .then(if (tab != Tab.BROWSER) Modifier.nestedScroll(headerScroll) else Modifier)
            // Pas de flou derrière la barre d'onglets sur le navigateur : la capture continue de la page web la faisait
            // clignoter. La page va jusqu'en bas, sous la barre (fond plein), qui s'escamote quand on fait défiler :
            // pas de bande noire autour de la barre, et la page n'est pas redimensionnée à chaque image quand elle revient.
            .then(if (tab != Tab.BROWSER) Modifier.hazeSource(haze) else Modifier)) {
            androidx.compose.runtime.CompositionLocalProvider(LocalBottomInset provides if (tab == Tab.BROWSER) 0.dp else bottom) {
            // « Retour » ailleurs que sur l'accueil (lecture, recherche, navigateur sans page précédente) : on revient à
            // l'accueil plutôt que de quitter l'appli. Le navigateur garde la priorité tant qu'il a une page précédente.
            androidx.activity.compose.BackHandler(enabled = tab != Tab.HOME) { Nav.iptv.value = null; Nav.tab.value = Tab.HOME }
            when (tab) {
                Tab.HOME -> HomeScreen(
                    onBrowse = { url -> url?.let { browser.load(it) }; Nav.tab.value = Tab.BROWSER },
                    onPickFile = { pickFile.launch(arrayOf("video/*", "audio/*")) },
                    onNetwork = { Nav.network.value = true },
                    onPickPhotos = { pickPhotos.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)) },
                    onPasteLink = { showLink = true },
                )
                Tab.SEARCH -> SearchScreen(vodAccounts)
                Tab.BROWSER -> BrowserScreen(browser)
                Tab.PLAYER -> PlayerScreen(state, onChooseTv = { showTvs = true })
            }
            }
        }
    }
    }

    // Lecture sur le téléphone, téléphone tourné : la vidéo en plein écran.
    val landscape = androidx.compose.ui.platform.LocalConfiguration.current.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
    if (state.onPhone && landscape && tab == Tab.PLAYER && Nav.iptv.collectAsState().value == null) PhoneFullscreen(state)
    // Petite fenêtre « image dans l'image » : la vidéo seule, par-dessus tout le reste (qui garde son état : pages
    // ouvertes du navigateur, réglages…).
    val pipNow by Nav.pip.collectAsState()
    if (pipNow) PipVideo()
    // Page de détail « Chaînes » : plein écran, sans l'en-tête ni la barre d'onglets de l'appli.
    val iptvOpen by Nav.iptv.collectAsState()
    if (iptvOpen != null) IptvScreen(onClose = { Nav.iptv.value = null })
    val networkOpen by Nav.network.collectAsState()
    if (networkOpen) NetworkScreen(onClose = { Nav.network.value = false; Nav.networkFolder.value = null },
        start = Nav.networkFolder.collectAsState().value)
    // Lecture sur le téléphone, ailleurs que sur l'écran de lecture : la vidéo continue en vignette.
    val playingOnPhone = state.onPhone && (state.active || state.phase == com.rollandostudio.universaltvcast.cast.Phase.SENDING)
    if (playingOnPhone && !landscape && (tab != Tab.PLAYER || iptvOpen != null)) {
        // Sur le navigateur, quand le bouton « 1 vidéo » est affiché, la vignette se tient au-dessus de lui.
        val videoButton by Nav.browserVideoButton.collectAsState()
        val bottomBar = if (iptvOpen != null) 0.dp else if (tab == Tab.BROWSER && videoButton) 88.dp + 72.dp else 88.dp
        MiniPlayer(state, bottom = bottomBar + 12.dp + androidx.compose.foundation.layout.WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding())
    }
    if (showTvs) TvSheet(onDismiss = { showTvs = false })
    if (showSettings) SettingsSheet(onDismiss = { showSettings = false })
    val ambianceOpen by Nav.ambiance.collectAsState()
    if (ambianceOpen) AmbianceSheet(onDismiss = { Nav.ambiance.value = false })
    val sourcesOpen by Nav.sources.collectAsState()
    if (sourcesOpen) SourcesSheet(onDismiss = { Nav.sources.value = false })
    val sourceAdded by Nav.sourceAdded.collectAsState()
    if (sourceAdded) SourceAddedDialog { Nav.sourceAdded.value = false }
    val showHelp by Nav.help.collectAsState()
    if (showHelp) HelpSheet(onDismiss = { Nav.help.value = false })
    if (showLink) LinkDialog(onDismiss = { showLink = false })
}

@Composable
private fun TvChip(name: String?, searching: Boolean, casting: Boolean, onClick: () -> Unit) {
    val label = name ?: stringResource(R.string.tv_choose)
    val cd = stringResource(R.string.cd_choose_tv)
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(50),
        // Vert seulement quand une vidéo passe vraiment sur la télé : choisie ne veut pas dire allumée (une télé en veille répond).
        color = if (name != null && casting) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = if (name != null && casting) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.height(40.dp).semantics { contentDescription = "$cd : $label" },
    ) {
        Row(Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            if (searching && name == null) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
            else Icon(Icons.Rounded.Tv, null, Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false))
            Icon(Icons.Rounded.KeyboardArrowDown, null, Modifier.size(18.dp))
        }
    }
}



@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TvSheet(onDismiss: () -> Unit) {
    val state by TvCast.state.collectAsState()
    // À chaque ouverture, l'état des télés est revu (une télé allumée depuis ne reste pas « éteinte ? »).
    LaunchedEffect(Unit) { TvCast.discover() }
    ModalBottomSheet(onDismissRequest = onDismiss, modifier = Modifier.statusBarsPadding()) {
        Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 24.dp)) {
            Text(stringResource(R.string.tv_sheet_title), style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(12.dp))
            // Télés reliées qui ont l'appli (Android TV / Google TV), en tête : elles lisent les vidéos elles-mêmes.
            val found by com.rollandostudio.universaltvcast.link.PhoneLink.found.collectAsState()
            val linked by com.rollandostudio.universaltvcast.link.PhoneLink.linked.collectAsState()
            val appSel by com.rollandostudio.universaltvcast.link.PhoneLink.selected.collectAsState()
            val apps = found.filter { f -> linked.any { it.id == f.id } }
            apps.forEach { tv ->
                val selected = appSel == tv.id
                ListItem(
                    headlineContent = { Text(tv.name) },
                    supportingContent = { Text(stringResource(R.string.tv_type_app)) },
                    leadingContent = { Icon(Icons.Rounded.Tv, null, tint = MaterialTheme.colorScheme.primary) },
                    trailingContent = { RadioButton(selected = selected, onClick = null) },
                    colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    modifier = Modifier.padding(vertical = 3.dp).selectable(selected = selected, role = Role.RadioButton) {
                        TvCast.disconnect(); com.rollandostudio.universaltvcast.link.PhoneLink.select(tv.id); onDismiss()
                    },
                )
            }
            if (state.renderers.isEmpty() && apps.isEmpty()) {
                Column(Modifier.fillMaxWidth().padding(vertical = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    if (state.searching) {
                        CircularProgressIndicator()
                        Spacer(Modifier.height(12.dp))
                        Text(stringResource(R.string.tv_searching), style = MaterialTheme.typography.bodyLarge)
                    } else {
                        Icon(Icons.Rounded.WifiFind, null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.height(8.dp))
                        Text(stringResource(R.string.tv_none_title), style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(4.dp))
                        Text(stringResource(R.string.tv_none_body), style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            } else {
                LazyColumn {
                    items(state.renderers, key = { it.udn }) { r ->
                        val selected = r.udn == state.renderer?.udn
                        // La télé où la vidéo passe en ce moment répond, par définition.
                        val asleep = !r.awake && !(selected && state.active && !state.onPhone)
                        ListItem(
                            headlineContent = { Text(r.name) },
                            supportingContent = {
                                Text(
                                    listOfNotNull(
                                        if (asleep) stringResource(R.string.tv_asleep) else null,
                                        stringResource(if (r.cast) R.string.tv_type_cast else R.string.tv_type_dlna),
                                        r.model?.takeIf { it != r.name },
                                    ).joinToString(" · ")
                                )
                            },
                            leadingContent = { Icon(Icons.Rounded.Tv, null) },
                            trailingContent = { RadioButton(selected = selected, onClick = null) },
                            colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                            modifier = Modifier
                                .padding(vertical = 3.dp)
                                .selectable(selected = selected, role = Role.RadioButton) {
                                    com.rollandostudio.universaltvcast.link.PhoneLink.select(null); TvCast.chooseTv(r); onDismiss()
                                },
                        )
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            if (state.renderer != null) {
                OutlinedButton(
                    onClick = { TvCast.disconnect(); onDismiss() },
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                ) {
                    Icon(Icons.Rounded.LinkOff, null)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.tv_disconnect, state.renderer!!.name), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Spacer(Modifier.height(8.dp))
            }
            FilledTonalButton(onClick = { TvCast.discover() }, enabled = !state.searching, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                Icon(Icons.Rounded.Refresh, null)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(if (state.searching) R.string.tv_searching else R.string.tv_search_again))
            }
            var manual by rememberSaveable { mutableStateOf(false) }
            var ip by rememberSaveable { mutableStateOf("") }
            val ipOk = Regex("^\\d{1,3}(\\.\\d{1,3}){3}$").matches(ip.trim())
            if (!manual) {
                TextButton(onClick = { manual = true }, modifier = Modifier.fillMaxWidth().height(48.dp)) {
                    Text(stringResource(R.string.tv_add_ip))
                }
            } else {
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = ip, onValueChange = { ip = it }, singleLine = true,
                    label = { Text(stringResource(R.string.tv_ip_label)) },
                    placeholder = { Text("192.168.1.20") },
                    supportingText = { Text(stringResource(R.string.tv_ip_help)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { if (ipOk) TvCast.addByIp(ip) }),
                    modifier = Modifier.fillMaxWidth(),
                )
                FilledTonalButton(
                    onClick = { TvCast.addByIp(ip) }, enabled = ipOk && !state.searching,
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                ) { Text(stringResource(R.string.action_add)) }
                state.notice?.takeIf { it.res == CoreR.string.err_ip_not_found }?.let { n ->
                    Spacer(Modifier.height(8.dp))
                    Text(stringResource(n.res, n.arg ?: ""), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

@Composable
private fun LinkDialog(onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var text by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val errLoad = stringResource(R.string.iptv_err_load)
    val valid = text.trim().startsWith("http") && !busy
    fun cast(url: String) {
        playNow(Media(url = url, title = Uri.decode(url.substringBefore('?').substringAfterLast('/')).ifBlank { url }))
        onDismiss()
    }
    fun go() {
        if (!valid) return
        val url = text.trim()
        // Fichier vidéo évident : on l'envoie tout de suite. Sinon, on regarde d'abord si c'est une liste de chaînes.
        if (com.rollandostudio.universaltvcast.net.Mime.ext(url) in setOf("mp4", "mkv", "webm", "avi", "mov", "ts", "mp3", "m4v", "flv")) return cast(url)
        busy = true
        scope.launch {
            if (com.rollandostudio.universaltvcast.data.IptvStore.looksLikeList(url)) {
                runCatching { com.rollandostudio.universaltvcast.data.IptvStore.import(ctx, url) }
                    .onSuccess {
                        Nav.iptv.value = it.id; onDismiss()
                        // Un abonnement (films, séries) : la première fois, on dit où tout retrouver.
                        if (com.rollandostudio.universaltvcast.data.Xtream.accountOf(url) != null &&
                            com.rollandostudio.universaltvcast.data.OpenSources.firstAdd()) Nav.sourceAdded.value = true
                    }
                    .onFailure { error = errLoad; busy = false }
            } else cast(url)
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.link_dialog_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = text, onValueChange = { text = it; error = null }, singleLine = true,
                    placeholder = { Text("https://…") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { go() }),
                    modifier = Modifier.fillMaxWidth(),
                )
                when {
                    busy -> Row(verticalAlignment = Alignment.CenterVertically) {
                        androidx.compose.material3.CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(10.dp))
                        Text(stringResource(R.string.iptv_loading), style = MaterialTheme.typography.bodyMedium)
                    }
                    error != null -> Text(error!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                    else -> Text(stringResource(R.string.link_dialog_note), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        },
        // « Ouvrir » : une vidéo s'ouvre (puis on choisit télé ou téléphone), une liste de chaînes s'importe.
        confirmButton = { TextButton(onClick = ::go, enabled = valid) { Text(stringResource(R.string.bookmark_open)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsSheet(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val adBlock by Library.adBlock.collectAsState()
    val continuous by Library.continuousHls.collectAsState()
    var showStyle by remember { mutableStateOf(false) }
    if (showStyle) StyleSheet(onDismiss = { showStyle = false })
    var showLink by remember { mutableStateOf(false) }
    if (showLink) LinkTvSheet(onDismiss = { showLink = false })
    var showProfiles by remember { mutableStateOf(false) }
    if (showProfiles) ProfilesSheet(onDismiss = { showProfiles = false })
    ModalBottomSheet(onDismissRequest = onDismiss, modifier = Modifier.statusBarsPadding()) {
        val list = androidx.compose.foundation.lazy.rememberLazyListState()
        LazyColumn(Modifier.sheetScroll(list), state = list, contentPadding = PaddingValues(start = 8.dp, end = 8.dp, bottom = 32.dp)) {
            item {
                Text(stringResource(R.string.settings_title), style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
            }
            item {
                // Personnalisation (pack soutien) : en tête, c'est la seule chose « jolie » des réglages.
                ListItem(
                    headlineContent = { Text(stringResource(R.string.style_title)) },
                    supportingContent = { Text(stringResource(R.string.style_sub)) },
                    leadingContent = { Icon(Icons.Rounded.Palette, null, tint = MaterialTheme.colorScheme.primary) },
                    colors = ListItemDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent),
                    modifier = Modifier.selectable(false, role = Role.Button) { showStyle = true },
                )
            }
            // Profils de la famille : chacun son « Reprendre » ; un profil enfant ne voit que ce qui est de son âge.
            item { ProfileSettingsRow { showProfiles = true } }
            item {
                // Sources : ce que l'appli parcourt et cherche (sources ouvertes, abonnements, réseau).
                ListItem(
                    headlineContent = { Text(stringResource(R.string.sources_title)) },
                    supportingContent = { Text(stringResource(R.string.sources_settings_sub)) },
                    leadingContent = { Icon(Icons.Rounded.VideoLibrary, null, tint = MaterialTheme.colorScheme.primary) },
                    colors = ListItemDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent),
                    modifier = Modifier.selectable(false, role = Role.Button) { onDismiss(); Nav.sources.value = true },
                )
            }
            item {
                // Appli de la télé (Android TV / Google TV) : la relier pour qu'elle reçoive favoris, réseau et vidéos.
                ListItem(
                    headlineContent = { Text(stringResource(R.string.link_tv_title)) },
                    supportingContent = { Text(stringResource(R.string.link_tv_sub)) },
                    leadingContent = { Icon(Icons.Rounded.Tv, null, tint = MaterialTheme.colorScheme.primary) },
                    colors = ListItemDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent),
                    modifier = Modifier.selectable(false, role = Role.Button) { showLink = true },
                )
            }
            item {
                SwitchRow(stringResource(R.string.settings_adblock), stringResource(R.string.settings_adblock_sub), adBlock) {
                    Library.setAdBlock(it)
                }
            }
            item {
                SwitchRow(stringResource(R.string.settings_continuous), stringResource(R.string.settings_continuous_sub), continuous) {
                    TvCast.setContinuous(it)
                }
            }
            item {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_clear)) },
                    colors = ListItemDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent),
                    modifier = Modifier.selectable(false, role = Role.Button) { Library.clearRecents() },
                )
            }
            item { HorizontalDivider(Modifier.padding(vertical = 8.dp)) }
            item {
                val embed by Library.embedSubs.collectAsState()
                SwitchRow(stringResource(R.string.settings_embed), stringResource(R.string.settings_embed_sub), embed) {
                    Library.setEmbedSubs(it)
                }
            }
            item {
                // Affiches et vrais titres des vidéos du réseau : seul le titre nettoyé part vers l'annuaire de Stremio.
                var art by remember { mutableStateOf(com.rollandostudio.universaltvcast.lan.Catalog.online) }
                SwitchRow(stringResource(R.string.settings_art), stringResource(R.string.settings_art_sub), art) {
                    art = it; com.rollandostudio.universaltvcast.lan.Catalog.online = it
                    if (!it) com.rollandostudio.universaltvcast.lan.Catalog.clear()
                }
            }
            item {
                val power by Library.powerSaver.collectAsState()
                SwitchRow(stringResource(R.string.settings_power), stringResource(R.string.settings_power_sub), power) {
                    Library.setPowerSaver(it)
                }
            }
            item {
                val smooth by Library.smoothSlides.collectAsState()
                SwitchRow(stringResource(R.string.settings_smooth_slides), stringResource(R.string.settings_smooth_slides_sub), smooth) {
                    Library.setSmoothSlides(it)
                }
            }
            item {
                val shake by Library.shakeHelp.collectAsState()
                SwitchRow(stringResource(R.string.settings_shake), stringResource(R.string.settings_shake_sub), shake) {
                    Library.setShakeHelp(it)
                }
            }
            item { HorizontalDivider(Modifier.padding(vertical = 8.dp)) }
            // Changer de téléphone sans compte ni serveur : tout dans un fichier, qu'on rouvre sur le nouveau.
            item { BackupRows() }
            item { HorizontalDivider(Modifier.padding(vertical = 8.dp)) }
            item {
                // Partager l'appli (standard des applis du studio) : la feuille de partage d'Android, avec le lien du store.
                val text = stringResource(R.string.share_text, BuildConfig.SHARE_URL)
                val title = stringResource(R.string.settings_share)
                ListItem(
                    headlineContent = { Text(title) },
                    supportingContent = { Text(stringResource(R.string.settings_share_sub)) },
                    leadingContent = { Icon(Icons.Rounded.Share, null) },
                    colors = ListItemDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent),
                    modifier = Modifier.selectable(false, role = Role.Button) {
                        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
                        runCatching { context.startActivity(Intent.createChooser(send, title).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    },
                )
            }
            // Noter l'appli (version Play) : toujours accessible ici, juste après « Partager ».
            if (StoreReview.AVAILABLE) item {
                val act = androidx.activity.compose.LocalActivity.current
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_rate)) },
                    supportingContent = { Text(stringResource(R.string.settings_rate_sub)) },
                    leadingContent = { Icon(Icons.Rounded.StarRate, null) },
                    colors = ListItemDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent),
                    modifier = Modifier.selectable(false, role = Role.Button) { act?.let { StoreReview.openStore(it) } },
                )
            }
            item {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(painterResource(CoreR.drawable.ic_logo), null, Modifier.size(40.dp), tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(stringResource(CoreR.string.app_name), style = MaterialTheme.typography.titleMedium)
                            Text(stringResource(R.string.about_version, BuildConfig.VERSION_NAME),
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Text(stringResource(R.string.about_body), style = MaterialTheme.typography.bodyMedium)
                    // Mention exigée par TMDB (affiches, titres et résumés des films) : son logo officiel, plus discret que
                    // celui de l'appli, et sa phrase officielle (en anglais) ; le logo mène à themoviedb.org.
                    if (com.rollandostudio.universaltvcast.lan.Tmdb.enabled) Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        val uri = androidx.compose.ui.platform.LocalUriHandler.current
                        androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(R.drawable.tmdb_logo), "TMDB",
                            Modifier.height(12.dp).clickable { runCatching { uri.openUri("https://www.themoviedb.org") } })
                        Text("Film and series data and images: TMDB. This product uses the TMDB API but is not endorsed or certified by TMDB.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            // La signature du studio : bien visible, c'est notre carte de visite (« qualité en guise de promo »).
            item {
                val open = {
                    runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://rollandostudio.com"))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }
                    Unit
                }
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.6f))
                        .clickable(role = Role.Button, onClick = open)
                        .padding(vertical = 22.dp, horizontal = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(stringResource(R.string.about_made_by), style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(10.dp))
                    androidx.compose.foundation.Image(
                        painterResource(CoreR.drawable.rollando_studio), "Rollando Studio",
                        Modifier.width(210.dp),
                    )
                    Spacer(Modifier.height(16.dp))
                    FilledTonalButton(onClick = open) { Text(stringResource(R.string.about_more)) }
                }
            }
        }
    }
}

@Composable
private fun SwitchRow(title: String, sub: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = { Text(sub) },
        trailingContent = { Switch(checked = checked, onCheckedChange = null) },
        colors = ListItemDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent),
        modifier = Modifier.selectable(checked, role = Role.Switch) { onChange(!checked) },
    )
}

/** Hauteur de la ligne d'un titre de rubrique (le lien « Tout voir » y tient sans l'agrandir). */
internal val SECTION_TITLE_HEIGHT = 36.dp

@Composable
internal fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    // Même titre de rubrique partout (accueil, chaînes, « Pour commencer ») : gras, même hauteur de ligne, donc même
    // écart avec son contenu, qu'il y ait un lien à droite ou non.
    Box(modifier.height(SECTION_TITLE_HEIGHT), contentAlignment = Alignment.CenterStart) {
        Text(text, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold, fontSize = 20.sp))
    }
}


/**
 * Fond d'ambiance en haut de l'écran, sous la barre d'état et l'en-tête (comme YouTube) : l'image du film,
 * très floutée, ou un dégradé vert sombre ; il se fond dans le fond de l'appli, sans bord net.
 */
@Composable
internal fun Ambient(backdrop: String?) {
    val c = MaterialTheme.colorScheme
    androidx.compose.animation.Crossfade(backdrop, animationSpec = androidx.compose.animation.core.tween(600), label = "ambiance") { url ->
        Box(Modifier.fillMaxWidth().height(460.dp)) {
            if (url != null) {
                RemoteImage(
                    url, maxSide = 480,
                    modifier = Modifier.matchParentSize()
                        .alpha(if (android.os.Build.VERSION.SDK_INT >= 31) 0.55f else 0.3f)
                        .then(if (android.os.Build.VERSION.SDK_INT >= 31) Modifier.blur(56.dp) else Modifier),
                )
            } else {
                Box(
                    Modifier.matchParentSize().background(
                        androidx.compose.ui.graphics.Brush.radialGradient(
                            listOf(c.secondaryContainer.copy(alpha = 0.85f), androidx.compose.ui.graphics.Color.Transparent),
                            center = androidx.compose.ui.geometry.Offset(160f, -80f), radius = 1300f,
                        )
                    )
                )
            }
            Box(
                Modifier.matchParentSize().background(
                    androidx.compose.ui.graphics.Brush.verticalGradient(
                        0f to c.background.copy(alpha = 0.15f), 0.55f to c.background.copy(alpha = 0.6f), 1f to c.background,
                    )
                )
            )
        }
    }
}

/** « Sauvegarder mes données » / « Restaurer une sauvegarde » (fichier ZIP choisi par l'utilisateur). */
@Composable
private fun BackupRows() {
    val ctx = LocalContext.current
    val activity = androidx.activity.compose.LocalActivity.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var restoreUri by remember { mutableStateOf<Uri?>(null) }
    fun toast(id: Int) = android.widget.Toast.makeText(ctx, id, android.widget.Toast.LENGTH_LONG).show()
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        scope.launch {
            val ok = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                runCatching { com.rollandostudio.universaltvcast.data.Backup.export(ctx, uri) }.isSuccess
            }
            toast(if (ok) R.string.backup_done else R.string.backup_failed)
        }
    }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> restoreUri = uri }
    val date = remember { java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date()) }
    ListItem(
        headlineContent = { Text(stringResource(R.string.backup_save)) },
        supportingContent = { Text(stringResource(R.string.backup_save_sub)) },
        leadingContent = { Icon(Icons.Rounded.Save, null) },
        colors = ListItemDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent),
        modifier = Modifier.selectable(false, role = Role.Button) { save.launch("universal-tv-cast-$date.zip") },
    )
    ListItem(
        headlineContent = { Text(stringResource(R.string.backup_restore)) },
        supportingContent = { Text(stringResource(R.string.backup_restore_sub)) },
        leadingContent = { Icon(Icons.Rounded.Restore, null) },
        colors = ListItemDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent),
        modifier = Modifier.selectable(false, role = Role.Button) { open.launch(arrayOf("application/zip", "application/octet-stream")) },
    )
    restoreUri?.let { uri ->
        AlertDialog(
            onDismissRequest = { restoreUri = null },
            title = { Text(stringResource(R.string.backup_restore_title)) },
            text = { Text(stringResource(R.string.backup_restore_body)) },
            confirmButton = {
                TextButton(onClick = {
                    restoreUri = null
                    scope.launch {
                        val r = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                            runCatching { com.rollandostudio.universaltvcast.data.Backup.import(ctx, uri) }
                        }
                        if (r.isSuccess) activity?.let { com.rollandostudio.universaltvcast.data.Backup.restart(it) }
                        else toast(if (r.exceptionOrNull() is com.rollandostudio.universaltvcast.data.Backup.BadFile) R.string.backup_bad_file else R.string.backup_failed)
                    }
                }) { Text(stringResource(R.string.backup_restore_go)) }
            },
            dismissButton = { TextButton(onClick = { restoreUri = null }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}

package com.rollandostudio.universaltvcast.tv

import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Casino
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.rollandostudio.universaltvcast.data.HomeFeed
import com.rollandostudio.universaltvcast.data.Xtream
import com.rollandostudio.universaltvcast.lan.LanStore
import com.rollandostudio.universaltvcast.lan.Videotheque
import java.text.Normalizer

/**
 * Rechercher, sur la télé : les films et séries de toutes les sources (vidéothèque du réseau, films libres, services),
 * comme l'onglet du téléphone. Sans texte : tout parcourir, trié (par source, ajout, nom, année, note), par genre,
 * films ou séries, sans le déjà vu, ou au hasard. Avec un texte : ce qui y répond, avec les mêmes réglages.
 * OK sur une affiche ouvre sa fiche.
 */
@Composable
fun SearchScreen() {
    val ctx = LocalContext.current
    val c = MaterialTheme.colorScheme
    val prefs = remember { ctx.getSharedPreferences("search", android.content.Context.MODE_PRIVATE) }
    var query by rememberSaveable { mutableStateOf("") }
    var kind by rememberSaveable { mutableStateOf<String?>(null) }
    var genre by rememberSaveable { mutableStateOf<String?>(null) }
    var sort by remember { mutableStateOf(prefs.getString("sort", "source") ?: "source") }
    var desc by remember { mutableStateOf(prefs.getBoolean("desc", true)) }
    var hideWatched by remember { mutableStateOf(prefs.getBoolean("hide_watched", false)) }

    val iptvLists by com.rollandostudio.universaltvcast.data.IptvStore.lists.collectAsState()
    val freeFilms by Xtream.freeOn.collectAsState()
    val kid = kidProfile()
    val profile by com.rollandostudio.universaltvcast.data.Profiles.current.collectAsState()
    val accounts = remember(iptvLists, freeFilms, kid) { if (kid) emptyList() else Xtream.accounts(iptvLists, freeFilms) }
    val vod by produceState(HomeFeed.VodData.EMPTY, accounts) { value = if (accounts.isEmpty()) HomeFeed.VodData.EMPTY else HomeFeed.vod(accounts) }
    val libItems by Videotheque.items.collectAsState()
    val libRoots by Videotheque.roots.collectAsState()
    val watched by LanStore.watched.collectAsState()
    val q = remember(query) { fold(query.trim()) }
    val lib = remember(libItems, libRoots, q, profile) {
        (if (q.length >= 2) Videotheque.search(query, libItems, libRoots) else Videotheque.browse(libItems, libRoots)).map { HomeFeed.Lib(it) }
    }
    val everything = remember(lib, vod, q) {
        lib + (vod.movies + vod.series).filter { q.length < 2 || fold(it.title).contains(q) }
    }
    fun isSeries(i: HomeFeed.Item) = (i as? HomeFeed.Lib)?.tile?.episodes != null || (i as? HomeFeed.Vod)?.series != null
    val all = remember(everything, kind) {
        everything.filter { when (kind) { "MOVIES" -> !isSeries(it); "SERIES" -> isSeries(it); else -> true } }
    }
    val gName: (String) -> String = remember(ctx) { { code: String ->
        val id = ctx.resources.getIdentifier("genre_" + code.replace("-", "").replace(" ", "").lowercase(), "string", ctx.packageName)
        if (id != 0) ctx.getString(id) else code
    } }
    val genres = remember(all) { HomeFeed.genreList(all, gName) }
    val shown = remember(all, genre, sort, desc, hideWatched, watched) {
        all.filter { i -> genre.let { g -> g == null || HomeFeed.hasGenre(i, g, gName) } }
            .filter { !hideWatched || !HomeFeed.seen(it, watched) }
            .let { if (sort == "source") it else HomeFeed.sorted(it, sort, desc) }
    }
    val badge: (HomeFeed.Item) -> String? = when (sort) {
        "year" -> { i -> HomeFeed.year(i)?.toString() }
        "rating" -> { i -> i.rating?.let { r -> "★ " + String.format(java.util.Locale.getDefault(), "%.1f", if (r > 10) r / 10 else r) } }
        else -> { _ -> null }
    }
    val open = { i: HomeFeed.Item -> TvNav.go(Screen.Detail(i, Screen.Search)) }

    // La sélection arrive sur « Trier » (pas sur la recherche : le clavier ne s'ouvre que si on la choisit).
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { kotlinx.coroutines.delay(150); runCatching { first.requestFocus() } }
    val keyboard = LocalSoftwareKeyboardController.current
    // Dire ce qu'on cherche : la reconnaissance vocale de la télé (Google), si elle en a une.
    val speech = remember { Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM) }
    val canSpeak = remember { speech.resolveActivity(ctx.packageManager) != null }
    val listen = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let { query = it }
    }
    Column(Modifier.fillMaxSize().padding(top = 40.dp)) {
        Row(Modifier.padding(start = 40.dp, end = 40.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(stringResource(R.string.tab_search), style = MaterialTheme.typography.displaySmall)
            // Le champ est un bouton : passer dessus n'ouvre pas le clavier, OK l'ouvre ; « Rechercher » ou Retour le referme.
            var editing by remember { mutableStateOf(false) }
            val field = remember { FocusRequester() }
            val box = remember { FocusRequester() }
            var refocus by remember { mutableStateOf(false) }  // après « Rechercher », la sélection revient sur le champ
            var had by remember { mutableStateOf(false) }  // le champ a eu le focus : le perdre le referme
            if (editing) {
                LaunchedEffect(Unit) { runCatching { field.requestFocus() }; keyboard?.show() }
                OutlinedTextField(query, { query = it }, singleLine = true,
                    modifier = Modifier.width(460.dp).focusRequester(field).onFocusChanged { if (it.isFocused) had = true else if (had) { had = false; editing = false } },
                    placeholder = { Text(stringResource(R.string.search_hint)) }, leadingIcon = { Icon(Icons.Rounded.Search, null) },
                    shape = RoundedCornerShape(28.dp), keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { keyboard?.hide(); had = false; refocus = true; editing = false }))
            } else {
                LaunchedEffect(Unit) { if (refocus) { refocus = false; runCatching { box.requestFocus() } } }
                Row(Modifier.width(460.dp).height(56.dp).focusRequester(box).tvSelectable(corner = 28.dp, scale = 1.03f) { editing = true }
                    .clip(RoundedCornerShape(28.dp)).border(1.dp, c.outline, RoundedCornerShape(28.dp)).padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(Icons.Rounded.Search, null, tint = c.onSurfaceVariant)
                    Text(query.ifEmpty { stringResource(R.string.search_hint) }, color = if (query.isEmpty()) c.onSurfaceVariant else c.onSurface,
                        style = MaterialTheme.typography.bodyLarge, maxLines = 1)
                }
            }
            if (canSpeak) Chip(Icons.Rounded.Mic, stringResource(R.string.tv_voice), false) { runCatching { listen.launch(speech) } }
        }
        // Les réglages, en une rangée (flèches comme dans un dossier du téléphone : ↓ croissant, ↑ décroissant) : trier, masquer les vus, au hasard, films ou séries, puis les genres.
        LazyRow(contentPadding = PaddingValues(start = 40.dp, end = 40.dp, top = 20.dp, bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            item {
                Box {
                    var menu by remember { mutableStateOf(false) }
                    val labels = mapOf("source" to R.string.search_sort_source, "recent" to R.string.lan_sort_recent, "name" to R.string.lan_sort_name,
                        "year" to R.string.lan_sort_year, "rating" to R.string.lan_sort_rating)
                    Chip(Icons.AutoMirrored.Rounded.Sort, stringResource(R.string.lan_sort) + " : " + stringResource(labels.getValue(sort)) +
                        if (sort == "source") "" else if (desc) " ↑" else " ↓", sort != "source", Modifier.focusRequester(first)) { menu = true }
                    DropdownMenu(menu, onDismissRequest = { menu = false }, shape = RoundedCornerShape(16.dp)) {
                        labels.forEach { (key, label) ->
                            DropdownMenuItem(
                                text = { Text(stringResource(label) + if (sort == key && key != "source") (if (desc) "  ↑" else "  ↓") else "") },
                                leadingIcon = { if (sort == key) Icon(Icons.Rounded.Check, null, tint = c.primary) else Spacer(Modifier.size(24.dp)) },
                                onClick = {
                                    // Retoucher le tri choisi en inverse le sens ; un nouveau tri part dans son sens naturel.
                                    if (sort == key) desc = !desc else { sort = key; desc = key != "name" }
                                    prefs.edit().putString("sort", sort).putBoolean("desc", desc).apply()
                                    menu = false
                                })
                        }
                    }
                }
            }
            item {
                Chip(if (hideWatched) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, stringResource(R.string.lan_hide_watched), hideWatched) {
                    hideWatched = !hideWatched; prefs.edit().putBoolean("hide_watched", hideWatched).apply()
                }
            }
            if (shown.size >= 2) item {
                Chip(Icons.Rounded.Casino, stringResource(R.string.lan_random), false) {
                    shown.filter { !HomeFeed.seen(it, watched) }.ifEmpty { shown }.randomOrNull()?.let(open)
                }
            }
            item { Divider() }
            item { Chip(null, stringResource(R.string.xtream_all), kind == null) { kind = null } }
            item { Chip(Icons.Rounded.Movie, stringResource(R.string.fav_icon_movie), kind == "MOVIES") { kind = if (kind == "MOVIES") null else "MOVIES" } }
            if (everything.any(::isSeries)) item {
                Chip(Icons.Rounded.VideoLibrary, stringResource(R.string.fav_icon_series), kind == "SERIES") { kind = if (kind == "SERIES") null else "SERIES" }
            }
            if (genres.size >= 2) {
                item { Divider() }
                items(genres) { g -> Chip(null, g, genre == g) { genre = if (genre == g) null else g } }
            }
        }
        if (shown.isEmpty()) {
            Text(stringResource(if (everything.isEmpty() && q.length < 2) R.string.tv_empty_body else R.string.search_none),
                style = MaterialTheme.typography.titleMedium, color = c.onSurfaceVariant, modifier = Modifier.padding(start = 40.dp, top = 24.dp, end = 300.dp))
            return@Column
        }
        LazyVerticalGrid(
            columns = GridCells.Adaptive(120.dp),
            contentPadding = PaddingValues(start = 40.dp, end = 40.dp, top = 16.dp, bottom = 60.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            fun cards(list: List<HomeFeed.Item>) = items(list.size, key = { list[it].key }) { k ->
                val it0 = list[k]
                Box(contentAlignment = Alignment.Center) { PosterCard(it0.poster, it0.title, badge = badge(it0), onFocus = {}) { open(it0) } }
            }
            if (sort == "source") {
                // Par source : « Mes vidéos », « Films libres », « Mes services », chacun sous son titre.
                val groups = shown.groupBy { i -> if (i is HomeFeed.Lib) 0 else if ((i as HomeFeed.Vod).account == Xtream.FREE) 1 else 2 }
                listOf(0 to R.string.sources_videos, 1 to R.string.free_title, 2 to R.string.search_src_services).forEach { (g, t) ->
                    val list = groups[g].orEmpty()
                    if (list.isEmpty()) return@forEach
                    item(key = "h$g", span = { GridItemSpan(maxLineSpan) }) {
                        Text(stringResource(t), style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 6.dp))
                    }
                    cards(list)
                }
            } else cards(shown)
        }
    }
}

/** Une puce de réglage : allumée (couleur de l'appli) quand elle est choisie. */
@Composable
private fun Chip(icon: ImageVector?, label: String, on: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Row(modifier.height(42.dp).tvSelectable(corner = 21.dp, scale = 1.06f, onClick = onClick).clip(RoundedCornerShape(21.dp))
        .background(if (on) c.primary else Color.White.copy(alpha = 0.12f)).padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
        val tint = if (on) c.onPrimary else Color.White
        icon?.let { Icon(it, null, tint = tint, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)) }
        Text(label, color = tint, style = MaterialTheme.typography.titleSmall, maxLines = 1)
    }
}

@Composable
private fun Divider() = Box(Modifier.width(1.dp).height(24.dp).background(MaterialTheme.colorScheme.outlineVariant))

private fun fold(s: String) = Normalizer.normalize(s, Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").lowercase()

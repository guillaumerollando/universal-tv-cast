package com.rollandostudio.universaltvcast.ui

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import android.text.format.Formatter
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.rollandostudio.universaltvcast.R
import com.rollandostudio.universaltvcast.data.Downloads
import com.rollandostudio.universaltvcast.download.DownloadService
import com.rollandostudio.universaltvcast.lan.Videotheque
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Une vidéo du NAS qu'on peut garder sur le téléphone. */
internal data class DlReq(val source: String, val name: String, val title: String, val poster: String?, val backdrop: String?,
                          val series: String? = null, val season: Int? = null, val episode: Int? = null, val durSec: Double? = null,
                          val mime: String? = null, val device: String? = null)

/** Ce qu'on propose de télécharger depuis une fiche : un film, ou (série) le prochain épisode et la suite de sa saison. */
internal data class DlScope(val label: String?, val items: List<DlReq>)

internal fun dlReqOf(i: Videotheque.Item, title: String = i.title): DlReq? {
    // Seulement ce qui vient d'un partage ou d'un serveur multimédia du réseau (pas un service de chaînes).
    if (!i.url.startsWith("content:") && !i.url.startsWith("http")) return null
    val p = com.rollandostudio.universaltvcast.lan.Catalog.parse(i.name)
    return DlReq(i.url, i.name, title, i.poster, i.backdrop, i.seriesTitle.takeIf { i.series != null }, p.season, p.episode, i.dur, i.mime,
        Videotheque.roots.value.firstOrNull { it.key == i.root }?.deviceName)
}

/** Série : le prochain épisode, et la suite de sa saison (s'il en reste plus d'un). */
@Composable
internal fun seriesScopes(t: Videotheque.Tile, next: Videotheque.Item?): List<DlScope> {
    val from = next ?: return emptyList()
    val eps = Videotheque.episodes(t)
    val p = com.rollandostudio.universaltvcast.lan.Catalog.parse(from.name)
    val rest = eps.drop(eps.indexOf(from).coerceAtLeast(0)).filter { com.rollandostudio.universaltvcast.lan.Catalog.parse(it.name).season == p.season }
    fun req(e: Videotheque.Item) = dlReqOf(e, "${t.title} · S${com.rollandostudio.universaltvcast.lan.Catalog.parse(e.name).season ?: 1}" +
        " E${com.rollandostudio.universaltvcast.lan.Catalog.parse(e.name).episode ?: 1}")
    val one = listOfNotNull(req(from))
    val out = mutableListOf(DlScope(stringResource(R.string.dl_next_ep, p.season ?: 1, p.episode ?: 1), one))
    if (rest.size > 1) out += DlScope(stringResource(R.string.dl_season, p.season ?: 1) + " · " +
        pluralStringResource(R.plurals.lan_episodes, rest.size, rest.size), rest.mapNotNull(::req))
    return out.filter { it.items.isNotEmpty() }
}

private fun lightBps(): Long = if (DownloadService.hasHevcEncoder()) 1_300_000L + 128_000 else 2_000_000L + 128_000

private suspend fun sizeOf(ctx: Context, url: String): Long? = withContext(Dispatchers.IO) {
    runCatching {
        if (url.startsWith("content:")) ctx.contentResolver.query(Uri.parse(url), arrayOf(OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getLong(0).takeIf { it > 0 } else null
        } else {
            val c = java.net.URL(url).openConnection() as java.net.HttpURLConnection
            try { c.requestMethod = "HEAD"; c.connectTimeout = 5000; c.contentLengthLong.takeIf { it > 0 } } finally { c.disconnect() }
        }
    }.getOrNull()
}

private suspend fun durationOf(ctx: Context, r: DlReq): Double? = r.durSec?.takeIf { it > 60 } ?: withContext(Dispatchers.IO) {
    runCatching {
        val m = MediaMetadataRetriever()
        try {
            if (r.source.startsWith("content:")) m.setDataSource(ctx, Uri.parse(r.source)) else m.setDataSource(r.source, HashMap())
            m.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()?.let { it / 1000.0 }
        } finally { runCatching { m.release() } }
    }.getOrNull()
}

private fun start(ctx: Context, items: List<DlReq>, light: Boolean) {
    // Dans l'ordre (le service prend le plus ancien en attente : la liste est rangée du plus récent au plus ancien).
    items.reversed().forEach { r ->
        if (Downloads.local(r.source) != null) return@forEach
        Downloads.add(Downloads.Dl(r.source, r.name, r.title, r.poster, r.backdrop, r.series, r.season, r.episode, light,
            Downloads.fileFor(r.name, light, r.mime).path, durSec = r.durSec, mime = r.mime))
    }
    DownloadService.kick(ctx)
}

/**
 * Le bouton « Télécharger » d'une fiche : une flèche ; un cercle qui se remplit pendant le téléchargement ; une coche
 * quand c'est sur le téléphone. Un appui ouvre le choix (qualité d'origine ou plus léger), l'arrêt, ou le retrait.
 */
@Composable
internal fun DownloadButton(scopes: List<DlScope>) {
    if (scopes.isEmpty()) return
    val all by Downloads.list.collectAsState()
    val c = MaterialTheme.colorScheme
    val mine = scopes.first().items.mapNotNull { r -> all.firstOrNull { it.source == r.source } }
    val everything = scopes.flatMap { it.items }.mapNotNull { r -> all.firstOrNull { it.source == r.source } }
    val running = everything.filter { it.state == Downloads.State.WAITING || it.state == Downloads.State.RUNNING }
    val failed = everything.firstOrNull { it.state == Downloads.State.FAILED }
    val done = mine.isNotEmpty() && mine.size == scopes.first().items.size && mine.all { it.done }
    var dialog by remember { mutableStateOf(false) }
    OutlinedButton(onClick = { dialog = true }, modifier = Modifier.height(58.dp), shape = RoundedCornerShape(18.dp),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp)) {
        when {
            running.isNotEmpty() -> Box(contentAlignment = Alignment.Center) {
                val f = running.firstOrNull { it.state == Downloads.State.RUNNING }?.fraction ?: 0f
                CircularProgressIndicator(progress = { f }, modifier = Modifier.size(24.dp), strokeWidth = 2.5.dp, trackColor = c.surfaceContainerHighest)
            }
            failed != null -> Icon(Icons.Rounded.ErrorOutline, stringResource(R.string.cd_download), tint = c.error)
            done -> Icon(Icons.Rounded.DownloadDone, stringResource(R.string.cd_download), tint = c.primary)
            else -> Icon(Icons.Rounded.Download, stringResource(R.string.cd_download), tint = c.onSurfaceVariant)
        }
    }
    if (!dialog) return
    val ctx = LocalContext.current
    val close = { dialog = false }
    when {
        running.isNotEmpty() -> AlertDialog(onDismissRequest = close,
            title = { Text(stringResource(R.string.dl_stop_q)) },
            text = { Text(running.joinToString("\n") { d -> d.title + "  ·  " + (d.fraction * 100).toInt() + " %" }) },
            confirmButton = { TextButton(onClick = { running.forEach { Downloads.remove(it.source) }; close() }) { Text(stringResource(R.string.dl_stop)) } },
            dismissButton = { TextButton(onClick = close) { Text(stringResource(R.string.dl_keep_going)) } })
        failed != null -> AlertDialog(onDismissRequest = close,
            title = { Text(failed.title) },
            text = { Text(stringResource(when (failed.why) {
                DownloadService.WHY_SPACE -> R.string.dl_failed_space
                DownloadService.WHY_LIGHT -> R.string.dl_failed_light
                else -> R.string.dl_failed_network
            })) },
            confirmButton = {
                TextButton(onClick = {
                    // Échec de l'allègement : on repart sur la copie telle quelle.
                    val light = failed.light && failed.why != DownloadService.WHY_LIGHT
                    everything.filter { it.state == Downloads.State.FAILED }.forEach { d ->
                        Downloads.remove(d.source)
                        Downloads.add(d.copy(light = light, file = Downloads.fileFor(d.name, light, d.mime).path, bytes = 0, total = 0))
                    }
                    DownloadService.kick(ctx); close()
                }) { Text(stringResource(if (failed.why == DownloadService.WHY_LIGHT) R.string.dl_original else R.string.dl_retry)) }
            },
            dismissButton = { TextButton(onClick = { everything.filter { it.state == Downloads.State.FAILED }.forEach { Downloads.remove(it.source) }; close() }) {
                Text(stringResource(R.string.dl_remove)) } })
        done -> {
            val held = everything.filter { it.done }
            AlertDialog(onDismissRequest = close,
                title = { Text(stringResource(R.string.dl_remove_q)) },
                text = { Text(stringResource(R.string.dl_remove_sub, Formatter.formatShortFileSize(ctx, held.sumOf { it.size }))) },
                confirmButton = { TextButton(onClick = { held.forEach { Downloads.remove(it.source) }; close() }) { Text(stringResource(R.string.dl_remove)) } },
                dismissButton = { TextButton(onClick = close) { Text(stringResource(R.string.action_cancel)) } })
        }
        else -> ChooseDialog(scopes, close)
    }
}

/** Le choix : quoi (série : cet épisode ou la saison), et comment (qualité d'origine, ou plus léger), avec les tailles. */
@Composable
private fun ChooseDialog(scopes: List<DlScope>, close: () -> Unit) {
    val ctx = LocalContext.current
    val c = MaterialTheme.colorScheme
    var pick by remember { mutableStateOf(0) }
    val scope = scopes[pick.coerceIn(scopes.indices)]
    val free = remember { Downloads.freeBytes() }
    // Taille de l'original ; -1 : le NAS ne répond pas (éteint, ou pas sur ce Wi-Fi) : on le dit avant tout.
    val original by produceState<Long?>(null, scope) {
        val sizes = scope.items.map { sizeOf(ctx, it.source) }
        value = if (sizes.first() == null) -1L else sizes.filterNotNull().sum()
    }
    if (original == -1L) {
        AlertDialog(onDismissRequest = close,
            title = { Text(stringResource(R.string.dl_title)) },
            text = { Text(stringResource(R.string.dl_unreachable, scope.items.first().device ?: "NAS")) },
            confirmButton = { TextButton(onClick = close) { Text(stringResource(R.string.action_ok)) } })
        return
    }
    // Version légère : d'après la durée (celle du premier, pour une saison) et le débit choisi.
    val light by produceState<Long?>(null, scope) {
        value = durationOf(ctx, scope.items.first())?.let { (it * lightBps() / 8).toLong() * scope.items.size }
    }
    val lightWorth = light != null && (original == null || light!! < original!! * 0.7)
    AlertDialog(onDismissRequest = close,
        title = { Text(stringResource(R.string.dl_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (scopes.size > 1) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    scopes.forEachIndexed { i, s -> FilterChip(selected = i == pick, onClick = { pick = i }, label = { Text(s.label.orEmpty(), maxLines = 1) }) }
                }
                Option(stringResource(R.string.dl_original), stringResource(R.string.dl_original_sub, original?.let { Formatter.formatShortFileSize(ctx, it) } ?: "…"),
                    enabled = original != null && original!! + MARGIN < free, waiting = original == null) { start(ctx, scope.items, light = false); close() }
                if (lightWorth || light == null) Option(stringResource(R.string.dl_light),
                    stringResource(R.string.dl_light_sub, light?.let { "≈ " + Formatter.formatShortFileSize(ctx, it) } ?: "…"),
                    enabled = light != null && light!! + MARGIN < free, waiting = light == null) { start(ctx, scope.items, light = true); close() }
                Text(stringResource(R.string.dl_free, Formatter.formatShortFileSize(ctx, free)), style = MaterialTheme.typography.labelMedium,
                    color = if (original != null && original!! + MARGIN >= free) c.error else c.onSurfaceVariant)
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = close) { Text(stringResource(R.string.action_cancel)) } })
}

private const val MARGIN = 300L * 1024 * 1024

@Composable
private fun Option(title: String, sub: String, enabled: Boolean, waiting: Boolean = false, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Surface(shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, c.outlineVariant), color = c.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth().clickable(enabled = enabled, onClick = onClick)) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = if (enabled) c.onSurface else c.onSurface.copy(alpha = 0.4f))
            // En attente de la taille : « … », sans fausse alerte ; sinon, pas assez de place.
            Text(if (enabled || waiting) sub else stringResource(R.string.dl_no_space), style = MaterialTheme.typography.bodySmall,
                color = if (enabled || waiting) c.onSurfaceVariant else c.error)
        }
    }
}

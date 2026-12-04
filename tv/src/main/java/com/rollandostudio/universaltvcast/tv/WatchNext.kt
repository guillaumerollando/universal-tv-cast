package com.rollandostudio.universaltvcast.tv

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.tvprovider.media.tv.TvContractCompat
import androidx.tvprovider.media.tv.WatchNextProgram
import com.rollandostudio.universaltvcast.data.Library
import com.rollandostudio.universaltvcast.data.Recent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * « Continuer à regarder » sur l'accueil de la télé (Watch Next d'Android TV) : les vidéos commencées et pas finies,
 * comme notre rangée « Reprendre ». Choisir une vidéo ouvre l'appli et la reprend ([TvActivity] lit [EXTRA]).
 *
 * Limites (2026-12) : l'accueil des télés Android TV classiques (Sony, Philips, Shield…) affiche cette rangée ; celui
 * de Google TV l'ignore pour les applis qui ne sont pas partenaires de Google (programme Engage, réservé aux grandes
 * applis de vidéo), et Google annonce sa fin pour 2027. Sans effet ailleurs : rien n'échoue.
 */
object WatchNext {
    private const val TAG = "TvCastWatchNext"
    const val EXTRA = "resume_key"
    private const val MAX = 8

    @OptIn(FlowPreview::class)
    fun start(ctx: Context) {
        val app = ctx.applicationContext
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            Library.recents
                .map { list -> list.filter { !it.live && !it.finished && it.pos >= 30 && it.dur > 0 }.take(MAX) }
                .distinctUntilChanged()
                .debounce(4000)
                .collect { runCatching { publish(app, it) }.onFailure { e -> Log.i(TAG, "pas de rangée Watch Next : ${e.message}") } }
        }
    }

    /** Remplace nos vidéos de la rangée par [list] (les nôtres seulement). */
    private fun publish(ctx: Context, list: List<Recent>) {
        val cr = ctx.contentResolver
        cr.query(TvContractCompat.WatchNextPrograms.CONTENT_URI, arrayOf(TvContractCompat.BaseTvColumns._ID), null, null, null)?.use { c ->
            while (c.moveToNext()) cr.delete(TvContractCompat.buildWatchNextProgramUri(c.getLong(0)), null, null)
        }
        for (r in list) {
            // Une adresse propre à chaque vidéo : sinon Android prend l'ouverture pour celle de l'appli déjà ouverte
            // et la ramène simplement au premier plan, sans transmettre la vidéo choisie.
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse("tvcast-resume:" + Uri.encode(r.key)), ctx, TvActivity::class.java)
                .putExtra(EXTRA, r.key).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val p = WatchNextProgram.Builder()
                .setType(TvContractCompat.WatchNextPrograms.TYPE_CLIP)
                .setWatchNextType(TvContractCompat.WatchNextPrograms.WATCH_NEXT_TYPE_CONTINUE)
                .setLastEngagementTimeUtcMillis(r.time)
                .setTitle(com.rollandostudio.universaltvcast.lan.Catalog.displayTitle(r.seriesTitle))
                .setDescription(listOfNotNull(r.season?.let { s -> r.episode?.let { e -> "S$s · E$e" } }, r.pageUrl?.let { Uri.parse(it).host?.removePrefix("www.") }).joinToString(" · "))
                .setLastPlaybackPositionMillis((r.pos * 1000).toInt())
                .setDurationMillis((r.dur * 1000).toInt())
                .setInternalProviderId(r.key)
                .setIntentUri(Uri.parse(intent.toUri(Intent.URI_INTENT_SCHEME)))
                .apply { r.poster?.let { setPosterArtUri(Uri.parse(it)).setPosterArtAspectRatio(TvContractCompat.PreviewProgramColumns.ASPECT_RATIO_16_9) } }
                .build()
            cr.insert(TvContractCompat.WatchNextPrograms.CONTENT_URI, p.toContentValues())
        }
        Log.i(TAG, "rangée Continuer à regarder : ${list.size} vidéo(s)")
    }
}

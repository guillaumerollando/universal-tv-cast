package com.rollandostudio.universaltvcast.cast

import android.util.Log
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Écouter une radio sur le téléphone avant de la choisir (aperçu) : une seule à la fois, arrêtée en fermant la fenêtre.
 * [playing] : l'adresse de celle qu'on écoute ; [loading] : celle qui se connecte.
 */
object RadioPreview {
    private var player: ExoPlayer? = null
    private var app: android.content.Context? = null
    /** Message court quand une radio ne se laisse pas écouter (affiché par l'écran). */
    val failed = kotlinx.coroutines.flow.MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    fun init(ctx: android.content.Context) { app = ctx.applicationContext }
    private val _playing = MutableStateFlow<String?>(null)
    val playing: StateFlow<String?> = _playing
    private val _loading = MutableStateFlow<String?>(null)
    val loading: StateFlow<String?> = _loading

    /** Écoute [url], ou l'arrête si c'est déjà elle. */
    fun toggle(url: String) {
        if (_playing.value == url || _loading.value == url) { stop(); return }
        stop()
        _loading.value = url
        start(url, url)
    }

    /**
     * Écoute un style (les radios les plus écoutées de ces étiquettes) : la première qui répond. [key] identifie
     * l'aperçu (pour le bouton ▶ / ■).
     */
    fun toggleStyle(key: String, tags: List<String>) {
        if (_playing.value == key || _loading.value == key) { stop(); return }
        stop()
        _loading.value = key
        Thread({
            val url = Radio.stations(tags).asSequence().take(6).firstOrNull { st ->
                runCatching {
                    val c = com.rollandostudio.universaltvcast.net.Http.open(st.url, emptyMap(), connectTimeout = 6000, readTimeout = 6000)
                    try { c.responseCode in 200..299 } finally { c.disconnect() }
                }.getOrDefault(false)
            }?.url
            android.os.Handler(android.os.Looper.getMainLooper()).post {
                if (_loading.value != key) return@post
                if (url == null) { fail(); return@post }
                start(url, key)
            }
        }, "radio-preview").apply { isDaemon = true }.start()
    }

    /**
     * Lecture par ExoPlayer (le lecteur des vidéos de l'appli) : plus sûr que MediaPlayer avec les flux radio (ICY,
     * HE-AAC, redirections). Délai de 15 s : au-delà, la radio est jugée muette et on le dit.
     */
    private fun start(url: String, key: String) {
        val ctx = app ?: return stop()
        val p = ExoPlayer.Builder(ctx).build()
        player = p
        p.setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), false)
        p.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_READY && _loading.value == key) { _playing.value = key; _loading.value = null }
            }
            override fun onPlayerError(error: PlaybackException) {
                Log.i("TvCastRadio", "aperçu impossible : ${error.errorCodeName} ${error.message}")
                fail()
            }
        })
        p.setMediaItem(MediaItem.fromUri(url))
        p.playWhenReady = true
        p.prepare()
        main.postDelayed({ if (_loading.value == key) { Log.i("TvCastRadio", "aperçu : pas de son après 15 s"); fail() } }, 15_000)
    }

    private val main = android.os.Handler(android.os.Looper.getMainLooper())
    private fun fail() { stop(); failed.tryEmit(Unit) }

    fun stop() {
        main.removeCallbacksAndMessages(null)
        runCatching { player?.release() }
        player = null
        _playing.value = null
        _loading.value = null
    }
}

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
     * Écoute un style : la première de ses radios qui envoie vraiment du son (les sûres d'abord). Si le téléphone
     * n'arrive pas à la lire, on passe à la suivante. [key] identifie l'aperçu (pour le bouton ▶ / ■).
     */
    fun toggleStyle(key: String, mood: Ambiance.Mood) {
        if (_playing.value == key || _loading.value == key) { stop(); return }
        stop()
        _loading.value = key
        tryStyle(key, mood.picks, mood.stations().take(12))
    }

    private fun tryStyle(key: String, safe: List<Radio.Station>, left: List<Radio.Station>) {
        Thread({
            val f = Radio.openPreferred(safe, left)
            f?.stop()
            main.post {
                if (_loading.value != key) return@post
                if (f == null) { fail(); return@post }
                val rest = left.filter { it.url != f.station.url }
                start(f.station.url, key, onError = if (rest.isEmpty()) null else ({ tryStyle(key, safe.filter { it.url != f.station.url }, rest) }))
            }
        }, "radio-preview").apply { isDaemon = true }.start()
    }

    /**
     * Lecture par ExoPlayer (le lecteur des vidéos de l'appli) : plus sûr que MediaPlayer avec les flux radio (ICY,
     * HE-AAC, redirections). Délai de 15 s : au-delà, la radio est jugée muette et on le dit.
     */
    private fun start(url: String, key: String, onError: (() -> Unit)? = null) {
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
                if (onError != null && _loading.value == key) { release(); onError() } else fail()
            }
        })
        p.setMediaItem(MediaItem.fromUri(url))
        p.playWhenReady = true
        p.prepare()
        main.postDelayed({
            if (_loading.value == key && player === p) {
                Log.i("TvCastRadio", "aperçu : pas de son après 15 s")
                if (onError != null) { release(); onError() } else fail()
            }
        }, 15_000)
    }

    private val main = android.os.Handler(android.os.Looper.getMainLooper())
    private fun fail() { stop(); failed.tryEmit(Unit) }

    /** Libère le lecteur sans changer l'état (on passe à la radio suivante). */
    private fun release() {
        main.removeCallbacksAndMessages(null)
        runCatching { player?.release() }
        player = null
    }

    fun stop() {
        release()
        _playing.value = null
        _loading.value = null
    }
}

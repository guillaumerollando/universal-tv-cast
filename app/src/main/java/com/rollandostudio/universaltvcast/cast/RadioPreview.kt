package com.rollandostudio.universaltvcast.cast

import android.media.AudioAttributes
import android.media.MediaPlayer
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Écouter une radio sur le téléphone avant de la choisir (aperçu) : une seule à la fois, arrêtée en fermant la fenêtre.
 * [playing] : l'adresse de celle qu'on écoute ; [loading] : celle qui se connecte.
 */
object RadioPreview {
    private var player: MediaPlayer? = null
    private val _playing = MutableStateFlow<String?>(null)
    val playing: StateFlow<String?> = _playing
    private val _loading = MutableStateFlow<String?>(null)
    val loading: StateFlow<String?> = _loading

    /** Écoute [url], ou l'arrête si c'est déjà elle. */
    fun toggle(url: String) {
        if (_playing.value == url || _loading.value == url) { stop(); return }
        stop()
        _loading.value = url
        runCatching {
            player = MediaPlayer().apply {
                setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                setDataSource(url)
                setOnPreparedListener { if (_loading.value == url) { it.start(); _playing.value = url; _loading.value = null } }
                setOnErrorListener { _, what, extra -> Log.i("TvCastRadio", "aperçu impossible ($what/$extra)"); stop(); true }
                prepareAsync()
            }
        }.onFailure { stop() }
    }

    fun stop() {
        runCatching { player?.release() }
        player = null
        _playing.value = null
        _loading.value = null
    }
}

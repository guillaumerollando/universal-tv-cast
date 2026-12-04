package com.rollandostudio.universaltvcast.cast

/**
 * Une télé reliée qui a l'appli (voir link/PhoneLink) : elle lit la vidéo elle-même ; le téléphone la pilote comme une
 * télé ordinaire (pause, position, arrêt) et suit où elle en est. Choisie dans la fenêtre « Télés » du téléphone.
 */
interface AppRemote {
    val name: String
    /** false : la télé n'a pas pu la prendre (pas joignable) ; l'envoi habituel suit. */
    suspend fun play(m: Media): Boolean
    /** null : la télé ne répond pas. */
    suspend fun status(): RemoteStatus?
    /** « toggle », « seek » (vers [value] secondes) ou « stop ». */
    suspend fun control(action: String, value: Double = 0.0)
}

/** Où en est la télé : [active] faux quand elle ne lit plus rien (vidéo finie, arrêtée à la télécommande). */
data class RemoteStatus(val active: Boolean, val playing: Boolean, val position: Double, val duration: Double, val live: Boolean)

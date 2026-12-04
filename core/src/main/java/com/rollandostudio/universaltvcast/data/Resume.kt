package com.rollandostudio.universaltvcast.data

/**
 * La règle de reprise, la même pour toutes les sources (réseau, films libres, services, replay, sites, récents) et sur
 * le téléphone comme sur la télé : on repart 5 s avant l'endroit où l'on s'était arrêté, pour retrouver le fil ;
 * arrêté avant 30 s (on n'avait fait que regarder le début) ou vidéo finie : on repart du début.
 */
object Resume {
    /** Recul avant l'arrêt, pour retrouver le fil. */
    const val BACK = 5.0
    /** En deçà, la vidéo n'était pas vraiment commencée. */
    const val MIN = 30.0

    /** Où reprendre (secondes), ou 0 pour le début. [dur] n'est pas utilisé ici : la fin est déjà dans [finished]. */
    @Suppress("UNUSED_PARAMETER")
    fun at(pos: Double, dur: Double, finished: Boolean): Double =
        if (finished || pos < MIN) 0.0 else pos - BACK

    /** Fini, ou presque (le générique) : 5 minutes avant la fin d'un film, environ 8 % pour un épisode. */
    fun finished(pos: Double, dur: Double, done: Boolean): Boolean =
        done || (dur > 60 && pos >= dur - minOf(300.0, dur * 0.08))
}

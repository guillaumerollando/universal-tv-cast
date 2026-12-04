package com.rollandostudio.universaltvcast.data

import com.rollandostudio.universaltvcast.cast.Media
import com.rollandostudio.universaltvcast.lan.LanStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Rouvrir une vidéo d'après sa seule adresse (« Épisode suivant », « Reprendre »), la même chose sur le téléphone et
 * la télé : un film ou un épisode d'un service se rouvre directement ; une vidéo du réseau aussi, une fois l'appareil
 * joint ; le reste est une page de site, à ouvrir dans le navigateur (qui y repère la vidéo).
 */
object Resolver {
    sealed interface Result {
        /** Prête à lancer (reprise comprise, [Resume]). */
        data class Ready(val media: Media) : Result
        /** Vidéo du réseau dont l'appareil ne répond pas (éteint, hors du Wi-Fi) : [device] à nommer dans le message. */
        data class Unreachable(val device: String) : Result
        /** Une page de site : au navigateur de trouver sa vidéo. */
        data class Web(val url: String) : Result
    }

    /** Ce qu'il faut faire de [url]. Peut joindre l'appareil du réseau (6 s au plus) : hors du fil principal. */
    suspend fun mediaFor(url: String): Result {
        Xtream.mediaFor(url)?.let { return Result.Ready(it) }
        val lan = LanStore.mediaFor(url) ?: return Result.Web(url)
        // L'appareil d'abord : éteint ou hors du Wi-Fi, on le dit clairement plutôt qu'un échec de lecture.
        val ok = withContext(Dispatchers.IO) { LanStore.reachable(url) }
        return if (ok) Result.Ready(lan) else Result.Unreachable(LanStore.deviceName(url))
    }
}

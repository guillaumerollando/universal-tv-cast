package com.rollandostudio.universaltvcast.tv

import android.app.Activity
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.rollandostudio.universaltvcast.browser.PageResolver
import com.rollandostudio.universaltvcast.cast.Media
import com.rollandostudio.universaltvcast.cast.TvCast
import com.rollandostudio.universaltvcast.data.Recent
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch

/**
 * Reprendre une vidéo de site sur la télé : son adresse gardée a souvent expiré (jeton, signature), alors on retrouve
 * la vidéo dans sa page ([PageResolver]), comme le navigateur du téléphone, puis on reprend là où on s'était arrêté.
 * Pendant la recherche, le lecteur affiche « Je retrouve la vidéo sur … » ([finding]). Rien trouvé : on tente
 * l'adresse gardée ; si elle ne répond plus, le lecteur propose d'essayer depuis le téléphone (comme avant).
 */
object SiteResume {
    /** Le site où l'on cherche la vidéo (« arte.tv »), null sinon. */
    var finding by mutableStateOf<String?>(null)
        private set
    private val scope = MainScope()
    private var job: Job? = null

    fun start(activity: Activity, rec: Recent, startSec: Double) {
        TvNav.go(Screen.Player)
        search(activity, rec.toMedia().copy(posterUrl = rec.poster), startSec)
    }

    /** « Réessayer » sur une vidéo de site qui ne répond pas : on la recherche de nouveau dans sa page. */
    fun retry(activity: Activity, m: Media) = search(activity, m, m.startSec)

    /** Cherche la vidéo de la page de [fallback] ; rien trouvé : [fallback] (l'adresse gardée). */
    private fun search(activity: Activity, fallback: Media, startSec: Double) {
        val page = fallback.pageUrl?.takeIf { it.startsWith("http") } ?: run { TvCast.open(fallback.copy(startSec = startSec)); return }
        cancel()
        TvCast.stop()
        finding = Uri.parse(page).host?.removePrefix("www.") ?: page
        job = scope.launch {
            val found = runCatching { PageResolver.find(activity, page) }.getOrNull()
            finding = null
            if (TvNav.current != Screen.Player) return@launch
            val m = found?.let { it.copy(posterUrl = it.posterUrl ?: fallback.posterUrl, backdropUrl = it.backdropUrl ?: fallback.posterUrl) } ?: fallback
            TvCast.open(m.copy(startSec = startSec))
        }
    }

    /** Retour pendant la recherche : on arrête de chercher. */
    fun cancel() { job?.cancel(); job = null; finding = null }
}

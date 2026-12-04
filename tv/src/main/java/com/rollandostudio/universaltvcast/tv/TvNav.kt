package com.rollandostudio.universaltvcast.tv

import androidx.compose.runtime.mutableStateListOf
import com.rollandostudio.universaltvcast.lan.LanStore

/** Les écrans de l'appli télé. Le menu en ouvre cinq ; les autres s'ouvrent depuis l'accueil. */
sealed class Screen {
    data object Home : Screen()
    data object Search : Screen()
    data object Channels : Screen()
    data object Ambiance : Screen()
    data object Settings : Screen()
    data class Folder(val folder: LanStore.Folder, val path: List<Pair<String, String>> = emptyList()) : Screen()
    data object Player : Screen()
    data object AmbiancePlay : Screen()
    data object Link : Screen()
    /** La fiche d'un film ou d'une série (accueil, recherche). */
    data class Detail(val item: com.rollandostudio.universaltvcast.data.HomeFeed.Item) : Screen()
}

/** Pile des écrans : Retour revient au précédent ; les entrées du menu repartent de l'accueil. */
object TvNav {
    val stack = mutableStateListOf<Screen>(Screen.Home)
    val current: Screen get() = stack.last()
    fun go(s: Screen) { if (current != s) stack.add(s) }
    fun menu(s: Screen) { stack.clear(); stack.add(Screen.Home); if (s != Screen.Home) stack.add(s) }
    /** Où l'on était sur l'accueil (rangée, vignette) : on y revient en sortant du lecteur ou d'une fiche. */
    var homeSpot: Pair<Int, Int>? = null

    /** false : on est à l'accueil (Retour quitte l'appli). */
    fun back(): Boolean = if (stack.size > 1) { stack.removeAt(stack.lastIndex); true } else false
}

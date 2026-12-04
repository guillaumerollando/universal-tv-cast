package com.rollandostudio.universaltvcast.tv

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color

/**
 * Le style de la sélection, en essai (5 propositions à départager par Guillaume, 2026-12-04) :
 *  A aura douce + liseré de l'appli ; B aura seule, ample ; C liseré à la couleur de l'affiche ;
 *  D lumière d'ambiance (le haut de l'écran prend la couleur de la sélection) ; E relief (soulevée, ombre, reflet) ;
 *  F bandeau cinéma (image horizontale du film en haut) ; G fond plein écran assombri (habillages Kodi) ;
 *  H affiche qui s'ouvre en format cinéma (Netflix 2025) ; I projecteur (la rangée s'assombrit sauf la sélection) ;
 *  J néon (liseré lumineux aux couleurs de l'affiche qui tourne).
 * Choisi au lancement (version de débogage) : `adb shell am start -n …/.tv.TvActivity --es aura B`.
 * Une fois le choix fait, les autres styles disparaîtront du code.
 */
object TvLook {
    enum class Style { A, B, C, D, E, F, G, H, I, J }
    var style by mutableStateOf(Style.A)
    /** D : couleur de l'élément sélectionné, pour le haut de l'écran. */
    var ambient by mutableStateOf<Color?>(null)

    /** Avec un liseré blanc net, sans aura (F, G : l'image de fond fait le spectacle ; I : le projecteur). */
    val plain: Boolean get() = style in setOf(Style.F, Style.G, Style.I)
}

/** I : la rangée qui contient la sélection (ses autres vignettes s'assombrissent). */
val LocalRowFocused = androidx.compose.runtime.compositionLocalOf { false }

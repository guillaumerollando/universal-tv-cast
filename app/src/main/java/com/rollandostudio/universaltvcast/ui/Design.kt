package com.rollandostudio.universaltvcast.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp

/*
 * Les mesures communes du téléphone : un écran, une fenêtre, un bouton, une icône ne prennent jamais les leurs.
 * Les arrondis et les couleurs fixes sont dans le thème commun (Radius, AppColors, Palette : ui-common).
 * Les vignettes ont leur propre règle : Tiles et ChannelTiles.
 */

/** Un écran plein : ses marges sur les côtés (celles des vignettes) et la hauteur de son en-tête. */
internal object Screen {
    val edge = Tiles.edge
    val headerHeight = 64.dp
}

/** Une fenêtre glissante (réglages, fiche, choix de la télé) : marges sur les côtés, en bas, et entre ses blocs. */
internal object Sheet {
    val edge = 20.dp
    val bottom = 32.dp
    val gap = 12.dp
}

/**
 * Les grands boutons d'action (Lire, Caster, Réessayer…) : une seule hauteur. [heroHeight] : seulement le grand
 * bouton de lecture de la fiche d'un film.
 */
internal object Buttons {
    val height = 52.dp
    val heroHeight = 58.dp
    val icon = 18.dp
    val iconGap = 8.dp
}

/** Tailles d'icône : dans un texte ou un bouton, dans une rangée de liste, dans une pastille teintée. */
internal object IconSize {
    val small = 18.dp
    val row = 24.dp
    val badge = 42.dp
    /** Pastille ronde, plus petite (flèche « Tout voir » dans une vignette). */
    val badgeSmall = 32.dp
}

/** Transparences communes. */
internal object Alpha {
    /** Voile sur une image (pastille, chargement). */
    const val scrim = 0.55f
    /** Voile fort (bas d'une image sous un titre). */
    const val scrimStrong = 0.85f
    /** Fond teinté d'une icône (couleur d'accent très légère). */
    const val tint = 0.16f
    /** Texte secondaire posé sur une couleur (blanc un peu éteint). */
    const val onColorSecondary = 0.85f
    const val disabled = 0.38f
    /** Fond des pilules (filtres, recherche) : laisse deviner le fond d'ambiance. */
    const val pillBg = 0.9f
}

/** Écarts : entre deux pastilles, entre deux blocs empilés, entre deux rubriques. */
internal object Gaps {
    val chip = 6.dp
    val stack = 8.dp
    val section = 14.dp
}

/** Forme de tous les menus déroulants. */
internal val MenuShape = RoundedCornerShape(Radius.card)

package com.rollandostudio.universaltvcast.tv

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.zIndex

/**
 * Une vignette de rangée. Sélectionnée, elle grandit un peu avec un liseré blanc net et passe devant ses voisines ;
 * l'image du film s'affiche en grand dans le bandeau du haut de l'accueil ([Cinema]).
 * Choix de Guillaume (2026-12-04) parmi 10 propositions filmées : le « bandeau cinéma » ; les auras (couleurs de
 * l'affiche qui débordent) ont été jugées très moches, voir docs/appli-tele/propositions-selection.md.
 */
@Composable
fun TvCard(
    width: Dp, height: Dp, corner: Dp,
    modifier: Modifier = Modifier,
    onFocus: () -> Unit = {},
    onClick: () -> Unit,
    content: @Composable BoxScope.() -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    Box(Modifier.width(width).height(height).zIndex(if (focused) 1f else 0f)) {
        Box(modifier.matchParentSize()
            .tvSelectable(corner = corner, glow = false, borderColor = Color.White.copy(alpha = 0.92f),
                onFocusChange = { focused = it }, onFocus = onFocus, onClick = onClick)
            .clip(RoundedCornerShape(corner)).background(MaterialTheme.colorScheme.surfaceContainerHigh), content = content)
    }
}

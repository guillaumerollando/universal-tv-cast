package com.rollandostudio.universaltvcast.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Velocity

/**
 * À poser sur la liste d'une fenêtre glissante (`ModalBottomSheet`) : la fenêtre ne descend que si le geste vers le
 * bas a commencé page tout en haut (ou par sa poignée), comme une fenêtre glissante Android classique.
 *
 * Sans ça, la fenêtre de Material 3 se ferme toute seule : l'élan d'un défilement qui arrive en haut de la page lui
 * est passé, et un glissement après un appui sur un bouton peut tirer la fenêtre au lieu de faire défiler la page.
 */
@Composable
fun Modifier.sheetScroll(list: LazyListState): Modifier {
    val rule = remember(list) { SheetScrollRule() }
    return this
        // Où en est la page quand le doigt se pose (avant que la liste ne bouge).
        .pointerInput(rule) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                rule.fromTop = !list.canScrollBackward
            }
        }
        // La fenêtre se laisse aussi tirer directement au doigt : on garde pour la page tout glissement (au-delà du
        // seuil, pour que les touchers restent des touchers), sauf celui qui part vers le bas depuis le haut.
        .pointerInput(rule) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                var dragging = false
                do {
                    val e = awaitPointerEvent()
                    e.changes.forEach { ch ->
                        if (!dragging && (ch.position - down.position).getDistance() > viewConfiguration.touchSlop) dragging = true
                        val dy = ch.position.y - ch.previousPosition.y
                        if (dragging && ch.pressed && !(rule.fromTop && dy > 0f)) ch.consume()
                    }
                } while (e.changes.any { it.pressed })
            }
        }
        .nestedScroll(rule)
}

/** Le reste d'un défilement ou d'un élan ne va à la fenêtre que pour un geste vers le bas parti du haut de la page. */
private class SheetScrollRule : NestedScrollConnection {
    @Volatile var fromTop = true
    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource) =
        if (fromTop && available.y > 0f) Offset.Zero else available.copy(x = 0f)
    override suspend fun onPostFling(consumed: Velocity, available: Velocity) =
        if (fromTop && available.y > 0f) Velocity.Zero else available.copy(x = 0f)
}

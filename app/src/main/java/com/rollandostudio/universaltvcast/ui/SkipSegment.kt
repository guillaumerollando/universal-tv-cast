package com.rollandostudio.universaltvcast.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.rollandostudio.universaltvcast.R
import com.rollandostudio.universaltvcast.browser.Episodes
import com.rollandostudio.universaltvcast.cast.CastState
import com.rollandostudio.universaltvcast.cast.Skips
import com.rollandostudio.universaltvcast.cast.TvCast

/**
 * « Passer l'intro », « Passer le récap », « Passer le générique » (ou « Épisode suivant » pendant le générique de
 * fin, quand on le connaît) : visible seulement pendant le passage, comme sur les plateformes. Sur le téléphone comme
 * pour la télé (on déplace la lecture là où elle a lieu).
 */
@Composable
fun SkipSegmentButton(s: CastState, modifier: Modifier = Modifier) {
    // L'épisode suivant ne dépend que de la vidéo : pas recherché à chaque seconde de lecture.
    val next = remember(s.media, s.live) { s.nextEpisodeUrl() }
    // Le passage en cours, la règle commune ([Skips.current]) ; générique de fin d'un film : rien.
    val offer = Skips.current(s, next)
    val dur = s.duration
    AnimatedVisibility(offer != null, modifier = modifier, enter = fadeIn() + slideInHorizontally { it / 3 }, exit = fadeOut()) {
        if (offer == null) return@AnimatedVisibility
        val seg = offer.segment
        val toNext = offer.next != null
        val label = when {
            toNext -> R.string.next_episode
            seg.kind == Skips.Kind.INTRO -> R.string.skip_intro
            seg.kind == Skips.Kind.RECAP -> R.string.skip_recap
            else -> R.string.skip_credits
        }
        Button(
            onClick = {
                if (toNext) Nav.nextEpisode.value = offer.next
                else TvCast.seekTo(seg.end ?: dur, debounceMs = 0)
            },
            shape = RoundedCornerShape(Radius.row),
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
        ) {
            Icon(if (toNext) Icons.Rounded.SkipNext else Icons.Rounded.FastForward, null)
            Spacer(Modifier.width(8.dp))
            Text(stringResource(label))
        }
    }
}

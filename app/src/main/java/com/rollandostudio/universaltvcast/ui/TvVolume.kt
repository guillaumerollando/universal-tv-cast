package com.rollandostudio.universaltvcast.ui

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeDown
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.rollandostudio.universaltvcast.R
import com.rollandostudio.universaltvcast.cast.CastState
import com.rollandostudio.universaltvcast.cast.TvCast

/**
 * Le son de la télé, réglé depuis le téléphone : − / curseur / +. Seulement quand la télé l'accepte (Cast, ou DLNA
 * avec le service de rendu) ; les boutons de volume du téléphone font la même chose.
 */
@Composable
fun TvVolume(state: CastState, modifier: Modifier = Modifier) {
    if (state.onPhone || state.renderer == null || !TvCast.canSetVolume()) return
    LaunchedEffect(state.renderer.udn) { TvCast.loadVolume() }
    val v = state.volume
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { TvCast.setVolume((v ?: 0) - 5) }, enabled = v != null) {
            Icon(Icons.AutoMirrored.Rounded.VolumeDown, stringResource(R.string.cd_volume_down))
        }
        Slider(
            value = (v ?: 0).toFloat(), onValueChange = { TvCast.setVolume(it.toInt()) },
            valueRange = 0f..100f, enabled = v != null, modifier = Modifier.weight(1f),
        )
        IconButton(onClick = { TvCast.setVolume((v ?: 0) + 5) }, enabled = v != null) {
            Icon(Icons.AutoMirrored.Rounded.VolumeUp, stringResource(R.string.cd_volume_up))
        }
        Text(v?.toString() ?: "", Modifier.width(30.dp), style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.End)
    }
}

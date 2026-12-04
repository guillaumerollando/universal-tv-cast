package com.rollandostudio.universaltvcast.tv

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp

/** Écran pas encore construit pour la télé : on le dit simplement, avec le renvoi vers le téléphone. */
@Composable
fun SoonScreen(s: Screen) {
    val title = when (s) {
        Screen.Search -> R.string.tab_search; Screen.Channels -> R.string.home_channels
        Screen.Ambiance -> R.string.amb_title; else -> R.string.settings_title
    }
    Column(Modifier.padding(start = TvDims.edge, top = TvDims.top, end = TvDims.textEnd)) {
        Text(stringResource(title), style = MaterialTheme.typography.displaySmall)
        Text(stringResource(R.string.tv_soon_body), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 12.dp))
    }
}

package com.rollandostudio.universaltvcast.tv

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp

/**
 * Le bouton de la télé, le seul : une capsule, blanche translucide, ou pleine à la couleur de l'appli quand elle est
 * [on] (choix actif, profil de la télé, bouton principal « Lecture »). [big] : plus haute, pour le bouton principal
 * ou quand il y a une seconde ligne ([sub]). [dot] : une pastille de couleur devant (profil).
 */
@Composable
fun Pill(
    icon: ImageVector?, label: String, modifier: Modifier = Modifier,
    sub: String? = null, on: Boolean = false, big: Boolean = false, dot: Color? = null, onFocus: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    val c = MaterialTheme.colorScheme
    val tall = big || sub != null
    val h = if (tall) TvDims.buttonBig else TvDims.button
    val ink = if (on) c.onPrimary else Color.White
    Row(modifier.height(h).tvSelectable(corner = h / 2, scale = TvDims.scaleButton, onFocus = onFocus, onClick = onClick).clip(CircleShape)
        .background(if (on) c.primary else TvColors.buttonBg).padding(horizontal = if (big) 26.dp else 20.dp),
        verticalAlignment = Alignment.CenterVertically) {
        dot?.let { Box(Modifier.size(12.dp).clip(CircleShape).background(it)); Spacer(Modifier.width(10.dp)) }
        icon?.let { Icon(it, null, tint = ink, modifier = Modifier.size(if (big) 26.dp else 20.dp)); Spacer(Modifier.width(10.dp)) }
        Column {
            Text(label, color = ink, style = if (big) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleSmall, maxLines = 1)
            sub?.let { Text(it, color = ink.copy(alpha = 0.75f), style = MaterialTheme.typography.labelSmall, maxLines = 1) }
        }
    }
}

/** Un bouton rond à icône seule (lecteur : reculer, lecture/pause, avancer). */
@Composable
fun Round(icon: ImageVector, modifier: Modifier = Modifier, big: Boolean = false, onClick: () -> Unit) {
    val d = if (big) 58.dp else 46.dp
    Box(modifier.size(d).tvSelectable(corner = d / 2, scale = TvDims.scaleButton, onClick = onClick).clip(CircleShape)
        .background(TvColors.buttonBg), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = Color.White, modifier = Modifier.size(if (big) 30.dp else 24.dp))
    }
}

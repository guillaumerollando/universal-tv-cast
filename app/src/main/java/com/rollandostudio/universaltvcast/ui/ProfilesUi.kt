package com.rollandostudio.universaltvcast.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.rollandostudio.universaltvcast.R
import com.rollandostudio.universaltvcast.data.Profiles
import com.rollandostudio.universaltvcast.lan.Videotheque

/** Âges proposés pour un profil enfant. */
private val AGES = listOf(6, 10, 12, 16)

/** La pastille d'un profil : son initiale sur sa couleur. */
@Composable
internal fun ProfileDot(p: Profiles.Profile?, size: Int = 36) {
    val c = MaterialTheme.colorScheme
    Box(Modifier.size(size.dp).background(p?.let { Color(it.color) } ?: c.primaryContainer, CircleShape), contentAlignment = Alignment.Center) {
        Text((p?.name?.firstOrNull() ?: stringResource(R.string.profile_main).first()).uppercase(),
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = if (p != null) Color.Black.copy(alpha = 0.8f) else c.onPrimaryContainer)
    }
}

/** Ligne des réglages : le profil choisi (ou l'invitation à en ajouter). */
@Composable
internal fun ProfileSettingsRow(onOpen: () -> Unit) {
    val all by Profiles.all.collectAsState()
    val now by Profiles.current.collectAsState()
    val p = all.firstOrNull { it.id == now }
    ListItem(
        headlineContent = { Text(stringResource(R.string.profile_title)) },
        supportingContent = { Text(if (all.isEmpty()) stringResource(R.string.profile_sub_none) else p?.name ?: stringResource(R.string.profile_main)) },
        leadingContent = { ProfileDot(p, 26) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier.clickable(onClick = onOpen),
    )
}

/** Les profils : un toucher pour changer, le crayon pour modifier, « Ajouter un profil » en bas. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ProfilesSheet(onDismiss: () -> Unit) {
    val all by Profiles.all.collectAsState()
    val now by Profiles.current.collectAsState()
    var editing by remember { mutableStateOf<Profiles.Profile?>(null) }
    var adding by remember { mutableStateOf(false) }
    if (adding || editing != null) ProfileDialog(editing) { adding = false; editing = null }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(bottom = 24.dp)) {
            Text(stringResource(R.string.profile_title), style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
            Text(stringResource(R.string.profile_explain), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 24.dp).padding(bottom = 8.dp))
            @Composable
            fun row(p: Profiles.Profile?) {
                val id = p?.id ?: Profiles.MAIN
                ListItem(
                    headlineContent = { Text(p?.name ?: stringResource(R.string.profile_main)) },
                    supportingContent = p?.maxAge?.let { { Text(stringResource(R.string.profile_kid_until, it)) } },
                    leadingContent = { ProfileDot(p) },
                    trailingContent = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (id == now) Icon(Icons.Rounded.Check, null, tint = MaterialTheme.colorScheme.primary)
                            if (p != null) IconButton(onClick = { editing = p }) { Icon(Icons.Rounded.Edit, stringResource(R.string.profile_edit)) }
                        }
                    },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    modifier = Modifier.padding(horizontal = 8.dp).clickable { Profiles.switchTo(id); onDismiss() },
                )
            }
            row(null)
            all.forEach { row(it) }
            ListItem(
                headlineContent = { Text(stringResource(R.string.profile_add)) },
                leadingContent = { Box(Modifier.size(36.dp), contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Add, null, tint = MaterialTheme.colorScheme.primary) } },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                modifier = Modifier.padding(horizontal = 8.dp).clickable { adding = true },
            )
        }
    }
}

/** Ajouter ou modifier un profil : prénom, et « Profil enfant » avec son âge. */
@Composable
private fun ProfileDialog(p: Profiles.Profile?, close: () -> Unit) {
    var name by remember { mutableStateOf(p?.name.orEmpty()) }
    var kid by remember { mutableStateOf(p?.kid == true) }
    var age by remember { mutableStateOf(p?.maxAge ?: 10) }
    var unknown by remember { mutableStateOf(p?.showUnknown == true) }
    var confirmDelete by remember { mutableStateOf(false) }
    if (confirmDelete && p != null) {
        AlertDialog(onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.profile_delete_q, p.name)) },
            text = { Text(stringResource(R.string.profile_delete_sub)) },
            confirmButton = { TextButton(onClick = { Profiles.remove(p.id); confirmDelete = false; close() }) { Text(stringResource(R.string.profile_delete)) } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.action_cancel)) } })
        return
    }
    AlertDialog(onDismissRequest = close,
        title = { Text(stringResource(if (p == null) R.string.profile_add else R.string.profile_edit)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(name, { name = it.take(30) }, label = { Text(stringResource(R.string.profile_name)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.profile_kid), style = MaterialTheme.typography.titleSmall)
                        Text(stringResource(R.string.profile_kid_sub), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Spacer(Modifier.width(8.dp))
                    Switch(kid, { kid = it })
                }
                @OptIn(ExperimentalLayoutApi::class)
                if (kid) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    AGES.forEach { a -> FilterChip(selected = age == a, onClick = { age = a }, label = { Text(stringResource(R.string.profile_age_n, a)) }) }
                }
                // Vidéos dont l'âge est inconnu (vidéos perso, fichiers non reconnus) : cachées, sauf si on les permet.
                if (kid) Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.profile_unknown), style = MaterialTheme.typography.titleSmall)
                        Text(stringResource(R.string.profile_unknown_sub), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Spacer(Modifier.width(8.dp))
                    Switch(unknown, { unknown = it })
                }
                if (p != null) TextButton(onClick = { confirmDelete = true }) { Text(stringResource(R.string.profile_delete), color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank(), onClick = {
                val max = if (kid) age else null
                if (p == null) Profiles.add(name, max, unknown) else Profiles.edit(p.id, name, max, unknown)
                // Un profil enfant : l'âge conseillé de chaque titre de la vidéothèque est cherché.
                if (kid) Videotheque.refreshAges()
                close()
            }) { Text(stringResource(R.string.profile_save)) }
        },
        dismissButton = { TextButton(onClick = close) { Text(stringResource(R.string.action_cancel)) } })
}

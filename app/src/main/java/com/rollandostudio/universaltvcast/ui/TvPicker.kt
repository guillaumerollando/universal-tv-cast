package com.rollandostudio.universaltvcast.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.WifiFind
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rollandostudio.universaltvcast.R
import com.rollandostudio.universaltvcast.cast.TvCast
import com.rollandostudio.universaltvcast.link.PhoneLink
import com.rollandostudio.universaltvcast.core.R as CoreR

// Le choix de la télé : la pastille de l'en-tête (sa télé, son état) et la fenêtre qui liste les télés du Wi-Fi.

@Composable
internal fun TvChip(name: String?, searching: Boolean, casting: Boolean, onClick: () -> Unit) {
    val label = name ?: stringResource(R.string.tv_choose)
    val cd = stringResource(R.string.cd_choose_tv)
    Surface(
        onClick = onClick,
        shape = Radius.pill,
        // Vert seulement quand une vidéo passe vraiment sur la télé : choisie ne veut pas dire allumée (une télé en veille répond).
        color = if (name != null && casting) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = if (name != null && casting) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.height(40.dp).semantics { contentDescription = "$cd : $label" },
    ) {
        Row(Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            if (searching && name == null) InlineSpinner()
            else Icon(Icons.Rounded.Tv, null, Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false))
            Icon(Icons.Rounded.KeyboardArrowDown, null, Modifier.size(18.dp))
        }
    }
}

@Composable
internal fun TvSheet(onDismiss: () -> Unit) {
    val state by TvCast.state.collectAsState()
    // À chaque ouverture, l'état des télés est revu (une télé allumée depuis ne reste pas « éteinte ? »).
    LaunchedEffect(Unit) { TvCast.discover() }
    // Télés reliées qui ont l'appli (Android TV / Google TV), en tête : elles lisent les vidéos elles-mêmes.
    val found by PhoneLink.found.collectAsState()
    val linked by PhoneLink.linked.collectAsState()
    val appSel by PhoneLink.selected.collectAsState()
    val apps = found.filter { f -> linked.any { it.id == f.id } }
    var manual by rememberSaveable { mutableStateOf(false) }
    var ip by rememberSaveable { mutableStateOf("") }
    val ipOk = Regex("^\\d{1,3}(\\.\\d{1,3}){3}$").matches(ip.trim())
    AppSheet(onDismiss, title = stringResource(R.string.tv_sheet_title), gap = Gaps.chip) {
        items(apps, key = { "app" + it.id }) { tv ->
            TvRow(tv.name, stringResource(R.string.tv_type_app), selected = appSel == tv.id, app = true) {
                TvCast.disconnect(); PhoneLink.select(tv.id); onDismiss()
            }
        }
        if (state.renderers.isEmpty() && apps.isEmpty()) item(key = "none") {
            if (state.searching) LoadingBlock(stringResource(R.string.tv_searching), inset = 0.dp)
            else EmptyState(Icons.Rounded.WifiFind, stringResource(R.string.tv_none_title), stringResource(R.string.tv_none_body),
                Modifier.padding(vertical = 8.dp), compact = true)
        }
        items(state.renderers, key = { it.udn }) { r ->
            val selected = r.udn == state.renderer?.udn
            // La télé où la vidéo passe en ce moment répond, par définition.
            val asleep = !r.awake && !(selected && state.active && !state.onPhone)
            TvRow(r.name, listOfNotNull(
                if (asleep) stringResource(R.string.tv_asleep) else null,
                stringResource(if (r.cast) R.string.tv_type_cast else R.string.tv_type_dlna),
                r.model?.takeIf { it != r.name },
            ).joinToString(" · "), selected) { PhoneLink.select(null); TvCast.chooseTv(r); onDismiss() }
        }
        item(key = "actions") {
            Column(Modifier.padding(top = Gaps.chip), verticalArrangement = Arrangement.spacedBy(Gaps.stack)) {
                state.renderer?.let { tv ->
                    BigButton(stringResource(R.string.tv_disconnect, tv.name), icon = Icons.Rounded.LinkOff, kind = ButtonKind.Outlined,
                        onClick = { TvCast.disconnect(); onDismiss() })
                }
                BigButton(stringResource(if (state.searching) R.string.tv_searching else R.string.tv_search_again), icon = Icons.Rounded.Refresh,
                    kind = ButtonKind.Tonal, enabled = !state.searching, onClick = { TvCast.discover() })
                if (!manual) TextButton(onClick = { manual = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.tv_add_ip))
                } else {
                    OutlinedTextField(
                        value = ip, onValueChange = { ip = it }, singleLine = true,
                        label = { Text(stringResource(R.string.tv_ip_label)) },
                        placeholder = { Text("192.168.1.20") },
                        supportingText = { Text(stringResource(R.string.tv_ip_help)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { if (ipOk) TvCast.addByIp(ip) }),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    BigButton(stringResource(R.string.action_add), kind = ButtonKind.Tonal, enabled = ipOk && !state.searching,
                        onClick = { TvCast.addByIp(ip) })
                    state.notice?.takeIf { it.res == CoreR.string.err_ip_not_found }?.let { n ->
                        Text(stringResource(n.res, n.arg ?: ""), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}

/** Une télé de la liste : son nom, son type, le choix en cours. [app] : télé qui a l'appli (icône d'accent). */
@Composable
private fun TvRow(name: String, sub: String, selected: Boolean, app: Boolean = false, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(name) },
        supportingContent = { Text(sub) },
        leadingContent = { Icon(Icons.Rounded.Tv, null, tint = if (app) MaterialTheme.colorScheme.primary else LocalContentColor.current) },
        trailingContent = { RadioButton(selected = selected, onClick = null) },
        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = Modifier.clip(RoundedCornerShape(Radius.row)).selectable(selected = selected, role = Role.RadioButton, onClick = onClick),
    )
}

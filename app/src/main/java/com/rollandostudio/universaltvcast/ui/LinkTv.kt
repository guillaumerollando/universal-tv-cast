package com.rollandostudio.universaltvcast.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.rollandostudio.universaltvcast.R
import com.rollandostudio.universaltvcast.link.PhoneLink
import kotlinx.coroutines.launch

/**
 * Relier l'appli de la télé (Android TV / Google TV) : les télés qui ont l'appli apparaissent seules (même Wi-Fi) ;
 * on en touche une, on tape le code qu'elle affiche. Ensuite elle reçoit les réglages du téléphone toute seule.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LinkTvSheet(onDismiss: () -> Unit) {
    DisposableEffect(Unit) { PhoneLink.discover(true); onDispose { } }
    val found by PhoneLink.found.collectAsState()
    val linked by PhoneLink.linked.collectAsState()
    var chosen by remember { mutableStateOf<PhoneLink.Tv?>(null) }
    var code by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val okText = stringResource(R.string.link_tv_ok, chosen?.name ?: "")
    val wrongText = stringResource(R.string.link_tv_wrong)
    val downText = stringResource(R.string.link_tv_unreachable)
    AppSheet(onDismiss, title = stringResource(R.string.link_tv_title), gap = Gaps.stack) {
        item(key = "hint") {
            Text(stringResource(R.string.link_tv_hint), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (linked.isNotEmpty()) item(key = "linked") {
            Text(stringResource(R.string.link_tv_linked), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp))
        }
        items(linked, key = { "l" + it.id }) { l ->
            ListItem(headlineContent = { Text(l.name) }, leadingContent = { Icon(Icons.Rounded.Tv, null, tint = MaterialTheme.colorScheme.primary) },
                trailingContent = { TextButton(onClick = { PhoneLink.forget(l.id) }) { Text(stringResource(R.string.tv_forget)) } },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent), modifier = Modifier.bleed(16.dp))
        }
        val others = found.filter { f -> linked.none { it.id == f.id } }
        if (others.isEmpty()) item(key = "searching") { LoadingBlock(stringResource(R.string.link_tv_searching), inset = 0.dp) }
        items(others, key = { "f" + it.id }) { tv ->
            ListItem(headlineContent = { Text(tv.name) }, leadingContent = { Icon(Icons.Rounded.Tv, null) },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                modifier = Modifier.bleed(16.dp).clickable { chosen = tv; code = ""; result = null })
        }
        chosen?.let { tv ->
            item(key = "code") {
                Column(verticalArrangement = Arrangement.spacedBy(Gaps.stack)) {
                    OutlinedTextField(code, { v -> code = v.filter { it.isDigit() }.take(4) }, label = { Text(stringResource(R.string.link_tv_code)) },
                        singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword), modifier = Modifier.fillMaxWidth())
                    BigButton(stringResource(R.string.link_tv_title), enabled = code.length == 4 && !busy, loading = busy, onClick = {
                        busy = true
                        scope.launch {
                            val r = PhoneLink.pair(tv, code)
                            if (r == PhoneLink.PairResult.OK) PhoneLink.sync(tv)
                            result = when (r) { PhoneLink.PairResult.OK -> okText; PhoneLink.PairResult.UNREACHABLE -> downText; else -> wrongText }
                            if (r == PhoneLink.PairResult.OK) chosen = null
                            busy = false
                        }
                    })
                }
            }
        }
        result?.let { item(key = "result") { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary) } }
    }
}

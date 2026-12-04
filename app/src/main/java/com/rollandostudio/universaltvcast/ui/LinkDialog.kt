package com.rollandostudio.universaltvcast.ui

import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.rollandostudio.universaltvcast.R
import com.rollandostudio.universaltvcast.cast.Media
import com.rollandostudio.universaltvcast.data.IptvStore
import com.rollandostudio.universaltvcast.data.OpenSources
import com.rollandostudio.universaltvcast.data.Xtream
import com.rollandostudio.universaltvcast.net.Mime
import kotlinx.coroutines.launch

// « Colle un lien » : une vidéo, un direct ou une liste de chaînes.

@Composable
internal fun LinkDialog(onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var text by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val errLoad = stringResource(R.string.iptv_err_load)
    val valid = text.trim().startsWith("http") && !busy
    fun cast(url: String) {
        playNow(Media(url = url, title = Uri.decode(url.substringBefore('?').substringAfterLast('/')).ifBlank { url }))
        onDismiss()
    }
    fun go() {
        if (!valid) return
        val url = text.trim()
        // Fichier vidéo évident : on l'envoie tout de suite. Sinon, on regarde d'abord si c'est une liste de chaînes.
        if (Mime.ext(url) in setOf("mp4", "mkv", "webm", "avi", "mov", "ts", "mp3", "m4v", "flv")) return cast(url)
        busy = true
        scope.launch {
            if (IptvStore.looksLikeList(url)) {
                runCatching { IptvStore.import(ctx, url) }
                    .onSuccess {
                        Nav.iptv.value = it.id; onDismiss()
                        // Un abonnement (films, séries) : la première fois, on dit où tout retrouver.
                        if (Xtream.accountOf(url) != null &&
                            OpenSources.firstAdd()) Nav.sourceAdded.value = true
                    }
                    .onFailure { error = errLoad; busy = false }
            } else cast(url)
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.link_dialog_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = text, onValueChange = { text = it; error = null }, singleLine = true,
                    placeholder = { Text("https://…") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { go() }),
                    modifier = Modifier.fillMaxWidth(),
                )
                when {
                    busy -> Row(verticalAlignment = Alignment.CenterVertically) {
                        InlineSpinner()
                        Spacer(Modifier.width(10.dp))
                        Text(stringResource(R.string.iptv_loading), style = MaterialTheme.typography.bodyMedium)
                    }
                    error != null -> Text(error!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                    else -> Text(stringResource(R.string.link_dialog_note), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        },
        // « Ouvrir » : une vidéo s'ouvre (puis on choisit télé ou téléphone), une liste de chaînes s'importe.
        confirmButton = { TextButton(onClick = ::go, enabled = valid) { Text(stringResource(R.string.bookmark_open)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

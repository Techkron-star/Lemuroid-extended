package com.swordfish.lemuroid.app.mobile.feature.game.cheats

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.swordfish.lemuroid.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun GbaCheatDialog(manager: GbaCheatManager, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    var entries by remember { mutableStateOf(emptyList<GbaCheat>()) }
    var busy by remember { mutableStateOf(true) }
    var ready by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<Int?>(null) }
    var add by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }

    fun update(items: List<GbaCheat>) {
        try {
            entries = manager.update(items)
        } catch (e: Exception) {
            message = R.string.gba_cheats_error
        }
    }

    LaunchedEffect(manager) {
        try {
            entries = manager.load()
            ready = true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            message = R.string.gba_cheats_error
        } finally {
            busy = false
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        Card(Modifier.fillMaxWidth()) {
            Column(
                Modifier.verticalScroll(rememberScrollState()).padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(stringResource(R.string.gba_cheats_title), style = MaterialTheme.typography.titleLarge)
                Text(stringResource(R.string.gba_cheats_warning), style = MaterialTheme.typography.bodySmall)
                Row {
                    TextButton(enabled = ready && !busy, onClick = {
                        busy = true
                        message = null
                        scope.launch {
                            try {
                                val found = manager.search()
                                if (found.isEmpty()) message = R.string.gba_cheats_none
                                else {
                                    update((entries + found).distinctBy { it.code })
                                    message = R.string.gba_cheats_found
                                }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                message = R.string.gba_cheats_network_error
                            } finally {
                                busy = false
                            }
                        }
                    }) { Text(stringResource(R.string.gba_cheats_search)) }
                    TextButton(enabled = ready && !busy, onClick = { name = ""; code = ""; add = true }) {
                        Text(stringResource(R.string.gba_cheats_add))
                    }
                }
                TextButton(enabled = ready && !busy && entries.any { it.active }, onClick = {
                    update(entries.map { it.copy(active = false) })
                }) { Text(stringResource(R.string.gba_cheats_disable_all)) }
                if (busy) CircularProgressIndicator()
                message?.let { Text(stringResource(it), style = MaterialTheme.typography.bodySmall) }
                entries.forEach { entry ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(entry.name)
                            Text(entry.code, style = MaterialTheme.typography.bodySmall, maxLines = 2)
                            TextButton(enabled = !busy, onClick = { update(entries.filterNot { it.code == entry.code }) }) {
                                Text(stringResource(R.string.gba_cheats_remove))
                            }
                        }
                        Switch(checked = entry.active, enabled = !busy, onCheckedChange = { checked ->
                            update(entries.map { if (it.code == entry.code) it.copy(active = checked) else it })
                        })
                    }
                }
                TextButton(onClick = onDismiss, modifier = Modifier.align(Alignment.End)) {
                    Text(stringResource(android.R.string.ok))
                }
            }
        }
    }
    if (add) {
        val normalized = GbaCheatCatalog.normalize(code)
        AlertDialog(
            onDismissRequest = { add = false },
            title = { Text(stringResource(R.string.gba_cheats_add)) },
            text = {
                Column {
                    OutlinedTextField(value = name, onValueChange = { name = it.take(120) }, label = { Text(stringResource(R.string.gba_cheats_name)) })
                    OutlinedTextField(value = code, onValueChange = { code = it.take(8192) }, label = { Text(stringResource(R.string.gba_cheats_code)) }, minLines = 2, maxLines = 5)
                }
            },
            confirmButton = {
                TextButton(enabled = normalized != null && entries.size < 200, onClick = {
                    normalized?.let { update(entries + GbaCheat(name, it)) }
                    add = false
                }) { Text(stringResource(android.R.string.ok)) }
            },
            dismissButton = { TextButton(onClick = { add = false }) { Text(stringResource(android.R.string.cancel)) } },
        )
    }
}

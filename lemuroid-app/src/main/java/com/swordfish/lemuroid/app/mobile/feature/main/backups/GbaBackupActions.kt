package com.swordfish.lemuroid.app.mobile.feature.main.backups

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.swordfish.lemuroid.R
import com.swordfish.lemuroid.lib.library.db.entity.Game
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import timber.log.Timber

@Composable
fun GbaBackupActions(game: Game) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val manager = remember(context.applicationContext) { GbaPortableBackup(context.applicationContext) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<Int?>(null) }
    var confirm by remember { mutableStateOf<Boolean?>(null) }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) {
            busy = true
            scope.launch {
                try {
                    manager.export(game, uri)
                    message = R.string.gba_backup_export_ok
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Timber.w(e, "GBA backup export failed")
                    message = R.string.gba_backup_failed
                } finally {
                    busy = false
                }
            }
        }
    }
    val restore = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            busy = true
            scope.launch {
                try {
                    manager.restoreToEmpty(game, uri)
                    message = R.string.gba_backup_restore_ok
                } catch (e: CancellationException) {
                    throw e
                } catch (e: GbaPortableBackup.DestinationNotEmpty) {
                    message = R.string.gba_backup_destination_exists
                } catch (e: GbaPortableBackup.WrongRom) {
                    message = R.string.gba_backup_wrong_rom
                } catch (e: Exception) {
                    Timber.w(e, "GBA backup import failed")
                    message = R.string.gba_backup_failed
                } finally {
                    busy = false
                }
            }
        }
    }

    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
        TextButton(enabled = !busy, onClick = { confirm = true }) {
            Text(stringResource(R.string.gba_backup_export))
        }
        TextButton(enabled = !busy, onClick = { confirm = false }) {
            Text(stringResource(R.string.gba_backup_restore))
        }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        message?.let { Text(stringResource(it)) }
    }
    confirm?.let { exporting ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text(stringResource(if (exporting) R.string.gba_backup_export else R.string.gba_backup_restore)) },
            text = {
                Text(stringResource(if (exporting) R.string.gba_backup_export_warning else R.string.gba_backup_restore_warning))
            },
            confirmButton = {
                TextButton(onClick = {
                    confirm = null
                    if (exporting) export.launch(game.fileName.substringBeforeLast('.') + ".nebula.zip")
                    else restore.launch(arrayOf("application/zip", "application/octet-stream"))
                }) { Text(stringResource(android.R.string.ok)) }
            },
            dismissButton = {
                TextButton(onClick = { confirm = null }) { Text(stringResource(android.R.string.cancel)) }
            },
        )
    }
}

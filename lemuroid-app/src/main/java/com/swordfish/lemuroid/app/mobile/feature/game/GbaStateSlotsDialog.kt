package com.swordfish.lemuroid.app.mobile.feature.game

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.swordfish.lemuroid.R
import com.swordfish.lemuroid.app.shared.game.BaseGameScreenViewModel
import com.swordfish.lemuroid.app.shared.game.viewmodel.GameViewModelSaves
import kotlinx.coroutines.CancellationException

@Composable
fun GbaStateSlotsDialog(
    viewModel: BaseGameScreenViewModel,
    saving: Boolean,
    onDismiss: () -> Unit,
    onSelect: (Int) -> Unit,
) {
    var slots by remember { mutableStateOf<List<GameViewModelSaves.SlotSummary>?>(null) }
    var failed by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf<GameViewModelSaves.SlotSummary?>(null) }

    LaunchedEffect(viewModel) {
        try {
            slots = viewModel.getStateSlots()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            failed = true
        }
    }

    val title = stringResource(if (saving) R.string.game_menu_save else R.string.game_menu_load)
    Dialog(onDismissRequest = onDismiss) {
        Card(Modifier.fillMaxWidth()) {
            Column(
                Modifier.verticalScroll(rememberScrollState()).padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(title, style = MaterialTheme.typography.titleLarge)
                if (failed) {
                    Text(stringResource(R.string.gba_slots_error))
                } else if (slots == null) {
                    CircularProgressIndicator()
                } else {
                    slots.orEmpty().forEach { slot ->
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            slot.preview?.let { bitmap ->
                                Image(
                                    bitmap = bitmap.asImageBitmap(),
                                    contentDescription = null,
                                    modifier = Modifier.size(64.dp),
                                    contentScale = ContentScale.Fit,
                                )
                            }
                            Column(Modifier.weight(1f)) {
                                Text(stringResource(R.string.game_menu_state, (slot.index + 1).toString()))
                                Text(
                                    if (slot.exists) slot.date else stringResource(R.string.gba_slot_empty),
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                            TextButton(
                                enabled = saving || slot.exists,
                                onClick = {
                                    if (slot.exists) confirm = slot else if (saving) onSelect(slot.index)
                                },
                            ) { Text(title) }
                        }
                    }
                }
                TextButton(onClick = onDismiss, modifier = Modifier.align(Alignment.End)) {
                    Text(stringResource(android.R.string.cancel))
                }
            }
        }
    }
    confirm?.let { slot ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text(stringResource(R.string.game_menu_state, (slot.index + 1).toString())) },
            text = { Text(stringResource(if (saving) R.string.gba_slot_overwrite else R.string.gba_slot_load_warning)) },
            confirmButton = {
                TextButton(onClick = { confirm = null; onSelect(slot.index) }) { Text(title) }
            },
            dismissButton = {
                TextButton(onClick = { confirm = null }) { Text(stringResource(android.R.string.cancel)) }
            },
        )
    }
}

package com.swordfish.lemuroid.app.mobile.feature.game

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.swordfish.lemuroid.R
import com.swordfish.touchinput.radial.layouts.freeButtonBounds
import com.swordfish.touchinput.radial.settings.FreeGbaButton
import com.swordfish.touchinput.radial.settings.TouchControllerSettingsManager

@Composable
fun FreeGbaLayoutEditor(
    settings: TouchControllerSettingsManager.Settings,
    landscape: Boolean,
    screenAspect: Float,
    onDismiss: () -> Unit,
    onApply: (TouchControllerSettingsManager.Settings) -> Unit,
) {
    var draft by remember(landscape) { mutableStateOf(settings.copy(freeLayout = true)) }
    var selected by remember { mutableStateOf(FreeGbaButton.DPAD) }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.fillMaxSize().padding(8.dp)) {
                Text(stringResource(R.string.gba_free_layout_edit), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.gba_free_layout_hint), style = MaterialTheme.typography.bodySmall)
                BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    val ratio = screenAspect.coerceIn(0.25f, 4f)
                    val previewWidth = minOf(maxWidth, maxHeight * ratio)
                    val previewHeight = previewWidth / ratio
                    Box(
                        Modifier.size(previewWidth, previewHeight)
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .border(1.dp, MaterialTheme.colorScheme.outline),
                    ) {
                        for (button in FreeGbaButton.entries) {
                            if (!button.visible(draft.showExtraButtons)) continue
                            val placement = button.placement(draft, landscape)
                            val bounds = freeButtonBounds(placement, previewWidth, previewHeight)
                            Box(
                                modifier = Modifier.absoluteOffset(bounds.left, bounds.top)
                                    .size(bounds.size)
                                    .background(
                                        if (selected == button) MaterialTheme.colorScheme.primaryContainer
                                        else MaterialTheme.colorScheme.secondaryContainer,
                                        CircleShape,
                                    )
                                    .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
                                    .clickable { selected = button }
                                    .pointerInput(button, previewWidth, previewHeight, landscape) {
                                        val widthPx = previewWidth.toPx().coerceAtLeast(1f)
                                        val heightPx = previewHeight.toPx().coerceAtLeast(1f)
                                        detectDragGestures(
                                            onDragStart = {
                                                selected = button
                                                val current = button.placement(draft, landscape)
                                                val actual = freeButtonBounds(current, previewWidth, previewHeight)
                                                draft = draft.copy(freeButtons = draft.freeButtons + (
                                                    button.name to current.copy(
                                                        x = (actual.left + actual.size / 2f).value / previewWidth.value.coerceAtLeast(1f),
                                                        y = (actual.top + actual.size / 2f).value / previewHeight.value.coerceAtLeast(1f),
                                                    )
                                                ))
                                            },
                                        ) { change, delta ->
                                            change.consume()
                                            val current = button.placement(draft, landscape)
                                            draft = draft.copy(freeButtons = draft.freeButtons + (
                                                button.name to current.copy(
                                                    x = (current.x + delta.x / widthPx).coerceIn(0f, 1f),
                                                    y = (current.y + delta.y / heightPx).coerceIn(0f, 1f),
                                                )
                                            ))
                                        }
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(button.label, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                            }
                        }
                    }
                }
                Text(stringResource(R.string.gba_free_button_size, selected.label))
                Slider(
                    value = selected.placement(draft, landscape).size.coerceIn(0.10f, 0.48f),
                    valueRange = 0.10f..0.48f,
                    onValueChange = { size ->
                        val current = selected.placement(draft, landscape)
                        draft = draft.copy(freeButtons = draft.freeButtons + (selected.name to current.copy(size = size)))
                    },
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(onClick = { draft = draft.copy(freeButtons = emptyMap()) }) {
                        Text(stringResource(R.string.gba_free_layout_reset))
                    }
                    TextButton(onClick = { onApply(draft.copy(freeLayout = false)) }) {
                        Text(stringResource(R.string.gba_radial_layout))
                    }
                    TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) }
                    TextButton(onClick = { onApply(draft) }) { Text(stringResource(R.string.gba_free_layout_apply)) }
                }
            }
        }
    }
}

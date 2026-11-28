package com.swordfish.lemuroid.app.mobile.feature.game

import android.graphics.RectF
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Height
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material.icons.filled.RotateLeft
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.constraintlayout.compose.ConstraintLayout
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.swordfish.lemuroid.R as AppR
import com.swordfish.lemuroid.app.mobile.feature.settings.general.DisplayFilterPreference
import com.swordfish.lemuroid.app.mobile.feature.settings.general.GbaFastForwardPreference
import com.swordfish.lemuroid.app.utils.android.settings.LemuroidSettingsSwitch
import com.swordfish.lemuroid.app.utils.android.settings.LemuroidSettingsList
import com.swordfish.lemuroid.app.utils.android.settings.indexPreferenceState
import com.swordfish.lemuroid.lib.core.CoreVariablesManager
import com.swordfish.lemuroid.lib.library.SystemID
import com.swordfish.lemuroid.app.utils.android.settings.booleanPreferenceState
import com.swordfish.lemuroid.app.shared.game.BaseGameScreenViewModel
import com.swordfish.lemuroid.app.shared.game.viewmodel.GameViewModelTouchControls.Companion.MENU_LOADING_ANIMATION_MILLIS
import com.swordfish.lemuroid.app.shared.settings.HapticFeedbackMode
import com.swordfish.lemuroid.lib.controller.ControllerConfig
import com.swordfish.touchinput.controller.R
import com.swordfish.touchinput.radial.LemuroidPadTheme
import com.swordfish.touchinput.radial.layouts.FreeGbaControls
import com.swordfish.touchinput.radial.LocalLemuroidPadTheme
import com.swordfish.touchinput.radial.sensors.TiltConfiguration
import com.swordfish.touchinput.radial.settings.TouchControllerID
import com.swordfish.touchinput.radial.settings.TouchControllerSettingsManager
import com.swordfish.touchinput.radial.ui.GlassSurface
import com.swordfish.touchinput.radial.ui.LemuroidButtonPressFeedback
import gg.padkit.PadKit
import gg.padkit.config.HapticFeedbackType
import gg.padkit.inputstate.InputState
import kotlinx.coroutines.launch

@Composable
fun MobileGameScreen(viewModel: BaseGameScreenViewModel) {
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isLandscape = constraints.maxWidth > constraints.maxHeight

        LaunchedEffect(isLandscape) {
            val orientation =
                if (isLandscape) {
                    TouchControllerSettingsManager.Orientation.LANDSCAPE
                } else {
                    TouchControllerSettingsManager.Orientation.PORTRAIT
                }
            viewModel.onScreenOrientationChanged(orientation)
        }

        val controllerConfigState = viewModel.getTouchControllerConfig().collectAsState(null)
        val touchControlsVisibleState = viewModel.isTouchControllerVisible().collectAsState(false)
        val touchControllerSettingsState =
            viewModel
                .getTouchControlsSettings(LocalDensity.current, WindowInsets.displayCutout)
                .collectAsState(null)

        val touchControllerSettings = touchControllerSettingsState.value
        val currentControllerConfig = controllerConfigState.value
        val isGba = currentControllerConfig?.touchControllerID == TouchControllerID.GBA
        val viewportMode = viewModel.gbaViewportMode.collectAsState().value
        val viewportScale = viewModel.gbaViewportScale.collectAsState().value
        val showPerformance = booleanPreferenceState("gba_show_performance_v1", false)
        val screenshotLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/png")) { uri ->
            viewModel.finishFileExport(uri, screenshot = true)
        }
        val sramLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
            viewModel.finishFileExport(uri, screenshot = false)
        }
        val freeLayout = currentControllerConfig?.touchControllerID == TouchControllerID.GBA && touchControllerSettings?.freeLayout == true && touchControlsVisibleState.value
        val showFreeEditor = remember { mutableStateOf(false) }
        val screenAspect = maxWidth.value / maxHeight.value.coerceAtLeast(1f)

        val tiltConfiguration = viewModel.getTiltConfiguration().collectAsState(TiltConfiguration.Disabled)
        val tiltSimulatedStates = viewModel.getSimulatedTiltEvents().collectAsState(InputState())
        val tiltSimulatedControls = remember { derivedStateOf { tiltConfiguration.value.controlIds() } }

        val touchGamePads = currentControllerConfig?.getTouchControllerConfig()
        val leftGamePad = touchGamePads?.leftComposable
        val rightGamePad = touchGamePads?.rightComposable

        val hapticFeedbackMode =
            viewModel
                .getTouchHapticFeedbackMode()
                .collectAsState(HapticFeedbackMode.NONE)

        val padHapticFeedback =
            when (hapticFeedbackMode.value) {
                HapticFeedbackMode.NONE -> HapticFeedbackType.NONE
                HapticFeedbackMode.PRESS -> HapticFeedbackType.PRESS
                HapticFeedbackMode.PRESS_RELEASE -> HapticFeedbackType.PRESS_RELEASE
            }

        PadKit(
            modifier = Modifier.fillMaxSize(),
            onInputEvents = { viewModel.handleVirtualInputEvent(it) },
            hapticFeedbackType = padHapticFeedback,
            simulatedState = tiltSimulatedStates,
            simulatedControlIds = tiltSimulatedControls,
        ) {
            val localContext = LocalContext.current
            val lifecycle = LocalLifecycleOwner.current

            val fullScreenPosition = remember { mutableStateOf<Rect?>(null) }
            val viewportPosition = remember { mutableStateOf<Rect?>(null) }

            AndroidView(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .onGloballyPositioned { fullScreenPosition.value = it.boundsInRoot() },
                factory = {
                    viewModel.createRetroView(localContext, lifecycle)
                },
            )

            val fullPos = fullScreenPosition.value
            val viewPos = viewportPosition.value

            LaunchedEffect(fullPos, viewPos, isGba, viewportMode, viewportScale) {
                if (fullPos == null || viewPos == null || fullPos.width <= 0f || fullPos.height <= 0f ||
                    viewPos.width <= 0f || viewPos.height <= 0f
                ) return@LaunchedEffect
                val gameView = viewModel.retroGameView.retroGameViewFlow()
                val viewport = if (isGba) {
                    val bounds = if (viewportMode == "expanded") fullPos else viewPos
                    val fitted = GbaViewport.fit(
                        bounds.left, bounds.top, bounds.width, bounds.height,
                        viewportScale, viewportMode == "integer",
                    )
                    RectF(
                        (fitted.left - fullPos.left) / fullPos.width,
                        (fitted.top - fullPos.top) / fullPos.height,
                        (fitted.right - fullPos.left) / fullPos.width,
                        (fitted.bottom - fullPos.top) / fullPos.height,
                    )
                } else {
                    RectF(
                        (viewPos.left - fullPos.left) / fullPos.width,
                        (viewPos.top - fullPos.top) / fullPos.height,
                        (viewPos.right - fullPos.left) / fullPos.width,
                        (viewPos.bottom - fullPos.top) / fullPos.height,
                    )
                }
                gameView.viewport = viewport
            }

            if (freeLayout && touchControllerSettings != null) {
                Box(
                    modifier = Modifier.fillMaxWidth().fillMaxHeight(if (isLandscape) 1f else 0.56f)
                        .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Top))
                        .onGloballyPositioned { viewportPosition.value = it.boundsInRoot() },
                )
                CompositionLocalProvider(LocalLemuroidPadTheme provides LemuroidPadTheme()) {
                    FreeGbaControls(touchControllerSettings, isLandscape, Modifier.windowInsetsPadding(WindowInsets.displayCutout))
                }
            } else ConstraintLayout(
                modifier = Modifier.fillMaxSize(),
                constraintSet =
                    GameScreenLayout.buildConstraintSet(
                        isLandscape,
                        currentControllerConfig?.allowTouchOverlay ?: true,
                    ),
            ) {
                Box(
                    modifier =
                        Modifier
                            .layoutId(GameScreenLayout.CONSTRAINTS_GAME_VIEW)
                            .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Top))
                            .onGloballyPositioned { viewportPosition.value = it.boundsInRoot() },
                )

                val isVisible =
                    touchControllerSettings != null &&
                        currentControllerConfig != null &&
                        touchControlsVisibleState.value

                if (isVisible) {
                    CompositionLocalProvider(LocalLemuroidPadTheme provides LemuroidPadTheme()) {
                        if (!isLandscape) {
                            PadContainer(
                                modifier = Modifier.layoutId(GameScreenLayout.CONSTRAINTS_BOTTOM_CONTAINER),
                            )
                        } else if (!currentControllerConfig.allowTouchOverlay) {
                            PadContainer(
                                modifier = Modifier.layoutId(GameScreenLayout.CONSTRAINTS_LEFT_CONTAINER),
                            )
                            PadContainer(
                                modifier = Modifier.layoutId(GameScreenLayout.CONSTRAINTS_RIGHT_CONTAINER),
                            )
                        }

                        leftGamePad?.invoke(
                            this,
                            Modifier.layoutId(GameScreenLayout.CONSTRAINTS_LEFT_PAD).alpha(touchControllerSettings.opacity.coerceIn(0.15f, 1f)),
                            touchControllerSettings,
                        )
                        rightGamePad?.invoke(
                            this,
                            Modifier.layoutId(GameScreenLayout.CONSTRAINTS_RIGHT_PAD).alpha(touchControllerSettings.opacity.coerceIn(0.15f, 1f)),
                            touchControllerSettings,
                        )

                        GameScreenRunningCentralMenu(
                            modifier = Modifier.layoutId(GameScreenLayout.CONSTRAINTS_GAME_CONTAINER),
                            controllerConfig = currentControllerConfig,
                            touchControllerSettings = touchControllerSettings,
                            viewModel = viewModel,
                        )
                    }
                }
            }
        }

        if (currentControllerConfig != null && touchControllerSettings != null && touchControlsVisibleState.value) {
            MenuEditTouchControls(
                viewModel,
                currentControllerConfig,
                touchControllerSettings,
                onOpenFreeEditor = {
                    viewModel.showEditControls(false)
                    viewModel.releaseGbaTouchControls()
                    showFreeEditor.value = true
                },
            )
        }

        if (showFreeEditor.value && touchControllerSettings != null) {
            FreeGbaLayoutEditor(
                settings = touchControllerSettings,
                landscape = isLandscape,
                screenAspect = screenAspect,
                onDismiss = { showFreeEditor.value = false },
                onApply = {
                    viewModel.updateTouchControllerSettings(it)
                    showFreeEditor.value = false
                },
            )
        }

        val isLoading =
            viewModel.loadingState
                .collectAsState(true)
                .value

        if (!isLoading && currentControllerConfig?.touchControllerID == TouchControllerID.GBA) {
            GbaShortcutBar(
                viewModel = viewModel,
                showSaveShortcuts = touchControllerSettings?.showExtraButtons == true && touchControlsVisibleState.value,
                onEditControls = {
                    if (touchControllerSettings != null) {
                        viewModel.showEditControls(false)
                        viewModel.releaseGbaTouchControls()
                        showFreeEditor.value = true
                    } else viewModel.showEditControls(true)
                },
                onCapture = { viewModel.prepareScreenshot { screenshotLauncher.launch(it) } },
                onExportSram = { viewModel.prepareSramExport { sramLauncher.launch(it) } },
                showPerformance = showPerformance,
                modifier =
                    Modifier.align(Alignment.TopCenter)
                        .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Top))
                        .padding(top = 4.dp),
            )
        }

        if (isGba && !isLoading && showPerformance.value) {
            GbaPerformanceOverlay(
                viewModel,
                Modifier.align(Alignment.TopStart)
                    .windowInsetsPadding(WindowInsets.displayCutout)
                    .padding(top = 54.dp, start = 6.dp),
            )
        }

        if (isLoading) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator()
            }
        }
    }
}

@Composable
private fun GbaShortcutBar(
    viewModel: BaseGameScreenViewModel,
    showSaveShortcuts: Boolean,
    onEditControls: () -> Unit,
    onCapture: () -> Unit,
    onExportSram: () -> Unit,
    showPerformance: com.alorma.compose.settings.storage.base.SettingValueState<Boolean>,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val configuredSpeed = viewModel.gbaFastForwardSpeed.collectAsState().value
    val currentSpeed = viewModel.activeFastForwardSpeed.collectAsState().value
    val exportBusy = viewModel.exportBusy.collectAsState().value
    val rewindAvailable = viewModel.rewindAvailable.collectAsState().value
    val nativeRewind = viewModel.nativeRewind.collectAsState().value
    val rewindCount = viewModel.rewindCount.collectAsState().value
    val rewindDurations = viewModel.rewindDurations.collectAsState().value
    val rewindBudget = viewModel.rewindBudget.collectAsState().value
    val showSpeedButton = booleanPreferenceState("gba_show_fast_forward_button_v1", true)
    val holdSpeedButton = booleanPreferenceState("gba_hold_fast_forward_button_v1", false)
    val holdMode = holdSpeedButton.value
    DisposableEffect(holdMode, showSpeedButton.value) {
        onDispose { viewModel.setFastForwardHeld(false) }
    }
    val showQuickSettings = remember { mutableStateOf(false) }
    val slotMode = remember { mutableStateOf<Boolean?>(null) }
    val showCheats = remember { mutableStateOf(false) }
    val showRewind = remember { mutableStateOf(false) }
    val muteFastForward = booleanPreferenceState("gba_mute_fast_forward_v1", false)

    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (showSaveShortcuts) {
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.86f),
            ) {
                TextButton(onClick = { scope.launch { viewModel.saveGbaQuickState() } }) {
                    Text(stringResource(AppR.string.gba_quick_save_short))
                }
            }
        }
        if (rewindAvailable && rewindBudget > 0) {
            Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surface.copy(alpha = 0.86f)) {
                TextButton(enabled = (nativeRewind || rewindCount > 0) && (nativeRewind || currentSpeed == 1) && !exportBusy, onClick = { showRewind.value = true }) {
                    Text(if (nativeRewind) "↶" else "↶ $rewindCount")
                }
            }
        }
        if (showSpeedButton.value) {
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.86f),
            ) {
                val label = if (currentSpeed > 1) "▶▶ $currentSpeed×" else "$configuredSpeed×"
                val color = if (currentSpeed > 1) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                if (holdMode) {
                    Box(
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .pointerInput(viewModel) {
                                detectTapGestures(onPress = {
                                    viewModel.setFastForwardHeld(true)
                                    try {
                                        tryAwaitRelease()
                                    } finally {
                                        viewModel.setFastForwardHeld(false)
                                    }
                                })
                            }
                            .semantics {
                                role = Role.Button
                                onClick {
                                    viewModel.toggleFastForward()
                                    true
                                }
                            }
                            .padding(horizontal = 16.dp),
                        contentAlignment = Alignment.Center,
                    ) { Text(label, color = color) }
                } else {
                    TextButton(onClick = { viewModel.toggleFastForward() }) {
                        Text(label, color = color)
                    }
                }
            }
        }
        if (currentSpeed > 1) {
            TextButton(onClick = { muteFastForward.value = !muteFastForward.value }) {
                Text(stringResource(if (muteFastForward.value) AppR.string.gba_ff_unmute else AppR.string.gba_ff_mute))
            }
        }
        if (showSaveShortcuts) {
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.86f),
            ) {
                TextButton(onClick = { scope.launch { viewModel.loadGbaQuickState() } }) {
                    Text(stringResource(AppR.string.gba_quick_load_short))
                }
            }
        }
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.86f),
        ) {
            TextButton(onClick = { showQuickSettings.value = true }) {
                Text(stringResource(AppR.string.gba_quick_settings))
            }
        }
    }

    if (showQuickSettings.value) {
        Dialog(onDismissRequest = { showQuickSettings.value = false }) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()).padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        stringResource(AppR.string.gba_quick_settings),
                        style = MaterialTheme.typography.titleLarge,
                    )
                    LemuroidSettingsSwitch(
                        title = { Text(stringResource(AppR.string.gba_show_fast_forward_button)) },
                        state = showSpeedButton,
                    )
                    TextButton(onClick = { viewModel.toggleFastForward() }) {
                        Text(stringResource(AppR.string.gba_toggle_fast_forward, currentSpeed))
                    }
                    GbaFastForwardPreference()
                    LemuroidSettingsSwitch(
                        title = { Text(stringResource(AppR.string.gba_ff_mute_setting)) },
                        state = muteFastForward,
                    )
                    LemuroidSettingsSwitch(
                        title = { Text(stringResource(AppR.string.gba_hold_fast_forward)) },
                        state = holdSpeedButton,
                    )
                    val rates = listOf("5", "10", "15", "30")
                    LemuroidSettingsList(
                        title = { Text(stringResource(AppR.string.gba_quick_turbo_rate)) },
                        items = rates.map { "$it Hz" },
                        state = indexPreferenceState(
                            CoreVariablesManager.computeSharedPreferenceKey("mgba_gbax_turbo_rate", SystemID.GBA.dbname),
                            "15",
                            rates,
                        ),
                    )
                    Text(stringResource(AppR.string.gba_quick_turbo_rate_hint), style = MaterialTheme.typography.bodySmall)
                    TextButton(onClick = {
                        showQuickSettings.value = false
                        onEditControls()
                    }) { Text(stringResource(AppR.string.game_menu_edit_touch_controls)) }
                    LemuroidSettingsSwitch(
                        title = { Text(stringResource(AppR.string.gba_hd_mode)) },
                        state = booleanPreferenceState(AppR.string.pref_key_hd_mode, false),
                    )
                    DisplayFilterPreference()
                    GbaViewportPreferences()
                    LemuroidSettingsList(
                        title = { Text(stringResource(AppR.string.gba_rewind_budget)) },
                        items = listOf(stringResource(AppR.string.gba_rewind_off), "8 MiB", "16 MiB", "32 MiB", "64 MiB", "96 MiB"),
                        state = indexPreferenceState("gba_rewind_budget_v1", "0", listOf("0", "8", "16", "32", "64", "96")),
                    )
                    Text(stringResource(when { nativeRewind -> AppR.string.gba_rewind_native_hint; rewindAvailable -> AppR.string.gba_rewind_hint; else -> AppR.string.gba_rewind_unavailable }), style = MaterialTheme.typography.bodySmall)
                    TextButton(enabled = rewindAvailable && rewindBudget > 0 && (nativeRewind || rewindCount > 0) && (nativeRewind || currentSpeed == 1) && !exportBusy, onClick = { showQuickSettings.value = false; showRewind.value = true }) {
                        Text(stringResource(AppR.string.gba_rewind_step))
                    }
                    TextButton(onClick = { showQuickSettings.value = false; showCheats.value = true }) {
                        Text(stringResource(AppR.string.gba_cheats_title))
                    }
                    LemuroidSettingsSwitch(
                        title = { Text(stringResource(AppR.string.gba_show_performance)) },
                        state = showPerformance,
                    )
                    TextButton(enabled = !exportBusy, onClick = {
                        showQuickSettings.value = false
                        onCapture()
                    }) { Text(stringResource(AppR.string.gba_capture_png)) }
                    TextButton(enabled = !exportBusy, onClick = {
                        showQuickSettings.value = false
                        onExportSram()
                    }) { Text(stringResource(AppR.string.gba_export_sram)) }
                    Text(stringResource(AppR.string.gba_export_sram_hint), style = MaterialTheme.typography.bodySmall)
                    TextButton(onClick = { showQuickSettings.value = false; slotMode.value = true }) {
                        Text(stringResource(AppR.string.game_menu_save))
                    }
                    TextButton(onClick = { showQuickSettings.value = false; slotMode.value = false }) {
                        Text(stringResource(AppR.string.game_menu_load))
                    }
                    TextButton(
                        modifier = Modifier.align(Alignment.End),
                        onClick = { showQuickSettings.value = false },
                    ) {
                        Text(stringResource(R.string.touch_customize_button_done))
                    }
                }
            }
        }
    }

    if (showRewind.value) {
        Dialog(onDismissRequest = { showRewind.value = false }) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(AppR.string.gba_rewind_step), style = MaterialTheme.typography.titleLarge)
                    Text(stringResource(AppR.string.gba_rewind_choose))
                    listOf(5, 10, 20).forEach { seconds ->
                        TextButton(
                            modifier = Modifier.fillMaxWidth(),
                            enabled = rewindAvailable && rewindBudget > 0 && (nativeRewind || currentSpeed == 1) && !exportBusy && (nativeRewind || seconds in rewindDurations),
                            onClick = { showRewind.value = false; viewModel.rewindStep(seconds) },
                        ) { Text(stringResource(AppR.string.gba_rewind_seconds, seconds)) }
                    }
                    if (nativeRewind) Text(stringResource(AppR.string.gba_rewind_history_hint), style = MaterialTheme.typography.bodySmall)
                    TextButton(onClick = { showRewind.value = false }, modifier = Modifier.align(Alignment.End)) {
                        Text(stringResource(AppR.string.gba_rewind_cancel))
                    }
                }
            }
        }
    }

    if (showCheats.value) {
        com.swordfish.lemuroid.app.mobile.feature.game.cheats.GbaCheatDialog(
            manager = viewModel.gbaCheats,
            onDismiss = { showCheats.value = false },
        )
    }

    slotMode.value?.let { saving ->
        GbaStateSlotsDialog(
            viewModel = viewModel,
            saving = saving,
            onDismiss = { slotMode.value = null },
            onSelect = { index ->
                slotMode.value = null
                scope.launch {
                    if (saving) viewModel.saveSlot(index) else viewModel.loadSlot(index)
                }
            },
        )
    }
}

@Composable
private fun PadContainer(modifier: Modifier = Modifier) {
    val theme = LocalLemuroidPadTheme.current
    GlassSurface(
        modifier = modifier,
        cornerRadius = theme.level0CornerRadius,
        fillColor = theme.level0Fill,
        shadowColor = theme.level0Shadow,
        shadowWidth = theme.level0ShadowWidth,
    )
}

@Composable
private fun GameScreenRunningCentralMenu(
    modifier: Modifier = Modifier,
    viewModel: BaseGameScreenViewModel,
    touchControllerSettings: TouchControllerSettingsManager.Settings,
    controllerConfig: ControllerConfig,
) {
    val menuPressed = viewModel.isMenuPressed().collectAsState(false)
    Box(
        modifier = modifier.wrapContentSize(),
        contentAlignment = Alignment.Center,
    ) {
        LemuroidButtonPressFeedback(
            pressed = menuPressed.value,
            animationDurationMillis = MENU_LOADING_ANIMATION_MILLIS,
            icon = R.drawable.button_menu,
        )
    }
}

@Composable
private fun MenuEditTouchControls(
    viewModel: BaseGameScreenViewModel,
    controllerConfig: ControllerConfig,
    touchControllerSettings: TouchControllerSettingsManager.Settings,
    onOpenFreeEditor: () -> Unit,
) {
    val showEditControls = viewModel.isEditControlShown().collectAsState(false)
    if (!showEditControls.value) return

    Dialog(onDismissRequest = { viewModel.showEditControls(false) }) {
        Card(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .wrapContentHeight(),
        ) {
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .wrapContentHeight()
                        .verticalScroll(rememberScrollState())
                        .padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                MenuEditTouchControlRow(Icons.Default.OpenInFull, "Scale", 0f) {
                    Slider(
                        value = touchControllerSettings.scale,
                        onValueChange = {
                            viewModel.updateTouchControllerSettings(
                                touchControllerSettings.copy(scale = it, leftScale = null, rightScale = null),
                            )
                        },
                    )
                }
                MenuEditTouchControlRow(Icons.Default.Height, "Horizontal Margin", 90f) {
                    Slider(
                        value = touchControllerSettings.marginX,
                        onValueChange = {
                            viewModel.updateTouchControllerSettings(
                                touchControllerSettings.copy(marginX = it),
                            )
                        },
                    )
                }
                MenuEditTouchControlRow(Icons.Default.Height, "Vertical Margin", 0f) {
                    Slider(
                        value = touchControllerSettings.marginY,
                        onValueChange = {
                            viewModel.updateTouchControllerSettings(
                                touchControllerSettings.copy(marginY = it),
                            )
                        },
                    )
                }
                Text(stringResource(AppR.string.gba_controls_opacity))
                Slider(
                    value = touchControllerSettings.opacity.coerceIn(0.15f, 1f),
                    valueRange = 0.15f..1f,
                    onValueChange = {
                        viewModel.updateTouchControllerSettings(touchControllerSettings.copy(opacity = it))
                    },
                )
                if (controllerConfig.touchControllerID == TouchControllerID.GBA) {
                    TextButton(onClick = onOpenFreeEditor) {
                        Text(stringResource(AppR.string.gba_free_layout_edit))
                    }
                    val perRom = viewModel.romTouchProfileEnabled.collectAsState(false).value
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(stringResource(AppR.string.gba_controls_per_rom), modifier = Modifier.weight(1f))
                        Switch(checked = perRom, onCheckedChange = viewModel::setRomTouchProfileEnabled)
                    }
                    Text(stringResource(AppR.string.gba_controls_left_scale))
                    Slider(
                        value = touchControllerSettings.leftScale ?: touchControllerSettings.scale,
                        onValueChange = {
                            viewModel.updateTouchControllerSettings(touchControllerSettings.copy(leftScale = it))
                        },
                    )
                    Text(stringResource(AppR.string.gba_controls_right_scale))
                    Slider(
                        value = touchControllerSettings.rightScale ?: touchControllerSettings.scale,
                        onValueChange = {
                            viewModel.updateTouchControllerSettings(touchControllerSettings.copy(rightScale = it))
                        },
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(stringResource(AppR.string.gba_extra_buttons))
                        Switch(
                            checked = touchControllerSettings.showExtraButtons,
                            onCheckedChange = {
                                viewModel.updateTouchControllerSettings(
                                    touchControllerSettings.copy(showExtraButtons = it),
                                )
                            },
                        )
                    }
                }
                if (controllerConfig.allowTouchRotation) {
                    MenuEditTouchControlRow(Icons.Default.RotateLeft, "Rotate", 0f) {
                        Slider(
                            value = touchControllerSettings.rotation,
                            onValueChange = {
                                viewModel.updateTouchControllerSettings(
                                    touchControllerSettings.copy(rotation = it),
                                )
                            },
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                ) {
                    TextButton(
                        onClick = { viewModel.resetTouchControls() },
                        modifier = Modifier.padding(8.dp),
                    ) {
                        Text(text = stringResource(R.string.touch_customize_button_reset))
                    }
                    TextButton(
                        onClick = { viewModel.showEditControls(false) },
                        modifier = Modifier.padding(8.dp),
                    ) {
                        Text(text = stringResource(R.string.touch_customize_button_done))
                    }
                }
            }
        }
    }
}

@Composable
private fun MenuEditTouchControlRow(
    icon: ImageVector,
    label: String,
    rotation: Float,
    slider: @Composable () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            modifier = Modifier.rotate(rotation),
            imageVector = icon,
            contentDescription = label,
        )
        slider()
    }
}

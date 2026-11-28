package com.swordfish.lemuroid.app.shared.game

import android.content.Context
import android.net.Uri
import android.graphics.Bitmap
import com.swordfish.lemuroid.R
import com.swordfish.lemuroid.common.graphics.takeScreenshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CancellationException
import java.io.ByteArrayOutputStream
import android.content.SharedPreferences
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.ui.unit.Density
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.Lifecycle
import com.swordfish.lemuroid.common.coroutines.launchOnState
import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.swordfish.lemuroid.app.mobile.feature.game.GameService
import com.swordfish.lemuroid.app.mobile.feature.settings.SettingsManager
import com.swordfish.lemuroid.app.shared.game.viewmodel.GameViewModelInput
import com.swordfish.lemuroid.app.shared.game.viewmodel.GameViewModelRetroGameView
import com.swordfish.lemuroid.app.shared.game.viewmodel.GameViewModelSaves
import com.swordfish.lemuroid.app.shared.game.viewmodel.GameViewModelSideEffects
import com.swordfish.lemuroid.app.shared.game.viewmodel.GameViewModelTilt
import com.swordfish.lemuroid.app.shared.game.viewmodel.GameViewModelTouchControls
import com.swordfish.lemuroid.app.shared.input.InputDeviceManager
import com.swordfish.lemuroid.app.shared.rumble.RumbleManager
import com.swordfish.lemuroid.app.shared.settings.ControllerConfigsManager
import com.swordfish.lemuroid.app.shared.settings.HapticFeedbackMode
import com.swordfish.lemuroid.app.shared.settings.GameOrientation
import com.swordfish.lemuroid.common.longAnimationDuration
import com.swordfish.lemuroid.lib.controller.ControllerConfig
import com.swordfish.lemuroid.lib.core.CoreVariablesManager
import com.swordfish.lemuroid.lib.game.GameLoader
import com.swordfish.lemuroid.lib.library.GameSystem
import com.swordfish.lemuroid.lib.library.SystemID
import com.swordfish.lemuroid.lib.library.SystemCoreConfig
import com.swordfish.lemuroid.lib.library.db.entity.Game
import com.swordfish.lemuroid.lib.saves.SavesManager
import com.swordfish.lemuroid.lib.saves.StatesManager
import com.swordfish.lemuroid.lib.saves.StatesPreviewManager
import com.swordfish.libretrodroid.GLRetroView
import com.swordfish.libretrodroid.Variable
import kotlinx.coroutines.flow.combine
import com.swordfish.touchinput.radial.sensors.TiltConfiguration
import com.swordfish.touchinput.radial.settings.TouchControllerSettingsManager
import gg.padkit.inputevents.InputEvent
import gg.padkit.inputstate.InputState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import timber.log.Timber

class BaseGameScreenViewModel(
    private val appContext: Context,
    private val game: Game,
    settingsManager: SettingsManager,
    inputDeviceManager: InputDeviceManager,
    controllerConfigsManager: ControllerConfigsManager,
    private val system: GameSystem,
    systemCoreConfig: SystemCoreConfig,
    sharedPreferences: SharedPreferences,
    savesManager: SavesManager,
    statesManager: StatesManager,
    statesPreviewManager: StatesPreviewManager,
    coreVariablesManager: CoreVariablesManager,
    rumbleManager: RumbleManager,
) : ViewModel(), DefaultLifecycleObserver {
    class Factory(
        private val appContext: Context,
        private val game: Game,
        private val settingsManager: SettingsManager,
        private val inputDeviceManager: InputDeviceManager,
        private val controllerConfigsManager: ControllerConfigsManager,
        private val system: GameSystem,
        private val systemCoreConfig: SystemCoreConfig,
        private val sharedPreferences: SharedPreferences,
        private val savesManager: SavesManager,
        private val statesManager: StatesManager,
        private val statesPreviewManager: StatesPreviewManager,
        private val coreVariablesManager: CoreVariablesManager,
        private val rumbleManager: RumbleManager,
    ) : ViewModelProvider.Factory {
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return BaseGameScreenViewModel(
                appContext,
                game,
                settingsManager,
                inputDeviceManager,
                controllerConfigsManager,
                system,
                systemCoreConfig,
                sharedPreferences,
                savesManager,
                statesManager,
                statesPreviewManager,
                coreVariablesManager,
                rumbleManager,
            ) as T
        }
    }

    private val sideEffects = GameViewModelSideEffects(viewModelScope)
    val retroGameView =
        GameViewModelRetroGameView(
            appContext,
            system,
            systemCoreConfig,
            settingsManager,
            coreVariablesManager,
            sideEffects,
            rumbleManager,
            viewModelScope,
        )
    private val tilt = GameViewModelTilt(appContext, settingsManager)
    private val inputs =
        GameViewModelInput(
            appContext,
            system,
            systemCoreConfig,
            inputDeviceManager,
            controllerConfigsManager,
            retroGameView,
            tilt,
            sideEffects,
            viewModelScope,
        )
    private val touchControls =
        GameViewModelTouchControls(
            settingsManager,
            TouchControllerSettingsManager(sharedPreferences),
            retroGameView,
            inputs,
            tilt,
            sideEffects,
            viewModelScope,
            sharedPreferences,
            if (system.id == SystemID.GBA) "touch_profile_${GameOrientation.romKey(game.fileUri)}" else null,
        )
    val romTouchProfileEnabled = touchControls.romProfileEnabled

    fun setRomTouchProfileEnabled(enabled: Boolean) {
        touchControls.setRomProfileEnabled(enabled)
    }

    private val saves =
        GameViewModelSaves(
            appContext,
            system,
            game,
            systemCoreConfig,
            retroGameView,
            settingsManager,
            savesManager,
            statesManager,
            statesPreviewManager,
            sideEffects,
        )

    private val rewind = RewindBuffer()
    val rewindCount = MutableStateFlow(0)
    val rewindDurations = MutableStateFlow<Set<Int>>(emptySet())
    val rewindAvailable = MutableStateFlow(false)
    val rewindBudget = settingsManager.observeGbaRewindBudget().stateIn(viewModelScope, SharingStarted.Eagerly, 0)
    private var rewindEligibility = false
    val nativeRewind = MutableStateFlow(false)
    private var nativeCommand = false
    private fun nativeRewindCommand(action: String) {
        if (!nativeRewind.value) return
        nativeCommand = !nativeCommand
        retroGameView.retroGameView?.updateVariables(Variable("mgba_gbax_rewind_command", action + if (nativeCommand) "-a" else "-b"))
    }
    private fun nativeRewindBudget(value: Int) {
        if (!nativeRewind.value) return
        val budget = if (value == 8) 16 else value
        retroGameView.retroGameView?.updateVariables(Variable("mgba_gbax_rewind_budget", budget.toString()))
    }

    fun clearRewind() {
        rewind.clear()
        rewindCount.value = 0
        rewindDurations.value = emptySet()
        nativeRewindCommand("clear")
    }

    private suspend fun recordRewind(owner: LifecycleOwner) {
        rewindAvailable.value = false
        rewindEligibility = false
        clearRewind()
        nativeRewind.value = false
        try {
            val id = withContext(Dispatchers.IO) {
                com.swordfish.lemuroid.app.mobile.feature.main.backups.GbaPortableBackup(appContext).identify(game)
            }
            retroGameView.waitGLEvent<GLRetroView.GLRetroEvents.FrameRendered>()
            if (id.extended) {
                val view = retroGameView.retroGameView ?: return
                val options = view.getVariables().map { it.key }.toSet()
                if (!options.containsAll(listOf("mgba_gbax_rewind_budget", "mgba_gbax_rewind_command"))) return
                nativeRewind.value = true
                rewindEligibility = true
                rewindAvailable.value = true
                nativeRewindCommand("clear")
                // Native captures are clocked by retro_run, not wall time.
                combine(rewindBudget, loadingState, exportBusy) { budget, loading, exporting ->
                    if (!loading && !exporting) budget else 0
                }.collect { budget ->
                    nativeRewindBudget(budget)
                }
                return
            }
            rewindEligibility = id.size <= 32L * 1024 * 1024
            rewindAvailable.value = rewindEligibility
            if (!rewindEligibility) return
            var lastBudget = -1
            while (true) {
                delay(1000)
                val budget = rewindBudget.value.coerceAtMost(32)
                if (lastBudget != budget) {
                    clearRewind()
                    lastBudget = budget
                }
                if (budget == 0 || loadingState.value || exportBusy.value || activeSpeed.value != 1 ||
                    !owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                    if (rewind.size > 0) clearRewind()
                    continue
                }
                val view = retroGameView.retroGameView ?: continue
                val started = SystemClock.elapsedRealtime()
                val state = view.serializeState()
                if (state.isEmpty() || state.size > 2 * 1024 * 1024 || SystemClock.elapsedRealtime() - started > 250) {
                    rewindAvailable.value = false
                    rewindEligibility = false
                    clearRewind()
                    return
                }
                rewind.offer(state, budget * 1024L * 1024L, SystemClock.elapsedRealtime())
                rewindCount.value = rewind.size
                rewindDurations.value = rewind.availableDurations(SystemClock.elapsedRealtime())
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.w(e, "Rewind capture stopped")
            rewindAvailable.value = false
            rewindEligibility = false
        } finally {
            nativeRewindBudget(0)
            clearRewind()
            nativeRewind.value = false
            rewindAvailable.value = false
        }
    }

    fun rewindStep(seconds: Int) {
        if (seconds !in listOf(5, 10, 20)) return
        if (!rewindEligibility || rewindBudget.value == 0 || loadingState.value || exportBusy.value || (!nativeRewind.value && activeSpeed.value != 1)) return
        val view = retroGameView.retroGameView ?: return
        if (nativeRewind.value) {
            touchControls.releaseGbaTouchControls()
            nativeRewindCommand(seconds.toString())
            return
        }
        val state = rewind.popSeconds(SystemClock.elapsedRealtime(), seconds) ?: run {
            sideEffects.showToast(appContext.getString(R.string.gba_rewind_not_enough))
            return
        }
        rewindCount.value = rewind.size
        rewindDurations.value = rewind.availableDurations(SystemClock.elapsedRealtime())
        try {
            withLoading {
                touchControls.releaseGbaTouchControls()
                check(view.unserializeState(state))
            }
        } catch (e: Exception) {
            clearRewind()
            rewindAvailable.value = false
            rewindEligibility = false
            sideEffects.showToast(appContext.getString(R.string.gba_rewind_failed))
        }
    }

    internal val gbaCheats = com.swordfish.lemuroid.app.mobile.feature.game.cheats.GbaCheatManager(
        appContext, game, sharedPreferences, { retroGameView.retroGameView }, ::clearRewind,
    )
    private var pendingScreenshot: ByteArray? = null
    private var pendingSramExport: ByteArray? = null
    val exportBusy = MutableStateFlow(false)

    fun prepareScreenshot(onReady: (String) -> Unit) {
        if (exportBusy.value || loadingState.value) return
        exportBusy.value = true
        viewModelScope.launch {
            try {
                val view = retroGameView.retroGameView ?: error("Game not ready")
                val bitmap = view.takeScreenshot(960, 2) ?: error("Screenshot unavailable")
                pendingScreenshot = try {
                    withContext(Dispatchers.IO) {
                        ByteArrayOutputStream().use { stream ->
                            check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream))
                            stream.toByteArray()
                        }
                    }
                } finally {
                    bitmap.recycle()
                }
                onReady("NebulaGBA_${System.currentTimeMillis()}.png")
            } catch (e: CancellationException) {
                pendingScreenshot = null
                throw e
            } catch (e: Exception) {
                pendingScreenshot = null
                exportBusy.value = false
                Timber.w(e, "Screenshot export failed")
                sideEffects.showToast(appContext.getString(R.string.gba_export_failed))
            }
        }
    }

    fun prepareSramExport(onReady: (String) -> Unit) {
        if (exportBusy.value || loadingState.value) return
        exportBusy.value = true
        viewModelScope.launch {
            try {
                val view = retroGameView.retroGameView ?: error("Game not ready")
                // Snapshot the running core before opening the Android file picker.
                // This exports standard battery SRAM only, not GBAX SAVX sidecars.
                val bytes = view.serializeSRAM()
                check(bytes.isNotEmpty())
                pendingSramExport = bytes
                onReady("${romExportName}.sav")
            } catch (e: CancellationException) {
                pendingSramExport = null
                throw e
            } catch (e: Exception) {
                pendingSramExport = null
                exportBusy.value = false
                Timber.w(e, "SRAM export failed")
                sideEffects.showToast(appContext.getString(R.string.gba_export_failed))
            }
        }
    }

    private val romExportName = game.fileName.substringBeforeLast('.').ifBlank { "NebulaGBA" }

    fun finishFileExport(uri: Uri?, screenshot: Boolean) {
        val bytes = if (screenshot) pendingScreenshot else pendingSramExport
        if (screenshot) pendingScreenshot = null else pendingSramExport = null
        if (uri == null) {
            exportBusy.value = false
            return
        }
        viewModelScope.launch {
            try {
                checkNotNull(bytes)
                withContext(Dispatchers.IO) {
                    val stream = appContext.contentResolver.openOutputStream(uri, "wt")
                        ?: error("Cannot open destination")
                    stream.use { it.write(bytes) }
                }
                sideEffects.showToast(appContext.getString(R.string.gba_export_success))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.w(e, "File export failed")
                sideEffects.showToast(appContext.getString(R.string.gba_export_failed))
            } finally {
                exportBusy.value = false
            }
        }
    }

    val loadingState = MutableStateFlow(false)
    val gbaViewportMode = settingsManager.observeGbaViewportMode().stateIn(viewModelScope, SharingStarted.Eagerly, "fit")
    val gbaViewportScale = settingsManager.observeGbaViewportScale().stateIn(viewModelScope, SharingStarted.Eagerly, 100)

    suspend fun getStateSlots() = saves.getStateSlots()
    val gbaFastForwardSpeed = settingsManager.observeGbaFastForwardSpeed()
        .stateIn(viewModelScope, SharingStarted.Eagerly, 3)
    private val fastForward = FastForwardSession()
    private val activeSpeed = MutableStateFlow(1)
    val activeFastForwardSpeed = activeSpeed.asStateFlow()
    private val muteFastForward = settingsManager.observeGbaMuteFastForward()
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    init {
        if (system.id == SystemID.GBA) viewModelScope.launch {
            combine(activeSpeed, muteFastForward) { speed, mute -> speed > 1 && mute }
                .collect { muted -> retroGameView.retroGameView?.audioEnabled = !muted }
        }
        viewModelScope.launch {
            gbaFastForwardSpeed.collect {
                if (system.id == SystemID.GBA) applyFastForwardSpeed()
            }
        }
    }

    private inline fun withLoading(block: () -> Unit) {
        loadingState.value = true
        try {
            block()
        } finally {
            loadingState.value = false
        }
    }

    fun getGameState(): Flow<GameViewModelRetroGameView.GameState> {
        return retroGameView.getGameState()
    }

    fun getSideEffects(): Flow<GameViewModelSideEffects.UiEffect> {
        return sideEffects.getUiEffects()
    }

    fun getTiltConfiguration(): Flow<TiltConfiguration> {
        return tilt.getTiltConfiguration()
    }

    fun getSimulatedTiltEvents(): Flow<InputState> {
        return tilt.getSimulatedTiltEvents()
    }

    fun getTouchControlsSettings(
        density: Density,
        insets: WindowInsets,
    ): Flow<TouchControllerSettingsManager.Settings?> {
        return touchControls.getTouchControlsSettings(density, insets)
    }

    fun getTouchHapticFeedbackMode(): Flow<HapticFeedbackMode> {
        return touchControls.getTouchHapticFeedbackMode()
    }

    fun createRetroView(
        context: Context,
        lifecycle: LifecycleOwner,
    ): GLRetroView {
        val (gameData, result) = retroGameView.createRetroView(context, lifecycle)
        fastForward.setLatched(result.frameSpeed > 1)
        activeSpeed.value = result.frameSpeed
        if (system.id == SystemID.GBA) result.audioEnabled = !(result.frameSpeed > 1 && muteFastForward.value)
        viewModelScope.launch {
            gameData.quickSaveData?.let {
                saves.restoreAutoSaveAsync(it)
            }
        }
        return result
    }

    suspend fun loadGame(
        applicationContext: Context,
        game: Game,
        systemCoreConfig: SystemCoreConfig,
        gameLoader: GameLoader,
        requestLoadSave: Boolean,
    ) {
        Timber.i("Calling load game: $game")
        retroGameView.initialize(applicationContext, game, systemCoreConfig, gameLoader, requestLoadSave)
    }

    fun releaseGbaTouchControls() = touchControls.releaseGbaTouchControls()

    fun showEditControls(show: Boolean) {
        touchControls.showEditControls(show)
    }

    fun isEditControlShown(): Flow<Boolean> {
        return touchControls.isEditControlsShown()
    }

    fun updateTouchControllerSettings(touchControllerSettings: TouchControllerSettingsManager.Settings) {
        touchControls.updateTouchControllerSettings(touchControllerSettings)
    }

    fun resetTouchControls() {
        touchControls.resetTouchControls()
    }

    fun onScreenOrientationChanged(orientation: TouchControllerSettingsManager.Orientation) {
        touchControls.updateScreenOrientation(orientation)
    }

    fun isTouchControllerVisible(): Flow<Boolean> {
        return touchControls.isTouchControllerVisible()
    }

    fun getTouchControllerConfig(): Flow<ControllerConfig> {
        return touchControls.getTouchControllerConfig()
    }

    fun changeTiltConfiguration(tiltConfig: TiltConfiguration) {
        tilt.changeTiltConfiguration(tiltConfig)
    }

    fun isMenuPressed(): Flow<Boolean> {
        return touchControls.isMenuPressed()
    }

    suspend fun saveSlot(index: Int) {
        if (loadingState.value) return
        withLoading {
            saves.saveSlot(index)
        }
    }

    suspend fun loadSlot(index: Int) {
        if (loadingState.value) return
        clearRewind()
        withLoading {
            saves.loadSlot(index)
        }
    }

    suspend fun saveGbaQuickState() {
        if (loadingState.value) return
        withLoading { saves.savePersistentQuickState() }
    }

    suspend fun loadGbaQuickState() {
        if (loadingState.value) return
        clearRewind()
        withLoading { saves.loadPersistentQuickState() }
    }

    fun saveQuickSave() {
        Timber.d("Saving quick save")
        if (loadingState.value) return
        withLoading {
            saves.saveQuickSave()
        }
    }

    fun loadQuickSave() {
        Timber.d("Loading quick save")
        if (loadingState.value) return
        clearRewind()
        withLoading {
            saves.loadQuickSave()
        }
    }

    private fun applyFastForwardSpeed() {
        if (!system.fastForwardSupport) return
        val target = fastForward.speed(if (system.id == SystemID.GBA) gbaFastForwardSpeed.value else 2)
        retroGameView.retroGameView?.apply {
            if (frameSpeed != target) frameSpeed = target
            activeSpeed.value = frameSpeed
        }
    }

    fun setFastForward(enabled: Boolean) {
        fastForward.setLatched(enabled)
        applyFastForwardSpeed()
    }

    fun toggleFastForward() {
        if (retroGameView.retroGameView == null) return
        fastForward.toggle()
        applyFastForwardSpeed()
    }

    fun setFastForwardHeld(held: Boolean) {
        fastForward.setHeld(held)
        applyFastForwardSpeed()
    }

    override fun onPause(owner: LifecycleOwner) {
        setFastForwardHeld(false)
        nativeRewindBudget(0)
        clearRewind()
        super.onPause(owner)
    }

    suspend fun reset() =
        withLoading {
            try {
                delay(appContext.longAnimationDuration().toLong())
                clearRewind()
                retroGameView.retroGameViewFlow().reset()
            } catch (e: Throwable) {
                Timber.e(e, "Error in reset")
            }
        }

    fun requestFinish() {
        if (loadingState.value) return
        viewModelScope.launch {
            withLoading {
                val snapshot = saves.captureSaveSnapshot(true) ?: return@launch
                saves.writeSaveSnapshot(snapshot)
                sideEffects.requestSuccessfulFinish()
            }
        }
    }

    fun requestBackgroundSave() {
        if (loadingState.value) return
        GameService.schedule {
            val snapshot = saves.captureSaveSnapshot(false)
            saves.writeSaveSnapshot(snapshot)
        }
    }

    fun handleVirtualInputEvent(events: List<InputEvent>) {
        touchControls.handleVirtualInputEvent(events)
    }

    override fun onCreate(owner: LifecycleOwner) {
        super.onCreate(owner)

        owner.lifecycle.addObserver(tilt)
        owner.lifecycle.addObserver(inputs)
        owner.lifecycle.addObserver(retroGameView)
        owner.lifecycle.addObserver(touchControls)
        if (system.id == SystemID.GBA) {
            owner.launchOnState(Lifecycle.State.RESUMED) { recordRewind(owner) }
        }
    }

    fun sendKeyEvent(
        keyCode: Int,
        event: KeyEvent,
    ): Boolean {
        return inputs.sendKeyEvent(keyCode, event)
    }

    fun sendMotionEvent(event: MotionEvent): Boolean {
        return inputs.sendMotionEvent(event)
    }
}

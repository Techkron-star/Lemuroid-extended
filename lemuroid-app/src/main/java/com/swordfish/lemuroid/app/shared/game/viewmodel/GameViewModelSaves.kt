package com.swordfish.lemuroid.app.shared.game.viewmodel

import android.content.Context
import android.graphics.Bitmap
import com.swordfish.lemuroid.app.shared.gamemenu.GameMenuHelper
import com.swordfish.lemuroid.R
import com.swordfish.lemuroid.app.mobile.feature.settings.SettingsManager
import com.swordfish.lemuroid.common.graphics.GraphicsUtils
import com.swordfish.lemuroid.common.graphics.takeScreenshot
import com.swordfish.lemuroid.lib.library.GameSystem
import com.swordfish.lemuroid.lib.library.SystemCoreConfig
import com.swordfish.lemuroid.lib.library.db.entity.Game
import com.swordfish.lemuroid.lib.saves.IncompatibleStateException
import com.swordfish.lemuroid.lib.saves.SaveState
import com.swordfish.lemuroid.lib.saves.SavesManager
import com.swordfish.lemuroid.lib.saves.StatesManager
import com.swordfish.lemuroid.lib.saves.StatesPreviewManager
import com.swordfish.libretrodroid.GLRetroView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import com.swordfish.lemuroid.common.kotlin.StateBytes
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import timber.log.Timber
import kotlin.math.roundToInt

class GameViewModelSaves(
    private val appContext: Context,
    private val system: GameSystem,
    private val game: Game,
    private val systemCoreConfig: SystemCoreConfig,
    private val retroGameView: GameViewModelRetroGameView,
    private val settingsManager: SettingsManager,
    private val savesManager: SavesManager,
    private val statesManager: StatesManager,
    private val statesPreviewManager: StatesPreviewManager,
    private val sideEffects: GameViewModelSideEffects,
) {
    private var currentQuickSave: SaveState? = null

    data class SaveSnapshot(
        val sram: ByteArray,
        val autoSave: SaveState?,
    )

    data class SlotSummary(val index: Int, val exists: Boolean, val date: String, val preview: Bitmap?)

    suspend fun getStateSlots(): List<SlotSummary> =
        statesManager.getSavedSlotsInfo(game, systemCoreConfig.coreID).mapIndexed { index, info ->
            SlotSummary(
                index, info.exists, GameMenuHelper.getSaveStateDescription(info),
                GameMenuHelper.getSaveStateBitmap(appContext, statesPreviewManager, info, game, systemCoreConfig.coreID, index),
            )
        }

    suspend fun saveSlot(index: Int) {
        try {
            val state = getCurrentSaveState() ?: error("No active core")
            statesManager.setSlotSave(game, state, systemCoreConfig.coreID, index)
            sideEffects.showToast(appContext.getString(R.string.gba_state_saved))
            try {
                takeScreenshotPreview(index)
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { Timber.w(e, "State preview failed") }
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) {
            Timber.e(e, "Slot %d capture/write failed", index)
            sideEffects.showToast(appContext.getString(R.string.gba_state_save_failed))
        }
    }

    suspend fun loadSlot(index: Int) {
        try {
            val state = statesManager.getSlotSave(game, systemCoreConfig.coreID, index)
                ?: error("Empty state slot")
            check(loadSaveState(state)) { "Core rejected slot state" }
            sideEffects.showToast(appContext.getString(R.string.gba_state_loaded))
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) {
            Timber.e(e, "Slot %d read/restore failed", index)
            val errorMessageId =
                when (e) {
                    is IncompatibleStateException -> R.string.error_message_incompatible_state
                    else -> R.string.game_toast_load_state_failed
                }
            sideEffects.showToast(appContext.getString(errorMessageId))
        }
    }

    suspend fun captureSaveSnapshot(useEmulationThread: Boolean): SaveSnapshot? {
        val retroGameView = retroGameView.retroGameView ?: return null
        val sramState = retroGameView.serializeSRAM(useEmulationThread)
        // A failed optional state must not prevent saving battery SRAM.
        val autoSaveState = if (isAutoSaveEnabled()) {
            try { getCurrentSaveState(useEmulationThread) }
            catch (e: Exception) { Timber.w(e, "Autosave capture failed"); null }
        } else null
        return SaveSnapshot(sramState, autoSaveState)
    }

    suspend fun writeSaveSnapshot(snapshot: SaveSnapshot?) {
        if (snapshot == null) return
        Timber.i(
            "GameViewModelSaves.write game=%s core=%s writingSram=%s writingAutoSave=%s",
            game.id,
            systemCoreConfig.coreID,
            true,
            snapshot.autoSave != null,
        )
        savesManager.setSaveRAM(game, snapshot.sram)
        snapshot.autoSave?.let {
            try { statesManager.setAutoSave(game, systemCoreConfig.coreID, it) }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { Timber.e(e, "Autosave write failed; SRAM already saved") }
        }
    }

    // On some cores unserialize fails with no reason. So we need to try multiple times.
    suspend fun restoreAutoSaveAsync(saveState: SaveState) {
        // PPSSPP and Mupen64 initialize some state while rendering the first frame, so we have to wait before restoring
        // the autosave. Do not change thread here. Stick to the GL one to avoid issues with PPSSPP.
        if (!isAutoSaveEnabled()) return

        try {
            retroGameView.waitGLEvent<GLRetroView.GLRetroEvents.FrameRendered>()
            restoreQuickSave(saveState)
        } catch (e: Throwable) {
            Timber.e(e, "Error while loading auto-save")
        }
    }

    private fun getCurrentSaveState(useEmulationThread: Boolean = true): SaveState? {
        val retroGameView = retroGameView.retroGameView ?: return null
        val currentDisk =
            if (system.hasMultiDiskSupport) {
                retroGameView.getCurrentDisk(useEmulationThread)
            } else {
                0
            }
        val bytes = retroGameView.serializeState(useEmulationThread)
        StateBytes.validate(bytes)
        Timber.d("Captured state: core=%s bytes=%d", systemCoreConfig.coreID, bytes.size)
        return SaveState(
            bytes,
            SaveState.Metadata(currentDisk, systemCoreConfig.statesVersion),
        )
    }

    private suspend fun isAutoSaveEnabled(): Boolean {
        return systemCoreConfig.statesSupported && settingsManager.autoSave()
    }

    private suspend fun takeScreenshotPreview(index: Int) {
        val sizeInDp = StatesPreviewManager.PREVIEW_SIZE_DP
        val previewSize = GraphicsUtils.convertDpToPixel(sizeInDp, appContext).roundToInt()
        val preview = retroGameView.retroGameView?.takeScreenshot(previewSize, 3)
        if (preview != null) {
            statesPreviewManager.setPreviewForSlot(game, preview, systemCoreConfig.coreID, index)
        }
    }

    // Now that we wait for the first rendered frame this is probably no longer needed, but we'll keep it just to be sure
    private suspend fun restoreQuickSave(saveState: SaveState) {
        var times = 10

        while (!loadSaveState(saveState) && times > 0) {
            delay(200)
            times--
        }
    }

    private fun loadSaveState(saveState: SaveState): Boolean {
        val retroGameView = retroGameView.retroGameView ?: return false

        if (systemCoreConfig.statesVersion != saveState.metadata.version) {
            throw IncompatibleStateException()
        }

        if (system.hasMultiDiskSupport &&
            retroGameView.getAvailableDisks() > 1 &&
            retroGameView.getCurrentDisk() != saveState.metadata.diskIndex
        ) {
            retroGameView.changeDisk(saveState.metadata.diskIndex)
        }

        StateBytes.validate(saveState.state)
        val loaded = retroGameView.unserializeState(saveState.state)
        Timber.d("Restore state: core=%s bytes=%d result=%s", systemCoreConfig.coreID, saveState.state.size, loaded)
        return loaded
    }

    suspend fun savePersistentQuickState() {
        try {
            val state = getCurrentSaveState() ?: error("No active core")
            check(state.state.isNotEmpty()) { "Empty core state" }
            statesManager.setQuickState(game, systemCoreConfig.coreID, state)
            sideEffects.showToast(appContext.getString(R.string.game_toast_quick_save_saved))
        } catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (e: Exception) {
            Timber.e(e, "Quick state capture/write failed")
            sideEffects.showToast(appContext.getString(R.string.gba_quick_save_failed))
        }
    }

    suspend fun loadPersistentQuickState() {
        try {
            val state = statesManager.getQuickState(game, systemCoreConfig.coreID)
                ?: error("No readable quick state")
            check(loadSaveState(state)) { "Core rejected quick state" }
            sideEffects.showToast(appContext.getString(R.string.game_toast_quick_save_loaded))
        } catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (e: Exception) {
            Timber.e(e, "Quick state load failed")
            sideEffects.showToast(appContext.getString(R.string.game_toast_load_state_failed))
        }
    }

    fun saveQuickSave() {
        try {
            currentQuickSave = getCurrentSaveState() ?: error("No active core")
            sideEffects.showToast(appContext.getString(R.string.game_toast_quick_save_saved))
        } catch (e: Exception) {
            Timber.e(e, "In-memory quick save failed")
            sideEffects.showToast(appContext.getString(R.string.gba_state_save_failed))
        }
    }

    fun loadQuickSave() {
        try {
            check(loadSaveState(currentQuickSave ?: error("No quick state"))) { "Core rejected quick state" }
            sideEffects.showToast(appContext.getString(R.string.game_toast_quick_save_loaded))
        } catch (e: Exception) {
            Timber.e(e, "In-memory quick load failed")
            sideEffects.showToast(appContext.getString(R.string.game_toast_load_state_failed))
        }
    }
}

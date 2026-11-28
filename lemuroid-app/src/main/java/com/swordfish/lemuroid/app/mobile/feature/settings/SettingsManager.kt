package com.swordfish.lemuroid.app.mobile.feature.settings

import android.content.Context
import android.content.SharedPreferences
import com.fredporciuncula.flow.preferences.FlowSharedPreferences
import com.swordfish.lemuroid.R
import com.swordfish.lemuroid.lib.core.CoreVariablesManager
import com.swordfish.lemuroid.lib.library.SystemID
import com.swordfish.lemuroid.app.shared.settings.HDModeQuality
import com.swordfish.lemuroid.common.math.Fraction
import com.swordfish.lemuroid.lib.storage.cache.CacheCleaner
import dagger.Lazy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

class SettingsManager(private val context: Context, sharedPreferences: Lazy<SharedPreferences>) {
    private val sharedPreferences by lazy { FlowSharedPreferences(sharedPreferences.get()) }

    private fun getString(resId: Int) = context.getString(resId)

    suspend fun autoSave() = booleanPreference(R.string.pref_key_autosave, true)

    fun observeGbaFastForwardSpeed() =
        sharedPreferences.getString(getString(R.string.pref_key_gba_fast_forward_speed), "3")
            .asFlow()
            .map { it.toIntOrNull()?.takeIf { speed -> speed in 2..8 } ?: 3 }

    fun observeGbaMuteFastForward() =
        sharedPreferences.getBoolean("gba_mute_fast_forward_v1", false).asFlow()

    fun observeGbaRewindBudget() =
        sharedPreferences.getString("gba_rewind_budget_v1", "0").asFlow()
            .map { it.toIntOrNull()?.takeIf { mb -> mb in listOf(0, 8, 16, 32, 64, 96) } ?: 0 }

    fun observeGbaViewportMode() =
        sharedPreferences.getString("gba_viewport_mode_v1", "fit").asFlow()
            .map { it.takeIf { mode -> mode in listOf("fit", "integer", "expanded") } ?: "fit" }

    fun observeGbaViewportScale() =
        sharedPreferences.getString("gba_viewport_scale_v1", "100").asFlow()
            .map { it.toIntOrNull()?.coerceIn(50, 100) ?: 100 }

    fun observeGbaTurboRate() =
        sharedPreferences.getString(
            CoreVariablesManager.computeSharedPreferenceKey("mgba_gbax_turbo_rate", SystemID.GBA.dbname),
            "15",
        ).asFlow().map { it.takeIf { rate -> rate in listOf("5", "10", "15", "30") } ?: "15" }

    suspend fun hapticFeedbackMode() = stringPreference(R.string.pref_key_haptic_feedback_mode, "press")

    suspend fun lowLatencyAudio() = booleanPreference(R.string.pref_key_low_latency_audio, false)

    fun observeScreenFilter() =
        sharedPreferences.getString(
            getString(R.string.pref_key_shader_filter),
            context.resources.getStringArray(R.array.pref_key_shader_filter_values).first(),
        ).asFlow()

    suspend fun screenFilter() = observeScreenFilter().first()

    fun observeHdMode() =
        sharedPreferences.getBoolean(getString(R.string.pref_key_hd_mode), false).asFlow()

    suspend fun hdMode() = observeHdMode().first()

    suspend fun viewportAlignment() = stringPreference(R.string.pref_key_viewport_alignment, "center")

    fun observeHdModeQuality() =
        sharedPreferences.getInt(getString(R.string.pref_key_hd_mode_quality), 1)
            .asFlow().map { HDModeQuality.parse(it) }

    suspend fun hdModeQuality() = observeHdModeQuality().first()

    suspend fun tiltSensitivity() = floatPreference(R.string.pref_key_tilt_sensitivity_index, 10, 6)

    suspend fun autoSaveSync() = booleanPreference(R.string.pref_key_save_sync_auto, false)

    suspend fun syncSaves() = booleanPreference(R.string.pref_key_save_sync_enable, true)

    suspend fun syncStatesCores() = stringSetPreference(R.string.pref_key_save_sync_cores, setOf())

    suspend fun enableRumble() = booleanPreference(R.string.pref_key_enable_rumble, false)

    suspend fun enableDeviceRumble() = booleanPreference(R.string.pref_key_enable_device_rumble, false)

    suspend fun enableImmersiveMode() = booleanPreference(R.string.pref_key_enable_immersive_mode, false)

    suspend fun cacheSizeBytes() =
        stringPreference(
            R.string.pref_key_max_cache_size,
            CacheCleaner.getDefaultCacheLimit().toString(),
        )

    suspend fun allowDirectGameLoad() = booleanPreference(R.string.pref_key_allow_direct_game_load, true)

    private suspend fun booleanPreference(
        keyId: Int,
        default: Boolean,
    ): Boolean =
        withContext(Dispatchers.IO) {
            sharedPreferences.getBoolean(getString(keyId), default)
                .asFlow()
                .first()
        }

    private suspend fun stringPreference(
        keyId: Int,
        default: String,
    ): String =
        withContext(Dispatchers.IO) {
            sharedPreferences.getString(getString(keyId), default)
                .asFlow()
                .first()
        }

    private suspend fun stringSetPreference(
        keyId: Int,
        default: Set<String>,
    ): Set<String> =
        withContext(Dispatchers.IO) {
            sharedPreferences.getStringSet(getString(keyId), default)
                .asFlow()
                .first()
        }

    private suspend fun floatPreference(
        keyId: Int,
        denominator: Int,
        defaultNumerator: Int,
    ): Float =
        withContext(Dispatchers.IO) {
            sharedPreferences.getInt(getString(keyId), defaultNumerator)
                .asFlow()
                .map { Fraction(it, denominator).floatValue }
                .first()
        }

    private suspend fun intPreference(
        keyId: Int,
        default: Int,
    ): Int =
        withContext(Dispatchers.IO) {
            sharedPreferences.getInt(getString(keyId), default)
                .asFlow()
                .first()
        }
}

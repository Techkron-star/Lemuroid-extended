package com.swordfish.touchinput.radial.settings

import android.content.SharedPreferences
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.max
import androidx.core.content.edit
import com.swordfish.lemuroid.common.compose.pxToDp
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.combine
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import timber.log.Timber

class TouchControllerSettingsManager(private val sharedPreferences: SharedPreferences) {
    enum class Orientation {
        PORTRAIT,
        LANDSCAPE,
    }

    @Serializable
    data class Settings(
        val scale: Float = DEFAULT_SCALE,
        val rotation: Float = DEFAULT_ROTATION,
        val marginX: Float = DEFAULT_MARGIN_X,
        val marginY: Float = DEFAULT_MARGIN_Y,
        val showExtraButtons: Boolean = true,
        val opacity: Float = 1f,
        val leftScale: Float? = null,
        val rightScale: Float? = null,
        val freeLayout: Boolean = false,
        val freeButtons: Map<String, FreeButtonPlacement> = emptyMap(),
    )

    private fun computeInsetsPaddings(
        density: Density,
        insets: WindowInsets,
    ): PaddingValues {
        val result =
            PaddingValues(
                insets.getLeft(density, layoutDirection = LayoutDirection.Ltr).pxToDp(density),
                insets.getTop(density).pxToDp(density),
                insets.getRight(density, layoutDirection = LayoutDirection.Ltr).pxToDp(density),
                insets.getBottom(density).pxToDp(density),
            )
        return result
    }

    private val cachedSettings = mutableMapOf<String, MutableStateFlow<Settings?>>()

    fun observeSettings(
        touchControllerID: TouchControllerID,
        orientation: Orientation,
        density: Density,
        insets: WindowInsets,
        profile: String? = null,
    ): Flow<Settings> {
        val paddings = computeInsetsPaddings(density, insets)
        val horizontalPadding =
            max(
                paddings.calculateLeftPadding(LayoutDirection.Ltr),
                paddings.calculateRightPadding(LayoutDirection.Ltr),
            )
        val verticalPadding = paddings.calculateBottomPadding()
        val defaultSettings =
            Settings(
                scale = DEFAULT_SCALE,
                rotation = DEFAULT_ROTATION,
                marginX = horizontalPadding.value / MAX_MARGINS,
                marginY = verticalPadding.value / MAX_MARGINS,
            )
        val global = settingsFlow(getPreferenceString(touchControllerID, orientation))
        if (profile == null) return global.map { it ?: defaultSettings }
        val local = settingsFlow(getPreferenceString(touchControllerID, orientation, profile))
        return combine(global, local) { inherited, override -> override ?: inherited ?: defaultSettings }
    }

    private fun settingsFlow(key: String): MutableStateFlow<Settings?> =
        cachedSettings.getOrPut(key) {
            val settings = runCatching {
                sharedPreferences.getString(key, null)
                    ?.let { Json.decodeFromString(Settings.serializer(), it) }
            }.onFailure { Timber.w(it, "Ignoring invalid touch settings") }.getOrNull()
            MutableStateFlow(settings)
        }

    suspend fun storeSettings(
        touchControllerID: TouchControllerID,
        orientation: Orientation,
        settings: Settings,
        profile: String? = null,
    ) {
        val key = getPreferenceString(touchControllerID, orientation, profile)
        settingsFlow(key).value = settings
        // SharedPreferences.apply updates the in-process value immediately and
        // writes to disk asynchronously, preserving slider update order.
        sharedPreferences.edit {
            putString(key, Json.encodeToString(Settings.serializer(), settings))
        }
    }

    suspend fun resetSettings(
        touchControllerID: TouchControllerID,
        orientation: Orientation,
        profile: String? = null,
    ) {
        val key = getPreferenceString(touchControllerID, orientation, profile)
        settingsFlow(key).value = null
        sharedPreferences.edit { remove(key) }
    }

    companion object {
        const val DEFAULT_SCALE = 0.5f
        const val DEFAULT_ROTATION = 0.0f
        const val DEFAULT_MARGIN_X = 0.0f
        const val DEFAULT_MARGIN_Y = 0.0f

        const val MAX_ROTATION = 45f
        const val MIN_SCALE = 0.75f
        const val MAX_SCALE = 1.5f

        const val MAX_MARGINS = 96f
    }

    private fun getPreferenceString(
        controllerID: TouchControllerID,
        orientation: Orientation,
        profile: String? = null,
    ): String {
        val base = "touch_controller_settings_${controllerID}_${orientation.ordinal}"
        return if (profile == null) base else "${base}_rom_$profile"
    }
}

package com.swordfish.touchinput.radial.settings

import kotlinx.serialization.Serializable

@Serializable
data class FreeButtonPlacement(
    val x: Float,
    val y: Float,
    val size: Float,
    val opacity: Float? = null,
    val hidden: Boolean = false,
)

enum class FreeGbaButton(val label: String, val keyCode: Int?) {
    DPAD("D-pad", null),
    A("A", android.view.KeyEvent.KEYCODE_BUTTON_A),
    B("B", android.view.KeyEvent.KEYCODE_BUTTON_B),
    L("L", android.view.KeyEvent.KEYCODE_BUTTON_L1),
    R("R", android.view.KeyEvent.KEYCODE_BUTTON_R1),
    START("Start", android.view.KeyEvent.KEYCODE_BUTTON_START),
    SELECT("Select", android.view.KeyEvent.KEYCODE_BUTTON_SELECT),
    TURBO_A("TA", android.view.KeyEvent.KEYCODE_BUTTON_X),
    TURBO_B("TB", android.view.KeyEvent.KEYCODE_BUTTON_Y),
    MENU("Menu", android.view.KeyEvent.KEYCODE_BUTTON_MODE);

    fun placement(settings: TouchControllerSettingsManager.Settings, landscape: Boolean): FreeButtonPlacement =
        settings.freeButtons[name] ?: defaultPlacement(landscape)

    fun defaultPlacement(landscape: Boolean): FreeButtonPlacement {
        val p = when (this) {
            DPAD -> FreeButtonPlacement(0.19f, 0.78f, 0.32f)
            A -> FreeButtonPlacement(0.87f, 0.76f, 0.19f)
            B -> FreeButtonPlacement(0.65f, 0.84f, 0.19f)
            L -> FreeButtonPlacement(0.13f, 0.58f, 0.16f)
            R -> FreeButtonPlacement(0.87f, 0.58f, 0.16f)
            START -> FreeButtonPlacement(0.58f, 0.95f, 0.13f)
            SELECT -> FreeButtonPlacement(0.40f, 0.95f, 0.13f)
            TURBO_A -> FreeButtonPlacement(0.88f, 0.66f, 0.14f)
            TURBO_B -> FreeButtonPlacement(0.68f, 0.69f, 0.14f)
            MENU -> FreeButtonPlacement(0.50f, 0.61f, 0.13f)
        }
        if (!landscape) return p
        return when (this) {
            DPAD -> FreeButtonPlacement(0.15f, 0.67f, 0.42f)
            A -> FreeButtonPlacement(0.91f, 0.65f, 0.24f)
            B -> FreeButtonPlacement(0.79f, 0.80f, 0.24f)
            L -> FreeButtonPlacement(0.10f, 0.25f, 0.20f)
            R -> FreeButtonPlacement(0.90f, 0.25f, 0.20f)
            START -> FreeButtonPlacement(0.57f, 0.91f, 0.16f)
            SELECT -> FreeButtonPlacement(0.43f, 0.91f, 0.16f)
            TURBO_A -> FreeButtonPlacement(0.92f, 0.45f, 0.18f)
            TURBO_B -> FreeButtonPlacement(0.80f, 0.50f, 0.18f)
            MENU -> FreeButtonPlacement(0.50f, 0.80f, 0.15f)
        }
    }

    fun visible(showExtraButtons: Boolean): Boolean =
        showExtraButtons || (this != TURBO_A && this != TURBO_B)
}

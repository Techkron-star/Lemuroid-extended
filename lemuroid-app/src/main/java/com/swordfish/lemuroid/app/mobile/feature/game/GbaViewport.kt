package com.swordfish.lemuroid.app.mobile.feature.game

import kotlin.math.floor

/** Fit the original 240×160 framebuffer into a safe rectangle without stretching. */
internal object GbaViewport {
    data class Bounds(val left: Float, val top: Float, val right: Float, val bottom: Float)

    fun fit(left: Float, top: Float, width: Float, height: Float, percent: Int, integer: Boolean): Bounds {
        val available = minOf(width / 240f, height / 160f) * (percent.coerceIn(50, 100) / 100f)
        val factor = if (integer && available >= 1f) floor(available) else available
        val w = 240f * factor
        val h = 160f * factor
        val x = left + (width - w) / 2f
        val y = top + (height - h) / 2f
        return Bounds(x, y, x + w, y + h)
    }
}

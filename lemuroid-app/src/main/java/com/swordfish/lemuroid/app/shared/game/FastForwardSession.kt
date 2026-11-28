package com.swordfish.lemuroid.app.shared.game

/** Temporary holds never overwrite the persistent-in-session toggle. */
internal class FastForwardSession {
    private var latched = false
    private var held = false

    fun setLatched(enabled: Boolean) {
        latched = enabled
    }

    fun toggle() {
        latched = !latched
    }

    fun setHeld(enabled: Boolean) {
        held = enabled
    }

    fun speed(configured: Int): Int = if (latched || held) configured.coerceIn(2, 8) else 1
}

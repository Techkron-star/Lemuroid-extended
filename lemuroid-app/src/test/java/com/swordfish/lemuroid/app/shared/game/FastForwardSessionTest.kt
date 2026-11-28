package com.swordfish.lemuroid.app.shared.game

import org.junit.Assert.assertEquals
import org.junit.Test

class FastForwardSessionTest {
    @Test
    fun holdReturnsToNormalAndUsesCurrentMultiplier() {
        val session = FastForwardSession()
        assertEquals(1, session.speed(3))
        session.setHeld(true)
        assertEquals(3, session.speed(3))
        assertEquals(8, session.speed(8))
        session.setHeld(false)
        assertEquals(1, session.speed(8))
    }

    @Test
    fun holdDoesNotClearLatchedFastForward() {
        val session = FastForwardSession()
        session.toggle()
        session.setHeld(true)
        session.setHeld(false)
        assertEquals(3, session.speed(3))
        session.toggle()
        assertEquals(1, session.speed(3))
    }

    @Test
    fun latchCanChangeWhileHeldAndInvalidSpeedIsClamped() {
        val session = FastForwardSession()
        session.setLatched(true)
        session.setHeld(true)
        session.setLatched(false)
        assertEquals(8, session.speed(99))
        session.setHeld(false)
        assertEquals(1, session.speed(3))
    }
}

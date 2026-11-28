package com.swordfish.lemuroid.app.mobile.feature.game

import org.junit.Assert.assertEquals
import org.junit.Test

class GbaViewportTest {
    @Test fun fitPreservesAspectAndCenters() {
        val b = GbaViewport.fit(0f, 0f, 1000f, 500f, 100, false)
        assertEquals(750f, b.right - b.left, 0.001f)
        assertEquals(500f, b.bottom - b.top, 0.001f)
        assertEquals(125f, b.left, 0.001f)
    }

    @Test fun integerModeUsesWholeFramebufferMultiples() {
        val b = GbaViewport.fit(0f, 0f, 1000f, 500f, 100, true)
        assertEquals(720f, b.right - b.left, 0.001f)
        assertEquals(480f, b.bottom - b.top, 0.001f)
    }

    @Test fun tinyAreaFallsBackToFractionalFit() {
        val b = GbaViewport.fit(10f, 20f, 120f, 80f, 100, true)
        assertEquals(120f, b.right - b.left, 0.001f)
        assertEquals(80f, b.bottom - b.top, 0.001f)
        assertEquals(10f, b.left, 0.001f)
    }
}

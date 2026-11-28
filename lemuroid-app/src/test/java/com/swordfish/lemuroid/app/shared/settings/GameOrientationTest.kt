package com.swordfish.lemuroid.app.shared.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class GameOrientationTest {
    @Test
    fun resolveDefaultAndOverride() {
        assertEquals("auto", GameOrientation.resolve(null, null))
        assertEquals("landscape", GameOrientation.resolve("landscape", "inherit"))
        assertEquals("portrait", GameOrientation.resolve("landscape", "portrait"))
        assertEquals("auto", GameOrientation.resolve("landscape", "auto"))
        assertEquals("auto", GameOrientation.resolve("invalid", "invalid"))
        assertEquals("portrait", GameOrientation.resolve("portrait", "invalid"))
    }

    @Test
    fun romKeysAreStableAndDistinct() {
        val uri = "content://example/rom/1"
        assertEquals(GameOrientation.romKey(uri), GameOrientation.romKey(uri))
        assertNotEquals(GameOrientation.romKey(uri), GameOrientation.romKey("content://example/rom/2"))
    }
}

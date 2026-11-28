package com.swordfish.lemuroid.app.shared.game

import com.swordfish.lemuroid.common.kotlin.StateBytes
import java.io.ByteArrayInputStream
import java.io.IOException
import org.junit.Assert.assertArrayEquals
import org.junit.Test

class StateBytesTest {
    @Test fun legacyStateRemainsUnchanged() {
        val bytes = byteArrayOf(1, 2, 3)
        assertArrayEquals(bytes, StateBytes.read(ByteArrayInputStream(bytes)))
    }

    @Test(expected = IOException::class)
    fun emptyStateIsRejected() {
        StateBytes.read(ByteArrayInputStream(byteArrayOf()))
    }

    @Test(expected = IOException::class)
    fun invalidGbaxLengthIsRejected() {
        StateBytes.read(ByteArrayInputStream(byteArrayOf(1, 0, 0, 0) + "GBAXST01".toByteArray()))
    }

    @Test(expected = IOException::class)
    fun truncatedGbaxIsRejected() {
        val size = 164 + 0x61000
        val prefix = ByteArray(4) { (size ushr (8 * it)).toByte() } + "GBAXST01".toByteArray()
        StateBytes.read(ByteArrayInputStream(prefix))
    }
}

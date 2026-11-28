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

    @Test fun compactGbaxRoundTrip() {
        val length = 164 + 0x61000
        val state = ByteArray(StateBytes.GBAX_CAPACITY)
        repeat(4) { state[it] = (length ushr (8 * it)).toByte() }
        "GBAXST01".toByteArray().copyInto(state, 4)
        state[length + 3] = 42
        val output = java.io.ByteArrayOutputStream()
        StateBytes.write(output, state)
        org.junit.Assert.assertEquals(8 + 4 + length, output.size())
        val restored = StateBytes.read(ByteArrayInputStream(output.toByteArray()))
        assertArrayEquals(state, restored)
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

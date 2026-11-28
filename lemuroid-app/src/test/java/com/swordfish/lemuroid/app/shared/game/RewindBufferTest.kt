package com.swordfish.lemuroid.app.shared.game

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RewindBufferTest {
    @Test fun evictsOldestToRespectBudget() {
        val b = RewindBuffer()
        b.offer(byteArrayOf(1, 1), 4, 0)
        b.offer(byteArrayOf(2, 2), 4, 1000)
        b.offer(byteArrayOf(3, 3), 4, 2000)
        assertEquals(4L, b.usedBytes)
        assertEquals(3, b.pop(3000)?.first()?.toInt())
        assertEquals(2, b.pop(3000)?.first()?.toInt())
        assertNull(b.pop(3000))
    }
    @Test fun clearsOversizedStateAndBoundsCount() {
        val b = RewindBuffer()
        repeat(100) { b.offer(byteArrayOf(1), 1000, it * 1000L) }
        assertEquals(21, b.size)
        b.offer(ByteArray(5), 4, 100000)
        assertEquals(0, b.size)
        assertEquals(0L, b.usedBytes)
    }
    @Test fun timedJumpsRejectShortHistoryAndDiscardFuture() {
        val b = RewindBuffer()
        repeat(21) { b.offer(byteArrayOf(it.toByte()), 1000, it * 1000L) }
        assertEquals(15, b.popSeconds(20000L, 5)?.first()?.toInt())
        assertEquals(5, b.popSeconds(20000L, 10)?.first()?.toInt())
        assertNull(b.popSeconds(20000L, 20))
    }
    @Test fun skipsRecentSnapshot() {
        val b = RewindBuffer()
        b.offer(byteArrayOf(1), 8, 1000)
        b.offer(byteArrayOf(2), 8, 2000)
        assertEquals(1, b.pop(2100)?.first()?.toInt())
    }
}

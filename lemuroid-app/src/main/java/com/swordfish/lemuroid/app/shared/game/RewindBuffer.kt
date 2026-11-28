package com.swordfish.lemuroid.app.shared.game

/** Main-thread owned, bounded history. No disk or save-slot writes. */
internal class RewindBuffer {
    private data class Snapshot(val data: ByteArray, val time: Long)
    private val history = ArrayDeque<Snapshot>()
    private var bytes = 0L
    val size: Int get() = history.size
    val usedBytes: Long get() = bytes

    fun offer(state: ByteArray, budget: Long, time: Long) {
        if (budget <= 0 || state.isEmpty() || state.size.toLong() > budget) {
            clear()
            return
        }
        while (history.isNotEmpty() && (bytes + state.size > budget || history.size >= 60)) {
            bytes -= history.removeFirst().data.size
        }
        history.addLast(Snapshot(state, time))
        bytes += state.size
    }

    fun pop(now: Long): ByteArray? {
        // Skip the very recent snapshot so each tap goes visibly backwards.
        while (history.size > 1 && now - history.last().time < 500) {
            bytes -= history.removeLast().data.size
        }
        val snapshot = history.removeLastOrNull() ?: return null
        bytes -= snapshot.data.size
        return snapshot.data
    }

    fun clear() {
        history.clear()
        bytes = 0
    }
}

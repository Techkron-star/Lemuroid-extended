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
        while (history.isNotEmpty() && (bytes + state.size > budget || history.size >= 21)) {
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

    private fun indexFor(now: Long, seconds: Int): Int {
        require(seconds in listOf(5, 10, 20))
        val target = now - seconds * 1000L
        // Require the requested duration to exist, even if a more recent
        // sample happens to be within the sampling tolerance.
        if (history.isEmpty() || history.first().time > target) return -1
        val chosen = history.indexOfFirst { it.time >= target }
        return if (chosen >= 0 && history[chosen].time - target <= 1100L) chosen else -1
    }

    fun availableDurations(now: Long): Set<Int> =
        listOf(5, 10, 20).filter { indexFor(now, it) >= 0 }.toSet()

    /** At 1x, choose a sample no more than one sampling interval newer than the target. */
    fun popSeconds(now: Long, seconds: Int): ByteArray? {
        val chosen = indexFor(now, seconds)
        if (chosen < 0) return null
        while (history.lastIndex > chosen) bytes -= history.removeLast().data.size
        val snapshot = history.last()
        // Rebase older samples so repeated jumps refer to restored emulated time.
        val offset = now - snapshot.time
        val rebased = history.map { it.copy(time = it.time + offset) }
        history.clear()
        history.addAll(rebased)
        return snapshot.data
    }

    fun clear() {
        history.clear()
        bytes = 0
    }
}

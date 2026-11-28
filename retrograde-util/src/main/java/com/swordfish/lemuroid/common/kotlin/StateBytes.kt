package com.swordfish.lemuroid.common.kotlin

import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.PushbackInputStream

/** Fixed Libretro GBAX v1 envelope; keep in sync with GBAX_RETRO_MAX in libretro.c. */
object StateBytes {
    const val GBAX_CAPACITY = 4 + 164 + 0x61000 + 1024 * (65536 + 4)
    private val magic = "GBAXST01".toByteArray(Charsets.US_ASCII)

    private fun readFully(input: InputStream, data: ByteArray, start: Int, end: Int) {
        var offset = start
        while (offset < end) {
            val n = input.read(data, offset, end - offset)
            if (n < 0) throw EOFException("Truncated save state")
            if (n == 0) {
                val b = input.read()
                if (b < 0) throw EOFException("Truncated save state")
                data[offset++] = b.toByte()
            } else offset += n
        }
    }

    private fun isGbax(prefix: ByteArray): Boolean =
        prefix.size >= 12 && magic.indices.all { prefix[it + 4] == magic[it] }

    private fun payloadLength(prefix: ByteArray): Long =
        (0..3).fold(0L) { acc, i -> acc or ((prefix[i].toLong() and 255L) shl (8 * i)) }

    fun validate(state: ByteArray) {
        if (state.isEmpty()) throw IOException("Core returned an empty state")
        if (isGbax(state)) {
            if (state.size != GBAX_CAPACITY || payloadLength(state) !in (164L + 0x61000)..(GBAX_CAPACITY - 4L)) {
                throw IOException("Invalid GBAX state envelope")
            }
        }
    }

    /** A single full-size allocation for GBAX instead of an expanding BAOS plus its copy. */
    fun read(input: InputStream): ByteArray {
        val stream = PushbackInputStream(input, 12)
        val prefix = ByteArray(12)
        var count = 0
        while (count < prefix.size) {
            val b = stream.read()
            if (b < 0) break
            prefix[count++] = b.toByte()
        }
        if (count == prefix.size && isGbax(prefix)) {
            val length = payloadLength(prefix)
            if (length !in (164L + 0x61000)..(GBAX_CAPACITY - 4L)) throw IOException("Invalid GBAX payload length")
            val state = ByteArray(GBAX_CAPACITY)
            prefix.copyInto(state)
            readFully(stream, state, count, state.size)
            if (stream.read() != -1) throw IOException("Unexpected trailing GBAX state data")
            return state
        }
        stream.unread(prefix, 0, count)
        return stream.readBytes().also(::validate)
    }
}

package com.swordfish.lemuroid.lib.storage.local

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.zip.ZipInputStream

/** One GBA ROM per archive, including unknown local-header sizes and nested folders.
 * No extraction of archive-controlled paths. All members are bounded and CRC checked. */
object GbaZipArchive {
    const val MAX_ROM_BYTES = 128L * 1024 * 1024
    private const val MAX_TOTAL_BYTES = 256L * 1024 * 1024
    private const val MAX_ENTRIES = 256

    data class Rom(val name: String, val size: Long, val crc: Long)

    private fun basename(name: String): String = name.substringAfterLast('/').substringAfterLast('\\')

    private fun scan(input: InputStream, requested: String?, output: File?): Rom? {
        var selected: Rom? = null
        var total = 0L
        var entries = 0
        val buffer = ByteArray(64 * 1024)
        ZipInputStream(input.buffered()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (++entries > MAX_ENTRIES) throw IOException("Too many ZIP entries")
                val name = basename(entry.name)
                val candidate = !entry.isDirectory && name.endsWith(".gba", ignoreCase = true) &&
                    !name.startsWith("._") && !entry.name.startsWith("__MACOSX/")
                if (candidate && (entry.name.split('/', '\\').any { it == ".." } ||
                        name.any { it.code < 32 || it == ':' })) throw IOException("Unsafe ROM entry")
                if (candidate && entry.size > MAX_ROM_BYTES) throw IOException("GBA ROM exceeds 128 MiB")
                val header = ByteArray(192)
                var size = 0L
                val dest = if (candidate && output != null && name == requested) output.outputStream().buffered() else null
                try {
                    while (true) {
                        val n = zip.read(buffer)
                        if (n < 0) break
                        if (n == 0) continue
                        if (size < header.size) buffer.copyInto(header, size.toInt(), 0, minOf(n, header.size - size.toInt()))
                        size += n
                        total += n
                        if (total > MAX_TOTAL_BYTES || (candidate && size > MAX_ROM_BYTES)) throw IOException("ZIP expansion limit exceeded")
                        dest?.write(buffer, 0, n)
                    }
                } finally { dest?.close() }
                zip.closeEntry()
                if (candidate) {
                    if (size < 192 || (header[0xB2].toInt() and 255) != 0x96) throw IOException("Invalid GBA ROM header")
                    if (selected != null) throw IOException("ZIP contains multiple GBA ROMs; use one per archive")
                    selected = Rom(name, size, entry.crc)
                }
            }
        }
        return selected
    }

    fun inspect(input: InputStream): Rom? = scan(input, null, null)

    fun extract(input: InputStream, requested: String, destination: File) {
        input.use { source ->
            val name = basename(requested)
            require(name == destination.name && name.isNotEmpty())
            val temp = File.createTempFile(".gba-", ".tmp", destination.parentFile)
            try {
                val found = scan(source, name, temp) ?: throw IOException("No GBA ROM in ZIP")
                if (found.name != name || temp.length() != found.size) throw IOException("ROM entry missing or changed")
                // Keep the previous cached ROM if a new extraction is incomplete.
                if (!temp.renameTo(destination)) throw IOException("Cannot install extracted ROM")
            } finally { temp.delete() }
        }
    }
}

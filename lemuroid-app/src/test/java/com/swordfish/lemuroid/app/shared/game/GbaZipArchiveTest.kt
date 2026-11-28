package com.swordfish.lemuroid.app.shared.game

import com.swordfish.lemuroid.lib.storage.local.GbaZipArchive
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GbaZipArchiveTest {
    private val rom = ByteArray(4096).apply { this[0xB2] = 0x96.toByte() }
    private fun zip(vararg names: String): ByteArray = ByteArrayOutputStream().let { output ->
        ZipOutputStream(output).use { z ->
            names.forEach { name ->
                z.putNextEntry(ZipEntry(name))
                z.write(if (name.endsWith(".gba", true)) rom else ByteArray(10000) { it.toByte() })
                z.closeEntry()
            }
        }
        output.toByteArray()
    }

    @Test fun findsNestedRomAfterReadmeWithUnknownLocalSize() {
        val bytes = zip("README.txt", "more.txt", "docs/a.txt", "docs/b.txt", "games/Unholy.GBA")
        val info = GbaZipArchive.inspect(ByteArrayInputStream(bytes))!!
        assertEquals("Unholy.GBA", info.name)
        assertEquals(rom.size.toLong(), info.size)
        val directory = java.nio.file.Files.createTempDirectory("gbazip").toFile()
        try {
            val destination = java.io.File(directory, info.name)
            GbaZipArchive.extract(ByteArrayInputStream(bytes), info.name, destination)
            assertArrayEquals(rom, destination.readBytes())
        } finally { directory.deleteRecursively() }
    }

    @Test fun noRomIsNotGbaArchive() {
        assertNull(GbaZipArchive.inspect(ByteArrayInputStream(zip("README.txt"))))
    }

    @Test(expected = IOException::class) fun ambiguousRomRejected() {
        GbaZipArchive.inspect(ByteArrayInputStream(zip("one.gba", "two.gba")))
    }

    @Test(expected = IOException::class) fun traversalRejected() {
        GbaZipArchive.inspect(ByteArrayInputStream(zip("../one.gba")))
    }
}

package com.swordfish.lemuroid.app.mobile.feature.main.backups

import android.content.Context
import android.net.Uri
import com.swordfish.lemuroid.lib.library.CoreID
import com.swordfish.lemuroid.lib.library.SystemID
import com.swordfish.lemuroid.lib.library.db.entity.Game
import com.swordfish.lemuroid.lib.storage.DirectoriesManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import java.util.Locale
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Offline, ROM-bound backup. Restore is intentionally migration-only: never
 * overwrite an existing save, never extract arbitrary archive paths.
 */
internal class GbaPortableBackup(private val context: Context) {
    class DestinationNotEmpty : Exception()
    class WrongRom : Exception()

    internal data class Identity(val sha256: String, val crc32: String, val sha1: String, val size: Long, val extended: Boolean = false)
    private data class Target(val file: File, val limit: Long)

    private val directories = DirectoriesManager(context)

    suspend fun export(game: Game, uri: Uri) = withContext(Dispatchers.IO) {
        val identity = identify(game)
        val targets = targets(game, identity)
        val existing = targets.filterValues { it.file.isFile }
        require(existing.isNotEmpty()) { "No save files" }
        val staged = File.createTempFile("gba-backup-", ".zip", context.cacheDir)
        try {
            ZipOutputStream(staged.outputStream().buffered()).use { zip ->
                zip.putNextEntry(ZipEntry(MANIFEST))
                zip.write(("NEBULAGBA-1\n" + identity.sha256 + "\n" + identity.crc32 + "\n").toByteArray(Charsets.UTF_8))
                zip.closeEntry()
                for ((key, target) in existing) {
                    val beforeLength = target.file.length()
                    val beforeTime = target.file.lastModified()
                    require(beforeLength <= target.limit)
                    zip.putNextEntry(ZipEntry(key).apply { time = beforeTime })
                    target.file.inputStream().buffered().use { copyBounded(it, zip, target.limit) }
                    zip.closeEntry()
                    check(target.file.length() == beforeLength && target.file.lastModified() == beforeTime) {
                        "Save changed during backup; close the game first"
                    }
                }
            }
            val output = context.contentResolver.openOutputStream(uri, "wt") ?: error("Cannot open output")
            output.use { out -> staged.inputStream().use { it.copyTo(out) } }
        } finally {
            staged.delete()
        }
    }

    suspend fun restoreToEmpty(game: Game, uri: Uri) = withContext(Dispatchers.IO) {
        val identity = identify(game)
        val targets = targets(game, identity)
        if (targets.values.any { it.file.exists() }) throw DestinationNotEmpty()
        val stage = File(context.cacheDir, "gba-restore-" + java.util.UUID.randomUUID()).apply { check(mkdir()) }
        val staged = linkedMapOf<String, Pair<File, Long>>()
        val installed = mutableListOf<File>()
        try {
            val input = context.contentResolver.openInputStream(uri) ?: error("Cannot open backup")
            ZipInputStream(input.buffered()).use { zip ->
                val first = zip.nextEntry ?: error("Empty backup")
                require(first.name == MANIFEST && !first.isDirectory)
                val manifest = java.io.ByteArrayOutputStream()
                copyBounded(zip, manifest, 512)
                val expected = "NEBULAGBA-1\n" + identity.sha256 + "\n" + identity.crc32 + "\n"
                if (manifest.toString("UTF-8") != expected) throw WrongRom()
                zip.closeEntry()
                while (true) {
                    val entry = zip.nextEntry ?: break
                    val target = targets[entry.name] ?: error("Unknown backup entry")
                    require(!entry.isDirectory && entry.name !in staged)
                    val file = File(stage, staged.size.toString())
                    file.outputStream().buffered().use { copyBounded(zip, it, target.limit) }
                    zip.closeEntry() // CRC verification before installing any file
                    staged[entry.name] = file to entry.time
                }
            }
            require(staged.isNotEmpty())
            // Preserve timestamps for the existing SRAM/autosave coherency logic.
            // An empty destination is checked again after parsing the entire archive.
            if (targets.values.any { it.file.exists() }) throw DestinationNotEmpty()
            for ((key, pair) in staged) {
                val target = targets.getValue(key).file
                check(target.parentFile?.mkdirs() == true || target.parentFile?.isDirectory == true)
                val temp = File.createTempFile(".restore-", ".tmp", target.parentFile)
                try {
                    pair.first.inputStream().use { source ->
                        temp.outputStream().use { out -> source.copyTo(out); out.fd.sync() }
                    }
                    if (pair.second > 0) temp.setLastModified(pair.second)
                    // createNewFile is exclusive; never overwrite a concurrently created save.
                    if (!target.createNewFile()) throw DestinationNotEmpty()
                    installed += target
                    check(temp.renameTo(target))
                } finally {
                    temp.delete()
                }
            }
        } catch (e: Exception) {
            installed.asReversed().forEach { it.delete() }
            throw e
        } finally {
            stage.deleteRecursively()
        }
    }

    private fun targets(game: Game, identity: Identity): Map<String, Target> {
        require(game.systemId == SystemID.GBA.dbname)
        require(game.fileName == File(game.fileName).name && game.fileName !in listOf(".", ".."))
        val name = game.fileName
        val saves = directories.getSavesDirectory()
        val states = File(directories.getStatesDirectory(), CoreID.MGBA.coreName)
        val previews = File(directories.getStatesPreviewDirectory(), CoreID.MGBA.coreName)
        val result = linkedMapOf(
            "battery.srm" to Target(File(saves, name.substringBeforeLast('.') + ".srm"), 2L * MIB),
            "extended.0" to Target(File(saves, "gbax-${identity.crc32}.savx.0"), 128L * MIB),
            "extended.1" to Target(File(saves, "gbax-${identity.crc32}.savx.1"), 128L * MIB),
            "auto.state" to Target(File(states, "$name.state"), 128L * MIB),
            "auto.metadata" to Target(File(states, "$name.state.metadata"), MIB),
            "quick.state" to Target(File(states, "$name.quick"), 128L * MIB),
            "quick.metadata" to Target(File(states, "$name.quick.metadata"), MIB),
        )
        for (slot in 1..4) {
            result["slot$slot.state"] = Target(File(states, "$name.slot$slot"), 128L * MIB)
            result["slot$slot.metadata"] = Target(File(states, "$name.slot$slot.metadata"), MIB)
            result["slot$slot.jpg"] = Target(File(previews, "$name.slot$slot.jpg"), 8L * MIB)
        }
        return result
    }

    internal fun identify(game: Game): Identity {
        require(game.systemId == SystemID.GBA.dbname)
        val uri = Uri.parse(game.fileUri)
        val source = context.contentResolver.openInputStream(uri) ?: error("ROM unavailable")
        BufferedInputStream(source).use { input ->
            input.mark(4)
            val signature = ByteArray(4)
            val read = input.read(signature)
            input.reset()
            val zipped = read == 4 && signature[0] == 0x50.toByte() && signature[1] == 0x4b.toByte()
            if (!zipped) return fingerprint(input)
            ZipInputStream(input).use { zip ->
                var result: Identity? = null
                while (true) {
                    val entry = zip.nextEntry ?: break
                    if (!entry.isDirectory && entry.name.substringAfterLast('/') == game.fileName) {
                        check(result == null) { "Ambiguous ROM archive" }
                        result = fingerprint(zip)
                    }
                    zip.closeEntry()
                }
                return result ?: error("ROM missing from archive")
            }
        }
    }

    private fun fingerprint(input: InputStream): Identity {
        val sha = MessageDigest.getInstance("SHA-256")
        val sha1 = MessageDigest.getInstance("SHA-1")
        val crc = CRC32()
        val buffer = ByteArray(65536)
        var total = 0L
        val header = ByteArray(192)
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            if (total < header.size) buffer.copyInto(header, total.toInt(), 0, minOf(n, header.size - total.toInt()))
            total += n
            require(total <= 128L * MIB)
            sha.update(buffer, 0, n)
            sha1.update(buffer, 0, n)
            crc.update(buffer, 0, n)
        }
        require(total >= 192)
        return Identity(
            sha.digest().joinToString("") { "%02x".format(Locale.ROOT, it.toInt() and 255) },
            "%08x".format(Locale.ROOT, crc.value),
            sha1.digest().joinToString("") { "%02x".format(Locale.ROOT, it.toInt() and 255) },
            total,
            (header[0xB2].toInt() and 0xff) == 0x96 &&
                String(header, 0xA0, 16, Charsets.US_ASCII) == "GBAX RAM64  GBAX",
        )
    }

    private fun copyBounded(input: InputStream, output: java.io.OutputStream, limit: Long) {
        val buffer = ByteArray(65536)
        var total = 0L
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            total += n
            require(total <= limit) { "Backup entry exceeds its size limit" }
            output.write(buffer, 0, n)
        }
    }

    companion object {
        private const val MIB = 1024L * 1024L
        private const val MANIFEST = "manifest.txt"
    }
}

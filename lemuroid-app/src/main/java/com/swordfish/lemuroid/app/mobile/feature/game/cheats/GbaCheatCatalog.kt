package com.swordfish.lemuroid.app.mobile.feature.game.cheats

import com.swordfish.lemuroid.app.mobile.feature.main.backups.GbaPortableBackup
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

internal data class GbaCheat(val name: String, val code: String, val active: Boolean = false)

internal object GbaCheatCatalog {
    private const val RAW = "https://raw.githubusercontent.com/libretro/libretro-database/master/"
    private const val FOLDER = "Nintendo - Game Boy Advance"
    private const val INDEX = "https://api.github.com/repos/libretro/libretro-database/contents/cht/Nintendo%20-%20Game%20Boy%20Advance"
    private val hex = Regex("[0-9A-F]+")
    private val suffixes = setOf("", " (Code Breaker)", " (CodeBreaker)", " (GameShark)", " (Action Replay)", " (Game Shark)")

    // Accept explicit 8+4/8 word pairs or compact 12/16-digit lines.
    fun normalize(raw: String): String? {
        if (raw.length > 8192) return null
        val words = raw.uppercase(Locale.ROOT).trim().split(Regex("[+\\s]+")).filter { it.isNotBlank() }
        val pairs = mutableListOf<String>()
        var i = 0
        while (i < words.size) {
            val a = words[i++]
            if (!hex.matches(a)) return null
            if (a.length == 12 || a.length == 16) {
                pairs += a.take(8) + "+" + a.drop(8)
            } else if (a.length == 8 && i < words.size) {
                val value = words[i++]
                if (value.length !in listOf(4, 8) || !hex.matches(value)) return null
                pairs += "$a+$value"
            } else return null
        }
        return pairs.takeIf { it.isNotEmpty() && it.size <= 128 }?.joinToString("+")
    }

    fun findExactTitle(dat: String, identity: GbaPortableBackup.Identity): String? {
        // No-Intro DAT keeps every ROM record on its own line. Match all three
        // available identity fields, not filename, game code or region alone.
        val candidates = dat.lineSequence().mapNotNull { line ->
            val record = Regex("""^\s*rom\s*\(\s*name\s+"([^"]+)"\s+size\s+(\d+)\s+crc\s+([0-9A-Fa-f]{8})\s+md5\s+[0-9A-Fa-f]+\s+sha1\s+([0-9A-Fa-f]{40})""").find(line)
                ?: return@mapNotNull null
            val (name, size, crc, sha1) = record.destructured
            if (size.toLongOrNull() == identity.size && crc.equals(identity.crc32, true) && sha1.equals(identity.sha1, true)) {
                name.substringBeforeLast('.')
            } else null
        }.distinct().take(2).toList()
        return candidates.singleOrNull()
    }

    fun parseCht(text: String): List<GbaCheat> {
        val fields = mutableMapOf<Int, MutableMap<String, String>>()
        val pattern = Regex("""^cheat(\d+)_(desc|code|handler)\s*=\s*(.*)$""")
        for (line in text.lineSequence()) {
            val m = pattern.matchEntire(line.trim()) ?: continue
            val index = m.groupValues[1].toIntOrNull() ?: continue
            if (index !in 0..999) continue
            fields.getOrPut(index) { mutableMapOf() }[m.groupValues[2]] =
                m.groupValues[3].trim().removeSurrounding("\"")
        }
        return fields.toSortedMap().values.mapNotNull { f ->
            if (f["handler"] != null && f["handler"] != "0") return@mapNotNull null
            val code = normalize(f["code"].orEmpty()) ?: return@mapNotNull null
            val name = f["desc"].orEmpty().trim().take(120).ifBlank { "Cheat" }
            GbaCheat(name, code)
        }.distinctBy { it.code }.take(200)
    }

    fun lookup(identity: GbaPortableBackup.Identity): List<GbaCheat> {
        val dat = download(RAW + "metadat/no-intro/" + encode(FOLDER + ".dat"), 4 * 1024 * 1024)
        val title = findExactTitle(dat, identity) ?: return emptyList()
        val files = JSONArray(download(INDEX, 2 * 1024 * 1024))
        val names = (0 until files.length()).mapNotNull { files.optJSONObject(it)?.optString("name") }
            .filter { n -> n.endsWith(".cht") && n.substringBeforeLast('.').removePrefix(title) in suffixes &&
                n.startsWith(title) }.take(6)
        return names.flatMap { name ->
            parseCht(download(RAW + "cht/" + encode(FOLDER) + "/" + encode(name), 512 * 1024))
        }.distinctBy { it.code }.take(200)
    }

    private fun encode(s: String): String = URLEncoder.encode(s, "UTF-8").replace("+", "%20")

    private fun download(url: String, limit: Int): String {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.connectTimeout = 10000
        connection.readTimeout = 15000
        connection.instanceFollowRedirects = false
        connection.setRequestProperty("User-Agent", "NebulaGBA-cheat-manager")
        try {
            check(connection.responseCode == 200) { "Catalog unavailable: ${connection.responseCode}" }
            val bytes = java.io.ByteArrayOutputStream()
            connection.inputStream.use { input ->
                val buffer = ByteArray(8192)
                var total = 0
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    total += n
                    require(total <= limit)
                    bytes.write(buffer, 0, n)
                }
            }
            return bytes.toString("UTF-8")
        } finally {
            connection.disconnect()
        }
    }
}

package com.swordfish.lemuroid.app.mobile.feature.game.cheats

import android.content.Context
import android.content.SharedPreferences
import com.swordfish.lemuroid.app.mobile.feature.main.backups.GbaPortableBackup
import com.swordfish.lemuroid.lib.library.db.entity.Game
import com.swordfish.libretrodroid.GLRetroView
import com.swordfish.libretrodroid.LibretroDroid
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

internal class GbaCheatManager(
    private val context: Context,
    private val game: Game,
    private val preferences: SharedPreferences,
    private val view: () -> GLRetroView?,
    private val onChanged: () -> Unit,
) {
    private var identity: GbaPortableBackup.Identity? = null
    private var loaded = false
    private var current = emptyList<GbaCheat>()

    suspend fun load(): List<GbaCheat> {
        if (loaded) return current
        val id = withContext(Dispatchers.IO) { GbaPortableBackup(context).identify(game) }
        identity = id
        val raw = preferences.getString("gba_cheats_${id.sha256}", "[]") ?: "[]"
        current = runCatching {
            val array = JSONArray(raw)
            (0 until minOf(array.length(), 200)).mapNotNull {
                val obj = array.getJSONObject(it)
                val code = GbaCheatCatalog.normalize(obj.getString("code")) ?: return@mapNotNull null
                GbaCheat(obj.getString("name").take(120), code)
            }.distinctBy { it.code }
        }.getOrDefault(emptyList())
        loaded = true
        return current
    }

    suspend fun search(): List<GbaCheat> {
        load()
        val id = checkNotNull(identity)
        return withContext(Dispatchers.IO) { GbaCheatCatalog.lookup(id) }
    }

    fun update(entries: List<GbaCheat>): List<GbaCheat> {
        val id = checkNotNull(identity)
        val normalized = entries.mapNotNull { entry ->
            val code = GbaCheatCatalog.normalize(entry.code) ?: return@mapNotNull null
            entry.copy(name = entry.name.trim().take(120).ifBlank { "Cheat" }, code = code)
        }.distinctBy { it.code }.take(200)
        val target = checkNotNull(view())
        val active = normalized.filter { it.active }
        // This mGBA revision ignores both index and enabled. Rebuild the entire
        // native list in one GL-thread event, sending enabled codes only.
        onChanged()
        target.queueEvent {
            LibretroDroid.resetCheat()
            active.forEachIndexed { index, entry -> LibretroDroid.setCheat(index, true, entry.code) }
        }
        current = normalized
        val array = JSONArray()
        normalized.forEach { array.put(JSONObject().put("name", it.name).put("code", it.code)) }
        preferences.edit().putString("gba_cheats_${id.sha256}", array.toString()).apply()
        // Active flags intentionally aren't persisted across ROM launches.
        return current
    }
}

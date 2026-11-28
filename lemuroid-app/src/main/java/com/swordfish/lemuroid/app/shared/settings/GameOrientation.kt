package com.swordfish.lemuroid.app.shared.settings

import android.app.Activity
import android.content.pm.ActivityInfo
import com.swordfish.lemuroid.lib.library.db.entity.Game
import com.swordfish.lemuroid.lib.preferences.SharedPreferencesHelper
import java.security.MessageDigest

object GameOrientation {
    const val GLOBAL_KEY = "game_orientation_default_v1"
    val globalChoices = listOf("auto", "portrait", "landscape")
    val romChoices = listOf("inherit") + globalChoices

    fun romKey(fileUri: String): String {
        val hash = MessageDigest.getInstance("SHA-256").digest(fileUri.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it.toInt() and 0xff) }
        return "game_orientation_rom_v1_$hash"
    }

    fun resolve(
        global: String?,
        rom: String?,
    ): String {
        return when {
            rom in globalChoices -> rom!!
            global in globalChoices -> global!!
            else -> "auto"
        }
    }

    fun applyTo(
        activity: Activity,
        game: Game,
    ) {
        val preferences = SharedPreferencesHelper.getSharedPreferences(activity.applicationContext)
        val mode = resolve(
            preferences.getString(GLOBAL_KEY, "auto"),
            preferences.getString(romKey(game.fileUri), "inherit"),
        )
        val requested =
            when (mode) {
                "portrait" -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
                "landscape" -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                else -> ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR
            }
        if (activity.requestedOrientation != requested) {
            activity.requestedOrientation = requested
        }
    }
}

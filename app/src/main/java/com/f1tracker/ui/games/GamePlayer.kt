package com.f1tracker.ui.games

import android.content.Context
import java.util.UUID

/**
 * The player's identity on the leaderboards, shared by every game: a random id made once per
 * install, and the name the player chose. It lives in Hotlap's preferences, where it was first
 * stored, so Hotlap players keep their name and entries.
 */
object GamePlayer {

    data class Profile(val uid: String, val name: String) {
        val hasName: Boolean get() = name.isNotBlank()
    }

    fun profile(context: Context): Profile {
        val prefs = prefs(context)
        val uid = prefs.getString(KEY_UID, null) ?: UUID.randomUUID().toString().also {
            prefs.edit().putString(KEY_UID, it).apply()
        }
        return Profile(uid = uid, name = prefs.getString(KEY_NAME, "").orEmpty())
    }

    /** Saves [name], trimmed to the length the leaderboards accept. Returns the saved profile. */
    fun setName(context: Context, name: String): Profile {
        prefs(context).edit().putString(KEY_NAME, cleanName(name)).apply()
        return profile(context)
    }

    /** A name as the leaderboards accept it: single spaces, at most [MAX_NAME_LENGTH] characters. */
    fun cleanName(name: String): String = name.trim().replace(Regex("\\s+"), " ").take(MAX_NAME_LENGTH)

    const val MAX_NAME_LENGTH = 16

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private const val PREFS = "hotlap_game"
    private const val KEY_UID = "player_uuid"
    private const val KEY_NAME = "player_name"
}

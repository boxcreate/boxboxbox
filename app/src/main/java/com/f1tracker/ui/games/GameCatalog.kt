package com.f1tracker.ui.games

import androidx.annotation.DrawableRes
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import com.f1tracker.R

/**
 * The games in the app. [key] names the game in intents and in the database; [artwork] is the
 * square cover art, cropped to fill a card photo around [artAlignment].
 */
enum class Game(
    val key: String,
    val title: String,
    val tagline: String,
    @DrawableRes val artwork: Int,
    val artAlignment: Alignment,
) {
    Hotlap("hotlap", "Hotlap", "Set your fastest lap", R.drawable.game_hotlap, BiasAlignment(-0.1f, 0.15f)),
    PitStop("pitstop", "Pit stop", "Four tyres, under two seconds", R.drawable.game_pitstop, BiasAlignment(0.2f, 0f)),
    Strategy("strategy", "Strategy", "Call the shots in today's race", R.drawable.game_strategy, BiasAlignment(0f, -0.1f));

    companion object {
        fun fromKey(key: String?): Game? = entries.firstOrNull { it.key == key }
    }
}

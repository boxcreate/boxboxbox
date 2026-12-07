package com.f1tracker.ui.games

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import com.f1tracker.R
import com.f1tracker.ui.design.BoxColors
import com.f1tracker.ui.design.BoxTheme
import com.f1tracker.ui.games.pitstop.PitStopGame
import com.f1tracker.ui.games.strategy.StrategyGame
import com.f1tracker.ui.screens.games.HotlapGame

/**
 * Plays one game full screen. Home, the Feed and the Games page all open games here, so a game
 * looks and behaves the same wherever it is started; back or the game's own exit returns to where
 * the player came from.
 */
class GamesActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(BoxColors().ground.toArgb()),
            navigationBarStyle = SystemBarStyle.dark(BoxColors().ground.toArgb()),
        )
        super.onCreate(savedInstanceState)
        val game = Game.fromKey(intent.getStringExtra(EXTRA_GAME)) ?: run {
            finish()
            return
        }
        setContent {
            BoxTheme {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(BoxTheme.colors.ground)
                        .systemBarsPadding(),
                ) {
                    when (game) {
                        Game.Hotlap -> {
                            val michroma = remember { FontFamily(Font(R.font.michroma, FontWeight.Normal)) }
                            val brigends = remember { FontFamily(Font(R.font.brigends_expanded, FontWeight.Normal)) }
                            HotlapGame(michromaFont = michroma, brigendsFont = brigends, onBack = ::finish)
                        }
                        Game.PitStop -> PitStopGame(onExit = ::finish)
                        Game.Strategy -> StrategyGame(onExit = ::finish)
                    }
                }
            }
        }
    }

    companion object {
        const val EXTRA_GAME = "game"
    }
}

/** Opens [game] full screen. */
fun Context.openGame(game: Game) {
    startActivity(Intent(this, GamesActivity::class.java).putExtra(GamesActivity.EXTRA_GAME, game.key))
}

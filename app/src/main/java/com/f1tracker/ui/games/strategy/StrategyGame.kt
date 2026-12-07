package com.f1tracker.ui.games.strategy

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.f1tracker.ui.games.GameLeaderboard
import com.f1tracker.ui.games.GamePlayer
import com.f1tracker.ui.games.LeaderboardState
import com.f1tracker.ui.games.PlayerNameDialog
import com.f1tracker.ui.games.rememberLeaderboard
import java.time.LocalDate
import java.time.ZoneOffset

/*
 * Strategy: today's race, with the player as race engineer. Everyone gets the same race on the same
 * UTC day, so today's board is a fair fight: the fastest total race time leads.
 */

private enum class Stage { Briefing, Race, Result }

/** The Strategy game, full screen. [onExit] leaves the game. */
@Composable
fun StrategyGame(onExit: () -> Unit) {
    val context = LocalContext.current
    val day = remember { LocalDate.now(ZoneOffset.UTC) }
    val setup = remember(day) { RaceSetup.forDay(day) }
    val leaderboard = remember(day) { GameLeaderboard.strategyDay(day) }
    val board by rememberLeaderboard(leaderboard, limit = BoardLimit)
    var player by remember { mutableStateOf(GamePlayer.profile(context)) }

    var stage by remember { mutableStateOf(Stage.Briefing) }
    var start by remember { mutableStateOf(Compound.Medium) }
    var session by remember { mutableStateOf<RaceSession?>(null) }
    var result by remember { mutableStateOf<RaceResult?>(null) }
    var submit by remember { mutableStateOf<SubmitState>(SubmitState.Saving) }
    var showBoard by remember { mutableStateOf(false) }
    val prefs = remember { context.applicationContext.getSharedPreferences(Prefs, android.content.Context.MODE_PRIVATE) }
    var guideSeen by remember { mutableStateOf(prefs.getBoolean(GuideSeenKey, false)) }
    var askName by remember { mutableStateOf(false) }

    fun send(race: RaceResult, profile: GamePlayer.Profile) {
        if (!profile.hasName) {
            submit = SubmitState.NeedsName
            return
        }
        submit = SubmitState.Saving
        leaderboard.submit(profile, race.scoreMillis, mapOf("position" to race.player.position.toLong())) { stored ->
            // Not stored: either today's best already beats this race, or the save failed.
            val best = (board as? LeaderboardState.Ready)?.entries?.firstOrNull { it.uid == profile.uid }?.score
            submit = when {
                stored -> SubmitState.Saved(newBest = true)
                best != null && best <= race.scoreMillis -> SubmitState.Saved(newBest = false)
                else -> SubmitState.Failed
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
        AnimatedContent(
            targetState = if (showBoard) null else stage,
            transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(160)) },
            label = "strategyStage",
        ) { shown ->
            when (shown) {
                null -> LeaderboardScreen(
                    setup = setup,
                    board = board,
                    player = player,
                    onChangeName = { askName = true },
                    onBack = { showBoard = false },
                )
                Stage.Briefing -> BriefingScreen(
                    setup = setup,
                    start = start,
                    onStartTyre = { start = it },
                    board = board,
                    player = player,
                    onStart = {
                        session = RaceSession(setup, start)
                        stage = Stage.Race
                    },
                    onClose = onExit,
                    onLeaderboard = { showBoard = true },
                    onShowGuide = {
                        guideSeen = false
                        prefs.edit().putBoolean(GuideSeenKey, false).apply()
                        session = RaceSession(setup, start)
                        stage = Stage.Race
                    },
                )
                Stage.Race -> session?.let { running ->
                    RaceScreen(
                        session = running,
                        showGuide = !guideSeen,
                        onGuideDone = {
                            guideSeen = true
                            prefs.edit().putBoolean(GuideSeenKey, true).apply()
                        },
                        onLeave = {
                            session = null
                            stage = Stage.Briefing
                        },
                        onFinished = {
                            val finished = running.result()
                            result = finished
                            stage = Stage.Result
                            if (player.hasName) send(finished, player) else {
                                submit = SubmitState.NeedsName
                                askName = true
                            }
                        },
                    )
                }
                Stage.Result -> result?.let { finished ->
                    ResultScreen(
                        result = finished,
                        submit = submit,
                        board = board,
                        player = player,
                        onAddName = { askName = true },
                        onAgain = {
                            session = null
                            result = null
                            stage = Stage.Briefing
                        },
                        onLeaderboard = { showBoard = true },
                        onClose = onExit,
                    )
                }
            }
        }
    }

    BackHandler(enabled = showBoard) { showBoard = false }
    BackHandler(enabled = !showBoard && stage != Stage.Race) { onExit() }

    if (askName) {
        PlayerNameDialog(
            initial = player.name,
            onSave = { name ->
                player = GamePlayer.setName(context, name)
                leaderboard.rename(player)
                askName = false
                val finished = result
                if (stage == Stage.Result && finished != null && submit == SubmitState.NeedsName) send(finished, player)
            },
            onDismiss = { askName = false },
        )
    }
}

/** Entries loaded from today's board: enough to place the player well outside the top 50. */
private const val BoardLimit = 1000

/** The game's own preferences, and whether the first-race guide has been seen. */
private const val Prefs = "strategy_game"
private const val GuideSeenKey = "guide_seen"

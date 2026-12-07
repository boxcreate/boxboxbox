package com.f1tracker.ui.games.pitstop

import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.f1tracker.ui.design.BoxMotion
import com.f1tracker.ui.games.GameLeaderboard
import com.f1tracker.ui.games.GamePlayer
import com.f1tracker.ui.games.PlayerNameDialog
import com.f1tracker.ui.games.rememberLeaderboard
import kotlin.random.Random

/** The screens of the game. */
private sealed interface PitScreen {
    object Intro : PitScreen
    data class Playing(val run: Int) : PitScreen
    object Result : PitScreen
    data class Board(val from: PitScreen) : PitScreen
}

/** Leaderboard entries read, enough to know the player's rank well below the top rows shown. */
private const val BOARD_DEPTH = 200

/**
 * Pit stop: the player is the whole crew. Call the car onto its marks, time the four wheel guns off
 * and on, and release the car on the green light; the stationary time is the score.
 */
@Composable
fun PitStopGame(onExit: () -> Unit) {
    val context = LocalContext.current
    val store = remember { PitStopStore(context) }
    val teams = remember { loadPitStopTeams(context) }
    val leaderboard = GameLeaderboard.PitStop
    var profile by remember { mutableStateOf(GamePlayer.profile(context)) }
    val boardState by rememberLeaderboard(leaderboard, limit = BOARD_DEPTH)
    val board = BoardView(boardState, profile.uid)
    var localBest by remember { mutableStateOf(store.bestMs) }
    val best = listOfNotNull(localBest, board.mine?.score).minOrNull()

    var screen by remember { mutableStateOf<PitScreen>(PitScreen.Intro) }
    var runCount by remember { mutableIntStateOf(0) }
    var setup by remember { mutableStateOf<PitStopSetup?>(null) }
    var practice by remember { mutableStateOf(false) }
    var practised by remember { mutableStateOf(store.practised) }
    var finished by remember { mutableStateOf<FinishedStop?>(null) }
    var nameDialog by remember { mutableStateOf(false) }

    fun startRun(guided: Boolean) {
        val random = Random(System.nanoTime())
        val next = if (guided) PitStopRules.practiceSetup(random, teams.size) else PitStopRules.newSetup(random, teams.size)
        practice = guided
        setup = next
        runCount++
        screen = PitScreen.Playing(runCount)
    }

    fun submitBest() {
        val ms = store.bestMs ?: return
        if (!profile.hasName) return
        leaderboard.submit(profile, PitStopRules.score(ms), mapOf("perfects" to store.bestPerfects.toLong()))
    }

    fun finish(result: PitStopResult, team: TeamLook) {
        if (practice) {
            store.practised = true
            practised = true
            finished = FinishedStop(result, team, best, personalBest = false, practice = true)
            screen = PitScreen.Result
            return
        }
        val previous = best
        val personalBest = previous == null || result.totalMs < previous
        store.record(result.totalMs, result.perfects)
        localBest = store.bestMs
        finished = FinishedStop(result, team, previous, personalBest)
        screen = PitScreen.Result
        if (profile.hasName) {
            leaderboard.submit(profile, result.score, mapOf("perfects" to result.perfects.toLong()))
        } else if (!store.askedName) {
            store.askedName = true
            nameDialog = true
        }
    }

    BackHandler {
        when (val current = screen) {
            is PitScreen.Playing -> screen = PitScreen.Intro
            is PitScreen.Board -> screen = current.from
            else -> onExit()
        }
    }

    Box(Modifier.fillMaxSize()) {
        Crossfade(targetState = screen, animationSpec = tween(220, easing = BoxMotion.Emphasized), label = "pit stop screen") { shown ->
            when (shown) {
                PitScreen.Intro -> PitStopIntro(
                    best = best,
                    board = board,
                    playerName = profile.name,
                    practised = practised,
                    onPlay = { startRun(guided = !practised) },
                    onPractice = { startRun(guided = true) },
                    onLeaderboard = { screen = PitScreen.Board(PitScreen.Intro) },
                    onChangeName = { nameDialog = true },
                    onClose = onExit,
                )
                is PitScreen.Playing -> {
                    val runSetup = setup
                    if (runSetup != null) {
                        val team = teams[runSetup.teamIndex.coerceIn(0, teams.lastIndex)]
                        PitStopPlay(
                            setup = runSetup,
                            team = team,
                            best = best,
                            practice = practice,
                            onFinished = { finish(it, team) },
                            onAbandon = { screen = PitScreen.Intro },
                            onClose = onExit,
                        )
                    }
                }
                PitScreen.Result -> finished?.let { stop ->
                    PitStopResultScreen(
                        stop = stop,
                        board = board,
                        hasName = profile.hasName,
                        onAgain = { startRun(guided = false) },
                        onLeaderboard = { screen = PitScreen.Board(PitScreen.Result) },
                        onPractice = { startRun(guided = true) },
                        onAddName = { nameDialog = true },
                        onClose = onExit,
                    )
                }
                is PitScreen.Board -> PitStopLeaderboardScreen(
                    board = board,
                    playerName = profile.name,
                    onChangeName = { nameDialog = true },
                    onBack = { screen = shown.from },
                )
            }
        }
    }

    if (nameDialog) {
        PlayerNameDialog(
            initial = profile.name,
            onSave = { name ->
                val hadName = profile.hasName
                profile = GamePlayer.setName(context, name)
                nameDialog = false
                if (hadName) leaderboard.rename(profile)
                submitBest()
            },
            onDismiss = { nameDialog = false },
        )
    }
}

package com.f1tracker.ui.redesign.today

import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import com.f1tracker.data.multiviewer.CircuitGeometry
import com.f1tracker.ui.redesign.common.AudioClipPlayer
import com.f1tracker.ui.redesign.round.LoadState
import com.f1tracker.ui.redesign.round.SessionKind
import com.f1tracker.ui.redesign.standings.StandingsTab
import java.time.Instant

/**
 * Race status shown next to the live top three: the track status, whether overtake mode is on
 * and the fastest lap so far.
 */
data class LiveExtras(
    /** "Track clear", "Yellow flag", "Safety car", "Red flag" and so on. */
    val trackStatus: String,
    /** True while the track status is green. */
    val trackClear: Boolean,
    val overtakeEnabled: Boolean,
    val fastestLapCode: String?,
    val fastestLapTime: String?,
)

/**
 * Everything the Home screen shows, in one place, so that every design of Home draws the same
 * content: the real data, or a recorded moment of a weekend in the design lab.
 *
 * [now] and [liveTop] are state so that only the parts showing time or the live order recompose.
 */
@Stable
internal class HomeContent(
    val mode: TodayMode,
    val now: State<Instant>,
    /** [now] rounded down to 30 seconds, for blocks that only change when a session starts or ends. */
    val coarseNow: State<Instant>,
    val geometry: LoadState<CircuitGeometry>,
    val forecast: Map<SessionKind, SessionForecast>,
    /** The live top three of the session under way on the race card; null when none is live. */
    val liveTop: State<LiveTop?>,
    /** Track status, overtake mode and fastest lap of the live session; null when unknown. */
    val liveExtras: LiveExtras?,
    /** The order at the flag of the race that just finished; null otherwise. */
    val finishedTop: LiveTop?,
    /** Top three of each finished session of the weekend. */
    val weekendTops: Map<SessionKind, LoadState<SessionTop>>,
    val championship: LoadState<ChampionshipView>,
    val latest: LoadState<List<BentoBlock>>,
    val lastRace: LoadState<LastRaceSummary>,
    val radio: LoadState<FeaturedRadio>,
    val fantasy: LoadState<List<FantasyPick>>,
    /** Champions and the next season; only for [TodayMode.OffSeason]. */
    val finale: LoadState<FinaleSummary>,
)

/** What Home can open or do. */
@Stable
internal class HomeActions(
    val onOpenRound: (season: String, round: String) -> Unit,
    val onOpenCircuit: (season: String, round: String) -> Unit,
    val onOpenLive: () -> Unit,
    val onOpenStandings: (StandingsTab) -> Unit,
    /** Opens a round's race story. */
    val onOpenStory: (season: String, round: String) -> Unit,
    val onOpenFeed: () -> Unit,
    val onOpenArticle: (String?) -> Unit,
    val onOpenVideo: (String) -> Unit,
    val onOpenReel: (String) -> Unit,
    val onRetryLatest: () -> Unit,
    /** Reloads the whole screen. */
    val onRetry: () -> Unit,
    /** Plays the featured team radio clip. */
    val audio: AudioClipPlayer,
)

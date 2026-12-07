package com.f1tracker.ui.redesign.live

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import com.f1tracker.data.live.ConnectionStatus
import com.f1tracker.data.live.LiveTimingSource
import com.f1tracker.data.live.TimingColor
import com.f1tracker.data.live.TrackStatus
import com.f1tracker.ui.design.components.RaceControlKind
import com.f1tracker.ui.design.components.SegmentStatus
import com.f1tracker.ui.design.components.TyreCompound

/** What the Live screen shows as a whole. */
enum class LivePhase {
    /** No session data has arrived yet and a connection attempt is in progress. */
    Connecting,

    /** A session is running (including red-flag suspensions and breaks between qualifying parts). */
    Live,

    /** The feed holds the final classification of a session that has ended. */
    Finished,

    /** No session data is available. */
    Idle,
}

/** Complete UI state of the Live screen, derived from the live timing state off the main thread. */
@Immutable
data class LiveUiState(
    val phase: LivePhase = LivePhase.Connecting,
    val connection: ConnectionStatus = ConnectionStatus.DISCONNECTED,
    val source: LiveTimingSource = LiveTimingSource.OFFICIAL,
    val strip: SessionStripUi? = null,
    val tower: TimingTowerUi = TimingTowerUi(),
    val messages: MessagesUi = MessagesUi(),
    val strategy: StrategyUi = StrategyUi(),
)

/** Session strip above the tabs. */
@Immutable
data class SessionStripUi(
    /** Short meeting name, for example "Abu Dhabi GP". */
    val meetingName: String,
    val sessionName: String,
    /** True while cars may be running or the session is suspended; drives the LIVE badge. */
    val isRunning: Boolean,
    val raceLike: Boolean,
    val currentLap: Int?,
    val totalLaps: Int?,
    /** "Q2" or "SQ2" for knockout sessions. */
    val qualifyingPart: String?,
    /** Scheduled duration of a practice session, used for the progress bar. */
    val sessionDurationMs: Long?,
    val trackStatus: TrackStatus,
    val trackTemperature: String?,
    val airTemperature: String?,
    /** Null when the feed has no weather data. */
    val raining: Boolean?,
    /** Code of the driver holding the fastest lap, with [fastestLapTime]. */
    val fastestLapCode: String? = null,
    val fastestLapTime: String? = null,
    /** Overtake mode as last set by race control; null before any message about it. */
    val overtakeEnabled: Boolean? = null,
    /** Full meeting name, for example "Abu Dhabi Grand Prix". */
    val meetingFullName: String = meetingName,
    /** Host country as the feed names it, for the flag. */
    val country: String? = null,
)

/** How the main figure of the timing tower is chosen. */
enum class TowerMode {
    /** Race or sprint: interval to the car ahead or gap to the leader. */
    Race,

    /** Qualifying or practice: gap to the fastest lap, best lap for the leader. */
    Timed,
}

/** Timing tower rows with the columns that have data. */
@Immutable
data class TimingTowerUi(
    val mode: TowerMode = TowerMode.Race,
    val rows: List<TowerRow> = emptyList(),
    /** Race: groups of cars within a second of each other. */
    val battles: List<BattleUi> = emptyList(),
    /** Race: passes on track seen by the app, newest first. */
    val passes: List<PassUi> = emptyList(),
    /** Race: true when the feed sends at-the-line timing (TimingDataF1). */
    val hasSegments: Boolean = false,
    val hasTyres: Boolean = false,
    val hasLastLaps: Boolean = false,
    /** True for qualifying and sprint qualifying, where the fastest lap of the session is pole. */
    val qualifying: Boolean = false,
)

/** One line of the timing tower. */
@Immutable
data class TowerRow(
    val racingNumber: String,
    val code: String,
    val fullName: String,
    val lastName: String,
    val teamName: String?,
    /** [Color.Unspecified] when the feed and local data have no team colour. */
    val teamColor: Color,
    val headshotUrl: String?,
    /** Position as text, or a dash when the feed hides it. */
    val position: String,
    /** Places gained (positive) or lost (negative) against the grid; 0 when unknown. */
    val positionChange: Int,
    val subline: String,
    val sublineAlert: Boolean,
    val segments: List<SegmentStatus>,
    val segmentGroups: List<Int>,
    /** Race: interval to the car ahead. Timed: gap to the fastest lap, or the best lap for P1. */
    val primary: String?,
    /** Race only: gap to the leader. */
    val gapToLeader: String?,
    val lastLap: String?,
    val lastLapColor: TimingColor,
    val tyre: TyreCompound?,
    val tyreAge: Int?,
    val inPit: Boolean,
    val retired: Boolean,
    val dimmed: Boolean,
    /** True when the qualifying knockout line is drawn below this row. */
    val knockoutLineBelow: Boolean,
    /** Personal best lap time, or null when none is set. */
    val bestLap: String? = null,
    /** True when this driver holds the fastest lap of the session. */
    val fastestLap: Boolean = false,
    /** Race: within one second of the car ahead, the range that earns overtake mode. */
    val inOvertakeRange: Boolean = false,
    /** Race: closing on the car ahead, as flagged by the feed. */
    val catching: Boolean = false,
    /** Race: pit stops made so far, or null when unknown. */
    val pitStops: Int? = null,
    /** Time penalties given by the stewards, such as "+5s", or null. */
    val penalty: String? = null,
    /** True while the stewards investigate an incident involving this car. */
    val underInvestigation: Boolean = false,
    /** Lap times deleted for track limits so far. */
    val trackLimitStrikes: Int = 0,
    /** True once the car has been shown the black and white flag. */
    val blackAndWhiteFlag: Boolean = false,
    /** Small white team logo, or null to fall back to the team colour bar. */
    val teamLogoUrl: String? = null,
    /** 1 just gained a place, -1 just lost one, 0 otherwise; drives a short flash on the row. */
    val placeChange: Int = 0,
    /** Race: position and gaps as set at the finish line (TimingDataF1), for the "At the line" order. */
)

/** Cars running within a second of each other, from the front of the group to the back. */
@Immutable
data class BattleUi(
    val key: String,
    val fromPosition: Int,
    val toPosition: Int,
    val cars: List<BattleCar>,
    /** Interval from each car to the one ahead in the group, for cars after the first. */
    val gaps: List<String>,
    /** True when a car in the group is closing on the one ahead. */
    val closing: Boolean,
)

/** One car of a [BattleUi]. */
@Immutable
data class BattleCar(val racingNumber: String, val code: String, val teamColor: Color, val teamLogoUrl: String?)

/** A pass on track seen by the app. */
@Immutable
data class PassUi(
    val key: String,
    val lap: Int?,
    val timeLabel: String?,
    val car: BattleCar,
    val passed: BattleCar?,
    val position: Int?,
)

/** Race control, team radio, pit lane and commentary content of the Messages tab. */
@Immutable
data class MessagesUi(
    val raceControl: List<RaceControlItem> = emptyList(),
    val radio: List<RadioItem> = emptyList(),
    val pitLane: List<PitLaneItem> = emptyList(),
    val commentaryUrl: String? = null,
)

/** A race control message, or a run of consecutive blue flags condensed into one item. */
@Immutable
data class RaceControlItem(
    val key: String,
    /** "L33" in lap-based sessions. */
    val lapLabel: String?,
    /** Local time of day, used when the message has no lap. */
    val timeLabel: String?,
    val kind: RaceControlKind,
    val title: String,
    val detail: String?,
    /** Lap the message belongs to; the Messages page groups messages by it. */
    val lap: Int? = null,
    /** Layout of the message on the Messages page. */
    val style: RaceControlStyle = RaceControlStyle.Info,
    /** Cars the message names, in the order they appear. */
    val cars: List<CarTag> = emptyList(),
    /** Outcome of a stewards' message, such as "Under investigation". */
    val verdict: StewardsVerdict? = null,
)

/** Layout of a race control message. */
enum class RaceControlStyle {
    /** Safety car, virtual safety car, red flag or chequered flag: a tinted banner. */
    Banner,

    /** A decision or note from the FIA stewards. */
    Stewards,

    /** A flag in a track sector, or the track clearing: one compact line. */
    Flag,

    /** A lap time deleted for track limits. */
    TrackLimits,

    /** Any other notice, such as the pit exit opening. */
    Info,
}

/** A car named in a race control message. */
@Immutable
data class CarTag(val code: String, val teamColor: Color)

/** Outcome of a stewards' message. */
enum class StewardsVerdict(val label: String) {
    Noted("Noted"),
    Investigating("Under investigation"),
    AfterRace("After the race"),
    Penalty("Penalty"),
    PenaltyServed("Penalty served"),
    Reprimand("Reprimand"),
    Warning("Warning"),
    NoAction("No further action"),
}

/** A team radio capture. */
@Immutable
data class RadioItem(
    val url: String,
    val racingNumber: String,
    val driverName: String,
    val headshotUrl: String?,
    val teamColor: Color,
    /** Local time of day of the capture. */
    val timeLabel: String,
    /** What happened to the driver just before the clip, such as "Just passed HAM". */
    val context: String? = null,
    /** Start and end of the spoken part in milliseconds, when known; playback is trimmed to it. */
    val speechStartMs: Long? = null,
    val speechEndMs: Long? = null,
)

/** Pit lane time of a driver's latest stop. */
@Immutable
data class PitLaneItem(
    val racingNumber: String,
    val code: String,
    val teamColor: Color,
    val lap: Int?,
    val duration: String,
)

/** Tyre strategy chart of all drivers. */
@Immutable
data class StrategyUi(
    val rows: List<StrategyRow> = emptyList(),
    /** Length of the horizontal axis in laps: race distance, or the longest run so far. */
    val axisLaps: Int = 0,
    val currentLap: Int? = null,
    val raceLike: Boolean = true,
    val compounds: List<TyreCompound> = emptyList(),
)

/** One driver line of the strategy chart. */
@Immutable
data class StrategyRow(
    val racingNumber: String,
    val position: String,
    val code: String,
    val teamColor: Color,
    val stints: List<StintBar>,
    val dimmed: Boolean,
)

/** One stint: compound, laps run on it during this session, and whether it is still running. */
@Immutable
data class StintBar(
    val compound: TyreCompound,
    val laps: Int,
    val isNew: Boolean,
    val current: Boolean,
)

/** Everything the driver detail sheet shows. */
@Immutable
data class DriverDetailUi(
    val racingNumber: String,
    /** "P2", "OUT" or a dash. */
    val positionLabel: String,
    val fullName: String,
    val teamLine: String,
    val gapChip: String?,
    val teamColor: Color,
    val headshotUrl: String?,
    val numberArtUrl: String?,
    val lastLap: String?,
    val lastLapColor: TimingColor,
    val bestLap: String?,
    val bestLapColor: TimingColor,
    val bestLapCaption: String?,
    val pitStops: String?,
    val pitStopsCaption: String?,
    val tyre: TyreCompound?,
    val tyreCaption: String?,
    val sectors: List<SectorUi>,
    val speedTraps: List<SpeedTrapUi>,
    val positionsByLap: List<Int?>,
    val pitLaps: List<Int>,
    val radio: RadioItem?,
    /** Race: where the driver would rejoin after a stop now, such as "P7, 0.7 s behind GAS". */
    val pitRejoin: String? = null,
)

/** One sector tile of the driver sheet. */
@Immutable
data class SectorUi(
    val label: String,
    /** Sector time, or null while the sector is being driven. */
    val value: String?,
    val color: TimingColor,
    val segments: List<SegmentStatus>,
)

/** One speed trap column of the driver sheet. */
@Immutable
data class SpeedTrapUi(
    val label: String,
    val value: String,
    val color: TimingColor,
    val rank: String?,
)

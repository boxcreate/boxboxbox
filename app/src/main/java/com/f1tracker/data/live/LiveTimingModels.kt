package com.f1tracker.data.live

/** Feed that produced a [LiveTimingState]. */
enum class LiveTimingSource {
    /** F1's official live timing hub (livetiming.formula1.com/signalrcore). */
    OFFICIAL,

    /** PlanetF1's simplified leaderboard, used when the official hub is unavailable. */
    PLANETF1
}

/** Session category derived from the session type and name. */
enum class LiveSessionType {
    PRACTICE,
    QUALIFYING,
    SPRINT_QUALIFYING,
    SPRINT,
    RACE,
    UNKNOWN;

    /** True for sessions classified by race position and gaps rather than by best lap. */
    val isRaceLike: Boolean get() = this == RACE || this == SPRINT

    /** True for knockout qualifying sessions with parts Q1 to Q3 (or SQ1 to SQ3). */
    val isQualifyingLike: Boolean get() = this == QUALIFYING || this == SPRINT_QUALIFYING
}

/** Session lifecycle reported by the SessionStatus topic. */
enum class LiveSessionStatus {
    INACTIVE,
    STARTED,
    ABORTED,
    FINISHED,
    FINALISED,
    ENDS,
    UNKNOWN;

    /** True while cars may be running or the session is suspended. */
    val isLive: Boolean get() = this == STARTED || this == ABORTED

    companion object {
        fun from(value: String?): LiveSessionStatus = when (value?.trim()?.lowercase()) {
            "inactive" -> INACTIVE
            "started" -> STARTED
            "aborted" -> ABORTED
            "finished" -> FINISHED
            "finalised", "finalized" -> FINALISED
            "ends" -> ENDS
            else -> UNKNOWN
        }
    }
}

/** Track condition codes of the TrackStatus topic. */
enum class TrackStatus(val code: String) {
    GREEN("1"),
    YELLOW("2"),
    SAFETY_CAR("4"),
    RED("5"),
    VSC_DEPLOYED("6"),
    VSC_ENDING("7"),
    UNKNOWN("");

    companion object {
        fun fromCode(code: String?): TrackStatus = values().firstOrNull { it.code == code?.trim() && it != UNKNOWN } ?: UNKNOWN
    }
}

/** Tyre compounds; UNKNOWN covers "UNKNOWN", "TEST_UNKNOWN" and missing values. */
enum class TyreCompound {
    SOFT,
    MEDIUM,
    HARD,
    INTERMEDIATE,
    WET,
    UNKNOWN;

    companion object {
        fun from(value: String?): TyreCompound = when (value?.trim()?.uppercase()) {
            "SOFT" -> SOFT
            "MEDIUM" -> MEDIUM
            "HARD" -> HARD
            "INTERMEDIATE", "INTER" -> INTERMEDIATE
            "WET" -> WET
            else -> UNKNOWN
        }
    }
}

/** Colour of a completed sector, lap or speed trap reading. */
enum class TimingColor {
    /** No value yet. */
    NONE,

    /** Value set, slower than the driver's personal best (yellow). */
    NORMAL,

    /** Driver's personal best (green). */
    PERSONAL_BEST,

    /** Fastest of the session (purple). */
    OVERALL_BEST
}

/** Mini-sector status codes of TimingData sector segments. */
enum class SegmentStatus {
    NONE,
    YELLOW,
    GREEN,
    PURPLE,
    PIT;

    companion object {
        /** 0 none, 2048 yellow, 2049 green, 2051 purple, 2064 pit; other non-zero codes are yellow. */
        fun fromCode(code: Int): SegmentStatus = when (code) {
            0 -> NONE
            2049 -> GREEN
            2051 -> PURPLE
            2064 -> PIT
            else -> YELLOW
        }
    }
}

/** Meeting and session identity from SessionInfo. */
data class LiveSessionInfo(
    val meetingName: String,
    val meetingOfficialName: String?,
    val location: String?,
    val countryName: String?,
    val countryCode: String?,
    /** Same key space as OpenF1 and MultiViewer circuit keys. */
    val circuitKey: Int?,
    val circuitShortName: String?,
    val sessionKey: Int?,
    val sessionName: String,
    val sessionType: LiveSessionType,
    /** Local start time as sent by the feed (no offset); see [gmtOffset]. */
    val startDate: String?,
    val endDate: String?,
    val gmtOffset: String?,
    /** Relative archive path, for example "2026/2026-12-06_Abu_Dhabi_Grand_Prix/2026-12-05_Qualifying/". */
    val path: String?
)

/**
 * Session clock from ExtrapolatedClock. While [extrapolating], the remaining time decreases in
 * real time from [remainingAtReferenceMs] measured at [referenceEpochMs] (server time).
 */
data class LiveClock(
    val remainingAtReferenceMs: Long,
    val referenceEpochMs: Long,
    val extrapolating: Boolean,
    /** Server time minus device time, estimated from feed timestamps. */
    val serverOffsetMs: Long
) {
    /** Remaining session time at device time [nowEpochMs], never negative. */
    fun remainingMs(nowEpochMs: Long = System.currentTimeMillis()): Long {
        if (!extrapolating) return remainingAtReferenceMs.coerceAtLeast(0L)
        val elapsed = nowEpochMs + serverOffsetMs - referenceEpochMs
        return (remainingAtReferenceMs - elapsed.coerceAtLeast(0L)).coerceAtLeast(0L)
    }
}

/** Current and scheduled laps from LapCount (race sessions only). */
data class LapCount(val current: Int, val total: Int?)

/** Weather from WeatherData; temperatures in °C, humidity in %, wind speed in m/s. */
data class LiveWeather(
    val airTempC: Double?,
    val trackTempC: Double?,
    val humidityPercent: Double?,
    val pressureMbar: Double?,
    val raining: Boolean,
    val windSpeedMs: Double?,
    val windDirectionDeg: Int?
)

/** A lap time with its colour flags. */
data class LapTimeValue(
    val value: String,
    val lap: Int? = null,
    val personalBest: Boolean = false,
    val overallBest: Boolean = false
) {
    val color: TimingColor
        get() = when {
            value.isBlank() -> TimingColor.NONE
            overallBest -> TimingColor.OVERALL_BEST
            personalBest -> TimingColor.PERSONAL_BEST
            else -> TimingColor.NORMAL
        }
}

/** One of the three timing sectors of the current or last lap. */
data class SectorTiming(
    /** Sector time of the current lap; blank while the sector is in progress. */
    val value: String,
    /** Sector time of the previous lap. */
    val previousValue: String?,
    val color: TimingColor,
    val stopped: Boolean,
    val segments: List<SegmentStatus>,
    /** Driver's best time in this sector and its rank in the session (TimingStats). */
    val bestValue: String?,
    val bestRank: Int?
)

/** Speed trap identifiers in the TimingData Speeds object. */
enum class SpeedTrapId { I1, I2, FL, ST }

/** Speed trap reading in km/h with the driver's best and its session rank (TimingStats.BestSpeeds). */
data class SpeedTrap(
    val id: SpeedTrapId,
    val value: String,
    val color: TimingColor,
    val bestValue: String?,
    val bestRank: Int?
)

/** A tyre stint from TimingAppData; [totalLaps] is the tyre age at the end of (or so far in) the stint. */
data class LiveStint(
    val compound: TyreCompound,
    val isNew: Boolean,
    val totalLaps: Int,
    val startLaps: Int,
    val lapNumber: Int?
)

/** Tyre currently fitted; [ageLaps] counts laps run on this set including earlier use. */
data class CurrentTyre(
    val compound: TyreCompound,
    val isNew: Boolean,
    val ageLaps: Int?
)

/** One driver line of the timing screen. */
data class LiveTimingDriver(
    val racingNumber: String,
    val code: String,
    val firstName: String?,
    val lastName: String?,
    val fullName: String?,
    val broadcastName: String?,
    val teamName: String?,
    /** Team colour as six hex digits without '#', or null. */
    val teamColour: String?,
    val headshotUrl: String?,
    val position: Int?,
    val showPosition: Boolean,
    /** Race: gap to the leader ("+12.345", "1 L", "LAP 34"). Qualifying/practice: gap to the fastest lap. */
    val gapToLeader: String?,
    /** Race: interval to the car ahead. Qualifying/practice: gap to the position ahead. */
    val interval: String?,
    /** True when the driver is closing on the car ahead (race only). */
    val catching: Boolean,
    val lastLap: LapTimeValue?,
    val bestLap: LapTimeValue?,
    /** Best lap of each qualifying part (Q1..Q3); null entries for parts not run. */
    val qualifyingBestLaps: List<String?>,
    val knockedOut: Boolean,
    val cutoff: Boolean,
    val sectors: List<SectorTiming>,
    val speedTraps: List<SpeedTrap>,
    val inPit: Boolean,
    val pitOut: Boolean,
    val retired: Boolean,
    val stopped: Boolean,
    val numberOfLaps: Int?,
    val numberOfPitStops: Int?,
    val currentTyre: CurrentTyre?,
    val stints: List<LiveStint>,
    val gridPosition: Int?,
    /** Position at the end of each lap, index 0 being the start (LapSeries). */
    val positionsByLap: List<Int?>,
    /** Driver's best lap rank in the session (TimingStats.PersonalBestLapTime.Position). */
    val bestLapRank: Int?,
    /** The feed's place-change flag: 1 just gained a place, -1 just lost one, 0 otherwise (TimingData Status bits). */
    val placeChange: Int = 0,
    /** Position, gap to the leader and interval as last set when the car crossed the line (TimingDataF1). */
    val linePosition: Int? = null,
    val lineGapToLeader: String? = null,
    val lineInterval: String? = null
)

/** An entry of the TopThree topic. */
data class TopThreeEntry(
    val position: Int,
    val racingNumber: String,
    val code: String?,
    val fullName: String?,
    val teamName: String?,
    val teamColour: String?,
    val lapTime: String?,
    val diffToAhead: String?,
    val diffToLeader: String?,
    val overallFastest: Boolean,
    val personalFastest: Boolean
)

/** A race control message. */
data class RaceControlMessage(
    /** UTC time as sent by the feed. */
    val utc: String,
    val epochMs: Long?,
    val category: String,
    val subCategory: String?,
    val flag: String?,
    val scope: String?,
    val sector: Int?,
    val racingNumber: String?,
    val lap: Int?,
    val status: String?,
    val message: String
)

/** A team radio recording; [url] is an absolute MP3 URL. */
data class TeamRadioCapture(
    val utc: String,
    val epochMs: Long?,
    val racingNumber: String,
    val url: String
)

/** Pit lane time of a driver's latest stop (PitLaneTimeCollection). */
data class PitLaneTime(
    val racingNumber: String,
    /** Seconds from pit entry to pit exit, as text. */
    val duration: String,
    val lap: Int?
)

/** Complete immutable view of a live session. */
data class LiveTimingState(
    val source: LiveTimingSource = LiveTimingSource.OFFICIAL,
    val session: LiveSessionInfo? = null,
    val sessionStatus: LiveSessionStatus = LiveSessionStatus.UNKNOWN,
    /** Qualifying part (1 to 3) for knockout sessions, otherwise null. */
    val qualifyingPart: Int? = null,
    val clock: LiveClock? = null,
    val lapCount: LapCount? = null,
    val trackStatus: TrackStatus = TrackStatus.UNKNOWN,
    val trackStatusMessage: String? = null,
    val weather: LiveWeather? = null,
    /** Drivers ordered by position; drivers without a position follow in line order. */
    val drivers: List<LiveTimingDriver> = emptyList(),
    val topThree: List<TopThreeEntry> = emptyList(),
    /** Newest first. */
    val raceControlMessages: List<RaceControlMessage> = emptyList(),
    /** Newest first. */
    val teamRadio: List<TeamRadioCapture> = emptyList(),
    val pitLaneTimes: List<PitLaneTime> = emptyList(),
    /** Absolute URL of the live commentary HLS stream, when published. */
    val commentaryStreamUrl: String? = null,
    /** Device time of the last update applied to this state. */
    val updatedAtEpochMs: Long = 0L,
    /** Events seen on each car this session, oldest first; kept by the repository. */
    val driverEvents: List<DriverEvent> = emptyList(),
    /** Weather once a minute since about an hour before the session (WeatherDataSeries), oldest first. */
    val weatherSeries: List<WeatherSample> = emptyList(),
    /** True once F1 has finished writing the session archive (ArchiveStatus "Complete"). */
    val archiveComplete: Boolean = false
) {
    /** True when the state holds no session data yet. */
    val isEmpty: Boolean get() = session == null && drivers.isEmpty()
}

/** Something that happened to one car, with the server time at which the feed showed it. */
data class DriverEvent(
    val racingNumber: String,
    val epochMs: Long,
    val kind: DriverEventKind,
    /** Code of the other car involved, for passes. */
    val otherCode: String? = null,
    /** The driver's lap when the event was seen, and the position after it. */
    val lap: Int? = null,
    val position: Int? = null
)

/** Kinds of [DriverEvent]. */
enum class DriverEventKind { PASSED, PASSED_BY, PIT_IN, PIT_OUT, FASTEST_LAP }

/** One reading of WeatherDataSeries. */
data class WeatherSample(
    val epochMs: Long,
    val airTempC: Double?,
    val trackTempC: Double?,
    val humidityPercent: Double?,
    val raining: Boolean,
    val windSpeedMs: Double?
)

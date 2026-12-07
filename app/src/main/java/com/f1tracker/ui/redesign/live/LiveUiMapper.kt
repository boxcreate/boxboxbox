package com.f1tracker.ui.redesign.live

import com.f1tracker.data.live.DriverEventKind
import kotlin.math.roundToInt
import androidx.compose.ui.graphics.Color
import com.f1tracker.data.local.DriverInfo
import com.f1tracker.data.local.F1DataProvider
import com.f1tracker.data.live.ConnectionStatus
import com.f1tracker.data.live.LiveSessionStatus
import com.f1tracker.data.live.LiveSessionType
import com.f1tracker.data.live.LiveStint
import com.f1tracker.data.live.LiveTimingDriver
import com.f1tracker.data.live.LiveTimingSource
import com.f1tracker.data.live.LiveTimingState
import com.f1tracker.data.live.RaceControlMessage
import com.f1tracker.data.live.SpeedTrapId
import com.f1tracker.data.live.TeamRadioCapture
import com.f1tracker.data.live.TimingColor
import com.f1tracker.ui.design.components.RaceControlKind
import com.f1tracker.ui.design.components.SegmentStatus
import com.f1tracker.ui.design.components.TyreCompound
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import com.f1tracker.data.live.SegmentStatus as FeedSegment
import com.f1tracker.data.live.TyreCompound as FeedCompound

/**
 * Pure mapping from [LiveTimingState] to the Live screen UI models.
 *
 * Every function tolerates missing fields: the PlanetF1 fallback fills only positions, gaps,
 * sectors, pit flags and the current tyre, so columns without data are reported as absent rather
 * than filled with blanks.
 */
internal object LiveUiMapper {

    private val clockFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH)

    fun map(state: LiveTimingState, connection: ConnectionStatus, source: LiveTimingSource): LiveUiState {
        val profiles = ProfileLookup()
        val raceLike = isRaceLike(state)
        val rows = orderedDrivers(state)
        return LiveUiState(
            phase = phaseOf(state, connection),
            connection = connection,
            source = source,
            strip = strip(state, raceLike),
            tower = tower(state, rows, raceLike, profiles),
            messages = messages(state, profiles),
            strategy = strategy(state, rows, raceLike, profiles),
        )
    }

    // Phase.

    /**
     * True from [PRE_START_WINDOW] before a race or sprint's scheduled start. The feed keeps the
     * session status at Inactive through the grid and the formation lap while it already sends
     * the grid order, tyres and sector timing, so the tower is shown from then on.
     */
    private fun isPreStart(state: LiveTimingState): Boolean {
        val session = state.session ?: return false
        if (!session.sessionType.isRaceLike) return false
        val start = scheduledStart(session.startDate, session.gmtOffset) ?: return false
        return !Instant.now().isBefore(start.minus(PRE_START_WINDOW))
    }

    private fun scheduledStart(localStart: String?, gmtOffset: String?): Instant? {
        if (localStart == null) return null
        return runCatching {
            val offset = gmtOffset?.let { raw ->
                val negative = raw.startsWith("-")
                val parts = raw.trimStart('-', '+').split(':')
                val seconds = (parts.getOrNull(0)?.toIntOrNull() ?: 0) * 3600 + (parts.getOrNull(1)?.toIntOrNull() ?: 0) * 60
                ZoneOffset.ofTotalSeconds(if (negative) -seconds else seconds)
            } ?: ZoneOffset.UTC
            LocalDateTime.parse(localStart).toInstant(offset)
        }.getOrNull()
    }

    private val PRE_START_WINDOW: Duration = Duration.ofMinutes(15)

    private fun phaseOf(state: LiveTimingState, connection: ConnectionStatus): LivePhase {
        val status = state.sessionStatus
        val hasDrivers = state.drivers.isNotEmpty()
        val hasTiming = state.drivers.any { it.position != null && (it.numberOfLaps ?: 0) > 0 }
        val qualifyingBreak = state.session?.sessionType?.isQualifyingLike == true &&
            (state.qualifyingPart ?: 0) in 1..2 && hasTiming
        return when {
            status.isLive -> LivePhase.Live
            state.source == LiveTimingSource.PLANETF1 && hasDrivers -> LivePhase.Live
            status == LiveSessionStatus.INACTIVE && hasDrivers && isPreStart(state) -> LivePhase.Live
            status == LiveSessionStatus.FINALISED || status == LiveSessionStatus.ENDS ->
                if (hasDrivers) LivePhase.Finished else LivePhase.Idle
            status == LiveSessionStatus.FINISHED ->
                when {
                    qualifyingBreak -> LivePhase.Live
                    // At the chequered flag the rest of the field is still finishing its last lap
                    // and race control keeps posting; the race view stays until the session ends.
                    state.session?.sessionType?.isRaceLike == true && hasDrivers -> LivePhase.Live
                    hasDrivers -> LivePhase.Finished
                    else -> LivePhase.Idle
                }
            status == LiveSessionStatus.INACTIVE && qualifyingBreak -> LivePhase.Live
            status == LiveSessionStatus.UNKNOWN && hasTiming -> LivePhase.Live
            state.isEmpty && (connection == ConnectionStatus.CONNECTING || connection == ConnectionStatus.RECONNECTING) ->
                LivePhase.Connecting
            else -> LivePhase.Idle
        }
    }

    private fun isRaceLike(state: LiveTimingState): Boolean {
        val type = state.session?.sessionType ?: LiveSessionType.UNKNOWN
        return when {
            type.isRaceLike -> true
            type == LiveSessionType.UNKNOWN -> state.lapCount != null
            else -> false
        }
    }

    /** Classified drivers by position, retired drivers last. */
    private fun orderedDrivers(state: LiveTimingState): List<LiveTimingDriver> {
        val (retired, running) = state.drivers.partition { it.retired }
        return running + retired
    }

    // Session strip.

    private fun strip(state: LiveTimingState, raceLike: Boolean): SessionStripUi? {
        val session = state.session ?: return null
        val type = session.sessionType
        val part = state.qualifyingPart?.let { p ->
            if (type == LiveSessionType.SPRINT_QUALIFYING) "SQ$p" else "Q$p"
        }
        val duration = if (type == LiveSessionType.PRACTICE) scheduledDurationMs(session.startDate, session.endDate) else null
        val weather = state.weather
        val fastest = state.drivers.firstOrNull { it.bestLapRank == 1 }
        return SessionStripUi(
            meetingName = shortMeetingName(session.meetingName),
            sessionName = session.sessionName,
            isRunning = state.sessionStatus.isLive || (state.source == LiveTimingSource.PLANETF1 && state.drivers.isNotEmpty()),
            raceLike = raceLike,
            currentLap = state.lapCount?.current,
            totalLaps = state.lapCount?.total,
            qualifyingPart = part,
            sessionDurationMs = duration,
            trackStatus = state.trackStatus,
            trackTemperature = weather?.trackTempC?.let { "Track ${it.roundToInt()}°" },
            airTemperature = weather?.airTempC?.let { "Air ${it.roundToInt()}°" },
            raining = weather?.raining,
            fastestLapCode = fastest?.code,
            fastestLapTime = fastest?.bestLap?.value?.takeIf { it.isNotBlank() },
            overtakeEnabled = overtakeState(state),
            meetingFullName = session.meetingName,
            country = session.countryName,
        )
    }

    /** Overtake mode from the latest race control message that switches it (newest first). */
    private fun overtakeState(state: LiveTimingState): Boolean? {
        state.raceControlMessages.forEach { message ->
            val text = message.message.uppercase(Locale.ROOT)
            when {
                text.contains("OVERTAKE ENABLED") || text.contains("DRS ENABLED") -> return true
                text.contains("OVERTAKE DISABLED") || text.contains("DRS DISABLED") -> return false
            }
        }
        return null
    }

    private fun shortMeetingName(name: String): String =
        name.replace("Grand Prix", "GP", ignoreCase = true).trim()

    private fun scheduledDurationMs(start: String?, end: String?): Long? {
        if (start == null || end == null) return null
        return runCatching {
            Duration.between(LocalDateTime.parse(start), LocalDateTime.parse(end)).toMillis()
        }.getOrNull()?.takeIf { it > 0 }
    }

    private fun oneDecimal(value: Double): String = String.format(Locale.US, "%.1f", value)

    // Timing tower.

    private fun tower(
        state: LiveTimingState,
        drivers: List<LiveTimingDriver>,
        raceLike: Boolean,
        profiles: ProfileLookup,
    ): TimingTowerUi {
        val qualifying = state.session?.sessionType?.isQualifyingLike == true
        val cutAfter = if (qualifying) knockoutPosition(state.qualifyingPart, drivers.size) else null
        val decisions = stewardsDecisions(state)
        val rows = drivers.map { driver ->
            towerRow(driver, state, raceLike, qualifying, cutAfter, profiles).let { row ->
                val decision = decisions[driver.racingNumber]
                row.copy(
                    penalty = decision?.penaltySeconds?.takeIf { it > 0 }?.let { "+${it}s" },
                    underInvestigation = decision?.investigated == true,
                    trackLimitStrikes = decision?.trackLimitStrikes ?: 0,
                    blackAndWhiteFlag = decision?.blackAndWhiteFlag == true,
                )
            }
        }
        return TimingTowerUi(
            mode = if (raceLike) TowerMode.Race else TowerMode.Timed,
            rows = rows,
            battles = if (raceLike) battles(rows) else emptyList(),
            passes = if (raceLike) passes(state, rows) else emptyList(),
            hasSegments = rows.any { it.segments.isNotEmpty() },
            hasTyres = rows.any { it.tyre != null },
            hasLastLaps = rows.any { it.lastLap != null },
            qualifying = qualifying,
        )
    }

    /** Stewards' open matters for one car: time penalties not yet served and open investigations. */
    private data class StewardsDecision(
        val penaltySeconds: Int = 0,
        val investigated: Boolean = false,
        val trackLimitStrikes: Int = 0,
        val blackAndWhiteFlag: Boolean = false,
    )

    private val timePenaltyPattern = Regex("(\\d+)\\s+SECOND TIME PENALTY FOR CAR (\\d+)")
    private val carNumberPattern = Regex("CARS?\\s+(\\d+)|AND\\s+(\\d+)\\s*\\(")

    /**
     * Reads the race control messages, oldest first, into the stewards' open matters per racing
     * number. An investigation stays open until a decision names the car; a served penalty clears
     * that car's time penalties.
     */
    private fun stewardsDecisions(state: LiveTimingState): Map<String, StewardsDecision> {
        val result = HashMap<String, StewardsDecision>()
        state.raceControlMessages.asReversed().forEach { message ->
            val text = message.message.uppercase(Locale.ROOT)
            val cars = carNumberPattern.findAll(text)
                .mapNotNull { it.groupValues[1].ifEmpty { it.groupValues[2] }.ifEmpty { null } }
                .toSet() + listOfNotNull(message.racingNumber)
            if (cars.isEmpty()) return@forEach
            if (text.contains("DELETED") && text.contains("TRACK LIMITS")) {
                cars.forEach { car ->
                    val current = result[car] ?: StewardsDecision()
                    result[car] = current.copy(trackLimitStrikes = current.trackLimitStrikes + 1)
                }
                return@forEach
            }
            if (text.contains("BLACK AND WHITE FLAG")) {
                cars.forEach { car -> result[car] = (result[car] ?: StewardsDecision()).copy(blackAndWhiteFlag = true) }
                return@forEach
            }
            timePenaltyPattern.find(text)?.let { match ->
                val car = match.groupValues[2]
                val seconds = match.groupValues[1].toIntOrNull() ?: 0
                val current = result[car] ?: StewardsDecision()
                result[car] = if (text.contains("SERVED")) {
                    current.copy(penaltySeconds = 0, investigated = false)
                } else {
                    current.copy(penaltySeconds = current.penaltySeconds + seconds, investigated = false)
                }
                return@forEach
            }
            val investigating = text.contains("UNDER INVESTIGATION") || text.contains("WILL BE INVESTIGATED")
            val closed = text.contains("NO FURTHER ACTION") || text.contains("NO FURTHER INVESTIGATION") ||
                text.contains("REPRIMAND") || text.contains("NOTED") || text.contains("PENALTY")
            if (investigating || closed) {
                cars.forEach { car ->
                    val current = result[car] ?: StewardsDecision()
                    result[car] = current.copy(investigated = investigating && !closed)
                }
            }
        }
        return result
    }

    /**
     * Last position that progresses from the current qualifying part: Q1 drops half of the cars
     * above ten (P15 with 20 cars, P16 with 22), Q2 keeps the top ten.
     */
    private fun knockoutPosition(part: Int?, driverCount: Int): Int? = when (part) {
        1 -> (driverCount - (driverCount - 10) / 2).takeIf { driverCount > 10 }
        2 -> 10.takeIf { driverCount > 10 }
        else -> null
    }

    private fun towerRow(
        driver: LiveTimingDriver,
        state: LiveTimingState,
        raceLike: Boolean,
        qualifying: Boolean,
        cutAfter: Int?,
        profiles: ProfileLookup,
    ): TowerRow {
        val profile = profiles.find(driver)
        val position = driver.position?.takeIf { driver.showPosition }
        val isLeader = position == 1
        val stops = pitStopCount(driver)
        val segments = driver.sectors.flatMap { sector -> sector.segments.map(::segmentOf) }
        val groups = driver.sectors.map { it.segments.size }.takeIf { segments.isNotEmpty() }.orEmpty()

        val subline: String
        val alert: Boolean
        when {
            driver.retired -> { subline = "Retired"; alert = true }
            driver.stopped -> { subline = "Stopped"; alert = true }
            raceLike -> { subline = stops?.let(::stopsLabel).orEmpty(); alert = false }
            else -> { subline = driver.numberOfLaps?.let(::lapsLabel).orEmpty(); alert = false }
        }

        val primary: String?
        val gapToLeader: String?
        if (raceLike) {
            primary = when {
                driver.retired -> null
                isLeader -> "Leader"
                else -> cleanGap(driver.interval)
            }
            gapToLeader = when {
                driver.retired || driver.stopped -> null
                isLeader -> "Leader"
                // The feed blanks the interval at once when a car stops but keeps its last gap to
                // the leader for up to a minute.
                cleanGap(driver.interval) == null -> null
                else -> cleanGap(driver.gapToLeader)
            }
        } else {
            val partBest = state.qualifyingPart?.let { driver.qualifyingBestLaps.getOrNull(it - 1) }
            val best = partBest?.takeIf { it.isNotBlank() } ?: driver.bestLap?.value?.takeIf { it.isNotBlank() }
            val gap = cleanGap(driver.gapToLeader)
            primary = if (isLeader || gap == null) best else gap
            gapToLeader = null
        }

        val change = if (raceLike && position != null) {
            driver.gridPosition?.takeIf { it > 0 }?.let { it - position } ?: 0
        } else {
            0
        }

        return TowerRow(
            racingNumber = driver.racingNumber,
            code = driver.code,
            fullName = displayName(driver, profile),
            lastName = lastNameOf(driver, profile),
            teamName = teamNameOf(driver, profile),
            teamColor = teamColorOf(driver, profile),
            headshotUrl = headshotOf(driver, profile),
            position = position?.toString() ?: "–",
            positionChange = change,
            subline = subline,
            sublineAlert = alert,
            segments = segments,
            segmentGroups = groups,
            primary = primary,
            gapToLeader = gapToLeader,
            lastLap = driver.lastLap?.value?.takeIf { it.isNotBlank() },
            lastLapColor = driver.lastLap?.color ?: TimingColor.NONE,
            tyre = driver.currentTyre?.compound?.let(::compoundOf),
            tyreAge = driver.currentTyre?.ageLaps,
            inPit = driver.inPit && !driver.retired,
            retired = driver.retired,
            dimmed = driver.retired || (qualifying && driver.knockedOut),
            knockoutLineBelow = cutAfter != null && position == cutAfter,
            bestLap = driver.bestLap?.value?.takeIf { it.isNotBlank() },
            fastestLap = driver.bestLapRank == 1 || driver.bestLap?.overallBest == true,
            inOvertakeRange = raceLike && !isLeader && !driver.inPit && !driver.retired &&
                (secondsOf(cleanGap(driver.interval))?.let { it < 1.0 } ?: false),
            catching = raceLike && driver.catching,
            pitStops = if (raceLike) stops else null,
            placeChange = if (raceLike) driver.placeChange else 0,
            teamLogoUrl = teamLogoOf(driver, profile?.team),
        )
    }

    /** Seconds of a gap such as "+0.611"; null for lap gaps and blanks. */
    private fun secondsOf(gap: String?): Double? =
        gap?.trim()?.removePrefix("+")?.takeIf { !it.contains("L", ignoreCase = true) }?.toDoubleOrNull()

    private fun pitStopCount(driver: LiveTimingDriver): Int? =
        driver.numberOfPitStops ?: driver.stints.takeIf { it.isNotEmpty() }?.let { it.size - 1 }

    private fun stopsLabel(count: Int): String = if (count == 1) "1 stop" else "$count stops"

    private fun lapsLabel(count: Int): String = if (count == 1) "1 lap" else "$count laps"

    /** Blank and placeholder gaps become null so the cell stays empty instead of showing noise. */
    private fun cleanGap(value: String?): String? {
        val text = value?.trim().orEmpty()
        if (text.isEmpty() || text == "-" || text.startsWith("LAP", ignoreCase = true)) return null
        return text
    }

    fun segmentOf(status: FeedSegment): SegmentStatus = when (status) {
        FeedSegment.NONE -> SegmentStatus.None
        FeedSegment.YELLOW -> SegmentStatus.Yellow
        FeedSegment.GREEN -> SegmentStatus.Green
        FeedSegment.PURPLE -> SegmentStatus.Purple
        FeedSegment.PIT -> SegmentStatus.Pit
    }

    fun compoundOf(compound: FeedCompound): TyreCompound = when (compound) {
        FeedCompound.SOFT -> TyreCompound.Soft
        FeedCompound.MEDIUM -> TyreCompound.Medium
        FeedCompound.HARD -> TyreCompound.Hard
        FeedCompound.INTERMEDIATE -> TyreCompound.Intermediate
        FeedCompound.WET -> TyreCompound.Wet
        FeedCompound.UNKNOWN -> TyreCompound.Unknown
    }

    // Driver identity.

    private fun displayName(driver: LiveTimingDriver, profile: DriverInfo?): String {
        val first = driver.firstName?.trim().orEmpty()
        val last = driver.lastName?.trim().orEmpty()
        return when {
            first.isNotEmpty() && last.isNotEmpty() -> "$first $last"
            profile != null -> profile.fullName
            !driver.fullName.isNullOrBlank() -> driver.fullName
            else -> driver.code
        }
    }

    private fun lastNameOf(driver: LiveTimingDriver, profile: DriverInfo?): String =
        driver.lastName?.trim()?.takeIf { it.isNotEmpty() } ?: profile?.familyName ?: driver.code

    private fun teamNameOf(driver: LiveTimingDriver, profile: DriverInfo?): String? =
        driver.teamName?.takeIf { it.isNotBlank() }
            ?: profile?.let { F1DataProvider.getTeamByApiId(it.team)?.displayName }

    private fun teamColorOf(driver: LiveTimingDriver, profile: DriverInfo?): Color {
        val hex = driver.teamColour
            ?: driver.teamName?.let { F1DataProvider.getTeamColorByName(it) }
            ?: profile?.let { F1DataProvider.getTeamColorHex(it.team) }
        return parseColor(hex)
    }

    private fun headshotOf(driver: LiveTimingDriver, profile: DriverInfo?): String? =
        profile?.headshotF1?.takeIf { it.isNotBlank() } ?: driver.headshotUrl

    fun parseColor(hex: String?): Color {
        val digits = hex?.trim()?.removePrefix("#") ?: return Color.Unspecified
        if (digits.length != 6) return Color.Unspecified
        val value = digits.toLongOrNull(16) ?: return Color.Unspecified
        return Color(0xFF000000L or value)
    }

    // Messages.

    private fun messages(state: LiveTimingState, profiles: ProfileLookup): MessagesUi {
        val byNumber = state.drivers.associateBy { it.racingNumber }
        return MessagesUi(
            raceControl = raceControlItems(state.raceControlMessages, carTags(state, profiles)),
            radio = state.teamRadio
                .map { radioItem(it, byNumber, profiles).copy(context = radioContext(it, state)) }
                // Clips tied to a moment in the race come first, newest first within each group.
                .sortedByDescending { it.context != null },
            pitLane = state.pitLaneTimes
                .map { time ->
                    val driver = byNumber[time.racingNumber]
                    PitLaneItem(
                        racingNumber = time.racingNumber,
                        code = driver?.code ?: time.racingNumber,
                        teamColor = driver?.let { teamColorOf(it, profiles.find(it)) } ?: Color.Unspecified,
                        lap = time.lap,
                        duration = time.duration.trim().let { if (it.endsWith("s")) it else "$it s" },
                    )
                }
                .sortedWith(compareByDescending<PitLaneItem> { it.lap ?: -1 }.thenBy { it.code }),
            commentaryUrl = state.commentaryStreamUrl,
        )
    }

    private fun radioItem(
        capture: TeamRadioCapture,
        byNumber: Map<String, LiveTimingDriver>,
        profiles: ProfileLookup,
    ): RadioItem {
        val driver = byNumber[capture.racingNumber]
        val profile = driver?.let { profiles.find(it) } ?: F1DataProvider.getDriverByRacingNumber(capture.racingNumber)
        return RadioItem(
            url = capture.url,
            racingNumber = capture.racingNumber,
            driverName = driver?.let { lastNameOf(it, profile) } ?: profile?.familyName ?: "Car ${capture.racingNumber}",
            headshotUrl = driver?.let { headshotOf(it, profile) } ?: profile?.headshotF1,
            teamColor = driver?.let { teamColorOf(it, profile) }
                ?: parseColor(profile?.let { F1DataProvider.getTeamColorHex(it.team) }),
            timeLabel = localTime(capture.epochMs).orEmpty(),
        )
    }

    private fun localTime(epochMs: Long?): String? =
        epochMs?.let {
            clockFormat.format(Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()))
                .replace("AM", "am").replace("PM", "pm")
        }

    /** Car tags of the session's drivers, keyed by three-letter code and by racing number. */
    private fun carTags(state: LiveTimingState, profiles: ProfileLookup): Map<String, CarTag> {
        val tags = HashMap<String, CarTag>()
        state.drivers.forEach { driver ->
            val tag = CarTag(code = driver.code, teamColor = teamColorOf(driver, profiles.find(driver)))
            tags[driver.code.uppercase(Locale.ROOT)] = tag
            tags[driver.racingNumber] = tag
        }
        return tags
    }

    private fun raceControlItems(messages: List<RaceControlMessage>, cars: Map<String, CarTag>): List<RaceControlItem> {
        val items = ArrayList<RaceControlItem>(messages.size)
        val seenKeys = HashMap<String, Int>()
        var index = 0
        while (index < messages.size) {
            val message = messages[index]
            if (isBlueFlag(message)) {
                var end = index
                while (end + 1 < messages.size && isBlueFlag(messages[end + 1])) end++
                val run = messages.subList(index, end + 1)
                items += blueFlagItem(run, uniqueKey(seenKeys, message), cars)
                index = end + 1
            } else {
                items += raceControlItem(message, uniqueKey(seenKeys, message), cars)
                index++
            }
        }
        return items
    }

    private fun uniqueKey(seen: HashMap<String, Int>, message: RaceControlMessage): String {
        val base = "${message.utc}|${message.message}"
        val count = seen.getOrDefault(base, 0)
        seen[base] = count + 1
        return if (count == 0) base else "$base#$count"
    }

    private fun isBlueFlag(message: RaceControlMessage): Boolean = message.flag.equals("BLUE", ignoreCase = true)

    private fun raceControlItem(message: RaceControlMessage, key: String, cars: Map<String, CarTag>): RaceControlItem {
        val kind = kindOf(message)
        val text = message.message.uppercase(Locale.ROOT)
        val named = carsIn(message, cars)
        val base = RaceControlItem(
            key = key,
            lapLabel = message.lap?.let { "L$it" },
            timeLabel = localTime(message.epochMs),
            kind = kind,
            title = "",
            detail = null,
            lap = message.lap,
            cars = named,
        )
        return when {
            kind == RaceControlKind.SafetyCar || kind == RaceControlKind.VirtualSafetyCar ||
                kind == RaceControlKind.RedFlag || kind == RaceControlKind.ChequeredFlag -> {
                val (title, detail) = splitMessage(message.message)
                base.copy(style = RaceControlStyle.Banner, title = title, detail = detail)
            }
            kind == RaceControlKind.BlueFlag -> base.copy(style = RaceControlStyle.Flag, title = "Blue flag", detail = null)
            text.contains("TRACK LIMITS") && text.contains("DELETED") -> trackLimitsItem(base, message)
            kind == RaceControlKind.Stewards -> stewardsItem(base, message)
            kind == RaceControlKind.YellowFlag || kind == RaceControlKind.DoubleYellowFlag ||
                kind == RaceControlKind.GreenFlag -> flagItem(base, message)
            else -> {
                val (title, detail) = splitMessage(message.message)
                base.copy(style = RaceControlStyle.Info, title = title, detail = detail)
            }
        }
    }

    private fun flagItem(base: RaceControlItem, message: RaceControlMessage): RaceControlItem {
        val sector = message.sector ?: sectorPattern.find(message.message.uppercase(Locale.ROOT))?.groupValues?.get(1)?.toIntOrNull()
        val title = when (base.kind) {
            RaceControlKind.DoubleYellowFlag -> "Double yellow"
            RaceControlKind.YellowFlag -> "Yellow flag"
            else -> if (message.flag.equals("GREEN", ignoreCase = true) && sector == null) "Green flag" else "Track clear"
        }
        val whereText = when {
            sector != null -> "Sector $sector"
            message.scope.equals("Track", ignoreCase = true) -> "Whole track"
            else -> null
        }
        if (sector == null && message.scope?.equals("Track", ignoreCase = true) != true) {
            // Flag messages outside a sector (for example "GREEN LIGHT - PIT EXIT OPEN") read as notices.
            val (plainTitle, detail) = splitMessage(message.message)
            return base.copy(style = RaceControlStyle.Info, title = plainTitle, detail = detail)
        }
        return base.copy(style = RaceControlStyle.Flag, title = title, detail = whereText)
    }

    private fun trackLimitsItem(base: RaceControlItem, message: RaceControlMessage): RaceControlItem {
        val text = message.message.uppercase(Locale.ROOT)
        val time = lapTimePattern.find(text)?.value
        val turn = turnPattern.find(text)?.groupValues?.get(1)
        val detail = listOfNotNull(turn?.let { "Turn $it" }, time).joinToString(" · ").ifEmpty { null }
        return base.copy(style = RaceControlStyle.TrackLimits, title = "Lap time deleted", detail = detail)
    }

    private fun stewardsItem(base: RaceControlItem, message: RaceControlMessage): RaceControlItem {
        val text = message.message.uppercase(Locale.ROOT)
        val verdict = when {
            text.contains("NO FURTHER ACTION") || text.contains("NO FURTHER INVESTIGATION") ||
                text.contains("NO INVESTIGATION NECESSARY") -> StewardsVerdict.NoAction
            text.contains("SERVED") -> StewardsVerdict.PenaltyServed
            text.contains("PENALTY") || text.contains("DISQUALIFIED") || text.contains("DRIVE THROUGH") ||
                text.contains("STOP/GO") || text.contains("STOP AND GO") -> StewardsVerdict.Penalty
            text.contains("REPRIMAND") -> StewardsVerdict.Reprimand
            text.contains("BLACK AND WHITE") -> StewardsVerdict.Warning
            text.contains("AFTER THE RACE") || text.contains("AFTER THE SESSION") -> StewardsVerdict.AfterRace
            text.contains("UNDER INVESTIGATION") || text.contains("WILL BE INVESTIGATED") -> StewardsVerdict.Investigating
            text.contains("NOTED") -> StewardsVerdict.Noted
            else -> null
        }
        val cleaned = message.message.trim()
            .replace(trailingLapAndTime, "")
            .replace(trailingClock, "")
            .replace(stewardsPrefix, "")
        val parts = cleaned.split(Regex("\\s+[-–]\\s+"), limit = 2)
        val subject = parts[0]
        val reason = parts.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }
        val penalty = penaltyPattern.find(subject.uppercase(Locale.ROOT))?.value
        val title: String
        val detail: String?
        when {
            penalty != null -> {
                title = sentenceCase(penalty)
                detail = reason?.let(::sentenceCase)
            }
            reason != null -> {
                // "FAILING TO FOLLOW RACE DIRECTORS INSTRUCTIONS – PRACTICE START INFRINGEMENT": the most
                // specific clause is the headline and the rule it falls under is the detail.
                val clauses = reason.split(Regex("\\s+[–-]\\s+"))
                    .filter { clause -> clause.isNotBlank() && clause.replace(verdictWords, "").isNotBlank() }
                    .ifEmpty { listOf(reason) }
                title = sentenceCase(clauses.last())
                detail = clauses.dropLast(1).joinToString(" – ").takeIf { it.isNotBlank() }?.let(::sentenceCase)
            }
            else -> {
                title = sentenceCase(
                    subject.replace(carsPattern, "").replace(verdictWords, "").replace(Regex("\\s{2,}"), " ").trim()
                        .ifEmpty { "Incident" },
                )
                detail = null
            }
        }
        return base.copy(style = RaceControlStyle.Stewards, title = title, detail = detail, verdict = verdict)
    }

    private fun carsIn(message: RaceControlMessage, cars: Map<String, CarTag>): List<CarTag> {
        val text = message.message.uppercase(Locale.ROOT)
        val fromCodes = carCodePattern.findAll(text).mapNotNull { cars[it.groupValues[1]] ?: CarTag(it.groupValues[1], Color.Unspecified) }.toList()
        val fromNumber = message.racingNumber?.let { cars[it] }
        return (fromCodes + listOfNotNull(fromNumber)).distinctBy { it.code }
    }

    private val sectorPattern = Regex("SECTOR\\s+(\\d+)")
    private val lapTimePattern = Regex("\\b\\d{1,2}:\\d{2}\\.\\d{3}\\b")
    private val turnPattern = Regex("TURN\\s+(\\d+)")
    private val trailingClock = Regex("\\s*\\(\\d{1,2}:\\d{2}(:\\d{2})?\\)\\s*$")
    private val stewardsPrefix = Regex("^FIA STEWARDS:\\s*", RegexOption.IGNORE_CASE)
    private val penaltyPattern = Regex(
        "(\\d+\\s+SECOND\\s+(TIME|STOP/GO|STOP AND GO)\\s+PENALTY|DRIVE THROUGH PENALTY|STOP/GO PENALTY|" +
            "\\d+\\s+PLACE GRID PENALTY|DISQUALIFIED|REPRIMAND|BLACK AND WHITE FLAG)",
    )
    private val carsPattern = Regex("CARS?\\s+\\d+\\s*\\([A-Z]{3}\\)(\\s*(,|AND)\\s*\\d+\\s*\\([A-Z]{3}\\))*", RegexOption.IGNORE_CASE)
    private val verdictWords = Regex(
        "\\b(NOTED|UNDER INVESTIGATION|WILL BE INVESTIGATED AFTER THE (RACE|SESSION)|REVIEWED|NO FURTHER (ACTION|INVESTIGATION)|INVOLVING)\\b",
        RegexOption.IGNORE_CASE,
    )

    private fun blueFlagItem(run: List<RaceControlMessage>, key: String, cars: Map<String, CarTag>): RaceControlItem {
        val newest = run.first()
        if (run.size == 1) return raceControlItem(newest, key, cars)
        val tags = run.flatMap { carsIn(it, cars) }.distinctBy { it.code }
        val labels = run.mapNotNull { carLabel(it) }.distinct()
        return RaceControlItem(
            key = key,
            lapLabel = newest.lap?.let { "L$it" },
            timeLabel = localTime(newest.epochMs),
            kind = RaceControlKind.BlueFlag,
            title = if (labels.size > 1) "Blue flags for ${labels.size} cars" else "Blue flags",
            detail = if (tags.isEmpty()) labels.joinToString(", ").ifEmpty { null } else null,
            lap = newest.lap,
            style = RaceControlStyle.Info,
            cars = tags,
        )
    }

    private val carCodePattern = Regex("\\(([A-Z]{3})\\)")

    private fun carLabel(message: RaceControlMessage): String? =
        carCodePattern.find(message.message.uppercase(Locale.ROOT))?.groupValues?.get(1)
            ?: message.racingNumber?.let { "Car $it" }

    fun kindOf(message: RaceControlMessage): RaceControlKind {
        val flag = message.flag?.trim()?.uppercase(Locale.ROOT)
        val text = message.message.uppercase(Locale.ROOT)
        val category = message.category.lowercase(Locale.ROOT)
        return when {
            category == "safetycar" || text.contains("SAFETY CAR") ->
                if (text.contains("VIRTUAL") || text.contains("VSC")) RaceControlKind.VirtualSafetyCar else RaceControlKind.SafetyCar
            flag == "RED" -> RaceControlKind.RedFlag
            flag == "DOUBLE YELLOW" -> RaceControlKind.DoubleYellowFlag
            flag == "YELLOW" -> RaceControlKind.YellowFlag
            flag == "GREEN" || flag == "CLEAR" -> RaceControlKind.GreenFlag
            flag == "BLUE" -> RaceControlKind.BlueFlag
            flag == "CHEQUERED" -> RaceControlKind.ChequeredFlag
            flag != null && flag.startsWith("BLACK") -> RaceControlKind.Stewards
            stewardsTerms.any { text.contains(it) } -> RaceControlKind.Stewards
            else -> RaceControlKind.Message
        }
    }

    private val stewardsTerms = listOf("STEWARDS", "INVESTIGATION", "PENALTY", "REPRIMAND", "NOTED", "FIA ")

    private val trailingLapAndTime = Regex("\\s+LAP\\s+\\d+(\\s+\\d{1,2}:\\d{2}(:\\d{2})?)?\\s*$", RegexOption.IGNORE_CASE)
    private val acronyms = Regex(
        "\\b(f1|fia|drs|vsc|sc|ers|pu|ice|mgu-k|mgu-h|utc|q[1-3]|sq[1-3]|fp[1-3])\\b",
    )
    private val bracketedCode = Regex("\\(([a-z]{2,4})\\)")

    /** Splits a race control message at " - " into a sentence-case title and detail. */
    fun splitMessage(raw: String): Pair<String, String?> {
        val cleaned = raw.trim().replace(trailingLapAndTime, "")
        val parts = cleaned.split(" - ", limit = 2)
        val title = sentenceCase(parts[0])
        val detail = parts.getOrNull(1)?.let(::sentenceCase)?.takeIf { it.isNotBlank() }
        return title to detail
    }

    /** Converts the feed's upper-case text to sentence case, keeping driver codes and acronyms. */
    fun sentenceCase(raw: String): String {
        val text = raw.trim()
        if (text.isEmpty()) return text
        val hasLowercase = text.any { it.isLowerCase() }
        if (hasLowercase) return text
        var result = text.lowercase(Locale.ROOT)
        result = bracketedCode.replace(result) { "(" + it.groupValues[1].uppercase(Locale.ROOT) + ")" }
        result = acronyms.replace(result) { it.value.uppercase(Locale.ROOT) }
        return result.replaceFirstChar { it.titlecase(Locale.ROOT) }
    }

    // Strategy.

    private fun strategy(
        state: LiveTimingState,
        drivers: List<LiveTimingDriver>,
        raceLike: Boolean,
        profiles: ProfileLookup,
    ): StrategyUi {
        val rows = drivers.mapNotNull { driver ->
            if (driver.stints.isEmpty()) return@mapNotNull null
            val bars = driver.stints.mapIndexed { index, stint ->
                StintBar(
                    compound = compoundOf(stint.compound),
                    laps = lapsOnStint(stint),
                    isNew = stint.isNew,
                    current = index == driver.stints.lastIndex && !driver.retired,
                )
            }
            StrategyRow(
                racingNumber = driver.racingNumber,
                position = driver.position?.takeIf { driver.showPosition }?.toString() ?: "–",
                code = driver.code,
                teamColor = teamColorOf(driver, profiles.find(driver)),
                stints = bars,
                dimmed = driver.retired,
            )
        }
        val longest = rows.maxOfOrNull { row -> row.stints.sumOf { it.laps } } ?: 0
        val distance = if (raceLike) state.lapCount?.total else null
        return StrategyUi(
            rows = rows,
            axisLaps = maxOf(distance ?: 0, longest, 1),
            currentLap = if (raceLike) state.lapCount?.current else null,
            raceLike = raceLike,
            compounds = rows.flatMap { row -> row.stints.map { it.compound } }.distinct().sortedBy { it.ordinal },
        )
    }

    private fun lapsOnStint(stint: LiveStint): Int = (stint.totalLaps - stint.startLaps).coerceAtLeast(0)

    /** Laps at whose end the driver entered the pits, derived from cumulative stint lengths. */
    private fun pitLaps(driver: LiveTimingDriver): List<Int> {
        if (driver.stints.size < 2) return emptyList()
        var lap = 0
        return driver.stints.dropLast(1).map { stint ->
            lap += lapsOnStint(stint)
            lap
        }.filter { it > 0 }
    }

    // Driver detail.

    fun detail(state: LiveTimingState, racingNumber: String): DriverDetailUi? {
        val driver = state.drivers.firstOrNull { it.racingNumber == racingNumber } ?: return null
        val profiles = ProfileLookup()
        val profile = profiles.find(driver)
        val raceLike = isRaceLike(state)
        val position = driver.position?.takeIf { driver.showPosition }
        val stops = pitStopCount(driver)
        val pitLaps = pitLaps(driver)
        val byNumber = state.drivers.associateBy { it.racingNumber }

        val teamName = teamNameOf(driver, profile)
        val teamLine = buildString {
            append(teamName ?: driver.code)
            val grid = driver.gridPosition?.takeIf { it > 0 }
            if (raceLike && grid != null) append(", started P").append(grid)
        }

        val ahead = position?.let { p -> state.drivers.firstOrNull { it.position == p - 1 } }
        val gapChip = when {
            driver.retired -> "Retired"
            position == null -> null
            raceLike && position == 1 -> "Leading"
            raceLike -> cleanGap(driver.interval)?.let { gap ->
                ahead?.let { "$gap to ${lastNameOf(it, profiles.find(it))}" } ?: gap
            }
            position == 1 -> "Fastest"
            else -> cleanGap(driver.gapToLeader)?.let { "$it to fastest" }
        }

        val sectors = driver.sectors.mapIndexed { index, sector ->
            SectorUi(
                label = "Sector ${index + 1}",
                value = sector.value.takeIf { it.isNotBlank() },
                color = sector.color,
                segments = sector.segments.map(::segmentOf),
            )
        }

        val traps = driver.speedTraps.mapNotNull { trap ->
            val value = trap.bestValue?.takeIf { it.isNotBlank() } ?: trap.value.takeIf { it.isNotBlank() }
                ?: return@mapNotNull null
            SpeedTrapUi(
                label = when (trap.id) {
                    SpeedTrapId.I1 -> "Int. 1"
                    SpeedTrapId.I2 -> "Int. 2"
                    SpeedTrapId.FL -> "Finish"
                    SpeedTrapId.ST -> "Trap"
                },
                value = value,
                color = if (trap.bestValue != null) TimingColor.NORMAL else trap.color,
                rank = trap.bestRank?.let(::ordinal),
            )
        }

        val tyre = driver.currentTyre
        val radio = state.teamRadio.firstOrNull { it.racingNumber == racingNumber }?.let { radioItem(it, byNumber, profiles) }
        val pitRejoin = if (raceLike && !driver.retired && !driver.stopped && !driver.inPit) pitRejoin(state, driver) else null

        return DriverDetailUi(
            racingNumber = driver.racingNumber,
            positionLabel = when {
                driver.retired -> "OUT"
                position != null -> "P$position"
                else -> "–"
            },
            fullName = displayName(driver, profile),
            teamLine = teamLine,
            gapChip = gapChip,
            teamColor = teamColorOf(driver, profile),
            headshotUrl = headshotOf(driver, profile),
            numberArtUrl = profile?.headshotNumberUrl?.takeIf { it.isNotBlank() },
            lastLap = driver.lastLap?.value?.takeIf { it.isNotBlank() },
            lastLapColor = driver.lastLap?.color ?: TimingColor.NONE,
            bestLap = driver.bestLap?.value?.takeIf { it.isNotBlank() },
            bestLapColor = driver.bestLap?.color ?: TimingColor.NONE,
            bestLapCaption = driver.bestLap?.lap?.let { "Lap $it" },
            pitRejoin = pitRejoin,
            pitStops = stops?.toString(),
            pitStopsCaption = pitLaps.lastOrNull()?.let { "Lap $it" },
            tyre = tyre?.compound?.let(::compoundOf),
            tyreCaption = tyre?.ageLaps?.let(::lapsLabel),
            sectors = sectors,
            speedTraps = traps,
            positionsByLap = if (raceLike) driver.positionsByLap else emptyList(),
            pitLaps = if (raceLike) pitLaps else emptyList(),
            radio = radio,
        )
    }

    fun ordinal(value: Int): String {
        val mod100 = value % 100
        val suffix = if (mod100 in 11..13) "th" else when (value % 10) {
            1 -> "st"
            2 -> "nd"
            3 -> "rd"
            else -> "th"
        }
        return "$value$suffix"
    }

    /**
     * Resolves local driver data for headshots, names and team colours. Live drivers are matched by
     * racing number when the code agrees, otherwise by code (the PlanetF1 feed keys rows by code).
     */
    private class ProfileLookup {
        private val byCode: Map<String, DriverInfo> by lazy {
            runCatching { F1DataProvider.getAllDrivers().toList() }
                .getOrDefault(emptyList())
                .associateBy { it.code.uppercase(Locale.ROOT) }
        }

        fun find(driver: LiveTimingDriver): DriverInfo? {
            val code = driver.code.uppercase(Locale.ROOT)
            val byNumber = runCatching { F1DataProvider.getDriverByRacingNumber(driver.racingNumber) }.getOrNull()
            val codeIsNumber = driver.code == driver.racingNumber
            if (byNumber != null && (codeIsNumber || byNumber.code.equals(code, ignoreCase = true))) return byNumber
            return byCode[code]
        }
    }

    /** Time lost to a stop at this circuit, measured from today's stops (pit entry to exit against racing). */
    private const val PIT_LOSS_SECONDS = 21.2

    /**
     * Where [driver] would rejoin after a stop now: the place among the running cars on the lead
     * lap after adding the pit loss to the driver's gap to the leader, and the car just ahead.
     */
    private fun pitRejoin(state: LiveTimingState, driver: LiveTimingDriver): String? {
        val gapOf = { d: LiveTimingDriver ->
            if (d.position == 1) 0.0 else secondsOf(cleanGap(d.gapToLeader))
        }
        val own = gapOf(driver) ?: return null
        val target = own + PIT_LOSS_SECONDS
        val others = state.drivers
            .filter { it.racingNumber != driver.racingNumber && !it.retired && !it.stopped }
            .mapNotNull { other -> gapOf(other)?.let { other to it } }
            .sortedBy { it.second }
        val ahead = others.lastOrNull { it.second <= target }
        val place = others.count { it.second <= target } + 1
        val behind = ahead?.let { target - it.second }
        return buildString {
            append("Pit now: P").append(place)
            if (ahead != null && behind != null) {
                append(", ").append(String.format(Locale.ROOT, "%.1f", behind)).append(" s behind ").append(ahead.first.code)
            }
        }
    }

    /** How long before a capture an event still explains it. */
    private const val RADIO_CONTEXT_WINDOW_MS = 120_000L

    /**
     * The moment a team radio clip most likely refers to: the driver's latest pass, place lost,
     * pit stop or fastest lap in the two minutes before the capture, or a stewards' decision on
     * the car in the same window.
     */
    private fun radioContext(capture: TeamRadioCapture, state: LiveTimingState): String? {
        val at = capture.epochMs ?: return null
        val window = (at - RADIO_CONTEXT_WINDOW_MS)..(at + 5_000L)
        val event = state.driverEvents
            .filter { it.racingNumber == capture.racingNumber && it.epochMs in window }
            .maxByOrNull { it.epochMs }
        val penalty = state.raceControlMessages.firstOrNull { message ->
            val time = message.epochMs ?: return@firstOrNull false
            val text = message.message.uppercase(Locale.ROOT)
            time in window && (text.contains("CAR ${capture.racingNumber} ") || text.contains("CAR ${capture.racingNumber}(")) &&
                (text.contains("PENALTY") || text.contains("INVESTIGATION"))
        }
        return when {
            penalty != null && (event == null || (penalty.epochMs ?: 0L) >= event.epochMs) ->
                if (penalty.message.uppercase(Locale.ROOT).contains("PENALTY")) "After a penalty" else "Under investigation"
            event == null -> null
            else -> when (event.kind) {
                DriverEventKind.PASSED -> "Just passed ${event.otherCode}"
                DriverEventKind.PASSED_BY -> "Lost a place to ${event.otherCode}"
                DriverEventKind.PIT_IN, DriverEventKind.PIT_OUT -> "Around the pit stop"
                DriverEventKind.FASTEST_LAP -> "After the fastest lap"
            }
        }
    }

    private fun battleCar(row: TowerRow) = BattleCar(row.racingNumber, row.code, row.teamColor, row.teamLogoUrl)

    /**
     * Groups consecutive running cars where each is within a second of the car ahead (the
     * overtake-mode range) into battles, front to back.
     */
    private fun battles(rows: List<TowerRow>): List<BattleUi> {
        val result = ArrayList<BattleUi>()
        var group = ArrayList<TowerRow>()
        fun flush() {
            if (group.size >= 2) {
                val first = group.first().position.toIntOrNull() ?: 0
                val last = group.last().position.toIntOrNull() ?: 0
                result += BattleUi(
                    key = group.joinToString("-") { it.racingNumber },
                    fromPosition = first,
                    toPosition = last,
                    cars = group.map(::battleCar),
                    gaps = group.drop(1).map { it.primary.orEmpty().removePrefix("+") },
                    closing = group.drop(1).any { it.catching },
                )
            }
            group = ArrayList()
        }
        rows.forEachIndexed { index, row ->
            val running = !row.retired && !row.inPit
            when {
                !running -> flush()
                row.inOvertakeRange && index > 0 && group.isNotEmpty() -> group += row
                row.inOvertakeRange && index > 0 -> {
                    val ahead = rows[index - 1]
                    group = if (!ahead.retired && !ahead.inPit) arrayListOf(ahead, row) else arrayListOf(row)
                }
                else -> {
                    flush()
                    group = arrayListOf(row)
                }
            }
        }
        flush()
        return result
    }

    /** Passes on track recorded by the repository, newest first. */
    private fun passes(state: LiveTimingState, rows: List<TowerRow>): List<PassUi> {
        val byNumber = rows.associateBy { it.racingNumber }
        val byCode = rows.associateBy { it.code }
        return state.driverEvents
            .asReversed()
            .asSequence()
            .filter { it.kind == DriverEventKind.PASSED }
            .mapNotNull { event ->
                val car = byNumber[event.racingNumber] ?: return@mapNotNull null
                PassUi(
                    key = "${event.racingNumber}-${event.epochMs}",
                    lap = event.lap,
                    timeLabel = localTime(event.epochMs),
                    car = battleCar(car),
                    passed = event.otherCode?.let { code -> byCode[code]?.let(::battleCar) },
                    position = event.position,
                )
            }
            .take(MAX_PASSES)
            .toList()
    }

    private const val MAX_PASSES = 30

    /**
     * Small white team logo: from the driver's profile, or from the team name the feed sends
     * when the app has no profile for the car (a stand-in or a new driver).
     */
    private fun teamLogoOf(driver: LiveTimingDriver, profileTeam: String?): String? {
        profileTeam?.let { id -> F1DataProvider.getTeamByApiId(id)?.symbolUrl?.takeIf { it.isNotBlank() }?.let { return it } }
        val name = driver.teamName?.takeIf { it.isNotBlank() } ?: return null
        return F1DataProvider.getAllTeams()
            .firstOrNull { team ->
                name.contains(team.displayName, ignoreCase = true) || name.contains(team.name, ignoreCase = true) ||
                    team.displayName.contains(name, ignoreCase = true)
            }
            ?.symbolUrl
            ?.takeIf { it.isNotBlank() }
    }
}

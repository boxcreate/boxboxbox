package com.f1tracker.data.openf1

import com.google.gson.JsonElement

/** Driver identity used by the session summaries. */
data class SessionDriver(
    val driverNumber: Int,
    val acronym: String,
    val fullName: String,
    val firstName: String?,
    val lastName: String?,
    val teamName: String?,
    /** Team colour as a six-digit hex string without the leading '#'. */
    val teamColour: String?,
    val headshotUrl: String?
)

/** One tyre stint; [lapEnd] is null while the stint is still running. */
data class StintSummary(
    val stintNumber: Int,
    val compound: String,
    val lapStart: Int,
    val lapEnd: Int?,
    val tyreAgeAtStart: Int
)

/** One pit stop. [stopDurationSeconds] is the stationary time when the source provides it. */
data class PitStopSummary(
    val driverNumber: Int,
    val lap: Int?,
    val stopDurationSeconds: Double?,
    val laneDurationSeconds: Double?,
    val date: String?
)

/** Categories of race control messages that are kept for the race story. */
enum class RaceMomentType {
    RED_FLAG,
    CHEQUERED_FLAG,
    SAFETY_CAR_DEPLOYED,
    SAFETY_CAR_ENDING,
    VSC_DEPLOYED,
    VSC_ENDING,
    PENALTY,
    INVESTIGATION,
    DECISION,
    TIME_DELETED
}

/** A race control message selected as a key moment of the session. */
data class RaceMoment(
    val type: RaceMomentType,
    val date: String?,
    val lap: Int?,
    val driverNumber: Int?,
    val message: String
)

/** A team radio clip; [url] points to an MP3 file on the official live timing server. */
data class RadioClip(
    val driverNumber: Int,
    val date: String?,
    val url: String
)

/** Everything a race summary screen needs, assembled from several OpenF1 endpoints. */
data class RaceStory(
    val sessionKey: Int,
    val drivers: Map<Int, SessionDriver>,
    val stintsByDriver: Map<Int, List<StintSummary>>,
    val pitStops: List<PitStopSummary>,
    val moments: List<RaceMoment>,
    val radio: List<RadioClip>,
    val overtakesByDriver: Map<Int, Int>
) {
    /** True when no endpoint returned data, which is normal while a session is running. */
    val isEmpty: Boolean
        get() = stintsByDriver.isEmpty() && pitStops.isEmpty() && moments.isEmpty() &&
            radio.isEmpty() && overtakesByDriver.isEmpty()
}

/** A classified finisher for podium and top-three displays. */
data class SessionPodiumEntry(
    val position: Int,
    val driver: SessionDriver,
    /** Race time, or the best lap of the furthest qualifying part reached, in seconds. */
    val durationSeconds: Double?,
    val gapToLeaderSeconds: Double?,
    /** Non-numeric gap text from the source, for example "+1 LAP". */
    val gapToLeaderText: String?,
    val laps: Int?
)

/** Pure functions that turn OpenF1 wire models into session summaries. */
object RaceStoryBuilder {

    private val carNumberPattern = Regex("""\bCAR (\d{1,2})\b""")

    /** Builds the race story; [topTen] holds the driver numbers classified in the top ten. */
    fun build(
        sessionKey: Int,
        drivers: List<OpenF1Driver>,
        stints: List<OpenF1Stint>,
        pits: List<OpenF1Pit>,
        raceControl: List<OpenF1RaceControl>,
        radio: List<OpenF1TeamRadio>,
        overtakes: List<OpenF1Overtake>,
        topTen: Set<Int>
    ): RaceStory {
        val driverMap = drivers.mapNotNull(::toSessionDriver).associateBy { it.driverNumber }

        val stintMap = stints
            .filter { it.driverNumber != null && it.lapStart != null }
            .groupBy { it.driverNumber!! }
            .mapValues { (_, list) ->
                list.sortedBy { it.stintNumber ?: it.lapStart }
                    .mapIndexed { index, stint ->
                        StintSummary(
                            stintNumber = stint.stintNumber ?: (index + 1),
                            compound = stint.compound?.uppercase() ?: "UNKNOWN",
                            lapStart = stint.lapStart!!,
                            lapEnd = stint.lapEnd,
                            tyreAgeAtStart = stint.tyreAgeAtStart ?: 0
                        )
                    }
            }

        val pitStops = pits
            .filter { it.driverNumber != null }
            .map {
                PitStopSummary(
                    driverNumber = it.driverNumber!!,
                    lap = it.lapNumber,
                    stopDurationSeconds = it.stopDuration,
                    laneDurationSeconds = it.laneDuration ?: it.pitDuration,
                    date = it.date
                )
            }
            .sortedWith(compareBy<PitStopSummary>({ it.lap ?: Int.MAX_VALUE }, { it.date ?: "" }))

        val moments = raceControl.mapNotNull { message ->
            val type = classify(message, topTen) ?: return@mapNotNull null
            RaceMoment(
                type = type,
                date = message.date,
                lap = message.lapNumber,
                driverNumber = driverNumberOf(message),
                message = message.message.orEmpty()
            )
        }.sortedBy { it.date ?: "" }

        val clips = radio
            .filter { it.driverNumber != null && !it.recordingUrl.isNullOrBlank() }
            .map { RadioClip(it.driverNumber!!, it.date, it.recordingUrl!!) }
            .sortedBy { it.date ?: "" }

        val overtakeCounts = overtakes
            .mapNotNull { it.overtakingDriverNumber }
            .groupingBy { it }
            .eachCount()

        return RaceStory(
            sessionKey = sessionKey,
            drivers = driverMap,
            stintsByDriver = stintMap,
            pitStops = pitStops,
            moments = moments,
            radio = clips,
            overtakesByDriver = overtakeCounts
        )
    }

    /**
     * Classifies a race control message, returning null for messages that are not key moments:
     * blue flags, yellow and green flags, track limit warnings, dismissed incidents and general
     * notices. Deleted lap times are kept only for drivers in [topTen].
     */
    fun classify(message: OpenF1RaceControl, topTen: Set<Int>): RaceMomentType? {
        val text = message.message?.uppercase().orEmpty()
        val category = message.category.orEmpty()
        val flag = message.flag?.uppercase().orEmpty()

        if (category.equals("Flag", ignoreCase = true)) {
            return when (flag) {
                "RED" -> RaceMomentType.RED_FLAG
                "CHEQUERED" -> RaceMomentType.CHEQUERED_FLAG
                "BLACK" -> RaceMomentType.PENALTY
                else -> null
            }
        }

        if (category.equals("SafetyCar", ignoreCase = true)) {
            val virtual = text.contains("VSC") || text.contains("VIRTUAL")
            return when {
                virtual && text.contains("ENDING") -> RaceMomentType.VSC_ENDING
                virtual && text.contains("DEPLOYED") -> RaceMomentType.VSC_DEPLOYED
                !virtual && text.contains("DEPLOYED") -> RaceMomentType.SAFETY_CAR_DEPLOYED
                !virtual && (text.contains("IN THIS LAP") || text.contains("ENDING")) ->
                    RaceMomentType.SAFETY_CAR_ENDING
                else -> null
            }
        }

        return when {
            text.contains("NO FURTHER ACTION") -> RaceMomentType.DECISION
            text.contains("NO FURTHER INVESTIGATION") -> null
            text.contains("PENALTY") || text.contains("DISQUALIFIED") || text.contains("REPRIMAND") ->
                RaceMomentType.PENALTY
            text.contains("UNDER INVESTIGATION") || text.contains("WILL BE INVESTIGATED") ->
                RaceMomentType.INVESTIGATION
            text.contains("DELETED") && text.contains("TRACK LIMITS") -> {
                val driver = driverNumberOf(message)
                if (driver != null && driver in topTen) RaceMomentType.TIME_DELETED else null
            }
            else -> null
        }
    }

    /** Returns the top three classified finishers joined with their driver details. */
    fun topThree(results: List<OpenF1SessionResult>, drivers: List<OpenF1Driver>): List<SessionPodiumEntry> {
        val driverMap = drivers.mapNotNull(::toSessionDriver).associateBy { it.driverNumber }
        return results
            .filter { (it.position ?: 0) in 1..3 && it.driverNumber != null }
            .sortedBy { it.position }
            .map { result ->
                val number = result.driverNumber!!
                val gap = result.gapToLeader.lastValue()
                SessionPodiumEntry(
                    position = result.position!!,
                    driver = driverMap[number] ?: SessionDriver(
                        driverNumber = number,
                        acronym = number.toString(),
                        fullName = number.toString(),
                        firstName = null,
                        lastName = null,
                        teamName = null,
                        teamColour = null,
                        headshotUrl = null
                    ),
                    durationSeconds = result.duration.lastValue()?.asDoubleOrNull(),
                    gapToLeaderSeconds = gap?.asDoubleOrNull(),
                    gapToLeaderText = gap?.takeIf { it.asDoubleOrNull() == null }?.asStringOrNull(),
                    laps = result.numberOfLaps
                )
            }
    }

    /** Converts a wire driver to the domain model; returns null when the number is missing. */
    fun toSessionDriver(driver: OpenF1Driver): SessionDriver? {
        val number = driver.driverNumber ?: return null
        return SessionDriver(
            driverNumber = number,
            acronym = driver.nameAcronym ?: number.toString(),
            fullName = listOfNotNull(driver.firstName, driver.lastName).joinToString(" ")
                .ifBlank { driver.fullName ?: driver.broadcastName ?: number.toString() },
            firstName = driver.firstName,
            lastName = driver.lastName,
            teamName = driver.teamName,
            teamColour = driver.teamColour?.removePrefix("#"),
            headshotUrl = driver.headshotUrl
        )
    }

    private fun driverNumberOf(message: OpenF1RaceControl): Int? =
        message.driverNumber
            ?: carNumberPattern.find(message.message?.uppercase().orEmpty())?.groupValues?.get(1)?.toIntOrNull()

    /** For qualifying arrays, the furthest part reached is the last non-null element. */
    private fun JsonElement?.lastValue(): JsonElement? {
        if (this == null || isJsonNull) return null
        if (!isJsonArray) return this
        return asJsonArray.lastOrNull { !it.isJsonNull }
    }

    private fun JsonElement.asDoubleOrNull(): Double? =
        if (isJsonPrimitive && asJsonPrimitive.isNumber) asDouble else null

    private fun JsonElement.asStringOrNull(): String? =
        if (isJsonPrimitive) asString else null
}

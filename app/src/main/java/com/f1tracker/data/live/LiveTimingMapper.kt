package com.f1tracker.data.live

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneOffset

/**
 * Maps the per-topic JSON state of the official feed to [LiveTimingState]. Pure and free of
 * Android dependencies so that it can be unit tested on the JVM.
 */
object LiveTimingMapper {

    /** Base URL of the static archive that hosts team radio files and session data. */
    const val STATIC_BASE_URL = "https://livetiming.formula1.com/static/"

    /** Builds the state from [store]; [serverOffsetMs] is server time minus device time. */
    fun map(store: LiveTopicStore, serverOffsetMs: Long = 0L, nowEpochMs: Long = System.currentTimeMillis()): LiveTimingState {
        val session = mapSession(store.obj("SessionInfo"))
        val sessionType = session?.sessionType ?: LiveSessionType.UNKNOWN
        val timingData = store.obj("TimingData")
        val part = (timingData.int("SessionPart") ?: store.obj("TopThree").int("SessionPart"))
            ?.takeIf { sessionType.isQualifyingLike && it in 1..3 }

        val trackStatus = store.obj("TrackStatus")
        val sessionStatus = LiveSessionStatus.from(
            store.obj("SessionStatus").str("Status") ?: store.obj("SessionInfo").str("SessionStatus")
        )

        return LiveTimingState(
            source = LiveTimingSource.OFFICIAL,
            session = session,
            sessionStatus = sessionStatus,
            qualifyingPart = part,
            clock = mapClock(store.obj("ExtrapolatedClock"), serverOffsetMs),
            lapCount = store.obj("LapCount")?.let { lc ->
                lc.int("CurrentLap")?.let { LapCount(it, lc.int("TotalLaps")) }
            },
            trackStatus = TrackStatus.fromCode(trackStatus.str("Status")),
            trackStatusMessage = trackStatus.text("Message"),
            weather = mapWeather(store.obj("WeatherData")),
            weatherSeries = mapWeatherSeries(store.obj("WeatherDataSeries")),
            archiveComplete = store.obj("ArchiveStatus")?.text("Status").equals("Complete", ignoreCase = true),
            drivers = mapDrivers(store, sessionType, part),
            topThree = mapTopThree(store.obj("TopThree")),
            raceControlMessages = mapRaceControl(store.obj("RaceControlMessages")),
            teamRadio = mapTeamRadio(store.obj("TeamRadio"), session?.path),
            pitLaneTimes = mapPitLaneTimes(store.obj("PitLaneTimeCollection")),
            commentaryStreamUrl = mapCommentary(store.obj("AudioStreams"), session?.path),
            updatedAtEpochMs = nowEpochMs
        )
    }

    /** Builds a reduced state from the PlanetF1 fallback leaderboard. */
    fun fromPlanetF1(
        rows: List<LiveDriver>,
        sessionName: String,
        currentLap: Int,
        totalLaps: Int,
        nowEpochMs: Long = System.currentTimeMillis()
    ): LiveTimingState {
        val type = sessionTypeOf(type = null, name = sessionName)
        val drivers = rows.mapIndexed { index, row ->
            val code = row.tla ?: "${index + 1}"
            val retired = row.status == 2
            LiveTimingDriver(
                racingNumber = code,
                code = code,
                firstName = row.firstName,
                lastName = row.lastName,
                fullName = listOfNotNull(row.firstName, row.lastName).joinToString(" ").ifBlank { null },
                broadcastName = null,
                teamName = row.externalTeam,
                teamColour = row.teamColour?.removePrefix("#"),
                headshotUrl = null,
                position = row.positionDisplay?.toIntOrNull() ?: row.position?.toIntOrNull(),
                showPosition = !retired,
                gapToLeader = row.gap,
                interval = row.interval,
                catching = false,
                lastLap = null,
                bestLap = row.raceTime?.takeIf { !type.isRaceLike }?.let { LapTimeValue(it) },
                qualifyingBestLaps = row.bestLapTimes.map { it.ifBlank { null } },
                knockedOut = row.knockedOut,
                cutoff = row.cutoff,
                sectors = row.sectors.mapIndexed { i, value ->
                    SectorTiming(
                        value = value,
                        previousValue = null,
                        color = if (value.isBlank()) TimingColor.NONE else TimingColor.NORMAL,
                        stopped = false,
                        segments = row.miniSectors.getOrNull(i).orEmpty().map(SegmentStatus::fromCode),
                        bestValue = null,
                        bestRank = null
                    )
                },
                speedTraps = emptyList(),
                inPit = row.inPit,
                pitOut = row.pitOut,
                retired = retired,
                stopped = false,
                numberOfLaps = row.laps?.toIntOrNull(),
                numberOfPitStops = row.pits?.toIntOrNull(),
                currentTyre = row.tyreCompound?.let { CurrentTyre(TyreCompound.from(it), isNew = false, ageLaps = row.tyreAge) },
                stints = emptyList(),
                gridPosition = row.gridPos?.toIntOrNull(),
                positionsByLap = emptyList(),
                bestLapRank = null
            )
        }.sortedWith(compareBy<LiveTimingDriver> { it.position ?: Int.MAX_VALUE })

        return LiveTimingState(
            source = LiveTimingSource.PLANETF1,
            session = sessionName.takeIf { it.isNotBlank() }?.let {
                LiveSessionInfo(
                    meetingName = it,
                    meetingOfficialName = null,
                    location = null,
                    countryName = null,
                    countryCode = null,
                    circuitKey = null,
                    circuitShortName = null,
                    sessionKey = null,
                    sessionName = it,
                    sessionType = type,
                    startDate = null,
                    endDate = null,
                    gmtOffset = null,
                    path = null
                )
            },
            sessionStatus = if (drivers.isEmpty()) LiveSessionStatus.UNKNOWN else LiveSessionStatus.STARTED,
            lapCount = currentLap.takeIf { it > 0 }?.let { LapCount(it, totalLaps.takeIf { t -> t > 0 }) },
            drivers = drivers,
            updatedAtEpochMs = nowEpochMs
        )
    }

    // Session level topics.

    private fun mapSession(info: JsonObject?): LiveSessionInfo? {
        info ?: return null
        val meeting = info.obj("Meeting")
        val sessionName = info.text("Name") ?: return null
        return LiveSessionInfo(
            meetingName = meeting.text("Name") ?: sessionName,
            meetingOfficialName = meeting.text("OfficialName"),
            location = meeting.text("Location"),
            countryName = meeting.obj("Country").text("Name"),
            countryCode = meeting.obj("Country").text("Code"),
            circuitKey = meeting.obj("Circuit").int("Key"),
            circuitShortName = meeting.obj("Circuit").text("ShortName"),
            sessionKey = info.int("Key"),
            sessionName = sessionName,
            sessionType = sessionTypeOf(info.text("Type"), sessionName),
            startDate = info.text("StartDate"),
            endDate = info.text("EndDate"),
            gmtOffset = info.text("GmtOffset"),
            path = info.text("Path")
        )
    }

    internal fun sessionTypeOf(type: String?, name: String?): LiveSessionType {
        val t = type?.lowercase().orEmpty()
        val n = name?.lowercase().orEmpty()
        val sprint = n.contains("sprint")
        return when {
            t == "race" -> if (sprint) LiveSessionType.SPRINT else LiveSessionType.RACE
            t == "qualifying" -> if (sprint || n.contains("shootout")) LiveSessionType.SPRINT_QUALIFYING else LiveSessionType.QUALIFYING
            t == "practice" -> LiveSessionType.PRACTICE
            n.contains("practice") -> LiveSessionType.PRACTICE
            n.contains("sprint") && (n.contains("qualifying") || n.contains("shootout")) -> LiveSessionType.SPRINT_QUALIFYING
            n.contains("qualifying") -> LiveSessionType.QUALIFYING
            sprint -> LiveSessionType.SPRINT
            n.contains("race") || n.contains("grand prix") -> LiveSessionType.RACE
            else -> LiveSessionType.UNKNOWN
        }
    }

    private fun mapClock(clock: JsonObject?, serverOffsetMs: Long): LiveClock? {
        clock ?: return null
        val remaining = parseDurationMs(clock.str("Remaining")) ?: return null
        val reference = parseFeedInstant(clock.str("Utc"))?.toEpochMilli() ?: return null
        return LiveClock(
            remainingAtReferenceMs = remaining,
            referenceEpochMs = reference,
            extrapolating = clock.bool("Extrapolating") ?: false,
            serverOffsetMs = serverOffsetMs
        )
    }

    private fun mapWeather(weather: JsonObject?): LiveWeather? {
        weather ?: return null
        return LiveWeather(
            airTempC = weather.double("AirTemp"),
            trackTempC = weather.double("TrackTemp"),
            humidityPercent = weather.double("Humidity"),
            pressureMbar = weather.double("Pressure"),
            raining = (weather.double("Rainfall") ?: 0.0) > 0.0,
            windSpeedMs = weather.double("WindSpeed"),
            windDirectionDeg = weather.double("WindDirection")?.toInt()
        )
    }

    private fun mapWeatherSeries(topic: JsonObject?): List<WeatherSample> {
        topic ?: return emptyList()
        return elementsOf(topic.get("Series")).mapNotNull { element ->
            val entry = element.asObjectOrNull() ?: return@mapNotNull null
            val time = entry.text("Timestamp")?.let { runCatching { java.time.Instant.parse(it).toEpochMilli() }.getOrNull() }
                ?: return@mapNotNull null
            val weather = entry.obj("Weather") ?: return@mapNotNull null
            WeatherSample(
                epochMs = time,
                airTempC = weather.double("AirTemp"),
                trackTempC = weather.double("TrackTemp"),
                humidityPercent = weather.double("Humidity"),
                raining = (weather.double("Rainfall") ?: 0.0) > 0.0,
                windSpeedMs = weather.double("WindSpeed")
            )
        }.sortedBy { it.epochMs }
    }

    private fun mapTopThree(topThree: JsonObject?): List<TopThreeEntry> {
        topThree ?: return emptyList()
        if (topThree.bool("Withheld") == true) return emptyList()
        return elementsOf(topThree.get("Lines")).mapNotNull { element ->
            val line = element.asObjectOrNull() ?: return@mapNotNull null
            val position = line.int("Position") ?: return@mapNotNull null
            val number = line.text("RacingNumber") ?: return@mapNotNull null
            TopThreeEntry(
                position = position,
                racingNumber = number,
                code = line.text("Tla"),
                fullName = line.text("FullName"),
                teamName = line.text("Team"),
                teamColour = line.text("TeamColour"),
                lapTime = line.text("LapTime"),
                diffToAhead = line.text("DiffToAhead"),
                diffToLeader = line.text("DiffToLeader"),
                overallFastest = line.bool("OverallFastest") ?: false,
                personalFastest = line.bool("PersonalFastest") ?: false
            )
        }.sortedBy { it.position }
    }

    private fun mapRaceControl(topic: JsonObject?): List<RaceControlMessage> {
        topic ?: return emptyList()
        return elementsOf(topic.get("Messages")).mapNotNull { element ->
            val message = element.asObjectOrNull() ?: return@mapNotNull null
            val text = message.text("Message") ?: return@mapNotNull null
            val utc = message.str("Utc").orEmpty()
            RaceControlMessage(
                utc = utc,
                epochMs = parseFeedInstant(utc)?.toEpochMilli(),
                category = message.text("Category") ?: "Other",
                subCategory = message.text("SubCategory"),
                flag = message.text("Flag"),
                scope = message.text("Scope"),
                sector = message.int("Sector"),
                racingNumber = message.text("RacingNumber"),
                lap = message.int("Lap"),
                status = message.text("Status"),
                message = text
            )
        }.asReversed()
    }

    private fun mapTeamRadio(topic: JsonObject?, sessionPath: String?): List<TeamRadioCapture> {
        topic ?: return emptyList()
        return elementsOf(topic.get("Captures")).mapNotNull { element ->
            val capture = element.asObjectOrNull() ?: return@mapNotNull null
            val number = capture.text("RacingNumber") ?: return@mapNotNull null
            val url = staticUrl(capture.text("Path"), sessionPath) ?: return@mapNotNull null
            val utc = capture.str("Utc").orEmpty()
            TeamRadioCapture(utc, parseFeedInstant(utc)?.toEpochMilli(), number, url)
        }.asReversed()
    }

    private fun mapPitLaneTimes(topic: JsonObject?): List<PitLaneTime> {
        val times = topic.obj("PitTimes") ?: return emptyList()
        return times.entrySet().mapNotNull { (key, value) ->
            val entry = value.asObjectOrNull() ?: return@mapNotNull null
            val duration = entry.text("Duration") ?: return@mapNotNull null
            PitLaneTime(
                racingNumber = entry.text("RacingNumber") ?: key,
                duration = duration,
                lap = entry.int("Lap")
            )
        }
    }

    private fun mapCommentary(topic: JsonObject?, sessionPath: String?): String? {
        val streams = elementsOf(topic?.get("Streams")).mapNotNull { it.asObjectOrNull() }
        if (streams.isEmpty()) return null
        val preferred = streams.firstOrNull { it.text("Language").equals("en", ignoreCase = true) } ?: streams.first()
        val uri = preferred.text("Uri")
        if (uri != null && (uri.startsWith("https://") || uri.startsWith("http://"))) return uri
        return staticUrl(preferred.text("Path"), sessionPath)
    }

    private fun staticUrl(path: String?, sessionPath: String?): String? {
        path ?: return null
        if (path.startsWith("https://") || path.startsWith("http://")) return path
        sessionPath ?: return null
        val base = if (sessionPath.endsWith("/")) sessionPath else "$sessionPath/"
        return STATIC_BASE_URL + base.removePrefix("/") + path.removePrefix("/")
    }

    // Driver lines.

    private fun mapDrivers(store: LiveTopicStore, type: LiveSessionType, part: Int?): List<LiveTimingDriver> {
        val driverList = store.obj("DriverList")
        val timingLines = store.obj("TimingData").obj("Lines")
        val appLines = store.obj("TimingAppData").obj("Lines")
        val statsLines = store.obj("TimingStats").obj("Lines")
        val stintSeries = store.obj("TyreStintSeries").obj("Stints")
        val currentTyres = store.obj("CurrentTyres").obj("Tyres")
        val lapSeries = store.obj("LapSeries")
        val lineTimingLines = store.obj("TimingDataF1").obj("Lines")

        val numbers = LinkedHashSet<String>()
        driverList?.entrySet()?.forEach { (key, value) -> if (value.isJsonObject) numbers += key }
        timingLines?.entrySet()?.forEach { (key, value) -> if (value.isJsonObject) numbers += key }

        val drivers = numbers.map { number ->
            val line = lineTimingLines.obj(number)
            mapDriver(
                number = number,
                info = driverList.obj(number),
                timing = timingLines.obj(number),
                app = appLines.obj(number),
                stats = statsLines.obj(number),
                stintSeries = stintSeries?.get(number),
                currentTyre = currentTyres.obj(number),
                lapPositions = lapSeries.obj(number)?.get("LapPosition"),
                type = type,
                part = part
            ).let { driver ->
                // Status bit 4096 marks a place just gained and 8192 a place just lost; the feed
                // clears them about five seconds later.
                val status = timingLines.obj(number).int("Status") ?: 0
                driver.copy(
                    placeChange = when {
                        status and 4096 != 0 -> 1
                        status and 8192 != 0 -> -1
                        else -> 0
                    },
                    linePosition = line.text("Position")?.toIntOrNull(),
                    lineGapToLeader = line.text("GapToLeader"),
                    lineInterval = line.obj("IntervalToPositionAhead").text("Value")
                )
            }
        }

        val lineOf = numbers.associateWith { number ->
            timingLines.obj(number).int("Line") ?: driverList.obj(number).int("Line") ?: Int.MAX_VALUE
        }
        return drivers.sortedWith(
            compareBy<LiveTimingDriver>(
                { it.position ?: Int.MAX_VALUE },
                { lineOf[it.racingNumber] ?: Int.MAX_VALUE },
                { it.racingNumber.toIntOrNull() ?: Int.MAX_VALUE }
            )
        )
    }

    private fun mapDriver(
        number: String,
        info: JsonObject?,
        timing: JsonObject?,
        app: JsonObject?,
        stats: JsonObject?,
        stintSeries: JsonElement?,
        currentTyre: JsonObject?,
        lapPositions: JsonElement?,
        type: LiveSessionType,
        part: Int?
    ): LiveTimingDriver {
        val qualifyingBest = elementsOf(timing?.get("BestLapTimes")).map { it.asObjectOrNull().text("Value") }
        val qualifyingStats = elementsOf(timing?.get("Stats")).map { it.asObjectOrNull() }
        val knockedOut = timing.bool("KnockedOut") ?: false

        val (gap, interval) = when {
            type.isQualifyingLike -> {
                val index = ((part ?: 1) - 1).coerceAtLeast(0)
                val candidates = if (knockedOut) (index downTo 0) else (index..index)
                val stat = candidates.asSequence()
                    .mapNotNull { qualifyingStats.getOrNull(it) }
                    .firstOrNull { it.text("TimeDiffToFastest") != null }
                    ?: qualifyingStats.getOrNull(index)
                stat.text("TimeDiffToFastest") to stat.textIgnoreCase("TimeDiffToPositionAhead")
            }
            type.isRaceLike || timing?.has("GapToLeader") == true ->
                timing.text("GapToLeader") to timing.obj("IntervalToPositionAhead").text("Value")
            else -> timing.text("TimeDiffToFastest") to timing.textIgnoreCase("TimeDiffToPositionAhead")
        }

        val statsBestLap = stats.obj("PersonalBestLapTime")
        val bestLapValue = timing.obj("BestLapTime").text("Value") ?: statsBestLap.text("Value")
        val bestLapRank = statsBestLap.int("Position")
        val lastLapObject = timing.obj("LastLapTime")

        val bestSectors = elementsOf(stats?.get("BestSectors")).map { it.asObjectOrNull() }
        val sectors = elementsOf(timing?.get("Sectors")).mapIndexed { index, element ->
            val sector = element.asObjectOrNull()
            val value = sector.str("Value").orEmpty()
            SectorTiming(
                value = value,
                previousValue = sector.text("PreviousValue"),
                color = colorOf(value, sector.bool("PersonalFastest"), sector.bool("OverallFastest")),
                stopped = sector.bool("Stopped") ?: false,
                segments = elementsOf(sector?.get("Segments")).map { segment ->
                    SegmentStatus.fromCode(segment.asObjectOrNull().int("Status") ?: 0)
                },
                bestValue = bestSectors.getOrNull(index).text("Value"),
                bestRank = bestSectors.getOrNull(index).int("Position")
            )
        }

        val speeds = timing.obj("Speeds")
        val bestSpeeds = stats.obj("BestSpeeds")
        val speedTraps = SpeedTrapId.values().mapNotNull { id ->
            val reading = speeds.obj(id.name)
            val best = bestSpeeds.obj(id.name)
            if (reading == null && best == null) return@mapNotNull null
            val value = reading.str("Value").orEmpty()
            SpeedTrap(
                id = id,
                value = value,
                color = colorOf(value, reading.bool("PersonalFastest"), reading.bool("OverallFastest")),
                bestValue = best.text("Value"),
                bestRank = best.int("Position")
            )
        }

        val rawStints = elementsOf(app?.get("Stints")).ifEmpty { elementsOf(stintSeries) }
        val inPitLane = (timing.bool("InPit") ?: false) || (timing.bool("PitOut") ?: false)
        val stintElements = withoutPendingStint(withoutPhantomStints(rawStints), inPitLane)
        val stints = stintElements.mapNotNull { element ->
            val stint = element.asObjectOrNull() ?: return@mapNotNull null
            LiveStint(
                compound = TyreCompound.from(stint.text("Compound")),
                isNew = stint.bool("New") ?: false,
                totalLaps = stint.int("TotalLaps") ?: 0,
                startLaps = stint.int("StartLaps") ?: 0,
                lapNumber = stint.int("LapNumber")
            )
        }
        val latestStint = stints.lastOrNull()
        val tyre = when {
            latestStint != null -> CurrentTyre(latestStint.compound, latestStint.isNew, latestStint.totalLaps)
            currentTyre != null -> CurrentTyre(
                TyreCompound.from(currentTyre.text("Compound")),
                currentTyre.bool("New") ?: false,
                null
            )
            else -> null
        }

        return LiveTimingDriver(
            racingNumber = number,
            code = info.text("Tla") ?: number,
            firstName = info.text("FirstName"),
            lastName = info.text("LastName"),
            fullName = info.text("FullName"),
            broadcastName = info.text("BroadcastName"),
            teamName = info.text("TeamName"),
            teamColour = info.text("TeamColour")?.removePrefix("#"),
            headshotUrl = info.text("HeadshotUrl"),
            position = timing.int("Position"),
            showPosition = timing.bool("ShowPosition") ?: true,
            gapToLeader = gap,
            interval = interval,
            catching = timing.obj("IntervalToPositionAhead").bool("Catching") ?: false,
            lastLap = lastLapObject.text("Value")?.let {
                LapTimeValue(
                    value = it,
                    personalBest = lastLapObject.bool("PersonalFastest") ?: false,
                    overallBest = lastLapObject.bool("OverallFastest") ?: false
                )
            },
            bestLap = bestLapValue?.let {
                LapTimeValue(
                    value = it,
                    lap = timing.obj("BestLapTime").int("Lap") ?: statsBestLap.int("Lap"),
                    personalBest = true,
                    overallBest = bestLapRank == 1
                )
            },
            qualifyingBestLaps = if (type.isQualifyingLike) qualifyingBest else emptyList(),
            knockedOut = knockedOut,
            cutoff = timing.bool("Cutoff") ?: false,
            sectors = sectors,
            speedTraps = speedTraps,
            inPit = timing.bool("InPit") ?: false,
            pitOut = timing.bool("PitOut") ?: false,
            retired = timing.bool("Retired") ?: false,
            stopped = timing.bool("Stopped") ?: false,
            numberOfLaps = timing.int("NumberOfLaps"),
            numberOfPitStops = timing.int("NumberOfPitStops"),
            currentTyre = tyre,
            stints = stints,
            gridPosition = app.int("GridPos"),
            positionsByLap = elementsOf(lapPositions).map { it.intOrNull() },
            bestLapRank = bestLapRank
        )
    }

    private fun colorOf(value: String, personal: Boolean?, overall: Boolean?): TimingColor = when {
        value.isBlank() -> TimingColor.NONE
        overall == true -> TimingColor.OVERALL_BEST
        personal == true -> TimingColor.PERSONAL_BEST
        else -> TimingColor.NORMAL
    }

    // Parsing helpers.

    /** Parses feed timestamps with or without a zone designator (UTC is assumed when absent). */
    fun parseFeedInstant(value: String?): Instant? {
        if (value.isNullOrBlank()) return null
        return try {
            Instant.parse(value)
        } catch (_: Exception) {
            try {
                LocalDateTime.parse(value).toInstant(ZoneOffset.UTC)
            } catch (_: Exception) {
                try {
                    java.time.OffsetDateTime.parse(value).toInstant()
                } catch (_: Exception) {
                    null
                }
            }
        }
    }

    /** Parses "hh:mm:ss" with optional fractional seconds into milliseconds. */
    fun parseDurationMs(value: String?): Long? {
        if (value.isNullOrBlank()) return null
        val parts = value.trim().split(':')
        if (parts.isEmpty() || parts.size > 3) return null
        var total = 0.0
        for (part in parts) {
            val number = part.toDoubleOrNull() ?: return null
            total = total * 60 + number
        }
        return (total * 1000).toLong()
    }

    /** Returns array items, or the values of an object with integer keys in index order. */
    internal fun elementsOf(element: JsonElement?): List<JsonElement> = when {
        element == null || element.isJsonNull -> emptyList()
        element.isJsonArray -> element.asJsonArray.toList()
        element.isJsonObject -> element.asJsonObject.entrySet()
            .mapNotNull { (key, value) -> key.toIntOrNull()?.let { it to value } }
            .sortedBy { it.first }
            .map { it.second }
        else -> emptyList()
    }

    private fun JsonElement?.asObjectOrNull(): JsonObject? =
        if (this != null && isJsonObject) asJsonObject else null

    private fun JsonObject?.obj(key: String): JsonObject? = this?.get(key).asObjectOrNull()

    private fun JsonObject?.str(key: String): String? {
        val element = this?.get(key) ?: return null
        return if (element.isJsonPrimitive) element.asString else null
    }

    /** Non-blank string value. */
    private fun JsonObject?.text(key: String): String? = str(key)?.trim()?.takeIf { it.isNotEmpty() }

    /** Non-blank string value, matching [key] without regard to case. */
    private fun JsonObject?.textIgnoreCase(key: String): String? {
        this ?: return null
        text(key)?.let { return it }
        val match = keySet().firstOrNull { it.equals(key, ignoreCase = true) } ?: return null
        return text(match)
    }

    private fun JsonObject?.int(key: String): Int? = this?.get(key).intOrNull()

    private fun JsonObject?.double(key: String): Double? {
        val element = this?.get(key) ?: return null
        if (!element.isJsonPrimitive) return null
        val primitive = element.asJsonPrimitive
        return if (primitive.isNumber) primitive.asDouble else primitive.asString.trim().toDoubleOrNull()
    }

    private fun JsonObject?.bool(key: String): Boolean? {
        val element = this?.get(key) ?: return null
        if (!element.isJsonPrimitive) return null
        val primitive = element.asJsonPrimitive
        return when {
            primitive.isBoolean -> primitive.asBoolean
            primitive.isNumber -> primitive.asInt != 0
            else -> when (primitive.asString.trim().lowercase()) {
                "true", "1" -> true
                "false", "0" -> false
                else -> null
            }
        }
    }

    private fun JsonElement?.intOrNull(): Int? {
        if (this == null || !isJsonPrimitive) return null
        val primitive = asJsonPrimitive
        return if (primitive.isNumber) primitive.asDouble.toInt() else primitive.asString.trim().toIntOrNull()
    }

    /**
     * Removes stints the feed records without a tyre change and without laps
     * (`TyresNotChanged` "1", `TotalLaps` equal to `StartLaps`) when an earlier stint has laps.
     * Such a stint comes from a correction on the grid: the feed keeps counting laps on the
     * earlier stint, so treating it as current would freeze the tyre age and count a false stop.
     */
    private fun withoutPhantomStints(elements: List<JsonElement>): List<JsonElement> {
        if (elements.size < 2) return elements
        val objects = elements.map { it.asObjectOrNull() }
        val result = elements.filterIndexed { index, _ ->
            val stint = objects[index] ?: return@filterIndexed true
            val phantom = stint.text("TyresNotChanged") == "1" &&
                (stint.int("TotalLaps") ?: 0) - (stint.int("StartLaps") ?: 0) == 0 &&
                (0 until index).any { earlier ->
                    val previous = objects[earlier] ?: return@any false
                    (previous.int("TotalLaps") ?: 0) - (previous.int("StartLaps") ?: 0) > 0
                }
            !phantom
        }
        return result.ifEmpty { elements }
    }

    /**
     * Hides a trailing stint without laps (`TotalLaps` equal to `StartLaps`) while the car is not
     * in the pit lane. The feed sometimes opens such a stint without a stop and keeps counting
     * laps on the previous one; after a real stop the new stint shows while the car is in the pit
     * lane and stays once it has a lap.
     */
    private fun withoutPendingStint(elements: List<JsonElement>, inPitLane: Boolean): List<JsonElement> {
        if (elements.size < 2 || inPitLane) return elements
        val last = elements.last().asObjectOrNull() ?: return elements
        val laps = (last.int("TotalLaps") ?: 0) - (last.int("StartLaps") ?: 0)
        return if (laps <= 0) elements.dropLast(1) else elements
    }
}

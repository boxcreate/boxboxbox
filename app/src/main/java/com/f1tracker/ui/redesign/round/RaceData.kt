package com.f1tracker.ui.redesign.round

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Offset
import com.f1tracker.data.local.DriverInfo
import com.f1tracker.data.local.F1DataProvider
import com.f1tracker.data.local.TeamInfo
import com.f1tracker.data.models.Circuit
import com.f1tracker.data.models.Driver
import com.f1tracker.data.models.Race
import com.f1tracker.data.models.RaceResult
import com.f1tracker.data.models.SessionInfo
import com.f1tracker.data.multiviewer.CircuitGeometry
import com.f1tracker.data.openf1.OpenF1Meeting
import com.f1tracker.data.openf1.OpenF1Repository
import com.f1tracker.data.openf1.OpenF1Session
import com.f1tracker.data.openf1.SessionDriver
import com.f1tracker.ui.design.components.TrackCorner
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** Load state of one block of a screen. */
sealed interface LoadState<out T> {
    /** The block is loading. */
    data object Loading : LoadState<Nothing>

    /** The block loaded and has content. */
    data class Ready<T>(val value: T) : LoadState<T>

    /** The block loaded and has nothing to show. */
    data object Empty : LoadState<Nothing>

    /** The block failed to load. */
    data class Failed(val message: String) : LoadState<Nothing>
}

/** Returns the loaded value, or null in any other state. */
fun <T> LoadState<T>.valueOrNull(): T? = (this as? LoadState.Ready<T>)?.value

/** Sessions of a race weekend, in the order they usually run. */
enum class SessionKind(val label: String, val shortLabel: String, val duration: Duration) {
    FP1("Practice 1", "FP1", Duration.ofMinutes(60)),
    FP2("Practice 2", "FP2", Duration.ofMinutes(60)),
    FP3("Practice 3", "FP3", Duration.ofMinutes(60)),
    SPRINT_QUALIFYING("Sprint Qualifying", "SQ", Duration.ofMinutes(45)),
    SPRINT("Sprint", "Sprint", Duration.ofMinutes(40)),
    QUALIFYING("Qualifying", "Quali", Duration.ofMinutes(60)),
    RACE("Race", "Race", Duration.ofMinutes(120));

    /** True for qualifying formats, whose top-three figure is a pole lap. */
    val isQualifying: Boolean get() = this == QUALIFYING || this == SPRINT_QUALIFYING

    /** True for sessions that produce a race classification. */
    val isRace: Boolean get() = this == RACE || this == SPRINT

    companion object {
        /** Maps an OpenF1 session name such as "Practice 1" or "Sprint Shootout". */
        fun fromOpenF1(name: String?): SessionKind? = when (name?.trim()?.lowercase(Locale.ROOT)) {
            "practice 1", "day 1" -> FP1
            "practice 2", "day 2" -> FP2
            "practice 3", "day 3" -> FP3
            "sprint qualifying", "sprint shootout" -> SPRINT_QUALIFYING
            "sprint" -> SPRINT
            "qualifying" -> QUALIFYING
            "race" -> RACE
            else -> null
        }
    }
}

/** One session of a race weekend with its scheduled start and an estimated end. */
data class WeekendSession(
    val kind: SessionKind,
    val start: Instant,
    val end: Instant,
) {
    /** Unique identifier for keys and reminders. */
    fun id(season: String, round: String): String = "$season-$round-${kind.name}"

    fun isLive(now: Instant): Boolean = !now.isBefore(start) && now.isBefore(end)

    fun isFinished(now: Instant): Boolean = !now.isBefore(end)
}

/** Time after the race start at which a race is treated as finished. */
val RaceCompletionDelay: Duration = Duration.ofHours(3)

/** Parses a Jolpica date and optional UTC time ("13:00:00Z") into an instant. */
fun parseJolpicaInstant(date: String?, time: String?): Instant? {
    if (date.isNullOrBlank()) return null
    val clock = time?.takeIf { it.isNotBlank() }?.removeSuffix("Z") ?: "12:00:00"
    return runCatching { LocalDateTime.parse("${date}T$clock").toInstant(ZoneOffset.UTC) }.getOrNull()
        ?: runCatching { LocalDate.parse(date).atStartOfDay().toInstant(ZoneOffset.UTC) }.getOrNull()
}

/** Race start, or null when the date is missing. */
fun Race.raceStart(): Instant? = parseJolpicaInstant(safeDate(), safeTime())

/** True once the race has started more than [RaceCompletionDelay] ago. */
fun Race.isFinished(now: Instant): Boolean {
    val start = raceStart() ?: return false
    return !now.isBefore(start.plus(RaceCompletionDelay))
}

/** Sessions of the weekend in chronological order; sessions without a date are left out. */
fun Race.weekendSessions(): List<WeekendSession> {
    val list = mutableListOf<WeekendSession>()
    fun add(kind: SessionKind, info: SessionInfo?) {
        val start = parseJolpicaInstant(info?.safeDate(), info?.safeTime()) ?: return
        list += WeekendSession(kind, start, start.plus(kind.duration))
    }
    add(SessionKind.FP1, firstPractice)
    add(SessionKind.FP2, secondPractice)
    add(SessionKind.FP3, thirdPractice)
    add(SessionKind.SPRINT_QUALIFYING, sprintQualifying)
    add(SessionKind.SPRINT, sprint)
    add(SessionKind.QUALIFYING, qualifying)
    raceStart()?.let { list += WeekendSession(SessionKind.RACE, it, it.plus(SessionKind.RACE.duration)) }
    return list.sortedBy { it.start }
}

// Gson fills declared non-null fields with null when the JSON omits them; these accessors
// read such fields safely.

@Suppress("USELESS_CAST")
fun Race.safeDate(): String? = (date as String?)?.takeIf { it.isNotBlank() }

@Suppress("USELESS_CAST")
fun Race.safeTime(): String? = (time as String?)?.takeIf { it.isNotBlank() }

@Suppress("USELESS_CAST")
fun Race.safeName(): String = (raceName as String?).orEmpty()

@Suppress("USELESS_CAST")
fun Race.safeCircuit(): Circuit? = circuit as Circuit?

@Suppress("USELESS_CAST")
fun SessionInfo.safeDate(): String? = (date as String?)?.takeIf { it.isNotBlank() }

@Suppress("USELESS_CAST")
fun SessionInfo.safeTime(): String? = (time as String?)?.takeIf { it.isNotBlank() }

@Suppress("USELESS_CAST")
fun Circuit.safeCountry(): String = ((location as com.f1tracker.data.models.Location?)?.country as String?).orEmpty()

@Suppress("USELESS_CAST")
fun Circuit.safeLocality(): String = ((location as com.f1tracker.data.models.Location?)?.locality as String?).orEmpty()

@Suppress("USELESS_CAST")
fun Circuit.safeName(): String = (circuitName as String?).orEmpty()

@Suppress("USELESS_CAST")
fun Race.countryName(): String = safeCircuit()?.safeCountry().orEmpty()

@Suppress("USELESS_CAST")
fun RaceResult.safeDriver(): Driver? = driver as Driver?

@Suppress("USELESS_CAST")
fun RaceResult.constructorName(): String = ((constructor as com.f1tracker.data.models.Constructor?)?.name as String?).orEmpty()

@Suppress("USELESS_CAST")
fun RaceResult.constructorId(): String = ((constructor as com.f1tracker.data.models.Constructor?)?.constructorId as String?).orEmpty()

@Suppress("USELESS_CAST")
fun RaceResult.safeStatus(): String = (status as String?).orEmpty()

@Suppress("USELESS_CAST")
fun RaceResult.positionInt(): Int? = (position as String?)?.toIntOrNull()

@Suppress("USELESS_CAST")
fun RaceResult.gridInt(): Int? = (grid as String?)?.toIntOrNull()

@Suppress("USELESS_CAST")
fun RaceResult.lapsInt(): Int? = (laps as String?)?.toIntOrNull()

@Suppress("USELESS_CAST")
fun RaceResult.numberInt(): Int? = (number as String?)?.toIntOrNull()

@Suppress("USELESS_CAST")
fun Driver.safeCode(): String? = (code as String?)?.takeIf { it.isNotBlank() }

@Suppress("USELESS_CAST")
fun Driver.safeGivenName(): String = (givenName as String?).orEmpty()

@Suppress("USELESS_CAST")
fun Driver.safeFamilyName(): String = (familyName as String?).orEmpty()

@Suppress("USELESS_CAST")
fun Driver.safeId(): String? = (driverId as String?)?.takeIf { it.isNotBlank() }

/** Race name in display form: upper case with "Grand Prix" on its own line. */
fun displayRaceTitle(raceName: String): String {
    val upper = raceName.trim().uppercase(Locale.ROOT)
    val suffix = "GRAND PRIX"
    return if (upper.endsWith(suffix) && upper.length > suffix.length) {
        upper.removeSuffix(suffix).trim() + "\n" + suffix
    } else {
        upper
    }
}

/** Race name without the "Grand Prix" suffix, such as "Qatar". */
fun shortRaceName(raceName: String): String =
    raceName.replace("Grand Prix", "", ignoreCase = true).trim().ifEmpty { raceName }

// Visual identity of drivers and teams.

/** Everything needed to draw a driver: names, team, colours and imagery. */
data class DriverVisual(
    val fullName: String,
    val familyName: String,
    val code: String,
    val number: Int?,
    val teamName: String,
    val teamAbbreviation: String,
    val teamColor: Color?,
    val headshotUrl: String?,
    val numberArtUrl: String?,
    /**
     * The season the driver is shown in, when it is before permanent race numbers (2014): today's
     * number art is then never used for them (see `inSeason` and `canonical` in the paddock).
     */
    val season: Int? = null,
)

/** Visual identity of a team. */
data class TeamVisual(
    val name: String,
    val abbreviation: String,
    val color: Color?,
    val logoUrl: String?,
    val carUrl: String?,
)

/** Parses a six-digit hex colour with or without a leading '#'. */
fun parseHexColor(hex: String?): Color? {
    val clean = hex?.trim()?.removePrefix("#") ?: return null
    if (clean.length != 6) return null
    val value = clean.toLongOrNull(16) ?: return null
    return Color(0xFF000000 or value)
}

private fun findDriverInfo(number: Int?, code: String?, driverId: String?, fullName: String?): DriverInfo? {
    val byName = fullName?.takeIf { it.isNotBlank() }?.let { name ->
        F1DataProvider.getAllDrivers().firstOrNull { it.fullName.equals(name, ignoreCase = true) }
    }
    // A Jolpica id identifies the driver exactly; codes and numbers are reused across eras.
    if (driverId != null) return F1DataProvider.getDriverByApiId(driverId) ?: byName
    val byCode = code?.takeIf { it.length == 3 }?.let { wanted ->
        F1DataProvider.getAllDrivers().firstOrNull { it.code.equals(wanted, ignoreCase = true) }
    }
    if (byCode != null) return byCode
    number?.let { F1DataProvider.getDriverByRacingNumber(it.toString()) }?.let { return it }
    return byName
}

private fun findTeamInfo(teamId: String?, teamName: String?): TeamInfo? {
    teamId?.let { F1DataProvider.getTeamByApiId(it) }?.let { return it }
    val name = teamName?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    return F1DataProvider.getAllTeams().firstOrNull { team ->
        team.displayName.equals(name, ignoreCase = true) ||
            team.name.equals(name, ignoreCase = true) ||
            name.contains(team.displayName, ignoreCase = true) ||
            team.name.contains(name, ignoreCase = true)
    }
}

/** Builds the team visual from a Jolpica constructor id and/or a display name. */
fun resolveTeam(teamId: String?, teamName: String?, fallbackColor: Color? = null): TeamVisual {
    val info = findTeamInfo(teamId, teamName)
    val name = info?.displayName ?: teamName?.takeIf { it.isNotBlank() } ?: teamId.orEmpty()
    return TeamVisual(
        name = name,
        abbreviation = info?.abbreviation ?: name.filter { it.isLetter() }.take(3).uppercase(Locale.ROOT),
        color = parseHexColor(info?.color) ?: fallbackColor,
        logoUrl = info?.fullLogoUrl,
        carUrl = info?.carImageUrl,
    )
}

/** Builds the driver visual from a Jolpica result row. */
fun resolveDriver(result: RaceResult): DriverVisual {
    val driver = result.safeDriver()
    return resolveDriver(
        number = result.numberInt(),
        code = driver?.safeCode(),
        driverId = driver?.safeId(),
        givenName = driver?.safeGivenName(),
        familyName = driver?.safeFamilyName(),
        teamId = result.constructorId(),
        teamName = result.constructorName(),
    )
}

/** Builds the driver visual from an OpenF1 session driver. */
fun resolveDriver(driver: SessionDriver): DriverVisual = resolveDriver(
    number = driver.driverNumber,
    code = driver.acronym,
    driverId = null,
    givenName = driver.firstName,
    familyName = driver.lastName,
    teamId = null,
    teamName = driver.teamName,
    fallbackColor = parseHexColor(driver.teamColour),
    fallbackHeadshot = driver.headshotUrl,
    fallbackFullName = driver.fullName,
)

/** Builds the driver visual from whichever identifiers are known. */
fun resolveDriver(
    number: Int?,
    code: String?,
    driverId: String?,
    givenName: String?,
    familyName: String?,
    teamId: String?,
    teamName: String?,
    fallbackColor: Color? = null,
    fallbackHeadshot: String? = null,
    fallbackFullName: String? = null,
): DriverVisual {
    val joinedName = listOfNotNull(givenName, familyName).joinToString(" ").trim()
    val info = findDriverInfo(number, code, driverId, joinedName.ifEmpty { fallbackFullName })
    val team = resolveTeam(teamId ?: info?.team.takeIf { teamName.isNullOrBlank() }, teamName, fallbackColor)
    val family = familyName?.takeIf { it.isNotBlank() } ?: info?.familyName
        ?: fallbackFullName?.substringAfterLast(' ') ?: code.orEmpty()
    val full = joinedName.ifEmpty { null } ?: info?.fullName ?: fallbackFullName ?: family
    return DriverVisual(
        fullName = full,
        familyName = family,
        code = code?.takeIf { it.isNotBlank() } ?: info?.code ?: family.take(3).uppercase(Locale.ROOT),
        number = number ?: info?.permanentNumber?.toIntOrNull(),
        teamName = team.name,
        teamAbbreviation = team.abbreviation,
        teamColor = team.color,
        headshotUrl = info?.headshotF1 ?: fallbackHeadshot,
        numberArtUrl = info?.headshotNumberUrl,
    )
}

// Countries and flags.

private val CountryIso: Map<String, String> = mapOf(
    "australia" to "au", "bahrain" to "bh", "china" to "cn", "monaco" to "mc", "spain" to "es",
    "canada" to "ca", "austria" to "at", "uk" to "gb", "united kingdom" to "gb", "great britain" to "gb",
    "hungary" to "hu", "belgium" to "be", "italy" to "it", "singapore" to "sg", "japan" to "jp",
    "usa" to "us", "united states" to "us", "mexico" to "mx", "brazil" to "br", "qatar" to "qa",
    "uae" to "ae", "united arab emirates" to "ae", "abu dhabi" to "ae", "saudi arabia" to "sa",
    "netherlands" to "nl", "azerbaijan" to "az", "malaysia" to "my", "korea" to "kr",
    "south korea" to "kr", "india" to "in", "russia" to "ru", "germany" to "de", "france" to "fr",
    "portugal" to "pt", "turkey" to "tr", "argentina" to "ar", "south africa" to "za",
    "sweden" to "se", "switzerland" to "ch", "morocco" to "ma", "thailand" to "th",
)

private val CountryDisplay: Map<String, String> = mapOf(
    "uk" to "United Kingdom",
    "usa" to "United States",
    "uae" to "United Arab Emirates",
)

/** ISO 3166 alpha-2 code for a Jolpica or OpenF1 country name, or null when unknown. */
fun countryIsoCode(country: String?): String? = country?.trim()?.lowercase(Locale.ROOT)?.let { CountryIso[it] }

/** Flag image URL for a country, or null when the country is unknown. */
fun flagImageUrl(country: String?): String? = countryIsoCode(country)?.let { "https://flagcdn.com/w80/$it.png" }

/** Full country name for display, expanding Jolpica abbreviations such as "UAE". */
fun countryDisplayName(country: String): String = CountryDisplay[country.trim().lowercase(Locale.ROOT)] ?: country

// Formatting.

private val DayTimeFormat = DateTimeFormatter.ofPattern("EEE d MMM, h:mm a", Locale.ENGLISH)
private val WeekdayTimeFormat = DateTimeFormatter.ofPattern("EEE, h:mm a", Locale.ENGLISH)
private val TimeFormat = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH)
private val DayMonthFormat = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)
private val DayMonthLongFormat = DateTimeFormatter.ofPattern("d MMMM", Locale.ENGLISH)

private fun String.lowerMeridiem(): String = replace("AM", "am").replace("PM", "pm")

/** "Sun 6 Dec, 6:30 pm" in the device time zone. */
fun formatDayTime(instant: Instant, zone: ZoneId = ZoneId.systemDefault()): String =
    DayTimeFormat.format(instant.atZone(zone)).lowerMeridiem()

/** "Sat, 4:00 pm" in the device time zone. */
fun formatWeekdayTime(instant: Instant, zone: ZoneId = ZoneId.systemDefault()): String =
    WeekdayTimeFormat.format(instant.atZone(zone)).lowerMeridiem()

/** "6:30 pm" in the device time zone. */
fun formatTime(instant: Instant, zone: ZoneId = ZoneId.systemDefault()): String =
    TimeFormat.format(instant.atZone(zone)).lowerMeridiem()

/** "29 Nov" in the device time zone. */
fun formatDayMonth(instant: Instant, zone: ZoneId = ZoneId.systemDefault()): String =
    DayMonthFormat.format(instant.atZone(zone))

/** "29 November" in the device time zone. */
fun formatDayMonthLong(instant: Instant, zone: ZoneId = ZoneId.systemDefault()): String =
    DayMonthLongFormat.format(instant.atZone(zone))

/** "4–6 Dec" or "30 Nov – 2 Dec" for a weekend, in the device time zone. */
fun formatDateRange(start: Instant, end: Instant, zone: ZoneId = ZoneId.systemDefault()): String {
    val first = start.atZone(zone).toLocalDate()
    val last = end.atZone(zone).toLocalDate()
    if (first == last) return DayMonthFormat.format(first)
    return if (first.month == last.month) {
        "${first.dayOfMonth}–${DayMonthFormat.format(last)}"
    } else {
        "${DayMonthFormat.format(first)} – ${DayMonthFormat.format(last)}"
    }
}

/** "today", "tomorrow", a weekday within the week, or a date, relative to [now]. */
fun relativeDay(instant: Instant, now: Instant, zone: ZoneId = ZoneId.systemDefault()): String {
    val day = instant.atZone(zone).toLocalDate()
    val today = now.atZone(zone).toLocalDate()
    val diff = ChronoUnit.DAYS.between(today, day)
    return when {
        diff == 0L -> "today"
        diff == 1L -> "tomorrow"
        diff in 2..6 -> DateTimeFormatter.ofPattern("EEEE", Locale.ENGLISH).format(day)
        else -> DayMonthFormat.format(day)
    }
}

/** Lap time such as "1:23.956" from seconds. */
fun formatLapTime(seconds: Double?): String? {
    if (seconds == null || seconds <= 0.0 || seconds.isNaN()) return null
    val millis = (seconds * 1000).roundToInt()
    val minutes = millis / 60_000
    val rest = millis % 60_000
    val secs = rest / 1000
    val ms = rest % 1000
    return if (minutes > 0) {
        "%d:%02d.%03d".format(Locale.ROOT, minutes, secs, ms)
    } else {
        "%d.%03d".format(Locale.ROOT, secs, ms)
    }
}

/** Race time such as "1:23:58.209" from seconds. */
fun formatRaceTime(seconds: Double?): String? {
    if (seconds == null || seconds <= 0.0 || seconds.isNaN()) return null
    val millis = (seconds * 1000).roundToInt()
    val hours = millis / 3_600_000
    val minutes = (millis / 60_000) % 60
    val secs = (millis / 1000) % 60
    val ms = millis % 1000
    return if (hours > 0) {
        "%d:%02d:%02d.%03d".format(Locale.ROOT, hours, minutes, secs, ms)
    } else {
        formatLapTime(seconds)
    }
}

/** One-decimal seconds such as "2.1". */
fun formatSeconds(seconds: Double): String = "%.1f".format(Locale.ROOT, seconds)

/** Whole number when integral, otherwise one decimal, such as "96" or "12.5". */
fun formatPoints(points: Double): String =
    if (abs(points - points.roundToInt()) < 0.001) points.roundToInt().toString() else "%.1f".format(Locale.ROOT, points)

/** Parses an OpenF1 timestamp. */
fun parseOpenF1Instant(value: String?): Instant? {
    if (value.isNullOrBlank()) return null
    return runCatching { OffsetDateTime.parse(value).toInstant() }.getOrNull()
        ?: runCatching { Instant.parse(value) }.getOrNull()
        ?: runCatching { LocalDateTime.parse(value).toInstant(ZoneOffset.UTC) }.getOrNull()
}

/** Parses an OpenF1 GMT offset such as "04:00:00" or "-05:00:00". */
fun parseGmtOffset(value: String?): ZoneOffset? {
    val raw = value?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    val negative = raw.startsWith("-")
    val parts = raw.removePrefix("-").removePrefix("+").split(":")
    val hours = parts.getOrNull(0)?.toIntOrNull() ?: return null
    val minutes = parts.getOrNull(1)?.toIntOrNull() ?: 0
    val total = hours * 3600 + minutes * 60
    return runCatching { ZoneOffset.ofTotalSeconds(if (negative) -total else total) }.getOrNull()
}

/** Kind of a session from OpenF1. */
fun OpenF1Session.kind(): SessionKind? = SessionKind.fromOpenF1(sessionName)

/** Finds the OpenF1 meeting of a Jolpica race by year, country and race date. */
suspend fun OpenF1Repository.meetingFor(race: Race): Result<OpenF1Meeting?> = run {
    @Suppress("USELESS_CAST")
    val year = race.safeDate()?.take(4)?.toIntOrNull() ?: (race.season as String?)?.toIntOrNull()
    if (year == null) {
        Result.success(null)
    } else {
        val date = race.safeDate()?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        findMeeting(year, race.countryName().ifBlank { null }, date)
    }
}

// Circuit maps.

/** Track outline points of a circuit geometry. */
fun CircuitGeometry.trackPoints(): List<Offset> = outline.map { Offset(it.x, it.y) }

/** Corner markers of a circuit geometry at their label positions. */
fun CircuitGeometry.trackCorners(): List<TrackCorner> = corners.map { TrackCorner(it.number, Offset(it.label.x, it.label.y)) }

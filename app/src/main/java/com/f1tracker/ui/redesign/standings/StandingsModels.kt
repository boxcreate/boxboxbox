package com.f1tracker.ui.redesign.standings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.compose.AsyncImagePainter
import com.f1tracker.data.local.F1DataProvider
import com.f1tracker.data.models.Constructor
import com.f1tracker.data.models.ConstructorStanding
import com.f1tracker.data.models.DriverStanding
import com.f1tracker.data.models.Race
import com.f1tracker.ui.design.BoxTheme
import com.f1tracker.ui.design.paddock.FirstPermanentNumberSeason
import com.f1tracker.ui.redesign.round.DriverVisual
import com.f1tracker.ui.redesign.round.TeamVisual
import com.f1tracker.ui.redesign.round.raceStart
import java.time.Instant

/** Minus sign used for gaps to the leader. */
internal const val MinusSign = "−"

/** Most points a driver can score in one Grand Prix. */
private const val MaxRacePoints = 25

/** Most points a driver can score in one sprint. */
private const val MaxSprintPoints = 8

/** Most points a team's two cars can score in one Grand Prix. */
private const val MaxTeamRacePoints = 25 + 18

/** Most points a team's two cars can score in one sprint. */
private const val MaxTeamSprintPoints = 8 + 7

/** One driver in the championship, resolved for display. */
@Immutable
internal data class DriverStandingRow(
    val key: String,
    val position: String,
    /** Full name as the app's own driver data spells it, such as "Kimi Antonelli". */
    val name: String,
    /** Family name, for the top three. */
    val familyName: String,
    val code: String,
    val teamName: String,
    val teamAbbreviation: String,
    val teamColor: Color?,
    val points: String,
    val pointsValue: Double,
    val winsLabel: String,
    val gap: String?,
    val headshotUrl: String?,
    val numberArtUrl: String?,
    /** Permanent race number, shown on the avatar when the headshot is missing. */
    val number: String? = null,
)

/** One constructor in the championship, resolved for display. */
@Immutable
internal data class TeamStandingRow(
    val key: String,
    val position: String,
    val name: String,
    /** Three-letter abbreviation, shown on the logo disc when the logo is missing. */
    val abbreviation: String,
    /** Family names of the team's drivers, highest scorer first. */
    val driverNames: String,
    val teamColor: Color?,
    val points: String,
    val pointsValue: Double,
    val winsLabel: String,
    val gap: String?,
    /** The team's white logo. */
    val logoUrl: String?,
    val carUrl: String?,
)

/** Grands Prix and sprints still to be scored in a season. */
internal data class RemainingRounds(val races: Int, val sprints: Int)

internal fun List<DriverStanding>.toDriverRows(season: String): List<DriverStandingRow> {
    val leaderPoints = firstOrNull()?.points?.toDoubleOrNull() ?: 0.0
    val permanentNumbers = (season.toIntOrNull() ?: Int.MAX_VALUE) >= FirstPermanentNumberSeason
    return distinctBy { it.driver.driverId }.mapIndexed { index, standing ->
        val driver = standing.driver
        val constructor = standing.constructorsOrEmpty().firstOrNull()
        val teamId = constructor?.constructorId.orEmpty()
        val driverInfo = F1DataProvider.getDriverByApiId(driver.driverId)
        val teamInfo = constructor?.let { F1DataProvider.getTeamByApiId(it.constructorId) }
        val points = standing.points.toDoubleOrNull() ?: 0.0
        val wins = standing.wins.toIntOrNull() ?: 0
        // Drivers before the 1960s have no code in the feed, which leaves the field null.
        val apiCode: String? = driver.code
        DriverStandingRow(
            key = driver.driverId,
            position = positionLabel(standing.positionText, standing.position, index),
            name = driverInfo?.fullName?.takeIf { it.isNotBlank() } ?: "${driver.givenName} ${driver.familyName}".trim(),
            familyName = driverInfo?.familyName?.takeIf { it.isNotBlank() } ?: driver.familyName,
            code = apiCode?.takeIf { it.isNotBlank() } ?: driverInfo?.code ?: driver.familyName.take(3).uppercase(),
            teamName = teamInfo?.displayName ?: constructor?.name.orEmpty(),
            teamAbbreviation = teamInfo?.abbreviation ?: constructor?.name?.take(3)?.uppercase().orEmpty(),
            teamColor = parseTeamColor(teamInfo?.color),
            points = formatPoints(points),
            pointsValue = points,
            winsLabel = winsLabel(wins),
            gap = gapLabel(leaderPoints - points, isLeader = index == 0),
            headshotUrl = if (teamId.isNotEmpty()) {
                F1DataProvider.getDriverHeadshotWithFallback(driver.driverId, driver.givenName, driver.familyName, teamId, season)
            } else {
                driverInfo?.headshotF1
            },
            // Permanent numbers began in 2014; before that a driver's number changed from year to
            // year, so an older season shows the code instead of today's number and its art.
            numberArtUrl = driverInfo?.headshotNumberUrl?.takeIf { permanentNumbers },
            number = (driver.permanentNumber?.takeIf { it.isNotBlank() } ?: driverInfo?.permanentNumber)?.takeIf { permanentNumbers },
        )
    }
}

internal fun List<ConstructorStanding>.toTeamRows(
    season: String,
    drivers: List<DriverStanding>,
): List<TeamStandingRow> {
    val leaderPoints = firstOrNull()?.points?.toDoubleOrNull() ?: 0.0
    val driversByTeam = drivers.groupBy { it.constructorsOrEmpty().firstOrNull()?.constructorId }
    return distinctBy { it.constructor.constructorId }.mapIndexed { index, standing ->
        val constructor = standing.constructor
        val teamInfo = F1DataProvider.getTeamByApiId(constructor.constructorId)
        val points = standing.points.toDoubleOrNull() ?: 0.0
        val wins = standing.wins.toIntOrNull() ?: 0
        val teamDrivers = driversByTeam[constructor.constructorId].orEmpty()
        TeamStandingRow(
            key = constructor.constructorId,
            position = positionLabel(standing.positionText, standing.position, index),
            name = teamInfo?.displayName ?: constructor.name,
            abbreviation = teamInfo?.abbreviation ?: constructor.name.filter { it.isLetter() }.take(3).uppercase(),
            driverNames = teamDrivers.joinToString(", ") {
                F1DataProvider.getDriverByApiId(it.driver.driverId)?.familyName?.takeIf { name -> name.isNotBlank() } ?: it.driver.familyName
            },
            teamColor = parseTeamColor(teamInfo?.color),
            points = formatPoints(points),
            pointsValue = points,
            winsLabel = winsLabel(wins),
            gap = gapLabel(leaderPoints - points, isLeader = index == 0),
            logoUrl = teamInfo?.fullLogoUrl ?: F1DataProvider.generateTeamLogoUrl(season, constructor.constructorId),
            carUrl = F1DataProvider.getCarImageWithFallback(constructor.constructorId, season),
        )
    }
}

/**
 * Rounds still to be scored in [season], counted after the last round with published results.
 *
 * Returns null when the schedule of [season] is not loaded and the season is not in the past.
 */
internal fun remainingRounds(season: String, schedule: List<Race>, lastResult: Race?): RemainingRounds? {
    val seasonRaces = schedule.filter { it.season == season }
    if (seasonRaces.isNotEmpty()) {
        val scoredRound = lastResult?.takeIf { it.season == season }?.round?.toIntOrNull() ?: 0
        val open = seasonRaces.filter { (it.round.toIntOrNull() ?: Int.MAX_VALUE) > scoredRound }
        return RemainingRounds(races = open.size, sprints = open.count { it.sprint != null })
    }
    val year = season.toIntOrNull() ?: return null
    return if (year < java.time.Year.now().value) RemainingRounds(0, 0) else null
}

/**
 * True when the leader cannot be caught: the lead over second place exceeds the points still
 * available, or no rounds remain.
 */
internal fun isTitleDecided(drivers: List<DriverStandingRow>, remaining: RemainingRounds?): Boolean {
    if (remaining == null || drivers.isEmpty()) return false
    if (remaining.races == 0 && remaining.sprints == 0) return drivers.first().pointsValue > 0.0
    val lead = drivers.first().pointsValue - (drivers.getOrNull(1)?.pointsValue ?: 0.0)
    val available = remaining.races * MaxRacePoints + remaining.sprints * MaxSprintPoints
    return lead > available
}

/**
 * True when the leading team cannot be caught: the lead over second place exceeds the points two
 * cars can still score, or no rounds remain.
 */
internal fun isConstructorsTitleDecided(teams: List<TeamStandingRow>, remaining: RemainingRounds?): Boolean {
    if (remaining == null || teams.isEmpty()) return false
    if (remaining.races == 0 && remaining.sprints == 0) return teams.first().pointsValue > 0.0
    val lead = teams.first().pointsValue - (teams.getOrNull(1)?.pointsValue ?: 0.0)
    val available = remaining.races * MaxTeamRacePoints + remaining.sprints * MaxTeamSprintPoints
    return lead > available
}

/**
 * One line of context for the standings of [season], such as "After round 22 of 24" or "Final
 * standings". Returns null when the progress of the season is unknown.
 */
internal fun standingsContext(season: String, schedule: List<Race>, lastResult: Race?, now: Instant = Instant.now()): String? {
    val seasonRaces = schedule.filter { it.season == season }
    if (seasonRaces.isNotEmpty()) {
        val total = seasonRaces.size
        val scored = lastResult?.takeIf { it.season == season }?.round?.toIntOrNull() ?: 0
        return when {
            scored >= total -> "Final standings"
            scored > 0 -> "After round $scored of $total"
            seasonRaces.all { race -> race.raceStart()?.isAfter(now) == true } -> "Before the first race"
            else -> null
        }
    }
    val year = season.toIntOrNull() ?: return null
    return if (year < java.time.Year.now().value) "Final standings" else null
}

/** Share of the leader's points, from 0 to 1, for the bar under a standings row. */
internal fun pointsShare(points: Double, leaderPoints: Double): Float =
    if (leaderPoints <= 0.0) 0f else (points / leaderPoints).toFloat().coerceIn(0f, 1f)

internal fun parseTeamColor(hex: String?): Color? {
    if (hex.isNullOrBlank()) return null
    return runCatching { Color(android.graphics.Color.parseColor("#" + hex.trim().removePrefix("#"))) }.getOrNull()
}

private fun formatPoints(points: Double): String =
    if (points % 1.0 == 0.0) points.toLong().toString() else String.format(java.util.Locale.US, "%.1f", points)

/*
 * The feed leaves fields out for drivers who were not classified (no position, no team, no code in
 * the early decades), and the parser then puts null into fields declared non-null. These readers
 * take them as nullable, so an old season never crashes the screen.
 */

/** The teams a driver drove for; empty when the feed lists none. */
private fun DriverStanding.constructorsOrEmpty(): List<Constructor> {
    val list: List<Constructor>? = constructors
    return list.orEmpty()
}

/** The classified position, or an en dash for a driver or team without one. */
private fun positionLabel(positionText: String?, position: String?, index: Int): String = when {
    positionText?.toIntOrNull() != null -> positionText
    position?.toIntOrNull() != null -> position
    positionText != null || position != null -> "–"
    else -> "${index + 1}"
}

private fun winsLabel(wins: Int): String = if (wins == 1) "1 win" else "$wins wins"

private fun gapLabel(gap: Double, isLeader: Boolean): String? =
    if (isLeader || gap <= 0.0) null else MinusSign + formatPoints(gap)

/**
 * This driver as a visual for the shared driver photos. A driver without a portrait is shown by
 * their race number; one without a permanent number (before 2014) by their initials, which fit a
 * photo column the way a number does, where a three-letter code would not.
 */
internal fun DriverStandingRow.toVisual(): DriverVisual = DriverVisual(
    fullName = name,
    familyName = familyName,
    code = if (number == null) monogram(name).ifBlank { code } else code,
    number = number?.toIntOrNull(),
    teamName = teamName,
    teamAbbreviation = teamAbbreviation,
    teamColor = teamColor,
    headshotUrl = headshotUrl,
    numberArtUrl = numberArtUrl,
)

/** The initials of [name], such as "FM" for "Felipe Massa". */
private fun monogram(name: String): String {
    val words = name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    if (words.isEmpty()) return ""
    return (words.first().take(1) + if (words.size > 1) words.last().take(1) else "").uppercase()
}

/** This team as a visual for the shared car photos. */
internal fun TeamStandingRow.toVisual(): TeamVisual = TeamVisual(
    name = name,
    abbreviation = abbreviation,
    color = teamColor,
    logoUrl = logoUrl,
    carUrl = carUrl,
)

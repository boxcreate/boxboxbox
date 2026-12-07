package com.f1tracker.ui.redesign.today

import androidx.compose.ui.graphics.Color
import com.f1tracker.data.local.F1DataProvider
import com.f1tracker.ui.design.components.shortTeamName
import com.f1tracker.ui.redesign.live.ChampionshipRow
import com.f1tracker.ui.redesign.live.ChampionshipUiState
import com.f1tracker.ui.redesign.round.formatPoints
import com.f1tracker.ui.redesign.round.resolveDriver
import com.f1tracker.ui.redesign.round.resolveTeam

/** One line of a championship: a driver or a team with its points. */
internal data class ChampionshipLine(
    val key: String,
    val position: Int,
    /** Family name of a driver, or a short team name. */
    val name: String,
    val points: String,
    val color: Color?,
    /** Places gained (positive) or lost against the standings before the live race. */
    val change: Int = 0,
    /** The driver's headshot, or the team's white logo. */
    val avatarUrl: String? = null,
    /** Race number or code shown on a driver's disc when the headshot is missing. */
    val avatarLabel: String = "",
)

/** One championship in the summary card: its top three, the leader's margin and imagery. */
internal data class ChampionshipSide(
    /** Top three, leader first. */
    val lines: List<ChampionshipLine>,
    /** Leader's margin over second place, such as "111"; null when unknown. */
    val lead: String?,
    val headshotUrl: String? = null,
    val numberArtUrl: String? = null,
    val carUrl: String? = null,
    /** The leading team's white logo, drawn large behind its car. */
    val logoUrl: String? = null,
)

/** What the championship section shows, with the note beside the section title. */
internal data class ChampionshipView(
    /** "After round 22", "If the race ended now" or "Provisional". */
    val note: String?,
    val drivers: ChampionshipSide?,
    val teams: ChampionshipSide?,
)

/** The official standings after the latest round. */
internal fun ChampionshipSummary.toView(): ChampionshipView {
    val drivers = drivers.takeIf { it.isNotEmpty() }?.let { entries ->
        val leader = entries.first().driver
        ChampionshipSide(
            lines = entries.map { entry ->
                ChampionshipLine(
                    key = entry.driver.code.ifBlank { entry.driver.fullName },
                    position = entry.position,
                    name = entry.driver.familyName.ifBlank { entry.driver.fullName },
                    points = entry.value ?: "0",
                    color = entry.driver.teamColor,
                    avatarUrl = entry.driver.headshotUrl,
                    avatarLabel = entry.driver.number?.toString() ?: entry.driver.code,
                )
            },
            lead = driversLead,
            headshotUrl = leader.headshotUrl,
            numberArtUrl = leader.numberArtUrl,
        )
    }
    val teams = teams.takeIf { it.isNotEmpty() }?.let { entries ->
        val leader = entries.first()
        ChampionshipSide(
            lines = entries.map { standing ->
                ChampionshipLine(
                    key = standing.team.name,
                    position = standing.position,
                    name = shortTeamName(standing.team.name),
                    points = standing.points,
                    color = standing.team.color,
                    avatarUrl = standing.team.logoUrl ?: standing.symbolUrl,
                    avatarLabel = standing.team.abbreviation,
                )
            },
            lead = teamsLead,
            carUrl = leader.team.carUrl,
            logoUrl = leader.team.logoUrl ?: leader.symbolUrl,
        )
    }
    return ChampionshipView(note = round?.let { "After round $it" }, drivers = drivers, teams = teams)
}

/**
 * The championships as they would stand if the live race or sprint ended now, from the Live
 * tab's projection. Rows are keyed by Jolpica driver and constructor ids, which identify the
 * portrait, car and logo.
 */
internal fun ChampionshipUiState.Ready.toProvisionalView(): ChampionshipView {
    val driverSide = drivers.take(3).takeIf { it.isNotEmpty() }?.let { rows ->
        val visuals = rows.map { row ->
            resolveDriver(
                number = null,
                code = row.title,
                driverId = row.key.takeUnless { it.startsWith("car-") },
                givenName = null,
                familyName = null,
                teamId = null,
                teamName = null,
                fallbackColor = row.teamColor.orNull(),
            )
        }
        ChampionshipSide(
            lines = rows.mapIndexed { index, row ->
                ChampionshipLine(
                    key = row.key,
                    position = row.rank,
                    name = visuals[index].familyName.ifBlank { row.title },
                    points = formatPoints(row.points),
                    color = row.teamColor.orNull() ?: visuals[index].teamColor,
                    change = row.rankChange,
                    avatarUrl = visuals[index].headshotUrl,
                    avatarLabel = visuals[index].number?.toString() ?: visuals[index].code,
                )
            },
            lead = leadOf(rows),
            headshotUrl = visuals.first().headshotUrl,
            numberArtUrl = visuals.first().numberArtUrl,
        )
    }
    val teamSide = teams.take(3).takeIf { it.isNotEmpty() }?.let { rows ->
        val visuals = rows.map { row -> resolveTeam(row.key, row.title, row.teamColor.orNull()) }
        val leader = visuals.first()
        ChampionshipSide(
            lines = rows.mapIndexed { index, row ->
                ChampionshipLine(
                    key = row.key,
                    position = row.rank,
                    name = shortTeamName(row.title),
                    points = formatPoints(row.points),
                    color = row.teamColor.orNull() ?: visuals[index].color,
                    change = row.rankChange,
                    avatarUrl = visuals[index].logoUrl ?: symbolUrlOf(row.key),
                    avatarLabel = visuals[index].abbreviation,
                )
            },
            lead = leadOf(rows),
            carUrl = leader.carUrl,
            logoUrl = leader.logoUrl ?: symbolUrlOf(rows.first().key),
        )
    }
    val note = if (title.startsWith("Provisional", ignoreCase = true)) "Provisional" else title
    return ChampionshipView(note = note, drivers = driverSide, teams = teamSide)
}

private fun leadOf(rows: List<ChampionshipRow>): String? {
    val first = rows.getOrNull(0)?.points ?: return null
    val second = rows.getOrNull(1)?.points ?: return null
    return formatPoints((first - second).coerceAtLeast(0.0))
}

private fun Color.orNull(): Color? = takeIf { it != Color.Unspecified }

/** The small white logo of a constructor, used when its large logo is unknown. */
private fun symbolUrlOf(teamId: String): String? =
    runCatching { F1DataProvider.getTeamByApiId(teamId)?.symbolUrl }.getOrNull()?.takeIf { it.isNotBlank() }

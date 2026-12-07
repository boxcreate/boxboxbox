package com.f1tracker.ui.redesign.live

import com.f1tracker.data.live.LapCount
import com.f1tracker.data.live.LiveSessionStatus
import com.f1tracker.data.live.LiveSessionType
import com.f1tracker.data.models.Constructor
import com.f1tracker.data.models.ConstructorStanding
import com.f1tracker.data.models.Driver
import com.f1tracker.data.models.DriverStanding
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class ChampionshipMapperTest {

    private val teams = mapOf(
        "mercedes" to "Mercedes",
        "ferrari" to "Ferrari",
        "red_bull" to "Red Bull",
        "mclaren" to "McLaren",
        "rb" to "RB F1 Team",
        "alpine" to "Alpine F1 Team",
        "haas" to "Haas F1 Team",
        "audi" to "Audi",
        "williams" to "Williams",
        "aston_martin" to "Aston Martin",
        "cadillac" to "Cadillac F1 Team",
    )

    private fun constructor(id: String) = Constructor(id, teams.getValue(id), "")

    // Standings after Qatar (round 22), as reported before the Abu Dhabi race.
    private val drivers = listOf(
        driver("ANT", "12", 427, 10, "mercedes"),
        driver("VER", "3", 316, 4, "red_bull"),
        driver("RUS", "63", 282, 3, "mercedes"),
        driver("HAM", "44", 275, 1, "ferrari"),
        driver("NOR", "1", 274, 3, "mclaren"),
        driver("LEC", "16", 256, 1, "ferrari"),
        driver("PIA", "81", 182, 0, "mclaren"),
        driver("HAD", "6", 126, 0, "red_bull"),
        driver("LAW", "30", 91, 0, "rb", "red_bull"),
        driver("GAS", "10", 52, 0, "alpine"),
        driver("LIN", "41", 38, 0, "rb"),
        driver("ALO", "14", 7, 0, "aston_martin"),
    ).mapIndexed { index, standing -> standing.copy(position = (index + 1).toString()) }

    private val constructors = listOf(
        "mercedes" to 709, "ferrari" to 531, "red_bull" to 456, "mclaren" to 456, "rb" to 116,
        "alpine" to 87, "haas" to 31, "audi" to 29, "williams" to 16, "aston_martin" to 7, "cadillac" to 0,
    ).mapIndexed { index, (id, points) ->
        ConstructorStanding((index + 1).toString(), (index + 1).toString(), points.toString(), "0", constructor(id))
    }

    private fun driver(code: String, number: String, points: Int, wins: Int, vararg teamIds: String) = DriverStanding(
        position = "",
        positionText = "",
        points = points.toString(),
        wins = wins.toString(),
        driver = Driver(code.lowercase(), number, code, code, code),
        constructors = teamIds.map(::constructor),
    )

    private fun car(position: Int, number: String, code: String, team: String, out: Boolean = false) =
        ChampionshipCar(number, code, position, out, team, "27F4D2")

    // Hypothetical running order; the Live screen feeds the real one.
    private val cars = listOf(
        car(1, "63", "RUS", "Mercedes"),
        car(2, "12", "ANT", "Mercedes"),
        car(3, "3", "VER", "Red Bull Racing"),
        car(4, "1", "NOR", "McLaren"),
        car(5, "16", "LEC", "Ferrari"),
        car(6, "44", "HAM", "Ferrari"),
        car(7, "81", "PIA", "McLaren"),
        car(8, "6", "HAD", "Red Bull Racing"),
        car(9, "10", "GAS", "Alpine"),
        car(10, "30", "LAW", "Racing Bulls"),
        car(11, "41", "LIN", "Racing Bulls"),
        car(12, "14", "ALO", "Aston Martin", out = true),
    )

    private val live = ChampionshipLive(LiveSessionType.RACE, LiveSessionStatus.STARTED, LapCount(18, 58), cars)

    @Test
    fun projectsDriversAndConstructorsFromTheRunningOrder() {
        val base = ChampionshipBase(drivers, constructors, includesSession = false)
        val state = ChampionshipMapper.state(ChampionshipBaseLoad.Loaded(base), live) as ChampionshipUiState.Ready
        println(render(state))

        assertEquals("If the race ended now", state.title)
        assertEquals("After lap 17 of 58", state.subtitle)
        val top = state.drivers.take(6).map { it.title to it.points.toInt() }
        assertEquals(listOf("ANT" to 445, "VER" to 331, "RUS" to 307, "NOR" to 286, "HAM" to 283, "LEC" to 266), top)
        val nor = state.drivers.first { it.title == "NOR" }
        assertEquals(1, nor.rankChange)
        assertEquals("P4 now", nor.sessionStatus)
        assertEquals(12.0, nor.sessionPoints)
        val ham = state.drivers.first { it.title == "HAM" }
        assertEquals(-1, ham.rankChange)
        assertEquals("3 pts to P4", ham.fightNote)
        assertEquals("Out", state.drivers.first { it.title == "ALO" }.sessionStatus)

        val teamPoints = state.teams.associate { it.key to it.points.toInt() }
        assertEquals(752, teamPoints["mercedes"])
        assertEquals(549, teamPoints["ferrari"])
        assertEquals(475, teamPoints["red_bull"])
        assertEquals(474, teamPoints["mclaren"])
        assertEquals(117, teamPoints["rb"])
        assertEquals(89, teamPoints["alpine"])
        val mclaren = state.teams.first { it.key == "mclaren" }
        assertEquals("1 pt to P3", mclaren.fightNote)
        assertEquals("P4 and P7 now", mclaren.sessionStatus)
        assertEquals("McLaren", mclaren.title)
        assertEquals("Racing Bulls", state.teams.first { it.key == "rb" }.title)
        assertEquals("Haas", state.teams.first { it.key == "haas" }.title)
        assertEquals("Out", state.teams.first { it.key == "aston_martin" }.sessionStatus)
    }

    @Test
    fun officialStandingsAddNoLivePoints() {
        val base = ChampionshipBase(drivers, constructors, includesSession = true)
        val state = ChampionshipMapper.state(ChampionshipBaseLoad.Loaded(base), live) as ChampionshipUiState.Ready
        assertTrue(state.official)
        assertEquals(427, state.drivers.first().points.toInt())
        assertNull(state.drivers.first().sessionPoints)
        assertTrue(state.drivers.all { it.rankChange == 0 })
    }

    @Test
    fun quietNoticeOutsideRacesAndBeforeLightsOut() {
        val base = ChampionshipBaseLoad.Loaded(ChampionshipBase(drivers, constructors, includesSession = false))
        val qualifying = live.copy(sessionType = LiveSessionType.QUALIFYING)
        assertTrue(ChampionshipMapper.state(base, qualifying) is ChampionshipUiState.Notice)
        val grid = live.copy(status = LiveSessionStatus.INACTIVE, lap = null)
        assertEquals("Waiting for lights out", (ChampionshipMapper.state(base, grid) as ChampionshipUiState.Notice).title)
        assertTrue(ChampionshipMapper.state(ChampionshipBaseLoad.Failed, live) is ChampionshipUiState.Error)
    }

    @Test
    fun baseIncludesSessionOnlyWhenTheRoundHasResults() {
        assertFalse(standingsIncludeSession(23, 22, LocalDate.parse("2026-11-29"), LocalDate.parse("2026-12-06"), false))
        assertTrue(standingsIncludeSession(23, 23, LocalDate.parse("2026-12-06"), LocalDate.parse("2026-12-06"), false))
        assertFalse(standingsIncludeSession(null, 22, LocalDate.parse("2026-11-29"), LocalDate.parse("2026-12-06"), false))
        assertTrue(standingsIncludeSession(5, 4, null, null, sprintResultsExist = true))
    }

    @Test
    fun matchesLiveTeamNames() {
        assertTrue(teamMatches("Racing Bulls", constructor("rb")))
        assertFalse(teamMatches("Racing Bulls", constructor("red_bull")))
        assertTrue(teamMatches("Red Bull Racing", constructor("red_bull")))
        assertFalse(teamMatches("Red Bull Racing", constructor("rb")))
        assertTrue(teamMatches("Haas F1 Team", constructor("haas")))
        assertTrue(teamMatches("Aston Martin", constructor("aston_martin")))
    }

    private fun render(state: ChampionshipUiState.Ready): String = buildString {
        appendLine(state.title + " / " + state.subtitle)
        for (rows in listOf(state.drivers, state.teams)) {
            for (row in rows) {
                appendLine(
                    listOf(
                        row.rank.toString(),
                        if (row.rankChange > 0) "up ${row.rankChange}" else if (row.rankChange < 0) "down ${-row.rankChange}" else "-",
                        row.title,
                        row.sessionStatus.orEmpty(),
                        formatPoints(row.points),
                        row.sessionPoints?.let { "+" + formatPoints(it) }.orEmpty(),
                        row.fightNote.orEmpty(),
                    ).joinToString(" | "),
                )
            }
            appendLine()
        }
    }
}

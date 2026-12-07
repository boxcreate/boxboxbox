package com.f1tracker.ui.redesign.round

import com.f1tracker.data.models.Constructor
import com.f1tracker.data.models.Driver
import com.f1tracker.data.models.RaceResult
import com.f1tracker.data.models.Time
import com.f1tracker.data.openf1.OpenF1Driver
import com.f1tracker.data.openf1.OpenF1SessionResult
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SprintTabsTest {

    // Sprint qualifying.

    /** OpenF1 `/session_result` of a qualifying session: one duration per part, null once knocked out. */
    private val sprintQualifyingJson = """
        [
          {"position":1,"driver_number":63,"number_of_laps":12,"dnf":false,"dns":false,"dsq":false,"duration":[91.512,90.877,90.104],"gap_to_leader":[0.2,0.1,0]},
          {"position":2,"driver_number":16,"number_of_laps":12,"dnf":false,"dns":false,"dsq":false,"duration":[91.420,90.950,90.312],"gap_to_leader":[0.1,0.2,0.208]},
          {"position":3,"driver_number":1,"number_of_laps":9,"dnf":false,"dns":false,"dsq":false,"duration":[91.800,91.050,null],"gap_to_leader":[0.5,0.3,null]},
          {"position":4,"driver_number":44,"number_of_laps":6,"dnf":false,"dns":false,"dsq":false,"duration":[91.950,null,null],"gap_to_leader":[0.6,null,null]},
          {"position":5,"driver_number":27,"number_of_laps":2,"dnf":false,"dns":false,"dsq":false,"duration":[null,null,null],"gap_to_leader":[null,null,null]}
        ]
    """.trimIndent()

    private val driversJson = """
        [
          {"driver_number":63,"name_acronym":"RUS","first_name":"George","last_name":"Russell","team_name":"Mercedes","team_colour":"27F4D2"},
          {"driver_number":16,"name_acronym":"LEC","first_name":"Charles","last_name":"Leclerc","team_name":"Ferrari","team_colour":"E8002D"},
          {"driver_number":1,"name_acronym":"NOR","first_name":"Lando","last_name":"Norris","team_name":"McLaren","team_colour":"FF8000"},
          {"driver_number":44,"name_acronym":"HAM","first_name":"Lewis","last_name":"Hamilton","team_name":"Ferrari","team_colour":"E8002D"}
        ]
    """.trimIndent()

    private fun sprintQualifyingGroups(): List<QualifyingGroup> {
        val gson = Gson()
        val results: List<OpenF1SessionResult> =
            gson.fromJson(sprintQualifyingJson, object : TypeToken<List<OpenF1SessionResult>>() {}.type)
        val drivers: List<OpenF1Driver> = gson.fromJson(driversJson, object : TypeToken<List<OpenF1Driver>>() {}.type)
        return RoundViewModel.groupOpenF1Qualifying(results, drivers, prefix = "SQ")
    }

    @Test
    fun sprintQualifyingIsGroupedByKnockoutPart() {
        val groups = sprintQualifyingGroups()
        assertEquals(listOf("SQ3", "Knocked out in SQ2", "Knocked out in SQ1"), groups.map { it.title })
        assertEquals(listOf("Gap to pole", "Gap to SQ3", "Gap to SQ2"), groups.map { it.gapLabel })
        assertEquals(listOf(2, 1, 2), groups.map { it.rows.size })
    }

    @Test
    fun sprintQualifyingRowsCarryTimesGapsAndPole() {
        val groups = sprintQualifyingGroups()
        val pole = groups[0].rows[0]
        assertEquals("Russell", pole.driver.familyName)
        assertEquals("1:30.104", pole.best)
        assertEquals("SQ1 1:31.512  ·  SQ2 1:30.877", pole.earlierParts)
        assertTrue(pole.pole)
        assertEquals("+0.208", groups[0].rows[1].gap)

        // Norris reached SQ2; his gap is to the slowest SQ2 time that progressed (1:30.950).
        val knockedOut = groups[1].rows.single()
        assertEquals("1:31.050", knockedOut.best)
        assertEquals("+0.100", knockedOut.gap)
    }

    @Test
    fun sprintQualifyingDriverWithoutTimeHasNoBestAndFallsBackToTheNumber() {
        val noTime = sprintQualifyingGroups()[2].rows.last()
        assertEquals(5, noTime.position)
        assertNull(noTime.best)
        assertEquals(27, noTime.driver.number)
    }

    // Sprint classification.

    private fun sprintRow(
        position: String,
        positionText: String,
        code: String,
        id: String,
        grid: String,
        laps: String,
        status: String,
        time: String?,
    ) = RaceResult(
        number = "0",
        position = position,
        positionText = positionText,
        points = "0",
        driver = Driver(id, null, code, code, code),
        constructor = Constructor("mercedes", "Mercedes", "German"),
        grid = grid,
        laps = laps,
        status = status,
        time = time?.let { Time(it) },
        fastestLap = null,
    )

    @Test
    fun sprintClassificationKeepsLappedAndNonClassifiedDrivers() {
        // Shapes of the 2026 Miami (round 4) and Canadian (round 5) sprints on Jolpica.
        val rows = RoundViewModel.classify(
            season = "2026",
            raceName = "Canadian Grand Prix",
            results = listOf(
                sprintRow("1", "1", "RUS", "russell", "1", "23", "Finished", "28:50.951"),
                sprintRow("2", "2", "NOR", "norris", "3", "23", "Finished", "+1.272"),
                sprintRow("3", "3", "HAD", "hadjar", "8", "20", "Lapped", "+18.135"),
                sprintRow("4", "R", "ALO", "alonso", "15", "15", "Retired", null),
                sprintRow("5", "W", "HUL", "hulkenberg", "12", "0", "Did not start", null),
                sprintRow("6", "D", "BOR", "bortoleto", "11", "23", "Disqualified", null),
            ),
        ).rows
        assertEquals("28:50.951", rows[0].gap)
        assertEquals("+3 laps", rows[2].gap)
        assertEquals(ResultStatus.Classified, rows[2].status)
        assertEquals(ResultStatus.Retired, rows[3].status)
        assertEquals(15, rows[3].lapsCompleted)
        assertEquals(ResultStatus.DidNotStart, rows[4].status)
        assertEquals(ResultStatus.Disqualified, rows[5].status)
    }

    // Tabs.

    @Test
    fun sprintWeekendsAddSprintTabsInOrder() {
        assertEquals(
            listOf(RoundTab.RACE, RoundTab.SPRINT, RoundTab.QUALIFYING, RoundTab.SPRINT_QUALIFYING, RoundTab.STORY, RoundTab.HIGHLIGHTS),
            roundTabs(sprintWeekend = true),
        )
        assertEquals(
            listOf(RoundTab.RACE, RoundTab.QUALIFYING, RoundTab.STORY, RoundTab.HIGHLIGHTS),
            roundTabs(sprintWeekend = false),
        )
    }
}

package com.f1tracker.ui.redesign.today.lab

import com.f1tracker.ui.redesign.today.LastRaceSummary

import com.f1tracker.ui.redesign.today.toView

import com.f1tracker.ui.redesign.today.TeamStanding

import com.f1tracker.ui.redesign.today.ChampionshipSummary

import com.f1tracker.ui.redesign.today.ChampionshipView

import com.f1tracker.data.live.LapCount
import com.f1tracker.data.local.F1DataProvider
import com.f1tracker.ui.design.components.WeatherCondition
import com.f1tracker.ui.redesign.round.DriverVisual
import com.f1tracker.ui.redesign.round.LoadState
import com.f1tracker.ui.redesign.round.PodiumEntry
import com.f1tracker.ui.redesign.round.SessionKind
import com.f1tracker.ui.redesign.round.WeekendSession
import com.f1tracker.ui.redesign.round.resolveDriver
import com.f1tracker.ui.redesign.round.resolveTeam
import com.f1tracker.ui.redesign.today.FeaturedRadio
import com.f1tracker.ui.redesign.today.FinaleSummary
import com.f1tracker.ui.redesign.today.LiveExtras
import com.f1tracker.ui.redesign.today.LiveLeader
import com.f1tracker.ui.redesign.today.LiveTop
import com.f1tracker.ui.redesign.today.SeasonOpener
import com.f1tracker.ui.redesign.today.SessionForecast
import com.f1tracker.ui.redesign.today.SessionTop
import com.f1tracker.ui.redesign.today.TodayMode
import com.f1tracker.ui.redesign.today.TodayRace
import java.time.Duration
import java.time.Instant

/** What a recorded state replaces in Home's content; everything else stays real. */
internal class LabFixture(
    val mode: TodayMode,
    /** The moment the state shows; the screen's clock runs on from it. */
    val baseNow: Instant,
    val liveTop: LiveTop?,
    val liveExtras: LiveExtras?,
    val finishedTop: LiveTop?,
    val weekendTops: Map<SessionKind, LoadState<SessionTop>>,
    val forecast: Map<SessionKind, SessionForecast>,
    val radio: FeaturedRadio,
    val finale: FinaleSummary?,
    /** Standings that replace the real ones; null keeps the real standings. */
    val championship: ChampionshipView? = null,
    /** Last race that replaces the real one; null keeps the real last race. */
    val lastRace: LastRaceSummary? = null,
)

/**
 * Recorded moments of the 2026 Abu Dhabi Grand Prix weekend, taken from the live timing feed of
 * the race on 6 December 2026, for the design lab. The standings, last race, Latest and Fantasy
 * blocks stay real.
 */
internal object HomeFixtures {

    /**
     * The 2027 calendar (24 rounds, announced 16 September 2026; crash.net's table, matching
     * formula1.com), for checking the race card with every host's flag. Race days are set at
     * 12:00 UTC: only the dates are shown.
     */
    val calendar2027: List<SeasonOpener> = listOf(
        "Bahrain Grand Prix" to "Bahrain" to "2027-03-14",
        "Saudi Arabian Grand Prix" to "Saudi Arabia" to "2027-03-21",
        "Australian Grand Prix" to "Australia" to "2027-04-04",
        "Japanese Grand Prix" to "Japan" to "2027-04-11",
        "Chinese Grand Prix" to "China" to "2027-04-18",
        "Miami Grand Prix" to "USA" to "2027-05-02",
        "Canadian Grand Prix" to "Canada" to "2027-05-23",
        "Monaco Grand Prix" to "Monaco" to "2027-06-06",
        "Portuguese Grand Prix" to "Portugal" to "2027-06-20",
        "British Grand Prix" to "UK" to "2027-07-04",
        "Austrian Grand Prix" to "Austria" to "2027-07-11",
        "Belgian Grand Prix" to "Belgium" to "2027-07-25",
        "Hungarian Grand Prix" to "Hungary" to "2027-08-01",
        "Italian Grand Prix" to "Italy" to "2027-09-05",
        "Spanish Grand Prix" to "Spain" to "2027-09-12",
        "Azerbaijan Grand Prix" to "Azerbaijan" to "2027-09-26",
        "Turkish Grand Prix" to "Turkey" to "2027-10-03",
        "Singapore Grand Prix" to "Singapore" to "2027-10-10",
        "United States Grand Prix" to "USA" to "2027-10-24",
        "Mexico City Grand Prix" to "Mexico" to "2027-10-31",
        "São Paulo Grand Prix" to "Brazil" to "2027-11-07",
        "Las Vegas Grand Prix" to "USA" to "2027-11-20",
        "Qatar Grand Prix" to "Qatar" to "2027-12-05",
        "Abu Dhabi Grand Prix" to "UAE" to "2027-12-12",
    ).mapIndexed { index, (nameCountry, date) ->
        SeasonOpener(
            season = "2027",
            round = (index + 1).toString(),
            raceName = nameCountry.first,
            country = nameCountry.second,
            start = Instant.parse("${date}T12:00:00Z"),
            totalRounds = 24,
        )
    }

    /** The moment the race card gallery is seen from: the day after the 2026 finale. */
    val galleryNow: Instant = Instant.parse("2026-12-07T06:30:00Z")

    /** Yas Marina's circuit key, from the race's SessionInfo. */
    const val CIRCUIT_KEY = 70
    const val YEAR = 2026

    private val raceStart: Instant = Instant.parse("2026-12-06T13:00:00Z")

    /** The race's chequered flag, from the feed's SessionStatus. */
    private val raceFlag: Instant = Instant.parse("2026-12-06T14:31:08Z")

    private fun session(kind: SessionKind, start: String): WeekendSession {
        val begin = Instant.parse(start)
        return WeekendSession(kind, begin, begin.plus(kind.duration))
    }

    private val sessions = listOf(
        session(SessionKind.FP1, "2026-12-04T09:30:00Z"),
        session(SessionKind.FP2, "2026-12-04T13:00:00Z"),
        session(SessionKind.FP3, "2026-12-05T10:30:00Z"),
        session(SessionKind.QUALIFYING, "2026-12-05T14:00:00Z"),
        session(SessionKind.RACE, "2026-12-06T13:00:00Z"),
    )

    private fun abuDhabi(sessions: List<WeekendSession>) = TodayRace(
        season = "2026",
        round = "23",
        totalRounds = 23,
        raceName = "Abu Dhabi Grand Prix",
        circuitName = "Yas Marina Circuit",
        country = "UAE",
        sessions = sessions,
    )

    private fun driver(number: Int, code: String, given: String, family: String, teamId: String, teamName: String): DriverVisual =
        resolveDriver(
            number = number,
            code = code,
            driverId = null,
            givenName = given,
            familyName = family,
            teamId = teamId,
            teamName = teamName,
        )

    private val ver get() = driver(3, "VER", "Max", "Verstappen", "red_bull", "Red Bull Racing")
    private val had get() = driver(6, "HAD", "Isack", "Hadjar", "red_bull", "Red Bull Racing")
    private val ant get() = driver(12, "ANT", "Kimi", "Antonelli", "mercedes", "Mercedes")
    private val rus get() = driver(63, "RUS", "George", "Russell", "mercedes", "Mercedes")
    private val pia get() = driver(81, "PIA", "Oscar", "Piastri", "mclaren", "McLaren")
    private val nor get() = driver(1, "NOR", "Lando", "Norris", "mclaren", "McLaren")
    private val lec get() = driver(16, "LEC", "Charles", "Leclerc", "ferrari", "Ferrari")
    private val ham get() = driver(44, "HAM", "Lewis", "Hamilton", "ferrari", "Ferrari")

    private fun leader(position: Int, visual: DriverVisual, teamApiId: String, gap: String?) = LiveLeader(
        position = position,
        code = visual.code,
        lastName = visual.familyName,
        teamColor = visual.teamColor,
        logoUrl = runCatching { F1DataProvider.getTeamByApiId(teamApiId)?.symbolUrl }.getOrNull()?.takeIf { it.isNotBlank() },
        gap = gap,
        retired = false,
        visual = visual,
    )

    private val qualifying get() = SessionTop(
        entries = listOf(PodiumEntry(had, 1, "P1"), PodiumEntry(ant, 2, "P2"), PodiumEntry(rus, 3, "P3")),
        meta = "Pole 1:23.956",
    )

    /** Practice results from OpenF1 (meeting 1302): the fastest three and the best lap. */
    private val practice get() = mapOf(
        SessionKind.FP1 to LoadState.Ready(
            SessionTop(listOf(PodiumEntry(ver, 1, "P1"), PodiumEntry(lec, 2, "P2"), PodiumEntry(ham, 3, "P3")), "Fastest 1:26.381"),
        ),
        SessionKind.FP2 to LoadState.Ready(
            SessionTop(listOf(PodiumEntry(nor, 1, "P1"), PodiumEntry(ver, 2, "P2"), PodiumEntry(rus, 3, "P3")), "Fastest 1:25.178"),
        ),
        SessionKind.FP3 to LoadState.Ready(
            SessionTop(listOf(PodiumEntry(nor, 1, "P1"), PodiumEntry(rus, 2, "P2"), PodiumEntry(pia, 3, "P3")), "Fastest 1:24.902"),
        ),
    )

    /**
     * Final 2026 standings as published after the Abu Dhabi Grand Prix (Jolpica): drivers
     * Antonelli 442, Verstappen 341, Russell 292; teams Mercedes 734, Ferrari 545, McLaren 486.
     */
    private val finalStandings: ChampionshipView
        get() = ChampionshipSummary(
            round = "23",
            drivers = listOf(PodiumEntry(ant, 1, "442"), PodiumEntry(ver, 2, "341"), PodiumEntry(rus, 3, "292")),
            teams = listOf(
                TeamStanding(1, resolveTeam("mercedes", "Mercedes"), "734", symbolOf("mercedes")),
                TeamStanding(2, resolveTeam("ferrari", "Ferrari"), "545", symbolOf("ferrari")),
                TeamStanding(3, resolveTeam("mclaren", "McLaren"), "486", symbolOf("mclaren")),
            ),
            driversLead = "101",
            teamsLead = "189",
        ).toView()

    private fun symbolOf(teamApiId: String): String? =
        runCatching { F1DataProvider.getTeamByApiId(teamApiId)?.symbolUrl }.getOrNull()?.takeIf { it.isNotBlank() }

    private val raceForecast = mapOf(SessionKind.RACE to SessionForecast(25, 0, WeatherCondition.Clear))

    /** Verstappen on the radio just after taking the chequered flag in Abu Dhabi. */
    private val radio get() = FeaturedRadio(
        url = "https://livetiming.formula1.com/static/2026/2026-12-06_Abu_Dhabi_Grand_Prix/2026-12-06_Race/TeamRadio/VER_3_20261206_183212.mp3",
        driver = ver,
        context = "After winning in Abu Dhabi",
        season = "2026",
        round = "23",
    )

    /** The content [state] shows, or null for real data. [realTops] is kept for future use. */
    @Suppress("UNUSED_PARAMETER")
    fun build(state: HomeLabState, realTops: Map<SessionKind, LoadState<SessionTop>>): LabFixture? {
        val beforeRace: Map<SessionKind, LoadState<SessionTop>> = practice + (SessionKind.QUALIFYING to LoadState.Ready(qualifying))
        return when (state) {
            HomeLabState.Real, HomeLabState.RaceCards -> null
            HomeLabState.RaceDay -> LabFixture(
                mode = TodayMode.Weekend(abuDhabi(sessions)),
                // 2 h 14 min 36 s before lights out.
                baseNow = raceStart.minus(Duration.ofSeconds(2 * 3600 + 14 * 60 + 36)),
                liveTop = null,
                liveExtras = null,
                finishedTop = null,
                weekendTops = beforeRace,
                forecast = raceForecast,
                radio = radio,
                finale = null,
            )
            HomeLabState.Live -> LabFixture(
                mode = TodayMode.Weekend(abuDhabi(sessions)),
                baseNow = Instant.parse("2026-12-06T13:52:00Z"),
                // Lap 30 of 58 as the feed had it: gaps to the leader.
                liveTop = LiveTop(
                    leaders = listOf(
                        leader(1, pia, "mclaren", null),
                        leader(2, nor, "mclaren", "+5.302"),
                        leader(3, ant, "mercedes", "+8.824"),
                    ),
                    lap = LapCount(30, 58),
                    raceLike = true,
                ),
                liveExtras = LiveExtras(
                    trackStatus = "Track clear",
                    trackClear = true,
                    overtakeEnabled = true,
                    fastestLapCode = "RUS",
                    fastestLapTime = "1:28.445",
                ),
                finishedTop = null,
                weekendTops = beforeRace,
                forecast = raceForecast,
                radio = radio,
                finale = null,
            )
            HomeLabState.Flag -> {
                val ended = sessions.map { if (it.kind == SessionKind.RACE) it.copy(end = raceFlag) else it }
                val podium = listOf(
                    leader(1, ver, "red_bull", null),
                    leader(2, pia, "mclaren", "+1.672"),
                    leader(3, ant, "mercedes", "+2.315"),
                )
                LabFixture(
                    mode = TodayMode.Weekend(abuDhabi(ended)),
                    baseNow = raceFlag.plus(Duration.ofMinutes(5)),
                    liveTop = null,
                    liveExtras = null,
                    finishedTop = LiveTop(leaders = podium, lap = null, raceLike = true, finished = true),
                    weekendTops = beforeRace + (
                        SessionKind.RACE to LoadState.Ready(
                            SessionTop(
                                entries = listOf(PodiumEntry(ver, 1, "P1"), PodiumEntry(pia, 2, "P2"), PodiumEntry(ant, 3, "P3")),
                                meta = "Provisional",
                            ),
                        )
                    ),
                    forecast = raceForecast,
                    radio = radio,
                    finale = null,
                )
            }
            HomeLabState.SeasonOver -> LabFixture(
                mode = TodayMode.OffSeason(season = "2026", nextSeason = "2027"),
                baseNow = Instant.parse("2026-12-07T06:30:00Z"),
                liveTop = null,
                liveExtras = null,
                finishedTop = null,
                weekendTops = emptyMap(),
                forecast = emptyMap(),
                radio = radio,
                // Final standings: round 22 plus the provisional Abu Dhabi result.
                finale = FinaleSummary(
                    season = "2026",
                    champion = ant,
                    points = "442",
                    wins = "10",
                    margin = "+101",
                    runnerUp = "Verstappen",
                    constructor = resolveTeam("mercedes", "Mercedes"),
                    constructorPoints = "734",
                    nextSeason = "2027",
                    opener = SeasonOpener(
                        season = "2027",
                        round = "1",
                        raceName = "Bahrain Grand Prix",
                        country = "Bahrain",
                        start = Instant.parse("2027-03-14T15:00:00Z"),
                        totalRounds = 24,
                    ),
                ),
                championship = finalStandings,
                // The official Abu Dhabi result (OpenF1 session 11436).
                lastRace = LastRaceSummary(
                    season = "2026",
                    round = "23",
                    raceName = "Abu Dhabi Grand Prix",
                    country = "UAE",
                    date = raceStart,
                    podium = listOf(PodiumEntry(ver, 1, "1:27:36.635"), PodiumEntry(pia, 2, "+1.672"), PodiumEntry(ant, 3, "+2.315")),
                ),
            )
        }
    }
}

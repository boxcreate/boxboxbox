package com.f1tracker.ui.games.strategy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class StrategyRaceTest {

    /** Runs [setup] from [start], asking [calls] before every lap. */
    private fun race(setup: RaceSetup, start: Compound, calls: (StrategyRace) -> Unit = {}): RaceResult {
        val race = StrategyRace(setup, start)
        while (!race.finished) {
            calls(race)
            race.runLap()
        }
        return race.result()
    }

    /** One stop at the end of [lap] onto [compound]. */
    private fun stopAt(lap: Int, compound: Compound): (StrategyRace) -> Unit = { race ->
        if (race.runningLap == lap) race.boxCall = compound
    }

    private fun seeds(count: Int, filter: (RaceSetup) -> Boolean): List<RaceSetup> =
        generateSequence(0L) { it + 1 }
            .map { RaceSetup.create(10_000L + it * 7_919L) }
            .filter(filter)
            .take(count)
            .toList()

    private val dry: (RaceSetup) -> Boolean = { !it.weather.rains && it.safetyCars.isEmpty() }

    @Test
    fun `the same day always gives the same race`() {
        val day = LocalDate.of(2026, 12, 7)
        val a = RaceSetup.forDay(day)
        val b = RaceSetup.forDay(day)
        assertEquals(a.circuit.key, b.circuit.key)
        assertEquals(a.grid.map { it.code }, b.grid.map { it.code })
        assertEquals(a.playerSlot, b.playerSlot)
        assertEquals(a.weather.wetness.toList(), b.weather.wetness.toList())
        assertEquals(a.safetyCars, b.safetyCars)

        val calls = stopAt(a.laps / 2, Compound.Hard)
        val first = race(a, Compound.Medium, calls)
        val second = race(b, Compound.Medium, calls)
        assertEquals(first.scoreMillis, second.scoreMillis)
        assertEquals(first.classification.map { it.entrant.code to it.time }, second.classification.map { it.entrant.code to it.time })
    }

    @Test
    fun `different days give different races`() {
        val days = (0L until 30L).map { RaceSetup.forDay(LocalDate.of(2027, 1, 1).plusDays(it)) }
        assertTrue(days.map { it.circuit.key }.toSet().size >= 6)
        assertTrue(days.map { it.playerSlot }.toSet().size >= 4)
        assertTrue(days.all { it.playerSlot in 6..12 })
        assertTrue(days.all { it.laps in 20..26 && it.circuit.pitLoss in 18.0..24.0 && it.circuit.baseLap in 78.0..100.0 })
        assertTrue(days.all { it.grid.size == 20 && it.grid.count { entrant -> entrant.isPlayer } == 1 })
    }

    @Test
    fun `a sensible one stop beats staying out on worn softs`() {
        for (setup in seeds(25, dry)) {
            // Off the softs as late as lets the hards reach the flag before their cliff.
            val stop = (setup.laps - (setup.tyreLife(Compound.Hard) * 0.95).toInt()).coerceIn(2, setup.tyreLife(Compound.Soft).toInt())
            val oneStop = race(setup, Compound.Soft, stopAt(stop, Compound.Hard))
            val stayOut = race(setup, Compound.Soft)
            assertTrue(
                "one stop ${oneStop.player.time} vs staying out ${stayOut.player.time} at ${setup.circuit.key}",
                oneStop.player.time < stayOut.player.time - 30.0,
            )
            assertTrue(oneStop.player.position < stayOut.player.position)
        }
    }

    @Test
    fun `switching to intermediates on time in the rain gains places`() {
        val rainy = seeds(20) { it.weather.rains && (it.weather.rainFrom ?: 99) <= it.laps - 6 && it.weather.wetness.max() >= 0.4 }
        var gained = 0
        var faster = 0
        for (setup in rainy) {
            val dryPlan = stopAt(setup.laps / 2, Compound.Hard)
            val ignoring = race(setup, Compound.Medium, dryPlan)
            val reacting = race(setup, Compound.Medium) { race ->
                val w = race.wetness
                val car = race.player
                val left = race.laps - race.runningLap
                when {
                    left <= 0 -> Unit
                    car.compound.dry && w >= StrategyRace.Crossover -> race.boxCall = Compound.Intermediate
                    !car.compound.dry && w < StrategyRace.Crossover -> race.boxCall = Compound.Medium
                    car.compound.dry && car.stops == 0 && race.runningLap == setup.laps / 2 -> race.boxCall = Compound.Hard
                }
            }
            if (reacting.player.time < ignoring.player.time) faster++
            if (reacting.player.position < ignoring.player.position) gained++
        }
        // A short shower can make staying out the braver, better call; a real rain race never.
        assertTrue("faster in $faster of ${rainy.size} wet races", faster >= rainy.size * 0.8)
        assertTrue("gained places in $gained of ${rainy.size} wet races", gained >= rainy.size * 0.8)
    }

    @Test
    fun `the rule of two dry compounds costs ten seconds`() {
        val setup = seeds(1, dry).first()
        val noStop = race(setup, Compound.Hard)
        assertEquals(StrategyRace.RulePenalty, noStop.player.penalty, 0.0)
        val oneStop = race(setup, Compound.Hard, stopAt(setup.laps - 6, Compound.Soft))
        assertEquals(0.0, oneStop.player.penalty, 0.0)
        val sameCompound = race(setup, Compound.Medium, stopAt(setup.laps / 2, Compound.Medium))
        assertEquals(StrategyRace.RulePenalty, sameCompound.player.penalty, 0.0)
        // The penalty is in the race time the board scores.
        assertEquals(noStop.player.time * 1000, noStop.scoreMillis.toDouble(), 1.0)
    }

    @Test
    fun `saving one set of hards through the race does not pay`() {
        val races = seeds(30, dry)
        var beaten = 0
        var gained = 0
        for (setup in races) {
            val nursed = race(setup, Compound.Hard) { it.mode = PaceMode.Save }
            val mediumLife = setup.tyreLife(Compound.Medium).toInt()
            val oneStop = (mediumLife - 4..mediumLife).minOf { lap -> race(setup, Compound.Medium, stopAt(lap, Compound.Hard)).player.time }
            if (oneStop < nursed.player.time) beaten++
            gained += setup.playerSlot - nursed.player.position
        }
        assertTrue("a one stop beat the nursed hards in $beaten of ${races.size}", beaten >= races.size * 0.9)
        assertTrue("nursed hards gained ${gained.toDouble() / races.size} places on average", gained.toDouble() / races.size <= 1.0)
    }

    @Test
    fun `wet tyres lift the rule`() {
        val setup = seeds(1) { it.weather.rains }.first()
        val result = race(setup, Compound.Medium, stopAt(2, Compound.Intermediate).let { first ->
            { race: StrategyRace -> first(race); if (race.runningLap == 4) race.boxCall = Compound.Medium }
        })
        assertEquals(0.0, result.player.penalty, 0.0)
    }

    @Test
    fun `a stop under the safety car costs about half`() {
        val setup = seeds(1) { it.safetyCars.isNotEmpty() && !it.weather.rains }.first()
        val sc = setup.safetyCars.first()
        val race = StrategyRace(setup, Compound.Medium)
        while (race.runningLap < sc.startLap) race.runLap()
        val before = race.player.time
        race.boxCall = Compound.Hard
        race.runLap()
        val withStop = race.player.lastLap
        val clean = StrategyRace(setup, Compound.Medium).also { other -> while (other.runningLap <= sc.startLap) other.runLap() }
        val loss = withStop - clean.player.lastLap
        assertTrue("safety car stop cost $loss", loss < setup.circuit.pitLoss * 0.75)
        assertTrue(race.player.time > before)
    }

    /** A good player: reads the forecast, calls the weather on time, takes the safety car, stops by the tyres. */
    private fun goodPlayer(setup: RaceSetup): RaceResult {
        val rainAt = setup.weather.forecastLap
        fun dryPick(race: StrategyRace, remaining: Int): Compound {
            val me = race.player
            val options = Compound.Slicks.filter { me.ruleMet || it !in me.usedDry }
            return options.firstOrNull { race.tyreLife(it) * 0.97 >= remaining } ?: options.last()
        }
        return race(setup, if (rainAt != null) Compound.Hard else Compound.Medium) { race ->
            val me = race.player
            val lap = race.runningLap
            val remaining = race.laps - lap
            val w = race.wetness
            race.mode = PaceMode.Normal
            val left = (1 - me.used) * race.tyreLife(me.compound)
            when {
                remaining <= 0 -> Unit
                me.compound.dry && w >= 0.15 -> race.boxCall = if (w > 0.66) Compound.Wet else Compound.Intermediate
                !me.compound.dry && w < 0.15 && !setup.weather.raining(lap + 1) -> race.boxCall = dryPick(race, remaining)
                !me.compound.dry -> Unit
                race.safetyCar?.startLap == lap && remaining >= 3 && (left < remaining || !me.ruleMet) &&
                    race.tyreLife(dryPick(race, remaining)) * 1.05 >= remaining -> race.boxCall = dryPick(race, remaining)
                rainAt != null && lap < rainAt && left >= rainAt - lap + 0.5 -> Unit
                me.used >= 0.92 || (!me.ruleMet && remaining <= race.tyreLife(dryPick(race, remaining)) * 0.92 && me.used > 0.55) ||
                    (me.ruleMet && left < remaining - 0.5 && me.used >= 0.85) -> race.boxCall = dryPick(race, remaining)
                me.ruleMet && left >= remaining * 1.25 + 1 -> race.mode = PaceMode.Push
            }
        }
    }

    @Test
    fun `a good race gains a few places but rarely wins`() {
        val days = (0L until 400L).map { RaceSetup.forDay(LocalDate.of(2027, 1, 1).plusDays(it)) }
        var wins = 0
        var podiums = 0
        var gained = 0
        for (setup in days) {
            val result = goodPlayer(setup)
            if (result.player.position == 1) wins++
            if (result.player.position <= 3) podiums++
            gained += setup.playerSlot - result.player.position
        }
        val n = days.size.toDouble()
        assertTrue("won ${wins / n}", wins / n < 0.10)
        assertTrue("podium ${podiums / n}", podiums / n in 0.15..0.35)
        assertTrue("gained ${gained / n}", gained / n in 1.5..4.0)
    }

    @Test
    fun `a careless race loses places`() {
        val days = (0L until 200L).map { RaceSetup.forDay(LocalDate.of(2027, 3, 1).plusDays(it)) }
        // Softs, a stop a third of the way in for mediums, whatever the weather does.
        val lost = days.sumOf { setup ->
            val result = race(setup, Compound.Soft, stopAt((setup.laps * 0.35).toInt(), Compound.Medium))
            result.player.position - setup.playerSlot
        }
        assertTrue("lost ${lost.toDouble() / days.size} places on average", lost.toDouble() / days.size >= 2.0)
    }

    @Test
    fun `a faster car stays behind a slower one unless the pace gap is large`() {
        // A car on new tyres 0.6 s a lap quicker than the car ahead on worn ones: stuck behind,
        // lap after lap, losing time in the dirty air.
        fun laps(gap: Double, count: Int, margin: Double = 0.8): List<Traffic.Outcome> {
            var ahead = 0.0
            var behind = 0.5
            return (1..count).map {
                val outcome = Traffic.resolve(listOf(Traffic.Entry(ahead, 90.0), Traffic.Entry(behind, 90.0 - gap)), margin)
                ahead = outcome.times[0]
                behind = outcome.times[1]
                outcome
            }
        }
        for (outcome in laps(gap = 0.6, count = 8)) {
            assertTrue(outcome.times[1] > outcome.times[0])
            assertTrue(outcome.held[1])
        }
        val stuck = laps(gap = 0.6, count = 8).last()
        assertTrue("held car lost time: ${stuck.times[1]}", stuck.times[1] > 0.5 + 8 * (90.0 - 0.6) + 1.0)
        // Just short of the margin is still not enough.
        assertTrue(laps(gap = 0.79, count = 8).all { it.times[1] > it.times[0] })
        // A large gap gets through, and the pass costs the passer time.
        val pass = Traffic.resolve(listOf(Traffic.Entry(0.0, 90.0), Traffic.Entry(0.5, 88.8)), 0.8)
        assertTrue(pass.times[1] < pass.times[0])
        assertTrue(pass.times[1] >= 0.5 + 88.8 + Traffic.PassCost - 1e-9)
    }

    @Test
    fun `cars on the same pace keep their order`() {
        var times = (0 until 6).map { it * 0.45 }
        repeat(10) {
            val outcome = Traffic.resolve(times.map { Traffic.Entry(it, 90.0 + (it * 7 % 3) * 0.1) }, 0.8)
            assertTrue((1 until 6).all { i -> outcome.times[i] > outcome.times[i - 1] })
            times = outcome.times.toList()
        }
    }

    @Test
    fun `the start order holds for the first laps`() {
        val races = seeds(80) { !it.weather.rains || (it.weather.rainFrom ?: 99) > 6 }.filter { it.safetyCars.none { sc -> sc.startLap <= 5 } }
        var near = 0
        for (setup in races) {
            val race = StrategyRace(setup, Compound.Medium)
            repeat(5) { race.runLap() }
            if (kotlin.math.abs(race.playerPosition - setup.playerSlot) <= 2) near++
        }
        assertTrue("within two places after five laps in $near of ${races.size}", near >= races.size * 0.75)
    }

    @Test
    fun `scores fit the leaderboard`() {
        for (setup in seeds(60) { true }) {
            val result = race(setup, Compound.Soft)
            assertTrue(result.scoreMillis in 600_000L..36_000_000L)
            assertEquals(20, result.classification.size)
            assertEquals((1..20).toList(), result.classification.map { it.position })
        }
    }

    @Test
    fun `AI cars keep to the rules in a dry race`() {
        for (setup in seeds(30, dry)) {
            val result = race(setup, Compound.Medium, stopAt(setup.laps / 2, Compound.Hard))
            assertTrue(result.classification.filter { !it.entrant.isPlayer }.all { it.penalty == 0.0 && it.stops in 1..3 })
        }
    }
}

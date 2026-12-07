package com.f1tracker.ui.games.strategy

import java.time.LocalDate
import java.util.Random
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/*
 * Today's race, set up from the day. A UTC date gives one seed, and the seed gives the circuit,
 * the weather, the safety cars, the grid, every AI car's plan and every small random figure of the
 * race (lap-time scatter, stop times). Everything is drawn up front, so the player's calls never
 * change a random number: the same calls on the same day always give the same race.
 *
 * Pure Kotlin: no Android types, so the race can be unit-tested on the JVM.
 */

/** Tyre compounds: three slicks for the dry, intermediates and full wets for the rain. */
enum class Compound(val label: String, val letter: String, val dry: Boolean) {
    Soft("Soft", "S", true),
    Medium("Medium", "M", true),
    Hard("Hard", "H", true),
    Intermediate("Intermediate", "I", false),
    Wet("Wet", "W", false),
    ;

    /** The compound as the pit wall says it: "softs", "inters", "wets". */
    val plural: String get() = if (this == Intermediate) "inters" else label.lowercase() + "s"

    companion object {
        val Slicks = listOf(Soft, Medium, Hard)
    }
}

/** How hard the player's driver runs: lap time against tyre wear. */
enum class PaceMode(val label: String, val lapDelta: Double, val wearFactor: Double) {
    Save("Save", 0.35, 0.6),
    Normal("Normal", 0.0, 1.0),
    Push("Push", -0.3, 1.5),
}

/**
 * A circuit of today's race: [laps] already scaled to the game's 20 to 26, [baseLap] the dry race
 * pace in seconds, [pitLoss] the time a green-flag stop costs, [passMargin] how much faster a car
 * must be to pass, [tyreWear] how hard the track is on tyres, and the chances of rain and of a
 * safety car.
 */
class Circuit(
    val key: String,
    val grandPrix: String,
    val track: String,
    val country: String,
    val laps: Int,
    val baseLap: Double,
    val pitLoss: Double,
    val passMargin: Double,
    val tyreWear: Double,
    val rainChance: Double,
    val safetyCarChance: Double,
)

/** The circuits a day can draw. */
val StrategyCircuits: List<Circuit> = listOf(
    Circuit("bahrain", "Bahrain Grand Prix", "Bahrain International Circuit", "Bahrain", 23, 95.5, 23.0, 0.85, 1.2, 0.15, 0.5),
    Circuit("china", "Chinese Grand Prix", "Shanghai International Circuit", "China", 22, 96.5, 22.5, 0.85, 1.05, 0.45, 0.55),
    Circuit("japan", "Japanese Grand Prix", "Suzuka", "Japan", 21, 93.5, 22.0, 1.0, 1.15, 0.5, 0.5),
    Circuit("monaco", "Monaco Grand Prix", "Circuit de Monaco", "Monaco", 26, 78.0, 19.5, 1.6, 0.92, 0.4, 0.7),
    Circuit("spain", "Spanish Grand Prix", "Circuit de Barcelona-Catalunya", "Spain", 26, 80.5, 21.5, 1.0, 1.1, 0.3, 0.4),
    Circuit("hungary", "Hungarian Grand Prix", "Hungaroring", "Hungary", 26, 81.0, 20.5, 1.1, 1.0, 0.4, 0.4),
    Circuit("belgium", "Belgian Grand Prix", "Spa-Francorchamps", "Belgium", 20, 100.0, 18.5, 0.8, 1.0, 0.6, 0.55),
    Circuit("italy", "Italian Grand Prix", "Monza", "Italy", 21, 84.5, 22.5, 0.8, 1.1, 0.35, 0.45),
    Circuit("singapore", "Singapore Grand Prix", "Marina Bay", "Singapore", 25, 99.0, 24.0, 1.1, 1.0, 0.45, 0.85),
    Circuit("qatar", "Qatar Grand Prix", "Lusail International Circuit", "Qatar", 23, 86.0, 22.0, 0.9, 1.25, 0.15, 0.45),
    Circuit("abu_dhabi", "Abu Dhabi Grand Prix", "Yas Marina", "United Arab Emirates", 23, 88.5, 21.0, 0.95, 1.05, 0.12, 0.4),
)

/** A team of the 2026 grid: its colour (ARGB) and its race pace against the field, in seconds. */
class StrategyTeam(val key: String, val name: String, val color: Long, val pace: Double)

/** A driver of the 2026 grid. */
class StrategyDriver(val code: String, val name: String, val team: StrategyTeam)

private val McLaren = StrategyTeam("mclaren", "McLaren", 0xFFFF8000, -0.50)
private val Mercedes = StrategyTeam("mercedes", "Mercedes", 0xFF27F4D2, -0.46)
private val RedBull = StrategyTeam("red_bull", "Red Bull Racing", 0xFF3671C6, -0.40)
private val Ferrari = StrategyTeam("ferrari", "Ferrari", 0xFFE8002D, -0.38)
private val Williams = StrategyTeam("williams", "Williams", 0xFF64C4FF, -0.04)
private val AstonMartin = StrategyTeam("aston_martin", "Aston Martin", 0xFF229971, 0.02)
private val RacingBulls = StrategyTeam("rb", "Racing Bulls", 0xFF6692FF, 0.08)
private val Alpine = StrategyTeam("alpine", "Alpine", 0xFFFF87BC, 0.16)
private val Haas = StrategyTeam("haas", "Haas F1 Team", 0xFFB6BABD, 0.14)
private val Audi = StrategyTeam("audi", "Audi", 0xFFFF0000, 0.22)
private val Cadillac = StrategyTeam("cadillac", "Cadillac", 0xFF1E3D2F, 0.42)

/** The 2026 drivers the AI cars are drawn from. */
val StrategyDrivers: List<StrategyDriver> = listOf(
    StrategyDriver("NOR", "Lando Norris", McLaren),
    StrategyDriver("PIA", "Oscar Piastri", McLaren),
    StrategyDriver("RUS", "George Russell", Mercedes),
    StrategyDriver("ANT", "Kimi Antonelli", Mercedes),
    StrategyDriver("VER", "Max Verstappen", RedBull),
    StrategyDriver("HAD", "Isack Hadjar", RedBull),
    StrategyDriver("LEC", "Charles Leclerc", Ferrari),
    StrategyDriver("HAM", "Lewis Hamilton", Ferrari),
    StrategyDriver("ALB", "Alexander Albon", Williams),
    StrategyDriver("SAI", "Carlos Sainz", Williams),
    StrategyDriver("ALO", "Fernando Alonso", AstonMartin),
    StrategyDriver("STR", "Lance Stroll", AstonMartin),
    StrategyDriver("LAW", "Liam Lawson", RacingBulls),
    StrategyDriver("LIN", "Arvid Lindblad", RacingBulls),
    StrategyDriver("GAS", "Pierre Gasly", Alpine),
    StrategyDriver("COL", "Franco Colapinto", Alpine),
    StrategyDriver("OCO", "Esteban Ocon", Haas),
    StrategyDriver("BEA", "Oliver Bearman", Haas),
    StrategyDriver("HUL", "Nico Hülkenberg", Audi),
    StrategyDriver("BOR", "Gabriel Bortoleto", Audi),
    StrategyDriver("PER", "Sergio Perez", Cadillac),
    StrategyDriver("BOT", "Valtteri Bottas", Cadillac),
)

/** A pit stop an AI car plans: at the end of [lap], onto [compound]. */
data class PlannedStop(val lap: Int, val compound: Compound)

/**
 * How an AI car's pit wall thinks: the track wetness at which it calls intermediates ([rainCall]),
 * full wets ([wetCall]) and slicks again ([dryCall]); whether it takes a cheap stop under the
 * safety car; how far past the cliff it lets the tyres go ([cliffCall], share of their life); how
 * many laps early or late it tends to stop against its plan ([stopBias]); and a seed for its own
 * planning preferences.
 */
class AiTraits(
    val rainCall: Double,
    val wetCall: Double,
    val dryCall: Double,
    val safetyCarCall: Boolean,
    val cliffCall: Double,
    val stopBias: Int,
    val planSeed: Long,
)

/**
 * A car on today's grid. [id] is stable for the whole race (the player is 0); [pace] is its race
 * pace against the base lap in seconds; [slot] its grid position from 1.
 */
class Entrant(
    val id: Int,
    val code: String,
    val name: String,
    val team: String,
    val color: Long,
    val pace: Double,
    val slot: Int,
    val ai: AiTraits?,
) {
    val isPlayer: Boolean get() = ai == null
}

/**
 * The weather of today's race. [wetness] holds the track's wetness on each lap from 0 (dry) to 1
 * (flooded), index 0 for the grid. Rain falls from [rainFrom] to [rainUntil] when it rains at all;
 * the forecast names [forecastLap] and a [rainRisk] in percent.
 */
class WeatherPlan(
    val wetness: DoubleArray,
    val rainFrom: Int?,
    val rainUntil: Int?,
    val forecastLap: Int?,
    val rainRisk: Int,
) {
    fun wet(lap: Int): Double = wetness[lap.coerceIn(0, wetness.lastIndex)]
    fun raining(lap: Int): Boolean = rainFrom != null && rainUntil != null && lap in rainFrom..rainUntil
    val rains: Boolean get() = rainFrom != null
}

/** A safety car period, from [startLap] for [laps] laps. */
data class SafetyCarPeriod(val startLap: Int, val laps: Int) {
    val endLap: Int get() = startLap + laps - 1
    operator fun contains(lap: Int): Boolean = lap in startLap..endLap
}

/** Everything about today's race that the seed decides. */
class RaceSetup(
    val day: LocalDate?,
    val seed: Long,
    val circuit: Circuit,
    val weather: WeatherPlan,
    val safetyCars: List<SafetyCarPeriod>,
    /** Every car in grid order; the player is the one without [Entrant.ai]. */
    val grid: List<Entrant>,
    /** Lap-time scatter of car id on each lap, in seconds. */
    val noise: Array<DoubleArray>,
    /** Extra stationary time of a stop by car id at the end of each lap, in seconds. */
    val stopExtra: Array<DoubleArray>,
) {
    val laps: Int get() = circuit.laps
    val player: Entrant get() = grid.first { it.isPlayer }
    val playerSlot: Int get() = player.slot

    /** The safety car period running on [lap], if any. */
    fun safetyCarOn(lap: Int): SafetyCarPeriod? = safetyCars.firstOrNull { lap in it }

    /** The circuit's safety car chance as the briefing shows it, in percent. */
    val safetyCarChance: Int get() = (circuit.safetyCarChance * 100).roundToInt()

    /** Laps a fresh set of [compound] lasts before its cliff, at normal pace on a dry track. */
    fun tyreLife(compound: Compound): Double = TyreModel.life(compound, laps, circuit.tyreWear)

    companion object {
        /** Today's race: the one every player gets on [day] (UTC). */
        fun forDay(day: LocalDate): RaceSetup = create(daySeed(day), day)

        /** The seed of [day]. */
        fun daySeed(day: LocalDate): Long = day.toEpochDay() * 2_654_435_761L + 97_531L

        /** The race of [seed]; [circuit] forces a circuit, for tests. */
        fun create(seed: Long, day: LocalDate? = null, circuit: Circuit? = null): RaceSetup {
            val rng = Random(seed)
            val track = StrategyCircuits[rng.nextInt(StrategyCircuits.size)].let { circuit ?: it }
            val laps = track.laps
            val weather = weatherPlan(rng, track)
            val safetyCars = safetyCarPlan(rng, track)

            // The field: 19 of the 22 drivers, with today's form on top of their team's pace.
            val drivers = StrategyDrivers.toMutableList().also { list -> java.util.Collections.shuffle(list, rng) }.take(19)
            val teamForm = StrategyDrivers.map { it.team.key }.distinct().associateWith { (rng.nextDouble() - 0.5) * 0.28 }
            data class Ai(val driver: StrategyDriver, val pace: Double, val quali: Double)
            val ais = drivers.map { driver ->
                val pace = driver.team.pace + teamForm.getValue(driver.team.key) + (rng.nextDouble() - 0.5) * 0.18
                Ai(driver, pace, pace + rng.nextGaussian() * 0.16)
            }.sortedBy { it.quali }
            // The player's car has front-running race pace but qualified in the midfield, so the
            // race is won or lost on strategy.
            val playerSlot = 6 + rng.nextInt(7)
            val playerPace = ais.map { it.pace }.sorted()[PlayerPaceRank - 1] + PlayerPaceGap
            val grid = ArrayList<Entrant>(20)
            var nextId = 1
            var aiIndex = 0
            for (slot in 1..20) {
                if (slot == playerSlot) {
                    grid += Entrant(0, PlayerCode, "Your car", "Your team", PlayerColor, playerPace, slot, null)
                } else {
                    val ai = ais[aiIndex++]
                    val traits = AiTraits(
                        rainCall = 0.13 + rng.nextDouble() * 0.06,
                        wetCall = 0.64 + rng.nextDouble() * 0.06,
                        dryCall = 0.10 + rng.nextDouble() * 0.05,
                        safetyCarCall = rng.nextDouble() < 0.9,
                        cliffCall = 0.95 + rng.nextDouble() * 0.08,
                        stopBias = rng.nextInt(3) - 1,
                        planSeed = rng.nextLong(),
                    )
                    grid += Entrant(nextId++, ai.driver.code, ai.driver.name, ai.driver.team.name, ai.driver.team.color, ai.pace, slot, traits)
                }
            }
            val noise = Array(20) {
                DoubleArray(laps + 1) { lap -> if (lap == 0) 0.0 else rng.nextGaussian() * (if (lap == 1) 0.32 else 0.11) }
            }
            val stopExtra = Array(20) { car ->
                DoubleArray(laps + 1) {
                    val slow = car != 0 && rng.nextDouble() < 0.04
                    rng.nextDouble() * 0.8 + if (slow) 1.5 + rng.nextDouble() * 2.5 else 0.0
                }
            }
            return RaceSetup(day, seed, track, weather, safetyCars, grid, noise, stopExtra)
        }

        private fun weatherPlan(rng: Random, circuit: Circuit): WeatherPlan {
            val laps = circuit.laps
            val wet = DoubleArray(laps + 1)
            val rains = rng.nextDouble() < circuit.rainChance
            val from = (laps * 0.2).roundToInt() + rng.nextInt(max(1, (laps * 0.6).roundToInt()))
            val length = 4 + rng.nextInt(max(1, (laps * 0.45).roundToInt()))
            val peak = 0.35 + rng.nextDouble() * 0.6
            val build = 0.12 + rng.nextDouble() * 0.1
            val drying = 0.06 + rng.nextDouble() * 0.05
            val forecastShift = rng.nextInt(3) - 1
            val risk = rng.nextInt(4)
            if (!rains) {
                val shown = ((circuit.rainChance * 100 * 0.7) / 5).roundToInt() * 5 + risk * 5
                return WeatherPlan(wet, null, null, null, min(shown, 40))
            }
            val until = min(laps, from + length - 1)
            var w = 0.0
            for (lap in 1..laps) {
                w = if (lap in from..until) min(peak, w + build) else max(0.0, w - drying)
                wet[lap] = w
            }
            return WeatherPlan(wet, from, until, (from + forecastShift).coerceIn(2, laps), 70 + risk * 7)
        }

        private fun safetyCarPlan(rng: Random, circuit: Circuit): List<SafetyCarPeriod> {
            val laps = circuit.laps
            val p = circuit.safetyCarChance
            val roll = rng.nextDouble()
            val count = when {
                roll < p * 0.3 -> 2
                roll < p -> 1
                else -> 0
            }
            // Anywhere from lap 3 to four laps from the flag: a late one rewards a bold stop.
            val first = 3 + rng.nextInt(max(1, laps - 6))
            val firstLength = 2 + rng.nextInt(3)
            val secondGap = 5 + rng.nextInt(5)
            val secondLength = 2 + rng.nextInt(2)
            val periods = mutableListOf<SafetyCarPeriod>()
            if (count >= 1) periods += SafetyCarPeriod(first, min(firstLength, laps - 2 - first).coerceAtLeast(1))
            if (count >= 2) {
                val start = periods.last().endLap + secondGap
                if (start <= laps - 4) periods += SafetyCarPeriod(start, min(secondLength, laps - 2 - start).coerceAtLeast(1))
            }
            return periods
        }

        /** The player's race pace against the AI car it is matched with, in seconds per lap: no edge. */
        const val PlayerPaceGap = 0.0

        /**
         * The AI car whose race pace the player's car matches, by rank from the fastest: a
         * front-running car, but not the fastest, so the race is won only by strategy.
         */
        const val PlayerPaceRank = 3

        /** The player's car in the timing tower. */
        const val PlayerCode = "YOU"

        /** The player's car colour: the app's pink, the colour of the player's own things. */
        const val PlayerColor = 0xFFFF0080
    }
}

/** How tyres behave: pace by compound and track wetness, wear, and the cliff. */
object TyreModel {
    /** Laps a compound lasts to its cliff in a 30-lap race on a normal track; shorter races scale it down. */
    private fun baseLife(compound: Compound): Double = when (compound) {
        Compound.Soft -> 10.0
        Compound.Medium -> 18.0
        Compound.Hard -> 26.0
        Compound.Intermediate -> 22.0
        Compound.Wet -> 26.0
    }

    /** Laps a fresh set lasts to its cliff in a race of [laps] on a track of [trackWear]. */
    fun life(compound: Compound, laps: Int, trackWear: Double): Double = baseLife(compound) * laps / 38.0 / trackWear

    /** Pace against a new medium on a dry track, before wear: compound and conditions together. */
    fun pace(compound: Compound, wetness: Double): Double = when (compound) {
        Compound.Soft -> -0.6 + slick(wetness)
        Compound.Medium -> slick(wetness)
        Compound.Hard -> 0.5 + slick(wetness)
        Compound.Intermediate -> table(Inter, wetness)
        Compound.Wet -> table(FullWet, wetness)
    }

    private fun slick(wetness: Double): Double = table(Slick, wetness)

    /**
     * Time lost to the tyres' age: a gentle rise with the rubber worn ([wear], which saving the
     * tyres slows), then a steep fall-off for every lap past the cliff ([used] past 1).
     */
    fun wearLoss(compound: Compound, wear: Double, used: Double, life: Double): Double {
        val scale = when (compound) {
            Compound.Soft -> 2.0
            Compound.Medium -> 1.5
            Compound.Hard -> 1.2
            Compound.Intermediate, Compound.Wet -> 1.2
        }
        val worn = scale * Math.pow(wear.coerceIn(0.0, 1.2), 1.7)
        if (used <= 1.0) return worn
        val over = (used - 1.0) * life
        return worn + 1.3 * over + 0.15 * over * over
    }

    /** How hard a set is being used on a track of [wetness], under the safety car or not. */
    private fun conditions(compound: Compound, wetness: Double, safetyCar: Boolean): Double {
        val factor = when (compound) {
            Compound.Soft, Compound.Medium, Compound.Hard -> if (wetness > 0.2) 0.7 else 1.0
            Compound.Intermediate -> when {
                wetness < 0.1 -> 3.0
                wetness < 0.22 -> 1.7
                else -> 1.0
            }
            Compound.Wet -> when {
                wetness < 0.25 -> 3.2
                wetness < 0.5 -> 1.6
                else -> 1.0
            }
        }
        return factor * if (safetyCar) 0.35 else 1.0
    }

    /** Rubber one lap wears, as a share of the set's life: the pace mode counts in full. */
    fun wearPerLap(compound: Compound, life: Double, wetness: Double, mode: PaceMode, safetyCar: Boolean): Double =
        conditions(compound, wetness, safetyCar) * mode.wearFactor / life

    /**
     * Share of the set's life to the cliff one lap uses. Saving the tyres delays the cliff only a
     * little ([CliffShare] of the mode's effect on wear), so a set cannot be nursed through a race.
     */
    fun usePerLap(compound: Compound, life: Double, wetness: Double, mode: PaceMode, safetyCar: Boolean): Double =
        conditions(compound, wetness, safetyCar) * cliffFactor(mode) / life

    /** How fast a pace mode runs a set towards its cliff, against normal running. */
    fun cliffFactor(mode: PaceMode): Double = 1.0 + (mode.wearFactor - 1.0) * CliffShare

    /** How much of a pace mode's effect on wear reaches the cliff. */
    const val CliffShare = 0.4

    // Seconds lost against a dry new medium at wetness 0, 0.1, ... 1.0.
    private val Slick = doubleArrayOf(0.0, 1.8, 4.0, 6.3, 8.8, 11.5, 14.0, 17.0, 20.0, 23.0, 26.0)
    private val Inter = doubleArrayOf(4.5, 3.6, 2.9, 2.6, 2.8, 3.3, 4.1, 5.2, 6.6, 8.2, 10.0)
    private val FullWet = doubleArrayOf(7.5, 6.6, 5.8, 5.1, 4.6, 4.3, 4.4, 4.8, 5.4, 6.2, 7.0)

    private fun table(values: DoubleArray, wetness: Double): Double {
        val x = wetness.coerceIn(0.0, 1.0) * 10.0
        val i = x.toInt().coerceAtMost(9)
        val f = x - i
        return values[i] + (values[i + 1] - values[i]) * f
    }
}

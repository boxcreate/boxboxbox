package com.f1tracker.ui.redesign.live

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.f1tracker.data.models.Race
import com.f1tracker.data.repository.F1Repository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.f1tracker.ui.redesign.round.raceStart
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import javax.inject.Inject

/** The next race on the calendar, for the Live screen once a weekend or the season is over. */
internal sealed interface NextRaceLoad {
    data object Loading : NextRaceLoad

    /** [race] is round [Race.round] of [totalRounds], with lights out at [start]. */
    data class Ready(val race: Race, val totalRounds: Int, val start: Instant) : NextRaceLoad

    /** The calendar of [season] is not out yet. */
    data class NotOut(val season: String) : NextRaceLoad

    /** The calendar could not be read; the block is left out. */
    data object Unknown : NextRaceLoad
}

/**
 * Finds the next race: the first race of this season still to start, else the first race of the
 * next season, else that next season's calendar is not out yet. Loaded once per screen.
 */
@HiltViewModel
class LiveNextRaceViewModel @Inject constructor(
    private val f1Repository: F1Repository,
) : ViewModel() {

    private val _state = MutableStateFlow<NextRaceLoad>(NextRaceLoad.Loading)
    internal val state: StateFlow<NextRaceLoad> = _state.asStateFlow()

    init {
        viewModelScope.launch { _state.value = load() }
    }

    private suspend fun load(): NextRaceLoad = withContext(Dispatchers.IO) {
        val now = Instant.now()
        val year = LocalDate.now().year
        for (season in listOf(year, year + 1)) {
            val races = racesOf(season.toString()) ?: return@withContext NextRaceLoad.Unknown
            val next = races.mapNotNull { race -> race.raceStart()?.let { race to it } }
                .filter { it.second.isAfter(now) }
                .minByOrNull { it.second }
            if (next != null) return@withContext NextRaceLoad.Ready(next.first, races.size, next.second)
        }
        NextRaceLoad.NotOut((year + 1).toString())
    }

    /** The races of [season], asked up to three times; null when the calendar could not be read. */
    private suspend fun racesOf(season: String): List<Race>? {
        repeat(3) { attempt ->
            val result = f1Repository.getAllRaces(season)
            result.getOrNull()?.let { return it }
            delay(1_000L * (attempt + 1))
        }
        return null
    }
}

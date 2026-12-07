package com.f1tracker.data

import java.time.Year

/**
 * Season configuration derived from the device date, so a new season needs no code change.
 */
object SeasonConfig {
    /** First season with results in the Jolpica (Ergast) archive. */
    const val FIRST_SEASON_INT = 1950

    /** The current F1 season year: the calendar year. */
    val CURRENT_SEASON_INT: Int
        get() = Year.now().value

    /** The current season year as a string, for API calls. */
    val CURRENT_SEASON: String
        get() = CURRENT_SEASON_INT.toString()

    /** Seasons with historical data, newest first. */
    val AVAILABLE_YEARS: List<Int>
        get() = (FIRST_SEASON_INT..CURRENT_SEASON_INT).toList().reversed()
}

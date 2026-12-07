package com.f1tracker.ui.redesign.round

import com.f1tracker.ui.design.paddock.TopThreeEntry
import com.f1tracker.ui.design.paddock.canonical
import com.f1tracker.ui.design.paddock.shortName

/*
 * The calendar, round and circuit pages build on the shared card pieces of the paddock package:
 * RankingRow for every driver in a ranking, cardRows and RowsCard for rows forming one card,
 * CardSectionHeader and cardSection for headers, CardSwitch between views.
 */

/** A podium or top-three entry as a [TopThreeEntry] with the app's own name for the driver. */
internal fun PodiumEntry.toTopThree(figure: String? = value): TopThreeEntry {
    val known = driver.canonical()
    return TopThreeEntry(driver = known, position = position, name = known.shortName(), figure = figure?.takeIf { it.isNotBlank() })
}

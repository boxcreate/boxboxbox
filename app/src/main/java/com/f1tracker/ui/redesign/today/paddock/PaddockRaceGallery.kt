package com.f1tracker.ui.redesign.today.paddock

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.f1tracker.ui.redesign.today.SeasonOpener
import java.time.Instant
import com.f1tracker.ui.design.paddock.*

/**
 * Design lab gallery: the race card for every round of a season, to check how each host's flag
 * and circuit hold up in the card design.
 */
@Composable
internal fun PaddockRaceGallery(
    races: List<SeasonOpener>,
    now: Instant,
    contentPadding: PaddingValues,
    onOpenRound: (String, String) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item(key = "top") { Spacer(Modifier.height(0.dp)) }
        items(races, key = { it.round }) { race ->
            OpenerCard(nextSeason = race.season, opener = race, now = now, onOpenRound = onOpenRound)
        }
        item(key = "bottom") { Spacer(Modifier.height(12.dp)) }
    }
}

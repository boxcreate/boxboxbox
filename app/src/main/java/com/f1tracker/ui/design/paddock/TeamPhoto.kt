package com.f1tracker.ui.design.paddock

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.f1tracker.ui.redesign.round.TeamVisual

/*
 * Team imagery: a team is always its whole car alone on the team colour, fitted so the nose is in
 * frame, with at most the team's small white logo crisp in a clear corner, never behind the car.
 */

/** Width over height of a car render. */
internal const val CarAspect = 4.54f

/** Height of a team's car photo, the same in every card that shows one. */
internal val TeamPhotoHeight = 132.dp

/**
 * A team's car photo at the top of a card, the same everywhere: the whole car on the team colour
 * and the team's small white logo in the top-left corner.
 */
@Composable
internal fun TeamPhoto(team: TeamVisual?, modifier: Modifier = Modifier) {
    Box(
        modifier
            .fillMaxWidth()
            .height(TeamPhotoHeight),
    ) {
        TeamCar(team = team, carWidth = 0.84f, carHeight = 0.56f, noseInset = 18.dp, bottomInset = 14.dp, logoSize = TeamLogoSize)
    }
}

/** Size of a team's small white logo in the corner of its car photo. */
internal val TeamLogoSize = 28.dp

/**
 * A team's whole car alone on its colour. The car is fitted inside the panel at [carWidth] of its
 * width (or [carHeight] of its height, whichever is smaller), standing on the bottom with its nose
 * [noseInset] inside the right edge, so the whole car is always in frame. With [logoSize], the
 * team's white logo sits small and crisp in the top-left corner, clear of the car.
 */
@Composable
internal fun BoxScope.TeamCar(
    team: TeamVisual?,
    carWidth: Float = 0.9f,
    carHeight: Float = 0.5f,
    noseInset: Dp = 12.dp,
    bottomInset: Dp = 10.dp,
    logoSize: Dp? = null,
    color: Color = panelColor(team?.color),
) {
    BoxWithConstraints(
        Modifier
            .matchParentSize()
            .background(color)
            .clipToBounds(),
    ) {
        val w = maxWidth
        val h = maxHeight
        val logo = team?.logoUrl
        if (logoSize != null && logo != null) {
            AsyncImage(
                model = logo,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                alignment = Alignment.TopStart,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(start = 14.dp, top = 14.dp)
                    .size(logoSize),
            )
        }
        team?.carUrl?.let { car ->
            val width = minOf(w * carWidth, h * carHeight * CarAspect)
            AsyncImage(
                model = car,
                contentDescription = "${team.name} car",
                contentScale = ContentScale.Fit,
                alignment = Alignment.BottomEnd,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = noseInset, bottom = bottomInset)
                    .size(width, width / CarAspect),
            )
        }
    }
}

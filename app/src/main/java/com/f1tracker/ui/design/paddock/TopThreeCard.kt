package com.f1tracker.ui.design.paddock

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.f1tracker.ui.design.BoxTheme
import com.f1tracker.ui.design.components.SkeletonBlock
import com.f1tracker.ui.redesign.round.DriverVisual
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.f1tracker.ui.redesign.round.TeamVisual

/*
 * The top three as one card: three driver photos across the top, each one's position, name and
 * figure under their photo, and an optional title row closing the card.
 */

/** Height of the photos of a top-three card. */
internal val TopThreePhotoHeight = 132.dp

/** Height of the captions under the photos of a top-three card. */
internal val TopThreeCaptionHeight = 58.dp

/** Height of the title row closing a top-three card. */
internal val TopThreeTitleHeight = 46.dp

/** One driver of a top three. */
internal class TopThreeEntry(
    val driver: DriverVisual,
    val position: Int,
    val name: String,
    val figure: String?,
)

/**
 * A top three as one card: the three drivers on their team colours side by side across the top,
 * then each one's position, name and figure under their photo, and, when there is a [title], the
 * session or race with its [note] (such as "Pole 1:23.956") closing the card.
 */
@Composable
internal fun TopThreeCard(
    entries: List<TopThreeEntry>,
    modifier: Modifier = Modifier,
    title: String? = null,
    note: String? = null,
    leading: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    clickLabel: String = "",
) {
    val colors = BoxTheme.colors
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(CardShape)
            .background(colors.card)
            .then(if (onClick != null) Modifier.tap(clickLabel, onClick) else Modifier),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(TopThreePhotoHeight),
            horizontalArrangement = Arrangement.spacedBy(PhotoGap),
        ) {
            repeat(3) { index ->
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                ) {
                    val entry = entries.getOrNull(index)
                    if (entry != null) DriverPhoto(driver = entry.driver) else Box(Modifier.matchParentSize().background(colors.tile))
                }
            }
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            // The three names share one size, the largest at which the longest still fits.
            val column = (maxWidth - PhotoGap * 2) / 3
            val nameStyle = sharedFit(entries.map { it.name } + ReferenceName, BoxTheme.type.rowTitle, column - CaptionInsets)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(TopThreeCaptionHeight),
                horizontalArrangement = Arrangement.spacedBy(PhotoGap),
            ) {
                repeat(3) { index ->
                    val entry = entries.getOrNull(index)
                    Box(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                    ) {
                        if (entry != null) Caption(entry, nameStyle)
                    }
                }
            }
        }
        if (title != null) TopThreeTitleRow(title = title, note = note, leading = leading)
    }
}

/**
 * The closing line of a top-three card: [title] (a session, a race, "2026 World Champion") with an
 * optional [leading] mark (a flag, a trophy) and a [note] against the right edge (a lap time, a date,
 * the number of wins). The same line closes [TeamTopThree].
 */
@Composable
internal fun TopThreeTitleRow(title: String, note: String?, leading: (@Composable () -> Unit)? = null) {
    val colors = BoxTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(TopThreeTitleHeight)
            .padding(start = 14.dp, end = 16.dp, bottom = 4.dp)
            .semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (leading != null) leading()
        Text(
            text = title,
            style = BoxTheme.type.cardTitle.copy(fontSize = 17.sp, lineHeight = 21.sp),
            color = colors.text,
            maxLines = 1,
            modifier = Modifier.weight(1f),
        )
        if (note != null) {
            Text(
                text = note,
                style = BoxTheme.type.timing.copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
                color = colors.textSoft,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

/** Skeleton of a [TopThreeTitleRow] at its size. */
@Composable
internal fun TopThreeTitleRowSkeleton(titleWidth: Dp = 96.dp, noteWidth: Dp = 88.dp) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(TopThreeTitleHeight)
            .padding(start = 14.dp, end = 16.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SkeletonBar(titleWidth, 14.dp)
        Spacer(Modifier.weight(1f))
        SkeletonBar(noteWidth, 12.dp)
    }
}

/** Position, name and figure of one driver, under their photo. */
@Composable
private fun BoxScope.Caption(entry: TopThreeEntry, nameStyle: TextStyle) {
    val colors = BoxTheme.colors
    val type = BoxTheme.type
    Row(
        modifier = Modifier
            .align(Alignment.CenterStart)
            .fillMaxWidth()
            .padding(start = 12.dp, end = 8.dp)
            .semantics(mergeDescendants = true) {
                contentDescription = buildString {
                    append("P").append(entry.position).append(", ").append(entry.driver.fullName.ifBlank { entry.name })
                    if (entry.figure != null) append(", ").append(entry.figure)
                }
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = entry.position.toString(),
            style = type.figure.copy(fontSize = 24.sp, lineHeight = 26.sp),
            color = colors.text,
            maxLines = 1,
            softWrap = false,
        )
        Spacer(Modifier.width(9.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            FitWidth(Modifier.fillMaxWidth()) {
                Text(text = entry.name, style = nameStyle, color = colors.text, maxLines = 1, softWrap = false)
            }
            if (entry.figure != null) {
                FitWidth(Modifier.fillMaxWidth()) {
                    Text(
                        text = entry.figure,
                        style = type.timing.copy(fontSize = 13.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold),
                        color = colors.text2,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }
    }
}

/**
 * A long driver name every shared size is measured against as well, so a card's names have the
 * same size in every state whoever is in it, instead of shrinking only when a long name appears.
 */
internal const val ReferenceName = "Verstappen"

/** Horizontal space around a caption's name: the insets, the position figure and its gap. */
private val CaptionInsets = 12.dp + 8.dp + 18.dp + 9.dp

/** Skeleton of [TopThreeCard], at its size. */
@Composable
internal fun TopThreeCardSkeleton(modifier: Modifier = Modifier, title: Boolean = true) {
    val colors = BoxTheme.colors
    Column(
        modifier
            .fillMaxWidth()
            .clip(CardShape)
            .background(colors.card),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(TopThreePhotoHeight),
            horizontalArrangement = Arrangement.spacedBy(PhotoGap),
        ) {
            repeat(3) {
                SkeletonBlock(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    shape = SquareShape,
                )
            }
        }
        Row(
            Modifier
                .fillMaxWidth()
                .height(TopThreeCaptionHeight),
            horizontalArrangement = Arrangement.spacedBy(PhotoGap),
        ) {
            repeat(3) {
                Row(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .padding(start = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SkeletonBar(14.dp, 22.dp)
                    Spacer(Modifier.width(9.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        SkeletonBar(56.dp, 12.dp)
                        SkeletonBar(40.dp, 10.dp)
                    }
                }
            }
        }
        if (title) TopThreeTitleRowSkeleton()
    }
}

/** One team of a [TeamTopThree]. */
internal class TeamTopThreeEntry(
    val team: TeamVisual,
    val position: String,
    /** The short name shown, such as "Red Bull". */
    val name: String,
    /** The figure under the name, such as "742 pts". */
    val figure: String?,
)

/** Height of one of the three car rows of a [TeamTopThree]. */
internal val TeamTopRowHeight = 96.dp

/** Share of a car row taken by the car photo. */
private const val TeamPhotoShare = 0.56f

/** Horizontal space around a team caption's name: the insets, the position figure and its gap. */
private val TeamCaptionInsets = 14.dp + 12.dp + 18.dp + 9.dp

/**
 * The three leading teams, the team counterpart of a top three: one row each, the whole car on the
 * team colour with the small white logo, and beside it the position, the name and the figure in the
 * anatomy of a top-three caption, the rows a [PhotoGap] apart. It forms the top of a card (wrap it in
 * a card, or a [cardTop] whose rows continue below); a [TopThreeTitleRow] may close it. A team the
 * app has no car for (an older team) shows its name set large on its colour instead.
 */
@Composable
internal fun TeamTopThree(entries: List<TeamTopThreeEntry>) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val photoWidth = maxWidth * TeamPhotoShare
        // The three names share one size; a car row has room for them larger than a column does.
        val nameStyle = sharedFit(
            entries.take(3).map { it.name },
            BoxTheme.type.rowTitle.copy(fontSize = 18.sp, lineHeight = 22.sp),
            maxWidth - photoWidth - TeamCaptionInsets,
            minSize = 13.sp,
        )
        Column(verticalArrangement = Arrangement.spacedBy(PhotoGap)) {
            repeat(3) { index ->
                val entry = entries.getOrNull(index)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .height(TeamTopRowHeight),
                ) {
                    Box(
                        Modifier
                            .width(photoWidth)
                            .fillMaxHeight(),
                    ) {
                        if (entry != null) TeamCarPanel(entry) else Box(Modifier.matchParentSize().background(BoxTheme.colors.tile))
                    }
                    if (entry != null) TeamCaption(entry, nameStyle)
                }
            }
        }
    }
}

@Composable
private fun TeamCaption(entry: TeamTopThreeEntry, nameStyle: TextStyle) {
    val colors = BoxTheme.colors
    val type = BoxTheme.type
    Row(
        modifier = Modifier
            .fillMaxSize()
            .padding(start = 14.dp, end = 12.dp)
            .clearAndSetSemantics {
                contentDescription = listOfNotNull("P${entry.position}", entry.team.name, entry.figure).joinToString(", ")
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = entry.position,
            style = type.figure.copy(fontSize = 24.sp, lineHeight = 26.sp),
            color = colors.text,
            maxLines = 1,
            softWrap = false,
        )
        Spacer(Modifier.width(9.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            FitWidth(Modifier.fillMaxWidth()) {
                Text(text = entry.name, style = nameStyle, color = colors.text, maxLines = 1, softWrap = false)
            }
            if (entry.figure != null) {
                Text(
                    text = entry.figure,
                    style = type.timing.copy(fontSize = 14.sp, lineHeight = 17.sp, fontWeight = FontWeight.SemiBold),
                    color = colors.text2,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}

/** A team's car on its colour with the small logo, or its name set large when there is no car. */
@Composable
private fun BoxScope.TeamCarPanel(entry: TeamTopThreeEntry) {
    val carShown = rememberImageAvailable(entry.team.carUrl)
    if (carShown == false) {
        Box(
            Modifier
                .matchParentSize()
                .background(panelColor(entry.team.color))
                .padding(14.dp),
            contentAlignment = Alignment.BottomStart,
        ) {
            FitWidth(Modifier.fillMaxWidth()) {
                Text(
                    text = entry.name.uppercase(),
                    style = BoxTheme.type.displaySmall.copy(fontSize = 22.sp, lineHeight = 24.sp),
                    color = Color.White.copy(alpha = 0.85f),
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    } else {
        TeamCar(team = entry.team, carWidth = 0.86f, carHeight = 0.5f, noseInset = 12.dp, bottomInset = 12.dp, logoSize = TeamLogoSize)
    }
}

/** Whether the image at [url] loads: null while that is not known yet. */
@Composable
private fun rememberImageAvailable(url: String?): Boolean? {
    val context = LocalContext.current
    var available by remember(url) { mutableStateOf(if (url.isNullOrBlank()) false else null) }
    LaunchedEffect(url) {
        if (url.isNullOrBlank()) return@LaunchedEffect
        val result = context.imageLoader.execute(ImageRequest.Builder(context).data(url).build())
        available = result is SuccessResult
    }
    return available
}

/** Skeleton of [TeamTopThree], at its size. */
@Composable
internal fun TeamTopThreeSkeleton() {
    Column(verticalArrangement = Arrangement.spacedBy(PhotoGap)) {
        repeat(3) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(TeamTopRowHeight),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SkeletonBlock(
                    Modifier
                        .fillMaxWidth(TeamPhotoShare)
                        .fillMaxHeight(),
                    shape = SquareShape,
                )
                Spacer(Modifier.width(14.dp))
                SkeletonBar(14.dp, 22.dp)
                Spacer(Modifier.width(9.dp))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SkeletonBar(72.dp, 13.dp)
                    SkeletonBar(48.dp, 10.dp)
                }
            }
        }
    }
}

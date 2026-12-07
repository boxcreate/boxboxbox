package com.f1tracker.ui.design.paddock

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.compose.AsyncImagePainter
import com.f1tracker.ui.design.BoxTheme
import com.f1tracker.ui.design.components.SkeletonBlock
import com.f1tracker.ui.redesign.round.DriverVisual
import com.f1tracker.ui.redesign.round.TeamVisual

/*
 * The ranking row: one driver or team in a list of results or standings, the same in every screen.
 * A regular row is led by the driver (portrait and race number art on the team colour) or the team
 * (its white logo on the team colour) at the card's left edge, then the place, the name over a
 * detail line, and the figures against the right edge. A compact row is the same line without the
 * photo, inside the body of a card that already has one (a standings card beside its leader).
 */

/** The size of a [RankingRow]. */
internal enum class RowSize(val height: Dp) {
    /** A line inside a card body, without a photo: the top three of a standings card. */
    Compact(34.dp),

    /** A row led by a photo at the card's left edge. */
    Regular(64.dp),

    /** A regular row with a third line, such as earlier qualifying times or a note. */
    Tall(76.dp),
}

/** Width of the photo that leads a regular or tall [RankingRow]. */
internal val RowPhotoWidth = 76.dp

/** Width of the place column of a regular row; it fits two display digits. */
internal val RowLeadWidth = 34.dp

/** Width of the place column of a compact row. */
private val CompactLeadWidth = 22.dp

/** Space between a row's photo and its text. */
private val PhotoToText = 14.dp

/** Start inset of a regular row without a photo, and the end inset of every regular row. */
private val RowInset = 16.dp

/** The photo that leads a [RankingRow]. */
internal sealed interface RowPhoto {
    /** The driver on the team colour with the race number art behind. */
    class Driver(val driver: DriverVisual?) : RowPhoto

    /** The team's white logo on the team colour; [label] (the abbreviation) when there is no logo. */
    class Team(val team: TeamVisual?, val label: String? = null) : RowPhoto
}

/**
 * One driver or team of a ranking. [photo] forms the left edge of the card (none on a [RowSize.Compact]
 * row), then the [lead] figure (a place, a year), the [title] over the [subtitle], and the [trailing]
 * figures against the right edge. An optional line [below] (earlier qualifying times, a note) runs on
 * under the title and the figures. Names in one list share [titleStyle] (see [sharedFit]); the row reads
 * as one [description] when given.
 */
@Composable
internal fun RankingRow(
    title: String,
    modifier: Modifier = Modifier,
    photo: RowPhoto? = null,
    subtitle: AnnotatedString? = null,
    lead: String? = null,
    leadWidth: Dp? = null,
    size: RowSize = RowSize.Regular,
    titleStyle: TextStyle? = null,
    description: String? = null,
    below: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val colors = BoxTheme.colors
    val type = BoxTheme.type
    val compact = size == RowSize.Compact
    val leadSpace = leadWidth ?: if (compact) CompactLeadWidth else RowLeadWidth
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(size.height)
            .then(
                if (description != null) {
                    Modifier.clearAndSetSemantics { contentDescription = description }
                } else {
                    Modifier.semantics(mergeDescendants = true) {}
                },
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when {
            compact -> Unit
            photo != null -> {
                Box(
                    Modifier
                        .width(RowPhotoWidth)
                        .fillMaxHeight(),
                ) { RowPhotoPanel(photo, size) }
                Spacer(Modifier.width(PhotoToText))
            }
            else -> Spacer(Modifier.width(RowInset))
        }
        Column(Modifier.weight(1f)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (lead != null) {
                    Text(
                        text = lead,
                        style = type.rowFigure.copy(fontSize = 18.sp),
                        color = if (lead == "1") colors.text else colors.text2,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.width(leadSpace),
                    )
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    FitWidth(Modifier.fillMaxWidth()) {
                        Text(
                            text = title,
                            style = titleStyle ?: rowTitleStyle(),
                            color = colors.text,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                    if (!compact && subtitle != null && subtitle.isNotEmpty()) {
                        Text(text = subtitle, style = type.label, color = colors.text2, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (trailing != null) {
                    Spacer(Modifier.width(10.dp))
                    trailing()
                }
            }
            if (below != null) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp, start = if (lead != null) leadSpace else 0.dp),
                ) { below() }
            }
        }
        if (!compact) Spacer(Modifier.width(RowInset))
    }
}

/** The name style of a [RankingRow]; a list measures it with [sharedFit] so its names share one size. */
@Composable
internal fun rowTitleStyle(): TextStyle = BoxTheme.type.rowTitle.copy(fontSize = 16.sp, lineHeight = 20.sp)

/** Width a regular row with a photo and a place leaves for its name, beside figures [figureWidth] wide. */
internal fun rowTitleWidth(cardWidth: Dp, figureWidth: Dp): Dp =
    cardWidth - RowPhotoWidth - PhotoToText - RowLeadWidth - 10.dp - figureWidth - RowInset

@Composable
private fun BoxScope.RowPhotoPanel(photo: RowPhoto, size: RowSize) {
    when (photo) {
        is RowPhoto.Driver -> DriverPhoto(driver = photo.driver, scale = if (size == RowSize.Tall) 1.16f else 1.22f, headroom = 0.08f)
        is RowPhoto.Team -> TeamLogoPanel(photo.team, photo.label)
    }
}

/** Size of a team's logo in the photo of a [RankingRow]. */
private val RowLogoSize = 34.dp

/** A team's white logo, small and crisp, centred on its colour; the [label] when there is no logo. */
@Composable
private fun BoxScope.TeamLogoPanel(team: TeamVisual?, label: String?) {
    val logo = team?.logoUrl
    var failed by remember(logo) { mutableStateOf(logo.isNullOrBlank()) }
    Box(
        Modifier
            .matchParentSize()
            .background(panelColor(team?.color)),
        contentAlignment = Alignment.Center,
    ) {
        if (!failed) {
            AsyncImage(
                model = logo,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                onState = { state -> if (state is AsyncImagePainter.State.Error) failed = true },
                modifier = Modifier.size(RowLogoSize),
            )
        } else {
            val text = (label ?: team?.abbreviation).orEmpty()
            if (text.isNotBlank()) {
                Text(
                    text = text.uppercase(),
                    style = BoxTheme.type.code.copy(fontSize = 15.sp, lineHeight = 15.sp),
                    color = Color.White.copy(alpha = 0.9f),
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}

/**
 * The figures against the right edge of a standings row: [value] (points) over [caption] (the gap
 * to the leader), right-aligned, at least [minWidth] wide so a list's figures share one edge.
 */
@Composable
internal fun RowFigure(value: String, caption: String?, modifier: Modifier = Modifier, minWidth: Dp = RowFigureWidth) {
    Column(
        modifier = modifier.widthIn(min = minWidth),
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(text = value, style = BoxTheme.type.rowFigure.copy(fontSize = 18.sp), color = BoxTheme.colors.text, maxLines = 1, softWrap = false)
        if (caption != null) {
            Text(
                text = caption,
                style = BoxTheme.type.timing.copy(fontSize = 13.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold),
                color = BoxTheme.colors.text2,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

/** Least width of the figures of a standings row. */
internal val RowFigureWidth = 44.dp

/** A plain subtitle for a [RankingRow]; parts that are null or blank are left out. */
internal fun rowSubtitle(vararg parts: String?): AnnotatedString =
    AnnotatedString(parts.filterNot { it.isNullOrBlank() }.joinToString(" · "))

/** A subtitle with a [marker] in its own [color] after the plain parts, such as "Fastest lap". */
internal fun rowSubtitle(parts: List<String?>, marker: String?, color: Color): AnnotatedString = buildAnnotatedString {
    val plain = parts.filterNot { it.isNullOrBlank() }.joinToString(" · ")
    append(plain)
    if (marker != null) {
        if (plain.isNotEmpty()) append(" · ")
        withStyle(SpanStyle(color = color)) { append(marker) }
    }
}

/** Skeleton of a [RankingRow] at its size, with or without the [photo]. */
@Composable
internal fun RankingRowSkeleton(size: RowSize = RowSize.Regular, photo: Boolean = true) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(size.height),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (photo) {
            SkeletonBlock(
                Modifier
                    .width(RowPhotoWidth)
                    .fillMaxHeight(),
                shape = SquareShape,
            )
            Spacer(Modifier.width(PhotoToText))
        } else {
            Spacer(Modifier.width(RowInset))
        }
        Box(Modifier.width(RowLeadWidth)) { SkeletonBar(16.dp, 16.dp) }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            SkeletonBar(124.dp, 13.dp)
            SkeletonBar(82.dp, 10.dp)
        }
        SkeletonBar(48.dp, 14.dp)
        Spacer(Modifier.width(RowInset))
    }
}

/** Skeleton of a [RowsCard] of [rows] ranking rows at their size. */
@Composable
internal fun RowsCardSkeleton(rows: Int, modifier: Modifier = Modifier, tall: Boolean = false, photo: Boolean = true) {
    RowsCard(modifier) {
        repeat(rows) { RankingRowSkeleton(size = if (tall) RowSize.Tall else RowSize.Regular, photo = photo) }
    }
}

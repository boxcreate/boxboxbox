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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.f1tracker.ui.design.BoxIcons
import com.f1tracker.ui.design.BoxTheme
import com.f1tracker.ui.design.components.PositionChange
import com.f1tracker.ui.design.components.SkeletonBlock

/*
 * A standings card: the leader's photo forms the side (a driver) or the top (a team's car) of the
 * card, and the card continues with the title and the top three, points against the right edge.
 */

/** One line of a ranking inside a card: position, name, change and points. */
internal class StandingsLine(
    val position: Int,
    val name: String,
    val points: String,
    val change: Int = 0,
)

/**
 * A ranking card: the leader's photo forms the left side of the card ([photoOnTop] puts it across
 * the top instead, for a team's car), and the card continues with the title and the top three,
 * points against the right edge.
 */
@Composable
internal fun StandingsCard(
    title: String,
    lines: List<StandingsLine>,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    photoWidth: Float = 0.42f,
    photoOnTop: Boolean = false,
    photo: @Composable BoxScope.() -> Unit,
) {
    val colors = BoxTheme.colors
    val base = modifier
        .fillMaxWidth()
        .clip(CardShape)
        .background(colors.card)
        .tap("Open the ${title.lowercase()} standings", onClick)
    if (photoOnTop) {
        Column(base) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(TeamPhotoHeight),
                content = photo,
            )
            StandingsBody(title, lines, Modifier.height(StandingsCardHeight - 6.dp))
        }
    } else {
        Row(base.height(StandingsCardHeight)) {
            Box(
                Modifier
                    .fillMaxWidth(photoWidth)
                    .fillMaxHeight(),
                content = photo,
            )
            StandingsBody(title, lines, Modifier.weight(1f).fillMaxHeight())
        }
    }
}

@Composable
private fun StandingsBody(title: String, lines: List<StandingsLine>, modifier: Modifier) {
    val colors = BoxTheme.colors
    val type = BoxTheme.type
    BoxWithConstraints(modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 10.dp)) {
        val nameStyle = sharedFit(lines.take(3).map { it.name } + ReferenceName, type.rowTitle.copy(fontSize = 16.sp), maxWidth - 22.dp - 8.dp - 40.dp)
        Column(Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(28.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(text = title, style = type.labelStrong.copy(fontSize = 14.sp), color = colors.text2, maxLines = 1, modifier = Modifier.weight(1f))
                Icon(BoxIcons.ChevronRight, contentDescription = null, tint = colors.text2, modifier = Modifier.size(16.dp))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.SpaceEvenly) {
                lines.take(3).forEach { line -> StandingsRow(line, nameStyle) }
            }
        }
    }
}

/**
 * One ranked line, the compact [RankingRow]: the position, the name in [nameStyle], a position
 * change and the points against the right edge.
 */
@Composable
internal fun StandingsRow(line: StandingsLine, nameStyle: TextStyle) {
    RankingRow(
        title = line.name,
        lead = line.position.toString(),
        size = RowSize.Compact,
        titleStyle = nameStyle,
        trailing = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                PositionChange(delta = line.change)
                Text(
                    text = line.points,
                    style = BoxTheme.type.rowFigure.copy(fontSize = 18.sp),
                    color = BoxTheme.colors.text,
                    maxLines = 1,
                    softWrap = false,
                    textAlign = TextAlign.End,
                    modifier = Modifier
                        .padding(start = 8.dp)
                        .widthIn(min = 40.dp),
                )
            }
        },
    )
}

/**
 * Ranked lines in the standings style, outside a [StandingsCard]: position, name and points against
 * the right edge, the names sharing one size. Use it to extend a card with the next places, such as
 * the teams behind a champion.
 */
@Composable
internal fun StandingsRows(lines: List<StandingsLine>, modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val nameStyle = sharedFit(
            lines.map { it.name } + ReferenceName,
            BoxTheme.type.rowTitle.copy(fontSize = 16.sp),
            maxWidth - 22.dp - 8.dp - 40.dp,
        )
        Column(Modifier.fillMaxWidth()) {
            lines.forEach { line -> StandingsRow(line, nameStyle) }
        }
    }
}

/** Height of a [StandingsCard]. */
internal val StandingsCardHeight = 168.dp

/** Skeleton of a [StandingsCard]. */
@Composable
internal fun StandingsCardSkeleton(modifier: Modifier = Modifier, photoOnTop: Boolean = false) {
    if (photoOnTop) {
        Column(
            modifier
                .fillMaxWidth()
                .clip(CardShape)
                .background(BoxTheme.colors.card),
        ) {
            SkeletonBlock(
                Modifier
                    .fillMaxWidth()
                    .height(TeamPhotoHeight),
                shape = SquareShape,
            )
            Box(Modifier.height(StandingsCardHeight - 6.dp))
        }
        return
    }
    Row(
        modifier
            .fillMaxWidth()
            .height(StandingsCardHeight)
            .clip(CardShape)
            .background(BoxTheme.colors.card),
    ) {
        SkeletonBlock(
            Modifier
                .fillMaxWidth(0.42f)
                .fillMaxHeight(),
            shape = SquareShape,
        )
        Column(
            Modifier
                .weight(1f)
                .padding(start = 14.dp, end = 16.dp, top = 18.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            SkeletonBar(56.dp, 12.dp)
            repeat(3) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SkeletonBar(12.dp, 16.dp)
                    Spacer(Modifier.width(10.dp))
                    SkeletonBar(72.dp, 13.dp)
                    Spacer(Modifier.weight(1f))
                    SkeletonBar(28.dp, 16.dp)
                }
            }
        }
    }
}

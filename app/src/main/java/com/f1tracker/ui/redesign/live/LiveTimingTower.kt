package com.f1tracker.ui.redesign.live

import com.f1tracker.ui.design.components.color
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Spacer
import androidx.compose.animation.core.tween
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.ContentScale
import coil.compose.AsyncImage
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.f1tracker.ui.design.BoxIcons
import com.f1tracker.ui.design.BoxShapes
import com.f1tracker.ui.design.BoxTheme
import com.f1tracker.ui.design.components.GroupDivider
import com.f1tracker.ui.design.components.PillChip
import com.f1tracker.ui.design.components.PillChipSize
import com.f1tracker.ui.design.components.PillChipVariant
import com.f1tracker.ui.design.components.PositionChange
import com.f1tracker.ui.design.components.SegmentStatus
import com.f1tracker.ui.design.components.SkeletonBlock
import com.f1tracker.ui.design.components.TeamBar
import com.f1tracker.ui.design.components.TyreBadge
import com.f1tracker.ui.design.rowClickable
import com.f1tracker.ui.design.paddock.CardCarousel
import com.f1tracker.ui.design.paddock.NoticeCard
import com.f1tracker.ui.design.paddock.CardShape
import com.f1tracker.ui.design.paddock.DriverPhoto
import com.f1tracker.ui.design.paddock.FitWidth
import com.f1tracker.ui.design.paddock.Gutter
import com.f1tracker.ui.design.paddock.TopThreeCard
import com.f1tracker.ui.design.paddock.TopThreeEntry
import com.f1tracker.ui.design.paddock.shortName
import com.f1tracker.ui.design.paddock.tap
import com.f1tracker.ui.design.paddock.CardSectionHeader
import com.f1tracker.ui.design.paddock.cardRows
import com.f1tracker.ui.design.paddock.RowSeparator
import com.f1tracker.ui.design.paddock.CardTopFrame
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

/** Height of one tower row. */
internal val TowerRowHeight = 46.dp

/** Height of the column header bar above the tower. */
internal val TowerToolbarHeight = 40.dp

private val RowStart = 12.dp
private val RowEnd = 14.dp
private val ColumnGap = 8.dp
private val PositionWidth = 24.dp
private val LastLapWidth = 68.dp
private val FigureWidth = 76.dp
private val StopsWidth = 34.dp
private val TyreWidth = 38.dp
private val AvatarSize = 30.dp
private val CodeWidth = 44.dp
private val ToggleSegmentWidth = 68.dp
private val TogglePadding = 3.dp
private val StatusChipSize = PillChipSize(height = 22.dp, horizontalPadding = 8.dp, fontSize = 11.sp)

/**
 * Timing page: the tower as one card, its column headings on top and a row per driver beneath,
 * then the battles as a swipe of cards with the two drivers' photos, and the passes. Rows are keyed
 * by racing number, so they slide to their new place when positions change. At the chequered flag
 * the podium leads the page as a top-three card.
 */
@Composable
internal fun TimingPage(
    tower: TimingTowerUi,
    showGapToLeader: Boolean,
    onGapModeChange: (Boolean) -> Unit,
    onDriverClick: (String) -> Unit,
    listState: LazyListState,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
    chequered: Boolean = false,
) {
    val rows = tower.rows
    LazyColumn(
        state = listState,
        contentPadding = contentPadding,
        modifier = modifier.fillMaxSize(),
    ) {
        if (tower.rows.isEmpty()) {
            item(key = "timing-empty", contentType = "notice") {
                NoticeCard(
                    title = "Waiting for timing",
                    message = "Driver times appear here as soon as the session produces them.",
                    modifier = Modifier.padding(top = 14.dp),
                )
            }
            return@LazyColumn
        }
        val podium = if (chequered && tower.mode == TowerMode.Race) rows.filter { !it.retired }.take(3) else emptyList()
        if (podium.size == 3) {
            item(key = "flag-header", contentType = "header") {
                CardSectionHeader(title = "Chequered flag", action = "Provisional", first = true)
            }
            item(key = "flag-podium", contentType = "podium") {
                FlagPodium(podium = podium, onDriverClick = onDriverClick)
            }
            item(key = "timing-header", contentType = "header") {
                CardSectionHeader(title = "Classification")
            }
        }
        item(key = "timing-toolbar", contentType = "toolbar") {
            CardTopFrame(modifier = Modifier.padding(top = if (podium.size == 3) 0.dp else 12.dp), divider = true) {
                TowerToolbar(
                    tower = tower,
                    showGapToLeader = showGapToLeader,
                    onGapModeChange = onGapModeChange,
                )
            }
        }
        cardRows(
            items = rows,
            key = { it.racingNumber },
            contentType = "tower-row",
            continues = true,
            separator = RowSeparator.Hairline,
            animatePlacement = true,
        ) { row ->
            TowerRowItem(
                row = row,
                mode = tower.mode,
                showGapToLeader = showGapToLeader,
                showLastLap = tower.hasLastLaps && tower.mode == TowerMode.Timed,
                showTyre = tower.hasTyres,
                showStops = tower.mode == TowerMode.Race,
                showSegments = tower.hasSegments,
                onClick = onDriverClick,
            )
        }
        if (tower.battles.isNotEmpty()) {
            item(key = "battles-header", contentType = "header") {
                val inRange = tower.battles.sumOf { it.cars.size }
                CardSectionHeader(title = "Battles", action = "$inRange cars within a second")
            }
            item(key = "battles", contentType = "battles") {
                CardCarousel(
                    items = tower.battles,
                    key = { it.key },
                    resetKey = Unit,
                ) { battle, width ->
                    BattleCard(battle = battle, onDriverClick = onDriverClick, modifier = Modifier.width(width))
                }
            }
        }
        if (tower.mode == TowerMode.Race) {
            item(key = "passes-header", contentType = "header") {
                CardSectionHeader(
                    title = "Passes",
                    action = if (tower.passes.isEmpty()) null else "${tower.passes.size} on track",
                )
            }
            if (tower.passes.isEmpty()) {
                item(key = "passes-empty", contentType = "notice") {
                    LiveCard {
                        Text(
                            text = "Passes on track appear here as they happen.",
                            style = BoxTheme.type.label,
                            color = BoxTheme.colors.textSoft,
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 20.dp),
                        )
                    }
                }
            } else {
                cardRows(
                    items = tower.passes,
                    key = { "pass-" + it.key },
                    contentType = "pass",
                    separator = RowSeparator.Hairline,
                    animatePlacement = true,
                ) { pass -> PassRow(pass) }
            }
        }
    }
}

/** The podium at the chequered flag: the top three's photos, names and gaps, the winner first. */
@Composable
private fun FlagPodium(podium: List<TowerRow>, onDriverClick: (String) -> Unit) {
    val entries = remember(podium.map { it.racingNumber to it.gapToLeader }) {
        podium.mapIndexed { index, row ->
            val driver = liveDriver(row.racingNumber, row.code, row.teamColor, row.headshotUrl, row.fullName)
            TopThreeEntry(
                driver = driver,
                position = index + 1,
                name = driver.shortName(),
                figure = if (index == 0) "Winner" else row.gapToLeader?.takeIf { it != "Leader" } ?: row.primary,
            )
        }
    }
    val winner = entries.first()
    TopThreeCard(
        entries = entries,
        title = "${winner.name} wins",
        note = podium.firstOrNull { it.fastestLap }?.let { row -> row.bestLap?.let { "Fastest ${row.code} $it" } },
        onClick = { onDriverClick(podium.first().racingNumber) },
        clickLabel = "Open ${winner.name}",
        modifier = Modifier.padding(horizontal = Gutter),
    )
}

/** Height of a [BattleCard]. */
private val BattleCardHeight = 120.dp

/**
 * One battle as a card: the car in front and the car at the back of the group as photos facing
 * each other across the card, and between them the places it covers, the codes in order with the
 * interval between each pair, and "Closing" when a car is gaining on the one ahead.
 */
@Composable
private fun BattleCard(battle: BattleUi, onDriverClick: (String) -> Unit, modifier: Modifier = Modifier) {
    val colors = BoxTheme.colors
    val type = BoxTheme.type
    val front = battle.cars.first()
    val back = battle.cars.last()
    Row(
        modifier = modifier
            .height(BattleCardHeight)
            .clip(CardShape)
            .background(colors.card)
            .semantics(mergeDescendants = true) {
                contentDescription = "Battle for P${battle.fromPosition} to P${battle.toPosition}: " +
                    battle.cars.joinToString(", ") { it.code }
            },
    ) {
        BattlePhoto(car = front, onDriverClick = onDriverClick)
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .padding(horizontal = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = "Battle for P${battle.fromPosition}",
                style = type.label,
                color = colors.textSoft,
                maxLines = 1,
            )
            Spacer(Modifier.height(8.dp))
            FitWidth {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    battle.cars.forEachIndexed { index, car ->
                        if (index > 0) {
                            Text(
                                text = battle.gaps.getOrNull(index - 1).orEmpty(),
                                style = type.timing,
                                color = colors.green,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                        Text(
                            text = car.code,
                            style = type.figure.copy(fontSize = 20.sp, lineHeight = 22.sp),
                            color = colors.text,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }
            if (battle.closing) {
                Spacer(Modifier.height(8.dp))
                Text(text = "Closing", style = type.labelStrong, color = colors.green, maxLines = 1)
            }
        }
        BattlePhoto(car = back, onDriverClick = onDriverClick)
    }
}

/** A driver of a battle on the team colour, a third of the card wide; tapping it opens the driver. */
@Composable
private fun BattlePhoto(car: BattleCar, onDriverClick: (String) -> Unit) {
    val driver = rememberLiveDriver(car.racingNumber, car.code, car.teamColor)
    Box(
        modifier = Modifier
            .width(96.dp)
            .fillMaxHeight()
            .tap("Open ${car.code}") { onDriverClick(car.racingNumber) },
    ) {
        DriverPhoto(driver = driver, scale = 1.1f, headroom = 0.08f)
    }
}

/** A pass on track: the lap, the car that passed and the car it passed, and the place gained. */
@Composable
private fun PassRow(pass: PassUi) {
    val colors = BoxTheme.colors
    val type = BoxTheme.type
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .semantics(mergeDescendants = true) {
                contentDescription = buildString {
                    pass.lap?.let { append("Lap ").append(it).append(", ") }
                    append(pass.car.code).append(" passed ").append(pass.passed?.code ?: "a car")
                    pass.position?.let { append(" for P").append(it) }
                }
            }
            .padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(modifier = Modifier.width(52.dp)) {
            Text(text = pass.lap?.let { "Lap $it" }.orEmpty(), style = type.labelStrong, color = colors.textSoft, maxLines = 1)
            Text(text = pass.timeLabel?.removeSuffix(" pm")?.removeSuffix(" am").orEmpty(), style = type.micro, color = colors.text3, maxLines = 1)
        }
        TeamMark(logoUrl = pass.car.teamLogoUrl, teamColor = pass.car.teamColor.orTeamFallback())
        Text(text = pass.car.code, style = type.timingCode.copy(fontSize = 15.sp), color = colors.text, maxLines = 1)
        Text(text = "passed", style = type.label, color = colors.text3, maxLines = 1)
        pass.passed?.let { other ->
            Text(text = other.code, style = type.timingCode.copy(fontSize = 15.sp), color = colors.text2, maxLines = 1)
        }
        Spacer(Modifier.weight(1f))
        pass.position?.let { Text(text = "P$it", style = type.rowFigure, color = colors.text, maxLines = 1) }
    }
}

/** Placeholder with the size and shape of the tower card's headings and its first [rows] rows. */
@Composable
internal fun TimingSkeleton(modifier: Modifier = Modifier, rows: Int = 12) {
    Column(
        modifier = modifier
            .padding(horizontal = Gutter)
            .fillMaxWidth()
            .clip(CardShape)
            .background(BoxTheme.colors.card),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(TowerToolbarHeight)
                .padding(start = RowStart, end = RowEnd),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            SkeletonBlock(Modifier.size(width = 132.dp, height = 10.dp), shape = BoxShapes.badge)
            SkeletonBlock(Modifier.size(width = 76.dp, height = 24.dp), shape = BoxShapes.pill)
        }
        GroupDivider(start = 0.dp)
        repeat(rows) { index ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(TowerRowHeight)
                    .padding(start = RowStart, end = RowEnd),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(ColumnGap),
            ) {
                Box(Modifier.width(PositionWidth), contentAlignment = Alignment.Center) {
                    SkeletonBlock(Modifier.size(width = 14.dp, height = 14.dp), shape = BoxShapes.badge)
                }
                SkeletonBlock(Modifier.size(24.dp), shape = RoundedCornerShape(7.dp))
                SkeletonBlock(Modifier.size(width = 40.dp, height = 13.dp), shape = BoxShapes.badge)
                Spacer(Modifier.weight(1f))
                SkeletonBlock(Modifier.size(width = 52.dp, height = 13.dp), shape = BoxShapes.badge)
                Box(Modifier.width(TyreWidth), contentAlignment = Alignment.Center) {
                    SkeletonBlock(Modifier.size(18.dp), shape = CircleShape)
                }
                Box(Modifier.width(StopsWidth), contentAlignment = Alignment.Center) {
                    SkeletonBlock(Modifier.size(width = 10.dp, height = 13.dp), shape = BoxShapes.badge)
                }
            }
            if (index < rows - 1) GroupDivider(start = RowStart + PositionWidth + ColumnGap)
        }
    }
}

@Composable
private fun TowerToolbar(
    tower: TimingTowerUi,
    showGapToLeader: Boolean,
    onGapModeChange: (Boolean) -> Unit,
) {
    val colors = BoxTheme.colors
    val type = BoxTheme.type
    val header = type.micro.copy(fontWeight = FontWeight.Bold)
    // Column headings sit over the tower's columns; the gap heading switches between the interval
    // to the car ahead and the gap to the leader in races.
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(TowerToolbarHeight)
            .padding(start = RowStart, end = RowEnd),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(ColumnGap),
    ) {
        Text(
            text = if (tower.mode == TowerMode.Race) "Pos" else "P",
            style = header,
            color = colors.text3,
            textAlign = TextAlign.Center,
            modifier = Modifier.width(PositionWidth),
        )
        val cut = tower.rows.firstOrNull { it.knockoutLineBelow }?.position
        Text(
            text = if (tower.mode == TowerMode.Timed && cut != null) "Driver · out below P$cut" else "Driver",
            style = header,
            color = if (tower.mode == TowerMode.Timed && cut != null) colors.lost else colors.text3,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .padding(start = 3.dp + 10.dp),
        )
        if (tower.hasLastLaps && tower.mode == TowerMode.Timed) {
            Text(
                text = "Last lap",
                style = header,
                color = colors.text3,
                textAlign = TextAlign.End,
                modifier = Modifier.width(LastLapWidth),
            )
        }
        Box(Modifier.width(FigureWidth), contentAlignment = Alignment.CenterEnd) {
            if (tower.mode == TowerMode.Race) {
                PillChip(
                    text = if (showGapToLeader) "Leader" else "Interval",
                    size = PillChipSize.Small,
                    trailingIcon = BoxIcons.ChevronDown,
                    onClick = { onGapModeChange(!showGapToLeader) },
                )
            } else {
                Text(text = "Gap", style = header, color = colors.text3, textAlign = TextAlign.End)
            }
        }
        if (tower.hasTyres) {
            Text(
                text = "Tyre",
                style = header,
                color = colors.text3,
                textAlign = TextAlign.Center,
                modifier = Modifier.width(TyreWidth),
            )
        }
        if (tower.mode == TowerMode.Race) {
            Text(
                text = "Pits",
                style = header,
                color = colors.text3,
                textAlign = TextAlign.Center,
                modifier = Modifier.width(StopsWidth),
            )
        }
    }
}

@Composable
private fun TowerRowItem(
    row: TowerRow,
    mode: TowerMode,
    showGapToLeader: Boolean,
    showLastLap: Boolean,
    showTyre: Boolean,
    showStops: Boolean,
    onClick: (String) -> Unit,
    showSegments: Boolean = false,
) {
    val colors = BoxTheme.colors
    val type = BoxTheme.type
    val figure = if (mode == TowerMode.Race && showGapToLeader) row.gapToLeader else row.primary
    val teamColor = row.teamColor.orTeamFallback()
    val description = remember(row, figure, mode, showGapToLeader) { rowDescription(row, figure, mode, showGapToLeader) }
    val knockout = colors.lost
    val segmentColors = colors
    val pitWash = colors.pit.copy(alpha = 0.10f)
    // A place just gained or lost washes the row green or red until the feed clears the flag.
    val flash by animateColorAsState(
        targetValue = when (row.placeChange) {
            1 -> colors.green.copy(alpha = 0.16f)
            -1 -> colors.lost.copy(alpha = 0.16f)
            else -> Color.Transparent
        },
        animationSpec = tween(durationMillis = 450),
        label = "placeFlash",
    )
    val leaderWash = colors.text.copy(alpha = 0.03f)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(TowerRowHeight)
            .rowClickable(onClickLabel = "Open driver details") { onClick(row.racingNumber) }
            .clearAndSetSemantics {
                contentDescription = description
                role = Role.Button
                onClick(label = "Open driver details") { onClick(row.racingNumber); true }
            }
            .drawBehind {
                when {
                    row.inPit -> drawRect(pitWash)
                    row.position == "1" -> drawRect(leaderWash)
                }
                if (flash.alpha > 0f) drawRect(flash)
                // The current lap's mini sectors as a thin strip along the bottom edge, in place
                // of the divider: it fills in as the car goes round, without taking any width.
                if (showSegments && row.segments.isNotEmpty() && !row.retired) {
                    val left = (RowStart + PositionWidth + ColumnGap).toPx()
                    val right = size.width - RowEnd.toPx()
                    val height = 3.dp.toPx()
                    val gap = 1.5.dp.toPx()
                    val sectorGap = 5.dp.toPx()
                    val groups = row.segmentGroups.ifEmpty { listOf(row.segments.size) }
                    val count = row.segments.size
                    val width = ((right - left) - gap * (count - groups.size) - sectorGap * (groups.size - 1)) / count
                    if (width > 0f) {
                        var x = left
                        var index = 0
                        groups.forEachIndexed { groupIndex, groupSize ->
                            repeat(groupSize) { inGroup ->
                                val status = row.segments.getOrNull(index) ?: SegmentStatus.None
                                drawRoundRect(
                                    color = status.color(segmentColors),
                                    topLeft = Offset(x, size.height - height),
                                    size = Size(width, height),
                                    cornerRadius = CornerRadius(height / 2f),
                                )
                                x += width + if (inGroup < groupSize - 1) gap else 0f
                                index++
                            }
                            if (groupIndex < groups.size - 1) x += sectorGap
                        }
                    }
                }
                if (row.knockoutLineBelow) {
                    val stroke = 1.5.dp.toPx()
                    val y = size.height - stroke / 2f
                    drawLine(
                        color = knockout,
                        start = Offset(0f, y),
                        end = Offset(size.width, y),
                        strokeWidth = stroke,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx())),
                    )
                }
            }
            .alpha(if (row.dimmed) 0.45f else 1f)
            .padding(start = RowStart, end = RowEnd),
        horizontalArrangement = Arrangement.spacedBy(ColumnGap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = row.position,
            style = type.timingPosition,
            color = colors.text,
            textAlign = TextAlign.Center,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.width(PositionWidth),
        )
        TeamMark(logoUrl = row.teamLogoUrl, teamColor = teamColor)
        // Driver code with its tags on one line: places gained or lost, penalty, investigation and
        // the fastest lap fill the space between the code and the gap.
        // Children in priority order; a tag that does not fit is left out rather than cut.
        FitRow(
            spacing = 6.dp,
            modifier = Modifier
                .weight(1f)
                .padding(start = 2.dp),
        ) {
            Text(row.code, style = type.timingCode.copy(fontSize = 16.sp), color = colors.text, maxLines = 1, softWrap = false)
            // Stewards' matters in the broadcast style: a solid red box for a penalty not yet
            // served and a solid yellow badge for an open investigation.
            row.penalty?.let { penalty -> SolidTag(text = penalty, container = colors.lost, content = Color.White) }
            if (row.underInvestigation) {
                Box(
                    modifier = Modifier
                        .size(18.dp)
                        .clip(CircleShape)
                        .background(colors.yellow)
                        .semantics { contentDescription = "Under investigation" },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(text = "!", style = type.tiny.copy(fontWeight = FontWeight.Black, fontSize = 12.sp), color = colors.ground)
                }
            }
            if (row.blackAndWhiteFlag) RowTag(text = "Warning", color = colors.yellow)
            if (row.subline.isNotEmpty() && row.sublineAlert) RowTag(text = row.subline, color = colors.lost)
            if (row.positionChange != 0) {
                PositionChange(
                    delta = row.positionChange,
                    style = type.timingSmall.copy(fontSize = 11.sp, lineHeight = 13.sp, fontWeight = FontWeight.ExtraBold),
                )
            }
            if (row.fastestLap) RowTag(text = "FL", color = colors.purple)
        }
        if (showLastLap) {
            Text(
                text = row.lastLap.orEmpty(),
                style = type.timingSmall.copy(fontSize = 12.sp, lineHeight = 14.sp),
                color = row.lastLapColor.lapColor(colors),
                textAlign = TextAlign.End,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.width(LastLapWidth),
            )
        }
        Box(Modifier.width(FigureWidth), contentAlignment = Alignment.CenterEnd) {
            when {
                row.retired -> Text("Out", style = type.timingCode.copy(fontSize = 13.sp), color = colors.lost, maxLines = 1)
                row.inPit -> PillChip(
                    text = "Pit",
                    variant = PillChipVariant.Filled,
                    accent = colors.pit,
                    contentColor = colors.ground,
                    size = StatusChipSize,
                    fontWeight = FontWeight.ExtraBold,
                )
                figure == "Leader" -> Text(
                    text = "Leader",
                    style = type.timingCode.copy(fontSize = 13.sp),
                    color = colors.text2,
                    maxLines = 1,
                    softWrap = false,
                )
                figure != null -> {
                    // In races, an interval under one second (the overtake-mode range) is green,
                    // and a car closing on the one ahead gets a small up marker.
                    val inRange = mode == TowerMode.Race && !showGapToLeader && row.inOvertakeRange
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        if (mode == TowerMode.Race && !showGapToLeader && row.catching) {
                            Text(
                                text = "▲",
                                style = type.tiny.copy(fontSize = 8.sp),
                                color = colors.green,
                                maxLines = 1,
                            )
                        }
                        Text(
                            text = figure,
                            style = if (figure.length > 7) type.timing.copy(fontSize = 13.sp) else type.timing,
                            color = when {
                                mode == TowerMode.Timed && row.position == "1" -> colors.purple
                                inRange -> colors.green
                                else -> colors.text
                            },
                            textAlign = TextAlign.End,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }
        }
        if (showTyre) {
            Row(
                modifier = Modifier.width(TyreWidth),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.End),
            ) {
                if (row.tyre != null) {
                    TyreBadge(compound = row.tyre, size = 18.dp)
                    Text(
                        text = row.tyreAge?.toString().orEmpty(),
                        style = type.timingSmall.copy(fontSize = 11.sp, lineHeight = 13.sp),
                        color = colors.text2,
                        maxLines = 1,
                        modifier = Modifier.widthIn(min = 12.dp),
                    )
                }
            }
        }
        if (showStops) {
            Text(
                text = row.pitStops?.toString() ?: "–",
                style = type.timing.copy(fontSize = 14.sp),
                color = if ((row.pitStops ?: 0) > 0) colors.text else colors.text3,
                textAlign = TextAlign.Center,
                maxLines = 1,
                modifier = Modifier.width(StopsWidth),
            )
        }
    }
}

private fun rowDescription(row: TowerRow, figure: String?, mode: TowerMode, gapToLeader: Boolean): String = buildString {
    append("Position ").append(row.position).append(", ").append(row.fullName)
    row.teamName?.let { append(", ").append(it) }
    when {
        row.retired -> append(", retired")
        row.inPit -> append(", in pit")
    }
    if (figure == "Leader" && !row.inPit) {
        append(", leading")
    } else if (figure != null && !row.inPit) {
        append(", ")
        when {
            mode == TowerMode.Race && gapToLeader -> append("gap to leader ")
            mode == TowerMode.Race -> append("interval ")
            row.position == "1" -> append("fastest lap ")
            else -> append("gap ")
        }
        append(figure)
    }
    row.lastLap?.let { lap ->
        append(", last lap ").append(lap)
        row.lastLapColor.spoken()?.let { append(", ").append(it) }
    }
    row.tyre?.let { tyre ->
        append(", ").append(tyre.label).append(" tyre")
        row.tyreAge?.let { append(", ").append(it).append(if (it == 1) " lap" else " laps") }
    }
    if (row.subline.isNotEmpty() && !row.sublineAlert) append(", ").append(row.subline)
    if (row.positionChange > 0) append(", up ").append(row.positionChange).append(" from the grid")
    if (row.positionChange < 0) append(", down ").append(-row.positionChange).append(" from the grid")
    if (row.knockoutLineBelow) append(", last place above the knockout line")
}

/** A small tinted tag on a tower row, such as "+5s" or "FL". */
@Composable
private fun RowTag(text: String, color: Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(color.copy(alpha = 0.16f))
            .padding(horizontal = 5.dp, vertical = 1.dp),
    ) {
        Text(
            text = text,
            style = BoxTheme.type.tiny.copy(fontWeight = FontWeight.ExtraBold),
            color = color,
            maxLines = 1,
            softWrap = false,
        )
    }
}

/** A filled tag for the stewards' decisions on a tower row, such as an unserved "+5s". */
@Composable
private fun SolidTag(text: String, container: Color, content: Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(5.dp))
            .background(container)
            .padding(horizontal = 6.dp, vertical = 2.dp),
    ) {
        Text(
            text = text,
            style = BoxTheme.type.timingSmall.copy(fontSize = 11.sp, lineHeight = 13.sp, fontWeight = FontWeight.ExtraBold),
            color = content,
            maxLines = 1,
            softWrap = false,
        )
    }
}

/** The team's white logo on a small square of its colour, or the colour bar when there is no logo. */
@Composable
private fun TeamMark(logoUrl: String?, teamColor: Color) {
    if (logoUrl == null) {
        TeamBar(color = teamColor, height = 26.dp, width = 3.dp)
        return
    }
    Box(
        modifier = Modifier
            .size(24.dp)
            .clip(RoundedCornerShape(7.dp))
            .background(teamColor.copy(alpha = 0.30f)),
        contentAlignment = Alignment.Center,
    ) {
        AsyncImage(
            model = logoUrl,
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier.size(16.dp),
        )
    }
}

/**
 * Lays its children out in a row in order and stops at the first child that would not fit, so
 * lower-priority tags drop out whole on narrow rows instead of being cut.
 */
@Composable
internal fun FitRow(spacing: Dp, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Layout(content = content, modifier = modifier) { measurables, constraints ->
        val gap = spacing.roundToPx()
        val placeables = measurables.map { it.measure(Constraints()) }
        val shown = ArrayList<androidx.compose.ui.layout.Placeable>(placeables.size)
        var used = 0
        for (placeable in placeables) {
            val needed = if (shown.isEmpty()) placeable.width else used + gap + placeable.width
            if (needed > constraints.maxWidth) break
            used = needed
            shown += placeable
        }
        val height = (shown.maxOfOrNull { it.height } ?: 0).coerceAtLeast(constraints.minHeight)
        layout(constraints.maxWidth, height) {
            var x = 0
            shown.forEach { placeable ->
                placeable.placeRelative(x, (height - placeable.height) / 2)
                x += placeable.width + gap
            }
        }
    }
}

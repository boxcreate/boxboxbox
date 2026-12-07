package com.f1tracker.ui.design

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.f1tracker.ui.design.components.BoxButtonSize
import com.f1tracker.ui.design.components.BoxCard
import com.f1tracker.ui.design.components.BoxDestination
import com.f1tracker.ui.design.components.BoxHeader
import com.f1tracker.ui.design.components.BoxNavBar
import com.f1tracker.ui.design.components.ColumnGroupCard
import com.f1tracker.ui.design.components.ColumnPlaceholder
import com.f1tracker.ui.design.components.CountdownDisplay
import com.f1tracker.ui.design.components.DriverColumnCard
import com.f1tracker.ui.design.components.DriverRow
import com.f1tracker.ui.design.components.EmptyState
import com.f1tracker.ui.design.components.Hairline
import com.f1tracker.ui.design.components.LiveBadge
import com.f1tracker.ui.design.components.MiniSectorBar
import com.f1tracker.ui.design.components.PillChip
import com.f1tracker.ui.design.components.PillChipSize
import com.f1tracker.ui.design.components.PillChipVariant
import com.f1tracker.ui.design.components.PositionChange
import com.f1tracker.ui.design.components.PrimaryButton
import com.f1tracker.ui.design.components.RaceControlIcon
import com.f1tracker.ui.design.components.RaceControlKind
import com.f1tracker.ui.design.components.RadioClipCard
import com.f1tracker.ui.design.components.RadioClipRow
import com.f1tracker.ui.design.components.SecondaryButton
import com.f1tracker.ui.design.components.SectionHeader
import com.f1tracker.ui.design.components.SegmentStatus
import com.f1tracker.ui.design.components.SegmentedTabs
import com.f1tracker.ui.design.components.SkeletonBlock
import com.f1tracker.ui.design.components.StatTile
import com.f1tracker.ui.design.components.StatTileSize
import com.f1tracker.ui.design.components.TeamBar
import com.f1tracker.ui.design.components.TeamColumnCard
import com.f1tracker.ui.design.components.TrackCorner
import com.f1tracker.ui.design.components.TrackMap
import com.f1tracker.ui.design.components.TrackMapStyle
import com.f1tracker.ui.design.components.TyreBadge
import com.f1tracker.ui.design.components.TyreCompound
import com.f1tracker.ui.design.components.UnderlineTabs
import com.f1tracker.ui.design.components.WeatherPill
import com.f1tracker.ui.design.components.flagColors
import com.f1tracker.ui.design.components.flagGlow

/**
 * Reference sheet of the design system with sample data, for building screens.
 *
 * Images load from the network and stay empty in the IDE preview.
 */
@Preview(name = "Design catalog", widthDp = 390, heightDp = 3200, backgroundColor = 0xFF000000, showBackground = true)
@Composable
fun DesignCatalog() {
    BoxTheme {
        val colors = BoxTheme.colors
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.ground),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = BoxDimens.navBarClearance),
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                BoxHeader(updateAvailable = true)
                BoxHeader(onBack = {}, onShare = {})
                NextRaceCardSample()
                ThisWeekendSample()
                ChampionshipSample()
                ControlsSample()
                LiveSample()
                CircuitSample()
                RadioSample()
                ResultsSample()
                LoadingSample()
            }
            var destination by remember { mutableStateOf(BoxDestination.Today) }
            BoxNavBar(
                selected = destination,
                onSelect = { destination = it },
                isLive = true,
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
    }
}

@Composable
private fun NextRaceCardSample() {
    val colors = BoxTheme.colors
    BoxCard(
        shape = BoxShapes.hero,
        color = Color.Transparent,
        border = BorderStroke(1.dp, colors.text.copy(alpha = 0.07f)),
        modifier = Modifier
            .padding(horizontal = BoxDimens.cardInset)
            .fillMaxWidth(),
    ) {
        Box(Modifier.flagGlow(flagColors("United Arab Emirates"))) {
            TrackMap(
                points = SampleTrack,
                aspectRatio = SampleTrackAspect,
                style = TrackMapStyle.Background,
                modifier = Modifier.matchParentSize(),
            )
            Column(Modifier.padding(20.dp)) {
                Text("Round 23 of 23", style = BoxTheme.type.label, color = colors.text2)
                Spacer(Modifier.height(14.dp))
                Text("ABU DHABI\nGRAND PRIX", style = BoxTheme.type.displaySmall, color = colors.text)
                Spacer(Modifier.height(6.dp))
                Text("Yas Marina Circuit", style = BoxTheme.type.label, color = colors.text2)
                Spacer(Modifier.height(18.dp))
                Hairline(strong = true)
                Spacer(Modifier.height(16.dp))
                Text("Race starts in", style = BoxTheme.type.label, color = colors.text2)
                Spacer(Modifier.height(6.dp))
                CountdownDisplay(hours = 19, minutes = 55, seconds = 47)
                Spacer(Modifier.height(16.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Sun 6 Dec, 6:30 pm", style = BoxTheme.type.buttonSecondary, color = colors.text, modifier = Modifier.weight(1f))
                    WeatherPill(text = "27°C, dry")
                }
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PrimaryButton(text = "Remind me", icon = BoxIcons.Bell, onClick = {}, modifier = Modifier.weight(1f).height(46.dp))
                    SecondaryButton(text = "Add to calendar", icon = BoxIcons.CalendarAdd, onClick = {}, modifier = Modifier.weight(1f).height(46.dp))
                }
            }
        }
    }
}

@Composable
private fun ThisWeekendSample() {
    Column(verticalArrangement = Arrangement.spacedBy(BoxDimens.sectionGap)) {
        SectionHeader(title = "This weekend", actionLabel = "All sessions", onAction = {})
        Row(
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = BoxDimens.cardInset),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            ColumnGroupCard(title = "Qualifying", meta = "Pole 1:23.956", columnsHeight = 166.dp, modifier = Modifier.width(300.dp)) {
                SampleDrivers.forEachIndexed { index, driver ->
                    DriverColumnCard(
                        headshotUrl = driver.headshot,
                        code = driver.code,
                        teamAbbreviation = driver.team,
                        teamColor = driver.color,
                        value = "P${index + 1}",
                        valueStyle = BoxTheme.type.figure.copy(fontSize = BoxTheme.type.figure.fontSize * 0.92f),
                        contentDescription = driver.name,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            ColumnGroupCard(title = "Practice 3", meta = "Sat, 4:00 pm", columnsHeight = 166.dp, modifier = Modifier.width(300.dp)) {
                repeat(3) { ColumnPlaceholder(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun ChampionshipSample() {
    val colors = BoxTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(BoxDimens.sectionGap)) {
        SectionHeader(title = "Championship", actionLabel = "Standings", onAction = {})
        ColumnGroupCard(
            title = "Drivers",
            meta = "After round 22",
            modifier = Modifier.padding(horizontal = BoxDimens.cardInset),
        ) {
            SampleDrivers.forEachIndexed { index, driver ->
                DriverColumnCard(
                    headshotUrl = driver.headshot,
                    code = driver.code,
                    teamAbbreviation = driver.team,
                    teamColor = driver.color,
                    position = "${index + 1}",
                    value = driver.points,
                    contentDescription = driver.name,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        ColumnGroupCard(
            title = "Teams",
            meta = "After round 22",
            columnsHeight = 142.dp,
            modifier = Modifier.padding(horizontal = BoxDimens.cardInset),
        ) {
            TeamColumnCard(teamName = "Mercedes", teamColor = Color(0xFF27F4D2), position = "1", points = "709", modifier = Modifier.weight(1f))
            TeamColumnCard(teamName = "Ferrari", teamColor = Color(0xFFE8002D), position = "2", points = "531", modifier = Modifier.weight(1f))
            TeamColumnCard(teamName = "Red Bull", teamColor = Color(0xFF3671C6), position = "3", points = "456", modifier = Modifier.weight(1f))
        }
        ColumnGroupCard(
            title = "Qatar Grand Prix",
            meta = "29 Nov",
            modifier = Modifier.padding(horizontal = BoxDimens.cardInset),
        ) {
            val medals = listOf(colors.yellow, colors.medalSilver, colors.medalBronze)
            val times = listOf("1:23:58.209", "+31.476", "+33.017")
            SampleDrivers.forEachIndexed { index, driver ->
                DriverColumnCard(
                    headshotUrl = driver.headshot,
                    code = driver.code,
                    teamAbbreviation = driver.team,
                    teamColor = driver.color,
                    position = "${index + 1}",
                    positionColor = medals[index],
                    value = times[index],
                    valueStyle = BoxTheme.type.labelStrong.copy(fontWeight = FontWeight.ExtraBold, fontFeatureSettings = "tnum"),
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun ControlsSample() {
    val colors = BoxTheme.colors
    var segment by remember { mutableIntStateOf(0) }
    var tab by remember { mutableIntStateOf(0) }
    var filter by remember { mutableIntStateOf(0) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionHeader(title = "Controls", actionLabel = "Static note")
        SegmentedTabs(
            tabs = listOf("Drivers", "Teams"),
            selectedIndex = segment,
            onSelect = { segment = it },
            large = true,
            modifier = Modifier.padding(horizontal = 16.dp).fillMaxWidth(),
        )
        UnderlineTabs(tabs = listOf("Race", "Qualifying", "Story", "Highlights"), selectedIndex = tab, onSelect = { tab = it })
        Row(
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            listOf("Latest", "Social", "News", "Videos", "Podcasts").forEachIndexed { index, label ->
                PillChip(
                    text = label,
                    size = PillChipSize.Large,
                    variant = if (index == filter) PillChipVariant.Selected else PillChipVariant.Tonal,
                    role = Role.Tab,
                    onClick = { filter = index },
                )
            }
        }
        Row(
            modifier = Modifier.padding(horizontal = BoxDimens.contentInset),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            PillChip(text = "57 laps")
            PillChip(text = "5.419 km")
            PillChip(text = "Antonelli", leadingIcon = BoxIcons.Trophy, leadingIconTint = colors.yellow)
            PillChip(text = "2026", size = PillChipSize(34.dp, 12.dp, 13.sp), trailingIcon = BoxIcons.ChevronDown, onClick = {})
        }
        Row(
            modifier = Modifier.padding(horizontal = BoxDimens.contentInset),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PillChip(text = "Champion", variant = PillChipVariant.Filled, size = PillChipSize.ExtraSmall, leadingIcon = BoxIcons.Trophy)
            PillChip(text = "This weekend", size = PillChipSize.Small, accent = colors.pink)
            PillChip(text = "Fastest lap", size = PillChipSize.Compact, accent = colors.purple)
        }
        Row(
            modifier = Modifier.padding(horizontal = BoxDimens.contentInset),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            PrimaryButton(text = "Notify me", onClick = {}, size = BoxButtonSize.Compact)
            SecondaryButton(text = "Add to calendar", onClick = {}, size = BoxButtonSize.Compact)
        }
        Row(
            modifier = Modifier.padding(horizontal = BoxDimens.cardInset),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            StatTile(value = "5.281", unit = "km", label = "Lap length", modifier = Modifier.weight(1f))
            StatTile(value = "16", label = "Corners", modifier = Modifier.weight(1f))
        }
        Row(
            modifier = Modifier.padding(horizontal = BoxDimens.cardInset),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            StatTile(value = "1:27.389", label = "Last lap", size = StatTileSize.Compact, modifier = Modifier.weight(1f))
            StatTile(value = "1:26.880", label = "Best lap", caption = "Lap 29", valueColor = colors.green, size = StatTileSize.Compact, modifier = Modifier.weight(1f))
            StatTile(value = "Medium", label = "Tyre", caption = "17 laps", valueColor = colors.yellow, size = StatTileSize.Compact, modifier = Modifier.weight(1f))
        }
    }
}

@Composable
private fun LiveSample() {
    val colors = BoxTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LiveBadge()
            Text("Abu Dhabi GP", style = BoxTheme.type.rowTitle, color = colors.text)
            Text("Race", style = BoxTheme.type.rowTitle.copy(fontWeight = FontWeight.Normal), color = colors.text2)
        }
        Row(
            modifier = Modifier.padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            PillChip(text = "Track clear", size = PillChipSize.Compact, accent = colors.green, showDot = true)
            PillChip(text = "Track 28.4°", size = PillChipSize.Compact, contentColor = colors.textSoft)
            PillChip(text = "Air 25.1°", size = PillChipSize.Compact, contentColor = colors.textSoft)
        }
        SegmentedTabs(
            tabs = listOf("Timing", "Tyres", "Messages", "Stream"),
            selectedIndex = 0,
            onSelect = {},
            modifier = Modifier.padding(horizontal = 16.dp).fillMaxWidth(),
        )
        TimingRowSample(position = 1, change = 1, color = Color(0xFF27F4D2), code = "ANT", compound = TyreCompound.Medium, age = 18)
        TimingRowSample(position = 2, change = -1, color = Color(0xFF3671C6), code = "HAD", compound = TyreCompound.Medium, age = 17)
        TimingRowSample(position = 8, change = 0, color = Color(0xFFE8002D), code = "HAM", compound = TyreCompound.Soft, age = 0, inPit = true)
        Row(
            modifier = Modifier.padding(horizontal = BoxDimens.contentInset),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            RaceControlKind.entries.forEach { RaceControlIcon(kind = it) }
        }
    }
}

@Composable
private fun TimingRowSample(
    position: Int,
    change: Int,
    color: Color,
    code: String,
    compound: TyreCompound,
    age: Int,
    inPit: Boolean = false,
) {
    val colors = BoxTheme.colors
    val statuses = if (inPit) {
        List(24) { if (it < 20) SegmentStatus.Yellow else SegmentStatus.Pit }
    } else {
        List(24) { index -> listOf(SegmentStatus.Yellow, SegmentStatus.Green, SegmentStatus.Yellow, SegmentStatus.Purple)[index % 4] }
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(50.dp)
            .background(if (inPit) colors.pit.copy(alpha = 0.08f) else Color.Transparent)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Column(Modifier.width(22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("$position", style = BoxTheme.type.timingPosition, color = colors.text)
            PositionChange(delta = change)
        }
        TeamBar(color = color, height = 30.dp)
        Column(Modifier.width(40.dp)) {
            Text(code, style = BoxTheme.type.timingCode, color = colors.text)
            Text("1 stop", style = BoxTheme.type.tiny, color = colors.text3)
        }
        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
            MiniSectorBar(segments = statuses, groupSizes = listOf(5, 9, 10))
        }
        Column(Modifier.width(60.dp), horizontalAlignment = Alignment.End) {
            Text(if (position == 1) "Leader" else "+1.204", style = BoxTheme.type.timing.copy(fontSize = BoxTheme.type.timingCode.fontSize), color = colors.text)
            Text("1:27.112", style = BoxTheme.type.timingSmall, color = colors.green)
        }
        TyreBadge(compound = compound, age = age, modifier = Modifier.width(26.dp))
    }
}

@Composable
private fun CircuitSample() {
    val colors = BoxTheme.colors
    BoxCard(
        shape = BoxShapes.mediaLarge,
        color = colors.mapSurface,
        border = BorderStroke(1.dp, colors.text.copy(alpha = 0.06f)),
        modifier = Modifier
            .padding(horizontal = BoxDimens.cardInset)
            .fillMaxWidth()
            .height(232.dp),
    ) {
        TrackMap(
            points = SampleTrack,
            aspectRatio = SampleTrackAspect,
            corners = SampleCorners,
            contentDescription = "Yas Marina Circuit layout, 16 corners",
            modifier = Modifier
                .fillMaxSize()
                .padding(12.dp),
        )
    }
}

@Composable
private fun RadioSample() {
    var playing by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(BoxDimens.sectionGap)) {
        SectionHeader(title = "Team radio", actionLabel = "All clips", onAction = {})
        RadioClipRow(
            driverName = "Isack Hadjar",
            context = "after pole, Abu Dhabi",
            headshotUrl = SampleDrivers[0].headshot,
            teamColor = SampleDrivers[0].color,
            duration = "0:09",
            isPlaying = playing,
            progress = 0.37f,
            onPlayToggle = { playing = !playing },
            modifier = Modifier.padding(horizontal = BoxDimens.cardInset),
        )
        Row(
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = BoxDimens.cardInset),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SampleDrivers.forEach { driver ->
                RadioClipCard(
                    driverName = driver.name.substringAfter(' '),
                    context = "Lap 33",
                    headshotUrl = driver.headshot,
                    teamColor = driver.color,
                    duration = "0:09",
                    isPlaying = false,
                    progress = 0f,
                    onPlayToggle = {},
                )
            }
        }
    }
}

@Composable
private fun ResultsSample() {
    val colors = BoxTheme.colors
    Column {
        SampleDrivers.forEachIndexed { index, driver ->
            DriverRow(
                name = driver.name,
                team = driver.teamName,
                headshotUrl = driver.headshot,
                teamColor = driver.color,
                position = "${index + 4}",
                trailing = {
                    Column(horizontalAlignment = Alignment.End) {
                        Text("+34.254", style = BoxTheme.type.timing, color = colors.text)
                        PositionChange(
                            delta = if (index == 1) -2 else 2,
                            suffix = "from P6",
                            style = BoxTheme.type.micro.copy(fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"),
                        )
                    }
                },
            )
        }
    }
}

@Composable
private fun LoadingSample() {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            modifier = Modifier.padding(horizontal = BoxDimens.cardInset),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SkeletonBlock(Modifier.size(48.dp), shape = CircleShape)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SkeletonBlock(Modifier.width(180.dp).height(14.dp))
                SkeletonBlock(Modifier.width(120.dp).height(12.dp))
            }
        }
        SkeletonBlock(
            modifier = Modifier
                .padding(horizontal = BoxDimens.cardInset)
                .fillMaxWidth()
                .height(120.dp),
            shape = BoxShapes.card,
        )
        EmptyState(
            title = "2027 calendar",
            message = "Not out yet. It shows up here the day it is announced.",
            icon = BoxIcons.Calendar,
            actionLabel = "Notify me",
            onAction = {},
        )
    }
}

private class SampleDriver(
    val name: String,
    val code: String,
    val team: String,
    val teamName: String,
    val color: Color,
    val points: String,
    val headshot: String,
)

private val SampleDrivers = listOf(
    SampleDriver(
        name = "Kimi Antonelli",
        code = "ANT",
        team = "MER",
        teamName = "Mercedes",
        color = Color(0xFF27F4D2),
        points = "427",
        headshot = "https://media.formula1.com/image/upload/q_auto:best/v1740000000/common/f1/2026/mercedes/andant01/2026mercedesandant01right.webp",
    ),
    SampleDriver(
        name = "Max Verstappen",
        code = "VER",
        team = "RBR",
        teamName = "Red Bull Racing",
        color = Color(0xFF3671C6),
        points = "316",
        headshot = "https://media.formula1.com/image/upload/q_auto:best/v1740000000/common/f1/2026/redbullracing/maxver01/2026redbullracingmaxver01right.webp",
    ),
    SampleDriver(
        name = "George Russell",
        code = "RUS",
        team = "MER",
        teamName = "Mercedes",
        color = Color(0xFF27F4D2),
        points = "282",
        headshot = "https://media.formula1.com/image/upload/q_auto:best/v1740000000/common/f1/2026/mercedes/georus01/2026mercedesgeorus01right.webp",
    ),
)

private const val SampleTrackAspect = 1000f / 634f

private val SampleCorners = listOf(
    TrackCorner(1, Offset(0.450f, 0.674f)), TrackCorner(2, Offset(0.604f, 0.590f)),
    TrackCorner(3, Offset(0.607f, 0.361f)), TrackCorner(4, Offset(0.722f, 0.448f)),
    TrackCorner(5, Offset(0.940f, 0.294f)), TrackCorner(6, Offset(0.280f, 0.095f)),
    TrackCorner(7, Offset(0.332f, 0.211f)), TrackCorner(8, Offset(0.192f, 0.232f)),
    TrackCorner(9, Offset(0.081f, 0.906f)), TrackCorner(10, Offset(0.165f, 0.618f)),
    TrackCorner(11, Offset(0.185f, 0.540f)), TrackCorner(12, Offset(0.236f, 0.421f)),
    TrackCorner(13, Offset(0.231f, 0.592f)), TrackCorner(14, Offset(0.334f, 0.546f)),
    TrackCorner(15, Offset(0.243f, 0.303f)), TrackCorner(16, Offset(0.358f, 0.258f)),
)

/** Yas Marina outline from the approved mockup, normalised to a 1000 x 634 box. */
private val SampleTrack: List<Offset> = floatArrayOf(
    0.398f, 0.329f, 0.405f, 0.363f, 0.412f, 0.402f, 0.420f, 0.444f, 0.427f, 0.483f, 0.435f, 0.526f,
    0.443f, 0.569f, 0.451f, 0.601f, 0.460f, 0.622f, 0.473f, 0.629f, 0.487f, 0.627f, 0.502f, 0.621f,
    0.521f, 0.611f, 0.537f, 0.600f, 0.558f, 0.582f, 0.577f, 0.558f, 0.587f, 0.524f, 0.591f, 0.486f,
    0.598f, 0.450f, 0.615f, 0.416f, 0.639f, 0.398f, 0.666f, 0.395f, 0.694f, 0.395f, 0.721f, 0.395f,
    0.750f, 0.391f, 0.778f, 0.381f, 0.804f, 0.372f, 0.832f, 0.362f, 0.858f, 0.351f, 0.878f, 0.342f,
    0.890f, 0.333f, 0.900f, 0.321f, 0.906f, 0.306f, 0.905f, 0.289f, 0.897f, 0.277f, 0.886f, 0.270f,
    0.872f, 0.266f, 0.855f, 0.265f, 0.836f, 0.264f, 0.813f, 0.260f, 0.789f, 0.253f, 0.764f, 0.246f,
    0.738f, 0.239f, 0.714f, 0.233f, 0.688f, 0.225f, 0.661f, 0.218f, 0.632f, 0.210f, 0.601f, 0.202f,
    0.571f, 0.193f, 0.540f, 0.185f, 0.512f, 0.177f, 0.483f, 0.169f, 0.454f, 0.161f, 0.416f, 0.150f,
    0.387f, 0.142f, 0.358f, 0.134f, 0.336f, 0.130f, 0.320f, 0.130f, 0.309f, 0.130f, 0.302f, 0.135f,
    0.300f, 0.145f, 0.302f, 0.156f, 0.304f, 0.169f, 0.303f, 0.183f, 0.292f, 0.191f, 0.280f, 0.200f,
    0.267f, 0.210f, 0.250f, 0.226f, 0.234f, 0.244f, 0.217f, 0.267f, 0.201f, 0.295f, 0.186f, 0.329f,
    0.172f, 0.367f, 0.157f, 0.406f, 0.144f, 0.443f, 0.130f, 0.481f, 0.115f, 0.522f, 0.101f, 0.566f,
    0.088f, 0.612f, 0.079f, 0.661f, 0.071f, 0.709f, 0.066f, 0.750f, 0.062f, 0.783f, 0.060f, 0.810f,
    0.068f, 0.833f, 0.082f, 0.851f, 0.100f, 0.853f, 0.114f, 0.842f, 0.125f, 0.823f, 0.133f, 0.797f,
    0.137f, 0.764f, 0.137f, 0.727f, 0.135f, 0.688f, 0.133f, 0.647f, 0.132f, 0.605f, 0.138f, 0.567f,
    0.149f, 0.530f, 0.164f, 0.499f, 0.184f, 0.482f, 0.200f, 0.473f, 0.214f, 0.470f, 0.225f, 0.472f,
    0.231f, 0.485f, 0.234f, 0.502f, 0.235f, 0.522f, 0.242f, 0.538f, 0.253f, 0.550f, 0.266f, 0.553f,
    0.282f, 0.550f, 0.295f, 0.541f, 0.303f, 0.524f, 0.307f, 0.505f, 0.305f, 0.483f, 0.300f, 0.457f,
    0.294f, 0.427f, 0.287f, 0.393f, 0.278f, 0.357f, 0.275f, 0.321f, 0.283f, 0.286f, 0.299f, 0.260f,
    0.322f, 0.228f, 0.340f, 0.212f, 0.356f, 0.206f, 0.367f, 0.207f, 0.377f, 0.219f, 0.382f, 0.235f,
    0.387f, 0.259f, 0.392f, 0.288f, 0.396f, 0.320f,
).toList().chunked(2) { (x, y) -> Offset(x, y) }

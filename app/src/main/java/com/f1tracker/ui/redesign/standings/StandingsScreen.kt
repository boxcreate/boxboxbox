package com.f1tracker.ui.redesign.standings

import androidx.compose.animation.Crossfade
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.f1tracker.data.SeasonConfig
import com.f1tracker.ui.design.BoxMotion
import com.f1tracker.ui.design.BoxTheme
import com.f1tracker.ui.design.components.CollapsingHeaderLayout
import com.f1tracker.ui.design.paddock.*
import com.f1tracker.ui.design.paddock.Gutter
import com.f1tracker.ui.design.paddock.NoticeCard
import com.f1tracker.ui.design.paddock.SkeletonBar
import com.f1tracker.ui.design.paddock.TopThreeCard
import com.f1tracker.ui.design.paddock.TopThreeCardSkeleton
import com.f1tracker.ui.design.paddock.TopThreeEntry
import com.f1tracker.ui.design.paddock.TopThreeTitleHeight
import com.f1tracker.ui.viewmodels.RaceViewModel
import com.f1tracker.ui.viewmodels.StandingsViewModel
import java.time.Year

private const val DriversTab = 0

/** Championship pages of the Standings tab, in pager order. */
enum class StandingsTab { Drivers, Teams }

/** Content state of one standings page. */
private enum class PageStatus { Loading, Empty, Ready }

/**
 * Standings tab: the drivers' and constructors' championships for a selectable season.
 *
 * A context line and the season picker scroll away above the Drivers and Teams switch, which stays
 * pinned, with the pages fading out beneath it. Each championship is one card: the leaders' photos
 * form its top (the drivers on their team colours with their race numbers, the teams' whole cars),
 * a trophy line calls out the champion once the title can no longer be lost, and the rest of the
 * table continues inside the same card as rows, each with a small photo on the team colour.
 *
 * [requestedTab], when set, brings that championship to the front, for example when the screen is
 * opened from the drivers' or the teams' card on the Today tab; [onRequestedTabShown] reports that
 * the request has been applied, so that the caller can clear it. Without a request the screen keeps
 * the page that was last shown.
 */
@Composable
fun StandingsScreen(
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
    requestedTab: StandingsTab? = null,
    onRequestedTabShown: () -> Unit = {},
    standingsViewModel: StandingsViewModel = hiltViewModel(),
    raceViewModel: RaceViewModel = hiltViewModel(),
) {
    val selectedYear by standingsViewModel.selectedYear.collectAsState()
    val driverStandings by standingsViewModel.driverStandings.collectAsState()
    val constructorStandings by standingsViewModel.constructorStandings.collectAsState()
    val isLoading by standingsViewModel.isLoading.collectAsState()
    val error by standingsViewModel.error.collectAsState()
    val allRaces by raceViewModel.allRaces.collectAsState()
    val lastRaceResult by raceViewModel.lastRaceResult.collectAsState()

    DisposableEffect(standingsViewModel) {
        onDispose { standingsViewModel.resetToCurrentYear() }
    }

    val drivers = remember(driverStandings, selectedYear) {
        driverStandings.orEmpty().toDriverRows(selectedYear)
    }
    val teams = remember(constructorStandings, driverStandings, selectedYear) {
        constructorStandings.orEmpty().toTeamRows(selectedYear, driverStandings.orEmpty())
    }
    val remaining = remember(selectedYear, allRaces, lastRaceResult) {
        remainingRounds(selectedYear, allRaces, lastRaceResult)
    }
    val championDecided = remember(drivers, remaining) { isTitleDecided(drivers, remaining) }
    val teamsDecided = remember(teams, remaining) { isConstructorsTitleDecided(teams, remaining) }
    val context = remember(selectedYear, allRaces, lastRaceResult) {
        standingsContext(selectedYear, allRaces, lastRaceResult)
    }
    // The season the shown standings belong to. Right after a season is picked the previous
    // season's standings are still in place for a moment; they are not shown under the new year.
    var dataYear by remember { mutableStateOf(selectedYear) }
    LaunchedEffect(driverStandings, constructorStandings, isLoading, error) {
        if (!isLoading) dataYear = selectedYear
    }

    StandingsContent(
        contentPadding = contentPadding,
        selectedYear = selectedYear,
        availableYears = SeasonConfig.AVAILABLE_YEARS.map { it.toString() },
        onSelectYear = { year -> if (year != selectedYear) standingsViewModel.selectYear(year) },
        context = context,
        isLoading = isLoading || driverStandings == null || dataYear != selectedYear,
        drivers = drivers,
        teams = teams,
        championDecided = championDecided,
        teamsDecided = teamsDecided,
        onRetry = { standingsViewModel.loadStandings() },
        requestedTab = requestedTab,
        onRequestedTabShown = onRequestedTabShown,
        modifier = modifier,
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun StandingsContent(
    contentPadding: PaddingValues,
    selectedYear: String,
    availableYears: List<String>,
    onSelectYear: (String) -> Unit,
    context: String?,
    isLoading: Boolean,
    drivers: List<DriverStandingRow>,
    teams: List<TeamStandingRow>,
    championDecided: Boolean,
    teamsDecided: Boolean,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    requestedTab: StandingsTab? = null,
    onRequestedTabShown: () -> Unit = {},
) {
    val colors = BoxTheme.colors
    val pagerState = rememberPagerState(initialPage = requestedTab?.ordinal ?: DriversTab) { StandingsTab.entries.size }
    // A saved page takes precedence over the initial page, so a request is applied here as well.
    val currentOnRequestedTabShown by rememberUpdatedState(onRequestedTabShown)
    LaunchedEffect(requestedTab) {
        if (requestedTab != null) {
            if (pagerState.currentPage != requestedTab.ordinal) pagerState.scrollToPage(requestedTab.ordinal)
            currentOnRequestedTabShown()
        }
    }
    val driverList = rememberLazyListState()
    val teamList = rememberLazyListState()
    var shownYear by rememberSaveable { mutableStateOf(selectedYear) }
    LaunchedEffect(selectedYear) {
        if (selectedYear != shownYear) {
            shownYear = selectedYear
            driverList.scrollToItem(0)
            teamList.scrollToItem(0)
        }
    }
    val bottomPadding = contentPadding.calculateBottomPadding() + PageBottom
    val pastSeason = remember(selectedYear) { (selectedYear.toIntOrNull() ?: Int.MAX_VALUE) < Year.now().value }

    CollapsingHeaderLayout(
        modifier = modifier
            .fillMaxSize()
            .padding(top = contentPadding.calculateTopPadding()),
        header = {
            StandingsHeader(
                context = context ?: "$selectedYear season",
                season = selectedYear,
                seasons = availableYears,
                onSelectSeason = onSelectYear,
            )
        },
        pinned = {
            Box(
                Modifier
                    .fillMaxWidth()
                    // Solid behind the switch, then fading out over the top of the page, so rows
                    // scrolling beneath it dissolve instead of being cut, as under the app header.
                    .drawBehind {
                        drawRect(colors.ground)
                        val fade = PinnedFade.toPx()
                        drawRect(
                            brush = Brush.verticalGradient(
                                0f to colors.ground,
                                0.45f to colors.ground.copy(alpha = 0.8f),
                                1f to colors.ground.copy(alpha = 0f),
                                startY = size.height,
                                endY = size.height + fade,
                            ),
                            topLeft = Offset(0f, size.height),
                            size = Size(size.width, fade),
                        )
                    }
                    .padding(start = Gutter, end = Gutter, top = 8.dp, bottom = 4.dp),
            ) {
                CardSwitch(
                    options = listOf("Drivers", "Teams"),
                    pagerState = pagerState,
                    modifier = Modifier.semantics { contentDescription = "Championship" },
                )
            }
        },
        body = {
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize(),
                beyondBoundsPageCount = 1,
                verticalAlignment = Alignment.Top,
                key = { it },
            ) { page ->
                val isDrivers = page == DriversTab
                val rows = if (isDrivers) drivers.size else teams.size
                val status = when {
                    isLoading -> PageStatus.Loading
                    rows == 0 -> PageStatus.Empty
                    else -> PageStatus.Ready
                }
                StandingsPage(
                    status = status,
                    loading = { StandingsSkeleton(drivers = isDrivers, title = pastSeason, bottomPadding = bottomPadding) },
                    empty = {
                        val noConstructors = !isDrivers && drivers.isNotEmpty() &&
                            (selectedYear.toIntOrNull() ?: Int.MAX_VALUE) < FirstConstructorsSeason
                        StandingsNotice(
                            // Every season since 1950 has standings, so an empty page means they did not load.
                            message = if (noConstructors) {
                                "There was no constructors’ championship in $selectedYear. It began in $FirstConstructorsSeason."
                            } else {
                                "Standings for $selectedYear could not be loaded. Check your connection and try again."
                            },
                            onRetry = if (noConstructors) null else onRetry,
                        )
                    },
                    ready = {
                        if (isDrivers) {
                            DriversTable(drivers, selectedYear, championDecided, driverList, bottomPadding)
                        } else {
                            TeamsTable(teams, selectedYear, teamsDecided, teamList, bottomPadding)
                        }
                    },
                )
            }
        },
    )
}

/**
 * The season header on the ground, as on the Calendar tab: the standings' state as a section title,
 * such as "After round 22 of 24", with the season picker against the right edge.
 */
@Composable
private fun StandingsHeader(
    context: String,
    season: String,
    seasons: List<String>,
    onSelectSeason: (String) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = Gutter, end = Gutter, top = 4.dp)
            .height(48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = context,
            style = BoxTheme.type.sectionTitle.copy(fontSize = 20.sp, lineHeight = 24.sp, fontFeatureSettings = "tnum"),
            color = BoxTheme.colors.text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .semantics { heading() },
        )
        Spacer(Modifier.width(12.dp))
        SeasonPicker(season = season, seasons = seasons, onSelect = onSelectSeason)
    }
}

/**
 * One championship page. Loading, empty and loaded states crossfade in place; the loading
 * skeleton has the sizes of the loaded card.
 */
@OptIn(ExperimentalAnimationApi::class)
@Composable
private fun StandingsPage(
    status: PageStatus,
    loading: @Composable () -> Unit,
    empty: @Composable () -> Unit,
    ready: @Composable () -> Unit,
) {
    val transition = updateTransition(status, label = "standingsPage")
    transition.Crossfade(
        modifier = Modifier.fillMaxSize(),
        animationSpec = BoxMotion.fade(),
    ) { state ->
        when (state) {
            PageStatus.Loading -> loading()
            PageStatus.Empty -> empty()
            PageStatus.Ready -> ready()
        }
    }
}

/**
 * The drivers' championship as one card: the top three on their team colours with their race
 * numbers, the champion's trophy line once the title is decided, then every other driver as a row.
 */
@Composable
private fun DriversTable(
    drivers: List<DriverStandingRow>,
    season: String,
    championDecided: Boolean,
    state: LazyListState,
    bottomPadding: Dp,
) {
    val top = drivers.take(3)
    val field = drivers.drop(3)
    val entries = remember(top) {
        top.mapIndexed { index, driver ->
            TopThreeEntry(
                driver = driver.toVisual(),
                position = driver.position.toIntOrNull() ?: (index + 1),
                name = driver.familyName,
                figure = "${driver.points} pts",
            )
        }
    }
    val champion = top.firstOrNull()?.takeIf { championDecided }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val nameStyle = tableNameStyle(field.map { it.name } + ReferenceDriverName, maxWidth - Gutter * 2)
        LazyColumn(
            state = state,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = PageTop, bottom = bottomPadding),
        ) {
            cardTop(key = "drivers-top", closed = field.isEmpty()) {
                TopThreeCard(
                    entries = entries,
                    title = champion?.let { "$season World Champion" },
                    note = champion?.winsLabel,
                    leading = if (champion != null) {
                        { ChampionMark() }
                    } else {
                        null
                    },
                )
            }
            cardRows(field, key = { "driver-${it.key}" }, continues = true) { driver -> DriverRow(driver, nameStyle) }
        }
    }
}

@Composable
private fun DriverRow(driver: DriverStandingRow, nameStyle: androidx.compose.ui.text.TextStyle) {
    val visual = remember(driver) { driver.toVisual() }
    RankingRow(
        title = driver.name,
        photo = RowPhoto.Driver(visual),
        subtitle = rowSubtitle(driver.teamName),
        lead = driver.position,
        titleStyle = nameStyle,
        description = rowDescription(driver.position, driver.name, driver.teamName, driver.points, driver.gap),
        trailing = { RowFigure(value = driver.points, caption = driver.gap) },
    )
}

/**
 * The constructors' championship as one card: the three leading teams' cars, the champions' trophy
 * line once the title is decided, then every other team as a row with its logo.
 */
@Composable
private fun TeamsTable(
    teams: List<TeamStandingRow>,
    season: String,
    decided: Boolean,
    state: LazyListState,
    bottomPadding: Dp,
) {
    val field = teams.drop(3)
    val champion = teams.firstOrNull()?.takeIf { decided }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val nameStyle = tableNameStyle(field.map { it.name } + ReferenceTeamName, maxWidth - Gutter * 2)
        LazyColumn(
            state = state,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = PageTop, bottom = bottomPadding),
        ) {
            cardTop(key = "teams-top", closed = field.isEmpty()) {
                Column {
                    TeamTopThree(teams.take(3).map { it.toTopThree() })
                    if (champion != null) {
                        TopThreeTitleRow(
                            title = "$season Champions",
                            note = champion.winsLabel,
                            leading = { ChampionMark() },
                        )
                    }
                }
            }
            cardRows(field, key = { "team-${it.key}" }, continues = true) { team -> TeamRow(team, nameStyle) }
        }
    }
}

@Composable
private fun TeamRow(team: TeamStandingRow, nameStyle: androidx.compose.ui.text.TextStyle) {
    val visual = remember(team) { team.toVisual() }
    RankingRow(
        title = team.name,
        photo = RowPhoto.Team(visual, label = team.abbreviation),
        subtitle = rowSubtitle(team.driverNames),
        lead = team.position,
        titleStyle = nameStyle,
        description = rowDescription(team.position, team.name, team.driverNames, team.points, team.gap),
        trailing = { RowFigure(value = team.points, caption = team.gap) },
    )
}

private fun rowDescription(position: String, name: String, detail: String, points: String, gap: String?): String = buildString {
    append(position).append(", ").append(name)
    if (detail.isNotBlank()) append(", ").append(detail)
    append(", ").append(points).append(" points")
    if (gap != null) append(", ").append(gap.removePrefix(MinusSign)).append(" behind the leader")
}

/** A page that could not show standings: a quiet card with a retry action. */
@Composable
private fun StandingsNotice(message: String, onRetry: (() -> Unit)?) {
    Column(
        Modifier
            .fillMaxSize()
            .padding(top = PageTop),
    ) {
        NoticeCard(message = message, actionLabel = if (onRetry != null) "Retry" else null, onAction = onRetry)
    }
}

/** Skeleton of a standings page: the leaders and the rows of the card at their loaded sizes. */
@Composable
private fun StandingsSkeleton(drivers: Boolean, title: Boolean, bottomPadding: Dp) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = PageTop, bottom = bottomPadding),
        userScrollEnabled = false,
    ) {
        cardTop(key = "loading-top", closed = false) {
            if (drivers) {
                TopThreeCardSkeleton(title = title)
            } else {
                Column {
                    TeamTopThreeSkeleton()
                    if (title) TopThreeTitleRowSkeleton(titleWidth = 180.dp, noteWidth = 48.dp)
                }
            }
        }
        cardRows(List(SkeletonRows) { it }, continues = true) { RankingRowSkeleton() }
    }
}

/** Space between the pinned switch and the card; the fade beneath the switch covers it. */
private val PageTop = 12.dp

/** Height of the fade beneath the pinned switch. */
private val PinnedFade = 12.dp

/** Space between the end of the card and the navigation bar. */
private val PageBottom = 16.dp

private const val SkeletonRows = 8

/** First season with a constructors' championship. */
private const val FirstConstructorsSeason = 1958

/** A long full name every table measures its names against, so the size holds in every season. */
private const val ReferenceDriverName = "Alexander Albon"

/** A long team name every table measures its names against. */
private const val ReferenceTeamName = "Red Bull Racing"

@Preview(widthDp = 390, heightDp = 844, backgroundColor = 0xFF000000, showBackground = true)
@Composable
private fun StandingsPreview() {
    BoxTheme {
        StandingsContent(
            contentPadding = PaddingValues(top = 100.dp, bottom = 100.dp),
            selectedYear = "2026",
            availableYears = listOf("2026", "2025"),
            onSelectYear = {},
            context = "After round 22 of 24",
            isLoading = false,
            drivers = PreviewDrivers,
            teams = emptyList(),
            championDecided = true,
            teamsDecided = false,
            onRetry = {},
        )
    }
}

private val PreviewDrivers = listOf(
    previewDriver("1", "Kimi Antonelli", "Antonelli", "ANT", "Mercedes", "MER", 0xFF27F4D2, "427", "10 wins", null),
    previewDriver("2", "Max Verstappen", "Verstappen", "VER", "Red Bull Racing", "RBR", 0xFF3671C6, "316", "4 wins", "${MinusSign}111"),
    previewDriver("3", "George Russell", "Russell", "RUS", "Mercedes", "MER", 0xFF27F4D2, "282", "3 wins", "${MinusSign}145"),
    previewDriver("4", "Lewis Hamilton", "Hamilton", "HAM", "Ferrari", "FER", 0xFFE8002D, "275", "1 win", "${MinusSign}152"),
    previewDriver("5", "Lando Norris", "Norris", "NOR", "McLaren", "MCL", 0xFFFF8000, "274", "2 wins", "${MinusSign}153"),
)

private fun previewDriver(
    position: String,
    name: String,
    familyName: String,
    code: String,
    team: String,
    abbreviation: String,
    color: Long,
    points: String,
    wins: String,
    gap: String?,
) = DriverStandingRow(
    key = code,
    position = position,
    name = name,
    familyName = familyName,
    code = code,
    teamName = team,
    teamAbbreviation = abbreviation,
    teamColor = Color(color),
    points = points,
    pointsValue = points.toDouble(),
    winsLabel = wins,
    gap = gap,
    headshotUrl = null,
    numberArtUrl = null,
)

/** The names of a table share one size: the largest at which the longest name fits its row. */
@Composable
private fun tableNameStyle(names: List<String>, cardWidth: Dp): androidx.compose.ui.text.TextStyle =
    sharedFit(names, rowTitleStyle(), rowTitleWidth(cardWidth, RowFigureWidth), minSize = 12.sp)

/** This team as an entry of the shared [TeamTopThree]. */
private fun TeamStandingRow.toTopThree(): TeamTopThreeEntry =
    TeamTopThreeEntry(team = toVisual(), position = position, name = com.f1tracker.ui.design.components.shortTeamName(name), figure = "$points pts")

/** The trophy that marks a decided championship. */
@Composable
private fun ChampionMark() {
    androidx.compose.material3.Icon(
        com.f1tracker.ui.design.BoxIcons.Trophy,
        contentDescription = null,
        tint = BoxTheme.colors.text,
        modifier = Modifier.size(18.dp),
    )
}

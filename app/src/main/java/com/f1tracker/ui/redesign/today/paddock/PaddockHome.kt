package com.f1tracker.ui.redesign.today.paddock

import androidx.compose.foundation.layout.width
import com.f1tracker.ui.design.paddock.CardCarousel
import com.f1tracker.ui.games.openGame
import com.f1tracker.ui.games.GameCard
import com.f1tracker.ui.games.Game
import androidx.compose.ui.platform.LocalContext
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.f1tracker.ui.design.BoxMotion
import com.f1tracker.ui.redesign.round.DriverVisual
import com.f1tracker.ui.redesign.round.LoadState
import com.f1tracker.ui.redesign.round.SessionKind
import com.f1tracker.ui.redesign.round.WeekendSession
import com.f1tracker.ui.redesign.round.resolveDriver
import com.f1tracker.ui.redesign.round.valueOrNull
import com.f1tracker.ui.redesign.standings.StandingsTab
import com.f1tracker.ui.redesign.today.ChampionshipView
import com.f1tracker.ui.redesign.today.FinaleSummary
import com.f1tracker.ui.redesign.today.HomeActions
import com.f1tracker.ui.redesign.today.HomeContent
import com.f1tracker.ui.redesign.today.LiveLeader
import com.f1tracker.ui.redesign.today.TodayMode
import com.f1tracker.ui.redesign.today.TodayRace
import java.time.Instant
import com.f1tracker.ui.design.paddock.*

/**
 * The Paddock design of Home: people and machines, edge to edge.
 *
 * A full-bleed hero (the pole sitter before the race, the leader during it, the winner at the
 * flag, the champion after the season) runs under the header, with the top three as a card under
 * the photo whenever there is a ranking. Below, every block is a card that grows out of its photo:
 * the weekend's sessions swiped sideways, the championship leaders with their standings, Latest,
 * the last race's podium, team radio, the games and Fantasy.
 */
@Composable
internal fun PaddockHome(content: HomeContent, actions: HomeActions, contentPadding: PaddingValues) {
    LazyColumn(
        state = rememberLazyListState(),
        modifier = Modifier.fillMaxSize(),
        contentPadding = contentPadding,
    ) {
        when (val mode = content.mode) {
            is TodayMode.Weekend -> weekend(mode.race, content, actions)
            is TodayMode.OffSeason -> offSeason(mode, content, actions)
        }
        item(key = "bottom") { Spacer(Modifier.height(28.dp)) }
    }
}

/**
 * Home while the season loads: the hero's skeleton, then a section header and the championship's
 * skeleton, laid out as the loaded page so nothing jumps when it arrives.
 */
@Composable
internal fun PaddockHomeSkeleton(contentPadding: PaddingValues) {
    Column(
        Modifier
            .fillMaxSize()
            .padding(contentPadding),
    ) {
        PhotoHeroSkeleton()
        CardSectionHeader(title = "Championship")
        ChampionshipSkeleton()
    }
}

/** A list item; each block keeps its size across its states, so nothing below it jumps. */
private fun LazyListScope.block(key: String, content: @Composable () -> Unit) {
    item(key = key) { content() }
}

/** Switches a block between its states with a fade, sizing smoothly to the new state. */
@Composable
private fun <T> Switch(state: LoadState<T>, label: String, content: @Composable (LoadState<T>) -> Unit) {
    AnimatedContent(
        targetState = state,
        transitionSpec = {
            (fadeIn(BoxMotion.fade()) togetherWith fadeOut(BoxMotion.fade()))
                .using(SizeTransform(clip = false) { _, _ -> BoxMotion.resize() })
        },
        contentKey = { it::class },
        label = label,
    ) { content(it) }
}

/** What the weekend hero shows at [now]. */
private sealed interface HeroMoment {
    data class Live(val session: WeekendSession) : HeroMoment
    data class Next(val session: WeekendSession) : HeroMoment
    data object Done : HeroMoment
}

private fun heroMoment(race: TodayRace, now: Instant): HeroMoment {
    race.sessions.firstOrNull { it.isLive(now) }?.let { return HeroMoment.Live(it) }
    race.sessions.firstOrNull { !it.isFinished(now) }?.let { return HeroMoment.Next(it) }
    return HeroMoment.Done
}

private fun LazyListScope.weekend(race: TodayRace, content: HomeContent, actions: HomeActions) {
    val now = content.coarseNow.value
    val moment = heroMoment(race, now)
    val openRace = { actions.onOpenRound(race.season, race.round) }
    val raceTop = content.weekendTops[SessionKind.RACE]?.valueOrNull()

    item(key = "hero-${race.season}-${race.round}") {
        when (moment) {
            is HeroMoment.Live -> {
                val top = content.liveTop.value
                LiveHero(
                    race = race,
                    session = moment.session,
                    top = top?.leaders.orEmpty().map { it.toCard(raceLike = top?.raceLike ?: true, finished = false) },
                    lap = top?.lap,
                    raceLike = top?.raceLike ?: moment.session.kind.isRace,
                    extras = content.liveExtras,
                    fallback = heroSubject(race, moment.session, content)?.driver,
                    onOpenLive = actions.onOpenLive,
                )
            }
            is HeroMoment.Next -> CountdownHero(
                race = race,
                session = moment.session,
                subject = heroSubject(race, moment.session, content),
                forecast = content.forecast[moment.session.kind],
                geometry = content.geometry,
                now = content.now,
                onOpenRace = openRace,
            )
            HeroMoment.Done -> {
                val finished = content.finishedTop
                val lastRace = content.lastRace.valueOrNull()?.takeIf { it.season == race.season && it.round == race.round }
                val podium = when {
                    finished != null -> finished.leaders.map { it.toCard(raceLike = true, finished = true) }
                    raceTop != null -> raceTop.entries.map { entry ->
                        // The official podium carries the times once the last race is this one.
                        val official = lastRace?.podium?.firstOrNull { it.position == entry.position }?.value
                        entry.toCard(figure = shownValue(official) ?: if (entry.position == 1) "Winner" else null)
                    }
                    else -> emptyList()
                }
                FlagHero(
                    race = race,
                    podium = podium,
                    provisional = finished != null || raceTop?.meta == "Provisional",
                    geometry = content.geometry,
                    onOpenResults = openRace,
                )
            }
        }
    }

    // Every finished session with a result to show, newest first.
    val played = race.sessions
        .filter { it.isFinished(now) }
        .filter { content.weekendTops[it.kind].let { top -> top != null && top !is LoadState.Empty } }
        .asReversed()
    if (played.isNotEmpty()) {
        block("weekend-header") { CardSectionHeader(title = "This weekend", action = "All sessions", onAction = openRace) }
        block("weekend") { WeekendCarousel(sessions = played, tops = content.weekendTops, onOpen = openRace) }
    }
    championship(content, actions)
    latest(content, actions)
    lastRace(content, actions)
    radio(content, actions)
    games()
    fantasy(content, actions)
}

/** A car of the live or finished top three as a card entry: the leader's label, or the gap. */
private fun LiveLeader.toCard(raceLike: Boolean, finished: Boolean): TopThreeEntry {
    val known = visual?.canonical()
    val name = known?.familyName?.takeIf { it.isNotBlank() } ?: lastName ?: code
    val figure = when {
        retired -> "Out"
        raceLike && position == 1 -> if (finished) "Winner" else "Leader"
        else -> gap
    }
    return TopThreeEntry(
        driver = known ?: driverStandIn(code, name, teamColor),
        position = position,
        name = name,
        figure = figure,
    )
}

/**
 * Who the countdown features: the pole sitter before a race or sprint, the fastest driver of the
 * latest session before anything else, or the championship leader before the weekend starts.
 */
private fun heroSubject(race: TodayRace, next: WeekendSession, content: HomeContent): HeroSubject? {
    val tops = content.weekendTops
    if (next.kind.isRace) {
        val grid = if (next.kind == SessionKind.SPRINT) SessionKind.SPRINT_QUALIFYING else SessionKind.QUALIFYING
        tops[grid]?.valueOrNull()?.let { top ->
            val pole = top.entries.firstOrNull { it.position == 1 } ?: top.entries.firstOrNull()
            if (pole != null) {
                val time = top.meta?.takeIf { it.startsWith("Pole", ignoreCase = true) }?.substringAfter(' ')?.trim()
                val driver = pole.driver.canonical()
                return HeroSubject(driver, "${driver.shortName()} starts from pole", time)
            }
        }
    }
    race.sessions
        .filter { it.end <= content.coarseNow.value }
        .asReversed()
        .firstNotNullOfOrNull { session -> tops[session.kind]?.valueOrNull()?.let { session to it } }
        ?.let { (session, top) ->
            val first = top.entries.firstOrNull()?.driver?.canonical() ?: return@let null
            val line = when {
                session.kind.isQualifying -> "${first.shortName()} on pole for the ${session.kind.label.lowercase()}"
                session.kind.isRace -> "${first.shortName()} won the ${session.kind.label.lowercase()}"
                else -> "${first.shortName()} fastest in ${session.kind.label}"
            }
            return HeroSubject(first, line, metaFigure(top.meta))
        }
    val leader = content.championship.valueOrNull()?.drivers ?: return null
    val line = leader.lines.firstOrNull() ?: return null
    val visual = leader.leaderVisual() ?: return null
    if (visual.headshotUrl == null) return null
    return HeroSubject(visual, "${line.name} leads the championship", "${line.points} pts")
}

private fun LazyListScope.championship(content: HomeContent, actions: HomeActions) {
    val state = content.championship
    if (state is LoadState.Empty) return
    block("championship-header") { CardSectionHeader(title = "Championship", action = state.valueOrNull()?.note) }
    block("championship") {
        Switch(state, "championship") { shown ->
            when (shown) {
                LoadState.Loading, LoadState.Empty -> ChampionshipSkeleton()
                is LoadState.Ready -> ChampionshipCards(shown.value, actions.onOpenStandings)
                is LoadState.Failed -> NoticeCard(shown.message, actionLabel = "Try again", onAction = actions.onRetry)
            }
        }
    }
}

private fun LazyListScope.latest(content: HomeContent, actions: HomeActions) {
    val state = content.latest
    if (state is LoadState.Empty) return
    block("latest-header") { CardSectionHeader(title = "Latest", action = "Feed", onAction = actions.onOpenFeed) }
    block("latest") {
        Switch(state, "latest") { shown ->
            when (shown) {
                LoadState.Loading, LoadState.Empty -> NewsBentoSkeleton()
                is LoadState.Ready -> LatestNews(
                    blocks = shown.value,
                    onOpenArticle = actions.onOpenArticle,
                    onOpenVideo = actions.onOpenVideo,
                    onOpenReel = actions.onOpenReel,
                )
                is LoadState.Failed -> NoticeCard(shown.message, actionLabel = "Try again", onAction = actions.onRetryLatest)
            }
        }
    }
}

private fun LazyListScope.lastRace(content: HomeContent, actions: HomeActions) {
    val state = content.lastRace
    if (state is LoadState.Empty) return
    val ready = state.valueOrNull()
    block("last-race-header") {
        CardSectionHeader(
            title = "Last race",
            action = if (ready != null) "Race story" else null,
            onAction = ready?.let { { actions.onOpenStory(it.season, it.round) } },
        )
    }
    block("last-race") {
        Switch(state, "lastRace") { shown ->
            when (shown) {
                LoadState.Loading, LoadState.Empty -> TopThreeCardSkeleton(Modifier.padding(horizontal = Gutter))
                is LoadState.Ready -> LastRaceCard(shown.value, onOpen = { actions.onOpenRound(shown.value.season, shown.value.round) })
                is LoadState.Failed -> NoticeCard(shown.message, actionLabel = "Try again", onAction = actions.onRetry)
            }
        }
    }
}

private fun LazyListScope.radio(content: HomeContent, actions: HomeActions) {
    val state = content.radio
    if (state is LoadState.Empty) return
    val ready = state.valueOrNull()
    block("radio-header") {
        CardSectionHeader(
            title = "Team radio",
            action = if (ready != null) "All clips" else null,
            onAction = ready?.let { { actions.onOpenStory(it.season, it.round) } },
        )
    }
    block("radio") {
        Switch(state, "radio") { shown ->
            when (shown) {
                LoadState.Loading, LoadState.Empty -> RadioSkeleton()
                is LoadState.Ready -> RadioCard(shown.value, actions.audio)
                is LoadState.Failed -> NoticeCard(shown.message, actionLabel = "Try again", onAction = actions.onRetry)
            }
        }
    }
}

/** The games, as a swipe of identical cards with the leaderboard leader of each, below team radio. */
private fun LazyListScope.games() {
    block("games-header") { CardSectionHeader(title = "Games") }
    block("games") {
        val context = LocalContext.current
        CardCarousel(items = Game.entries, key = { it.key }) { game, width ->
            GameCard(game = game, onPlay = { context.openGame(game) }, modifier = Modifier.width(width))
        }
    }
}

private fun LazyListScope.fantasy(content: HomeContent, actions: HomeActions) {
    val state = content.fantasy
    if (state is LoadState.Empty) return
    block("fantasy-header") { CardSectionHeader(title = "F1 Fantasy", action = "This round") }
    block("fantasy") {
        Switch(state, "fantasy") { shown ->
            when (shown) {
                LoadState.Loading, LoadState.Empty -> FantasySkeleton()
                is LoadState.Ready -> FantasyCard(shown.value)
                is LoadState.Failed -> NoticeCard(shown.message, actionLabel = "Try again", onAction = actions.onRetry)
            }
        }
    }
}

/**
 * The second and third constructors under the champions, from the standings when they name the
 * champions as their leader; empty otherwise.
 */
private fun constructorChasers(team: com.f1tracker.ui.redesign.round.TeamVisual, view: ChampionshipView?): List<StandingsLine> {
    val lines = view?.teams?.lines ?: return emptyList()
    val leader = lines.firstOrNull() ?: return emptyList()
    val champion = com.f1tracker.ui.design.components.shortTeamName(team.name)
    if (!leader.name.equals(champion, ignoreCase = true) && !team.name.contains(leader.name, ignoreCase = true)) return emptyList()
    return lines.drop(1).take(2).map { StandingsLine(it.position, it.name, it.points, it.change) }
}

/**
 * The championship's top three for the champion's hero, when the standings name the champion as
 * their leader; null otherwise, and the hero shows the champion's own figures.
 */
private fun championTopThree(summary: FinaleSummary, view: ChampionshipView?): List<TopThreeEntry>? {
    val side = view?.drivers ?: return null
    if (side.lines.size < 3) return null
    val leader = side.lines.first()
    if (!leader.name.equals(summary.champion.familyName, ignoreCase = true)) return null
    return side.lines.take(3).mapIndexed { index, line ->
        val driver: DriverVisual = if (index == 0) {
            summary.champion.canonical()
        } else {
            // Resolved by number (or code) and name, for the portrait and the race number art.
            val number = line.avatarLabel.toIntOrNull()
            val resolved = resolveDriver(
                number = number,
                code = line.avatarLabel.takeIf { number == null },
                driverId = null,
                givenName = null,
                familyName = line.name,
                teamId = null,
                teamName = null,
                fallbackColor = line.color,
                fallbackHeadshot = line.avatarUrl,
            )
            resolved.copy(
                teamColor = line.color ?: resolved.teamColor,
                headshotUrl = line.avatarUrl ?: resolved.headshotUrl,
            )
        }
        TopThreeEntry(driver = driver, position = line.position, name = line.name, figure = "${line.points} pts")
    }
}

private fun LazyListScope.offSeason(mode: TodayMode.OffSeason, content: HomeContent, actions: HomeActions) {
    val finale = content.finale
    if (finale !is LoadState.Empty) {
        block("finale") {
            Switch(finale, "finale") { shown ->
                when (shown) {
                    LoadState.Loading, LoadState.Empty -> PhotoHeroSkeleton()
                    is LoadState.Ready -> {
                        val summary = shown.value
                        val team = summary.constructor
                        ChampionHero(
                            summary = summary,
                            top = championTopThree(summary, content.championship.valueOrNull()),
                            onOpenStandings = { actions.onOpenStandings(StandingsTab.Drivers) },
                            constructors = team?.let {
                                {
                                    ConstructorCard(
                                        team = it,
                                        season = summary.season,
                                        points = summary.constructorPoints,
                                        chasers = constructorChasers(it, content.championship.valueOrNull()),
                                        onClick = { actions.onOpenStandings(StandingsTab.Teams) },
                                    )
                                }
                            },
                        )
                    }
                    is LoadState.Failed -> Column(Modifier.padding(top = 8.dp)) {
                        CardSectionHeader(title = "${mode.season} champions")
                        NoticeCard(shown.message, actionLabel = "Try again", onAction = actions.onRetry)
                    }
                }
            }
        }
    }
    block("next-season-header") { CardSectionHeader(title = "${mode.nextSeason} season") }
    block("next-season") {
        Switch(finale, "nextSeason") { shown ->
            when (shown) {
                LoadState.Loading -> OpenerSkeleton()
                else -> OpenerCard(
                    nextSeason = mode.nextSeason,
                    opener = shown.valueOrNull()?.opener,
                    now = content.coarseNow.value,
                    onOpenRound = actions.onOpenRound,
                )
            }
        }
    }
    latest(content, actions)
    lastRace(content, actions)
    radio(content, actions)
    games()
}

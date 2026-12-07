package com.f1tracker.ui.redesign.today.paddock

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.f1tracker.ui.design.BoxIcons
import com.f1tracker.ui.design.BoxTheme
import com.f1tracker.ui.design.components.RadioWaveform
import com.f1tracker.ui.design.components.shortTeamName
import com.f1tracker.ui.redesign.common.AudioClipPlayer
import com.f1tracker.ui.redesign.round.AutoShrinkText
import com.f1tracker.ui.redesign.round.DriverVisual
import com.f1tracker.ui.redesign.round.FlagImage
import com.f1tracker.ui.redesign.round.LoadState
import com.f1tracker.ui.redesign.round.PodiumEntry
import com.f1tracker.ui.redesign.round.SessionKind
import com.f1tracker.ui.redesign.round.TeamVisual
import com.f1tracker.ui.redesign.round.WeekendSession
import com.f1tracker.ui.redesign.round.formatDayMonth
import com.f1tracker.ui.redesign.round.parseHexColor
import com.f1tracker.ui.redesign.round.resolveDriver
import com.f1tracker.ui.redesign.round.resolveTeam
import com.f1tracker.ui.redesign.round.waveformFor
import com.f1tracker.ui.redesign.standings.StandingsTab
import com.f1tracker.ui.redesign.today.ChampionshipSide
import com.f1tracker.ui.redesign.today.ChampionshipView
import com.f1tracker.ui.redesign.today.FantasyPick
import com.f1tracker.ui.redesign.today.FeaturedRadio
import com.f1tracker.ui.redesign.today.LastRaceSummary
import com.f1tracker.ui.redesign.today.SeasonOpener
import com.f1tracker.ui.redesign.today.SessionTop
import java.time.Instant
import kotlin.math.roundToInt
import com.f1tracker.ui.design.paddock.*

/*
 * Sections below the hero. Every one is a card that grows out of its photo.
 */

/** The figure in a session note, such as "1:23.956" in "Pole 1:23.956"; null for "Provisional". */
internal fun metaFigure(meta: String?): String? =
    meta?.trim()?.substringAfterLast(' ')?.takeIf { part -> part.any { it.isDigit() } }

/** A figure that only repeats the position, such as "P1", is not shown. */
internal fun shownValue(value: String?): String? =
    value?.takeUnless { it.isBlank() || Regex("^P\\d+$").matches(it.trim()) }

internal fun PodiumEntry.toCard(figure: String? = shownValue(value)): TopThreeEntry {
    val known = driver.canonical()
    return TopThreeEntry(driver = known, position = position, name = known.shortName(), figure = figure)
}

/**
 * This weekend: one card per finished session, newest first, in a [CardCarousel]. Each card is the
 * session's top three with its name and note; a session that finishes goes in front and the row
 * returns to it.
 */
@Composable
internal fun WeekendCarousel(
    sessions: List<WeekendSession>,
    tops: Map<SessionKind, LoadState<SessionTop>>,
    onOpen: () -> Unit,
) {
    CardCarousel(items = sessions, key = { it.kind.name }) { session, width ->
        val modifier = Modifier.width(width)
        when (val top = tops[session.kind]) {
            is LoadState.Ready -> TopThreeCard(
                entries = top.value.entries.map { it.toCard() },
                title = session.kind.label,
                note = top.value.meta,
                onClick = onOpen,
                clickLabel = "Open ${session.kind.label}",
                modifier = modifier,
            )
            is LoadState.Failed, LoadState.Empty -> MissingSessionCard(session, onOpen, modifier)
            else -> TopThreeCardSkeleton(modifier)
        }
    }
}

/** A finished session whose results are not in yet, at the size of a session card. */
@Composable
private fun MissingSessionCard(session: WeekendSession, onOpen: () -> Unit, modifier: Modifier) {
    val colors = BoxTheme.colors
    Column(
        modifier
            .clip(CardShape)
            .background(colors.card)
            .tap("Open ${session.kind.label}", onOpen),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(TopThreePhotoHeight + TopThreeCaptionHeight)
                .background(colors.tile)
                .padding(20.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "Results are not in yet. They appear here once timing is published.",
                style = BoxTheme.type.body,
                color = colors.textSoft,
                textAlign = TextAlign.Center,
            )
        }
        Row(
            Modifier
                .fillMaxWidth()
                .height(TopThreeTitleHeight)
                .padding(start = 14.dp, end = 16.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text = session.kind.label, style = BoxTheme.type.cardTitle.copy(fontSize = 17.sp), color = colors.text, maxLines = 1)
        }
    }
}

/**
 * The championships as two ranking cards: the drivers' leader on the team colour, and the
 * leading team's whole car on its logo, each with the top three beside it.
 */
@Composable
internal fun ChampionshipCards(view: ChampionshipView, onOpenStandings: (StandingsTab) -> Unit) {
    Column(Modifier.padding(horizontal = Gutter), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        view.drivers?.let { side ->
            StandingsCard(title = "Drivers", lines = side.rankLines(), onClick = { onOpenStandings(StandingsTab.Drivers) }) {
                DriverPhoto(driver = side.leaderVisual(), scale = 1.08f, headroom = 0.08f)
            }
        }
        view.teams?.let { side ->
            val leader = side.lines.firstOrNull()
            val team = remember(leader?.name, leader?.color, side.carUrl, side.logoUrl) {
                val known = teamOf(leader?.name, leader?.color)
                TeamVisual(
                    name = known?.name ?: leader?.name.orEmpty(),
                    abbreviation = known?.abbreviation.orEmpty(),
                    color = leader?.color ?: known?.color,
                    logoUrl = known?.logoUrl ?: side.logoUrl,
                    carUrl = side.carUrl ?: known?.carUrl,
                )
            }
            StandingsCard(title = "Teams", lines = side.rankLines(), photoOnTop = true, onClick = { onOpenStandings(StandingsTab.Teams) }) {
                TeamCar(team = team, carWidth = 0.84f, carHeight = 0.56f, noseInset = 18.dp, bottomInset = 14.dp, logoSize = TeamLogoSize)
            }
        }
    }
}

private fun ChampionshipSide.rankLines() = lines.map { StandingsLine(it.position, it.name, it.points, it.change) }

/** The drivers' leader as a visual for a photo. */
internal fun ChampionshipSide.leaderVisual(): DriverVisual? {
    val leader = lines.firstOrNull() ?: return null
    return DriverVisual(
        fullName = leader.name,
        familyName = leader.name,
        code = leader.avatarLabel,
        number = leader.avatarLabel.toIntOrNull(),
        teamName = "",
        teamAbbreviation = "",
        teamColor = leader.color,
        headshotUrl = headshotUrl,
        numberArtUrl = numberArtUrl,
    )
}

/** Skeleton of [ChampionshipCards]. */
@Composable
internal fun ChampionshipSkeleton() {
    Column(Modifier.padding(horizontal = Gutter), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        StandingsCardSkeleton()
        StandingsCardSkeleton(photoOnTop = true)
    }
}

/** The podium of the latest race as a card: the top three, then the race with its flag and date. */
@Composable
internal fun LastRaceCard(summary: LastRaceSummary, onOpen: () -> Unit) {
    TopThreeCard(
        entries = summary.podium.map { it.toCard() },
        title = summary.raceName,
        note = summary.date?.let { formatDayMonth(it) },
        leading = { FlagImage(country = summary.country, width = 24.dp, height = 16.dp) },
        onClick = onOpen,
        clickLabel = "Open ${summary.raceName}",
        modifier = Modifier.padding(horizontal = Gutter),
    )
}

/** Featured team radio as the shared [TeamRadioCard], on the gutters. */
@Composable
internal fun RadioCard(radio: FeaturedRadio, audio: AudioClipPlayer) {
    val driver = remember(radio.driver) { radio.driver.canonical() }
    TeamRadioCard(
        driver = driver,
        moment = radio.context,
        url = radio.url,
        audio = audio,
        startMs = radio.speechStartMs,
        endMs = radio.speechEndMs,
        modifier = Modifier.padding(horizontal = Gutter),
    )
}

/** Skeleton of [RadioCard]. */
@Composable
internal fun RadioSkeleton() {
    TeamRadioCardSkeleton(Modifier.padding(horizontal = Gutter))
}

/**
 * F1 Fantasy top scorers as one card of ranking rows: each pick's photo (the driver, or the team's
 * logo on its colour) down the left edge, the rank, name, team and price beside it, and the share of
 * teams and the round's points against the right edge.
 */
@Composable
internal fun FantasyCard(picks: List<FantasyPick>) {
    RowsCard {
        picks.forEachIndexed { index, pick ->
            val constructor = pick.kind.equals("Constructor", ignoreCase = true)
            val color = parseHexColor(pick.teamColorHex)
            val photo = remember(pick.id) {
                if (constructor) {
                    val team = resolveTeam(null, pick.name)
                    RowPhoto.Team(team.copy(color = team.color ?: color))
                } else {
                    RowPhoto.Driver(
                        resolveDriver(
                            number = null, code = null, driverId = null, givenName = null, familyName = pick.name,
                            teamId = null, teamName = pick.kind, fallbackColor = color,
                        ),
                    )
                }
            }
            RankingRow(
                title = pick.name,
                photo = photo,
                subtitle = rowSubtitle("${shortTeamName(pick.kind)}, ${pick.price}"),
                lead = "${index + 1}",
                size = RowSize.Tall,
                description = "${index + 1}, ${pick.name}, ${pick.kind}, price ${pick.price}, ${pick.points} points, picked by ${pick.picked}",
                trailing = {
                    Row {
                        FantasyFigure(value = pick.picked, caption = "picked")
                        FantasyFigure(value = pick.points, caption = "points")
                    }
                },
            )
        }
    }
}

@Composable
private fun FantasyFigure(value: String, caption: String) {
    Column(
        modifier = Modifier.widthIn(min = 56.dp),
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(1.dp),
    ) {
        Text(text = value, style = BoxTheme.type.rowFigure.copy(fontSize = 18.sp), color = BoxTheme.colors.text, maxLines = 1, softWrap = false)
        Text(text = caption, style = BoxTheme.type.caption, color = BoxTheme.colors.text2, maxLines = 1)
    }
}

/** Skeleton of [FantasyCard]. */
@Composable
internal fun FantasySkeleton() {
    RowsCardSkeleton(rows = 3, tall = true)
}

/**
 * The constructors' champions as a card: the whole car with the team's logo forms its top, then
 * the title, the team's name and its points, and the second and third teams ranked beneath, points
 * against the right edge. The card opens the final team standings.
 */
@Composable
internal fun ConstructorCard(
    team: TeamVisual,
    season: String,
    points: String?,
    chasers: List<StandingsLine>,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = BoxTheme.colors
    val full = rememberTeam(team.name, team.color)
    PhotoCard(
        modifier = modifier.semantics(mergeDescendants = true) { contentDescription = "${team.name}, $season constructors’ champions" },
        photoHeight = TeamPhotoHeight,
        onClick = onClick,
        clickLabel = "Open the final team standings",
        photo = { TeamPhoto(team.copy(carUrl = team.carUrl ?: full?.carUrl, logoUrl = team.logoUrl ?: full?.logoUrl)) },
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = if (chasers.isEmpty()) 16.dp else 6.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(text = "$season Constructors’ Champions", style = BoxTheme.type.label, color = colors.textSoft, maxLines = 1)
                FitWidth(Modifier.fillMaxWidth()) {
                    Text(
                        text = shortTeamName(team.name).uppercase(),
                        style = cardDisplayTitle(),
                        color = colors.text,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
            if (points != null) {
                Column(horizontalAlignment = Alignment.End) {
                    Text(text = points, style = cardDisplayFigure(), color = colors.text, maxLines = 1)
                    Text(text = "points", style = BoxTheme.type.label, color = colors.text2, maxLines = 1)
                }
            }
        }
        if (chasers.isNotEmpty()) {
            StandingsRows(
                lines = chasers,
                modifier = Modifier.padding(start = 18.dp, end = 18.dp, bottom = 12.dp),
            )
        }
    }
}

/**
 * Next season's opener as a [RaceCard], or a [SeasonPlaceholderCard] before the calendar is out.
 */
@Composable
internal fun OpenerCard(nextSeason: String, opener: SeasonOpener?, now: Instant, onOpenRound: (String, String) -> Unit) {
    if (opener == null) {
        SeasonPlaceholderCard(season = nextSeason, modifier = Modifier.padding(horizontal = Gutter))
        return
    }
    RaceCard(
        round = opener.round,
        totalRounds = opener.totalRounds,
        raceName = opener.raceName,
        country = opener.country,
        raceStart = opener.start,
        now = now,
        onClick = { onOpenRound(opener.season, opener.round) },
        modifier = Modifier.padding(horizontal = Gutter),
    )
}

/** Skeleton of [OpenerCard]. */
@Composable
internal fun OpenerSkeleton() {
    RaceCardSkeleton(Modifier.padding(horizontal = Gutter))
}

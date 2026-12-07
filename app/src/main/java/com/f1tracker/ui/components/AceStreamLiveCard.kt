package com.f1tracker.ui.components

import android.content.ActivityNotFoundException
import android.content.Context
import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.f1tracker.data.acestream.AceStreamChannel
import com.f1tracker.data.acestream.AceStreamRepository
import com.f1tracker.ui.design.BoxMotion
import com.f1tracker.ui.design.BoxTheme
import com.f1tracker.ui.design.paddock.CardButton
import com.f1tracker.ui.design.paddock.CardShape
import com.f1tracker.ui.design.paddock.PlayButton
import com.f1tracker.ui.design.paddock.RowHairlineStart
import com.f1tracker.ui.design.paddock.SkeletonBar
import com.f1tracker.ui.design.paddock.Tag
import com.f1tracker.ui.design.rowClickable
import com.f1tracker.ui.viewmodels.AceStreamState
import com.f1tracker.ui.viewmodels.RaceViewModel
import com.f1tracker.util.AnalyticsLogger
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

/** Inner inset of the stream card's text and actions. */
private val CardInset = 18.dp

/** Height cap of the community stream list; longer lists scroll inside the card. */
private val StreamListMaxHeight = 280.dp

/** Height of one community stream row. */
private val StreamRowHeight = 64.dp

/**
 * Ace Stream card for the Live tab, in the card language: one card on the card colour with the
 * current step as its title and a quiet status tag, then the step's explanation and its one action
 * (setting up the app, starting its engine, looking again), or the streams found: the recommended
 * stream first with its play action, then the community streams as rows with a play control each.
 *
 * [michromaFont] is no longer used; the parameter is kept so that existing callers compile unchanged.
 */
@Suppress("UNUSED_PARAMETER")
@Composable
fun AceStreamLiveCard(
    raceViewModel: RaceViewModel,
    michromaFont: FontFamily,
    onInstallRequested: () -> Unit,
    onStartEngineRequested: () -> Unit,
    onManualRefreshRequested: () -> Unit,
) {
    val state by raceViewModel.aceStreamState.collectAsState()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(CardShape)
            .background(BoxTheme.colors.card)
            .animateContentSize(BoxMotion.resize()),
    ) {
        StreamCardHeader(state = state, onRefresh = onManualRefreshRequested)
        AnimatedContent(
            targetState = state,
            contentKey = { it::class },
            transitionSpec = {
                (fadeIn(BoxMotion.fade()) togetherWith fadeOut(BoxMotion.fade()))
                    .using(SizeTransform(clip = false) { _, _ -> BoxMotion.resize() })
            },
            label = "aceStreamBody",
        ) { current ->
            when (current) {
                AceStreamState.NotInstalled -> SetupBody(onInstall = onInstallRequested)
                AceStreamState.InstalledEngineOff -> EngineOffBody(onStart = onStartEngineRequested)
                AceStreamState.Searching -> SearchingBody()
                is AceStreamState.Error -> ErrorBody(message = current.message, onRetry = onManualRefreshRequested)
                is AceStreamState.StreamsReady -> StreamsBody(channels = current.channels)
            }
        }
    }
}

/** The step as the card's title over a short status line, and a status tag or the refresh action. */
@Composable
private fun StreamCardHeader(state: AceStreamState, onRefresh: () -> Unit) {
    val colors = BoxTheme.colors
    val type = BoxTheme.type
    val (title, subtitle) = when (state) {
        AceStreamState.NotInstalled -> "Set up streams" to "A free app, set up once"
        AceStreamState.InstalledEngineOff -> "Start Ace Stream" to "The stream engine is not running yet"
        AceStreamState.Searching -> "Finding streams" to "Checking the Ace Stream network"
        is AceStreamState.Error -> "No streams yet" to "Nothing on the network right now"
        is AceStreamState.StreamsReady -> {
            val count = state.channels.size
            "Available streams" to if (count == 1) "1 stream found" else "$count streams found"
        }
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 76.dp)
            .padding(start = CardInset, end = if (state is AceStreamState.StreamsReady) 4.dp else CardInset, top = 14.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                text = title,
                style = type.cardTitle.copy(fontSize = 18.sp, lineHeight = 22.sp),
                color = colors.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.semantics { heading() },
            )
            Text(text = subtitle, style = type.label, color = colors.text2, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(12.dp))
        when (state) {
            AceStreamState.NotInstalled -> Tag("Not installed")
            AceStreamState.InstalledEngineOff -> Tag("Engine off")
            AceStreamState.Searching -> Tag("Searching")
            is AceStreamState.Error -> Unit
            is AceStreamState.StreamsReady -> Row(
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .rowClickable(onClickLabel = "Refresh streams", onClick = onRefresh)
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(text = "Refresh", style = type.action, color = colors.text2, maxLines = 1)
            }
        }
    }
}

/** What Ace Stream is, the steps to set it up and the install action. */
@Composable
private fun SetupBody(onInstall: () -> Unit) {
    val colors = BoxTheme.colors
    Column(
        modifier = Modifier.padding(start = CardInset, end = CardInset, bottom = CardInset),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(
            text = "Live streams play through Ace Stream, a free peer-to-peer video app.",
            style = BoxTheme.type.body,
            color = colors.textSoft,
        )
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(
                "Install Ace Stream from the Play Store",
                "Open it once to grant its permissions",
                "Come back here to watch live sessions",
            ).forEachIndexed { index, step -> SetupStep(number = index + 1, text = step) }
        }
        CardButton(text = "Install Ace Stream", onClick = onInstall, modifier = Modifier.fillMaxWidth())
    }
}

/** One setup step: its number in the figure face beside the instruction. */
@Composable
private fun SetupStep(number: Int, text: String) {
    val colors = BoxTheme.colors
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = number.toString(),
            style = BoxTheme.type.rowFigure.copy(fontSize = 16.sp),
            color = colors.text2,
            maxLines = 1,
            modifier = Modifier.widthIn(min = 24.dp),
        )
        Text(text = text, style = BoxTheme.type.label, color = colors.textSoft)
    }
}

/** Explains that the engine is off and offers to open Ace Stream. */
@Composable
private fun EngineOffBody(onStart: () -> Unit) {
    Column(
        modifier = Modifier.padding(start = CardInset, end = CardInset, bottom = CardInset),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(
            text = "Open Ace Stream once so its engine starts, then come back here for the streams.",
            style = BoxTheme.type.body,
            color = BoxTheme.colors.textSoft,
        )
        CardButton(text = "Open Ace Stream", onClick = onStart, modifier = Modifier.fillMaxWidth())
    }
}

/** Placeholder rows in the shape of the stream list while the network is searched. */
@Composable
private fun SearchingBody() {
    Column(Modifier.padding(bottom = 8.dp)) {
        repeat(2) { index ->
            if (index > 0) StreamDivider()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(StreamRowHeight)
                    .padding(start = CardInset, end = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SkeletonBar(150.dp, 13.dp)
                    SkeletonBar(96.dp, 10.dp)
                }
                SkeletonBar(36.dp, 36.dp)
            }
        }
    }
}

/** Why no streams were found, when they usually appear, and a way to look again. */
@Composable
private fun ErrorBody(message: String, onRetry: () -> Unit) {
    val colors = BoxTheme.colors
    Column(
        modifier = Modifier.padding(start = CardInset, end = CardInset, bottom = CardInset),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(text = message, style = BoxTheme.type.body, color = colors.textSoft)
            Text(
                text = "Streams usually appear about 30 minutes before a session.",
                style = BoxTheme.type.label,
                color = colors.text2,
            )
        }
        CardButton(text = "Try again", onClick = onRetry, primary = false, modifier = Modifier.fillMaxWidth())
    }
}

/**
 * The recommended stream first, when one is verified, with its play action; then the other
 * community streams as rows of the same card, and a note on how Ace Player handles ads.
 */
@Composable
private fun StreamsBody(channels: List<AceStreamChannel>) {
    val colors = BoxTheme.colors
    val context = LocalContext.current
    val repository = remember { AceStreamRepository.getInstance() }
    val verified = channels.filter { AceStreamRepository.isSkyMainEvent(it) }
    val others = channels.filter { !AceStreamRepository.isSkyMainEvent(it) }
    Column {
        verified.firstOrNull()?.let { featured ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = CardInset, end = CardInset, bottom = 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = featured.name,
                            style = BoxTheme.type.rowTitle,
                            color = colors.text,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = streamMeta(featured),
                            style = BoxTheme.type.label.copy(fontFeatureSettings = "tnum"),
                            color = colors.text2,
                            maxLines = 1,
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Tag("Recommended")
                }
                CardButton(
                    text = "Play in Ace Player",
                    onClick = { launchStream(context, repository, featured) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        if (others.isNotEmpty()) {
            if (verified.isNotEmpty()) {
                StreamDivider(start = 0.dp)
                Text(
                    text = "Other community streams",
                    style = BoxTheme.type.labelStrong,
                    color = colors.text2,
                    modifier = Modifier.padding(start = CardInset, end = CardInset, top = 14.dp, bottom = 2.dp),
                )
            }
            Column(
                modifier = Modifier
                    .heightIn(max = StreamListMaxHeight)
                    .verticalScroll(rememberScrollState()),
            ) {
                others.forEachIndexed { index, channel ->
                    if (index > 0) StreamDivider()
                    StreamRow(channel = channel, onPlay = { launchStream(context, repository, channel) })
                }
            }
        }
        Text(
            text = "Streams open in Ace Player. Free accounts see a 30-second ad, and pausing can bring more.",
            style = BoxTheme.type.caption,
            color = colors.text3,
            modifier = Modifier.padding(start = CardInset, end = CardInset, top = 10.dp, bottom = CardInset),
        )
    }
}

/** The hairline between the rows of the stream card. */
@Composable
private fun StreamDivider(start: androidx.compose.ui.unit.Dp = RowHairlineStart) {
    Box(
        Modifier
            .padding(start = start)
            .fillMaxWidth()
            .height(1.dp)
            .background(BoxTheme.colors.divider),
    )
}

/** One community stream: the name over its quality and availability, and a play control. */
@Composable
private fun StreamRow(channel: AceStreamChannel, onPlay: () -> Unit) {
    val colors = BoxTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = StreamRowHeight)
            .rowClickable(onClickLabel = "Play ${channel.name}", onClick = onPlay)
            .padding(start = CardInset, end = 8.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = channel.name,
                style = BoxTheme.type.labelStrong,
                color = colors.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = streamMeta(channel),
                style = BoxTheme.type.caption.copy(fontFeatureSettings = "tnum"),
                color = colors.text2,
                maxLines = 1,
            )
        }
        PlayButton(playing = false, size = 36.dp, current = false, onClick = onPlay)
    }
}

/** "FHD · English · 92% available": the quality, the language when English, and the availability. */
private fun streamMeta(channel: AceStreamChannel): String = listOfNotNull(
    AceStreamRepository.getQualityLabel(channel.name),
    "English".takeIf { AceStreamRepository.isEnglish(channel) },
    "${channel.availabilityPercent}% available",
).joinToString(" · ")

/** Opens [channel] in Ace Player, or explains that Ace Stream could not be opened. */
private fun launchStream(context: Context, repository: AceStreamRepository, channel: AceStreamChannel) {
    try {
        val intent = repository.buildStreamIntent(channel.infohash)
        AnalyticsLogger.streamLaunched(channel.name, "ace_player")
        context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, "Could not open Ace Stream", Toast.LENGTH_SHORT).show()
    }
}

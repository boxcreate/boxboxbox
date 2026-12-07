package com.f1tracker.ui.redesign.live

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.f1tracker.data.models.RaceWeekendState
import com.f1tracker.ui.design.paddock.CardButton
import com.f1tracker.ui.design.paddock.Gutter
import com.f1tracker.ui.design.paddock.PhotoCard
import com.f1tracker.ui.design.paddock.RaceImage
import com.f1tracker.ui.design.paddock.RaceImageHeight
import com.f1tracker.ui.design.paddock.cardDisplayTitle
import com.f1tracker.ui.redesign.common.AudioClipPlayer
import com.f1tracker.ui.redesign.round.AutoShrinkText
import androidx.compose.ui.unit.sp
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.f1tracker.data.acestream.AceStreamRepository
import com.f1tracker.ui.components.AceStreamLiveCard
import com.f1tracker.ui.design.BoxFonts
import com.f1tracker.ui.design.BoxTheme
import com.f1tracker.ui.viewmodels.RaceViewModel
import com.f1tracker.ui.design.paddock.CardSectionHeader

/**
 * Stream page: the live commentary as a card led by the race's image (its flag and circuit), then
 * the Ace Stream setup, status and channels.
 */
@Composable
internal fun StreamPage(
    raceViewModel: RaceViewModel,
    listState: LazyListState,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
    commentaryUrl: String? = null,
    audio: AudioClipPlayer? = null,
    meetingName: String? = null,
    country: String? = null,
) {
    val weekend by raceViewModel.raceWeekendState.collectAsStateWithLifecycle()
    val race = when (val current = weekend) {
        is RaceWeekendState.Active -> current.race
        is RaceWeekendState.ComingUp -> current.race
        else -> null
    }
    LazyColumn(
        state = listState,
        contentPadding = contentPadding,
        modifier = modifier.fillMaxSize(),
    ) {
        if (audio != null) {
            item(key = "commentary-header", contentType = "header") {
                CardSectionHeader(title = "Live commentary", action = "F1 Live Timing audio", first = true)
            }
            item(key = "commentary", contentType = "commentary") {
                CommentaryCard(
                    url = commentaryUrl,
                    audio = audio,
                    raceName = race?.raceName ?: meetingName.orEmpty(),
                    country = race?.circuit?.location?.country ?: country.orEmpty(),
                )
            }
        }
        item(key = "stream-header", contentType = "header") {
            CardSectionHeader(title = "Streams", action = "Plays in Ace Stream", first = audio == null)
        }
        item(key = "stream-card", contentType = "stream") {
            AceStreamSection(
                raceViewModel = raceViewModel,
                modifier = Modifier.padding(horizontal = Gutter),
            )
        }
    }
}

/**
 * The live commentary as a photo card: the race's flag and circuit on top, then what it is and the
 * play button across the card.
 */
@Composable
private fun CommentaryCard(url: String?, audio: AudioClipPlayer, raceName: String, country: String) {
    val colors = BoxTheme.colors
    val type = BoxTheme.type
    val playing = url != null && audio.isPlaying(url)
    PhotoCard(
        modifier = Modifier.padding(horizontal = Gutter),
        photoHeight = RaceImageHeight,
        photo = { RaceImage(country = country, raceName = raceName) },
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 18.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (playing) LevelBars(color = colors.pink)
                Text(
                    text = when {
                        url == null -> "Starts with the session"
                        playing -> "On air"
                        else -> raceName.ifBlank { "This session" }
                    },
                    style = type.label,
                    color = if (playing) colors.pinkTonalText else colors.textSoft,
                    maxLines = 1,
                )
            }
            Spacer(Modifier.height(8.dp))
            AutoShrinkText(
                text = "LIVE COMMENTARY",
                style = cardDisplayTitle(),
                color = colors.text,
                maxLines = 1,
                minFontSize = 15.sp,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(16.dp))
            if (url != null) {
                CardButton(
                    text = if (playing) "Pause commentary" else "Listen live",
                    onClick = { audio.toggle(url) },
                    primary = !playing,
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                Text(
                    text = "The broadcast commentary plays here once the session's audio goes on air.",
                    style = type.label,
                    color = colors.text2,
                )
            }
        }
    }
}

/**
 * The existing [AceStreamLiveCard] with the behaviour of the previous Live screen: it wakes the
 * engine whenever the screen resumes and refreshes the status when an Ace Stream package is
 * installed.
 */
@Composable
internal fun AceStreamSection(
    raceViewModel: RaceViewModel,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val repository = remember { AceStreamRepository.getInstance() }
    AceStreamEngineEffects(raceViewModel)
    Box(modifier = modifier.fillMaxWidth()) {
        AceStreamLiveCard(
            raceViewModel = raceViewModel,
            michromaFont = BoxFonts.Display,
            onInstallRequested = {
                try {
                    context.startActivity(repository.buildInstallIntent())
                } catch (e: Exception) {
                    Toast.makeText(context, "Install Ace Stream from Play Store", Toast.LENGTH_LONG).show()
                }
            },
            onStartEngineRequested = {
                raceViewModel.wakeEngineAndCheckStatus(context, allowUiFallback = true)
            },
            onManualRefreshRequested = {
                raceViewModel.fetchAceStreams()
            },
        )
    }
}

@Composable
private fun AceStreamEngineEffects(raceViewModel: RaceViewModel) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, raceViewModel) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                raceViewModel.wakeEngineAndCheckStatus(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    DisposableEffect(context, raceViewModel) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context, intent: Intent) {
                if (intent.action == Intent.ACTION_PACKAGE_ADDED) {
                    val packageName = intent.data?.schemeSpecificPart
                    if (packageName != null && AceStreamRepository.ACE_STREAM_PACKAGES.contains(packageName)) {
                        raceViewModel.checkAceStreamStatus()
                    }
                }
            }
        }
        val filter = IntentFilter(Intent.ACTION_PACKAGE_ADDED).apply { addDataScheme("package") }
        // PACKAGE_ADDED is a protected system broadcast, so no export flag is required.
        context.registerReceiver(receiver, filter)
        onDispose { context.unregisterReceiver(receiver) }
    }
}

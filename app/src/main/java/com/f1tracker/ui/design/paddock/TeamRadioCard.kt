package com.f1tracker.ui.design.paddock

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
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.f1tracker.ui.design.BoxTheme
import com.f1tracker.ui.design.components.RadioWaveform
import com.f1tracker.ui.redesign.common.AudioClipPlayer
import com.f1tracker.ui.redesign.round.AutoShrinkText
import com.f1tracker.ui.redesign.round.DriverVisual
import com.f1tracker.ui.redesign.round.waveformFor

/*
 * The team radio card, the same on Home and on Live: the driver on the team colour leads it with
 * the name and the moment beside the photo, and the play control and the waveform run across the
 * width beneath. The whole card plays and pauses the clip.
 */

/** Height of the photo row of a [TeamRadioCard]. */
internal val RadioPhotoHeight = 132.dp

/** Height of the play row of a [TeamRadioCard]. */
private val RadioPlayHeight = 76.dp

/** Height of a [TeamRadioCard]. */
internal val RadioCardHeight = RadioPhotoHeight + RadioPlayHeight

/**
 * A team radio clip at [url] as a card: [driver] (with the app's name, see [canonical]) on the team
 * colour, the name in the display face and the [moment] (such as "After winning in Abu Dhabi")
 * beside it, then the play control and the clip's waveform with its progress. [startMs] and [endMs]
 * trim the clip to the speech. The caller places the card (gutters or a carousel width).
 */
@Composable
internal fun TeamRadioCard(
    driver: DriverVisual,
    moment: String,
    url: String,
    audio: AudioClipPlayer,
    modifier: Modifier = Modifier,
    startMs: Long = 0L,
    endMs: Long? = null,
) {
    val colors = BoxTheme.colors
    val type = BoxTheme.type
    val name = driver.fullName
    val line = moment.trim().replaceFirstChar { it.titlecase() }
    val progress = if (audio.currentUrl == url) audio.progress else 0f
    val playing = audio.isPlaying(url)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .height(RadioCardHeight)
            .clip(CardShape)
            .background(colors.card)
            .clickable(role = Role.Button, onClickLabel = if (playing) "Pause $name radio" else "Play $name radio") {
                audio.toggle(url, startMs, endMs)
            }
            .semantics {
                contentDescription = "Team radio, $name, $line"
                stateDescription = if (playing) "Playing" else "Paused"
            },
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(RadioPhotoHeight),
        ) {
            Box(
                Modifier
                    .fillMaxWidth(0.42f)
                    .fillMaxHeight(),
            ) { DriverPhoto(driver = driver, scale = 1.12f, headroom = 0.08f) }
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .padding(start = 16.dp, end = 16.dp),
                verticalArrangement = Arrangement.Center,
            ) {
                val given = driver.fullName.removeSuffix(driver.familyName).trim()
                AutoShrinkText(
                    text = listOf(given, driver.familyName).filter { it.isNotBlank() }.joinToString("\n").uppercase(),
                    style = cardDisplayTitle(),
                    color = colors.text,
                    minFontSize = 13.sp,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                Text(text = line, style = type.body.copy(fontSize = 15.sp, lineHeight = 20.sp), color = colors.textSoft, maxLines = 2)
            }
        }
        Row(
            Modifier
                .fillMaxWidth()
                .height(RadioPlayHeight)
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PlayButton(playing = playing)
            Spacer(Modifier.width(16.dp))
            BoxWithConstraints(
                Modifier
                    .weight(1f)
                    .height(32.dp),
            ) {
                val bar = 3.dp
                val count = (maxWidth / 6.dp).toInt().coerceAtLeast(8)
                val gap = (maxWidth - bar * count) / (count - 1)
                val levels = remember(url, count) { waveformFor(url, count) }
                RadioWaveform(levels = levels, progress = progress, maxHeight = 32.dp, barWidth = bar, gap = gap)
            }
            Spacer(Modifier.width(4.dp))
        }
    }
}

/** Skeleton of a [TeamRadioCard] at its size. */
@Composable
internal fun TeamRadioCardSkeleton(modifier: Modifier = Modifier) {
    CardSkeleton(RadioCardHeight, modifier)
}

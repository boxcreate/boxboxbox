package com.f1tracker.ui.design.paddock

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.f1tracker.ui.design.BoxTheme
import java.time.Duration

/*
 * The clock-face countdown used for the next session or race.
 */

/**
 * Countdown in the clock face: hours, minutes and seconds (and days when a day or more away) as
 * white numerals with quiet colons and units beneath.
 */
@Composable
internal fun Countdown(remaining: Duration, modifier: Modifier = Modifier) {
    val days = remaining.toDays().toInt()
    val hours = (remaining.toHours() % 24).toInt()
    val minutes = (remaining.toMinutes() % 60).toInt()
    val seconds = (remaining.seconds % 60).toInt()
    val description = buildString {
        if (days > 0) append("$days days, ")
        append("$hours hours, $minutes minutes, $seconds seconds")
    }
    Row(modifier.clearAndSetSemantics { contentDescription = description }) {
        if (days > 0) {
            CountdownUnit(days, if (days == 1) "day" else "days")
            CountdownColon()
        }
        CountdownUnit(hours, if (hours == 1) "hour" else "hours")
        CountdownColon()
        CountdownUnit(minutes, if (minutes == 1) "minute" else "minutes")
        CountdownColon()
        CountdownUnit(seconds, if (seconds == 1) "second" else "seconds")
    }
}

@OptIn(ExperimentalTextApi::class)
@Composable
private fun CountdownUnit(value: Int, label: String) {
    // As wide as the widest pair of digits, so the countdown never shifts as it ticks.
    val style = BoxTheme.type.countdown
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val digitsWidth = remember(style, density) {
        with(density) { (0..9).maxOf { measurer.measure("$it$it", style).size.width }.toDp() }
    }
    Column(horizontalAlignment = Alignment.Start, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = value.coerceAtLeast(0).toString().padStart(2, '0'),
            style = style,
            color = BoxTheme.colors.text,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.width(digitsWidth),
        )
        Text(text = label, style = BoxTheme.type.micro, color = BoxTheme.colors.text3, maxLines = 1, modifier = Modifier.padding(start = 2.dp))
    }
}

@Composable
private fun CountdownColon() {
    Text(
        text = ":",
        style = BoxTheme.type.countdown,
        color = BoxTheme.colors.textFaint,
        textAlign = TextAlign.Center,
        maxLines = 1,
        modifier = Modifier.width(20.dp),
    )
}

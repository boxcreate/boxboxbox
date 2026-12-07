package com.f1tracker.ui.games.pitstop

import android.content.Context
import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.f1tracker.data.local.F1DataProvider
import com.f1tracker.ui.design.BoxTheme
import com.f1tracker.ui.design.rowClickable
import org.json.JSONObject
import java.util.Locale
import kotlin.math.abs

/** A team whose crew the player is in a run: its name and colour. */
internal data class TeamLook(val name: String, val color: Color)

/**
 * The app's teams with their colours: from the loaded team data, or read from the bundled season
 * file when the game is opened before the app has loaded it.
 */
internal fun loadPitStopTeams(context: Context): List<TeamLook> {
    val loaded = F1DataProvider.getAllTeams().mapNotNull { team ->
        parseColor(team.color)?.let { TeamLook(team.displayName, it) }
    }
    if (loaded.isNotEmpty()) return loaded.sortedBy { it.name }
    val bundled = runCatching {
        val json = context.assets.open("f1_2026_teams_reformed.json").bufferedReader().use { it.readText() }
        val teams = JSONObject(json).getJSONObject("teams")
        teams.keys().asSequence().mapNotNull { key ->
            val team = teams.getJSONObject(key)
            parseColor(team.optString("color"))?.let { TeamLook(team.optString("displayName", key), it) }
        }.toList()
    }.getOrDefault(emptyList())
    return bundled.sortedBy { it.name }.ifEmpty { listOf(TeamLook("McLaren", Color(0xFFFF8000))) }
}

private fun parseColor(hex: String?): Color? {
    val clean = hex?.trim()?.removePrefix("#") ?: return null
    if (clean.length != 6) return null
    return clean.toLongOrNull(16)?.let { Color(0xFF000000 or it) }
}

/** The car's body colour for [team]: the team colour, lifted when it is too dark to read on the asphalt. */
internal fun carBodyColor(team: Color): Color {
    val value = maxOf(team.red, team.green, team.blue)
    if (value >= 0.5f) return team
    val lift = ((0.5f - value) / (1f - value) * 0.8f).coerceIn(0f, 0.5f)
    return androidx.compose.ui.graphics.lerp(team, Color.White, lift)
}

/** The player's own best stop and a few flags, kept on the device. */
internal class PitStopStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("pitstop_game", Context.MODE_PRIVATE)

    val bestMs: Long? get() = prefs.getLong(KEY_BEST, 0L).takeIf { it > 0L }
    val bestPerfects: Int get() = prefs.getInt(KEY_BEST_PERFECTS, 0)
    val stops: Int get() = prefs.getInt(KEY_STOPS, 0)

    /** Whether the player has finished the guided practice stop. */
    var practised: Boolean
        get() = prefs.getBoolean(KEY_PRACTISED, false)
        set(value) = prefs.edit().putBoolean(KEY_PRACTISED, value).apply()

    /** Whether the player has been asked for a leaderboard name once. */
    var askedName: Boolean
        get() = prefs.getBoolean(KEY_ASKED_NAME, false)
        set(value) = prefs.edit().putBoolean(KEY_ASKED_NAME, value).apply()

    /** Records a finished stop; returns true when it is a new personal best. */
    fun record(ms: Long, perfects: Int): Boolean {
        val best = bestMs
        val isBest = best == null || ms < best
        prefs.edit().apply {
            putInt(KEY_STOPS, stops + 1)
            if (isBest) {
                putLong(KEY_BEST, ms)
                putInt(KEY_BEST_PERFECTS, perfects)
            }
        }.apply()
        return isBest
    }

    private companion object {
        const val KEY_BEST = "best_ms"
        const val KEY_BEST_PERFECTS = "best_perfects"
        const val KEY_STOPS = "stops"
        const val KEY_ASKED_NAME = "asked_name"
        const val KEY_PRACTISED = "practised"
    }
}

/** A stop time in seconds: "2.134" with three decimals, "2.13" with two. */
internal fun formatStop(ms: Long, decimals: Int = 3): String =
    String.format(Locale.US, "%.${decimals}f", ms / 1000.0)

/** A difference in seconds with its sign: "+0.212" or "−0.105". */
internal fun formatDelta(ms: Long, decimals: Int = 3): String {
    val sign = if (ms < 0) "−" else "+"
    return sign + String.format(Locale.US, "%.${decimals}f", abs(ms) / 1000.0)
}

/** Extra time on a tap or a stop, such as "+0.06 s". */
internal fun formatCost(ms: Long): String = "+" + String.format(Locale.US, "%.2f", ms / 1000.0) + " s"

/** A distance from the line in words: "14 cm" or "1.20 m". */
internal fun formatDistance(meters: Double): String {
    val m = abs(meters)
    return if (m < 1.0) "${(m * 100).toInt()} cm" else String.format(Locale.US, "%.2f m", m)
}

/** The haptic of each kind of moment. */
internal enum class Buzz { Perfect, Good, Miss, Alarm, Release }

internal fun View.buzz(kind: Buzz) {
    val constant = when (kind) {
        Buzz.Perfect -> if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.VIRTUAL_KEY
        Buzz.Good -> HapticFeedbackConstants.KEYBOARD_TAP
        Buzz.Miss -> if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.REJECT else HapticFeedbackConstants.LONG_PRESS
        Buzz.Alarm -> HapticFeedbackConstants.LONG_PRESS
        Buzz.Release -> if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.VIRTUAL_KEY
    }
    performHapticFeedback(constant)
}

/** A close cross, in the stroke style of the app's icons. */
internal val CloseIcon: ImageVector by lazy {
    ImageVector.Builder(name = "Close", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
        .addPath(
            pathData = addPathNodes("M6.5 6.5l11 11M17.5 6.5l-11 11"),
            fill = null,
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 2.2f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        )
        .build()
}

/**
 * The bar at the top of every screen of the game: a 48dp icon button at the left ([icon], read as
 * [iconLabel]), an optional [title], and [trailing] content against the right edge.
 */
@Composable
internal fun PitStopTopBar(
    icon: ImageVector,
    iconLabel: String,
    onIcon: () -> Unit,
    modifier: Modifier = Modifier,
    title: String? = null,
    trailing: @Composable () -> Unit = {},
) {
    val colors = BoxTheme.colors
    Row(
        modifier
            .fillMaxWidth()
            .height(56.dp)
            .padding(start = 4.dp, end = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(48.dp)
                .clip(CircleShape)
                .rowClickable(onClickLabel = iconLabel, role = Role.Button, onClick = onIcon),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = iconLabel, tint = colors.text, modifier = Modifier.size(24.dp))
        }
        if (title != null) {
            Spacer(Modifier.width(4.dp))
            Text(text = title, style = BoxTheme.type.sectionTitle, color = colors.text, maxLines = 1)
        }
        Spacer(Modifier.weight(1f))
        trailing()
    }
}

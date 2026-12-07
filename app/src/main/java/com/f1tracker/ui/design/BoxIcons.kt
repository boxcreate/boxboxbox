package com.f1tracker.ui.design

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/**
 * Line icons drawn on a 24 x 24 grid, ported from the approved mockups.
 *
 * Stroke icons use round caps and joins; tint them with [androidx.compose.material3.Icon].
 */
object BoxIcons {
    /** Today tab. */
    val Home: ImageVector by lazy {
        strokeIcon("Home", 2f, "M4 10.5 12 4l8 6.5V20a1 1 0 0 1-1 1h-4.5v-6h-5v6H5a1 1 0 0 1-1-1z")
    }

    /** Live tab. */
    val Live: ImageVector by lazy {
        strokeIcon(
            "Live", 2f,
            circle(12f, 12f, 2.2f),
            "M8.3 15.7a5.2 5.2 0 0 1 0-7.4",
            "M15.7 8.3a5.2 5.2 0 0 1 0 7.4",
            "M5.5 18.5a9.2 9.2 0 0 1 0-13",
            "M18.5 5.5a9.2 9.2 0 0 1 0 13",
        )
    }

    /** Calendar tab. */
    val Calendar: ImageVector by lazy {
        strokeIcon("Calendar", 2f, rect(3.5f, 5f, 17f, 15.5f, 3f), "M3.5 10h17", "M8 3v4", "M16 3v4")
    }

    /** Standings tab. */
    val Standings: ImageVector by lazy {
        strokeIcon(
            "Standings", 2f,
            "M8 21h8", "M12 17v4", "M7 4h10v5a5 5 0 0 1-10 0z",
            "M17 6h3v1.5A3.5 3.5 0 0 1 16.6 11", "M7 6H4v1.5A3.5 3.5 0 0 0 7.4 11",
        )
    }

    /** Feed tab. */
    val Feed: ImageVector by lazy {
        strokeIcon(
            "Feed", 2f,
            rect(3.5f, 3.5f, 7f, 9f, 2f), rect(13.5f, 3.5f, 7f, 5f, 2f),
            rect(13.5f, 11.5f, 7f, 9f, 2f), rect(3.5f, 15.5f, 7f, 5f, 2f),
        )
    }

    /** Trophy for winners and champions. */
    val Trophy: ImageVector by lazy {
        strokeIcon("Trophy", 2.2f, "M7 4h10v5a5 5 0 0 1-10 0z", "M12 14v4M8 21h8")
    }

    /** Back navigation. */
    val Back: ImageVector by lazy { strokeIcon("Back", 2.2f, "M15 6l-6 6 6 6") }

    /** Forward link. */
    val ChevronRight: ImageVector by lazy { strokeIcon("ChevronRight", 2.2f, "M9 6l6 6-6 6") }

    /** Dropdown indicator. */
    val ChevronDown: ImageVector by lazy { strokeIcon("ChevronDown", 2.2f, "M6 9l6 6 6-6") }

    /** Share. */
    val Share: ImageVector by lazy {
        strokeIcon(
            "Share", 2f,
            "M12 3v12", "M7.5 7.5 12 3l4.5 4.5", "M5 13v6a2 2 0 0 0 2 2h10a2 2 0 0 0 2-2v-6",
        )
    }

    /** Reminder bell. */
    val Bell: ImageVector by lazy {
        strokeIcon("Bell", 2.2f, "M6 16V11a6 6 0 1 1 12 0v5l1.5 2h-15z", "M10 21h4")
    }

    /** Add to calendar. */
    val CalendarAdd: ImageVector by lazy {
        strokeIcon(
            "CalendarAdd", 2f,
            rect(3.5f, 5f, 17f, 15.5f, 3f), "M3.5 10h17", "M12 13v5M9.5 15.5h5",
        )
    }

    /** Clear weather. */
    val Sun: ImageVector by lazy {
        strokeIcon(
            "Sun", 2.2f,
            circle(12f, 12f, 4f),
            "M12 2v2M12 20v2M2 12h2M20 12h2M4.9 4.9l1.4 1.4M17.7 17.7l1.4 1.4M4.9 19.1l1.4-1.4M17.7 6.3l1.4-1.4",
        )
    }

    /** Overcast weather. */
    val Cloud: ImageVector by lazy {
        strokeIcon("Cloud", 2.2f, "M7 18.5h10a4 4 0 0 0 0.6-7.95A6 6 0 0 0 6.3 9.6 4.5 4.5 0 0 0 7 18.5z")
    }

    /** Rain. */
    val Rain: ImageVector by lazy {
        strokeIcon(
            "Rain", 2.2f,
            "M7 15h10a3.6 3.6 0 0 0 0.5-7.16A5.4 5.4 0 0 0 6.9 7.1 4 4 0 0 0 7 15z",
            "M8.5 18l-1 2.5M12.5 18l-1 2.5M16.5 18l-1 2.5",
        )
    }

    /** Race control flag. */
    val Flag: ImageVector by lazy { strokeIcon("Flag", 2.6f, "M5 21V4", "M5 4h12l-2.5 4 2.5 4H5") }

    /** Search. */
    val Search: ImageVector by lazy { strokeIcon("Search", 2.4f, circle(11f, 11f, 6.5f), "M16 16l4.5 4.5") }

    /** App update download. */
    val Download: ImageVector by lazy {
        strokeIcon("Download", 2.2f, "M12 4v11", "M7.5 10.5 12 15l4.5-4.5", "M5 20h14")
    }

    /** Play, filled. */
    val Play: ImageVector by lazy { fillIcon("Play", "M8 5.5v13l11-6.5z") }

    /** Pause, filled. */
    val Pause: ImageVector by lazy {
        fillIcon("Pause", rect(6.5f, 5f, 4f, 14f, 1f), rect(13.5f, 5f, 4f, 14f, 1f))
    }
}

private fun strokeIcon(name: String, strokeWidth: Float, vararg paths: String): ImageVector {
    val builder = ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    )
    paths.forEach { data ->
        builder.addPath(
            pathData = addPathNodes(data),
            fill = null,
            stroke = SolidColor(Color.Black),
            strokeLineWidth = strokeWidth,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        )
    }
    return builder.build()
}

private fun fillIcon(name: String, vararg paths: String): ImageVector {
    val builder = ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    )
    paths.forEach { data -> builder.addPath(pathData = addPathNodes(data), fill = SolidColor(Color.Black)) }
    return builder.build()
}

private fun circle(cx: Float, cy: Float, r: Float): String =
    "M${cx - r} ${cy}a$r $r 0 1 0 ${2 * r} 0a$r $r 0 1 0 ${-2 * r} 0z"

private fun rect(x: Float, y: Float, w: Float, h: Float, r: Float): String {
    val iw = w - 2 * r
    val ih = h - 2 * r
    return "M${x + r} ${y}h${iw}a$r $r 0 0 1 $r ${r}v${ih}a$r $r 0 0 1 ${-r} ${r}" +
        "h${-iw}a$r $r 0 0 1 ${-r} ${-r}v${-ih}a$r $r 0 0 1 $r ${-r}z"
}

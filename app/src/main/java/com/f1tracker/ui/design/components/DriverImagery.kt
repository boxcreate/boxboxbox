package com.f1tracker.ui.design.components

import androidx.compose.ui.semantics.contentDescription
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.SolidColor
import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size as GeometrySize
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Dimension
import coil.size.Scale
import coil.size.Size
import coil.transform.Transformation
import com.f1tracker.ui.design.BoxDimens
import com.f1tracker.ui.design.BoxShapes
import com.f1tracker.ui.design.BoxTheme
import com.f1tracker.ui.design.rowClickable
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Crop applied to a full-body F1 headshot portrait.
 *
 * Fractions are relative to the source width W and height H. [topMargin] is the space kept above
 * the first opaque row, as a fraction of H.
 */
enum class HeadshotMode(
    internal val widthFraction: Float,
    internal val heightFraction: Float?,
    internal val topMargin: Float,
) {
    /** Square of side 0.479 W centred on the head, for avatars. */
    FACE(0.479f, null, 0.013f),

    /** 0.883 W by 0.384 H, for column cards. */
    BUST(0.883f, 0.384f, 0.018f),

    /** Full width by 0.482 H, for the champion hero. */
    HALF(1.0f, 0.482f, 0.023f),
}

/**
 * Coil transformation that crops a transparent full-body portrait around the driver's head.
 *
 * It finds the first row with alpha above 128, takes the head centre as the midpoint of the median
 * left and right opaque edges between 1.6% and 10.4% of the height below that row, and crops per
 * [mode]. The crop keeps its size where possible, is shifted to stay inside the image, and keeps
 * transparency. Opaque images fall back to a centred crop from the top.
 */
class HeadshotCrop(private val mode: HeadshotMode) : Transformation {

    override val cacheKey: String = "com.f1tracker.HeadshotCrop-${mode.name}"

    override suspend fun transform(input: Bitmap, size: Size): Bitmap {
        val width = input.width
        val height = input.height
        if (width < 2 || height < 2) return input
        val anchor = findAnchor(input)

        val cropWidth = min(width, (mode.widthFraction * width).roundToInt().coerceAtLeast(1))
        val cropHeight = min(
            height,
            (mode.heightFraction?.let { it * height } ?: (mode.widthFraction * width)).roundToInt().coerceAtLeast(1),
        )
        val left = (anchor.centerX - cropWidth / 2f).roundToInt().coerceIn(0, width - cropWidth)
        val top = (anchor.top - mode.topMargin * height).roundToInt().coerceIn(0, height - cropHeight)
        if (left == 0 && top == 0 && cropWidth == width && cropHeight == height) return input
        return Bitmap.createBitmap(input, left, top, cropWidth, cropHeight)
    }

    override fun equals(other: Any?): Boolean = other is HeadshotCrop && other.mode == mode

    override fun hashCode(): Int = mode.hashCode()

    override fun toString(): String = "HeadshotCrop(mode=$mode)"

    private class Anchor(val top: Int, val centerX: Float)

    private fun findAnchor(bitmap: Bitmap): Anchor {
        val width = bitmap.width
        val height = bitmap.height
        if (!bitmap.hasAlpha()) return Anchor(top = 0, centerX = width / 2f)

        val row = IntArray(width)
        var top = -1
        for (y in 0 until height) {
            bitmap.getPixels(row, 0, width, 0, y, width, 1)
            if (firstOpaque(row) >= 0) {
                top = y
                break
            }
        }
        if (top < 0) return Anchor(top = 0, centerX = width / 2f)

        val bandStart = min(height - 1, top + (0.016f * height).roundToInt())
        val bandEnd = min(height - 1, top + (0.104f * height).roundToInt())
        val step = max(1, height / 480)
        val lefts = ArrayList<Int>()
        val rights = ArrayList<Int>()
        var y = bandStart
        while (y <= bandEnd) {
            bitmap.getPixels(row, 0, width, 0, y, width, 1)
            val l = firstOpaque(row)
            if (l >= 0) {
                lefts += l
                rights += lastOpaque(row)
            }
            y += step
        }
        if (lefts.isEmpty()) return Anchor(top = top, centerX = width / 2f)
        return Anchor(top = top, centerX = (median(lefts) + median(rights)) / 2f)
    }

    private fun firstOpaque(row: IntArray): Int {
        for (x in row.indices) if ((row[x] ushr 24) > 128) return x
        return -1
    }

    private fun lastOpaque(row: IntArray): Int {
        for (x in row.indices.reversed()) if ((row[x] ushr 24) > 128) return x
        return -1
    }

    private fun median(values: MutableList<Int>): Float {
        values.sort()
        val mid = values.size / 2
        return if (values.size % 2 == 1) values[mid].toFloat() else (values[mid - 1] + values[mid]) / 2f
    }
}

/**
 * Remote headshot cropped with [HeadshotCrop].
 *
 * The decode width is derived from the laid-out width divided by the crop's width fraction, so the
 * cropped region keeps full resolution.
 */
@Composable
fun HeadshotImage(
    url: String?,
    mode: HeadshotMode,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
    contentScale: ContentScale = ContentScale.Crop,
    alignment: Alignment = Alignment.TopCenter,
    onError: (() -> Unit)? = null,
) {
    if (url.isNullOrBlank()) {
        Box(modifier)
        return
    }
    BoxWithConstraints(modifier) {
        val context = LocalContext.current
        val density = LocalDensity.current
        val targetWidthPx = with(density) { maxWidth.roundToPx() }.coerceAtLeast(1)
        val decodeWidth = ceil(targetWidthPx / mode.widthFraction).toInt()
        val request = remember(url, mode, decodeWidth) {
            ImageRequest.Builder(context)
                .data(url)
                .size(Size(Dimension(decodeWidth), Dimension.Undefined))
                .scale(Scale.FIT)
                .transformations(HeadshotCrop(mode))
                .crossfade(true)
                .build()
        }
        AsyncImage(
            model = request,
            contentDescription = contentDescription,
            contentScale = contentScale,
            alignment = alignment,
            onError = if (onError != null) { _ -> onError() } else null,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

/**
 * Circular driver avatar on a 50% team-colour disc, using the FACE crop.
 *
 * When there is no photo, or it fails to load, the disc shows [fallbackLabel] (a race number or
 * driver code) on a team-colour gradient instead. Without a label, the initials of
 * [contentDescription] are used.
 */
@Composable
fun DriverAvatar(
    url: String?,
    teamColor: Color,
    modifier: Modifier = Modifier,
    size: Dp = 38.dp,
    contentDescription: String? = null,
    fallbackLabel: String? = null,
) {
    var failed by remember(url) { mutableStateOf(url.isNullOrBlank()) }
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(
                if (failed) {
                    Brush.verticalGradient(listOf(teamColor.copy(alpha = 0.9f), teamColor.copy(alpha = 0.45f)))
                } else {
                    SolidColor(teamColor.copy(alpha = 0.5f))
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (failed) {
            val label = fallbackLabel?.takeIf { it.isNotBlank() } ?: initialsOf(contentDescription)
            if (label.isNotEmpty()) {
                val fontSize = (size.value * if (label.length > 2) 0.27f else 0.36f).sp
                Text(
                    text = label.uppercase(),
                    style = BoxTheme.type.code.copy(fontSize = fontSize, lineHeight = fontSize),
                    color = BoxTheme.colors.text,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.semantics { if (contentDescription != null) this.contentDescription = contentDescription },
                )
            }
        } else {
            HeadshotImage(
                url = url,
                mode = HeadshotMode.FACE,
                contentDescription = contentDescription,
                onError = { failed = true },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/** First letters of the first and last words of [name], for example "RC" for "Rafael Camara". */
private fun initialsOf(name: String?): String {
    val words = name?.trim()?.split(Regex("\\s+"))?.filter { it.isNotEmpty() }.orEmpty()
    return when {
        words.isEmpty() -> ""
        words.size == 1 -> words[0].take(2)
        else -> "${words.first().first()}${words.last().first()}"
    }
}

/**
 * Card with a header row and equal columns separated by 2dp, as used for qualifying, podium and
 * championship summaries. Fill [columns] with [DriverColumnCard], [TeamColumnCard] or
 * [ColumnPlaceholder], each given `Modifier.weight(1f)`.
 */
@Composable
fun ColumnGroupCard(
    title: String,
    modifier: Modifier = Modifier,
    meta: String? = null,
    leading: (@Composable () -> Unit)? = null,
    columnsHeight: Dp = 186.dp,
    onClick: (() -> Unit)? = null,
    columns: @Composable RowScope.() -> Unit,
) {
    val colors = BoxTheme.colors
    BoxCard(modifier = modifier, onClick = onClick) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(36.dp)
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (leading != null) leading()
            Text(
                text = title,
                style = BoxTheme.type.labelStrong,
                color = colors.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (meta != null) {
                Text(text = meta, style = BoxTheme.type.caption, color = colors.text2, maxLines = 1)
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(columnsHeight),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            content = columns,
        )
    }
}

/** Empty column shown before a session has results. */
@Composable
fun ColumnPlaceholder(modifier: Modifier = Modifier) {
    val base = BoxTheme.colors.text
    Box(
        modifier = modifier
            .fillMaxHeight()
            .background(Brush.verticalGradient(listOf(base.copy(alpha = 0.08f), base.copy(alpha = 0.03f)))),
    )
}

/**
 * Driver column: team-colour gradient, optional race-number art, BUST-cropped portrait, a large
 * figure bottom-left and a black strip with position, code and team abbreviation.
 *
 * [value] uses [valueStyle] (Display 24sp by default; pass `BoxTheme.type.labelStrong` for lap
 * times). [positionColor] tints the position, for example with medal colours. [badge] renders in
 * the top-left corner. For the standings hero, pass a larger [portraitScale] and [portraitTop] and
 * set [bottomShade] to darken the area behind the figure.
 */
@Composable
fun DriverColumnCard(
    headshotUrl: String?,
    code: String,
    teamAbbreviation: String,
    teamColor: Color,
    modifier: Modifier = Modifier,
    position: String? = null,
    positionColor: Color = BoxTheme.colors.text2,
    value: String? = null,
    valueStyle: TextStyle = BoxTheme.type.figure,
    caption: String? = null,
    numberArtUrl: String? = null,
    contentDescription: String? = null,
    portraitScale: Float = 1.42f,
    portraitTop: Dp = 6.dp,
    bottomShade: Boolean = false,
    badge: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
) {
    val colors = BoxTheme.colors
    val density = LocalDensity.current
    val shadow = remember(density) {
        with(density) { Shadow(colors.ground.copy(alpha = 0.7f), Offset(0f, 2.dp.toPx()), 10.dp.toPx()) }
    }
    BoxWithConstraints(
        modifier = modifier
            .fillMaxHeight()
            .clipToBounds()
            .background(teamGradient(teamColor))
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .semantics(mergeDescendants = true) {},
    ) {
        val columnWidth = maxWidth
        val columnHeight = maxHeight
        if (numberArtUrl != null) {
            val artSize = columnWidth * 0.92f
            AsyncImage(
                model = numberArtUrl,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .offset(y = columnHeight * 0.42f - artSize / 2)
                    .size(artSize)
                    .alpha(0.32f),
            )
        }
        val portraitWidth = columnWidth * portraitScale
        HeadshotImage(
            url = headshotUrl,
            mode = HeadshotMode.BUST,
            contentDescription = contentDescription,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .offset(y = portraitTop)
                .wrapContentSize(align = Alignment.TopCenter, unbounded = true)
                .requiredSize(width = portraitWidth, height = portraitWidth * 1.25f),
        )
        if (bottomShade) {
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 30.dp)
                    .fillMaxWidth()
                    .height(90.dp)
                    .background(Brush.verticalGradient(listOf(Color.Transparent, colors.ground.copy(alpha = 0.55f)))),
            )
        }
        if (badge != null) {
            Box(Modifier.padding(10.dp)) { badge() }
        }
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = 10.dp, end = 6.dp, bottom = 38.dp),
        ) {
            if (value != null) {
                Text(
                    text = value,
                    style = valueStyle.copy(shadow = shadow),
                    color = colors.text,
                    maxLines = 1,
                    softWrap = false,
                )
            }
            if (caption != null) {
                Text(text = caption, style = BoxTheme.type.micro.copy(shadow = shadow), color = colors.textSoft, maxLines = 1)
            }
        }
        ColumnStrip(
            modifier = Modifier.align(Alignment.BottomCenter),
            position = position,
            positionColor = positionColor,
            code = code,
            trailing = teamAbbreviation,
        )
    }
}

/**
 * Team column: logo top-left, points beneath it, car side view above the strip with position and
 * team name.
 *
 * The car art faces right and is wider than a column, so it is pinned by its nose a little inside
 * the right edge and its rear runs off the left edge: the front of the car is never cut. A team
 * name too wide for the strip is scaled down rather than cut short.
 */
@Composable
fun TeamColumnCard(
    teamName: String,
    teamColor: Color,
    modifier: Modifier = Modifier,
    position: String? = null,
    points: String? = null,
    logoUrl: String? = null,
    carUrl: String? = null,
    onClick: (() -> Unit)? = null,
) {
    val colors = BoxTheme.colors
    Box(
        modifier = modifier
            .fillMaxHeight()
            .clipToBounds()
            .background(teamGradient(teamColor))
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .semantics(mergeDescendants = true) {},
    ) {
        if (logoUrl != null) {
            AsyncImage(
                model = logoUrl,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                alignment = Alignment.CenterStart,
                modifier = Modifier
                    .padding(start = 10.dp, top = 10.dp)
                    .size(TeamColumnLogo),
            )
        }
        if (points != null) {
            Text(
                text = points,
                style = BoxTheme.type.figure,
                color = colors.text,
                maxLines = 1,
                modifier = Modifier.padding(start = 10.dp, top = 10.dp + TeamColumnLogo + 8.dp),
            )
        }
        if (carUrl != null) {
            AsyncImage(
                model = carUrl,
                contentDescription = "$teamName car",
                contentScale = ContentScale.FillHeight,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = TeamColumnNoseInset, bottom = 34.dp)
                    .height(TeamColumnCarHeight)
                    .wrapContentWidth(align = Alignment.End, unbounded = true),
            )
        }
        ColumnStrip(
            modifier = Modifier.align(Alignment.BottomCenter),
            position = position,
            positionColor = colors.text2,
            code = shortTeamName(teamName),
            codeStyle = BoxTheme.type.codeSmall,
            trailing = null,
            fitCode = true,
        )
    }
}

/** Size of the logo on a [TeamColumnCard]. */
private val TeamColumnLogo = 36.dp

/** Height of the car on a [TeamColumnCard]. */
private val TeamColumnCarHeight = 38.dp

/** Space between the car's nose and the right edge of a [TeamColumnCard]. */
private val TeamColumnNoseInset = 6.dp

/**
 * Bottom strip of a column card: position, code and an optional trailing label. With [fitCode],
 * a code too wide for the strip is scaled down instead of ending in an ellipsis.
 */
@Composable
private fun ColumnStrip(
    position: String?,
    positionColor: Color,
    code: String,
    trailing: String?,
    modifier: Modifier = Modifier,
    codeStyle: TextStyle = BoxTheme.type.code,
    fitCode: Boolean = false,
) {
    val colors = BoxTheme.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(30.dp)
            .background(colors.ground.copy(alpha = 0.74f))
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (position != null) {
            Text(text = position.uppercase(), style = BoxTheme.type.codeSmall, color = positionColor, maxLines = 1)
        }
        if (fitCode) {
            ScaleDownToWidth(Modifier.weight(1f)) {
                Text(text = code.uppercase(), style = codeStyle, color = colors.text, maxLines = 1, softWrap = false)
            }
        } else {
            Text(
                text = code.uppercase(),
                style = codeStyle,
                color = colors.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
        if (trailing != null) {
            Text(
                text = trailing,
                style = BoxTheme.type.tiny.copy(fontWeight = FontWeight.Bold),
                color = colors.textOnMedia,
                maxLines = 1,
                textAlign = TextAlign.End,
            )
        }
    }
}

/**
 * Measures [content] at its natural width and, when that exceeds the available width, scales it
 * down uniformly to fit, keeping it vertically centred.
 */
@Composable
private fun ScaleDownToWidth(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Layout(content = content, modifier = modifier) { measurables, constraints ->
        val placeable = measurables.firstOrNull()?.measure(constraints.copy(minWidth = 0, maxWidth = Constraints.Infinity))
            ?: return@Layout layout(constraints.minWidth, 0) {}
        val scale = if (constraints.hasBoundedWidth && placeable.width > constraints.maxWidth) {
            constraints.maxWidth.toFloat() / placeable.width
        } else {
            1f
        }
        val width = max((placeable.width * scale).roundToInt(), constraints.minWidth)
        layout(width, placeable.height) {
            placeable.placeWithLayer(0, 0) {
                scaleX = scale
                scaleY = scale
                transformOrigin = TransformOrigin(0f, 0.5f)
            }
        }
    }
}

private fun teamGradient(teamColor: Color): Brush =
    Brush.verticalGradient(listOf(teamColor.copy(alpha = 0.55f), teamColor.copy(alpha = 0.2f)))

/**
 * Result or standings row: optional position, avatar, name over team, and a trailing slot for
 * figures such as a gap and [PositionChange].
 */
@Composable
fun DriverRow(
    name: String,
    team: String,
    headshotUrl: String?,
    teamColor: Color,
    modifier: Modifier = Modifier,
    position: String? = null,
    avatarSize: Dp = 38.dp,
    showDivider: Boolean = true,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val colors = BoxTheme.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .then(
                if (showDivider) {
                    Modifier.drawBehind {
                        drawRect(colors.hairline, size = GeometrySize(size.width, 1.dp.toPx()))
                    }
                } else {
                    Modifier
                },
            )
            .then(if (onClick != null) Modifier.rowClickable(onClick = onClick) else Modifier)
            .semantics(mergeDescendants = true) {}
            .padding(horizontal = BoxDimens.contentInset),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (position != null) {
            Text(
                text = position,
                style = BoxTheme.type.rowFigure,
                color = colors.text,
                textAlign = TextAlign.End,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.widthIn(min = 30.dp),
            )
        }
        DriverAvatar(url = headshotUrl, teamColor = teamColor, size = avatarSize)
        Column(modifier = Modifier.weight(1f)) {
            Text(text = name, style = BoxTheme.type.rowTitle, color = colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(text = team, style = BoxTheme.type.caption.copy(lineHeight = 18.sp), color = colors.text3, maxLines = 1)
        }
        if (trailing != null) trailing()
    }
}

/**
 * Team name short enough for a narrow column strip, for example "Red Bull" for "Red Bull Racing"
 * and "Haas" for "Haas F1 Team". Names that are already short are returned unchanged.
 */
fun shortTeamName(name: String): String {
    val trimmed = name.trim()
    if (trimmed.equals("Racing Bulls", ignoreCase = true)) return trimmed
    return trimmed
        .replace(Regex("(?i)\\s+(F1 Team|Formula One Team|F1|Racing|Team)$"), "")
        .replace(Regex("(?i)^(Kick|Stake F1 Team Kick|BWT|Visa Cash App|MoneyGram|Oracle)\\s+"), "")
        .ifBlank { trimmed }
}

package com.f1tracker.ui.design.paddock

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.f1tracker.ui.design.BoxIcons
import com.f1tracker.ui.design.BoxShapes
import com.f1tracker.ui.design.BoxTheme
import com.f1tracker.ui.design.components.SkeletonBlock
import com.f1tracker.ui.design.rowClickable
import kotlin.math.max
import kotlin.math.roundToInt

/*
 * The card system: the tokens, type, controls and helpers every card-language screen shares.
 *
 * Everything below a full-bleed hero is a card on the black ground with 16dp gutters: a photo forms
 * its top or side and the same card continues as a solid surface holding the text. One outer
 * radius ([CardShape]), square joins inside, no card inside a card, no text on the ground except
 * section titles ([CardSectionHeader]).
 */

/** Screen gutter of everything below the hero. */
internal val Gutter = 16.dp

/** The outer corner radius of every card, the same as the Latest tiles elsewhere in the app. */
internal val CardRadius = 22.dp

/** The shape of every card: [CardRadius] on all four outer corners. */
internal val CardShape: Shape = RoundedCornerShape(CardRadius)

/** Corner radius of buttons inside the radius family. */
internal val ButtonShape: Shape = RoundedCornerShape(14.dp)

/** Corner radius of small tags such as "LIVE" and "Provisional". */
internal val TagShape: Shape = RoundedCornerShape(8.dp)

/** Space above every section header. */
internal val SectionTop = 32.dp

/** Space between a section header and its content. */
internal val HeaderGap = 12.dp

/** Thin gap between the photos of one card, in the card's own surface colour. */
internal val PhotoGap = 2.dp

/** Neutral panel colour for a driver or team without one. */
internal val NeutralPanel = Color(0xFF2A2A2A)

/** Opacity of the white race-number art behind a portrait. */
internal const val NumberArtAlpha = 0.2f

/** Width over height of the BUST crop of an official portrait. */
internal const val BustAspect = 0.8f

/**
 * The colour a team's photos stand on: the team colour with its luminance capped, so bright
 * colours such as Mercedes teal or McLaren papaya keep their hue but carry white type at 4.5:1,
 * and very dark ones still read against the black ground.
 */
internal fun panelColor(team: Color?): Color {
    if (team == null || team == Color.Unspecified) return NeutralPanel
    val linear = team.convert(ColorSpaces.LinearExtendedSrgb)
    val luminance = 0.2126f * linear.red + 0.7152f * linear.green + 0.0722f * linear.blue
    if (luminance <= 0.0001f) return NeutralPanel
    val target = luminance.coerceIn(0.06f, 0.165f)
    val factor = target / luminance
    return Color(
        red = (linear.red * factor).coerceIn(0f, 1f),
        green = (linear.green * factor).coerceIn(0f, 1f),
        blue = (linear.blue * factor).coerceIn(0f, 1f),
        alpha = 1f,
        colorSpace = ColorSpaces.LinearExtendedSrgb,
    ).convert(ColorSpaces.Srgb)
}

/** Space above the first section header of a page that opens under pinned tabs or a switch. */
internal val FirstSectionTop = 12.dp

/** Height of the title row of a [CardSectionHeader]. */
private val SectionTitleHeight = 28.dp

/**
 * Section header on the ground, the one header of every screen: the title on the left and a quiet
 * action on the right, a grey label with a chevron. Without [onAction] the label is a passive note.
 * The [first] header of a page that opens under pinned tabs or a switch sits closer to them
 * ([FirstSectionTop] instead of [SectionTop]).
 */
@Composable
internal fun CardSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    action: String? = null,
    onAction: (() -> Unit)? = null,
    first: Boolean = false,
) {
    val colors = BoxTheme.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = if (first) FirstSectionTop else SectionTop, bottom = HeaderGap)
            .height(SectionTitleHeight),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = BoxTheme.type.sectionTitle.copy(fontSize = 20.sp, lineHeight = 24.sp),
            color = colors.text,
            maxLines = 1,
            modifier = Modifier
                .padding(start = Gutter)
                .weight(1f)
                .semantics { heading() },
        )
        if (action != null) {
            if (onAction != null) {
                Row(
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .rowClickable(onClickLabel = action, onClick = onAction)
                        .padding(start = 12.dp, end = Gutter - 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(text = action, style = BoxTheme.type.action, color = colors.text2, maxLines = 1)
                    Icon(BoxIcons.ChevronRight, contentDescription = null, tint = colors.text2, modifier = Modifier.size(18.dp))
                }
            } else {
                Text(
                    text = action,
                    style = BoxTheme.type.label,
                    color = colors.text3,
                    maxLines = 1,
                    modifier = Modifier.padding(start = 12.dp, end = Gutter),
                )
            }
        }
    }
}

/** Adds a [CardSectionHeader] item to a lazy list. */
internal fun LazyListScope.cardSection(
    key: String,
    title: String,
    action: String? = null,
    onAction: (() -> Unit)? = null,
    first: Boolean = false,
) {
    item(key = key, contentType = "section-header") { CardSectionHeader(title = title, action = action, onAction = onAction, first = first) }
}

/** Skeleton of a [CardSectionHeader] at its size: a bar of [width] in place of the title. */
@Composable
internal fun CardSectionHeaderSkeleton(first: Boolean = false, width: Dp = 120.dp) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = if (first) FirstSectionTop else SectionTop, bottom = HeaderGap, start = Gutter)
            .height(SectionTitleHeight),
        contentAlignment = Alignment.CenterStart,
    ) { SkeletonBar(width, 18.dp) }
}

/** Adds a [CardSectionHeaderSkeleton] item to a lazy list. */
internal fun LazyListScope.cardSectionSkeleton(key: String, first: Boolean = false, width: Dp = 120.dp) {
    item(key = key, contentType = "section-header") { CardSectionHeaderSkeleton(first, width) }
}

/** A 52dp button in the radius family: pink for the primary action, raised grey otherwise. */
@Composable
internal fun CardButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = true,
) {
    val colors = BoxTheme.colors
    Box(
        modifier = modifier
            .height(52.dp)
            .clip(ButtonShape)
            .background(if (primary) colors.pink else colors.raised)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = BoxTheme.type.button.copy(fontSize = 16.sp),
            color = if (primary) colors.onPink else colors.text,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.padding(horizontal = 12.dp),
        )
    }
}

/** A small tag, such as "Provisional", on a translucent white ground. */
@Composable
internal fun Tag(text: String, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .height(24.dp)
            .clip(TagShape)
            .background(Color.White.copy(alpha = 0.14f))
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text = text, style = BoxTheme.type.caption.copy(fontWeight = FontWeight.SemiBold), color = BoxTheme.colors.text, maxLines = 1)
    }
}

/** The red "LIVE" tag, still: no pulse. */
@Composable
internal fun LiveTag(modifier: Modifier = Modifier) {
    val colors = BoxTheme.colors
    Row(
        modifier = modifier
            .height(24.dp)
            .clip(TagShape)
            .background(colors.live)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(6.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(colors.onLive),
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = "LIVE",
            style = BoxTheme.type.labelStrong.copy(fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.5.sp),
            color = colors.onLive,
            maxLines = 1,
        )
    }
}

/**
 * A card in place of a block that could not load, or has nothing yet: an optional short [title]
 * over the message, and, when there is one, a retry button against the right edge. The one notice
 * card of every screen.
 */
@Composable
internal fun NoticeCard(
    message: String,
    modifier: Modifier = Modifier,
    title: String? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val colors = BoxTheme.colors
    Row(
        modifier = modifier
            .padding(horizontal = Gutter)
            .fillMaxWidth()
            .heightIn(min = 76.dp)
            .clip(CardShape)
            .background(colors.card)
            .padding(start = 18.dp, end = 12.dp, top = 14.dp, bottom = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (title != null) {
            androidx.compose.foundation.layout.Column(Modifier.weight(1f), verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(4.dp)) {
                Text(text = title, style = BoxTheme.type.cardTitle, color = colors.text)
                Text(text = message, style = BoxTheme.type.label, color = colors.textSoft)
            }
        } else {
            Text(text = message, style = BoxTheme.type.body, color = colors.textSoft, modifier = Modifier.weight(1f))
        }
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.width(12.dp))
            CardButton(text = actionLabel, onClick = onAction, primary = false, modifier = Modifier.width(112.dp))
        }
    }
}

/** A skeleton bar. */
@Composable
internal fun SkeletonBar(width: Dp, height: Dp, modifier: Modifier = Modifier) {
    SkeletonBlock(modifier.size(width, height), shape = BoxShapes.badge)
}

/**
 * Measures [content] at its natural width and scales it down uniformly when that is wider than
 * the space, so a long name shrinks instead of ending in an ellipsis.
 */
@Composable
internal fun FitWidth(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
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

/** A name or title set in a card body in the display face, the same in every card. */
@Composable
internal fun cardDisplayTitle() = BoxTheme.type.displaySmall.copy(fontSize = 24.sp, lineHeight = 27.sp)

/** A large figure against the right edge of a card body, such as points or days to go. */
@Composable
internal fun cardDisplayFigure() = BoxTheme.type.displayLarge.copy(fontSize = 36.sp, lineHeight = 38.sp)

/** A clickable that reads as a button, with the app's row press feedback. */
internal fun Modifier.tap(label: String, onClick: () -> Unit): Modifier =
    this.rowClickable(onClickLabel = label, role = Role.Button, onClick = onClick)

/**
 * [style] at the largest size, down to [minSize], at which every one of [texts] fits [width] on one
 * line, so names side by side share one size instead of each shrinking on its own.
 */
@OptIn(ExperimentalTextApi::class)
@Composable
internal fun sharedFit(texts: List<String>, style: TextStyle, width: Dp, minSize: TextUnit = 11.sp): TextStyle {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    return remember(texts, style, width, density) {
        val limit = with(density) { width.toPx() }
        val widest = texts.maxOfOrNull { measurer.measure(it, style, softWrap = false, maxLines = 1).size.width } ?: 0
        if (widest == 0 || widest <= limit) {
            style
        } else {
            val size = (style.fontSize.value * limit / widest * 0.98f).coerceAtLeast(minSize.value)
            style.copy(fontSize = size.sp, lineHeight = (size * 1.2f).sp)
        }
    }
}

/** A card-sized neutral block, for skeletons. */
@Composable
internal fun CardSkeleton(height: Dp, modifier: Modifier = Modifier) {
    SkeletonBlock(
        modifier
            .fillMaxWidth()
            .height(height),
        shape = CardShape,
    )
}

/** SquareShape corners, for the photos and skeleton pieces inside a card. */
internal val SquareShape = androidx.compose.ui.graphics.RectangleShape

/**
 * Text in [color] cut to [maxLines] at the end of the last whole word that fits, followed by an
 * ellipsis, so a headline, a summary or a caption never stops in the middle of a word.
 */
@OptIn(ExperimentalTextApi::class)
@Composable
internal fun WholeWordText(
    text: String,
    style: TextStyle,
    maxLines: Int,
    modifier: Modifier = Modifier,
    color: Color = BoxTheme.colors.text,
) {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val width = constraints.maxWidth
        val shown = remember(text, style, maxLines, width, density) {
            if (width == Constraints.Infinity) return@remember text
            val fits = { candidate: String ->
                !measurer.measure(candidate, style, maxLines = maxLines, constraints = Constraints(maxWidth = width)).hasVisualOverflow
            }
            if (fits(text)) return@remember text
            val words = text.trim().split(Regex("\\s+"))
            var count = words.size - 1
            while (count > 0) {
                val candidate = words.take(count).joinToString(" ").trimEnd(',', ';', ':', '-', '–', '—', '|') + "…"
                if (fits(candidate)) return@remember candidate
                count--
            }
            text
        }
        Text(text = shown, style = style, color = color, maxLines = maxLines)
    }
}

/**
 * The play control of every clip and episode, in the button radius family: [size] square, pink
 * when [current] (or always, on a team radio card), raised grey otherwise, with the play or pause
 * icon. With [onClick] it is its own 48dp touch target; without, the card around it takes the tap.
 */
@Composable
internal fun PlayButton(
    playing: Boolean,
    modifier: Modifier = Modifier,
    size: Dp = PlayButtonSize,
    current: Boolean = true,
    onClick: (() -> Unit)? = null,
) {
    val colors = BoxTheme.colors
    val label = if (playing) "Pause" else "Play"
    Box(
        modifier = modifier
            .then(
                if (onClick != null) {
                    Modifier
                        .size(maxOf(size, 48.dp))
                        .clickable(role = Role.Button, onClickLabel = label, onClick = onClick)
                        .semantics { contentDescription = label }
                } else {
                    Modifier
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(size)
                .clip(RoundedCornerShape(size * PlayCornerShare))
                .background(if (current) colors.pink else colors.raised),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = if (playing) BoxIcons.Pause else BoxIcons.Play,
                contentDescription = null,
                tint = if (current) colors.onPink else colors.text,
                modifier = Modifier.size(size * 0.42f),
            )
        }
    }
}

/** Size of a [PlayButton] on a team radio card, the size of a [CardButton]'s height. */
internal val PlayButtonSize = 52.dp

/** Corner radius of a [PlayButton] as a share of its size: [ButtonShape]'s 14dp at 52dp. */
private const val PlayCornerShare = 14f / 52f

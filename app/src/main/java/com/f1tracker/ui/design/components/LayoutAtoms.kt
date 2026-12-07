package com.f1tracker.ui.design.components

import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.f1tracker.ui.design.BoxDimens
import com.f1tracker.ui.design.BoxMotion
import com.f1tracker.ui.design.BoxShapes
import com.f1tracker.ui.design.BoxTheme

/**
 * Section heading with an optional trailing action.
 *
 * When [onAction] is set, [actionLabel] renders as a pink link; without it, [actionLabel] is a
 * passive grey note such as "Per stop".
 */
@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    contentPadding: PaddingValues = PaddingValues(horizontal = BoxDimens.contentInset),
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(contentPadding),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = BoxTheme.type.sectionTitle,
            color = BoxTheme.colors.text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f, fill = false)
                .semantics { heading() },
        )
        if (actionLabel != null) {
            Spacer(Modifier.width(12.dp))
            if (onAction != null) {
                Text(
                    text = actionLabel,
                    style = BoxTheme.type.action,
                    color = BoxTheme.colors.pink,
                    modifier = Modifier.clickable(role = Role.Button, onClick = onAction),
                )
            } else {
                Text(text = actionLabel, style = BoxTheme.type.label, color = BoxTheme.colors.text2)
            }
        }
    }
}

/** Card surface; clickable when [onClick] is set. */
@Composable
fun BoxCard(
    modifier: Modifier = Modifier,
    shape: Shape = BoxShapes.card,
    color: Color = BoxTheme.colors.card,
    border: BorderStroke? = null,
    onClick: (() -> Unit)? = null,
    onClickLabel: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .then(
                if (onClick != null) {
                    Modifier.clickable(onClickLabel = onClickLabel, role = Role.Button, onClick = onClick)
                } else {
                    Modifier
                },
            )
            .clip(shape)
            .then(if (border != null) Modifier.border(border, shape) else Modifier)
            .background(color),
        content = content,
    )
}

/** Visual treatment of a [PillChip]. */
enum class PillChipVariant {
    /** Solid accent background with dark text; defaults to brand pink. */
    Filled,

    /** Neutral tile background, or a translucent wash of the accent when one is given. */
    Tonal,

    /** White background with black text; the selected state of a filter row. */
    Selected,
}

/** Height, padding and type size of a [PillChip]. */
@Immutable
data class PillChipSize(val height: Dp, val horizontalPadding: Dp, val fontSize: TextUnit) {
    companion object {
        /** 22dp, for badges over imagery such as "Champion". */
        val ExtraSmall = PillChipSize(22.dp, 8.dp, 11.sp)

        /** 24dp, for status tags such as "This weekend". */
        val Small = PillChipSize(24.dp, 10.dp, 12.sp)

        /** 30dp with 12sp text, for live status chips. */
        val Compact = PillChipSize(30.dp, 11.dp, 12.sp)

        /** 30dp with 13sp text, for facts such as "57 laps". */
        val Medium = PillChipSize(30.dp, 12.dp, 13.sp)

        /** 36dp, for filter rows. */
        val Large = PillChipSize(36.dp, 14.dp, 14.sp)
    }
}

/**
 * Fully rounded chip for filters, facts and statuses.
 *
 * [accent] tints a [PillChipVariant.Tonal] chip (for example the green "Track clear" status) and
 * sets the background of a [PillChipVariant.Filled] chip. [showDot] prefixes a 7dp status dot.
 * When [onClick] is set, [role] defaults to a button; pass [Role.Tab] for filter rows so the
 * [PillChipVariant.Selected] chip reports its selected state.
 */
@Composable
fun PillChip(
    text: String,
    modifier: Modifier = Modifier,
    variant: PillChipVariant = PillChipVariant.Tonal,
    size: PillChipSize = PillChipSize.Medium,
    accent: Color? = null,
    contentColor: Color? = null,
    leadingIcon: ImageVector? = null,
    leadingIconTint: Color? = null,
    trailingIcon: ImageVector? = null,
    showDot: Boolean = false,
    fontWeight: FontWeight? = null,
    role: Role = Role.Button,
    onClick: (() -> Unit)? = null,
) {
    val colors = BoxTheme.colors
    val container: Color
    val content: Color
    val weight: FontWeight
    when (variant) {
        PillChipVariant.Filled -> {
            container = accent ?: colors.pink
            content = contentColor ?: colors.onPink
            weight = FontWeight.ExtraBold
        }
        PillChipVariant.Selected -> {
            container = colors.text
            content = contentColor ?: colors.ground
            weight = FontWeight.Bold
        }
        PillChipVariant.Tonal -> {
            container = accent?.copy(alpha = 0.16f) ?: colors.tile
            content = contentColor ?: accent?.let { tonalTextFor(it) } ?: colors.text
            weight = if (accent != null) FontWeight.Bold else FontWeight.SemiBold
        }
    }
    val animatedContainer by animateColorAsState(container, BoxMotion.fade(), label = "chipContainer")
    val animatedContent by animateColorAsState(content, BoxMotion.fade(), label = "chipContent")
    val chipModifier = modifier
        .height(size.height)
        .then(
            when {
                onClick == null -> Modifier
                role == Role.Tab -> Modifier.selectable(
                    selected = variant == PillChipVariant.Selected,
                    role = Role.Tab,
                    onClick = onClick,
                )
                else -> Modifier.clickable(role = role, onClick = onClick)
            },
        )
        .clip(BoxShapes.pill)
        .drawBehind { drawRect(animatedContainer) }
        .padding(horizontal = size.horizontalPadding)
    Row(
        modifier = chipModifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (size.height <= 24.dp) 4.dp else 6.dp),
    ) {
        if (showDot) {
            Box(
                Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(accent ?: content),
            )
        }
        if (leadingIcon != null) {
            Icon(
                imageVector = leadingIcon,
                contentDescription = null,
                tint = leadingIconTint ?: content,
                modifier = Modifier.size(if (size.height <= 24.dp) 11.dp else 14.dp),
            )
        }
        Text(
            text = text,
            style = BoxTheme.type.label.copy(
                fontSize = size.fontSize,
                fontWeight = fontWeight ?: weight,
                fontFeatureSettings = "tnum",
            ),
            color = animatedContent,
            maxLines = 1,
        )
        if (trailingIcon != null) {
            Icon(
                imageVector = trailingIcon,
                contentDescription = null,
                tint = animatedContent,
                modifier = Modifier.size(15.dp),
            )
        }
    }
}

@Composable
private fun tonalTextFor(accent: Color): Color {
    val colors = BoxTheme.colors
    return when (accent) {
        colors.green -> colors.greenTonalText
        colors.purple -> colors.purpleTonalText
        colors.pink -> colors.pinkTonalText
        else -> accent
    }
}

/**
 * Pill segmented control, as on Standings (Drivers and Teams) and Live (Timing, Tyres, Messages).
 *
 * The white indicator slides between equal-width segments. [large] selects the 42dp, 14sp size.
 */
@Composable
fun SegmentedTabs(
    tabs: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    large: Boolean = false,
) {
    val colors = BoxTheme.colors
    val height = if (large) 42.dp else 40.dp
    val gap = 4.dp
    val labelStyle = BoxTheme.type.label.copy(fontSize = if (large) 14.sp else 13.sp)
    BoxWithConstraints(
        modifier = modifier
            .height(height)
            .clip(BoxShapes.pill)
            .background(colors.tile)
            .padding(gap),
    ) {
        val count = tabs.size.coerceAtLeast(1)
        val segmentWidth = (maxWidth - gap * (count - 1)) / count
        val indicatorOffset by animateDpAsState(
            targetValue = (segmentWidth + gap) * selectedIndex.coerceIn(0, count - 1),
            label = "segmentIndicator",
        )
        Box(
            Modifier
                .offset(x = indicatorOffset)
                .width(segmentWidth)
                .fillMaxHeight()
                .clip(BoxShapes.pill)
                .background(colors.text),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight()
                .selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(gap),
        ) {
            tabs.forEachIndexed { index, label ->
                val selected = index == selectedIndex
                val textColor by animateColorAsState(
                    targetValue = if (selected) colors.ground else colors.text2,
                    label = "segmentText",
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(BoxShapes.pill)
                        .selectable(
                            selected = selected,
                            role = Role.Tab,
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { onSelect(index) },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = label,
                        style = labelStyle.copy(fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold),
                        color = textColor,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/** Text tabs with a 3dp pink underline on the selected tab, as on the round page. */
@Composable
fun UnderlineTabs(
    tabs: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(horizontal = BoxDimens.contentInset),
) {
    val colors = BoxTheme.colors
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(42.dp)
            .drawBehind {
                val stroke = 1.dp.toPx()
                drawRect(
                    color = colors.hairline,
                    topLeft = Offset(0f, size.height - stroke),
                    size = Size(size.width, stroke),
                )
            },
    ) {
        Row(
            modifier = Modifier
                .fillMaxHeight()
                .horizontalScroll(rememberScrollState())
                .padding(contentPadding)
                .selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            tabs.forEachIndexed { index, label ->
                val selected = index == selectedIndex
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .selectable(
                            selected = selected,
                            role = Role.Tab,
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { onSelect(index) },
                        )
                        .drawBehind {
                            if (selected) {
                                val bar = 3.dp.toPx()
                                drawRoundRect(
                                    color = colors.pink,
                                    topLeft = Offset(0f, size.height - bar),
                                    size = Size(size.width, bar),
                                    cornerRadius = CornerRadius(bar / 2f),
                                )
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = label,
                        style = if (selected) BoxTheme.type.button else BoxTheme.type.buttonSecondary,
                        color = if (selected) colors.text else colors.text2,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/** Size of a [StatTile]. */
enum class StatTileSize {
    /** 64dp card tile with a 20sp figure above its label, as on the circuit page. */
    Regular,

    /** 64dp sheet tile with the label above a 14sp figure, as in the live driver sheet. */
    Compact,
}

/** Labelled figure such as lap length or best lap. [caption] adds a third line under the figure. */
@Composable
fun StatTile(
    value: String,
    label: String,
    modifier: Modifier = Modifier,
    unit: String? = null,
    caption: String? = null,
    valueColor: Color = BoxTheme.colors.text,
    size: StatTileSize = StatTileSize.Regular,
) {
    val colors = BoxTheme.colors
    val type = BoxTheme.type
    val regular = size == StatTileSize.Regular
    Column(
        modifier = modifier
            .heightIn(min = 64.dp)
            .clip(if (regular) BoxShapes.statTile else BoxShapes.tile)
            .background(if (regular) colors.card else colors.tile)
            .semantics(mergeDescendants = true) {}
            .padding(horizontal = if (regular) 14.dp else 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
    ) {
        val labelStyle = if (regular) type.micro else type.tiny
        val labelColor = if (regular) colors.text2 else colors.text3
        val figure = buildAnnotatedString {
            append(value)
            if (unit != null) {
                withStyle(SpanStyle(fontSize = if (regular) 11.sp else 9.sp, color = labelColor)) {
                    append(" ")
                    append(unit)
                }
            }
        }
        if (!regular) Text(text = label, style = labelStyle, color = labelColor, maxLines = 1)
        Text(
            text = figure,
            style = if (regular) type.figureSmall else type.figureCompact,
            color = valueColor,
            maxLines = 1,
        )
        if (regular) Text(text = label, style = labelStyle, color = labelColor, maxLines = 1)
        if (caption != null) Text(text = caption, style = type.tiny, color = colors.text3, maxLines = 1)
    }
}

/** Size of a [PrimaryButton] or [SecondaryButton]. */
enum class BoxButtonSize {
    /** 48dp, 15sp. */
    Regular,

    /** 40dp, 14sp. */
    Compact,
}

/** Pink call-to-action button with black text. */
@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    size: BoxButtonSize = BoxButtonSize.Regular,
) {
    BoxButton(
        text = text,
        onClick = onClick,
        modifier = modifier,
        icon = icon,
        enabled = enabled,
        size = size,
        container = BoxTheme.colors.pink,
        content = BoxTheme.colors.onPink,
        primary = true,
    )
}

/** Neutral button on the raised surface. */
@Composable
fun SecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    size: BoxButtonSize = BoxButtonSize.Regular,
    trailingIcon: ImageVector? = null,
    accessibilityLabel: String? = null,
) {
    BoxButton(
        text = text,
        onClick = onClick,
        modifier = modifier,
        icon = icon,
        enabled = enabled,
        size = size,
        container = BoxTheme.colors.raised,
        content = BoxTheme.colors.text,
        primary = false,
        trailingIcon = trailingIcon,
        accessibilityLabel = accessibilityLabel,
    )
}

@Composable
private fun BoxButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier,
    icon: ImageVector?,
    enabled: Boolean,
    size: BoxButtonSize,
    container: Color,
    content: Color,
    primary: Boolean,
    trailingIcon: ImageVector? = null,
    accessibilityLabel: String? = null,
) {
    val regular = size == BoxButtonSize.Regular
    val baseStyle = if (primary) BoxTheme.type.button else BoxTheme.type.buttonSecondary
    Row(
        modifier = modifier
            .height(if (regular) 48.dp else 40.dp)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .alpha(if (enabled) 1f else 0.4f)
            .clip(BoxShapes.pill)
            .background(container)
            .then(
                if (accessibilityLabel != null) Modifier.semantics { contentDescription = accessibilityLabel } else Modifier,
            )
            .padding(horizontal = if (regular) 22.dp else 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(imageVector = icon, contentDescription = null, tint = content, modifier = Modifier.size(18.dp))
        }
        Text(
            text = text,
            style = if (regular) baseStyle else baseStyle.copy(fontSize = 14.sp),
            color = content,
            maxLines = 1,
            modifier = if (accessibilityLabel != null) Modifier.clearAndSetSemantics {} else Modifier,
        )
        if (trailingIcon != null) {
            Icon(imageVector = trailingIcon, contentDescription = null, tint = content, modifier = Modifier.size(24.dp))
        }
    }
}

/** Circular icon button on the tile surface, used for back, share and search. */
@Composable
fun IconCircleButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    iconSize: Dp = 20.dp,
) {
    Box(
        modifier = modifier
            .size(size)
            .clickable(role = Role.Button, onClickLabel = contentDescription, onClick = onClick)
            .clip(CircleShape)
            .background(BoxTheme.colors.tile),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = BoxTheme.colors.text,
            modifier = Modifier.size(iconSize),
        )
    }
}

/** One-pixel rule. [strong] uses the divider colour used inside cards instead of the row hairline. */
@Composable
fun Hairline(modifier: Modifier = Modifier, strong: Boolean = false) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(if (strong) BoxTheme.colors.divider else BoxTheme.colors.hairline),
    )
}

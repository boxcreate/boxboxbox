package com.f1tracker.ui.design

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * Colour tokens of the BOX BOX BOX design system.
 *
 * Components read these through [BoxTheme.colors]; no component hardcodes a colour value.
 */
@Immutable
data class BoxColors(
    /** Screen background. */
    val ground: Color = Color(0xFF000000),
    /** Card surface. */
    val card: Color = Color(0xFF121212),
    /** Chips, tiles and icon buttons. */
    val tile: Color = Color(0xFF1C1C1C),
    /** Secondary buttons and raised sheets. */
    val raised: Color = Color(0xFF262626),
    /** Row separators. */
    val hairline: Color = Color(0xFF1F1F1F),
    /** Section dividers inside cards. */
    val divider: Color = Color(0xFF242424),
    /** Primary text. */
    val text: Color = Color(0xFFFFFFFF),
    /** Secondary text. */
    val text2: Color = Color(0xFFA6A6A6),
    /** Tertiary text and captions. */
    val text3: Color = Color(0xFF8A8A8A),
    /** Body copy on cards and neutral chips. */
    val textSoft: Color = Color(0xFFD0D0D0),
    /** Small labels placed over photography and team-tinted media. */
    val textOnMedia: Color = Color(0xFFC8C8C8),
    /** De-emphasised numerals, such as the total in a lap counter. */
    val textFaint: Color = Color(0xFF5A5A5A),
    /** Brand pink. */
    val pink: Color = Color(0xFFFF0080),
    /** Content placed on brand pink. */
    val onPink: Color = Color(0xFF000000),
    /** Live state and red flags. */
    val live: Color = Color(0xFFFF3B30),
    /** Content placed on the live red. */
    val onLive: Color = Color(0xFFFFFFFF),
    /** Overall session best. */
    val purple: Color = Color(0xFFB26BFF),
    /** Personal best and positions gained. */
    val green: Color = Color(0xFF30D158),
    /** Yellow flags, slower sectors, gold medal. */
    val yellow: Color = Color(0xFFFFD60A),
    /** Pit lane. */
    val pit: Color = Color(0xFF5B7CFA),
    /** Positions lost and penalties. */
    val lost: Color = Color(0xFFFF6B5E),
    /** Text tint for green tonal chips. */
    val greenTonalText: Color = Color(0xFF4ADE80),
    /** Text tint for purple tonal chips. */
    val purpleTonalText: Color = Color(0xFFC79BFF),
    /** Text tint for pink tonal chips. */
    val pinkTonalText: Color = Color(0xFFFF5CAD),
    /** Soft tyre. */
    val tyreSoft: Color = Color(0xFFFF453A),
    /** Medium tyre. */
    val tyreMedium: Color = Color(0xFFFFD60A),
    /** Hard tyre. */
    val tyreHard: Color = Color(0xFFF4F4F4),
    /** Intermediate tyre. */
    val tyreIntermediate: Color = Color(0xFF30D158),
    /** Full wet tyre. */
    val tyreWet: Color = Color(0xFF0A84FF),
    /** Silver medal. */
    val medalSilver: Color = Color(0xFFE5E5E5),
    /** Bronze medal. */
    val medalBronze: Color = Color(0xFFE0A060),
    /** Floating navigation bar container, drawn at 94 percent opacity. */
    val navContainer: Color = Color(0xFF1E1E1E),
    /** Circuit map container. */
    val mapSurface: Color = Color(0xFF0A0A0A),
    /** Separator glyphs between countdown numerals. */
    val separatorGlyph: Color = Color(0xFF3E3E3E),
    /** Waveform bars that have not been played. */
    val waveformIdle: Color = Color(0xFF4A4A4A),
    /** Mini sectors without a time. */
    val sectorNone: Color = Color(0xFF333333),
    /** Progress tracks and chart grid lines. */
    val track: Color = Color(0xFF222222),
    /** Outline of corner-number markers and sheet handles. */
    val markerOutline: Color = Color(0xFF3A3A3A),
    /** Corner-number text on circuit maps. */
    val markerText: Color = Color(0xFFD9D9D9),
)

/** Composition local carrying the active [BoxColors]. */
val LocalBoxColors = staticCompositionLocalOf { BoxColors() }

package com.f1tracker.ui.design

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp

/** Corner shapes of the design system. */
object BoxShapes {
    /** Hero cards such as the next-race card and the champion card. */
    val hero: Shape = RoundedCornerShape(32.dp)

    /** Standard cards. */
    val card: Shape = RoundedCornerShape(24.dp)

    /** Large cards such as the standings podium and finale rows. */
    val cardLarge: Shape = RoundedCornerShape(26.dp)

    /** Circuit map container and featured media. */
    val mediaLarge: Shape = RoundedCornerShape(28.dp)

    /** Media tiles in the feed grid. */
    val media: Shape = RoundedCornerShape(22.dp)

    /** Horizontal radio clip cards. */
    val clipCard: Shape = RoundedCornerShape(20.dp)

    /** Stat tiles on cards. */
    val statTile: Shape = RoundedCornerShape(18.dp)

    /** Small tiles inside sheets. */
    val tile: Shape = RoundedCornerShape(16.dp)

    /** Race control badges. */
    val badge: Shape = RoundedCornerShape(6.dp)

    /** Country flag thumbnails. */
    val flag: Shape = RoundedCornerShape(4.dp)

    /** Chips, buttons and other fully rounded elements. */
    val pill: Shape = CircleShape

    /** Bottom sheets. */
    val sheet: Shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)
}

/** Layout dimensions shared across screens. */
object BoxDimens {
    /** Horizontal inset of cards from the screen edge. */
    val cardInset = 12.dp

    /** Horizontal inset of section headers, rows and free text. */
    val contentInset = 20.dp

    /** Height of the header bar. */
    val headerHeight = 56.dp

    /** Bottom padding that keeps scrolling content clear of the floating navigation bar. */
    val navBarClearance = 88.dp

    /** Gap between section header and its content. */
    val sectionGap = 12.dp
}

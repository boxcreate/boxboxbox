package com.f1tracker.ui.redesign.live

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.f1tracker.ui.design.BoxTheme
import com.f1tracker.ui.design.paddock.CardButton
import com.f1tracker.ui.design.paddock.NoticeCard
import com.f1tracker.ui.design.paddock.CardSectionHeader
import com.f1tracker.ui.design.paddock.CardShape
import com.f1tracker.ui.design.paddock.Gutter
import com.f1tracker.ui.design.paddock.canonical
import com.f1tracker.ui.redesign.round.DriverVisual
import com.f1tracker.ui.redesign.round.resolveDriver
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

/*
 * The card language on the Live screen: section headers ([CardSectionHeader]) on the ground,
 * everything else in cards on the 16dp gutters with the one card radius. Long lists are the shared
 * card rows ([cardRows]); team radio is the shared [TeamRadioCard].
 */

/** A card on the gutters: the card surface and radius, its [content] laid out in a column. */
@Composable
internal fun LiveCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    clickLabel: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .padding(horizontal = Gutter)
            .fillMaxWidth()
            .clip(CardShape)
            .background(BoxTheme.colors.card)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClickLabel = clickLabel, onClick = onClick) else Modifier),
        content = content,
    )
}

/** A driver of the live feed as the app's driver visual (portrait and number art), by number and code. */
@Composable
internal fun rememberLiveDriver(
    racingNumber: String?,
    code: String?,
    teamColor: Color = Color.Unspecified,
    headshotUrl: String? = null,
    fullName: String? = null,
): DriverVisual =
    remember(racingNumber, code, teamColor, headshotUrl, fullName) {
        liveDriver(racingNumber, code, teamColor, headshotUrl, fullName)
    }

/** [rememberLiveDriver] outside composition. */
internal fun liveDriver(
    racingNumber: String?,
    code: String?,
    teamColor: Color = Color.Unspecified,
    headshotUrl: String? = null,
    fullName: String? = null,
): DriverVisual =
    resolveDriver(
        number = racingNumber?.trim()?.toIntOrNull(),
        code = code?.takeIf { it.length == 3 },
        driverId = null,
        givenName = null,
        familyName = null,
        teamId = null,
        teamName = null,
        fallbackColor = teamColor.takeIf { it != Color.Unspecified },
        fallbackHeadshot = headshotUrl,
        fallbackFullName = fullName?.takeIf { it.isNotBlank() },
    ).canonical()

/** A plain line inside a card, such as how to read a chart or why it is still empty. */
@Composable
internal fun CardNote(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = BoxTheme.type.label,
        color = BoxTheme.colors.text2,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
    )
}

package com.f1tracker.ui.games

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.f1tracker.ui.design.BoxTheme
import com.f1tracker.ui.design.paddock.ButtonShape
import com.f1tracker.ui.design.paddock.CardButton
import com.f1tracker.ui.design.paddock.CardShape
import com.f1tracker.ui.design.paddock.cardDisplayTitle

/**
 * Asks for the name shown on the leaderboards. Every game uses this one dialog, and the name is
 * shared by all of them. [onSave] receives the cleaned name.
 */
@Composable
fun PlayerNameDialog(
    initial: String,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = BoxTheme.colors
    val type = BoxTheme.type
    var name by remember { mutableStateOf(initial) }
    val clean = GamePlayer.cleanName(name)
    val focus = remember { FocusRequester() }
    Dialog(onDismissRequest = onDismiss) {
        // The dialog's window composes after this function, so the field is focused from inside it,
        // once the field exists; focus is a convenience and never worth a crash.
        LaunchedEffect(Unit) {
            withFrameNanos { }
            runCatching { focus.requestFocus() }
        }
        Column(
            Modifier
                .fillMaxWidth()
                .clip(CardShape)
                .background(colors.card)
                .padding(20.dp),
        ) {
            Text(text = "YOUR NAME", style = cardDisplayTitle(), color = colors.text)
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Shown next to your times on the leaderboards of every game.",
                style = type.label,
                color = colors.textSoft,
            )
            Spacer(Modifier.height(16.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .clip(ButtonShape)
                    .background(colors.raised)
                    .border(1.dp, colors.divider, ButtonShape)
                    .padding(horizontal = 16.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (name.isEmpty()) Text(text = "Name", style = type.body, color = colors.text2)
                BasicTextField(
                    value = name,
                    onValueChange = { if (it.length <= GamePlayer.MAX_NAME_LENGTH + 4) name = it },
                    singleLine = true,
                    textStyle = type.body.copy(color = colors.text),
                    cursorBrush = SolidColor(colors.pink),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { if (clean.isNotEmpty()) onSave(clean) }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focus),
                )
            }
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CardButton(text = "Cancel", onClick = onDismiss, primary = false, modifier = Modifier.weight(1f))
                CardButton(
                    text = "Save",
                    onClick = { if (clean.isNotEmpty()) onSave(clean) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

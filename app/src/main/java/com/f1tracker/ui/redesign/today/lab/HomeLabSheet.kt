package com.f1tracker.ui.redesign.today.lab



import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.f1tracker.ui.design.BoxShapes
import com.f1tracker.ui.design.BoxTheme
import com.f1tracker.ui.design.components.PillChip
import com.f1tracker.ui.design.components.PillChipVariant

/**
 * The design lab's switcher: which data Home shows. Recorded states replay moments of the 2026
 * Abu Dhabi Grand Prix weekend; "2027 race cards" shows every round's race card.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun HomeLabSheet(onDismiss: () -> Unit) {
    val colors = BoxTheme.colors
    val type = BoxTheme.type
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val state by HomeLab.state
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = BoxShapes.sheet,
        containerColor = colors.card,
        contentColor = colors.text,
        tonalElevation = 0.dp,
        scrimColor = colors.ground.copy(alpha = 0.45f),
        dragHandle = {
            Box(
                Modifier
                    .padding(top = 12.dp)
                    .size(width = 40.dp, height = 4.dp)
                    .background(colors.text.copy(alpha = 0.2f), RoundedCornerShape(2.dp)),
            )
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(text = "Design lab", style = type.sectionTitle, color = colors.text)
            Text(text = "Moment", style = type.labelStrong, color = colors.text2)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                HomeLabState.entries.forEach { option ->
                    PillChip(
                        text = option.label,
                        variant = if (option == state) PillChipVariant.Selected else PillChipVariant.Tonal,
                        onClick = { HomeLab.select(newState = option) },
                    )
                }
            }
            Text(
                text = "Recorded moments replay the 2026 Abu Dhabi Grand Prix weekend.",
                style = type.caption,
                color = colors.text3,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

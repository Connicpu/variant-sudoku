package dev.connie.sudoku.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal enum class InputMode { Digit, Corner, Center, Color }

/**
 * Digit, corner, centre, colour, and the 1–9 / A–I switch share one row.
 * The widths are the row's own padding, so a narrow phone does not wrap the switch onto a second line.
 */
internal object EntryModeRowSpec {
    const val fontSizeSp = 12f
    const val horizontalPaddingDp = 6f
    const val verticalPaddingDp = 4f
    const val gapDp = 4f
    const val outerHorizontalPaddingDp = 4f

    val modeLabels = InputMode.entries.map { it.name }
    const val digitsLabel = "1–9"
    const val lettersLabel = "A–I"

    fun widthDp(labelWidthsDp: List<Float>): Float {
        var chips = 0f
        for (width in labelWidthsDp) chips += width + horizontalPaddingDp * 2
        return chips + gapDp * (labelWidthsDp.size - 1) + outerHorizontalPaddingDp * 2
    }
}

@Composable
internal fun EntryModeRow(
    mode: InputMode,
    letters: Boolean,
    enabled: Boolean,
    onMode: (InputMode) -> Unit,
    onToggleLetters: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = EntryModeRowSpec.outerHorizontalPaddingDp.dp)
            .padding(top = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(EntryModeRowSpec.gapDp.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (choice in InputMode.entries) {
            EntryChip(
                selected = mode == choice,
                label = choice.name,
                enabled = enabled,
                onClick = { onMode(choice) },
            )
        }
        EntryChip(
            selected = letters,
            label = if (letters) EntryModeRowSpec.lettersLabel else EntryModeRowSpec.digitsLabel,
            enabled = enabled,
            onClick = onToggleLetters,
        )
    }
}

@Composable
private fun EntryChip(
    selected: Boolean,
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(8.dp)
    Text(
        text = label,
        color = if (selected) Paper else GridInk,
        fontSize = EntryModeRowSpec.fontSizeSp.sp,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Visible,
        modifier = Modifier
            .alpha(if (enabled) 1f else 0.38f)
            .clip(shape)
            .border(1.dp, if (selected) Ink else GridInk.copy(alpha = 0.4f), shape)
            .background(if (selected) Ink else Color.Transparent)
            .selectable(
                selected = selected,
                enabled = enabled,
                role = Role.Checkbox,
                onClick = onClick,
            )
            .padding(
                horizontal = EntryModeRowSpec.horizontalPaddingDp.dp,
                vertical = EntryModeRowSpec.verticalPaddingDp.dp,
            ),
    )
}

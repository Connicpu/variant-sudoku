package dev.connie.sudoku.app

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import dev.connie.sudoku.rules.CageComboLine

@Composable
internal fun CageCalculatorDialog(
    sum: Int,
    cellCount: Int,
    lines: List<CageComboLine>,
    struck: Set<String>,
    onToggle: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = LocalAppPalette.current
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            color = if (palette.theme == AppTheme.SOLARIZED_LIGHT) palette.paper else palette.cardSurface,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Sum $sum", color = palette.ink, fontWeight = FontWeight.SemiBold, fontSize = 20.sp)
                        Text(
                            if (cellCount == 1) "1 cell" else "$cellCount cells",
                            color = palette.gridInk.copy(alpha = 0.75f),
                            fontSize = 14.sp,
                        )
                    }
                    TextButton(onClick = onDismiss) { Text("Close", color = palette.ink) }
                }
                if (lines.isEmpty()) {
                    Text(
                        "No combinations",
                        color = palette.gridInk,
                        modifier = Modifier.padding(vertical = 12.dp),
                    )
                } else {
                    Column(
                        modifier = Modifier
                            .heightIn(max = 360.dp)
                            .verticalScroll(rememberScrollState()),
                    ) {
                        for (line in lines) {
                            val strike = !line.ruledOut && line.key in struck
                            val label = line.digits.joinToString("  ")
                            Text(
                                text = label,
                                color = if (line.ruledOut) GridInk.copy(alpha = 0.35f) else GridInk,
                                fontSize = 18.sp,
                                maxLines = 1,
                                softWrap = false,
                                textDecoration = if (strike) TextDecoration.LineThrough else null,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 2.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .then(
                                        if (line.ruledOut) {
                                            Modifier
                                        } else {
                                            Modifier.clickable(role = Role.Checkbox, onClick = { onToggle(line.key) })
                                        },
                                    )
                                    .semantics {
                                        contentDescription = if (line.ruledOut) {
                                            "$label ruled out"
                                        } else if (strike) {
                                            "$label struck out"
                                        } else {
                                            label
                                        }
                                    }
                                    .padding(horizontal = 8.dp, vertical = 8.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

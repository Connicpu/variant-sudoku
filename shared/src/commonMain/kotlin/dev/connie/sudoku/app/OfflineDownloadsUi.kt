package dev.connie.sudoku.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** State of an in-flight month download, shown on the Offline Downloads screen. */
data class OfflineMonthDownloadProgress(
    val month: OfflineMonth,
    val done: Int,
    val total: Int,
)

/** Settings row that opens the Offline Downloads screen (Daily edition only). */
@Composable
internal fun OfflineDownloadsEntry(
    summary: String?,
    autoUpdate: Boolean,
    onAutoUpdate: (Boolean) -> Unit,
    onOpen: () -> Unit,
) {
    val palette = LocalAppPalette.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Offline Downloads", color = palette.gridInk, fontWeight = FontWeight.Medium)
        Text(
            "The current week and upcoming days are kept offline automatically. Download older months to play them offline too.",
            color = palette.gridInk.copy(alpha = 0.7f),
            fontSize = 12.sp,
        )
        OutlinedButton(onClick = onOpen) {
            Text(if (summary != null) "Manage offline months · $summary" else "Manage offline months", color = palette.ink)
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                "Keep the current week and upcoming days offline automatically",
                modifier = Modifier.weight(1f),
                color = palette.gridInk,
                fontSize = 13.sp,
            )
            Switch(checked = autoUpdate, onCheckedChange = onAutoUpdate)
        }
    }
}

@Composable
internal fun OfflineDownloadsScreen(
    overview: OfflineDownloadsOverview?,
    progress: OfflineMonthDownloadProgress?,
    message: String?,
    messageIsError: Boolean,
    onRefresh: () -> Unit,
    onDownloadMonth: (OfflineMonth) -> Unit,
    onClearMonth: (OfflineMonth) -> Unit,
    onClearOldMonths: () -> Unit,
    onBack: () -> Unit,
) {
    val palette = LocalAppPalette.current
    LaunchedEffect(Unit) { onRefresh() }
    var year by remember { mutableIntStateOf(overview?.today?.year ?: 0) }
    var selected by remember { mutableStateOf<OfflineMonth?>(null) }
    var confirmClearAll by remember { mutableStateOf(false) }
    var confirmClearMonth by remember { mutableStateOf<OfflineMonth?>(null) }

    val years = overview?.years.orEmpty()
    LaunchedEffect(years) {
        if (years.isNotEmpty() && year !in years) year = years.last()
    }

    Column(modifier = Modifier.fillMaxSize().background(palette.paper).systemSafePadding()) {
        PuzzleTopBar(title = "Offline Downloads", onBack = onBack)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (overview == null) {
                Text("Checking offline downloads…", color = palette.gridInk, fontSize = 13.sp)
                return@Column
            }
            val clearable = overview.clearableMonths
            Text(
                "Offline storage used: ${formatOfflineBytes(overview.totalBytes)}",
                color = palette.gridInk,
                fontWeight = FontWeight.Medium,
            )
            Text(
                when (clearable.size) {
                    0 -> "No old months to clear."
                    1 -> "1 old month can be cleared."
                    else -> "${clearable.size} old months can be cleared."
                },
                color = palette.mutedInk,
                fontSize = 13.sp,
            )
            Text(
                "The current week (the last 7 days) and upcoming days stay offline. Tap a month to download it; tap an older downloaded month to clear it. Clearing removes downloaded puzzles only — your solve progress, medals, and streaks stay.",
                color = palette.gridInk.copy(alpha = 0.7f),
                fontSize = 12.sp,
            )

            // Year selector
            val yearIndex = years.indexOf(year)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                TextButton(onClick = { year = years[yearIndex - 1]; selected = null }, enabled = yearIndex > 0) {
                    Text("‹", color = if (yearIndex > 0) palette.ink else palette.mutedInk.copy(alpha = 0.35f), fontSize = 22.sp)
                }
                Text(year.toString(), color = palette.gridInk, fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
                TextButton(
                    onClick = { year = years[yearIndex + 1]; selected = null },
                    enabled = yearIndex in 0 until years.size - 1,
                ) {
                    Text(
                        "›",
                        color = if (yearIndex in 0 until years.size - 1) palette.ink else palette.mutedInk.copy(alpha = 0.35f),
                        fontSize = 22.sp,
                    )
                }
            }

            val tiles = overview.monthsInYear(year)
            for (row in tiles.chunked(3)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (tile in row) {
                        MonthTile(
                            status = tile,
                            progress = progress?.takeIf { it.month == tile.month },
                            selected = selected == tile.month,
                            busy = progress != null,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                selected = tile.month
                                if (tile.canDownload && progress == null) onDownloadMonth(tile.month)
                            },
                        )
                    }
                }
            }

            selected?.let { month ->
                val status = overview.months.firstOrNull { it.month == month }
                MonthActions(
                    month = month,
                    status = status,
                    busy = progress != null,
                    onDownload = { onDownloadMonth(month) },
                    onClear = { confirmClearMonth = month },
                )
            }

            message?.let {
                Text(it, color = if (messageIsError) palette.errorText else palette.ink, fontSize = 13.sp)
            }

            Spacer(Modifier.height(4.dp))
            Button(
                onClick = { confirmClearAll = true },
                enabled = clearable.isNotEmpty() && progress == null,
            ) {
                Text("Clear old months")
            }
        }
    }

    if (confirmClearAll) {
        AlertDialog(
            onDismissRequest = { confirmClearAll = false },
            containerColor = palette.cardSurface,
            title = { Text("Clear old months?", color = palette.gridInk) },
            text = {
                Text(
                    "Downloaded puzzles from months outside the current week are deleted. Solve progress, medals, and streaks stay, and you can download any month again.",
                    color = palette.gridInk,
                )
            },
            confirmButton = {
                TextButton(onClick = { confirmClearAll = false; onClearOldMonths() }) { Text("Clear", color = palette.errorText) }
            },
            dismissButton = { TextButton(onClick = { confirmClearAll = false }) { Text("Cancel", color = palette.mutedInk) } },
        )
    }
    confirmClearMonth?.let { month ->
        AlertDialog(
            onDismissRequest = { confirmClearMonth = null },
            containerColor = palette.cardSurface,
            title = { Text("Clear ${month.longName()}?", color = palette.gridInk) },
            text = {
                Text(
                    "Downloaded puzzles from ${month.longName()} are deleted. Solve progress, medals, and streaks stay, and you can download the month again.",
                    color = palette.gridInk,
                )
            },
            confirmButton = {
                TextButton(onClick = { confirmClearMonth = null; onClearMonth(month) }) { Text("Clear", color = palette.errorText) }
            },
            dismissButton = { TextButton(onClick = { confirmClearMonth = null }) { Text("Cancel", color = palette.mutedInk) } },
        )
    }
}

@Composable
private fun MonthTile(
    status: OfflineMonthStatus,
    progress: OfflineMonthDownloadProgress?,
    selected: Boolean,
    busy: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val palette = LocalAppPalette.current
    val empty = status.state == OfflineMonthState.EMPTY
    val full = status.state == OfflineMonthState.FULL
    val shape = RoundedCornerShape(12.dp)
    val bg = when {
        empty -> palette.cardSurface.copy(alpha = 0.5f)
        full -> palette.gold.wash
        else -> palette.cardSurface
    }
    val border = when {
        selected -> palette.ink
        full -> palette.gold.accent
        else -> palette.cardBorder
    }
    val ink = if (empty) palette.mutedInk.copy(alpha = 0.6f) else palette.gridInk
    Column(
        modifier = modifier
            .clip(shape)
            .background(bg)
            .border(if (selected) 2.dp else 1.dp, border, shape)
            .clickable(enabled = !empty && (!busy || progress != null), onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(status.month.shortName(), color = ink, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
        val stateText = when {
            progress != null -> "${progress.done}/${progress.total}…"
            empty -> "—"
            full -> "✓ ${status.releasedDays}/${status.releasedDays}"
            else -> "${status.downloadedDays}/${status.releasedDays} days"
        }
        Text(
            stateText,
            color = if (full && progress == null) palette.gold.ink else ink,
            fontSize = 11.sp,
            textAlign = TextAlign.Center,
        )
        if (progress != null && progress.total > 0) {
            LinearProgressIndicator(
                progress = { (progress.done.toFloat() / progress.total).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth(),
                color = palette.ink,
                trackColor = palette.progressNeutralWash,
            )
        } else if (!empty) {
            Text(
                "${DailyMedal.GOLD.emoji} ${status.goldDays}/${status.releasedDays} · ✓ ${status.fullClearDays}",
                color = if (status.goldDays > 0) palette.gold.ink else palette.mutedInk,
                fontSize = 10.sp,
                textAlign = TextAlign.Center,
            )
            if (status.bytes > 0) {
                Text(formatOfflineBytes(status.bytes), color = palette.mutedInk, fontSize = 10.sp)
            }
        }
    }
}

@Composable
private fun MonthActions(
    month: OfflineMonth,
    status: OfflineMonthStatus?,
    busy: Boolean,
    onDownload: () -> Unit,
    onClear: () -> Unit,
) {
    val palette = LocalAppPalette.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, palette.cardBorder, RoundedCornerShape(12.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(month.longName(), color = palette.gridInk, fontWeight = FontWeight.Medium)
        if (status == null || status.state == OfflineMonthState.EMPTY) {
            Text("No released puzzles this month.", color = palette.mutedInk, fontSize = 12.sp)
            return@Column
        }
        Text(
            "${status.downloadedDays} of ${status.releasedDays} days downloaded · ${DailyMedal.GOLD.emoji} ${status.goldDays} Gold · ${status.fullClearDays} full clears",
            color = palette.gridInk,
            fontSize = 12.sp,
        )
        if (status.protectedMonth) {
            Text("Kept offline automatically (current week or upcoming days).", color = palette.mutedInk, fontSize = 12.sp)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (status.canDownload) {
                OutlinedButton(onClick = onDownload, enabled = !busy) { Text("Download month", color = palette.ink) }
            }
            if (status.clearable) {
                TextButton(onClick = onClear, enabled = !busy) { Text("Clear this month", color = palette.errorText) }
            }
        }
    }
}

package dev.connie.sudoku.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.connie.sudoku.progress.ProgressNote
import dev.connie.sudoku.progress.ProgressStatus
import dev.connie.sudoku.progress.formatElapsed

private val GoldInk = Color(0xFF8A5D00)
private val GoldAccent = Color(0xFFC98F14)
private val GoldWash = Color(0xFFFFF3CC)
private val SilverInk = Color(0xFF425260)
private val SilverAccent = Color(0xFF7B8E9F)
private val SilverWash = Color(0xFFEAF0F5)
private val BronzeInk = Color(0xFF7D4826)
private val BronzeAccent = Color(0xFFB36B3B)
private val BronzeWash = Color(0xFFF6E7DA)
private val CardSurface = Color(0xFFFFFDF8)
private val CardBorder = Color(0xFFE3DAC9)
private val MutedInk = Color(0xFF5A655F)
private val RuleChipWash = Color(0xFFEDE7DB)

private data class DailyTierPalette(val stripe: Color, val wash: Color, val ink: Color)
private data class MedalPalette(val wash: Color, val accent: Color, val ink: Color)

private fun tierPalette(difficulty: DailyDifficulty): DailyTierPalette = when (difficulty) {
    DailyDifficulty.Breezy -> DailyTierPalette(Color(0xFF1F6B4A), Color(0xFFE3F2EA), Color(0xFF1B5A40))
    DailyDifficulty.Moderate -> DailyTierPalette(Color(0xFF1A586B), Color(0xFFE1EFF4), Color(0xFF164A5B))
    DailyDifficulty.Tricky -> DailyTierPalette(Color(0xFF9A6610), Color(0xFFF9EED3), Color(0xFF734A08))
    DailyDifficulty.Chewy -> DailyTierPalette(Color(0xFF943A1F), Color(0xFFF8E5DC), Color(0xFF7A2D16))
}

private fun medalPalette(medal: DailyMedal): MedalPalette = when (medal) {
    DailyMedal.NONE -> MedalPalette(CardSurface, CardBorder, GridInk)
    DailyMedal.BRONZE -> MedalPalette(BronzeWash, BronzeAccent, BronzeInk)
    DailyMedal.SILVER -> MedalPalette(SilverWash, SilverAccent, SilverInk)
    DailyMedal.GOLD -> MedalPalette(GoldWash, GoldAccent, GoldInk)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DailyHomeScreen(
    library: PuzzleLibrary,
    manifest: DailyManifest?,
    loadedDays: Map<String, DailyDayIndex>,
    loadingDate: String?,
    refreshing: Boolean,
    progressNotes: Map<String, ProgressNote>,
    cachedIds: Set<String>,
    bodyHashes: Map<String, String>,
    onSelectDay: (String) -> Unit,
    onRefresh: (selectedDate: String?) -> Unit,
    newHint: String?,
    onShown: () -> Unit,
    onSettings: () -> Unit,
    onOpen: (id: String, onServer: Boolean) -> Unit,
) {
    LaunchedEffect(Unit) { onShown() }

    val summary = remember(manifest, loadedDays, progressNotes, cachedIds, bodyHashes) {
        val allEntries = loadedDays.values.flatMap { it.puzzles }
        val cachedBodies = allEntries.mapNotNull { e -> library.peekPuzzle(e.id)?.let { e.id to it } }.toMap()
        buildDailyCatalogSummaryFromManifest(
            manifest = manifest,
            loadedDays = loadedDays,
            progressNotes = progressNotes,
            cachedIds = cachedIds,
            bodyHashes = bodyHashes,
            cachedBodies = cachedBodies,
        )
    }

    var selectedIso by rememberSaveable { mutableStateOf("") }
    val selectedDay = remember(summary.days, selectedIso) {
        summary.days.firstOrNull { it.day.iso() == selectedIso } ?: summary.days.firstOrNull()
    }
    LaunchedEffect(selectedDay?.day?.iso()) {
        val iso = selectedDay?.day?.iso().orEmpty()
        if (iso.isNotEmpty()) {
            if (selectedIso.isEmpty()) selectedIso = iso
            onSelectDay(iso)
        }
    }

    var showTrophies by remember { mutableStateOf(false) }

    val safeInsets = WindowInsets.statusBars
        .union(WindowInsets.navigationBars)
        .union(WindowInsets.displayCutout)
        .union(WindowInsets.ime)

    PullToRefreshBox(
        isRefreshing = refreshing,
        onRefresh = { onRefresh(selectedDay?.day?.iso()) },
        modifier = Modifier
            .fillMaxSize()
            .background(Paper)
            .windowInsetsPadding(safeInsets),
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "header") {
                val unlockedCount = summary.trophies.count { it.unlocked }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Daily Sudoku",
                            fontSize = 21.sp,
                            fontWeight = FontWeight.Bold,
                            color = GridInk,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (newHint != null) {
                            Text(
                                text = newHint,
                                fontSize = 12.sp,
                                color = Ink,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = GoldWash,
                            modifier = Modifier
                                .border(1.dp, GoldAccent.copy(alpha = 0.45f), RoundedCornerShape(999.dp))
                                .clickable { showTrophies = true },
                        ) {
                            Text(
                                text = "\uD83C\uDFC6 $unlockedCount/${summary.trophies.size}",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = GoldInk,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            )
                        }
                        TextButton(
                            onClick = onSettings,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        ) {
                            Text("Settings", color = Ink, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                }
            }

            item(key = "streak-card") {
                StreakSummaryCard(
                    streaks = summary.streaks,
                    onOpenTrophies = { showTrophies = true },
                )
            }

            if (summary.days.isEmpty()) {
                item(key = "empty") {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = CardSurface,
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, CardBorder, RoundedCornerShape(14.dp)),
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = if (refreshing) "Loading daily puzzles..." else "No daily puzzles loaded yet.",
                                fontWeight = FontWeight.SemiBold,
                                color = GridInk,
                                fontSize = 16.sp,
                            )
                            Text(
                                text = "Pull down to refresh from the catalog.",
                                color = MutedInk,
                                fontSize = 13.sp,
                            )
                        }
                    }
                }
            } else {
                item(key = "date-pills") {
                    DateSelectorRow(
                        days = summary.days,
                        selectedIso = selectedDay?.day?.iso().orEmpty(),
                        onSelect = {
                            selectedIso = it.iso()
                            onSelectDay(it.iso())
                        },
                    )
                }

                if (selectedDay != null) {
                    item(key = "day-progress-${selectedDay.day.iso()}") {
                        DayProgressCard(group = selectedDay)
                    }

                    if (!selectedDay.loaded) {
                        item(key = "loading-${selectedDay.day.iso()}") {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = CardSurface,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(1.dp, CardBorder, RoundedCornerShape(14.dp)),
                            ) {
                                Text(
                                    text = if (loadingDate == selectedDay.day.iso() || refreshing) {
                                        "Loading puzzles for ${selectedDay.day.formatShort()}..."
                                    } else {
                                        "Offline — pull down to load ${selectedDay.day.formatShort()}."
                                    },
                                    color = MutedInk,
                                    fontSize = 14.sp,
                                    modifier = Modifier.padding(16.dp),
                                )
                            }
                        }
                    } else {
                        items(
                            items = selectedDay.puzzles,
                            key = { it.entry.id },
                        ) { item ->
                            DailyPuzzleCard(
                                item = item,
                                onClick = { onOpen(item.entry.id, true) },
                            )
                        }
                    }
                }
            }
        }
    }

    if (showTrophies) {
        TrophyShelfDialog(
            trophies = summary.trophies,
            streaks = summary.streaks,
            onDismiss = { showTrophies = false },
        )
    }
}

@Composable
private fun StreakSummaryCard(
    streaks: DailyStreakSummary,
    onOpenTrophies: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = CardSurface,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, CardBorder, RoundedCornerShape(16.dp))
            .clickable { onOpenTrophies() },
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                StatTile(
                    label = "Current Streak",
                    value = "${streaks.currentStreak}d",
                    highlight = streaks.currentStreak > 0,
                    modifier = Modifier.weight(1f),
                )
                StatTile(
                    label = "Best Streak",
                    value = "${streaks.bestStreak}d",
                    highlight = false,
                    modifier = Modifier.weight(1f),
                )
                StatTile(
                    label = "Gold Days",
                    value = "${streaks.goldDays}",
                    highlight = streaks.goldDays > 0,
                    modifier = Modifier.weight(1f),
                )
            }
            val latest = streaks.latestDay
            val prompt = when {
                latest == null -> "Pull down to fetch today's puzzles."
                streaks.latestDayMedal == DailyMedal.GOLD ->
                    "${DailyMedal.GOLD.emoji} Gold Trophy earned for ${latest.formatShort()} (${streaks.latestDaySolved} solved). Tap for Trophy Shelf."
                streaks.latestDayMedal == DailyMedal.SILVER ->
                    "${DailyMedal.SILVER.emoji} Silver earned for ${latest.formatShort()} · Solve a Tricky+ puzzle for Gold."
                streaks.latestDayMedal == DailyMedal.BRONZE ->
                    "${DailyMedal.BRONZE.emoji} Bronze earned for ${latest.formatShort()} · Solve a Moderate+ puzzle for Silver."
                streaks.latestDaySolved == 0 -> {
                    if (streaks.currentStreak > 0) {
                        "Solve 1 puzzle from ${latest.formatShort()} to extend your ${streaks.currentStreak}-day streak (3 for Bronze)."
                    } else {
                        "Solve 1 puzzle from ${latest.formatShort()} to start a streak (3 for Bronze)."
                    }
                }
                else -> {
                    val remaining = (DAILY_MEDAL_TARGET - streaks.latestDaySolved).coerceAtLeast(1)
                    "Streak active · Solve $remaining more from ${latest.formatShort()} for Bronze."
                }
            }
            val promptColor = when (streaks.latestDayMedal) {
                DailyMedal.GOLD -> GoldInk
                DailyMedal.SILVER -> SilverInk
                DailyMedal.BRONZE -> BronzeInk
                DailyMedal.NONE -> MutedInk
            }
            Text(
                text = prompt,
                fontSize = 12.sp,
                color = promptColor,
                fontWeight = if (streaks.latestDayMedal.earned) FontWeight.Medium else FontWeight.Normal,
            )
        }
    }
}

@Composable
private fun StatTile(
    label: String,
    value: String,
    highlight: Boolean,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (highlight) GoldWash else Color(0xFFF3EDE1))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = value,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            color = if (highlight) GoldInk else GridInk,
        )
        Text(
            text = label,
            fontSize = 11.sp,
            color = MutedInk,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun DateSelectorRow(
    days: List<DailyReleaseGroup>,
    selectedIso: String,
    onSelect: (ReleaseDay) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        for (group in days) {
            val selected = group.day.iso() == selectedIso
            val mp = medalPalette(group.medal)
            val bg = if (selected) Ink else mp.wash
            val border = if (selected) Ink else if (group.medalEarned) mp.accent.copy(alpha = 0.65f) else CardBorder
            val titleColor = if (selected) Color.White else if (group.medalEarned) mp.ink else GridInk
            val subColor = if (selected) Color.White.copy(alpha = 0.88f) else if (group.medalEarned) mp.ink else MutedInk
            Column(
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(bg)
                    .border(1.dp, border, RoundedCornerShape(12.dp))
                    .clickable { onSelect(group.day) }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = group.day.formatShort(),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = titleColor,
                )
                val badge = when {
                    group.fullClear && group.medalEarned -> "${group.medal.emoji} All"
                    group.medalEarned -> "${group.medal.emoji} ${group.solvedCount}"
                    else -> "${group.solvedCount}/$DAILY_MEDAL_TARGET"
                }
                Text(
                    text = badge,
                    fontSize = 11.sp,
                    fontWeight = if (group.medalEarned) FontWeight.SemiBold else FontWeight.Normal,
                    color = subColor,
                )
            }
        }
    }
}

@Composable
private fun DayProgressCard(group: DailyReleaseGroup) {
    val mp = medalPalette(group.medal)
    val progress = (group.solvedCount.toFloat() / DAILY_MEDAL_TARGET.toFloat()).coerceIn(0f, 1f)
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = mp.wash,
        modifier = Modifier
            .fillMaxWidth()
            .border(
                1.dp,
                if (group.medalEarned) mp.accent.copy(alpha = 0.55f) else CardBorder,
                RoundedCornerShape(14.dp),
            ),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = group.day.formatLong(),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = GridInk,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (group.medalEarned) {
                        SmallPill(
                            text = "${group.medal.emoji} ${group.medal.label} · ${group.solvedCount} solved",
                            bg = Color.White.copy(alpha = 0.8f),
                            fg = mp.ink,
                        )
                    } else {
                        SmallPill(
                            text = "${group.solvedCount} / $DAILY_MEDAL_TARGET for Bronze",
                            bg = RuleChipWash,
                            fg = GridInk,
                        )
                    }
                    if (group.fullClear) {
                        SmallPill(
                            text = "Full Clear",
                            bg = Color(0xFFE3F2EA),
                            fg = Ink,
                        )
                    }
                }
            }
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(999.dp)),
                color = if (group.medalEarned) mp.accent else Ink,
                trackColor = if (group.medalEarned) mp.accent.copy(alpha = 0.22f) else Color(0xFFE5DDD0),
            )
            Text(
                text = "${group.nextMedalHint()} · ${group.totalCount} puzzles (easiest to chewiest)",
                fontSize = 12.sp,
                color = if (group.medalEarned) mp.ink else MutedInk,
                fontWeight = if (group.medal == DailyMedal.GOLD) FontWeight.Medium else FontWeight.Normal,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DailyPuzzleCard(
    item: DailyPuzzleItem,
    onClick: () -> Unit,
) {
    val palette = tierPalette(item.difficulty)
    val bg = if (item.solved) Color(0xFFF3FAF6) else CardSurface
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = bg,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, if (item.solved) Ink.copy(alpha = 0.35f) else CardBorder, RoundedCornerShape(14.dp))
            .clickable { onClick() },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .height(48.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(palette.stripe),
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = item.entry.title,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = GridInk,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    SmallPill(
                        text = item.difficulty.label,
                        bg = palette.wash,
                        fg = palette.ink,
                    )
                    for (chip in item.ruleChips) {
                        SmallPill(
                            text = chip,
                            bg = RuleChipWash,
                            fg = MutedInk,
                        )
                    }
                }
            }
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                when (item.progress.status) {
                    ProgressStatus.Completed -> {
                        Text(
                            text = "\u2713 Solved",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Ink,
                        )
                        if (item.progress.elapsedMillis > 0L) {
                            Text(
                                text = formatElapsed(item.progress.elapsedMillis),
                                fontSize = 12.sp,
                                color = MutedInk,
                            )
                        }
                    }
                    ProgressStatus.InProgress -> {
                        Text(
                            text = "Resume",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = GoldInk,
                        )
                        if (item.progress.elapsedMillis > 0L) {
                            Text(
                                text = formatElapsed(item.progress.elapsedMillis),
                                fontSize = 12.sp,
                                color = MutedInk,
                            )
                        }
                    }
                    ProgressStatus.NotStarted -> {
                        Text(
                            text = "Play",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Ink,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SmallPill(text: String, bg: Color, fg: Color) {
    Text(
        text = text,
        fontSize = 11.sp,
        fontWeight = FontWeight.Medium,
        color = fg,
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(bg)
            .padding(horizontal = 8.dp, vertical = 3.dp),
    )
}

@Composable
private fun TrophyShelfDialog(
    trophies: List<Trophy>,
    streaks: DailyStreakSummary,
    onDismiss: () -> Unit,
) {
    val unlocked = trophies.count { it.unlocked }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Paper,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "\uD83C\uDFC6 Trophy Shelf ($unlocked/${trophies.size})",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = GridInk,
                )
                Text(
                    text = "${DailyMedal.GOLD.emoji} ${streaks.goldDays} · ${DailyMedal.SILVER.emoji} ${streaks.silverDays} · ${DailyMedal.BRONZE.emoji} ${streaks.bronzeDays} · ${streaks.totalSolved} solved",
                    fontSize = 12.sp,
                    color = MutedInk,
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                for (trophy in trophies) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (trophy.unlocked) GoldWash else CardSurface,
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(
                                1.dp,
                                if (trophy.unlocked) GoldAccent.copy(alpha = 0.6f) else CardBorder,
                                RoundedCornerShape(12.dp),
                            ),
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = (if (trophy.unlocked) "\uD83C\uDFC6 " else "\uD83D\uDD12 ") + trophy.title,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (trophy.unlocked) GoldInk else GridInk,
                                )
                                Text(
                                    text = "${trophy.current}/${trophy.target}",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (trophy.unlocked) GoldInk else MutedInk,
                                )
                            }
                            Text(
                                text = trophy.description,
                                fontSize = 12.sp,
                                color = MutedInk,
                            )
                            LinearProgressIndicator(
                                progress = { trophy.progressFraction },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(5.dp)
                                    .clip(RoundedCornerShape(999.dp)),
                                color = if (trophy.unlocked) GoldAccent else Ink,
                                trackColor = Color(0xFFE5DDD0),
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = Ink, fontWeight = FontWeight.SemiBold)
            }
        },
    )
}

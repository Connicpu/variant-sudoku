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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.connie.sudoku.progress.ProgressNote
import dev.connie.sudoku.progress.ProgressStatus
import dev.connie.sudoku.progress.formatElapsed

private val GoldInk: Color @Composable get() = LocalAppPalette.current.gold.ink
private val GoldAccent: Color @Composable get() = LocalAppPalette.current.gold.accent
private val GoldWash: Color @Composable get() = LocalAppPalette.current.gold.wash
private val SilverInk: Color @Composable get() = LocalAppPalette.current.silver.ink
private val SilverAccent: Color @Composable get() = LocalAppPalette.current.silver.accent
private val SilverWash: Color @Composable get() = LocalAppPalette.current.silver.wash
private val BronzeInk: Color @Composable get() = LocalAppPalette.current.bronze.ink
private val BronzeAccent: Color @Composable get() = LocalAppPalette.current.bronze.accent
private val BronzeWash: Color @Composable get() = LocalAppPalette.current.bronze.wash
private val CardSurface: Color @Composable get() = LocalAppPalette.current.cardSurface
private val CardBorder: Color @Composable get() = LocalAppPalette.current.cardBorder
private val MutedInk: Color @Composable get() = LocalAppPalette.current.mutedInk
private val RuleChipWash: Color @Composable get() = LocalAppPalette.current.ruleChipWash
private val DailyPaper: Color @Composable get() = LocalAppPalette.current.paper
private val DailyInk: Color @Composable get() = LocalAppPalette.current.ink
private val DailyOnInk: Color @Composable get() = LocalAppPalette.current.onInk
private val DailyGridInk: Color @Composable get() = LocalAppPalette.current.gridInk
private val SoftWash: Color @Composable get() = LocalAppPalette.current.softWash
private val ProgressTrack: Color @Composable get() = LocalAppPalette.current.progressTrack
private val DailySolvedWash: Color @Composable get() = LocalAppPalette.current.solvedWash

private data class DailyTierPalette(val stripe: Color, val wash: Color, val ink: Color)
private data class MedalPalette(val wash: Color, val accent: Color, val ink: Color)

@Composable
private fun tierPalette(difficulty: DailyDifficulty): DailyTierPalette {
    val p = LocalAppPalette.current
    val t = when (difficulty) {
        DailyDifficulty.Breezy -> p.breezy
        DailyDifficulty.Moderate -> p.moderate
        DailyDifficulty.Tricky -> p.tricky
        DailyDifficulty.Chewy -> p.chewy
    }
    return DailyTierPalette(t.stripe, t.wash, t.ink)
}

@Composable
private fun medalPalette(medal: DailyMedal): MedalPalette = when (medal) {
    DailyMedal.NONE -> MedalPalette(CardSurface, CardBorder, DailyGridInk)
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
    onShareDay: (DailyReleaseGroup) -> Unit = {},
) {
    LaunchedEffect(Unit) { onShown() }

    var localToday by remember { mutableStateOf(currentLocalDate()) }
    ObserveForeground(
        key = Unit,
        onStop = {},
        onStart = { localToday = currentLocalDate() },
    )

    val summary = remember(manifest, loadedDays, progressNotes, cachedIds, bodyHashes, localToday) {
        val allEntries = loadedDays.values.flatMap { it.puzzles }
        val cachedBodies = allEntries.mapNotNull { e -> library.peekPuzzle(e.id)?.let { e.id to it } }.toMap()
        buildDailyCatalogSummaryFromManifest(
            manifest = manifest,
            loadedDays = loadedDays,
            progressNotes = progressNotes,
            cachedIds = cachedIds,
            bodyHashes = bodyHashes,
            cachedBodies = cachedBodies,
            maxDate = localToday,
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
    var showArchive by remember { mutableStateOf(false) }

    val safeInsets = WindowInsets.statusBars
        .union(WindowInsets.navigationBars)
        .union(WindowInsets.displayCutout)
        .union(WindowInsets.ime)

    PullToRefreshBox(
        isRefreshing = refreshing,
        onRefresh = { onRefresh(selectedDay?.day?.iso()) },
        modifier = Modifier
            .fillMaxSize()
            .background(DailyPaper)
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
                            color = DailyGridInk,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (newHint != null) {
                            Text(
                                text = newHint,
                                fontSize = 12.sp,
                                color = DailyInk,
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
                            Text("Settings", color = DailyInk, fontSize = 13.sp, fontWeight = FontWeight.Medium)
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
                                color = DailyGridInk,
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
                        onOpenArchive = { showArchive = true },
                    )
                }

                if (selectedDay != null) {
                    item(key = "day-progress-${selectedDay.day.iso()}") {
                        DayProgressCard(group = selectedDay, onShare = { onShareDay(selectedDay) })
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

    if (showArchive && summary.days.isNotEmpty()) {
        DailyArchiveCalendarDialog(
            days = summary.days,
            selectedDay = selectedDay?.day,
            onSelect = { day ->
                selectedIso = day.iso()
                onSelectDay(day.iso())
                showArchive = false
            },
            onDismiss = { showArchive = false },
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
            .background(if (highlight) GoldWash else SoftWash)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = value,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            color = if (highlight) GoldInk else DailyGridInk,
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
    onOpenArchive: () -> Unit,
) {
    val strip = remember(days, selectedIso) { buildDailyStripState(days, selectedIso) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        strip.pinnedOlderDay?.let { older ->
            DateStripPill(
                group = older,
                selected = true,
                onClick = { onSelect(older.day) },
            )
            Box(
                modifier = Modifier
                    .width(1.dp)
                    .height(28.dp)
                    .background(CardBorder),
            )
        }
        for (group in strip.recentDays) {
            DateStripPill(
                group = group,
                selected = group.day.iso() == selectedIso,
                onClick = { onSelect(group.day) },
            )
        }
        Column(
            modifier = Modifier
                .clip(RoundedCornerShape(12.dp))
                .background(CardSurface)
                .border(1.dp, DailyInk.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                .clickable { onOpenArchive() }
                .padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = "\uD83D\uDCC5",
                fontSize = 13.sp,
            )
            Text(
                text = "Archive",
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = DailyInk,
            )
        }
    }
}

@Composable
private fun DateStripPill(
    group: DailyReleaseGroup,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val mp = medalPalette(group.medal)
    val bg = if (selected) DailyInk else mp.wash
    val border = if (selected) DailyInk else if (group.medalEarned) mp.accent.copy(alpha = 0.65f) else CardBorder
    val titleColor = if (selected) DailyOnInk else if (group.medalEarned) mp.ink else DailyGridInk
    val subColor = if (selected) DailyOnInk.copy(alpha = 0.88f) else if (group.medalEarned) mp.ink else MutedInk
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(bg)
            .border(1.dp, border, RoundedCornerShape(12.dp))
            .clickable { onClick() }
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

@Composable
private fun DayProgressCard(group: DailyReleaseGroup, onShare: () -> Unit = {}) {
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
                    color = DailyGridInk,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (group.medalEarned) {
                        SmallPill(
                            text = "${group.medal.emoji} ${group.medal.label} · ${group.solvedCount} solved",
                            bg = if (LocalAppPalette.current.theme == AppTheme.SOLARIZED_LIGHT) Color.White.copy(alpha = 0.8f) else CardSurface.copy(alpha = 0.85f),
                            fg = mp.ink,
                        )
                    } else {
                        SmallPill(
                            text = "${group.solvedCount} / $DAILY_MEDAL_TARGET for ${group.targetMedal.label}",
                            bg = RuleChipWash,
                            fg = DailyGridInk,
                        )
                    }
                    if (group.fullClear) {
                        SmallPill(
                            text = "Full Clear",
                            bg = DailySolvedWash,
                            fg = DailyInk,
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
                color = if (group.medalEarned) mp.accent else DailyInk,
                trackColor = if (group.medalEarned) mp.accent.copy(alpha = 0.22f) else ProgressTrack,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "${group.nextMedalHint()} · ${group.totalCount} puzzles (easiest to chewiest)",
                    fontSize = 12.sp,
                    color = if (group.medalEarned) mp.ink else MutedInk,
                    fontWeight = if (group.medal == DailyMedal.GOLD) FontWeight.Medium else FontWeight.Normal,
                    modifier = Modifier.weight(1f),
                )
                if (group.solvedCount >= 1) {
                    Text(
                        text = "Share",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = DailyInk,
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(
                                if (LocalAppPalette.current.theme == AppTheme.SOLARIZED_LIGHT) {
                                    Color.White.copy(alpha = 0.8f)
                                } else {
                                    CardSurface.copy(alpha = 0.85f)
                                },
                            )
                            .border(1.dp, DailyInk.copy(alpha = 0.35f), RoundedCornerShape(999.dp))
                            .clickable(onClick = onShare)
                            .padding(horizontal = 12.dp, vertical = 5.dp),
                    )
                }
            }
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
    val bg = if (item.solved) LocalAppPalette.current.solvedCard else CardSurface
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = bg,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, if (item.solved) DailyInk.copy(alpha = 0.35f) else CardBorder, RoundedCornerShape(14.dp))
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
                    color = DailyGridInk,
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
                            color = DailyInk,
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
                            color = DailyInk,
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
                    color = DailyGridInk,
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
                                    color = if (trophy.unlocked) GoldInk else DailyGridInk,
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
                                color = if (trophy.unlocked) GoldAccent else DailyInk,
                                trackColor = ProgressTrack,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = DailyInk, fontWeight = FontWeight.SemiBold)
            }
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DailyArchiveCalendarDialog(
    days: List<DailyReleaseGroup>,
    selectedDay: ReleaseDay?,
    onSelect: (ReleaseDay) -> Unit,
    onDismiss: () -> Unit,
) {
    val bounds = remember(days) { calendarMonthBounds(days) } ?: return
    val daysByDate = remember(days) { days.associateBy { it.day } }
    var displayedMonth by remember(selectedDay, bounds) {
        val initial = (selectedDay ?: days.first().day).toCalendarMonth()
        mutableStateOf(bounds.clamp(initial))
    }
    val cells = remember(displayedMonth, daysByDate) {
        buildMonthCalendarCells(displayedMonth, daysByDate)
    }
    val weeks = remember(cells) { cells.chunked(7) }
    val canPrev = bounds.canGoPrevious(displayedMonth)
    val canNext = bounds.canGoNext(displayedMonth)

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CardSurface,
        shape = RoundedCornerShape(18.dp),
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                TextButton(
                    onClick = { if (canPrev) displayedMonth = displayedMonth.previous() },
                    enabled = canPrev,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = "\u2039",
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (canPrev) DailyInk else MutedInk.copy(alpha = 0.35f),
                    )
                }
                Text(
                    text = displayedMonth.formatLabel(),
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = DailyGridInk,
                )
                TextButton(
                    onClick = { if (canNext) displayedMonth = displayedMonth.next() },
                    enabled = canNext,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = "\u203A",
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (canNext) DailyInk else MutedInk.copy(alpha = 0.35f),
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    for (label in listOf("S", "M", "T", "W", "T", "F", "S")) {
                        Text(
                            text = label,
                            modifier = Modifier.weight(1f),
                            textAlign = TextAlign.Center,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MutedInk,
                        )
                    }
                }
                for (week in weeks) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        for (cell in week) {
                            val date = cell.day
                            val group = cell.group
                            if (date == null) {
                                Box(modifier = Modifier.weight(1f).height(44.dp))
                            } else if (group == null) {
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(44.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = "${date.day}",
                                        fontSize = 12.sp,
                                        color = MutedInk.copy(alpha = 0.35f),
                                    )
                                }
                            } else {
                                val isSelected = date == selectedDay
                                val mp = medalPalette(group.medal)
                                val hasPartial = !group.medalEarned && group.solvedCount > 0
                                val bg = when {
                                    group.medalEarned -> mp.wash
                                    hasPartial -> SoftWash
                                    else -> CardSurface
                                }
                                val borderColor = when {
                                    isSelected -> DailyInk
                                    group.medalEarned -> mp.accent.copy(alpha = 0.7f)
                                    hasPartial -> DailyInk.copy(alpha = 0.35f)
                                    else -> CardBorder
                                }
                                val borderWidth = if (isSelected) 2.dp else 1.dp
                                val dayColor = when {
                                    group.medalEarned -> mp.ink
                                    else -> DailyGridInk
                                }
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(44.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(bg)
                                        .border(borderWidth, borderColor, RoundedCornerShape(10.dp))
                                        .clickable { onSelect(date) }
                                        .padding(vertical = 3.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center,
                                ) {
                                    Text(
                                        text = "${date.day}",
                                        fontSize = 12.sp,
                                        fontWeight = if (isSelected || group.medalEarned) FontWeight.Bold else FontWeight.Medium,
                                        color = dayColor,
                                        lineHeight = 14.sp,
                                    )
                                    when {
                                        group.medalEarned -> {
                                            Text(
                                                text = group.medal.emoji,
                                                fontSize = 10.sp,
                                                lineHeight = 12.sp,
                                            )
                                        }
                                        hasPartial -> {
                                            Text(
                                                text = "${group.solvedCount}/$DAILY_MEDAL_TARGET",
                                                fontSize = 9.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = DailyInk,
                                                lineHeight = 11.sp,
                                            )
                                        }
                                        else -> {
                                            Box(modifier = Modifier.height(11.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                FlowRow(
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    CalendarLegendItem(dotColor = GoldAccent, label = "Gold")
                    CalendarLegendItem(dotColor = SilverAccent, label = "Silver")
                    CalendarLegendItem(dotColor = BronzeAccent, label = "Bronze")
                    CalendarLegendItem(dotColor = DailyInk, label = "In progress")
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = DailyInk, fontWeight = FontWeight.SemiBold)
            }
        },
    )
}

@Composable
private fun CalendarLegendItem(dotColor: Color, label: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(dotColor),
        )
        Text(
            text = label,
            fontSize = 11.sp,
            color = MutedInk,
        )
    }
}

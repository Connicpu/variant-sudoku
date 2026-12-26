package dev.connie.sudoku.app

import dev.connie.sudoku.catalog.CatalogEntry
import dev.connie.sudoku.model.Puzzle
import dev.connie.sudoku.progress.ProgressGlance
import dev.connie.sudoku.progress.ProgressNote
import dev.connie.sudoku.progress.ProgressStatus
import dev.connie.sudoku.progress.shownProgress

/** Number of solved puzzles from a single release day required to earn a daily medal. */
const val DAILY_MEDAL_TARGET = 3

/**
 * Pure multiplatform civil date (Gregorian calendar) for grouping daily puzzle releases
 * without JVM-only date APIs.
 */
data class ReleaseDay(val year: Int, val month: Int, val day: Int) : Comparable<ReleaseDay> {
    override fun compareTo(other: ReleaseDay): Int {
        if (year != other.year) return year.compareTo(other.year)
        if (month != other.month) return month.compareTo(other.month)
        return day.compareTo(other.day)
    }

    /** Days since 1970-01-01 (Howard Hinnant's civil-to-days algorithm). */
    fun toEpochDay(): Long {
        val y = year.toLong() - if (month <= 2) 1L else 0L
        val era = (if (y >= 0) y else y - 399L) / 400L
        val yoe = y - era * 400L
        val m = month.toLong()
        val doy = (153L * (m + if (m > 2) -3L else 9L) + 2L) / 5L + day.toLong() - 1L
        val doe = yoe * 365L + yoe / 4L - yoe / 100L + doy
        return era * 146097L + doe - 719468L
    }

    fun iso(): String = "${year.toString().padStart(4, '0')}-${month.toString().padStart(2, '0')}-${day.toString().padStart(2, '0')}"

    fun formatShort(): String = "${MONTH_NAMES[month - 1]} $day"

    fun formatLong(): String = "${MONTH_NAMES[month - 1]} $day, $year"

    companion object {
        private val MONTH_NAMES = listOf(
            "Jan", "Feb", "Mar", "Apr", "May", "Jun",
            "Jul", "Aug", "Sep", "Oct", "Nov", "Dec",
        )
        private val DSN_DATE = Regex("""^dsn-(\d{4})(\d{2})(\d{2})(?:-|$)""")
        private val ISO_DATE = Regex("""^(\d{4})-(\d{2})-(\d{2})""")

        /** Parses release date from `dsn-YYYYMMDD-...`, falling back to `updatedAt` (`YYYY-MM-DD...`). */
        fun parse(id: String, updatedAt: String): ReleaseDay? {
            DSN_DATE.find(id)?.let { m ->
                of(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt())?.let { return it }
            }
            ISO_DATE.find(updatedAt.trim())?.let { m ->
                of(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt())?.let { return it }
            }
            return null
        }

        fun of(year: Int, month: Int, day: Int): ReleaseDay? {
            if (year !in 1970..9999 || month !in 1..12) return null
            val maxDay = daysInMonth(year, month)
            if (day !in 1..maxDay) return null
            return ReleaseDay(year, month, day)
        }

        private fun daysInMonth(year: Int, month: Int): Int = when (month) {
            1, 3, 5, 7, 8, 10, 12 -> 31
            4, 6, 9, 11 -> 30
            2 -> if ((year % 4 == 0 && year % 100 != 0) || year % 400 == 0) 29 else 28
            else -> 0
        }
    }
}

/**
 * Trace-informed actual difficulty tiers for designed puzzles.
 * Ordered from breeziest (tier 1) to chewiest (tier 4).
 */
enum class DailyDifficulty(val tier: Int, val label: String) {
    Breezy(1, "Breezy"),
    Moderate(2, "Moderate"),
    Tricky(3, "Tricky"),
    Chewy(4, "Chewy"),
}

/**
 * Three-tier daily medal earned on a release day:
 * - [NONE]: fewer than 3 puzzles solved for that day
 * - [BRONZE]: 3+ puzzles solved (any difficulty)
 * - [SILVER]: 3+ puzzles solved AND at least 1 solved puzzle is Moderate or harder
 * - [GOLD]: 3+ puzzles solved AND at least 1 solved puzzle is Tricky or harder
 */
enum class DailyMedal(val label: String, val emoji: String) {
    NONE("None", ""),
    BRONZE("Bronze", "\uD83E\uDD49"),
    SILVER("Silver", "\uD83E\uDD48"),
    GOLD("Gold", "\uD83E\uDD47");

    val earned: Boolean get() = this != NONE
}

fun dailyMedalFor(solvedDifficulties: List<DailyDifficulty>): DailyMedal {
    if (solvedDifficulties.size < DAILY_MEDAL_TARGET) return DailyMedal.NONE
    return when {
        solvedDifficulties.any { it.tier >= DailyDifficulty.Tricky.tier } -> DailyMedal.GOLD
        solvedDifficulties.any { it.tier >= DailyDifficulty.Moderate.tier } -> DailyMedal.SILVER
        else -> DailyMedal.BRONZE
    }
}

/** Canonical designed recipe families tracked for difficulty scoring and Variety Solver trophy. */
const val RECIPE_KNIGHT_LONG_THERMO = "knight-long-thermo"
const val RECIPE_KNIGHT_ARROW = "knight-arrow"
const val RECIPE_FOG_THERMO = "fog-thermo"
const val RECIPE_THERMO = "thermo"
const val RECIPE_OTHER = "other"

val VARIETY_RECIPES: Set<String> = setOf(
    RECIPE_KNIGHT_LONG_THERMO,
    RECIPE_KNIGHT_ARROW,
    RECIPE_FOG_THERMO,
    RECIPE_THERMO,
)

/** True only for our own designed/generated catalog entries (zero imported/third-party puzzles). */
fun isDesignedCatalogEntry(entry: CatalogEntry): Boolean {
    if (!entry.source.equals("generated", ignoreCase = true)) return false
    return entry.id.startsWith("dsn-") || entry.tags.any { it.equals("designed", ignoreCase = true) }
}

fun filterDesignedCatalog(entries: List<CatalogEntry>): List<CatalogEntry> =
    entries.filter(::isDesignedCatalogEntry)

/** Infers the designed recipe family from puzzle id (preferred) or tags. */
fun designedRecipeKey(entry: CatalogEntry): String {
    val id = entry.id.lowercase()
    return when {
        "-knight-long-thermo-" in id -> RECIPE_KNIGHT_LONG_THERMO
        "-knight-arrow-" in id -> RECIPE_KNIGHT_ARROW
        "-fog-thermo-" in id -> RECIPE_FOG_THERMO
        "-thermo-" in id -> RECIPE_THERMO
        else -> {
            val tags = entry.tags.map { it.lowercase() }.toSet()
            val hasKnight = "knight-move" in tags || "anti-knight" in tags
            val hasFog = "fog" in tags || "fog-of-war" in tags
            val hasArrow = "arrow" in tags || "arrows" in tags
            val hasThermo = "thermo" in tags || "thermometer" in tags
            when {
                hasFog && hasThermo -> RECIPE_FOG_THERMO
                hasKnight && hasArrow -> RECIPE_KNIGHT_ARROW
                hasKnight && hasThermo -> RECIPE_KNIGHT_LONG_THERMO
                hasThermo -> RECIPE_THERMO
                else -> RECIPE_OTHER
            }
        }
    }
}

/**
 * Trace-informed actual difficulty tier:
 * - `knight-long-thermo` -> Breezy (~6-10 min)
 * - `knight-arrow`       -> Moderate (~10-18 min)
 * - `fog-thermo`         -> Tricky (exploratory fog)
 * - `thermo`             -> Chewy (~15-34 min)
 * - fallback             -> Moderate
 */
fun actualDifficulty(entry: CatalogEntry): DailyDifficulty = when (designedRecipeKey(entry)) {
    RECIPE_KNIGHT_LONG_THERMO -> DailyDifficulty.Breezy
    RECIPE_KNIGHT_ARROW -> DailyDifficulty.Moderate
    RECIPE_FOG_THERMO -> DailyDifficulty.Tricky
    RECIPE_THERMO -> DailyDifficulty.Chewy
    else -> DailyDifficulty.Moderate
}

/** Compact rule chips for a designed puzzle row. */
fun designedRuleChips(entry: CatalogEntry): List<String> {
    val recipe = designedRecipeKey(entry)
    val tags = entry.tags.map { it.lowercase() }.toSet()
    val chips = mutableListOf<String>()
    if (recipe == RECIPE_KNIGHT_LONG_THERMO || recipe == RECIPE_KNIGHT_ARROW || "knight-move" in tags || "anti-knight" in tags) {
        chips += "Anti-Knight"
    }
    if (recipe == RECIPE_KNIGHT_LONG_THERMO || recipe == RECIPE_FOG_THERMO || recipe == RECIPE_THERMO || "thermo" in tags || "thermometer" in tags) {
        chips += "Thermo"
    }
    if (recipe == RECIPE_KNIGHT_ARROW || "arrow" in tags || "arrows" in tags) {
        chips += "Arrow"
    }
    if (recipe == RECIPE_FOG_THERMO || "fog" in tags || "fog-of-war" in tags) {
        chips += "Fog"
    }
    return chips.distinct()
}

data class DailyPuzzleItem(
    val entry: CatalogEntry,
    val releaseDay: ReleaseDay,
    val difficulty: DailyDifficulty,
    val ruleChips: List<String>,
    val recipeKey: String,
    val progress: ProgressGlance,
    val cached: Boolean,
) {
    val solved: Boolean get() = progress.status == ProgressStatus.Completed
}

data class DailyReleaseGroup(
    val day: ReleaseDay,
    val puzzles: List<DailyPuzzleItem>,
    val solvedCount: Int,
    val totalCount: Int,
    val medal: DailyMedal,
    val fullClear: Boolean,
) {
    val medalEarned: Boolean get() = medal.earned
    val goldEarned: Boolean get() = medal == DailyMedal.GOLD

    fun nextMedalHint(): String = when (medal) {
        DailyMedal.NONE -> {
            val remaining = (DAILY_MEDAL_TARGET - solvedCount).coerceAtLeast(1)
            "Solve $remaining more for Bronze"
        }
        DailyMedal.BRONZE -> "Solve a Moderate+ puzzle for Silver"
        DailyMedal.SILVER -> "Solve a Tricky+ puzzle for Gold"
        DailyMedal.GOLD -> "Gold Trophy earned!"
    }
}

data class DailyStreakSummary(
    val currentStreak: Int,
    val bestStreak: Int,
    val medalDays: Int,
    val bronzeDays: Int,
    val silverDays: Int,
    val goldDays: Int,
    val totalSolved: Int,
    val fullClearDays: Int,
    val latestDay: ReleaseDay?,
    val latestDaySolved: Int,
    val latestDayMedal: DailyMedal,
)

data class Trophy(
    val id: String,
    val title: String,
    val description: String,
    val current: Int,
    val target: Int,
) {
    val unlocked: Boolean get() = current >= target
    val progressFraction: Float get() = if (target <= 0) 1f else (current.toFloat() / target.toFloat()).coerceIn(0f, 1f)
}

data class DailyCatalogSummary(
    val days: List<DailyReleaseGroup>,
    val streaks: DailyStreakSummary,
    val trophies: List<Trophy>,
)

/**
 * Builds the full daily-edition view model from catalog entries and local progress:
 * filters to designed puzzles, groups by release day descending, sorts each day by
 * actual difficulty (Breezy -> Moderate -> Tricky -> Chewy), and computes Bronze/Silver/Gold
 * daily medals, active/best streaks, and Trophy Shelf progress.
 */
fun buildDailyCatalogSummary(
    entries: List<CatalogEntry>,
    progressNotes: Map<String, ProgressNote>,
    cachedIds: Set<String> = emptySet(),
    bodyHashes: Map<String, String> = emptyMap(),
    cachedBodies: Map<String, Puzzle> = emptyMap(),
): DailyCatalogSummary {
    val designed = filterDesignedCatalog(entries)
    val itemsByDay = LinkedHashMap<ReleaseDay, MutableList<DailyPuzzleItem>>()
    val solvedRecipes = mutableSetOf<String>()

    for (entry in designed) {
        val day = ReleaseDay.parse(entry.id, entry.updatedAt) ?: continue
        val recipe = designedRecipeKey(entry)
        val glance = shownProgress(progressNotes[entry.id], bodyHashes[entry.id])
        val item = DailyPuzzleItem(
            entry = entry,
            releaseDay = day,
            difficulty = actualDifficulty(entry),
            ruleChips = designedRuleChips(entry),
            recipeKey = recipe,
            progress = glance,
            cached = entry.id in cachedIds,
        )
        itemsByDay.getOrPut(day) { mutableListOf() } += item
        if (item.solved && recipe in VARIETY_RECIPES) {
            solvedRecipes += recipe
        }
    }

    val sortedDays = itemsByDay.entries
        .sortedByDescending { it.key }
        .map { (day, items) ->
            val sortedItems = items.sortedWith(
                compareBy<DailyPuzzleItem>(
                    { it.difficulty.tier },
                    { clueDensityRank(cachedBodies[it.entry.id]) },
                    { it.entry.title.lowercase() },
                    { it.entry.id },
                ),
            )
            val solvedItems = sortedItems.filter { it.solved }
            val solved = solvedItems.size
            val medal = dailyMedalFor(solvedItems.map { it.difficulty })
            DailyReleaseGroup(
                day = day,
                puzzles = sortedItems,
                solvedCount = solved,
                totalCount = sortedItems.size,
                medal = medal,
                fullClear = sortedItems.isNotEmpty() && solved >= sortedItems.size,
            )
        }

    val streaks = computeStreaks(sortedDays)
    val trophies = buildTrophies(streaks, solvedRecipes)
    return DailyCatalogSummary(days = sortedDays, streaks = streaks, trophies = trophies)
}

private fun clueDensityRank(puzzle: Puzzle?): Int {
    if (puzzle == null) return Int.MAX_VALUE
    return puzzle.features.size * 2 - puzzle.givens.size
}

/**
 * Computes daily streaks using consecutive Gregorian calendar days with at least [DailyMedal.BRONZE].
 * If the latest release day has not yet earned a medal, an active streak ending on the
 * immediately preceding calendar day stays alive so completing today's 3 extends it.
 */
fun computeStreaks(daysDescending: List<DailyReleaseGroup>): DailyStreakSummary {
    val medalEpochDays = daysDescending.filter { it.medalEarned }.map { it.day.toEpochDay() }.distinct().sorted()
    val medalSet = medalEpochDays.toHashSet()

    var bestStreak = 0
    var run = 0
    var prev: Long? = null
    for (epoch in medalEpochDays) {
        run = if (prev != null && epoch == prev + 1L) run + 1 else 1
        if (run > bestStreak) bestStreak = run
        prev = epoch
    }

    val latest = daysDescending.firstOrNull()
    var currentStreak = 0
    if (latest != null) {
        val latestEpoch = latest.day.toEpochDay()
        val anchor = when {
            latestEpoch in medalSet -> latestEpoch
            (latestEpoch - 1L) in medalSet -> latestEpoch - 1L
            else -> null
        }
        if (anchor != null) {
            var cursor = anchor
            while (cursor in medalSet) {
                currentStreak++
                cursor -= 1L
            }
        }
    }

    return DailyStreakSummary(
        currentStreak = currentStreak,
        bestStreak = bestStreak,
        medalDays = medalSet.size,
        bronzeDays = daysDescending.count { it.medal == DailyMedal.BRONZE },
        silverDays = daysDescending.count { it.medal == DailyMedal.SILVER },
        goldDays = daysDescending.count { it.medal == DailyMedal.GOLD },
        totalSolved = daysDescending.sumOf { it.solvedCount },
        fullClearDays = daysDescending.count { it.fullClear },
        latestDay = latest?.day,
        latestDaySolved = latest?.solvedCount ?: 0,
        latestDayMedal = latest?.medal ?: DailyMedal.NONE,
    )
}

private fun buildTrophies(streaks: DailyStreakSummary, solvedRecipes: Set<String>): List<Trophy> = listOf(
    Trophy(
        id = "first-medal",
        title = "First Daily Medal",
        description = "Solve $DAILY_MEDAL_TARGET puzzles from a single release day (Bronze, Silver, or Gold).",
        current = streaks.medalDays.coerceAtMost(1),
        target = 1,
    ),
    Trophy(
        id = "first-gold",
        title = "First Gold Day",
        description = "Earn Gold on a release day ($DAILY_MEDAL_TARGET+ solved, including a Tricky or Chewy puzzle).",
        current = streaks.goldDays.coerceAtMost(1),
        target = 1,
    ),
    Trophy(
        id = "streak-3",
        title = "3-Day Streak",
        description = "Earn at least Bronze on 3 consecutive days.",
        current = streaks.bestStreak.coerceAtMost(3),
        target = 3,
    ),
    Trophy(
        id = "streak-7",
        title = "7-Day Streak",
        description = "Earn at least Bronze on 7 consecutive days.",
        current = streaks.bestStreak.coerceAtMost(7),
        target = 7,
    ),
    Trophy(
        id = "streak-14",
        title = "14-Day Streak",
        description = "Earn at least Bronze on 14 consecutive days.",
        current = streaks.bestStreak.coerceAtMost(14),
        target = 14,
    ),
    Trophy(
        id = "streak-30",
        title = "30-Day Streak",
        description = "Earn at least Bronze on 30 consecutive days.",
        current = streaks.bestStreak.coerceAtMost(30),
        target = 30,
    ),
    Trophy(
        id = "gold-10",
        title = "10 Gold Days",
        description = "Collect 10 total Gold Days.",
        current = streaks.goldDays.coerceAtMost(10),
        target = 10,
    ),
    Trophy(
        id = "full-clear",
        title = "Full Day Clear",
        description = "Solve every puzzle released on a single day.",
        current = streaks.fullClearDays.coerceAtMost(1),
        target = 1,
    ),
    Trophy(
        id = "variety-solver",
        title = "Variety Solver",
        description = "Solve a Knight Thermo, Knight Arrow, Fog, and Thermo puzzle.",
        current = solvedRecipes.size.coerceAtMost(VARIETY_RECIPES.size),
        target = VARIETY_RECIPES.size,
    ),
)

/**
 * Controls what appears inside the collapsible play-screen info panel.
 * Personal edition shows setter metadata and custom prose alongside structured rules;
 * Daily edition omits the implicit generator author and avoids restating rules twice.
 */
data class PlayInfoDisplay(
    val headerLabel: String,
    val showContentDescription: String,
    val hideContentDescription: String,
    val showAuthor: Boolean,
    val showProseRules: Boolean,
    val showRulesSubheading: Boolean,
)

fun playInfoDisplay(dailyEdition: Boolean, hasActiveRules: Boolean): PlayInfoDisplay =
    if (dailyEdition) {
        PlayInfoDisplay(
            headerLabel = "Rules",
            showContentDescription = "Show rules",
            hideContentDescription = "Hide rules",
            showAuthor = false,
            showProseRules = !hasActiveRules,
            showRulesSubheading = false,
        )
    } else {
        PlayInfoDisplay(
            headerLabel = "Description",
            showContentDescription = "Show description",
            hideContentDescription = "Hide description",
            showAuthor = true,
            showProseRules = true,
            showRulesSubheading = true,
        )
    }

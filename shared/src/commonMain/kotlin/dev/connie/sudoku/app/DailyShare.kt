package dev.connie.sudoku.app

import dev.connie.sudoku.progress.formatElapsed

/** Public site linked at the bottom of a shared Daily result. */
const val DAILY_SHARE_URL = "https://sudoku.connieh.com"

/** Most solved puzzles listed individually in a shared Daily result. */
const val DAILY_SHARE_MAX_PUZZLES = 5

/**
 * Wordle-style colored square for a Daily difficulty tier. The hues follow the tier
 * stripes on the Daily home screen: green Breezy, teal Moderate, amber Tricky, rust Chewy.
 */
fun dailyTierShareSquare(difficulty: DailyDifficulty): String = when (difficulty) {
    DailyDifficulty.Breezy -> "\uD83D\uDFE9"
    DailyDifficulty.Moderate -> "\uD83D\uDFE6"
    DailyDifficulty.Tricky -> "\uD83D\uDFE8"
    DailyDifficulty.Chewy -> "\uD83D\uDFE7"
}

/**
 * Plain-text, Wordle-style summary of one Daily release day for the system share sheet:
 *
 *     Daily Variant Sudoku · Dec 29, 2026
 *     🥇 Gold · 4/15 solved
 *
 *     🟧 Chewy · Secret Kettle · 16:42
 *     🟨 Tricky · Heather Banner · 13:42
 *     ...
 *     +2 more
 *
 *     https://sudoku.connieh.com
 *
 * Solved puzzles are listed hardest first (tier descending, then faster solve time, then
 * title), capped at [DAILY_SHARE_MAX_PUZZLES] with a "+N more" line for the rest. Within a
 * tier, solves with no recorded time come after every recorded time.
 */
fun formatDailyShareText(group: DailyReleaseGroup): String {
    val solved = group.puzzles.filter { it.solved }.sortedWith(
        compareByDescending<DailyPuzzleItem> { it.difficulty.tier }
            .thenBy { shareTieBreakElapsed(it.progress.elapsedMillis) }
            .thenBy { it.entry.title }
            .thenBy { it.entry.id },
    )
    val solvedCount = solved.size
    val countText = "$solvedCount/${group.totalCount} solved"
    val medalLine = if (group.medal.earned) {
        val base = "${group.medal.emoji} ${group.medal.label} · $countText"
        if (group.fullClear) "$base · ✨ Full Clear" else base
    } else {
        countText
    }

    return buildString {
        append("Daily Variant Sudoku · ").append(group.day.formatLong()).append('\n')
        append(medalLine)
        if (solved.isNotEmpty()) {
            append("\n")
            for (item in solved.take(DAILY_SHARE_MAX_PUZZLES)) {
                append('\n').append(dailyTierShareSquare(item.difficulty))
                    .append(' ').append(item.difficulty.label)
                    .append(" · ").append(item.entry.title)
                val elapsed = item.progress.elapsedMillis
                if (elapsed > 0L) append(" · ").append(formatElapsed(elapsed))
            }
            val extra = solvedCount - DAILY_SHARE_MAX_PUZZLES
            if (extra > 0) append('\n').append('+').append(extra).append(" more")
        }
        append("\n\n").append(DAILY_SHARE_URL)
    }
}

/** Faster recorded times first; a missing or zero time sorts after every recorded time. */
private fun shareTieBreakElapsed(elapsedMillis: Long): Long =
    if (elapsedMillis > 0L) elapsedMillis else Long.MAX_VALUE

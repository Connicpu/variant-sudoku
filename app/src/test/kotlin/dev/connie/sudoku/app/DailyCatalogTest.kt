package dev.connie.sudoku.app

import dev.connie.sudoku.catalog.CatalogEntry
import dev.connie.sudoku.progress.ProgressNote
import dev.connie.sudoku.progress.ProgressStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DailyCatalogTest {
    private fun entry(
        id: String,
        title: String = id,
        source: String? = "generated",
        tags: List<String> = listOf("designed", "easy"),
        updatedAt: String = "2026-12-26T10:00:00Z",
    ) = CatalogEntry(
        id = id,
        title = title,
        source = source,
        tags = tags,
        updatedAt = updatedAt,
    )

    private fun solvedNote(id: String, elapsedMs: Long = 300_000L) = ProgressNote(
        puzzleId = id,
        contentHash = "h-$id",
        status = ProgressStatus.Completed,
        elapsedMillis = elapsedMs,
    )

    @Test
    fun filtersStrictlyToDesignedGeneratedPuzzles() {
        val entries = listOf(
            entry("dsn-20261226-thermo-a1", source = "generated", tags = listOf("thermo", "designed")),
            entry("gen-20261226-custom-1", source = "generated", tags = listOf("designed")),
            entry("gen-20261226-random-1", source = "generated", tags = listOf("thermo", "easy")),
            entry("ctc-classic-1", source = "human", tags = listOf("thermo")),
            entry("dsn-20261226-fake-human", source = "human", tags = listOf("designed")),
            entry("legacy-no-source", source = null, tags = listOf("designed")),
        )
        val filtered = filterDesignedCatalog(entries)
        assertEquals(
            listOf("dsn-20261226-thermo-a1", "gen-20261226-custom-1"),
            filtered.map { it.id },
        )
    }

    @Test
    fun parsesReleaseDateFromDsnIdAndFallsBackToUpdatedAt() {
        assertEquals(ReleaseDay(2026, 12, 26), ReleaseDay.parse("dsn-20261226-thermo-1234", "2026-12-27T01:00:00Z"))
        assertEquals(ReleaseDay(2026, 12, 24), ReleaseDay.parse("gen-custom-1", "2026-12-24T08:30:00Z"))
        assertNull(ReleaseDay.parse("bad-id", "not-a-date"))
        // Leap year validation
        assertEquals(ReleaseDay(2024, 2, 29), ReleaseDay.of(2024, 2, 29))
        assertNull(ReleaseDay.of(2026, 2, 29))
    }

    @Test
    fun groupsByReleaseDayDescendingAndSortsByActualDifficulty() {
        val entries = listOf(
            entry("dsn-20261225-thermo-1", title = "Cedar Stream", tags = listOf("thermo", "designed")),
            entry("dsn-20261226-thermo-1", title = "Amber Mill", tags = listOf("thermo", "designed")),
            entry("dsn-20261226-fog-thermo-1", title = "Misty Cove", tags = listOf("fog", "thermo", "designed")),
            entry("dsn-20261226-knight-arrow-1", title = "Copper Arch", tags = listOf("knight-move", "arrow", "designed")),
            entry("dsn-20261226-knight-long-thermo-1", title = "Starlit Brook", tags = listOf("knight-move", "thermo", "designed")),
        )
        val summary = buildDailyCatalogSummary(entries, emptyMap())
        assertEquals(listOf(ReleaseDay(2026, 12, 26), ReleaseDay(2026, 12, 25)), summary.days.map { it.day })

        val dec26 = summary.days[0]
        assertEquals(
            listOf(DailyDifficulty.Breezy, DailyDifficulty.Moderate, DailyDifficulty.Tricky, DailyDifficulty.Chewy),
            dec26.puzzles.map { it.difficulty },
        )
        assertEquals(
            listOf("Starlit Brook", "Copper Arch", "Misty Cove", "Amber Mill"),
            dec26.puzzles.map { it.entry.title },
        )
    }

    @Test
    fun computesGoldDaysActiveStreakKeepingYesterdayAliveAndGapReset() {
        // Dec 26 (latest): 1/3 solved (not gold yet)
        // Dec 25: 3/3 solved (gold + full clear)
        // Dec 24: 3/4 solved (gold)
        // Dec 22: 3/3 solved (gold, but gap on Dec 23 breaks streak)
        val entries = buildList {
            // Dec 26 (3 puzzles, 1 solved)
            add(entry("dsn-20261226-knight-long-thermo-1"))
            add(entry("dsn-20261226-knight-arrow-1"))
            add(entry("dsn-20261226-thermo-1"))
            // Dec 25 (3 puzzles, all 3 solved -> Gold + Full Clear)
            add(entry("dsn-20261225-knight-long-thermo-1"))
            add(entry("dsn-20261225-knight-arrow-1"))
            add(entry("dsn-20261225-fog-thermo-1"))
            // Dec 24 (4 puzzles, 3 solved -> Gold, not Full Clear)
            add(entry("dsn-20261224-knight-long-thermo-1"))
            add(entry("dsn-20261224-knight-arrow-1"))
            add(entry("dsn-20261224-thermo-1"))
            add(entry("dsn-20261224-thermo-2"))
            // Dec 22 (3 puzzles, all 3 solved -> Gold, separated by gap on Dec 23)
            add(entry("dsn-20261222-thermo-1"))
            add(entry("dsn-20261222-thermo-2"))
            add(entry("dsn-20261222-thermo-3"))
        }
        val solvedIds = listOf(
            "dsn-20261226-knight-long-thermo-1",
            "dsn-20261225-knight-long-thermo-1", "dsn-20261225-knight-arrow-1", "dsn-20261225-fog-thermo-1",
            "dsn-20261224-knight-long-thermo-1", "dsn-20261224-knight-arrow-1", "dsn-20261224-thermo-1",
            "dsn-20261222-thermo-1", "dsn-20261222-thermo-2", "dsn-20261222-thermo-3",
        )
        val notes = solvedIds.associateWith { solvedNote(it) }
        val summary = buildDailyCatalogSummary(entries, notes)

        assertFalse(summary.days[0].goldEarned) // Dec 26: 1/3
        assertTrue(summary.days[1].goldEarned && summary.days[1].fullClear) // Dec 25: 3/3
        assertTrue(summary.days[2].goldEarned && !summary.days[2].fullClear) // Dec 24: 3/4
        assertTrue(summary.days[3].goldEarned && summary.days[3].fullClear) // Dec 22: 3/3

        // Active streak from Dec 24-25 stays alive at 2 even though Dec 26 isn't at 3 yet!
        assertEquals(2, summary.streaks.currentStreak)
        assertEquals(2, summary.streaks.bestStreak)
        assertEquals(3, summary.streaks.goldDays)
        assertEquals(2, summary.streaks.fullClearDays)
        assertFalse(summary.streaks.latestDayGold)

        // Trophy checks: First Gold Day, Full Day Clear, Variety Solver unlocked; 3-Day Streak at 2/3
        val byId = summary.trophies.associateBy { it.id }
        assertTrue(byId.getValue("first-gold").unlocked)
        assertTrue(byId.getValue("full-clear").unlocked)
        assertTrue(byId.getValue("variety-solver").unlocked)
        assertFalse(byId.getValue("streak-3").unlocked)
        assertEquals(2, byId.getValue("streak-3").current)

        // Solving 2 more on Dec 26 extends current & best streak to 3 and unlocks 3-Day Streak!
        val extendedNotes = notes + mapOf(
            "dsn-20261226-knight-arrow-1" to solvedNote("dsn-20261226-knight-arrow-1"),
            "dsn-20261226-thermo-1" to solvedNote("dsn-20261226-thermo-1"),
        )
        val extended = buildDailyCatalogSummary(entries, extendedNotes)
        assertEquals(3, extended.streaks.currentStreak)
        assertEquals(3, extended.streaks.bestStreak)
        assertEquals(4, extended.streaks.goldDays)
        assertTrue(extended.streaks.latestDayGold)
        assertTrue(extended.trophies.first { it.id == "streak-3" }.unlocked)
    }

    @Test
    fun gapBeforeLatestDayResetsCurrentStreakToZero() {
        val entries = listOf(
            entry("dsn-20261226-thermo-1"),
            entry("dsn-20261224-thermo-1"),
            entry("dsn-20261224-thermo-2"),
            entry("dsn-20261224-thermo-3"),
        )
        val notes = listOf("dsn-20261224-thermo-1", "dsn-20261224-thermo-2", "dsn-20261224-thermo-3")
            .associateWith { solvedNote(it) }
        val summary = buildDailyCatalogSummary(entries, notes)
        assertEquals(0, summary.streaks.currentStreak)
        assertEquals(1, summary.streaks.bestStreak)
    }

    @Test
    fun playInfoDisplayHidesAuthorAndDuplicateProseInDailyEditionOnly() {
        val dailyWithRules = playInfoDisplay(dailyEdition = true, hasActiveRules = true)
        assertEquals("Rules", dailyWithRules.headerLabel)
        assertEquals("Show rules", dailyWithRules.showContentDescription)
        assertEquals("Hide rules", dailyWithRules.hideContentDescription)
        assertFalse(dailyWithRules.showAuthor)
        assertFalse(dailyWithRules.showProseRules)
        assertFalse(dailyWithRules.showRulesSubheading)

        // Fallback if a puzzle ever has no structured active rules: keep prose visible so drawer isn't empty.
        val dailyNoRules = playInfoDisplay(dailyEdition = true, hasActiveRules = false)
        assertFalse(dailyNoRules.showAuthor)
        assertTrue(dailyNoRules.showProseRules)

        // Personal edition stays untouched.
        val personal = playInfoDisplay(dailyEdition = false, hasActiveRules = true)
        assertEquals("Description", personal.headerLabel)
        assertEquals("Show description", personal.showContentDescription)
        assertEquals("Hide description", personal.hideContentDescription)
        assertTrue(personal.showAuthor)
        assertTrue(personal.showProseRules)
        assertTrue(personal.showRulesSubheading)
    }
}

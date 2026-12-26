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
    fun dailyMedalRulesForBronzeSilverGoldAndUnderThree() {
        assertEquals(DailyMedal.NONE, dailyMedalFor(emptyList()))
        assertEquals(DailyMedal.NONE, dailyMedalFor(listOf(DailyDifficulty.Tricky)))
        assertEquals(DailyMedal.NONE, dailyMedalFor(listOf(DailyDifficulty.Chewy, DailyDifficulty.Tricky)))
        assertEquals(
            DailyMedal.BRONZE,
            dailyMedalFor(listOf(DailyDifficulty.Breezy, DailyDifficulty.Breezy, DailyDifficulty.Breezy)),
        )
        assertEquals(
            DailyMedal.SILVER,
            dailyMedalFor(listOf(DailyDifficulty.Breezy, DailyDifficulty.Breezy, DailyDifficulty.Moderate)),
        )
        assertEquals(
            DailyMedal.GOLD,
            dailyMedalFor(listOf(DailyDifficulty.Breezy, DailyDifficulty.Breezy, DailyDifficulty.Tricky)),
        )
        assertEquals(
            DailyMedal.GOLD,
            dailyMedalFor(listOf(DailyDifficulty.Breezy, DailyDifficulty.Breezy, DailyDifficulty.Chewy)),
        )
    }

    @Test
    fun flowFreeForgivingStreakDecaysByOnePerMissedDayAndCountsOneSolve() {
        // 4 active days (Dec 21..24, 1 solve each), 1 missed day (Dec 25), 1 active day (Dec 26)
        // Expected: Dec 21=1, Dec 22=2, Dec 23=3, Dec 24=4, Dec 25=3, Dec 26=4 (best=4)
        val entries = listOf(
            entry("dsn-20261226-knight-long-thermo-1"),
            entry("dsn-20261225-knight-long-thermo-1"),
            entry("dsn-20261224-knight-long-thermo-1"),
            entry("dsn-20261223-knight-long-thermo-1"),
            entry("dsn-20261222-knight-long-thermo-1"),
            entry("dsn-20261221-knight-long-thermo-1"),
        )
        val notes = listOf(
            "dsn-20261221-knight-long-thermo-1",
            "dsn-20261222-knight-long-thermo-1",
            "dsn-20261223-knight-long-thermo-1",
            "dsn-20261224-knight-long-thermo-1",
            "dsn-20261226-knight-long-thermo-1",
        ).associateWith { solvedNote(it) }

        val summary = buildDailyCatalogSummary(entries, notes)
        assertEquals(4, summary.streaks.currentStreak)
        assertEquals(4, summary.streaks.bestStreak)
        assertEquals(0, summary.streaks.medalDays) // Only 1 solve per day -> streak works, no 3-solve medal yet
        assertTrue(summary.trophies.first { it.id == "streak-3" }.unlocked)
    }

    @Test
    fun todayUnsolvedDoesNotDecrementYesterdayStreakAndMultipleMissesClampAtZero() {
        // Active Dec 24 & Dec 25 (1 solve each); Dec 26 unsolved -> currentStreak stays 2 (not decremented!)
        val entriesAlive = listOf(
            entry("dsn-20261226-thermo-1"),
            entry("dsn-20261225-thermo-1"),
            entry("dsn-20261224-thermo-1"),
        )
        val notesAlive = listOf("dsn-20261224-thermo-1", "dsn-20261225-thermo-1").associateWith { solvedNote(it) }
        val alive = buildDailyCatalogSummary(entriesAlive, notesAlive)
        assertEquals(2, alive.streaks.currentStreak)
        assertEquals(2, alive.streaks.bestStreak)

        // Active Dec 21 only (streak=1), missed Dec 22, 23, 24, 25 (4 misses) -> clamps at 0 (never negative)
        val entriesClamped = listOf(
            entry("dsn-20261226-thermo-1"),
            entry("dsn-20261221-thermo-1"),
        )
        val clamped = buildDailyCatalogSummary(entriesClamped, mapOf("dsn-20261221-thermo-1" to solvedNote("dsn-20261221-thermo-1")))
        assertEquals(0, clamped.streaks.currentStreak)
        assertEquals(1, clamped.streaks.bestStreak)
    }

    @Test
    fun retroactiveMedalsAndTrophiesWorkPerReleaseDay() {
        val entries = listOf(
            entry("dsn-20261226-knight-long-thermo-1"),
            // Dec 25: 3 Breezy -> Bronze + Full Clear
            entry("dsn-20261225-knight-long-thermo-1"),
            entry("dsn-20261225-knight-long-thermo-2"),
            entry("dsn-20261225-knight-long-thermo-3"),
            // Dec 24: 2 Breezy + 1 Moderate (3/4) -> Silver
            entry("dsn-20261224-knight-long-thermo-1"),
            entry("dsn-20261224-knight-long-thermo-2"),
            entry("dsn-20261224-knight-arrow-1"),
            entry("dsn-20261224-thermo-1"),
            // Dec 22: 2 Breezy + 1 Fog (3/3) -> Gold + Full Clear (missed Dec 23)
            entry("dsn-20261222-knight-long-thermo-1"),
            entry("dsn-20261222-knight-long-thermo-2"),
            entry("dsn-20261222-fog-thermo-1"),
        )
        val solvedIds = listOf(
            "dsn-20261225-knight-long-thermo-1", "dsn-20261225-knight-long-thermo-2", "dsn-20261225-knight-long-thermo-3",
            "dsn-20261224-knight-long-thermo-1", "dsn-20261224-knight-long-thermo-2", "dsn-20261224-knight-arrow-1",
            "dsn-20261222-knight-long-thermo-1", "dsn-20261222-knight-long-thermo-2", "dsn-20261222-fog-thermo-1",
        )
        val summary = buildDailyCatalogSummary(entries, solvedIds.associateWith { solvedNote(it) })

        assertEquals(DailyMedal.NONE, summary.days[0].medal)
        assertEquals(DailyMedal.BRONZE, summary.days[1].medal)
        assertTrue(summary.days[1].fullClear)
        assertEquals(DailyMedal.SILVER, summary.days[2].medal)
        assertFalse(summary.days[2].fullClear)
        assertEquals(DailyMedal.GOLD, summary.days[3].medal)
        assertTrue(summary.days[3].fullClear)

        // Streak: Dec 22=1, Dec 23(miss)=0, Dec 24=1, Dec 25=2, Dec 26(today unsolved)=2
        assertEquals(2, summary.streaks.currentStreak)
        assertEquals(2, summary.streaks.bestStreak)
        assertEquals(1, summary.streaks.bronzeDays)
        assertEquals(1, summary.streaks.silverDays)
        assertEquals(1, summary.streaks.goldDays)
        assertEquals(2, summary.streaks.fullClearDays)

        val byId = summary.trophies.associateBy { it.id }
        assertTrue(byId.getValue("first-medal").unlocked)
        assertTrue(byId.getValue("first-gold").unlocked)
        assertTrue(byId.getValue("full-clear").unlocked)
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

        val dailyNoRules = playInfoDisplay(dailyEdition = true, hasActiveRules = false)
        assertFalse(dailyNoRules.showAuthor)
        assertTrue(dailyNoRules.showProseRules)

        val personal = playInfoDisplay(dailyEdition = false, hasActiveRules = true)
        assertEquals("Description", personal.headerLabel)
        assertEquals("Show description", personal.showContentDescription)
        assertEquals("Hide description", personal.hideContentDescription)
        assertTrue(personal.showAuthor)
        assertTrue(personal.showProseRules)
        assertTrue(personal.showRulesSubheading)
    }
}

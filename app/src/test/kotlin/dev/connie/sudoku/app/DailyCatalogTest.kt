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
        // Fewer than 3 solved is always NONE, even with Tricky/Chewy
        assertEquals(DailyMedal.NONE, dailyMedalFor(emptyList()))
        assertEquals(DailyMedal.NONE, dailyMedalFor(listOf(DailyDifficulty.Tricky)))
        assertEquals(DailyMedal.NONE, dailyMedalFor(listOf(DailyDifficulty.Chewy, DailyDifficulty.Tricky)))

        // 3 Breezy -> BRONZE
        assertEquals(
            DailyMedal.BRONZE,
            dailyMedalFor(listOf(DailyDifficulty.Breezy, DailyDifficulty.Breezy, DailyDifficulty.Breezy)),
        )
        // 2 Breezy + 1 Moderate -> SILVER
        assertEquals(
            DailyMedal.SILVER,
            dailyMedalFor(listOf(DailyDifficulty.Breezy, DailyDifficulty.Breezy, DailyDifficulty.Moderate)),
        )
        // 2 Breezy + 1 Tricky -> GOLD
        assertEquals(
            DailyMedal.GOLD,
            dailyMedalFor(listOf(DailyDifficulty.Breezy, DailyDifficulty.Breezy, DailyDifficulty.Tricky)),
        )
        // 2 Breezy + 1 Chewy -> GOLD
        assertEquals(
            DailyMedal.GOLD,
            dailyMedalFor(listOf(DailyDifficulty.Breezy, DailyDifficulty.Breezy, DailyDifficulty.Chewy)),
        )
    }

    @Test
    fun computesBronzeSilverGoldMedalsStreaksKeepingYesterdayAliveAndTrophies() {
        // Dec 26 (latest): 1/3 solved (NONE yet)
        // Dec 25: 3 Breezy solved -> BRONZE + Full Clear
        // Dec 24: 2 Breezy + 1 Moderate solved (3/4) -> SILVER
        // Dec 22: 2 Breezy + 1 Chewy solved (3/3) -> GOLD + Full Clear (gap on Dec 23 breaks streak)
        val entries = listOf(
            // Dec 26
            entry("dsn-20261226-knight-long-thermo-1"),
            entry("dsn-20261226-knight-arrow-1"),
            entry("dsn-20261226-fog-thermo-1"),
            // Dec 25 (3 Breezy -> Bronze + Full Clear)
            entry("dsn-20261225-knight-long-thermo-1"),
            entry("dsn-20261225-knight-long-thermo-2"),
            entry("dsn-20261225-knight-long-thermo-3"),
            // Dec 24 (2 Breezy + 1 Moderate solved out of 4 -> Silver)
            entry("dsn-20261224-knight-long-thermo-1"),
            entry("dsn-20261224-knight-long-thermo-2"),
            entry("dsn-20261224-knight-arrow-1"),
            entry("dsn-20261224-thermo-1"),
            // Dec 22 (2 Breezy + 1 Chewy -> Gold + Full Clear, separated by gap on Dec 23)
            entry("dsn-20261222-knight-long-thermo-1"),
            entry("dsn-20261222-knight-long-thermo-2"),
            entry("dsn-20261222-thermo-1"),
        )
        val solvedIds = listOf(
            "dsn-20261226-knight-long-thermo-1",
            "dsn-20261225-knight-long-thermo-1", "dsn-20261225-knight-long-thermo-2", "dsn-20261225-knight-long-thermo-3",
            "dsn-20261224-knight-long-thermo-1", "dsn-20261224-knight-long-thermo-2", "dsn-20261224-knight-arrow-1",
            "dsn-20261222-knight-long-thermo-1", "dsn-20261222-knight-long-thermo-2", "dsn-20261222-thermo-1",
        )
        val notes = solvedIds.associateWith { solvedNote(it) }
        val summary = buildDailyCatalogSummary(entries, notes)

        assertEquals(DailyMedal.NONE, summary.days[0].medal) // Dec 26: 1/3
        assertEquals(DailyMedal.BRONZE, summary.days[1].medal) // Dec 25: 3 Breezy
        assertTrue(summary.days[1].fullClear)
        assertEquals(DailyMedal.SILVER, summary.days[2].medal) // Dec 24: 2 Breezy + 1 Moderate
        assertFalse(summary.days[2].fullClear)
        assertEquals(DailyMedal.GOLD, summary.days[3].medal) // Dec 22: 2 Breezy + 1 Chewy
        assertTrue(summary.days[3].fullClear)

        // Streak counts consecutive days with >= BRONZE; Dec 24-25 stays alive while Dec 26 is in progress
        assertEquals(2, summary.streaks.currentStreak)
        assertEquals(2, summary.streaks.bestStreak)
        assertEquals(3, summary.streaks.medalDays)
        assertEquals(1, summary.streaks.bronzeDays)
        assertEquals(1, summary.streaks.silverDays)
        assertEquals(1, summary.streaks.goldDays)
        assertEquals(2, summary.streaks.fullClearDays)
        assertEquals(DailyMedal.NONE, summary.streaks.latestDayMedal)

        val byId = summary.trophies.associateBy { it.id }
        assertTrue(byId.getValue("first-medal").unlocked)
        assertTrue(byId.getValue("first-gold").unlocked)
        assertTrue(byId.getValue("full-clear").unlocked)
        assertFalse(byId.getValue("streak-3").unlocked)
        assertEquals(2, byId.getValue("streak-3").current)
        // Variety solver: solved knight-long-thermo, knight-arrow, thermo (missing fog-thermo) -> 3/4
        assertFalse(byId.getValue("variety-solver").unlocked)
        assertEquals(3, byId.getValue("variety-solver").current)

        // Solving knight-arrow + fog-thermo on Dec 26 earns GOLD for Dec 26, extends streak to 3, and unlocks Variety Solver!
        val extendedNotes = notes + mapOf(
            "dsn-20261226-knight-arrow-1" to solvedNote("dsn-20261226-knight-arrow-1"),
            "dsn-20261226-fog-thermo-1" to solvedNote("dsn-20261226-fog-thermo-1"),
        )
        val extended = buildDailyCatalogSummary(entries, extendedNotes)
        assertEquals(DailyMedal.GOLD, extended.days[0].medal)
        assertEquals(3, extended.streaks.currentStreak)
        assertEquals(3, extended.streaks.bestStreak)
        assertEquals(2, extended.streaks.goldDays)
        assertEquals(DailyMedal.GOLD, extended.streaks.latestDayMedal)
        val extById = extended.trophies.associateBy { it.id }
        assertTrue(extById.getValue("streak-3").unlocked)
        assertTrue(extById.getValue("variety-solver").unlocked)
    }

    @Test
    fun gapBeforeLatestDayResetsCurrentStreakToZero() {
        val entries = listOf(
            entry("dsn-20261226-thermo-1"),
            entry("dsn-20261224-knight-long-thermo-1"),
            entry("dsn-20261224-knight-long-thermo-2"),
            entry("dsn-20261224-knight-long-thermo-3"),
        )
        val notes = listOf(
            "dsn-20261224-knight-long-thermo-1",
            "dsn-20261224-knight-long-thermo-2",
            "dsn-20261224-knight-long-thermo-3",
        ).associateWith { solvedNote(it) }
        val summary = buildDailyCatalogSummary(entries, notes)
        assertEquals(0, summary.streaks.currentStreak)
        assertEquals(1, summary.streaks.bestStreak)
        assertEquals(1, summary.streaks.bronzeDays)
        assertEquals(0, summary.streaks.goldDays)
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

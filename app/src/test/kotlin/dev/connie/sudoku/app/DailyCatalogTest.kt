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
        difficulty: Int? = null,
    ) = CatalogEntry(
        id = id,
        title = title,
        source = source,
        tags = tags,
        updatedAt = updatedAt,
        difficulty = difficulty,
    )

    private fun solvedNote(
        id: String,
        elapsedMs: Long = 300_000L,
        solvedDate: String? = null,
    ) = ProgressNote(
        puzzleId = id,
        contentHash = "h-$id",
        status = ProgressStatus.Completed,
        elapsedMillis = elapsedMs,
        solvedDate = solvedDate,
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
        // One Bronze, one Silver, one Gold day; counts are cumulative (gold <= silver <= bronze).
        assertEquals(3, summary.streaks.bronzeDays)
        assertEquals(2, summary.streaks.silverDays)
        assertEquals(1, summary.streaks.goldDays)
        assertEquals(summary.streaks.medalDays, summary.streaks.bronzeDays)
        assertEquals(2, summary.streaks.fullClearDays)

        val byId = summary.trophies.associateBy { it.id }
        assertTrue(byId.getValue("first-medal").unlocked)
        assertTrue(byId.getValue("first-gold").unlocked)
        assertTrue(byId.getValue("full-clear").unlocked)
    }

    @Test
    fun trophyShelfMedalCountsAreCumulativeAcrossMixedTiers() {
        val entries = mutableListOf<CatalogEntry>()
        val solved = mutableListOf<String>()
        fun day(date: String, recipes: List<String>, solveCount: Int) {
            recipes.forEachIndexed { i, recipe ->
                val id = "dsn-$date-$recipe-${i + 1}"
                entries += entry(id)
                if (i < solveCount) solved += id
            }
        }
        // Two Gold days (3 solved incl. a Tricky/Chewy).
        day("20261226", listOf("knight-long-thermo", "knight-long-thermo", "fog-thermo"), 3)
        day("20261225", listOf("knight-long-thermo", "knight-arrow", "thermo"), 3)
        // One Silver day (3 solved, hardest Moderate).
        day("20261224", listOf("knight-long-thermo", "knight-long-thermo", "knight-arrow"), 3)
        // Three Bronze days (3 Breezy solved).
        day("20261223", listOf("knight-long-thermo", "knight-long-thermo", "knight-long-thermo"), 3)
        day("20261222", listOf("knight-long-thermo", "knight-long-thermo", "knight-long-thermo"), 3)
        day("20261221", listOf("knight-long-thermo", "knight-long-thermo", "knight-long-thermo"), 3)
        // One day with no medal (only 2 solved).
        day("20261220", listOf("knight-long-thermo", "knight-long-thermo", "fog-thermo"), 2)

        val summary = buildDailyCatalogSummary(entries, solved.associateWith { solvedNote(it) })
        assertEquals(
            listOf(DailyMedal.GOLD, DailyMedal.GOLD, DailyMedal.SILVER, DailyMedal.BRONZE, DailyMedal.BRONZE, DailyMedal.BRONZE, DailyMedal.NONE),
            summary.days.map { it.medal },
        )
        val streaks = summary.streaks
        assertEquals(2, streaks.goldDays)
        assertEquals(3, streaks.silverDays) // 1 Silver + 2 Gold
        assertEquals(6, streaks.bronzeDays) // 3 Bronze + 1 Silver + 2 Gold
        assertTrue(streaks.goldDays <= streaks.silverDays && streaks.silverDays <= streaks.bronzeDays)
        assertEquals(streaks.medalDays, streaks.bronzeDays)

        // Gold-based trophies still count only Gold days.
        val byId = summary.trophies.associateBy { it.id }
        assertTrue(byId.getValue("first-medal").unlocked)
        assertTrue(byId.getValue("first-gold").unlocked)
        assertEquals(2, byId.getValue("gold-10").current)
        assertFalse(byId.getValue("gold-10").unlocked)
    }

    @Test
    fun allGoldDaysCountTowardSilverAndBronzeTotals() {
        val entries = (20..27).flatMap { d ->
            listOf("knight-long-thermo-1", "knight-long-thermo-2", "fog-thermo-1").map { entry("dsn-202612${d}-$it") }
        }
        val solved = entries.map { it.id }
        val summary = buildDailyCatalogSummary(entries, solved.associateWith { solvedNote(it) })
        assertTrue(summary.days.all { it.medal == DailyMedal.GOLD })
        // Screenshot case: 8 Gold days -> gold 8, silver 8, bronze 8.
        assertEquals(8, summary.streaks.goldDays)
        assertEquals(8, summary.streaks.silverDays)
        assertEquals(8, summary.streaks.bronzeDays)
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

    @Test
    fun calendarMonthGridAlignsWeekdaysAndHandlesLeapYears() {
        // Dec 2026 starts on Tuesday (index 2 in Sun..Sat) and has 31 days -> 2 leading + 31 + 2 trailing = 35
        val dec2026 = CalendarMonth(2026, 12)
        assertEquals("December 2026", dec2026.formatLabel())
        assertEquals(2, dec2026.firstWeekdaySundayZero())
        val dec26 = ReleaseDay(2026, 12, 26)
        assertEquals(6, dec26.dayOfWeekSundayZero()) // Saturday
        val group = DailyReleaseGroup(
            day = dec26,
            puzzles = emptyList(),
            solvedCount = 3,
            totalCount = 10,
            medal = DailyMedal.GOLD,
            fullClear = false,
            loaded = true,
        )
        val decCells = buildMonthCalendarCells(dec2026, mapOf(dec26 to group))
        assertEquals(35, decCells.size)
        assertEquals(0, decCells.size % 7)
        assertEquals(null, decCells[0].day)
        assertEquals(null, decCells[1].day)
        assertEquals(ReleaseDay(2026, 12, 1), decCells[2].day)
        assertEquals(group, decCells[2 + 25].group)
        assertEquals(null, decCells[33].day)
        assertEquals(null, decCells[34].day)

        // Leap year Feb 2024 has 29 days, starts on Thursday (4) -> 4 + 29 + 2 = 35
        val feb2024 = CalendarMonth(2024, 2)
        assertEquals(29, feb2024.daysInMonth())
        assertEquals(4, feb2024.firstWeekdaySundayZero())
        val feb24Cells = buildMonthCalendarCells(feb2024, emptyMap())
        assertEquals(35, feb24Cells.size)
        assertEquals(ReleaseDay(2024, 2, 29), feb24Cells[4 + 28].day)

        // Non-leap year Feb 2026 has 28 days, starts on Sunday (0) -> exact 28 cells (4 rows)
        val feb2026 = CalendarMonth(2026, 2)
        assertEquals(28, feb2026.daysInMonth())
        assertEquals(0, feb2026.firstWeekdaySundayZero())
        val feb26Cells = buildMonthCalendarCells(feb2026, emptyMap())
        assertEquals(28, feb26Cells.size)
    }

    @Test
    fun calendarMonthNavigationAndBoundsClampCleanly() {
        val jan2027 = CalendarMonth(2027, 1)
        assertEquals(CalendarMonth(2026, 12), jan2027.previous())
        assertEquals(CalendarMonth(2027, 1), CalendarMonth(2026, 12).next())

        val days = listOf(
            DailyReleaseGroup(ReleaseDay(2026, 12, 26), emptyList(), 0, 5, DailyMedal.NONE, false),
            DailyReleaseGroup(ReleaseDay(2026, 11, 15), emptyList(), 0, 5, DailyMedal.NONE, false),
        )
        val bounds = calendarMonthBounds(days)!!
        assertEquals(CalendarMonth(2026, 11), bounds.earliest)
        assertEquals(CalendarMonth(2026, 12), bounds.latest)
        assertEquals(false, bounds.canGoPrevious(CalendarMonth(2026, 11)))
        assertEquals(true, bounds.canGoNext(CalendarMonth(2026, 11)))
        assertEquals(true, bounds.canGoPrevious(CalendarMonth(2026, 12)))
        assertEquals(false, bounds.canGoNext(CalendarMonth(2026, 12)))
        assertEquals(CalendarMonth(2026, 11), bounds.clamp(CalendarMonth(2026, 9)))
        assertEquals(CalendarMonth(2026, 12), bounds.clamp(CalendarMonth(2027, 3)))
    }

    @Test
    fun dailyStripSlicesSevenRecentDaysAndPinsOlderSelection() {
        val groups = (26 downTo 15).map { d ->
            DailyReleaseGroup(ReleaseDay(2026, 12, d), emptyList(), 0, 5, DailyMedal.NONE, false)
        }
        // Recent selection (within top 7): no pinned older pill
        val recentStrip = buildDailyStripState(groups, "2026-12-22")
        assertEquals(7, recentStrip.recentDays.size)
        assertEquals(ReleaseDay(2026, 12, 26), recentStrip.recentDays.first().day)
        assertEquals(ReleaseDay(2026, 12, 20), recentStrip.recentDays.last().day)
        assertEquals(null, recentStrip.pinnedOlderDay)

        // Older selection (outside top 7): pinnedOlderDay carries that older day
        val olderStrip = buildDailyStripState(groups, "2026-12-16")
        assertEquals(7, olderStrip.recentDays.size)
        assertEquals(ReleaseDay(2026, 12, 16), olderStrip.pinnedOlderDay?.day)
    }

    @Test
    fun puzzlesWithinDaySortStrictlyByTierThenTitleThenId() {
        val entries = listOf(
            entry(id = "dsn-20261226-knight-long-thermo-b", title = "Zebra Pond", tags = listOf("designed", "anti-knight", "thermo")),
            entry(id = "dsn-20261226-knight-long-thermo-a", title = "alpine pond", tags = listOf("designed", "anti-knight", "thermo")),
            entry(id = "dsn-20261226-knight-long-thermo-c", title = "Alpine Pond", tags = listOf("designed", "anti-knight", "thermo")),
            entry(id = "dsn-20261226-knight-arrow-a", title = "Amber Brook", tags = listOf("designed", "anti-knight", "arrow")),
        )
        val summary = buildDailyCatalogSummary(
            entries = entries,
            progressNotes = emptyMap(),
            cachedIds = emptySet(),
            bodyHashes = emptyMap(),
        )
        val ids = summary.days.single().puzzles.map { it.entry.id }
        // Tier 1 (Breezy) before Tier 2 (Moderate); within Breezy: "alpine pond" (a before c by id) before "Zebra Pond"
        assertEquals(
            listOf(
                "dsn-20261226-knight-long-thermo-a",
                "dsn-20261226-knight-long-thermo-c",
                "dsn-20261226-knight-long-thermo-b",
                "dsn-20261226-knight-arrow-a",
            ),
            ids,
        )
    }

    @Test
    fun classifiedDifficultyOverridesRecipeFamily() {
        assertEquals(DailyDifficulty.Breezy, actualDifficulty(entry("dsn-20261226-thermo-1", difficulty = 1)))
        assertEquals(DailyDifficulty.Breezy, actualDifficulty(entry("dsn-20261226-thermo-1", difficulty = 2)))
        assertEquals(DailyDifficulty.Moderate, actualDifficulty(entry("dsn-20261226-knight-long-thermo-1", difficulty = 3)))
        assertEquals(DailyDifficulty.Tricky, actualDifficulty(entry("dsn-20261226-knight-long-thermo-1", difficulty = 4)))
        assertEquals(DailyDifficulty.Chewy, actualDifficulty(entry("dsn-20261226-knight-long-thermo-1", difficulty = 5)))
        assertEquals(DailyDifficulty.Chewy, actualDifficulty(entry("dsn-20261226-knight-arrow-1", difficulty = 6)))
        assertEquals(DailyDifficulty.Breezy, actualDifficulty(entry("dsn-20261226-fog-thermo-1", difficulty = 2)))
    }

    @Test
    fun missingClassifiedDifficultyFallsBackToRecipeFamily() {
        assertEquals(DailyDifficulty.Breezy, actualDifficulty(entry("dsn-20261226-knight-long-thermo-1")))
        assertEquals(DailyDifficulty.Moderate, actualDifficulty(entry("dsn-20261226-knight-arrow-1")))
        assertEquals(DailyDifficulty.Tricky, actualDifficulty(entry("dsn-20261226-fog-thermo-1")))
        assertEquals(DailyDifficulty.Chewy, actualDifficulty(entry("dsn-20261226-thermo-1")))
        assertEquals(DailyDifficulty.Moderate, actualDifficulty(entry("dsn-20261226-other-1", tags = listOf("designed"))))
    }

    @Test
    fun dayIndexJsonPreservesClassifiedDifficultyIntoDailyItems() {
        val body = """
            {
              "version": 1,
              "date": "2026-12-29",
              "updatedAt": "2026-12-29T00:00:00Z",
              "puzzles": [
                {"id": "dsn-20261229-knight-long-thermo-a", "title": "Alpine Pond", "source": "generated", "tags": ["designed", "anti-knight", "thermo"], "difficulty": 4},
                {"id": "dsn-20261229-thermo-b", "title": "Brass Trellis", "source": "generated", "tags": ["designed", "thermo"], "difficulty": "3"},
                {"id": "dsn-20261229-knight-arrow-c", "title": "Copper Arch", "source": "generated", "tags": ["designed", "anti-knight", "arrow"]}
              ]
            }
        """.trimIndent()
        val day = dev.connie.sudoku.io.PuzzleJson.json.decodeFromString(DailyDayIndex.serializer(), body)
        assertEquals(listOf(4, 3, null), day.puzzles.map { it.difficulty })

        val summary = buildDailyCatalogSummaryFromManifest(
            manifest = null,
            loadedDays = mapOf("2026-12-29" to day),
            progressNotes = emptyMap(),
        )
        val items = summary.days.single().puzzles
        assertEquals(
            listOf("Brass Trellis" to DailyDifficulty.Moderate, "Copper Arch" to DailyDifficulty.Moderate, "Alpine Pond" to DailyDifficulty.Tricky),
            items.map { it.entry.title to it.difficulty },
        )
    }

    @Test
    fun classifiedDifficultyDrivesSortingAndMedals() {
        val entries = listOf(
            entry("dsn-20261226-knight-long-thermo-a", title = "Zebra Breeze", difficulty = 2),
            entry("dsn-20261226-knight-long-thermo-b", title = "Alpine Tricky", difficulty = 4),
            entry("dsn-20261226-thermo-c", title = "Brass Easy", difficulty = 2),
            entry("dsn-20261226-knight-arrow-d", title = "Copper Middle", difficulty = 3),
            entry("dsn-20261226-fog-thermo-e", title = "Misty Chewy", difficulty = 5),
        )
        val progress = mapOf(
            "dsn-20261226-knight-long-thermo-a" to solvedNote("dsn-20261226-knight-long-thermo-a"),
            "dsn-20261226-thermo-c" to solvedNote("dsn-20261226-thermo-c"),
            "dsn-20261226-knight-arrow-d" to solvedNote("dsn-20261226-knight-arrow-d"),
        )
        val group = buildDailyCatalogSummary(entries, progress).days.single()
        assertEquals(
            listOf("Brass Easy", "Zebra Breeze", "Copper Middle", "Alpine Tricky", "Misty Chewy"),
            group.puzzles.map { it.entry.title },
        )
        assertEquals(
            listOf(DailyDifficulty.Breezy, DailyDifficulty.Breezy, DailyDifficulty.Moderate, DailyDifficulty.Tricky, DailyDifficulty.Chewy),
            group.puzzles.map { it.difficulty },
        )
        // Three solved, hardest solved is Moderate (classified 3) -> Silver.
        assertEquals(DailyMedal.SILVER, group.medal)

        val gold = buildDailyCatalogSummary(
            entries,
            progress + ("dsn-20261226-knight-long-thermo-b" to solvedNote("dsn-20261226-knight-long-thermo-b")),
        ).days.single()
        // Solving the knight-long-thermo classified as Tricky earns Gold.
        assertEquals(DailyMedal.GOLD, gold.medal)
    }

    @Test
    fun dayTargetMedalReflectsAlreadySolvedDifficulties() {
        assertEquals(DailyMedal.BRONZE, targetMedalForSolved(emptyList()))
        assertEquals(DailyMedal.BRONZE, targetMedalForSolved(listOf(DailyDifficulty.Breezy, DailyDifficulty.Breezy)))
        assertEquals(DailyMedal.SILVER, targetMedalForSolved(listOf(DailyDifficulty.Breezy, DailyDifficulty.Moderate)))
        assertEquals(DailyMedal.GOLD, targetMedalForSolved(listOf(DailyDifficulty.Breezy, DailyDifficulty.Tricky)))
        assertEquals(DailyMedal.GOLD, targetMedalForSolved(listOf(DailyDifficulty.Chewy)))
        assertEquals(DailyMedal.GOLD, targetMedalForSolved(listOf(DailyDifficulty.Moderate, DailyDifficulty.Tricky)))
    }

    @Test
    fun dayProgressLabelsNameBestReachableMedalBeforeThreeSolves() {
        val entries = listOf(
            entry("dsn-20261222-knight-long-thermo-a", title = "Breezy A", difficulty = 1),
            entry("dsn-20261222-knight-long-thermo-b", title = "Breezy B", difficulty = 2),
            entry("dsn-20261222-knight-long-thermo-f", title = "Breezy F", difficulty = 1),
            entry("dsn-20261222-knight-arrow-c", title = "Moderate C", difficulty = 3),
            entry("dsn-20261222-fog-thermo-d", title = "Tricky D", difficulty = 4),
            entry("dsn-20261222-thermo-e", title = "Chewy E", difficulty = 5),
        )
        fun group(vararg solved: String) = buildDailyCatalogSummary(
            entries,
            solved.associateWith { solvedNote(it) },
        ).days.single()

        // 0 solved -> Bronze.
        val none = group()
        assertEquals(DailyMedal.BRONZE, none.targetMedal)
        assertEquals("Solve 3 more for Bronze", none.nextMedalHint())

        // 2 Breezy solved -> Bronze.
        val breezy = group("dsn-20261222-knight-long-thermo-a", "dsn-20261222-knight-long-thermo-b")
        assertEquals(DailyMedal.NONE, breezy.medal)
        assertEquals(DailyMedal.BRONZE, breezy.targetMedal)
        assertEquals("Solve 1 more for Bronze", breezy.nextMedalHint())

        // 1 Breezy + 1 Moderate solved -> Silver.
        val moderate = group("dsn-20261222-knight-long-thermo-a", "dsn-20261222-knight-arrow-c")
        assertEquals(DailyMedal.NONE, moderate.medal)
        assertEquals(DailyMedal.SILVER, moderate.targetMedal)
        assertEquals("Solve 1 more for Silver", moderate.nextMedalHint())

        // 1 Breezy + 1 Tricky solved -> Gold.
        val tricky = group("dsn-20261222-knight-long-thermo-a", "dsn-20261222-fog-thermo-d")
        assertEquals(DailyMedal.NONE, tricky.medal)
        assertEquals(DailyMedal.GOLD, tricky.targetMedal)
        assertEquals("Solve 1 more for Gold", tricky.nextMedalHint())

        // 1 Chewy solved -> Gold, 2 more needed.
        val chewy = group("dsn-20261222-thermo-e")
        assertEquals(DailyMedal.GOLD, chewy.targetMedal)
        assertEquals("Solve 2 more for Gold", chewy.nextMedalHint())

        // Once a medal is earned, the existing post-medal hints are unchanged.
        val bronzeEarned = group(
            "dsn-20261222-knight-long-thermo-a",
            "dsn-20261222-knight-long-thermo-b",
            "dsn-20261222-knight-long-thermo-f",
        )
        assertEquals(DailyMedal.BRONZE, bronzeEarned.medal)
        assertEquals("Solve a Moderate+ puzzle for Silver", bronzeEarned.nextMedalHint())

        val silverEarned = group("dsn-20261222-knight-long-thermo-a", "dsn-20261222-knight-long-thermo-b", "dsn-20261222-knight-arrow-c")
        assertEquals(DailyMedal.SILVER, silverEarned.medal)
        assertEquals("Solve a Tricky+ puzzle for Gold", silverEarned.nextMedalHint())

        val goldEarned = group("dsn-20261222-knight-long-thermo-a", "dsn-20261222-knight-long-thermo-b", "dsn-20261222-fog-thermo-d")
        assertEquals(DailyMedal.GOLD, goldEarned.medal)
        assertEquals("Gold Trophy earned!", goldEarned.nextMedalHint())
    }

    @Test
    fun catchUpSolvesEarnMedalsWithoutExtendingStreak() {
        val entries = listOf(
            // Dec 28 (today): 1 solved on Dec 28 -> on-time
            entry("dsn-20261228-knight-long-thermo-1"),
            entry("dsn-20261228-knight-arrow-1"),
            entry("dsn-20261228-fog-thermo-1"),
            // Dec 27: 1 solved on Dec 27 -> on-time
            entry("dsn-20261227-knight-long-thermo-1"),
            // Dec 26: missed
            entry("dsn-20261226-knight-long-thermo-1"),
            // Dec 22: 3 solved on Dec 28 (catch-up) -> Gold + Full Clear, but NOT on-time
            entry("dsn-20261222-knight-long-thermo-1"),
            entry("dsn-20261222-knight-long-thermo-2"),
            entry("dsn-20261222-fog-thermo-1"),
        )
        val progress = mapOf(
            "dsn-20261228-knight-long-thermo-1" to solvedNote("dsn-20261228-knight-long-thermo-1", solvedDate = "2026-12-28"),
            "dsn-20261227-knight-long-thermo-1" to solvedNote("dsn-20261227-knight-long-thermo-1", solvedDate = "2026-12-27"),
            "dsn-20261222-knight-long-thermo-1" to solvedNote("dsn-20261222-knight-long-thermo-1", solvedDate = "2026-12-28"),
            "dsn-20261222-knight-long-thermo-2" to solvedNote("dsn-20261222-knight-long-thermo-2", solvedDate = "2026-12-28"),
            "dsn-20261222-fog-thermo-1" to solvedNote("dsn-20261222-fog-thermo-1", solvedDate = "2026-12-28"),
        )
        val summary = buildDailyCatalogSummary(entries, progress)

        // Streak counts only Dec 27 + Dec 28 = 2 (Dec 22 catch-up is ignored for streak).
        assertEquals(2, summary.streaks.currentStreak)
        assertEquals(2, summary.streaks.bestStreak)

        // Medals, cumulative counts, totals, and full clear still credit Dec 22 catch-up solves.
        val dec22 = summary.days.first { it.day == ReleaseDay(2026, 12, 22) }
        assertEquals(3, dec22.solvedCount)
        assertEquals(0, dec22.onTimeSolvedCount)
        assertEquals(DailyMedal.GOLD, dec22.medal)
        assertTrue(dec22.fullClear)
        assertEquals(1, summary.streaks.goldDays)
        assertEquals(1, summary.streaks.silverDays)
        assertEquals(1, summary.streaks.bronzeDays)
        assertEquals(5, summary.streaks.totalSolved)
        // Dec 22 (3/3) and Dec 27 (1/1) are both full clears.
        assertEquals(2, summary.streaks.fullClearDays)
    }

    @Test
    fun sameDayStreakDecayAndInProgressTodayBehaveLikeFlowFree() {
        val entries = (20..28).map { d -> entry("dsn-202612$d-knight-long-thermo-1") }
        // On-time: Dec 20, 21, 22, 23 (streak 4) -> Dec 24 missed (3) -> Dec 25 on-time (4)
        // -> Dec 26 missed (3) -> Dec 27 catch-up on Dec 28 (missed -> 2) -> Dec 28 in progress (stays 2).
        val progress = mapOf(
            "dsn-20261220-knight-long-thermo-1" to solvedNote("dsn-20261220-knight-long-thermo-1", solvedDate = "2026-12-20"),
            "dsn-20261221-knight-long-thermo-1" to solvedNote("dsn-20261221-knight-long-thermo-1", solvedDate = "2026-12-21"),
            "dsn-20261222-knight-long-thermo-1" to solvedNote("dsn-20261222-knight-long-thermo-1", solvedDate = "2026-12-22"),
            "dsn-20261223-knight-long-thermo-1" to solvedNote("dsn-20261223-knight-long-thermo-1", solvedDate = "2026-12-23"),
            "dsn-20261225-knight-long-thermo-1" to solvedNote("dsn-20261225-knight-long-thermo-1", solvedDate = "2026-12-25"),
            "dsn-20261227-knight-long-thermo-1" to solvedNote("dsn-20261227-knight-long-thermo-1", solvedDate = "2026-12-28"),
        )
        val summary = buildDailyCatalogSummary(entries, progress)
        assertEquals(2, summary.streaks.currentStreak)
        assertEquals(4, summary.streaks.bestStreak)

        // Solving today (Dec 28) on Dec 28 extends currentStreak from 2 to 3.
        val withToday = buildDailyCatalogSummary(
            entries,
            progress + ("dsn-20261228-knight-long-thermo-1" to solvedNote("dsn-20261228-knight-long-thermo-1", solvedDate = "2026-12-28")),
        )
        assertEquals(3, withToday.streaks.currentStreak)
        assertEquals(4, withToday.streaks.bestStreak)
    }

    @Test
    fun legacyUntimestampedSolvesCountAsOnTimeInBothSummaryBuilders() {
        val dec26 = entry("dsn-20261226-knight-long-thermo-1")
        val dec27 = entry("dsn-20261227-knight-long-thermo-1")
        val dec28 = entry("dsn-20261228-knight-long-thermo-1")
        val progress = mapOf(
            // Legacy solve (solvedDate = null) counts as on-time.
            dec26.id to solvedNote(dec26.id, solvedDate = null),
            // Catch-up solve on Dec 27 (solved on Dec 28) does NOT count as on-time.
            dec27.id to solvedNote(dec27.id, solvedDate = "2026-12-28"),
            // Same-day solve on Dec 28 counts as on-time.
            dec28.id to solvedNote(dec28.id, solvedDate = "2026-12-28"),
        )
        // Dec 26 (legacy active -> 1) -> Dec 27 (catch-up only, missed -> 0) -> Dec 28 (active -> 1).
        val direct = buildDailyCatalogSummary(listOf(dec26, dec27, dec28), progress)
        assertEquals(1, direct.streaks.currentStreak)
        assertEquals(1, direct.streaks.bestStreak)

        val manifest = DailyManifest(
            version = 1,
            updatedAt = "2026-12-28T00:00:00Z",
            days = listOf(
                DailyManifestEntry("2026-12-28", 1),
                DailyManifestEntry("2026-12-27", 1),
                DailyManifestEntry("2026-12-26", 1),
            ),
        )
        val loaded = mapOf(
            "2026-12-28" to DailyDayIndex(1, "2026-12-28", "2026-12-28T00:00:00Z", listOf(dec28)),
            "2026-12-27" to DailyDayIndex(1, "2026-12-27", "2026-12-27T00:00:00Z", listOf(dec27)),
            "2026-12-26" to DailyDayIndex(1, "2026-12-26", "2026-12-26T00:00:00Z", listOf(dec26)),
        )
        val fromManifest = buildDailyCatalogSummaryFromManifest(manifest, loaded, progress)
        assertEquals(1, fromManifest.streaks.currentStreak)
        assertEquals(1, fromManifest.streaks.bestStreak)
        assertEquals(3, fromManifest.streaks.totalSolved)
    }
}

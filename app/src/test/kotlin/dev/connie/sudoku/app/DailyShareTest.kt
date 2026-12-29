package dev.connie.sudoku.app

import dev.connie.sudoku.catalog.CatalogEntry
import dev.connie.sudoku.progress.ProgressGlance
import dev.connie.sudoku.progress.ProgressStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DailyShareTest {
    private data class Spec(
        val title: String,
        val difficulty: Int,
        val solved: Boolean = true,
        val elapsedMs: Long = 60_000L,
    )

    private fun group(day: ReleaseDay, specs: List<Spec>, total: Int = specs.size): DailyReleaseGroup {
        val items = specs.mapIndexed { index, spec ->
            val id = "dsn-${day.iso().replace("-", "")}-p$index"
            DailyPuzzleItem(
                entry = CatalogEntry(
                    id = id,
                    title = spec.title,
                    source = "generated",
                    tags = listOf("designed"),
                    updatedAt = day.iso(),
                    difficulty = spec.difficulty,
                ),
                releaseDay = day,
                difficulty = actualDifficulty(
                    CatalogEntry(id = id, title = spec.title, difficulty = spec.difficulty),
                ),
                ruleChips = emptyList(),
                recipeKey = RECIPE_OTHER,
                progress = ProgressGlance(
                    status = if (spec.solved) ProgressStatus.Completed else ProgressStatus.NotStarted,
                    elapsedMillis = spec.elapsedMs,
                ),
                cached = true,
            )
        }
        val solvedItems = items.filter { it.solved }
        return DailyReleaseGroup(
            day = day,
            puzzles = items,
            solvedCount = solvedItems.size,
            totalCount = total,
            medal = dailyMedalFor(solvedItems.map { it.difficulty }),
            fullClear = items.isNotEmpty() && solvedItems.size >= items.size,
        )
    }

    @Test
    fun goldDayListsSolvedPuzzlesHardestFirstWithTimes() {
        val g = group(
            ReleaseDay(2026, 12, 29),
            listOf(
                Spec("Alpine Clockwork", difficulty = 2, elapsedMs = 4 * 60_000L + 5_000L),
                Spec("Laurel Cove", difficulty = 3, elapsedMs = 7 * 60_000L + 30_000L),
                Spec("Heather Banner", difficulty = 4, elapsedMs = 13 * 60_000L + 42_000L),
                Spec("Secret Kettle", difficulty = 5, elapsedMs = 16 * 60_000L + 42_000L),
                Spec("Unsolved One", difficulty = 5, solved = false),
            ),
            total = 15,
        )
        assertEquals(DailyMedal.GOLD, g.medal)
        assertEquals(
            """
            Daily Variant Sudoku · Dec 29, 2026
            🥇 Gold · 4/15 solved

            🟧 Chewy · Secret Kettle · 16:42
            🟨 Tricky · Heather Banner · 13:42
            🟦 Moderate · Laurel Cove · 07:30
            🟩 Breezy · Alpine Clockwork · 04:05
            """.trimIndent(),
            formatDailyShareText(g),
        )
    }

    @Test
    fun moreThanFiveSolvedKeepsTheFiveHardestAndCountsTheRest() {
        val g = group(
            ReleaseDay(2026, 12, 28),
            listOf(
                Spec("Breezy A", difficulty = 1, elapsedMs = 120_000L),
                Spec("Breezy B", difficulty = 2, elapsedMs = 180_000L),
                Spec("Moderate A", difficulty = 3, elapsedMs = 240_000L),
                Spec("Moderate B", difficulty = 3, elapsedMs = 600_000L),
                Spec("Tricky A", difficulty = 4, elapsedMs = 300_000L),
                Spec("Chewy A", difficulty = 5, elapsedMs = 900_000L),
                Spec("Chewy B", difficulty = 5, elapsedMs = 1_200_000L),
                Spec("Not Yet", difficulty = 2, solved = false),
            ),
            total = 15,
        )
        val text = formatDailyShareText(g)
        assertEquals(
            """
            Daily Variant Sudoku · Dec 28, 2026
            🥇 Gold · 7/15 solved

            🟧 Chewy · Chewy A · 15:00
            🟧 Chewy · Chewy B · 20:00
            🟨 Tricky · Tricky A · 05:00
            🟦 Moderate · Moderate A · 04:00
            🟦 Moderate · Moderate B · 10:00
            +2 more
            """.trimIndent(),
            text,
        )
        assertFalse(text.contains("Breezy A"))
        assertFalse(text.contains("Breezy B"))
    }

    @Test
    fun underThreeSolvedShowsCountWithoutMedal() {
        val g = group(
            ReleaseDay(2026, 12, 27),
            listOf(
                Spec("Quiet Pond", difficulty = 2, elapsedMs = 90_000L),
                Spec("Amber Gate", difficulty = 4, elapsedMs = 200_000L),
                Spec("Later", difficulty = 3, solved = false),
            ),
            total = 15,
        )
        assertEquals(DailyMedal.NONE, g.medal)
        val text = formatDailyShareText(g)
        assertEquals(
            """
            Daily Variant Sudoku · Dec 27, 2026
            2/15 solved

            🟨 Tricky · Amber Gate · 03:20
            🟩 Breezy · Quiet Pond · 01:30
            """.trimIndent(),
            text,
        )
        assertFalse(text.contains("🥇"))
        assertFalse(text.contains("🥈"))
        assertFalse(text.contains("🥉"))
    }

    @Test
    fun silverAndBronzeMedalLines() {
        val silver = group(
            ReleaseDay(2026, 12, 26),
            listOf(
                Spec("One", difficulty = 2),
                Spec("Two", difficulty = 2),
                Spec("Three", difficulty = 3),
                Spec("Not Yet", difficulty = 2, solved = false),
            ),
            total = 15,
        )
        assertEquals(DailyMedal.SILVER, silver.medal)
        assertEquals("🥈 Silver · 3/15 solved", formatDailyShareText(silver).lines()[1])

        val bronze = group(
            ReleaseDay(2026, 12, 25),
            listOf(
                Spec("One", difficulty = 1),
                Spec("Two", difficulty = 2),
                Spec("Three", difficulty = 2),
                Spec("Not Yet", difficulty = 2, solved = false),
            ),
            total = 15,
        )
        assertEquals(DailyMedal.BRONZE, bronze.medal)
        assertEquals("🥉 Bronze · 3/15 solved", formatDailyShareText(bronze).lines()[1])
    }

    @Test
    fun zeroElapsedOmitsTheTime() {
        val g = group(
            ReleaseDay(2026, 12, 24),
            listOf(Spec("No Clock", difficulty = 3, elapsedMs = 0L)),
            total = 15,
        )
        val text = formatDailyShareText(g)
        assertEquals(
            """
            Daily Variant Sudoku · Dec 24, 2026
            1/15 solved

            🟦 Moderate · No Clock
            """.trimIndent(),
            text,
        )
    }

    @Test
    fun fullClearNotesTheClear() {
        val g = group(
            ReleaseDay(2026, 12, 23),
            listOf(
                Spec("A", difficulty = 2, elapsedMs = 60_000L),
                Spec("B", difficulty = 3, elapsedMs = 60_000L),
                Spec("C", difficulty = 5, elapsedMs = 60_000L),
            ),
        )
        assertTrue(g.fullClear)
        assertEquals("🥇 Gold · 3/3 solved · ✨ Full Clear", formatDailyShareText(g).lines()[1])
    }

    @Test
    fun sameTierTieBreaksByFasterTimeThenUnrecordedTimeLast() {
        val g = group(
            ReleaseDay(2026, 12, 22),
            listOf(
                Spec("Slow Chewy", difficulty = 5, elapsedMs = 1_200_000L),
                Spec("No Clock Chewy", difficulty = 5, elapsedMs = 0L),
                Spec("Fast Chewy", difficulty = 5, elapsedMs = 600_000L),
                Spec("Zed Tricky", difficulty = 4, elapsedMs = 300_000L),
                Spec("Alpha Tricky", difficulty = 4, elapsedMs = 300_000L),
                Spec("Negative Clock", difficulty = 5, elapsedMs = -1L),
                Spec("Not Yet", difficulty = 2, solved = false),
            ),
            total = 15,
        )
        assertEquals(
            """
            Daily Variant Sudoku · Dec 22, 2026
            🥇 Gold · 6/15 solved

            🟧 Chewy · Fast Chewy · 10:00
            🟧 Chewy · Slow Chewy · 20:00
            🟧 Chewy · Negative Clock
            🟧 Chewy · No Clock Chewy
            🟨 Tricky · Alpha Tricky · 05:00
            +1 more
            """.trimIndent(),
            formatDailyShareText(g),
        )
    }

    @Test
    fun shareTextHasNoWebLink() {
        val g = group(
            ReleaseDay(2026, 12, 29),
            listOf(
                Spec("Alpine Clockwork", difficulty = 2, elapsedMs = 245_000L),
                Spec("Laurel Cove", difficulty = 3, elapsedMs = 450_000L),
                Spec("Secret Kettle", difficulty = 5, elapsedMs = 1_002_000L),
            ),
            total = 15,
        )
        val text = formatDailyShareText(g)
        assertFalse(text.contains("http"))
        assertFalse(text.contains("sudoku.connieh.com"))
        assertFalse(text.endsWith("\n"))
        assertEquals("🟩 Breezy · Alpine Clockwork · 04:05", text.lines().last())
    }
}

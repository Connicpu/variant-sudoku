package dev.connie.sudoku.generator

import dev.connie.sudoku.engine.load
import dev.connie.sudoku.grid.Grid
import dev.connie.sudoku.model.*
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ScorerTest {
    private val nine = Puzzle(id = "n", title = "n", rows = 9, cols = 9, digits = (1..9).toList(), boxRows = 3, boxCols = 3, constraints = listOf(RowsSpec(), ColumnsSpec(), BoxesSpec()))
    private val grid: Grid = nine.load().grid
    private val profile = Difficulty.Easy

    private fun place(cell: Int) = Step(1, StepKind.Placement, cell, listOf(1), setOf(Source.House))
    /** Builds a plain log from placements per beat. Cells are row-major indices. */
    private fun log(vararg beats: List<Int>, rounds: Int = beats.size, givens: Int = 30): SolveLog {
        val total = beats.sumOf { it.size }
        val board = List(81) { 1 }
        check(givens + total <= 81)
        return SolveLog(beats.mapIndexed { i, cells -> Beat(i + 1, (i + 1)..(i + 1), cells.map(::place), (0 until 81).toSet()) }, true, rounds, board.take(givens + total) + List(81 - givens - total) { EMPTY }, listOf(AhaStep(1, 1, 0, setOf(Source.Clue("a"), Source.Clue("b")))), emptyMap(), false)
    }
    private fun check(number: Int, l: SolveLog, givens: List<GivenUse> = emptyList()) = Scorer.evaluate(l, grid, emptyList(), givens, profile).single { it.number == number }

    @Test
    fun breakInIsOneToSixDigitsEarlyInAtMostTwoBoxes() {
        assertTrue(check(3, log(listOf(0, 1, 2), listOf(40), listOf(80), listOf(30))).passed)
        assertTrue(check(3, log(listOf(0, 1, 4), listOf(40), listOf(80), listOf(30))).passed)
        assertTrue(check(3, log(listOf(0), listOf(40, 41), listOf(80), listOf(30))).passed, "one digit is enough at Easy")
        val strict = Scorer.evaluate(log(listOf(0, 1), listOf(40), listOf(80), listOf(30)), grid, emptyList(), emptyList(), profile.copy(breakInMin = 3)).single { it.number == 3 }
        assertEquals("break-in: too few digits", strict.reason)
        assertEquals("break-in: late", check(3, log(emptyList(), emptyList(), listOf(0, 1, 2), listOf(3))).reason)
        assertEquals("break-in: spread out", check(3, log(listOf(0, 40, 80), listOf(41), listOf(30), listOf(31))).reason)
        assertEquals("break-in: too many digits", check(3, log((0..6).map { it * 9 }, listOf(40), listOf(41), listOf(42))).reason)
        val alongClue = Scorer.evaluate(log(listOf(0, 40, 80), listOf(41)), grid, listOf(setOf(0, 40, 80)), emptyList(), profile).single { it.number == 3 }
        assertTrue(alongClue.passed)
    }

    @Test
    fun twoIdleBeatsInARowAreAStall() {
        assertTrue(check(4, log(listOf(0), emptyList(), listOf(1), emptyList(), listOf(2))).passed)
        assertEquals("flow: stall", check(4, log(listOf(0), emptyList(), emptyList(), listOf(1))).reason)
    }

    @Test
    fun floodsAreAllowedOnlyForCleanup() {
        val big = (40 until 65).toList()
        assertEquals("flow: flood", check(4, log(listOf(80), big, givens = 20)).reason)
        assertTrue(check(4, log(listOf(80), big, givens = 50)).passed)
    }

    @Test
    fun oneBoxMayNotHogTheSolve() {
        assertEquals("hogging: box run", check(5, log(listOf(0), listOf(1), listOf(2), listOf(9), listOf(40), listOf(50))).reason)
        assertEquals("hogging: box share", check(5, log(listOf(0, 1, 40), listOf(2, 9, 80), listOf(30), listOf(31), listOf(60), listOf(70))).reason)
        assertTrue(check(5, log(listOf(0), listOf(40), listOf(80), listOf(30), listOf(60), listOf(4))).passed)
    }

    @Test
    fun bandIsThreeToSevenAndAhaIsABonusAtEasy() {
        assertEquals("band: too short", check(7, log(listOf(0), listOf(1), rounds = 2)).reason)
        assertEquals("band: too long", check(7, log(listOf(0), listOf(1), rounds = 8)).reason)
        assertTrue(check(7, log(listOf(0), listOf(1), rounds = 3)).passed)
        assertTrue(check(7, log(listOf(0), listOf(1), rounds = 7)).passed)
        val noAha = log(listOf(0)).copy(aha = emptyList())
        assertTrue(check(6, noAha).passed, "aha is a bonus at Easy")
        val strict = Scorer.evaluate(noAha, grid, emptyList(), emptyList(), profile.copy(minAha = 1)).single { it.number == 6 }
        assertEquals("aha: none", strict.reason)
    }

    @Test
    fun givensUsedLateFailTheCeilingAndCostMore() {
        val l = log(listOf(0), listOf(1), listOf(2), listOf(3))
        assertTrue(check(8, l, listOf(GivenUse(5, "r1c6", 1, 3, 0.5))).passed)
        assertFalse(check(8, l, listOf(GivenUse(5, "r1c6", 1, 4, 0.75))).passed)
        assertTrue(Scorer.givenCost(6, 1, fog = false) > Scorer.givenCost(2, 1, fog = false))
        assertEquals(4.0, Scorer.givenCost(3, 3, fog = true))
    }

    @Test
    fun scoringAGeneratedPuzzleGivesEightChecksAndADesignRecord() {
        val generated = Generator(Recipes.all.first(), 100).generate("score-test", "Score test")!!
        val report = Scorer.score(generated.puzzle.load())
        assertEquals((1..9).toList(), report.checks.map { it.number })
        assertTrue(report.checks.first().passed)
        assertEquals(generated.puzzle.givens.size, report.givens.size)
        val text = DesignReport.write("score-test", generated.puzzle.load().grid, report)
        assertTrue("\"totalGivenLateness\"" in text && "\"checks\"" in text && "\"log\"" in text)
    }

    @Test
    fun pruningRemovesAnExtraGivenAndStaysSolved() {
        val generated = Generator(Recipes.all.first(), 100).generate("prune-test", "Prune test")!!
        val puzzle = generated.puzzle
        val grid = puzzle.load().grid
        val extra = (0 until 81).first { grid.cellOf(it).toAddress() !in puzzle.givens }
        val padded = puzzle.copy(givens = puzzle.givens + (grid.cellOf(extra).toAddress() to puzzle.solution!![extra]))
        val pruned = Scorer.prune(padded)
        assertTrue(pruned.removed.isNotEmpty())
        assertTrue(pruned.puzzle.givens.size < padded.givens.size)
        assertTrue(TracedSolver.solve(pruned.puzzle.load()).solved)
    }
}

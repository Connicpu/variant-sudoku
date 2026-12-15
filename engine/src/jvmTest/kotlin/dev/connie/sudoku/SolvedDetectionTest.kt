package dev.connie.sudoku

import dev.connie.sudoku.engine.load
import dev.connie.sudoku.model.EMPTY
import dev.connie.sudoku.progress.ProgressFiles
import dev.connie.sudoku.progress.ProgressStatus
import dev.connie.sudoku.progress.isSolved
import dev.connie.sudoku.samples.SamplePuzzles
import dev.connie.sudoku.state.PlayState
import org.junit.jupiter.api.Test
import java.nio.file.Files
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SolvedDetectionTest {
    @Test
    fun aKnownSolutionMatchesCellForCellAndAOneCellChangeDoesNot() {
        for (puzzle in SamplePuzzles.all) {
            val solution = puzzle.solution ?: continue
            val loaded = puzzle.load()
            assertTrue(PlayState.start(puzzle).copy(values = solution).isSolved(loaded), puzzle.id)
            val changed = solution.toMutableList()
            val index = changed.indexOfFirst { it != EMPTY }
            changed[index] = puzzle.digits.first { it != changed[index] }
            assertFalse(PlayState.start(puzzle).copy(values = changed).isSolved(loaded), puzzle.id)
        }
    }

    @Test
    fun fillingTheLastCorrectCellSolvesTheFourByFour() {
        val puzzle = SamplePuzzles.byId("classic-4")
        val loaded = puzzle.load()
        var play = PlayState.start(puzzle)
        assertFalse(play.isSolved(loaded))
        assertTrue(loaded.validate(play.valueArray()).isEmpty(), "an unfinished legal grid reports no conflicts")
        puzzle.solution!!.forEachIndexed { index, digit ->
            if (digit != EMPTY && !loaded.isGiven(index)) {
                play = play.enterDigit(loaded, index, digit)
            }
        }
        assertEquals(puzzle.solution, play.values)
        assertTrue(play.isSolved(loaded))
    }

    @Test
    fun withoutAStoredSolutionTheFullGridHasToSatisfyTheRules() {
        val known = SamplePuzzles.byId("classic-4")
        val puzzle = known.copy(id = "classic-4-open", solution = null)
        assertNull(puzzle.solution)
        val loaded = puzzle.load()
        var play = PlayState.start(puzzle)
        assertFalse(play.isSolved(loaded))
        known.solution!!.forEachIndexed { index, digit ->
            if (!loaded.isGiven(index)) play = play.enterDigit(loaded, index, digit)
        }
        assertTrue(play.isSolved(loaded))

        val open = play.values.toMutableList().also { it[2] = EMPTY }
        assertFalse(play.copy(values = open).isSolved(loaded))

        val broken = play.values.toMutableList().also { it[0] = 2; it[1] = 1 }
        assertTrue(loaded.validate(broken.toIntArray()).isNotEmpty())
        assertFalse(play.copy(values = broken).isSolved(loaded))
    }

    @Test
    fun aFullGridThatBreaksNoRuleIsStillWrongWhenItDiffersFromTheStoredSolution() {
        val known = SamplePuzzles.byId("classic-4")
        val puzzle = known.copy(constraints = emptyList())
        val other = known.solution!!.toMutableList().also { it[0] = 2; it[1] = 1 }
        val loaded = puzzle.load()
        assertTrue(loaded.validate(other.toIntArray()).isEmpty())
        assertFalse(PlayState.start(puzzle).copy(values = other).isSolved(loaded))
        assertTrue(PlayState.start(puzzle).copy(values = known.solution!!).isSolved(loaded))
    }

    @Test
    fun emptyCellsInAStoredSolutionHaveToStayEmpty() {
        val puzzle = SamplePuzzles.byId("classic-4")
        val solution = puzzle.solution!!.toMutableList().also { it[2] = EMPTY }
        val partial = puzzle.copy(solution = solution)
        val loaded = partial.load()
        assertTrue(PlayState.start(partial).copy(values = solution).isSolved(loaded))
        val filled = solution.toMutableList().also { it[2] = 3 }
        assertFalse(PlayState.start(partial).copy(values = filled).isSolved(loaded))
        assertTrue(loaded.validate(filled.toIntArray()).isEmpty())
    }

    @Test
    fun aShortValueListIsNotSolved() {
        val puzzle = SamplePuzzles.byId("classic-4")
        assertFalse(PlayState.start(puzzle).copy(values = listOf(1, 2, 3)).isSolved(puzzle.load()))
    }

    @Test
    fun classicNineHasNoStoredSolutionSoAnUnfinishedGridIsNotSolved() {
        val puzzle = SamplePuzzles.byId("classic-9")
        assertNull(puzzle.solution)
        val loaded = puzzle.load()
        val started = PlayState.start(puzzle)
        assertTrue(loaded.validate(started.valueArray()).isEmpty())
        assertFalse(started.isSolved(loaded))
        val filled = List(puzzle.cellCount) { 1 }
        assertFalse(PlayState.start(puzzle).copy(values = filled).isSolved(loaded))
    }

    @Test
    fun theSavedCompletedMarkStaysAfterTheBoardIsCleared() {
        val puzzle = SamplePuzzles.byId("classic-4")
        val loaded = puzzle.load()
        val solved = PlayState.start(puzzle).copy(values = puzzle.solution!!)
        val dir = Files.createTempDirectory("solved-mark").toFile()
        ProgressFiles.write(dir, puzzle, solved, solvedNow = solved.isSolved(loaded))
        assertEquals(ProgressStatus.Completed, ProgressFiles.status(dir, puzzle))
        val fresh = PlayState.start(puzzle)
        assertFalse(fresh.isSolved(loaded))
        ProgressFiles.write(dir, puzzle, fresh, solvedNow = fresh.isSolved(loaded))
        assertEquals(ProgressStatus.Completed, ProgressFiles.status(dir, puzzle))
    }
}

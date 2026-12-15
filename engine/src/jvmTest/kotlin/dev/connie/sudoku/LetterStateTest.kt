package dev.connie.sudoku

import dev.connie.sudoku.engine.load
import dev.connie.sudoku.io.PuzzleJson
import dev.connie.sudoku.model.AntiKingSpec
import dev.connie.sudoku.model.EMPTY
import dev.connie.sudoku.model.Puzzle
import dev.connie.sudoku.progress.ProgressFiles
import dev.connie.sudoku.progress.hasWork
import dev.connie.sudoku.progress.isSolved
import dev.connie.sudoku.samples.SamplePuzzles
import dev.connie.sudoku.state.PlayState
import org.junit.jupiter.api.Test
import java.nio.file.Files
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LetterStateTest {
    private val a = 1
    private val b = 2

    @Test
    fun lettersToggleUndoAndStartThePuzzleWithoutSolvingIt() {
        val puzzle = SamplePuzzles.byId("classic-4")
        val loaded = puzzle.load()
        val started = PlayState.start(puzzle)
        val placed = started.enterSelectionLetter(loaded, listOf(0), a)
        assertEquals(a, placed.letters[0])
        assertTrue(placed.hasWork(puzzle))
        assertFalse(placed.isSolved(loaded))
        val cleared = placed.enterSelectionLetter(loaded, listOf(0), a)
        assertEquals(EMPTY, cleared.letters[0])
        assertFalse(cleared.hasWork(puzzle))
        val undone = placed.undo()
        assertEquals(EMPTY, undone.letters[0])
        assertEquals(a, undone.redo().letters[0])
        val withDigit = placed.enterDigit(loaded, 2, 3)
        assertEquals(3, withDigit.values[2])
        assertEquals(a, withDigit.letters[0])
        assertTrue(withDigit.hasWork(puzzle))
    }

    @Test
    fun theSameLetterConflictsInAHouseButNotWithADigit() {
        val puzzle = SamplePuzzles.byId("classic-9").copy(constraints = Puzzle.classicHouses() + AntiKingSpec(digits = listOf(9)))
        val loaded = puzzle.load()
        val row = PlayState.start(puzzle).enterSelectionLetter(loaded, listOf(0), a).enterSelectionLetter(loaded, listOf(1), a)
        assertEquals(setOf(0, 1), row.conflictingLetterCells(loaded))
        val diagonal = PlayState.start(puzzle)
            .enterSelectionLetter(loaded, listOf(20), b)
            .enterSelectionLetter(loaded, listOf(30), b)
        assertTrue(20 in diagonal.conflictingLetterCells(loaded))
        assertTrue(30 in diagonal.conflictingLetterCells(loaded))
        val mixed = PlayState.start(puzzle).enterDigit(loaded, 0, 1).enterSelectionLetter(loaded, listOf(1), a)
        assertTrue(mixed.conflictingLetterCells(loaded).isEmpty())
        assertTrue(loaded.validate(mixed.valueArray()).isEmpty())
    }

    @Test
    fun lettersRoundTripThroughASaveAndClear() {
        val puzzle = SamplePuzzles.byId("classic-4")
        val loaded = puzzle.load()
        val marked = PlayState.start(puzzle)
            .enterSelectionLetter(loaded, listOf(0), a)
            .toggleLetterCenter(loaded, listOf(6), b)
        val restored = PuzzleJson.decodeState(PuzzleJson.encode(marked))
        assertEquals(a, restored.letters[0])
        assertEquals(listOf(b), restored.letterCenters[6])
        val dir = Files.createTempDirectory("letters").toFile()
        ProgressFiles.write(dir, puzzle, marked, solvedNow = false)
        assertEquals(a, ProgressFiles.read(dir, puzzle)?.state?.letters?.get(0))
        val cleared = marked.clearPlacedLetters(loaded, listOf(0)).clearLetterCenters(loaded, listOf(6))
        assertEquals(EMPTY, cleared.letters[0])
        assertTrue(cleared.letterCenters[6].isEmpty())
        assertEquals(a, cleared.undo().undo().letters[0])
    }
}

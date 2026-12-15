package dev.connie.sudoku

import dev.connie.sudoku.engine.load
import dev.connie.sudoku.model.EMPTY
import dev.connie.sudoku.model.Fog
import dev.connie.sudoku.model.FogTrigger
import dev.connie.sudoku.model.Puzzle
import dev.connie.sudoku.samples.SamplePuzzles
import dev.connie.sudoku.state.PlayState
import dev.connie.sudoku.state.cellsHoldingDigit
import dev.connie.sudoku.state.digitExhausted
import dev.connie.sudoku.state.selectionAfterDoubleTap
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * A given under fog must not show through anything the board draws: conflicts,
 * red pencil marks, same-digit highlighting, double-tap selection, or the digit keys.
 * Once fog lifts from the cell, it counts again.
 */
class FogVisibilityTest {
    /** A valid solved grid: row r, column c holds (3r + r/3 + c) mod 9 + 1. */
    private val solution = List(81) { index -> val r = index / 9; val c = index % 9; (r * 3 + r / 3 + c) % 9 + 1 }
    private val base = SamplePuzzles.byId("classic-9").copy(givens = emptyMap(), solution = solution)

    /** Box 1 is lit. r1c5 holds a hidden given. A correct digit in r1c4 reveals r1c4 and r1c5. */
    private fun fogPuzzle(): Puzzle {
        val grid = base.load().grid
        val hidden = grid.indexOf("r1c5")
        return base.copy(
            id = "fog-visibility",
            givens = mapOf("r1c5" to solution[hidden]),
            fog = Fog(
                lights = listOf("r1c1", "r1c2", "r1c3", "r2c1", "r2c2", "r2c3", "r3c1", "r3c2", "r3c3"),
                triggers = listOf(FogTrigger(cells = listOf("r1c4"), reveal = listOf("r1c4", "r1c5"))),
            ),
        )
    }

    private fun digitAt(puzzle: Puzzle, address: String): Int =
        puzzle.solution!![puzzle.load().grid.indexOf(address)]

    @Test
    fun aHiddenGivenReadsAsEmptyOnTheVisibleBoard() {
        val puzzle = fogPuzzle()
        val loaded = puzzle.load()
        val play = PlayState.start(puzzle)
        val hidden = loaded.grid.indexOf("r1c5")
        assertTrue(loaded.isGiven(hidden))
        assertFalse(play.showsCell(puzzle, hidden))
        assertEquals(digitAt(puzzle, "r1c5"), play.values[hidden])
        assertEquals(EMPTY, play.visibleValues(puzzle)[hidden])
        assertEquals(EMPTY, play.shownValues(loaded)[hidden])
    }

    @Test
    fun aHiddenGivenDoesNotMakeAConflict() {
        val puzzle = fogPuzzle()
        val loaded = puzzle.load()
        val seven = digitAt(puzzle, "r1c5")
        val play = PlayState.start(puzzle).enterDigit(loaded, loaded.grid.indexOf("r1c1"), seven)
        assertTrue(loaded.validate(play.valueArray()).isNotEmpty(), "the full board does clash")
        assertTrue(loaded.validate(play.visibleValues(puzzle).toIntArray()).isEmpty())
    }

    @Test
    fun aHiddenGivenDoesNotTurnPencilMarksRed() {
        val puzzle = fogPuzzle()
        val loaded = puzzle.load()
        val seven = digitAt(puzzle, "r1c5")
        val play = PlayState.start(puzzle)
            .toggleMarks(loaded, listOf(loaded.grid.indexOf("r1c1")), seven, corner = false)
            .toggleMarks(loaded, listOf(loaded.grid.indexOf("r1c3")), seven, corner = true)
        for (address in listOf("r1c1", "r1c3")) {
            val index = loaded.grid.indexOf(address)
            assertTrue(seven in loaded.ruledOutCenterDigits(play.values)[index], "full board rules $address out")
            assertFalse(seven in loaded.ruledOutCenterDigits(play.visibleValues(puzzle))[index], address)
        }
    }

    @Test
    fun doubleTapAndSameDigitSkipAHiddenGiven() {
        val puzzle = fogPuzzle()
        val loaded = puzzle.load()
        val grid = loaded.grid
        val seven = digitAt(puzzle, "r1c5")
        // A box-1 cell outside row 1 and column 5 can hold the same digit without a clash.
        val tapped = listOf("r2c1", "r2c2", "r2c3", "r3c1", "r3c2", "r3c3")
            .map { grid.indexOf(it) }
            .first { solution[it] != seven }
        val play = PlayState.start(puzzle).enterDigit(loaded, tapped, seven)
        val hidden = grid.indexOf("r1c5")
        assertTrue(hidden in selectionAfterDoubleTap(play.values, tapped))
        val board = play.visibleValues(puzzle)
        assertEquals(setOf(tapped), selectionAfterDoubleTap(board, tapped))
        assertEquals(setOf(tapped), cellsHoldingDigit(board, seven))
        assertFalse(hidden in loaded.selectionSeen(setOf(tapped), board, play.letters) { play.showsCell(puzzle, it) })
        // Selecting the fogged cell tints what an empty cell would, not the cells its 7 sees.
        val asEmpty = loaded.selectionSeen(setOf(hidden), List(81) { EMPTY }, play.letters) { play.showsCell(puzzle, it) }
        assertEquals(asEmpty, loaded.selectionSeen(setOf(hidden), board, play.letters) { play.showsCell(puzzle, it) })
    }

    @Test
    fun digitKeysIgnoreAHiddenGivenButCountDigitsTypedUnderFog() {
        val puzzle = fogPuzzle()
        val loaded = puzzle.load()
        val seven = digitAt(puzzle, "r1c5")
        val target = mapOf(seven to 1)
        val play = PlayState.start(puzzle)
        assertTrue(digitExhausted(play.values, seven, target))
        assertFalse(digitExhausted(play.shownValues(loaded), seven, target))
        val fogged = loaded.grid.indexOf("r9c9")
        val typed = play.enterDigit(loaded, fogged, seven)
        assertFalse(typed.showsCell(puzzle, fogged))
        assertEquals(seven, typed.shownValues(loaded)[fogged])
        assertEquals(EMPTY, typed.visibleValues(puzzle)[fogged])
    }

    @Test
    fun aRevealedGivenCountsAgain() {
        val puzzle = fogPuzzle()
        val loaded = puzzle.load()
        val grid = loaded.grid
        val seven = digitAt(puzzle, "r1c5")
        val hidden = grid.indexOf("r1c5")
        val play = PlayState.start(puzzle)
            .enterDigit(loaded, grid.indexOf("r1c1"), seven)
            .enterDigit(loaded, grid.indexOf("r1c4"), digitAt(puzzle, "r1c4"))
        assertTrue(play.showsCell(puzzle, hidden))
        val board = play.visibleValues(puzzle)
        assertEquals(seven, board[hidden])
        assertEquals(play.shownValues(loaded)[hidden], seven)
        assertTrue(loaded.validate(board.toIntArray()).isNotEmpty())
        assertTrue(hidden in cellsHoldingDigit(board, seven))
    }

    @Test
    fun withoutFogTheVisibleBoardIsTheBoard() {
        val loaded = base.load()
        val play = PlayState.start(base)
        assertSame(play.values, play.visibleValues(base))
        assertSame(play.values, play.shownValues(loaded))
    }
}

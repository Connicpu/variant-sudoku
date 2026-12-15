package dev.connie.sudoku

import dev.connie.sudoku.engine.load
import dev.connie.sudoku.model.EMPTY
import dev.connie.sudoku.samples.SamplePuzzles
import dev.connie.sudoku.state.PlayState
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SelectionDigitTest {
    @Test
    fun oneCellPerBoxPlacesTheDigit() {
        val puzzle = SamplePuzzles.byId("classic-4")
        val loaded = puzzle.load()
        val cells = listOf(at(1, 0), at(0, 2), at(2, 1), at(3, 2))
        val before = PlayState.start(puzzle)
        val placed = before.enterSelectionDigit(loaded, cells, 3)
        cells.forEach { assertEquals(3, placed.values[it]) }
        assertTrue(cells.all { placed.cornerMarks[it].isEmpty() })
        val sameRow = listOf(at(1, 0), at(1, 2))
        val across = before.enterSelectionDigit(loaded, sameRow, 2)
        assertEquals(2, across.values[at(1, 0)])
        assertEquals(2, across.values[at(1, 2)])
        assertTrue(across.cornerMarks[at(1, 0)].isEmpty())
    }

    @Test
    fun twoCellsInOneBoxToggleCornerMarks() {
        val puzzle = SamplePuzzles.byId("classic-4")
        val loaded = puzzle.load()
        val cells = listOf(at(0, 2), at(1, 2))
        val marked = PlayState.start(puzzle).enterSelectionDigit(loaded, cells, 1)
        assertEquals(EMPTY, marked.values[at(0, 2)])
        assertEquals(EMPTY, marked.values[at(1, 2)])
        assertEquals(listOf(1), marked.cornerMarks[at(0, 2)])
        assertEquals(listOf(1), marked.cornerMarks[at(1, 2)])
        val cleared = marked.clearSelection(loaded, cells)
        assertTrue(cleared.cornerMarks[at(0, 2)].isEmpty())
        assertTrue(cleared.cornerMarks[at(1, 2)].isEmpty())
        assertEquals(marked.cornerMarks, cleared.undo().cornerMarks)
        assertEquals(1, cleared.undo.size - marked.undo.size)
    }

    @Test
    fun irregularRegionsDecideTheSplit() {
        val puzzle = SamplePuzzles.byId("irregular-4")
        val loaded = puzzle.load()
        val differentRegionsSameBox = listOf(at(0, 1), at(1, 0))
        val placed = PlayState.start(puzzle).enterSelectionDigit(loaded, differentRegionsSameBox, 2)
        assertEquals(2, placed.values[at(0, 1)])
        assertEquals(2, placed.values[at(1, 0)])
        assertTrue(placed.cornerMarks[at(0, 1)].isEmpty())
        val sameRegion = listOf(at(0, 1), at(2, 1))
        val marked = PlayState.start(puzzle).enterSelectionDigit(loaded, sameRegion, 3)
        assertEquals(EMPTY, marked.values[at(0, 1)])
        assertEquals(EMPTY, marked.values[at(2, 1)])
        assertEquals(listOf(3), marked.cornerMarks[at(0, 1)])
        assertEquals(listOf(3), marked.cornerMarks[at(2, 1)])
    }

    @Test
    fun givensAreSkipped() {
        val puzzle = SamplePuzzles.byId("classic-4")
        val loaded = puzzle.load()
        val given = at(0, 0)
        val otherBox = at(0, 2)
        val before = PlayState.start(puzzle)
        val placed = before.enterSelectionDigit(loaded, listOf(given, otherBox), 3)
        assertEquals(1, placed.values[given])
        assertEquals(3, placed.values[otherBox])
        assertTrue(placed.cornerMarks[otherBox].isEmpty())
        val sameBox = at(1, 0)
        val marked = before.enterSelectionDigit(loaded, listOf(given, sameBox), 3)
        assertEquals(before.values, marked.values)
        assertEquals(listOf(3), marked.cornerMarks[sameBox])
        assertTrue(marked.cornerMarks[given].isEmpty())
    }

    @Test
    fun placingAndClearingAreEachOneUndoStep() {
        val puzzle = SamplePuzzles.byId("classic-4")
        val loaded = puzzle.load()
        val cells = listOf(at(1, 0), at(0, 2), at(2, 1), at(3, 2))
        val before = PlayState.start(puzzle)
        val placed = before.enterSelectionDigit(loaded, cells, 3)
        assertEquals(1, placed.undo.size - before.undo.size)
        assertEquals(before.values, placed.undo().values)
        val cleared = placed.clearSelection(loaded, cells)
        cells.forEach { assertEquals(EMPTY, cleared.values[it]) }
        assertEquals(1, cleared.undo.size - placed.undo.size)
        assertEquals(placed.values, cleared.undo().values)
        val kept = before.enterDigit(loaded, at(1, 2), 4)
        val shared = listOf(at(0, 2), at(1, 2))
        val marked = kept.enterSelectionDigit(loaded, shared, 1)
        val cornerCleared = marked.clearSelection(loaded, shared)
        assertEquals(4, cornerCleared.values[at(1, 2)])
        assertTrue(cornerCleared.cornerMarks[at(0, 2)].isEmpty())
    }

    private fun at(row: Int, col: Int): Int = row * 4 + col
}

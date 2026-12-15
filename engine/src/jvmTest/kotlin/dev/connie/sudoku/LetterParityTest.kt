package dev.connie.sudoku

import dev.connie.sudoku.engine.load
import dev.connie.sudoku.model.EMPTY
import dev.connie.sudoku.model.Fog
import dev.connie.sudoku.model.FogTrigger
import dev.connie.sudoku.samples.SamplePuzzles
import dev.connie.sudoku.state.PlayState
import dev.connie.sudoku.state.cellsShowingLetter
import dev.connie.sudoku.state.centerMarksForDoubleTap
import dev.connie.sudoku.state.letterExhausted
import dev.connie.sudoku.state.selectionAfterDoubleTap
import dev.connie.sudoku.state.selectionAfterLetterDoubleTap
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LetterParityTest {
    private val a = 1
    private val b = 2

    @Test
    fun doubleTapOnALetterSelectsEveryCellShowingIt() {
        val values = MutableList(16) { EMPTY }
        val letters = MutableList(16) { EMPTY }
        letters[0] = a
        letters[5] = a
        letters[15] = a
        values[15] = 4
        letters[3] = b
        assertEquals(setOf(0, 5), cellsShowingLetter(values, letters, a))
        assertEquals(setOf(0, 5), selectionAfterLetterDoubleTap(values, letters, 0))
        assertEquals(setOf(3), selectionAfterLetterDoubleTap(values, letters, 3))
        assertEquals(setOf(1), selectionAfterLetterDoubleTap(values, letters, 1))
        assertEquals(selectionAfterDoubleTap(values, 15), selectionAfterLetterDoubleTap(values, letters, 15))
    }

    @Test
    fun centreMarkDoubleTapFollowsTheActiveLayer() {
        assertEquals(listOf(1, 2), centerMarksForDoubleTap(false, listOf(1, 2), listOf(3)))
        assertEquals(listOf(3), centerMarksForDoubleTap(true, listOf(1, 2), listOf(3)))
        assertTrue(centerMarksForDoubleTap(true, listOf(1), emptyList()).isEmpty())
        assertTrue(centerMarksForDoubleTap(false, emptyList(), listOf(1)).isEmpty())
    }

    @Test
    fun theSameLetterHighlightsItsPeersAndAMixHighlightsNothing() {
        val loaded = SamplePuzzles.byId("classic-4").load()
        val values = MutableList(16) { EMPTY }
        val letters = MutableList(16) { EMPTY }
        letters[0] = a
        letters[15] = a
        assertEquals(
            loaded.letterPeers(0) + loaded.letterPeers(15),
            loaded.selectionSeen(listOf(0, 15), values, letters),
        )
        assertTrue(1 in loaded.selectionSeen(listOf(0), values, letters))
        assertFalse(1 in loaded.selectionSeen(listOf(0), values, letters) { it != 1 })
        letters[3] = b
        assertTrue(loaded.selectionSeen(listOf(0, 3), values, letters).isEmpty())
        assertTrue(loaded.selectionSeen(listOf(0, 6), values, letters).isEmpty())
        values[0] = 4
        assertTrue(loaded.selectionSeen(listOf(0, 15), values, letters).isEmpty())
        val digits = MutableList(16) { EMPTY }
        digits[0] = 1
        digits[15] = 1
        assertEquals(
            loaded.ruledOutBy(listOf(0, 15), digits),
            loaded.selectionSeen(listOf(0, 15), digits, MutableList(16) { EMPTY }),
        )
    }

    @Test
    fun placingALetterClearsThatLetterFromSeenMarks() {
        val puzzle = SamplePuzzles.byId("classic-4")
        val loaded = puzzle.load()
        val placedAt = 2
        val peer = loaded.letterPeers(placedAt).first()
        val untouched = (0 until loaded.grid.cellCount).first { it != placedAt && it !in loaded.letterPeers(placedAt) }
        val before = PlayState.start(puzzle)
            .toggleLetterCorner(loaded, listOf(peer), a)
            .toggleLetterCenter(loaded, listOf(peer), a)
            .toggleLetterCorner(loaded, listOf(untouched), a)
        val placed = before.enterSelectionLetter(loaded, listOf(placedAt), a)
        assertEquals(a, placed.letters[placedAt])
        assertFalse(a in placed.letterCorners[peer])
        assertFalse(a in placed.letterCenters[peer])
        assertEquals(listOf(a), placed.letterCorners[untouched])
        assertEquals(before.letterCorners, placed.undo().letterCorners)
        assertEquals(before.letterCenters, placed.undo().letterCenters)
        assertEquals(placed.letters, placed.undo().redo().letters)
    }

    @Test
    fun aFoggedLetterMarkStaysWhenALetterIsPlaced() {
        val base = SamplePuzzles.byId("classic-4")
        val puzzle = base.copy(
            id = "fog-letters",
            fog = Fog(
                lights = listOf("r1c3", "r2c4"),
                triggers = listOf(FogTrigger(cells = listOf("r4c4"), reveal = listOf("r4c4"))),
            ),
        )
        val loaded = puzzle.load()
        val placedAt = 2
        val hidden = 6
        val shown = 7
        assertFalse(PlayState.start(puzzle).showsCell(puzzle, hidden))
        assertTrue(PlayState.start(puzzle).showsCell(puzzle, shown))
        assertTrue(hidden in loaded.letterPeers(placedAt))
        assertTrue(shown in loaded.letterPeers(placedAt))
        val before = PlayState.start(puzzle)
            .toggleLetterCorner(loaded, listOf(hidden), a)
            .toggleLetterCorner(loaded, listOf(shown), a)
        val placed = before.enterSelectionLetter(loaded, listOf(placedAt), a)
        assertEquals(listOf(a), placed.letterCorners[hidden])
        assertFalse(a in placed.letterCorners[shown])
    }

    @Test
    fun fillingLettersLeavesAnExistingLetterAndClearsSeenMarks() {
        val puzzle = SamplePuzzles.byId("classic-4")
        val loaded = puzzle.load()
        val kept = 0
        val filled = 2
        val peer = loaded.letterPeers(filled).first { it != kept }
        val before = PlayState.start(puzzle)
            .enterSelectionLetter(loaded, listOf(kept), b)
            .toggleLetterCorner(loaded, listOf(peer), a)
        val next = before.enterSelectionLetter(loaded, listOf(kept, filled), a)
        assertEquals(b, next.letters[kept])
        assertEquals(a, next.letters[filled])
        assertFalse(a in next.letterCorners[peer])
        assertEquals(1, next.undo.size - before.undo.size)
        assertEquals(before.letters, next.undo().letters)
    }

    @Test
    fun sharedCellsToggleLetterCornersAndClearFollowsThatSplit() {
        val puzzle = SamplePuzzles.byId("classic-4")
        val loaded = puzzle.load()
        val box = listOf(at(0, 2), at(1, 2))
        val marked = PlayState.start(puzzle).enterSelectionLetter(loaded, box, a)
        assertEquals(EMPTY, marked.letters[box[0]])
        assertEquals(listOf(a), marked.letterCorners[box[0]])
        assertEquals(listOf(a), marked.letterCorners[box[1]])
        val cleared = marked.clearSelectionLetters(loaded, box)
        assertTrue(cleared.letterCorners[box[0]].isEmpty())
        assertEquals(marked.letterCorners, cleared.undo().letterCorners)

        val spread = listOf(at(0, 0), at(0, 2))
        val placed = PlayState.start(puzzle)
            .enterSelectionLetter(loaded, spread, a)
            .toggleLetterCenter(loaded, listOf(at(3, 3)), b)
        assertEquals(a, placed.letters[at(0, 0)])
        assertEquals(a, placed.letters[at(0, 2)])
        val wiped = placed.clearSelectionLetters(loaded, spread + at(3, 3))
        assertEquals(EMPTY, wiped.letters[at(0, 0)])
        assertEquals(EMPTY, wiped.letters[at(0, 2)])
        assertTrue(wiped.letterCenters[at(3, 3)].isEmpty())
    }

    @Test
    fun aDigitOnTheCellBlocksLetterPencilMarks() {
        val puzzle = SamplePuzzles.byId("classic-4")
        val loaded = puzzle.load()
        val covered = 2
        val open = 6
        val started = PlayState.start(puzzle).enterDigit(loaded, covered, 3)
        val marked = started.toggleLetterCorner(loaded, listOf(covered, open), a)
        assertTrue(marked.letterCorners[covered].isEmpty())
        assertEquals(listOf(a), marked.letterCorners[open])
        assertEquals(3, marked.values[covered])
    }

    @Test
    fun nineOfALetterDimsTheKeyAndEightDoesNot() {
        assertTrue(letterExhausted(List(9) { a }, a, 9))
        assertFalse(letterExhausted(List(8) { a }, a, 9))
        assertFalse(letterExhausted(List(9) { a }, b, 9))
        assertTrue(letterExhausted(List(4) { a }, a, 4))
    }

    private fun at(row: Int, col: Int): Int = row * 4 + col
}

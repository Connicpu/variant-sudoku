package dev.connie.sudoku

import dev.connie.sudoku.engine.load
import dev.connie.sudoku.io.PuzzleJson
import dev.connie.sudoku.model.EMPTY
import dev.connie.sudoku.model.Fog
import dev.connie.sudoku.model.FogTrigger
import dev.connie.sudoku.model.Puzzle
import dev.connie.sudoku.progress.hasWork
import dev.connie.sudoku.progress.isSolved
import dev.connie.sudoku.samples.SamplePuzzles
import dev.connie.sudoku.state.PlayState
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * A given still under fog takes digits, pencil marks, letters, and colours like any other
 * fogged cell, so refusing them cannot give the hidden given away. Once fog lifts, the
 * real given shows and the cell locks again.
 */
class FogGivenMarksTest {
    private val solution = List(81) { index -> val r = index / 9; val c = index % 9; (r * 3 + r / 3 + c) % 9 + 1 }
    private val base = SamplePuzzles.byId("classic-9").copy(givens = emptyMap(), solution = solution)

    /** Box 1 is lit. r1c5 holds a hidden given. A correct digit in r1c4 reveals r1c4 and r1c5. */
    private fun fogPuzzle(): Puzzle = base.copy(
        id = "fog-given-marks",
        givens = mapOf("r1c5" to digitAt("r1c5")),
        fog = Fog(
            lights = listOf("r1c1", "r1c2", "r1c3", "r2c1", "r2c2", "r2c3", "r3c1", "r3c2", "r3c3"),
            triggers = listOf(FogTrigger(cells = listOf("r1c4"), reveal = listOf("r1c4", "r1c5"))),
        ),
    )

    private fun digitAt(address: String): Int = solution[base.load().grid.indexOf(address)]
    private fun idx(puzzle: Puzzle, address: String): Int = puzzle.load().grid.indexOf(address)
    private fun other(digit: Int): Int = if (digit == 9) 1 else digit + 1

    private fun reveal(puzzle: Puzzle, play: PlayState): PlayState =
        play.enterDigit(puzzle.load(), idx(puzzle, "r1c4"), digitAt("r1c4"))

    @Test
    fun centerAndCornerMarksGoOnAFoggedGiven() {
        val puzzle = fogPuzzle()
        val loaded = puzzle.load()
        val hidden = idx(puzzle, "r1c5")
        val marked = PlayState.start(puzzle)
            .toggleCenter(loaded, hidden, 3)
            .toggleCenter(loaded, hidden, 7)
            .toggleCorner(loaded, hidden, 2)
        assertFalse(marked.showsCell(puzzle, hidden))
        assertEquals(listOf(3, 7), marked.centerMarks[hidden])
        assertEquals(listOf(2), marked.cornerMarks[hidden])
        // The given itself is untouched underneath.
        assertEquals(digitAt("r1c5"), marked.values[hidden])
        val unmarked = marked.toggleCenter(loaded, hidden, 3)
        assertEquals(listOf(7), unmarked.centerMarks[hidden])
        val cleared = unmarked.clearCenterMarks(loaded, listOf(hidden)).clearCornerMarks(loaded, listOf(hidden))
        assertTrue(cleared.centerMarks[hidden].isEmpty())
        assertTrue(cleared.cornerMarks[hidden].isEmpty())
    }

    @Test
    fun aMixedSelectionMarksFoggedGivensAndFoggedNonGivensAlike() {
        val puzzle = fogPuzzle()
        val loaded = puzzle.load()
        val hidden = idx(puzzle, "r1c5")
        val plain = idx(puzzle, "r1c6")
        assertFalse(PlayState.start(puzzle).showsCell(puzzle, plain))
        val both = listOf(hidden, plain)
        val marked = PlayState.start(puzzle).toggleMarks(loaded, both, 4, corner = false)
        assertEquals(listOf(4), marked.centerMarks[hidden])
        assertEquals(listOf(4), marked.centerMarks[plain])
        val removed = marked.toggleMarks(loaded, both, 4, corner = false)
        assertTrue(removed.centerMarks[hidden].isEmpty())
        assertTrue(removed.centerMarks[plain].isEmpty())

        // Only the plain cell has the mark: the press adds it to the fogged given too.
        val partial = PlayState.start(puzzle).toggleMarks(loaded, listOf(plain), 4, corner = false)
            .toggleMarks(loaded, both, 4, corner = false)
        assertEquals(listOf(4), partial.centerMarks[hidden])
        assertEquals(listOf(4), partial.centerMarks[plain])

        // Digit mode on two cells in one box writes corner marks.
        val corners = PlayState.start(puzzle).enterSelectionDigit(loaded, both, 6)
        assertEquals(listOf(6), corners.cornerMarks[hidden])
        assertEquals(listOf(6), corners.cornerMarks[plain])
        val cornersCleared = corners.clearSelection(loaded, both)
        assertTrue(cornersCleared.cornerMarks[hidden].isEmpty())
        assertTrue(cornersCleared.cornerMarks[plain].isEmpty())
    }

    @Test
    fun coloursGoOnAFoggedGivenAndClearAgain() {
        val puzzle = fogPuzzle()
        val loaded = puzzle.load()
        val hidden = idx(puzzle, "r1c5")
        val plain = idx(puzzle, "r1c6")
        val painted = PlayState.start(puzzle).paintCells(loaded, listOf(hidden, plain), "#ff0000")
        assertEquals("#ff0000", painted.colors[hidden])
        assertEquals("#ff0000", painted.colors[plain])
        val cleared = painted.clearColors(loaded, listOf(hidden))
        assertEquals(null, cleared.colors[hidden])
        assertEquals("#ff0000", cleared.colors[plain])
    }

    @Test
    fun digitsGoOnAFoggedGivenWithoutMovingTheFog() {
        val puzzle = fogPuzzle()
        val loaded = puzzle.load()
        val hidden = idx(puzzle, "r1c5")
        val wrong = other(digitAt("r1c5"))
        val start = PlayState.start(puzzle)
        val typed = start.enterDigit(loaded, hidden, wrong)
        assertEquals(wrong, typed.fogGivenDigit(hidden))
        assertEquals(digitAt("r1c5"), typed.values[hidden])
        assertEquals(start.revealed, typed.revealed)
        assertFalse(typed.showsCell(puzzle, hidden))
        assertEquals(wrong, typed.shownValues(loaded)[hidden])
        assertEquals(EMPTY, typed.visibleValues(puzzle)[hidden])
        // Typing it again clears it, as on any other cell.
        val toggled = typed.enterDigit(loaded, hidden, wrong)
        assertEquals(EMPTY, toggled.fogGivenDigit(hidden))
        assertEquals(EMPTY, toggled.shownValues(loaded)[hidden])

        val marked = start.toggleCenter(loaded, hidden, 1).enterDigit(loaded, hidden, wrong)
        assertTrue(marked.centerMarks[hidden].isEmpty(), "placing a digit clears the cell's marks")
        val cleared = marked.toggleCenter(loaded, hidden, 5).clearCell(loaded, hidden)
        assertEquals(EMPTY, cleared.fogGivenDigit(hidden))
        assertTrue(cleared.centerMarks[hidden].isEmpty())
        assertEquals(digitAt("r1c5"), cleared.values[hidden])
    }

    @Test
    fun aMultiCellFillWritesFoggedGivensAndPlainCellsTogether() {
        val puzzle = fogPuzzle()
        val loaded = puzzle.load()
        val hidden = idx(puzzle, "r1c5")
        val plain = idx(puzzle, "r9c9")
        val filled = PlayState.start(puzzle).enterSelectionDigit(loaded, listOf(hidden, plain), 8)
        assertEquals(8, filled.fogGivenDigit(hidden))
        assertEquals(8, filled.values[plain])
        assertEquals(1, filled.undo.size)
        val cleared = filled.clearSelection(loaded, listOf(hidden, plain))
        assertEquals(EMPTY, cleared.fogGivenDigit(hidden))
        assertEquals(EMPTY, cleared.values[plain])
    }

    @Test
    fun letterMarksGoOnAFoggedGiven() {
        val puzzle = fogPuzzle()
        val loaded = puzzle.load()
        val hidden = idx(puzzle, "r1c5")
        val plain = idx(puzzle, "r1c6")
        val marked = PlayState.start(puzzle).toggleLetterCenter(loaded, listOf(hidden, plain), 2)
        assertEquals(listOf(2), marked.letterCenters[hidden])
        assertEquals(listOf(2), marked.letterCenters[plain])
    }

    @Test
    fun liftingFogShowsTheGivenAndLocksTheCell() {
        val puzzle = fogPuzzle()
        val loaded = puzzle.load()
        val hidden = idx(puzzle, "r1c5")
        val given = digitAt("r1c5")
        val noted = PlayState.start(puzzle)
            .toggleCenter(loaded, hidden, 3)
            .toggleCorner(loaded, hidden, 2)
            .paintCells(loaded, listOf(hidden), "#ff0000")
            .enterDigit(loaded, hidden, other(given))
        val lifted = reveal(puzzle, noted)
        assertTrue(lifted.showsCell(puzzle, hidden))
        assertEquals(given, lifted.values[hidden])
        assertEquals(given, lifted.visibleValues(puzzle)[hidden])
        assertEquals(given, lifted.shownValues(loaded)[hidden])

        assertSame(lifted, lifted.toggleCenter(loaded, hidden, 4))
        assertSame(lifted, lifted.toggleCorner(loaded, hidden, 4))
        assertSame(lifted, lifted.enterDigit(loaded, hidden, 4))
        assertSame(lifted, lifted.clearCell(loaded, hidden))
        assertSame(lifted, lifted.paintCells(loaded, listOf(hidden), "#00ff00"))
        assertSame(lifted, lifted.clearColors(loaded, listOf(hidden)))
        assertSame(lifted, lifted.toggleLetterCenter(loaded, listOf(hidden), 1))
        assertEquals(given, lifted.values[hidden])
    }

    @Test
    fun undoAndRedoOfTheRevealingMoveRestoreTheFoggedNotes() {
        val puzzle = fogPuzzle()
        val loaded = puzzle.load()
        val hidden = idx(puzzle, "r1c5")
        val wrong = other(digitAt("r1c5"))
        val noted = PlayState.start(puzzle)
            .toggleCenter(loaded, hidden, 3)
            .toggleCorner(loaded, hidden, 8)
            .paintCells(loaded, listOf(hidden), "#ff0000")
        val lifted = reveal(puzzle, noted)
        val undone = lifted.undo()
        assertFalse(undone.showsCell(puzzle, hidden))
        assertEquals(listOf(8), undone.cornerMarks[hidden])
        assertEquals("#ff0000", undone.colors[hidden])
        assertEquals(listOf(3), undone.centerMarks[hidden])
        assertEquals(noted.centerMarks, undone.centerMarks)
        assertEquals(noted.values, undone.values)
        assertEquals(noted.revealed, undone.revealed)
        // Fogged again, so it takes marks again.
        assertEquals(listOf(3, 5), undone.toggleCenter(loaded, hidden, 5).centerMarks[hidden])
        val redone = undone.redo()
        assertTrue(redone.showsCell(puzzle, hidden))
        assertEquals(lifted.values, redone.values)
        assertEquals(lifted.fogDigits, redone.fogDigits)
    }

    @Test
    fun fogThatReturnsShowsTheNotesAgain() {
        val puzzle = fogPuzzle()
        val loaded = puzzle.load()
        val hidden = idx(puzzle, "r1c5")
        val noted = PlayState.start(puzzle).toggleCenter(loaded, hidden, 3)
        val lifted = reveal(puzzle, noted)
        assertTrue(lifted.showsCell(puzzle, hidden))
        val covered = lifted.enterDigit(loaded, idx(puzzle, "r1c4"), digitAt("r1c4"))
        assertFalse(covered.showsCell(puzzle, hidden))
        assertEquals(listOf(3), covered.centerMarks[hidden])
        assertEquals(listOf(3, 6), covered.toggleCenter(loaded, hidden, 6).centerMarks[hidden])
    }

    @Test
    fun aWrongTentativeDigitOnAFoggedGivenNeitherConflictsNorBlocksSolving() {
        val puzzle = fogPuzzle()
        val loaded = puzzle.load()
        val hidden = idx(puzzle, "r1c5")
        var play = PlayState.start(puzzle).enterDigit(loaded, hidden, other(digitAt("r1c5")))
        for (index in 0 until 81) {
            if (loaded.isGiven(index) || play.values[index] != EMPTY) continue
            play = play.enterDigit(loaded, index, solution[index])
        }
        assertTrue(play.showsCell(puzzle, hidden), "a full correct grid lifts the fog")
        assertTrue(loaded.validate(play.visibleValues(puzzle).toIntArray()).isEmpty())
        assertTrue(play.isSolved(loaded))
        assertEquals(digitAt("r1c5"), play.shownValues(loaded)[hidden])
    }

    @Test
    fun aWrongTentativeDigitUnderFogStaysOutOfConflicts() {
        val puzzle = fogPuzzle()
        val loaded = puzzle.load()
        val hidden = idx(puzzle, "r1c5")
        // Type, under fog, the digit that r1c1 holds, into the hidden given in the same row.
        val clash = digitAt("r1c1")
        val play = PlayState.start(puzzle)
            .enterDigit(loaded, hidden, clash)
            .enterDigit(loaded, idx(puzzle, "r1c1"), clash)
        assertFalse(play.showsCell(puzzle, hidden))
        assertTrue(loaded.validate(play.visibleValues(puzzle).toIntArray()).isEmpty())
    }

    @Test
    fun fogDigitsSurviveSavingAndUndoHistory() {
        val puzzle = fogPuzzle()
        val loaded = puzzle.load()
        val hidden = idx(puzzle, "r1c5")
        val typed = PlayState.start(puzzle).enterDigit(loaded, hidden, 4)
        assertTrue(typed.hasWork(puzzle))
        val restored = PuzzleJson.decodeState(PuzzleJson.encode(typed))
        assertEquals(typed, restored)
        assertEquals(4, restored.fogGivenDigit(hidden))
        assertEquals(4, restored.undo().redo().fogGivenDigit(hidden))

        // A session saved before this change has no fogDigits and still loads.
        val old = PuzzleJson.decodeState("""{"puzzleId":"fog-given-marks","values":${typed.values},
            |"cornerMarks":${typed.cornerMarks},"centerMarks":${typed.centerMarks},
            |"colors":${typed.colors.map { "null" }},"revealed":${typed.revealed}}""".trimMargin())
        assertTrue(old.fogDigits.isEmpty())
        assertEquals(EMPTY, old.fogGivenDigit(hidden))
        assertEquals(listOf(2), old.toggleCenter(loaded, hidden, 2).centerMarks[hidden])
    }

    @Test
    fun visibleGivensAndPuzzlesWithoutFogStayLocked() {
        val puzzle = fogPuzzle()
        val loaded = puzzle.load()
        val lit = idx(puzzle, "r1c1")
        val litGiven = puzzle.copy(givens = puzzle.givens + ("r1c1" to digitAt("r1c1")))
        val litLoaded = litGiven.load()
        val play = PlayState.start(litGiven)
        assertTrue(play.showsCell(litGiven, lit))
        assertSame(play, play.toggleCenter(litLoaded, lit, 2))
        assertSame(play, play.enterDigit(litLoaded, lit, 2))

        val plain = puzzle.copy(fog = null)
        val plainLoaded = plain.load()
        val start = PlayState.start(plain)
        val hidden = idx(plain, "r1c5")
        assertSame(start, start.toggleCenter(plainLoaded, hidden, 2))
        assertSame(start, start.enterDigit(plainLoaded, hidden, 2))
        assertSame(start, start.paintCells(plainLoaded, listOf(hidden), "#ff0000"))
        assertEquals(loaded.grid.cellCount, start.values.size)
    }
}

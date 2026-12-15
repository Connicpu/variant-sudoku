package dev.connie.sudoku

import dev.connie.sudoku.engine.conflictingPencilDigits
import dev.connie.sudoku.engine.load
import dev.connie.sudoku.grid.FogCover
import dev.connie.sudoku.model.AntiKingSpec
import dev.connie.sudoku.model.AntiKnightSpec
import dev.connie.sudoku.model.EMPTY
import dev.connie.sudoku.model.Fog
import dev.connie.sudoku.model.FogTrigger
import dev.connie.sudoku.model.OutsideFeature
import dev.connie.sudoku.samples.SamplePuzzles
import dev.connie.sudoku.state.PlayState
import dev.connie.sudoku.state.cellsHoldingDigit
import dev.connie.sudoku.state.selectionAfterDoubleTap
import dev.connie.sudoku.state.selectionAfterStationaryLongPress
import dev.connie.sudoku.state.selectionAtLongPressThreshold
import dev.connie.sudoku.io.PuzzleImporter
import dev.connie.sudoku.model.ArrowFeature
import dev.connie.sudoku.model.LineFeature
import dev.connie.sudoku.model.Puzzle
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SeesTest {
    @Test
    fun classicCellSeesItsRowColumnAndBox() {
        val loaded = SamplePuzzles.byId("classic-4").load()
        val seen = loaded.seenCells(0)
        assertEquals(setOf(1, 2, 3, 4, 5, 8, 12), seen)
        assertFalse(6 in seen)
        assertFalse(15 in seen)
    }

    @Test
    fun ruledOutHighlightNeedsEverySelectedCellToHoldTheSameDigit() {
        val loaded = SamplePuzzles.byId("classic-4").load()
        val values = MutableList(loaded.grid.cellCount) { EMPTY }
        values[0] = 1
        values[15] = 1
        values[3] = 4
        val same = loaded.ruledOutBy(listOf(0, 15), values)
        assertEquals(loaded.seenCells(0) + loaded.seenCells(15), same)
        assertEquals(loaded.seenCells(0), loaded.ruledOutBy(listOf(0), values))
        assertTrue(loaded.ruledOutBy(listOf(0, 3), values).isEmpty())
        assertTrue(loaded.ruledOutBy(listOf(0, 6), values).isEmpty())
        assertEquals(loaded.seenCells(6), loaded.ruledOutBy(listOf(6), values))
    }

    @Test
    fun emptySelectionHighlightsCellsSeenByEverySelectedCell() {
        val puzzle = SamplePuzzles.byId("classic-9").copy(
            id = "anti-knight-sees",
            constraints = Puzzle.classicHouses() + AntiKnightSpec(),
        )
        val loaded = puzzle.load()
        val values = List(loaded.grid.cellCount) { EMPTY }
        val left = loaded.grid.index(4, 3)
        val right = loaded.grid.index(4, 5)
        val highlight = loaded.ruledOutBy(listOf(left, right), values)
        val up = loaded.grid.index(2, 4)
        val down = loaded.grid.index(6, 4)
        assertTrue(up in highlight)
        assertTrue(down in highlight)
        val row = loaded.grid.row(4).filter { it != left && it != right }
        assertTrue(highlight.containsAll(row))
        val box = loaded.grid.boxes!!.first { left in it }.filter { it != left && it != right }
        assertTrue(highlight.containsAll(box))
        assertFalse(left in highlight)
        assertFalse(right in highlight)
        assertFalse(loaded.grid.index(0, 3) in highlight)
        assertEquals(
            loaded.seenCells(left).intersect(loaded.seenCells(right)) - setOf(left, right),
            highlight,
        )
    }

    @Test
    fun aPlacedDigitRulesOutOnlyThatCenterMarkInCellsItSees() {
        val loaded = SamplePuzzles.byId("classic-4").load()
        val values = MutableList(loaded.grid.cellCount) { EMPTY }
        values[0] = 3
        val ruled = loaded.ruledOutCenterDigits(values)
        val seen = loaded.seenCells(0)
        assertTrue(seen.isNotEmpty())
        for (cell in ruled.indices) {
            if (cell in seen) {
                assertEquals(setOf(3), ruled[cell])
            } else {
                assertTrue(ruled[cell].isEmpty())
            }
        }
        values[15] = 4
        val both = loaded.ruledOutCenterDigits(values)
        val onlyThree = loaded.seenCells(0) - loaded.seenCells(15)
        assertTrue(onlyThree.isNotEmpty())
        for (cell in onlyThree) {
            assertEquals(setOf(3), both[cell])
        }
        val bothSeen = loaded.seenCells(0).intersect(loaded.seenCells(15))
        for (cell in bothSeen) {
            assertEquals(setOf(3, 4), both[cell])
        }
    }

    @Test
    fun cornerMarksConflictOnTheSameDigitsAsCenterMarks() {
        val puzzle = SamplePuzzles.byId("classic-4").copy(
            constraints = Puzzle.classicHouses() + AntiKnightSpec(),
        )
        val loaded = puzzle.load()
        val values = MutableList(loaded.grid.cellCount) { EMPTY }
        values[0] = 2
        val ruled = loaded.ruledOutCenterDigits(values)
        val knight = loaded.grid.knight(0)
        assertTrue(knight.isNotEmpty())
        val house = loaded.grid.row(0).filter { it != 0 }
        for (cell in knight + house) {
            assertEquals(setOf(2), conflictingPencilDigits(listOf(1, 2, 4), ruled[cell]))
        }
        val unseen = (0 until loaded.grid.cellCount).first { it != 0 && it !in loaded.seenCells(0) }
        assertTrue(conflictingPencilDigits(listOf(2), ruled[unseen]).isEmpty())
    }

    @Test
    fun doubleTapOnAPlacedDigitSelectsEveryCellWithThatDigit() {
        val values = MutableList(16) { EMPTY }
        values[0] = 9
        values[5] = 9
        values[15] = 9
        values[3] = 4
        assertEquals(setOf(0, 5, 15), cellsHoldingDigit(values, 9))
        assertEquals(setOf(0, 5, 15), selectionAfterDoubleTap(values, 5))
        assertEquals(setOf(3), selectionAfterDoubleTap(values, 3))
        assertEquals(setOf(1), selectionAfterDoubleTap(values, 1))
        assertTrue(cellsHoldingDigit(values, EMPTY).isEmpty())
    }

    @Test
    fun longPressTogglesTheCellWhetherOrNotItHoldsADigit() {
        val values = MutableList(16) { EMPTY }
        values[0] = 9
        values[5] = 9
        values[15] = 9
        assertEquals(setOf(0, 5), selectionAfterStationaryLongPress(setOf(0), 5))
        assertFalse(15 in selectionAfterStationaryLongPress(setOf(0), 5))
        assertEquals(emptySet(), selectionAfterStationaryLongPress(setOf(5), 5))
        assertEquals(setOf(1), selectionAfterStationaryLongPress(emptySet(), 1))
        assertEquals(setOf(4), selectionAtLongPressThreshold(emptySet(), 4))
        assertEquals(setOf(1, 4), selectionAtLongPressThreshold(setOf(1), 4))
        assertEquals(setOf(4), selectionAtLongPressThreshold(setOf(4), 4))
        assertEquals(setOf(0, 5, 15), selectionAfterDoubleTap(values, 0))
    }

    @Test
    fun antiKnightSeesOnlyKnightMoves() {
        val puzzle = SamplePuzzles.byId("classic-9").copy(
            id = "knight-9",
            constraints = listOf(AntiKnightSpec()),
        )
        val loaded = puzzle.load()
        val origin = loaded.grid.index(1, 2)
        assertEquals(loaded.grid.knight(origin).toSet(), loaded.seenCells(origin))
        assertTrue(loaded.seenCells(origin).isNotEmpty())
        assertFalse(loaded.grid.index(1, 3) in loaded.seenCells(origin))
    }

    @Test
    fun antiKingSeesOnlyKingMoves() {
        val puzzle = SamplePuzzles.byId("classic-4").copy(
            id = "king-4",
            constraints = listOf(AntiKingSpec()),
        )
        val loaded = puzzle.load()
        assertEquals(loaded.grid.king(0).toSet(), loaded.seenCells(0))
        assertFalse(loaded.grid.index(2, 2) in loaded.seenCells(0))
    }

    @Test
    fun placingADigitClearsSeenMarksAndUndoRestoresBoth() {
        val puzzle = SamplePuzzles.byId("classic-4")
        val loaded = puzzle.load()
        val placedAt = 2
        val seenCorner = 6
        val seenCenter = 7
        val untouched = 11
        val before = PlayState.start(puzzle)
            .toggleCorner(loaded, seenCorner, 3)
            .toggleCenter(loaded, seenCorner, 3)
            .toggleCorner(loaded, seenCenter, 3)
            .toggleCorner(loaded, untouched, 3)
        assertTrue(loaded.seenCells(placedAt).containsAll(listOf(seenCorner, seenCenter)))
        assertFalse(untouched in loaded.seenCells(placedAt))
        val placed = before.enterDigit(loaded, placedAt, 3)
        assertEquals(3, placed.values[placedAt])
        assertFalse(3 in placed.cornerMarks[seenCorner])
        assertFalse(3 in placed.centerMarks[seenCorner])
        assertFalse(3 in placed.cornerMarks[seenCenter])
        assertEquals(listOf(3), placed.cornerMarks[untouched])
        assertEquals(1, placed.undo.size - before.undo.size)
        val undone = placed.undo()
        assertEquals(before.values, undone.values)
        assertEquals(before.cornerMarks, undone.cornerMarks)
        assertEquals(before.centerMarks, undone.centerMarks)
        val redone = undone.redo()
        assertEquals(placed.values, redone.values)
        assertEquals(placed.cornerMarks, redone.cornerMarks)
        assertEquals(placed.centerMarks, redone.centerMarks)
    }

    @Test
    fun aFoggedCellKeepsItsPencilMarkWhenADigitIsPlaced() {
        val base = SamplePuzzles.byId("classic-4")
        val puzzle = base.copy(
            id = "fog-sees",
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
        val before = PlayState.start(puzzle)
            .toggleCorner(loaded, hidden, 3)
            .toggleCorner(loaded, shown, 3)
        val placed = before.enterDigit(loaded, placedAt, 3)
        assertEquals(listOf(3), placed.cornerMarks[hidden])
        assertFalse(3 in placed.cornerMarks[shown])
        assertEquals(before.cornerMarks[hidden], placed.undo().cornerMarks[hidden])
    }

    @Test
    fun fillingSeveralCellsClearsSeenMarksInOneUndoStep() {
        val puzzle = SamplePuzzles.byId("classic-4")
        val loaded = puzzle.load()
        val before = PlayState.start(puzzle).toggleCorner(loaded, 6, 4).toggleCenter(loaded, 9, 4)
        val filled = before.fillDigits(loaded, listOf(2, 7), 4)
        assertEquals(4, filled.values[2])
        assertEquals(4, filled.values[7])
        assertEquals(EMPTY, filled.values[6])
        assertFalse(4 in filled.cornerMarks[6])
        assertEquals(listOf(4), filled.centerMarks[9])
        assertEquals(before.cornerMarks, filled.undo().cornerMarks)
        assertEquals(before.values, filled.undo().values)
    }

    @Test
    fun digitModeOnSeveralCellsTogglesCornerMarksInOneUndoStep() {
        val puzzle = SamplePuzzles.byId("classic-4")
        val loaded = puzzle.load()
        val given = 0
        val empty = listOf(2, 6, 7)
        val started = PlayState.start(puzzle).enterDigit(loaded, 6, 3)
        val selected = listOf(given, 2, 6, 7)
        val marked = started.enterSelectionDigit(loaded, selected, 1)
        assertEquals(1, started.values[given])
        assertEquals(started.values, marked.values)
        assertEquals(listOf(1), marked.cornerMarks[2])
        assertTrue(marked.cornerMarks[6].isEmpty())
        assertEquals(listOf(1), marked.cornerMarks[7])
        assertTrue(marked.cornerMarks[given].isEmpty())
        val cleared = marked.enterSelectionDigit(loaded, selected, 1)
        assertTrue(cleared.cornerMarks[2].isEmpty())
        assertTrue(cleared.cornerMarks[7].isEmpty())
        assertEquals(marked.cornerMarks, cleared.undo().cornerMarks)
        assertEquals(1, cleared.undo.size - marked.undo.size)
        val placed = PlayState.start(puzzle).enterSelectionDigit(loaded, empty.take(1), 2)
        assertEquals(2, placed.values[2])
        assertTrue(placed.cornerMarks[2].isEmpty())
    }

    @Test
    fun pencilMarksFollowTheSelectionAndAreOneUndoStep() {
        val puzzle = SamplePuzzles.byId("classic-4")
        val loaded = puzzle.load()
        val cells = listOf(2, 6, 7)
        val started = PlayState.start(puzzle).toggleCorner(loaded, 2, 1)
        val added = started.toggleMarks(loaded, cells, 1, corner = true)
        assertEquals(listOf(1), added.cornerMarks[2])
        assertEquals(listOf(1), added.cornerMarks[6])
        assertEquals(listOf(1), added.cornerMarks[7])
        val removed = added.toggleMarks(loaded, cells, 1, corner = true)
        assertTrue(removed.cornerMarks[2].isEmpty())
        assertTrue(removed.cornerMarks[6].isEmpty())
        assertEquals(added.cornerMarks, removed.undo().cornerMarks)
    }

    @Test
    fun heavyFogImportsArrowsSeparateFromRenbanLines() {
        val raw = javaClass.classLoader.getResource("sudokupad/umo2rblj9k.scl")!!.readText()
        val puzzle = PuzzleImporter.import(raw, tags = listOf("arrow", "fog-of-war", "renban")).puzzle
        val arrows = puzzle.features.filterIsInstance<ArrowFeature>()
        val lines = puzzle.features.filterIsInstance<LineFeature>()
        assertEquals(6, arrows.size)
        assertTrue(arrows.all { arrow -> arrow.bulb.isNotEmpty() && arrow.lines.all { it.isNotEmpty() } })
        assertTrue(lines.any { it.style == "renban" })
        assertTrue(puzzle.rules.orEmpty().contains("arrow"))
    }

    @Test
    fun aFoggedCellSplitsAFeatureRunAndOutsideCluesFollowTheirOwnMark() {
        assertEquals(listOf(listOf(0), listOf(2)), FogCover.visibleRuns(listOf(0, 1, 2)) { it != 1 })
        assertEquals(listOf(listOf(0, 1)), FogCover.visibleRuns(listOf(0, 1, 2)) { it != 2 })
        val clue = OutsideFeature("out", "top", 0, "3", "little-killer", "DR", "r1c1")
        val fog = Fog(lights = listOf("r1c1"), outsideCovered = listOf(FogCover.outsideAddress("top", 0, 4, 4)))
        assertTrue(FogCover.outsideFogged(clue, fog, 4, 4))
        val unmarked = Fog(lights = emptyList())
        assertFalse(FogCover.outsideFogged(clue, unmarked, 4, 4))
    }
}

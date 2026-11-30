package dev.connie.sudoku

import dev.connie.sudoku.draw.CENTER_MARK_MIN_RATIO
import dev.connie.sudoku.draw.CENTER_MARK_RATIO
import dev.connie.sudoku.draw.CornerSlot
import dev.connie.sudoku.draw.cellsCrossed
import dev.connie.sudoku.draw.centerBand
import dev.connie.sudoku.draw.layoutCenterMarks
import dev.connie.sudoku.draw.placeCornerMarks
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CornerMarkTest {
    @Test
    fun cornerMarksFillSortedRingSlotsNotDigitPositions() {
        val nineAlone = placeCornerMarks(listOf(9), avoidCage = false)
        assertEquals(listOf(9), nineAlone.map { it.digit })
        assertEquals(CornerSlot.TopLeft, nineAlone.single().slot)

        val mixed = placeCornerMarks(listOf(9, 2, 5), avoidCage = false)
        assertEquals(listOf(2, 5, 9), mixed.map { it.digit })
        assertEquals(
            listOf(CornerSlot.TopLeft, CornerSlot.TopRight, CornerSlot.BottomLeft),
            mixed.map { it.slot },
        )

        val eight = placeCornerMarks((1..8).toList(), avoidCage = false)
        assertEquals(
            listOf(
                CornerSlot.TopLeft,
                CornerSlot.TopRight,
                CornerSlot.BottomLeft,
                CornerSlot.BottomRight,
                CornerSlot.Top,
                CornerSlot.Bottom,
                CornerSlot.Left,
                CornerSlot.Right,
            ),
            eight.map { it.slot },
        )
        val nine = placeCornerMarks((1..9).toList(), avoidCage = false)
        assertEquals(CornerSlot.InnerLeft, nine.last().slot)
        assertEquals(9, nine.map { it.slot }.distinct().size)
        assertTrue(nine.last().slot.y < 0.40f)
    }

    @Test
    fun aCageSumSkipsTheTopLeftSlot() {
        val placed = placeCornerMarks(listOf(4, 1), avoidCage = true)
        assertEquals(listOf(1, 4), placed.map { it.digit })
        assertEquals(CornerSlot.TopRight, placed.first().slot)
        assertFalse(placed.any { it.slot == CornerSlot.TopLeft })

        val full = placeCornerMarks((1..9).toList(), avoidCage = true)
        assertFalse(full.any { it.slot == CornerSlot.TopLeft })
        assertEquals(9, full.map { it.slot }.distinct().size)
        assertEquals(CornerSlot.InnerRight, full.last().slot)
    }

    @Test
    fun aDiagonalDragDoesNotSkipCells() {
        assertEquals(listOf(0 to 0, 1 to 1, 2 to 2), cellsCrossed(0, 0, 2, 2))
        assertEquals(listOf(2 to 2, 1 to 1, 0 to 0), cellsCrossed(2, 2, 0, 0))
        assertEquals(listOf(0 to 0, 0 to 1, 0 to 2, 0 to 3), cellsCrossed(0, 0, 0, 3))
        val stepped = cellsCrossed(0, 0, 1, 2)
        assertEquals(0 to 0, stepped.first())
        assertEquals(1 to 2, stepped.last())
        assertTrue(stepped.zipWithNext().all { (a, b) ->
            kotlin.math.abs(a.first - b.first) <= 1 && kotlin.math.abs(a.second - b.second) <= 1
        })
    }

    @Test
    fun centerMarksKeepFullSizeUntilTheStringExceedsTheBand() {
        val cell = 100f
        val width = { text: String, size: Float -> text.length * size * 0.6f }
        val (bandWidth, bandHeight) = centerBand(cell)
        val short = layoutCenterMarks("12", cell, width, bandWidth, bandHeight)
        assertEquals(listOf("12"), short.lines)
        assertEquals(cell * CENTER_MARK_RATIO, short.textSize)

        val long = layoutCenterMarks("123456789", cell, width, bandWidth, bandHeight)
        assertTrue(long.textSize < cell * CENTER_MARK_RATIO)
        assertTrue(long.textSize + 0.05f >= cell * CENTER_MARK_MIN_RATIO)
        val longest = long.lines.maxBy { it.length }
        val bigger = long.textSize * 1.08f
        val overflows = longest.length * bigger * 0.6f > bandWidth || bigger * 1.15f * long.lines.size > bandHeight
        assertTrue(overflows)
    }
}

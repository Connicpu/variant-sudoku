package dev.connie.sudoku

import dev.connie.sudoku.draw.LittleKillerLayout
import dev.connie.sudoku.draw.boardFrame
import dev.connie.sudoku.draw.sideMargins
import org.junit.jupiter.api.Test
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LittleKillerLayoutTest {
    @Test
    fun theMilestoneClueSitsOnRow6AndAimsThroughR8C1() {
        val frame = frame(left = LittleKillerLayout.MARGIN, right = LittleKillerLayout.CLUE_MARGIN, top = LittleKillerLayout.CLUE_MARGIN, bottom = LittleKillerLayout.INSET)
        val placed = place(frame, "left", 6, "DR", "4", start = "r8c1")
        val row6 = frame.originY + 6.5f * frame.cell
        assertEquals(row6, placed.numberY, 0.5f)
        assertOnLine(placed, frame.originX + 0.5f * frame.cell, frame.originY + 7.5f * frame.cell)
        assertTrue(placed.tipX > placed.tailX && placed.tipY > placed.tailY)
        assertInside(placed, "4", frame.cell)
        assertModest(placed, frame.cell)
    }

    @Test
    fun everySideAndDirectionAimsThroughTheEnteredCell() {
        val frame = frame(
            LittleKillerLayout.MARGIN,
            LittleKillerLayout.MARGIN,
            LittleKillerLayout.MARGIN,
            LittleKillerLayout.MARGIN,
        )
        val sides = listOf("left", "right", "top", "bottom")
        val directions = listOf("DR", "DL", "UR", "UL")
        for (side in sides) {
            for (direction in directions) {
                val entered = LittleKillerLayout.enteredCell(side, 4, direction, 9, 9)
                assertTrue(entered != null, "$side $direction")
                val placed = place(frame, side, 4, direction, "23")
                val (col, row) = entered!!
                assertOnLine(
                    placed,
                    frame.originX + (col + 0.5f) * frame.cell,
                    frame.originY + (row + 0.5f) * frame.cell,
                )
                val anchor = when (side) {
                    "left", "right" -> placed.numberY
                    else -> placed.numberX
                }
                val expected = when (side) {
                    "left" -> frame.originY + 4.5f * frame.cell
                    "right" -> frame.originY + 4.5f * frame.cell
                    else -> frame.originX + 4.5f * frame.cell
                }
                assertEquals(expected, anchor, 0.5f, "$side $direction keeps the sum on the margin cell")
                assertInside(placed, "23", frame.cell)
                val (sx, sy) = when (direction) {
                    "DL" -> -1f to 1f
                    "UR" -> 1f to -1f
                    "UL" -> -1f to -1f
                    else -> 1f to 1f
                }
                val alongX = placed.tipX - placed.tailX
                val alongY = placed.tipY - placed.tailY
                assertTrue(alongX * sx > 0f && alongY * sy > 0f, "$side $direction")
                assertModest(placed, frame.cell)
            }
        }
    }

    @Test
    fun aStartCellCorrectsAnIndexThatNamesTheCellItself() {
        assertEquals(6, LittleKillerLayout.clueIndex("top", 7, "DR", "r1c8", 9, 9))
        assertEquals(6, LittleKillerLayout.clueIndex("right", 7, "DL", "r8c9", 9, 9))
        assertEquals(6, LittleKillerLayout.clueIndex("left", 6, "DR", "r8c1", 9, 9))
        val frame = frame(LittleKillerLayout.INSET, LittleKillerLayout.MARGIN, LittleKillerLayout.MARGIN, LittleKillerLayout.INSET)
        val top = place(frame, "top", 7, "DR", "6", start = "r1c8")
        assertOnLine(top, frame.originX + 7.5f * frame.cell, frame.originY + 0.5f * frame.cell)
        val right = place(frame, "right", 7, "DL", "14", start = "r8c9")
        assertOnLine(right, frame.originX + 8.5f * frame.cell, frame.originY + 7.5f * frame.cell)
        assertInside(top, "6", frame.cell)
        assertInside(right, "14", frame.cell)
    }

    @Test
    fun onlySidesWithCluesGiveUpWidth() {
        val none = sideMargins(emptySet(), emptySet())
        assertEquals(LittleKillerLayout.INSET, none.left)
        assertEquals(LittleKillerLayout.INSET, none.right)
        assertEquals(LittleKillerLayout.INSET, none.top)
        assertEquals(LittleKillerLayout.INSET, none.bottom)
        val leftOnly = sideMargins(setOf("left"), setOf("left"))
        assertEquals(LittleKillerLayout.MARGIN, leftOnly.left)
        assertEquals(LittleKillerLayout.INSET, leftOnly.right)
        val plain = sideMargins(setOf("top"), emptySet())
        assertEquals(LittleKillerLayout.CLUE_MARGIN, plain.top)
        assertTrue(LittleKillerLayout.CLUE_MARGIN < LittleKillerLayout.MARGIN)
        val open = boardFrame(1080f, 1800f, 9, 9, none.left, none.right, none.top, none.bottom)
        val both = boardFrame(1080f, 1800f, 9, 9, leftOnly.left, leftOnly.left, none.top, none.bottom)
        val one = boardFrame(1080f, 1800f, 9, 9, leftOnly.left, leftOnly.right, none.top, none.bottom)
        assertTrue(open.cell > one.cell)
        assertTrue(one.cell > both.cell)
        assertEquals(1080f / (9f + LittleKillerLayout.INSET * 2f), open.cell, 0.01f)
    }

    @Test
    fun aLabelWiderThanTheCanvasIsPulledInside() {
        val (x, y) = LittleKillerLayout.clamp(0f, -20f, halfWidth = 400f, halfHeight = 20f, canvasWidth = 100f, canvasHeight = 80f)
        assertEquals(50f, x)
        assertTrue(y - 20f >= 3f - 0.01f)
        assertTrue(y + 20f <= 80f - 3f + 0.01f)
    }

    private fun place(
        frame: dev.connie.sudoku.draw.BoardFrame,
        side: String,
        index: Int,
        direction: String,
        text: String,
        start: String? = null,
    ) = LittleKillerLayout.place(
        side = side,
        index = index,
        direction = direction,
        text = text,
        rows = 9,
        cols = 9,
        cell = frame.cell,
        originX = frame.originX,
        originY = frame.originY,
        canvasWidth = CANVAS,
        canvasHeight = CANVAS,
        start = start,
    )

    private fun assertOnLine(placed: dev.connie.sudoku.draw.PlacedClue, x: Float, y: Float) {
        val dx = placed.tipX - placed.tailX
        val dy = placed.tipY - placed.tailY
        val cross = dx * (y - placed.tailY) - dy * (x - placed.tailX)
        assertTrue(abs(cross) / hypot(dx, dy) < 0.5f, "line misses $x,$y by ${abs(cross)}")
    }

    private fun assertInside(placed: dev.connie.sudoku.draw.PlacedClue, text: String, cell: Float) {
        val halfWidth = text.length * cell * LittleKillerLayout.TEXT_SIZE * 0.62f / 2f
        val halfHeight = cell * LittleKillerLayout.TEXT_SIZE * 0.55f
        assertTrue(placed.numberX - halfWidth >= 3f, "left ${placed.numberX - halfWidth}")
        assertTrue(placed.numberX + halfWidth <= CANVAS - 3f)
        assertTrue(placed.numberY - halfHeight >= 3f)
        assertTrue(placed.numberY + halfHeight <= CANVAS - 3f)
    }

    private fun assertModest(placed: dev.connie.sudoku.draw.PlacedClue, cell: Float) {
        assertEquals(cell * LittleKillerLayout.ARROW_LENGTH, placed.arrowLength(), cell * 0.02f)
        assertTrue(placed.arrowLength() < cell * 0.7f)
        assertTrue(placed.stroke < cell * 0.08f)
        assertTrue(placed.textSize < cell * 0.45f)
        assertTrue(placed.textSize > cell * 0.30f)
    }

    private fun frame(left: Float, right: Float, top: Float, bottom: Float) =
        boardFrame(CANVAS, CANVAS, 9, 9, left, right, top, bottom)

    private companion object {
        const val CANVAS = 1080f
    }
}

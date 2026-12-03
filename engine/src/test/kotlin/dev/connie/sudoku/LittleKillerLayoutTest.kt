package dev.connie.sudoku

import dev.connie.sudoku.draw.LittleKillerLayout
import dev.connie.sudoku.draw.boardFrame
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LittleKillerLayoutTest {
    @Test
    fun aLeftSideClueKeepsItsSumOnTheCanvasAndPointsIntoTheGrid() {
        val frame = frame()
        for (direction in listOf("DR", "UR")) {
            for (text in listOf("7", "17", "123")) {
                val placed = LittleKillerLayout.place(
                    side = "left",
                    index = 6,
                    direction = direction,
                    text = text,
                    rows = 9,
                    cols = 9,
                    cell = frame.cell,
                    originX = frame.originX,
                    originY = frame.originY,
                    canvasWidth = CANVAS,
                    canvasHeight = CANVAS,
                )
                assertInside(placed.numberX, placed.numberY, text, frame.cell, "$direction $text")
                assertTrue(placed.tipX > placed.tailX, "$direction arrow points right, into the grid")
                assertTrue(placed.arrowLength() >= frame.cell * 0.7f, "$direction arrow is long")
                assertTrue(placed.stroke >= frame.cell * 0.08f)
                assertTrue(numberSitsBeyondTheTail(placed), "$direction $text sits outside the arrow")
            }
        }
    }

    @Test
    fun cluesOnEverySidePointAlongTheirDiagonalAndStayInside() {
        val frame = frame()
        val cases = listOf(
            Quad("right", 6, "DL"),
            Quad("right", 6, "UL"),
            Quad("top", 0, "DR"),
            Quad("top", 4, "DL"),
            Quad("bottom", 8, "UR"),
            Quad("bottom", 0, "UL"),
            Quad("left", 0, "DR"),
            Quad("left", 8, "UR"),
        )
        for (case in cases) {
            val placed = LittleKillerLayout.place(
                side = case.side,
                index = case.index,
                direction = case.direction,
                text = "123",
                rows = 9,
                cols = 9,
                cell = frame.cell,
                originX = frame.originX,
                originY = frame.originY,
                canvasWidth = CANVAS,
                canvasHeight = CANVAS,
            )
            val (sx, sy) = when (case.direction) {
                "DL" -> -1f to 1f
                "UR" -> 1f to -1f
                "UL" -> -1f to -1f
                else -> 1f to 1f
            }
            val alongX = placed.tipX - placed.tailX
            val alongY = placed.tipY - placed.tailY
            assertTrue(alongX * sx > 0f && alongY * sy > 0f, "${case.side} ${case.direction} follows the diagonal")
            assertInside(placed.numberX, placed.numberY, "123", frame.cell, "${case.side} ${case.direction}")
            assertTrue(numberSitsBeyondTheTail(placed))
        }
    }

    @Test
    fun aLabelWiderThanTheCanvasIsPulledInside() {
        val (x, y) = LittleKillerLayout.clamp(0f, -20f, halfWidth = 400f, halfHeight = 20f, canvasWidth = 100f, canvasHeight = 80f)
        assertEquals(50f, x)
        assertTrue(y - 20f >= 3f - 0.01f)
        assertTrue(y + 20f <= 80f - 3f + 0.01f)
    }

    private fun assertInside(x: Float, y: Float, text: String, cell: Float, label: String) {
        val halfWidth = text.length * cell * LittleKillerLayout.TEXT_SIZE * 0.66f / 2f
        val halfHeight = cell * LittleKillerLayout.TEXT_SIZE * 0.62f
        assertTrue(x - halfWidth >= 3f, "$label left ${x - halfWidth}")
        assertTrue(x + halfWidth <= CANVAS - 3f, "$label right ${x + halfWidth}")
        assertTrue(y - halfHeight >= 3f, "$label top ${y - halfHeight}")
        assertTrue(y + halfHeight <= CANVAS - 3f, "$label bottom ${y + halfHeight}")
    }

    private fun numberSitsBeyondTheTail(placed: dev.connie.sudoku.draw.PlacedClue): Boolean {
        val outwardX = placed.tailX - placed.tipX
        val outwardY = placed.tailY - placed.tipY
        val fromTailX = placed.numberX - placed.tailX
        val fromTailY = placed.numberY - placed.tailY
        return fromTailX * outwardX + fromTailY * outwardY > 0f
    }

    private fun frame() = boardFrame(CANVAS, CANVAS, 9, 9, LittleKillerLayout.MARGIN)

    private data class Quad(val side: String, val index: Int, val direction: String)

    private companion object {
        const val CANVAS = 1080f
    }
}

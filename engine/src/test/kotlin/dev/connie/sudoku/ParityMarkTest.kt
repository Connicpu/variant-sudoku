package dev.connie.sudoku

import dev.connie.sudoku.draw.MarkShape
import dev.connie.sudoku.draw.ParityMarks
import dev.connie.sudoku.draw.Readable
import dev.connie.sudoku.draw.Srgb
import dev.connie.sudoku.draw.contrastRatio
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ParityMarkTest {
    @Test
    fun circlesAndSquaresAreFilledGreyShapes() {
        val circle = ParityMarks.cellMark("circle")
        val square = ParityMarks.cellMark("square")
        assertEquals(MarkShape.Circle, circle?.shape)
        assertEquals(MarkShape.Square, square?.shape)
        assertEquals(ParityMarks.GREY, circle?.color)
        assertEquals(ParityMarks.GREY, square?.color)
        assertTrue(circle!!.sizeRatio >= 0.7f)
        assertTrue(square!!.sizeRatio >= 0.6f)
        assertNull(ParityMarks.cellMark("min"))
        assertNull(ParityMarks.cellMark("max"))
        assertNull(ParityMarks.cellMark("dot"))
    }

    @Test
    fun aColourlessShapeCircleUsesTheSameGreyCircle() {
        val plain = ParityMarks.shapeCircle("circle", null, null, cells = 1)
        val white = ParityMarks.shapeCircle("circle", null, "#FFFFFF", cells = 1)
        val clear = ParityMarks.shapeCircle("circle", null, "#00FFFFFF", cells = 1)
        assertEquals(MarkShape.Circle, plain?.shape)
        assertEquals(ParityMarks.GREY, plain?.color)
        assertEquals(ParityMarks.GREY, white?.color)
        assertEquals(ParityMarks.GREY, clear?.color)
        assertNull(ParityMarks.shapeCircle("circle", null, "#FF0000", cells = 1))
        assertNull(ParityMarks.shapeCircle("circle", "3", null, cells = 1))
        assertNull(ParityMarks.shapeCircle("circle", null, null, cells = 2))
        assertNull(ParityMarks.shapeCircle("rectangle", null, null, cells = 1))
    }

    @Test
    fun theGreyIsVisibleOnPaperAndADigitStaysReadable() {
        val grey = Srgb.parse(ParityMarks.GREY)
        assertTrue(contrastRatio(grey, Readable.paper) >= 1.5)
        assertTrue(contrastRatio(Readable.given, grey) >= Readable.SMALL_TEXT)
    }
}

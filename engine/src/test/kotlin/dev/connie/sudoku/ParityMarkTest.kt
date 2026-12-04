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
    fun parityCirclesAndSquaresStayFilledGrey() {
        val circle = ParityMarks.cellMark("circle", parityCell = true)
        val square = ParityMarks.cellMark("square")
        assertEquals(MarkShape.Circle, circle?.shape)
        assertEquals(MarkShape.Square, square?.shape)
        assertEquals(ParityMarks.GREY, circle?.color)
        assertEquals(ParityMarks.GREY, square?.color)
        assertTrue(circle!!.sizeRatio >= 0.7f)
        assertTrue(square!!.sizeRatio >= 0.6f)
        assertEquals(ParityMarks.GREY, ParityMarks.shapeCircle("circle", null, "#FFFFFF", 1, parityCell = true)?.color)
        assertEquals(ParityMarks.GREY, ParityMarks.shapeCircle("circle", null, null, 1, parityCell = true)?.color)
        assertNull(ParityMarks.shapeCircle("circle", null, "#CFCFCF", 1, parityCell = true))
        assertNull(ParityMarks.openCircle("circle", null, "#CFCFCF", null, 1, parityCell = true, betweenEnd = true))
        assertNull(ParityMarks.cellMark("min"))
        assertNull(ParityMarks.cellMark("max"))
        assertNull(ParityMarks.cellMark("dot"))
        assertNull(ParityMarks.openCircle("circle", null, null, null, 1, parityCell = true))
        assertNull(ParityMarks.openCircle("circle", null, "#FFFFFF", null, 1, parityCell = true))
    }

    @Test
    fun lightGreyStaysFilledOnAThermoAndOpensOnlyAtABetweenEnd() {
        assertNull(ParityMarks.openCircle("circle", null, "#CFCFCF", "#CFCFCF", 1, thermoBulb = true))
        assertNull(ParityMarks.openCircle("circle", null, "#CFCFCF", "#CFCFCF", 1, thermoBulb = true, betweenEnd = true))
        assertNull(ParityMarks.shapeCircle("circle", null, "#CFCFCF", 1, thermoBulb = true))
        assertEquals("#CFCFCF", ParityMarks.cellMark("circle", "#CFCFCF", thermoBulb = true)?.color)
        assertNull(ParityMarks.openCircle("circle", null, "#cccf", null, 1, thermoBulb = true))
        assertEquals("#cccf", ParityMarks.cellMark("circle", "#cccf", thermoBulb = true)?.color)
        assertNull(ParityMarks.openCircle("circle", null, "#CCCCCC", null, 1))
        val between = ParityMarks.openCircle("circle", null, "#CFCFCF", "#CFCFCF", 1, betweenEnd = true)
        assertEquals(ParityMarks.OUTLINE, between?.outline)
        assertEquals(ParityMarks.OPEN, between?.diameter)
        assertEquals(ParityMarks.OUTLINE, ParityMarks.openCircle("circle", null, "#cccf", null, 1, betweenEnd = true)?.outline)
        assertEquals(ParityMarks.OUTLINE, ParityMarks.openCircle("circle", null, "#CCCCCC", null, 1, betweenEnd = true)?.outline)
        assertNull(ParityMarks.cellMark("circle", "#CFCFCF", betweenEnd = true))
    }

    @Test
    fun aWhiteCircleIsOpenUnlessItIsParityThermoOrAnArrowBulb() {
        val white = ParityMarks.openCircle("circle", null, "#FFFFFF", "#555555", 1)
        val short = ParityMarks.openCircle("circle", null, "#FFF", null, 1)
        val blank = ParityMarks.openCircle("circle", null, null, null, 1)
        val clear = ParityMarks.openCircle("circle", null, "#00FFFFFF", "#000000", 1)
        assertEquals("#555555", white?.outline)
        assertEquals(ParityMarks.OPEN, white?.diameter)
        assertEquals(ParityMarks.OUTLINE, short?.outline)
        assertEquals(ParityMarks.OUTLINE, blank?.outline)
        assertEquals("#000000", clear?.outline)
        assertNull(ParityMarks.shapeCircle("circle", null, "#FFFFFF", 1))
        assertNull(ParityMarks.cellMark("circle", "#FFFFFF"))
        assertNull(ParityMarks.openCircle("circle", null, "#FFFFFF", "#CFCFCF", 1, arrowBulb = true))
        assertNull(ParityMarks.openCircle("circle", null, "#FFFFFF", null, 1, thermoBulb = true))
        assertEquals(ParityMarks.GREY, ParityMarks.shapeCircle("circle", null, "#FFFFFF", 1, thermoBulb = true)?.color)
        assertEquals(ParityMarks.GREY, ParityMarks.cellMark("circle", thermoBulb = true)?.color)
        assertNull(ParityMarks.openCircle("circle", null, "#999999", null, 1, betweenEnd = true))
        assertNull(ParityMarks.openCircle("circle", null, "#A8AEB6", null, 1))
        assertNull(ParityMarks.openCircle("circle", null, "#B0B7C3", null, 1, thermoBulb = true))
        assertNull(ParityMarks.openCircle("circle", null, "#34BBE6", "#34BBE6", 1, betweenEnd = true))
        assertNull(ParityMarks.openCircle("circle", null, "#FF0000", null, 1))
        assertNull(ParityMarks.shapeCircle("circle", null, "#999999", 1))
        assertEquals("#999999", ParityMarks.cellMark("circle", "#999999")?.color)
        assertNull(ParityMarks.openCircle("circle", "3", null, null, 1))
        assertNull(ParityMarks.openCircle("circle", null, null, null, 2))
        assertNull(ParityMarks.openCircle("rectangle", null, null, null, 1))
    }

    @Test
    fun theGreyIsVisibleOnPaperAndADigitStaysReadable() {
        val grey = Srgb.parse(ParityMarks.GREY)
        assertTrue(contrastRatio(grey, Readable.paper) >= 1.5)
        assertTrue(contrastRatio(Readable.given, grey) >= Readable.SMALL_TEXT)
    }
}

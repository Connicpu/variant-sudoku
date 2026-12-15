package dev.connie.sudoku

import dev.connie.sudoku.model.EMPTY
import dev.connie.sudoku.state.cellsHoldingColor
import dev.connie.sudoku.state.selectionAfterDoubleTap
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ColorSelectionTest {
    private val yellow = "#F4D35E"
    private val blue = "#1982C4"

    @Test
    fun doubleTapSelectsEveryCellWithThatExactColor() {
        val colors = MutableList<String?>(9) { null }
        colors[0] = yellow
        colors[4] = yellow
        colors[8] = yellow
        colors[2] = blue
        assertEquals(setOf(0, 4, 8), cellsHoldingColor(colors, yellow))
        assertEquals(setOf(2), cellsHoldingColor(colors, blue))
        assertTrue(0 in selectionAfterDoubleTap(List(9) { EMPTY }, colors, 4))
        assertEquals(setOf(0, 4, 8), selectionAfterDoubleTap(List(9) { EMPTY }, colors, 4))
    }

    @Test
    fun aDifferentColorIsLeftOut() {
        val colors = listOf<String?>(yellow, blue, yellow, null)
        val matches = cellsHoldingColor(colors, yellow)
        assertTrue(1 !in matches)
        assertTrue(3 !in matches)
        assertEquals(setOf(0, 2), matches)
        assertEquals(emptySet(), cellsHoldingColor(colors, ""))
    }

    @Test
    fun colorWinsOverAPlacedDigit() {
        val values = MutableList(6) { EMPTY }
        values[0] = 5
        values[1] = 5
        values[3] = 5
        val colors = MutableList<String?>(6) { null }
        colors[0] = yellow
        colors[2] = yellow
        assertEquals(setOf(0, 2), selectionAfterDoubleTap(values, colors, 0))
        assertEquals(setOf(0, 1, 3), selectionAfterDoubleTap(values, colors, 1))
    }

    @Test
    fun noColorKeepsTheDigitAndEmptyCellDoubleTap() {
        val values = MutableList(6) { EMPTY }
        values[0] = 9
        values[5] = 9
        val colors = MutableList<String?>(6) { null }
        assertEquals(setOf(0, 5), selectionAfterDoubleTap(values, colors, 0))
        assertEquals(setOf(2), selectionAfterDoubleTap(values, colors, 2))
        assertEquals(setOf(2), selectionAfterDoubleTap(values, 2))
    }
}

package dev.connie.sudoku

import dev.connie.sudoku.model.EMPTY
import dev.connie.sudoku.state.digitExhausted
import dev.connie.sudoku.state.placedDigitCount
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DigitCountTest {
    @Test
    fun aDigitIsExhaustedWhenPlacedOncePerRowIncludingUnderFog() {
        val values = MutableList(81) { EMPTY }
        repeat(8) { values[it] = 5 }
        assertEquals(8, placedDigitCount(values, 5))
        assertFalse(digitExhausted(values, 5, gridSize = 9))
        values[40] = 5
        assertEquals(9, placedDigitCount(values, 5))
        assertTrue(digitExhausted(values, 5, gridSize = 9))
        assertFalse(digitExhausted(values, 6, gridSize = 9))
        values[0] = 1
        assertEquals(1, placedDigitCount(values, 1))
        assertFalse(digitExhausted(values, 1, gridSize = 9))
        assertTrue(digitExhausted(List(4) { 2 }, 2, gridSize = 4))
    }
}

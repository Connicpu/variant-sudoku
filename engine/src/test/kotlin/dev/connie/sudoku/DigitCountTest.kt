package dev.connie.sudoku

import dev.connie.sudoku.model.EMPTY
import dev.connie.sudoku.state.digitExhausted
import dev.connie.sudoku.state.placedDigitCount
import dev.connie.sudoku.state.placementTargets
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DigitCountTest {
    @Test
    fun aDigitIsExhaustedWhenPlacedOncePerRowIncludingUnderFog() {
        val targets = placementTargets(digits = 1..9, solution = null, fallbackRows = 9)
        val values = MutableList(81) { EMPTY }
        repeat(8) { values[it] = 5 }
        assertEquals(8, placedDigitCount(values, 5))
        assertFalse(digitExhausted(values, 5, targets))
        values[40] = 5
        assertEquals(9, placedDigitCount(values, 5))
        assertTrue(digitExhausted(values, 5, targets))
        assertFalse(digitExhausted(values, 6, targets))
        values[0] = 1
        assertEquals(1, placedDigitCount(values, 1))
        assertFalse(digitExhausted(values, 1, targets))
        assertTrue(digitExhausted(List(4) { 2 }, 2, placementTargets(1..4, solution = null, fallbackRows = 4)))
    }

    @Test
    fun anIrregularGridUsesSolutionCountsAndIgnoresDigitsTheSolutionOmits() {
        val rows = 11
        val cols = 9
        val solution = MutableList(rows * cols) { EMPTY }
        var cursor = 0
        for (digit in 1..9) repeat(9) { solution[cursor++] = digit }
        val targets = placementTargets(digits = 1..9, solution = solution, fallbackRows = rows)
        assertEquals(9, targets[5])
        assertEquals(9, targets[1])
        assertFalse(targets.containsKey(0))
        val values = MutableList(rows * cols) { EMPTY }
        repeat(8) { values[it] = 5 }
        assertFalse(digitExhausted(values, 5, targets))
        values[8] = 5
        assertTrue(digitExhausted(values, 5, targets))
        val partial = solution.toMutableList().also { cells ->
            for (index in cells.indices) if (cells[index] == 9) cells[index] = EMPTY
        }
        val withoutNine = placementTargets(digits = 1..9, solution = partial, fallbackRows = rows)
        assertFalse(withoutNine.containsKey(9))
        assertFalse(digitExhausted(values, 9, withoutNine))
        assertFalse(digitExhausted(MutableList(rows * cols) { 9 }, 9, withoutNine))
    }
}

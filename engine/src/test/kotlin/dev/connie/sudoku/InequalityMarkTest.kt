package dev.connie.sudoku

import dev.connie.sudoku.draw.InequalityDirection
import dev.connie.sudoku.draw.inequalityDirection
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class InequalityMarkTest {
    @Test
    fun chevronPointsTowardTheSmallerCellOnEverySide() {
        val horizontal = listOf("r1c2", "r1c1")
        assertEquals(InequalityDirection(col = -1, row = 0), inequalityDirection(horizontal, "r1c1"))
        assertEquals(InequalityDirection(col = 1, row = 0), inequalityDirection(horizontal, "r1c2"))
        val vertical = listOf("r2c1", "r1c1")
        assertEquals(InequalityDirection(col = 0, row = -1), inequalityDirection(vertical, "r1c1"))
        assertEquals(InequalityDirection(col = 0, row = 1), inequalityDirection(vertical, "r2c1"))
    }

    @Test
    fun aMissingOrDiagonalMarkHasNoChevron() {
        assertNull(inequalityDirection(listOf("r1c1", "r1c2"), null))
        assertNull(inequalityDirection(listOf("r1c1", "r2c2"), "r1c1"))
        assertNull(inequalityDirection(listOf("r1c1", "r1c2"), "r3c3"))
    }
}

package dev.connie.sudoku

import dev.connie.sudoku.state.cellsWithAllCenterMarks
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CenterMarkHighlightTest {
    @Test
    fun aCellMatchesWhenItsCenterMarksContainEveryRequiredDigit() {
        val marks = listOf(
            listOf(1, 2),
            listOf(2, 1, 3),
            listOf(1),
            listOf(2),
            emptyList(),
            listOf(1, 3),
            listOf(1, 2, 9),
        )
        assertEquals(setOf(0, 1, 6), cellsWithAllCenterMarks(marks, listOf(1, 2)))
        assertEquals(setOf(0, 1, 6), cellsWithAllCenterMarks(marks, listOf(2, 1)))
        assertTrue(0 in cellsWithAllCenterMarks(marks, listOf(1, 2)))
    }

    @Test
    fun fewerMarksAndMissingDigitsAreLeftOut() {
        val marks = listOf(listOf(1, 2), listOf(1), listOf(1, 2, 3), emptyList())
        val matches = cellsWithAllCenterMarks(marks, listOf(1, 2))
        assertTrue(1 !in matches)
        assertTrue(3 !in matches)
        assertEquals(setOf(0, 2), matches)
    }

    @Test
    fun emptyRequiredMarksMatchNothing() {
        val marks = listOf(listOf(1, 2), emptyList(), listOf(4))
        assertEquals(emptySet(), cellsWithAllCenterMarks(marks, emptyList()))
    }

    @Test
    fun aSingleMarkMatchesThatDigitAndAnySuperset() {
        val marks = listOf(listOf(4), listOf(4, 5), listOf(5), emptyList(), listOf(4, 1, 9))
        assertEquals(setOf(0, 1, 4), cellsWithAllCenterMarks(marks, listOf(4)))
    }
}

package dev.connie.sudoku.generator

import org.junit.jupiter.api.Test
import kotlin.random.Random
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class AestheticTest {
    @Test
    fun aStraightRunScoresAboveAZigZag() {
        val straight = Clue.Thermo(listOf(0, 1, 2, 3))
        val zigzag = Clue.Thermo(listOf(0, 1, 9, 10, 18))
        assertTrue(lineSmoothness(straight.path) > lineSmoothness(zigzag.path))
        assertEquals(100, lineSmoothness(straight.path))
        assertTrue(lineSmoothness(zigzag.path) < 40)
        assertTrue(countTurns(straight.path) == 0)
        assertTrue(countTurns(zigzag.path) > 1)
    }

    @Test
    fun aSymmetricPairScoresAboveTwoUnrelatedShapes() {
        val line = Clue.Thermo(listOf(0, 1, 2))
        val mirror = Clue.Thermo(listOf(8, 7, 6))
        val other = Clue.Thermo(listOf(18, 19, 20))
        assertEquals(100, symmetryPercent(listOf(line, mirror), Symmetry.MirrorH))
        assertEquals(0, symmetryPercent(listOf(line, other), Symmetry.MirrorH))
        assertTrue(
            aestheticScore(listOf(line, mirror), Symmetry.MirrorH) >
                aestheticScore(listOf(line, other), Symmetry.MirrorH),
        )
        val spine = Clue.Thermo(listOf(4, 13, 22))
        assertEquals(100, symmetryPercent(listOf(spine), Symmetry.MirrorH))
    }

    @Test
    fun spreadOutCluesScoreAboveAClusterAndAnOverlapScoresLowest() {
        val far = listOf(Clue.Thermo(listOf(0, 1, 2)), Clue.Thermo(listOf(78, 79, 80)))
        val cluster = listOf(Clue.Thermo(listOf(0, 1, 2)), Clue.Thermo(listOf(9, 10, 11)))
        assertTrue(spreadPercent(far) > spreadPercent(cluster))
        val overlap = listOf(Clue.Thermo(listOf(0, 1, 2)), Clue.Thermo(listOf(2, 3, 4)))
        assertFalse(layoutIsClean(overlap))
        assertTrue(layoutIsClean(far))
        assertTrue(aestheticScore(far, Symmetry.Rot180) > aestheticScore(overlap, Symmetry.Rot180))
    }

    @Test
    fun aPlacedThermoLayoutIsSmoothCleanAndSymmetric() {
        val solution = banded()
        val placed = Layout(Random(1)).place(solution, Recipes.byName("thermo"))
        assertNotNull(placed)
        val thermos = placed.clues.filterIsInstance<Clue.Thermo>()
        assertTrue(thermos.size >= 6, "placed ${thermos.size}")
        val cells = thermos.flatMap { it.cells }
        assertEquals(cells.size, cells.toSet().size)
        for (thermo in thermos) {
            assertTrue(countTurns(thermo.path) <= 1)
            assertFalse(reverses(thermo.path))
        }
        assertTrue(layoutIsClean(placed.clues))
        assertTrue(symmetryPercent(placed.clues, placed.symmetry) >= 50, placed.symmetry.name)
        val jammed = listOf(Clue.Thermo(listOf(0, 1, 9)), Clue.Thermo(listOf(1, 2, 10)))
        assertTrue(aestheticScore(placed.clues, placed.symmetry) > aestheticScore(jammed, placed.symmetry))
    }

    /** First bands of a finished 9×9, so straight rising lines are easy to find. */
    private fun banded(): IntArray = intArrayOf(
        1, 2, 3, 4, 5, 6, 7, 8, 9,
        4, 5, 6, 7, 8, 9, 1, 2, 3,
        7, 8, 9, 1, 2, 3, 4, 5, 6,
        2, 3, 1, 5, 6, 4, 8, 9, 7,
        5, 6, 4, 8, 9, 7, 2, 3, 1,
        8, 9, 7, 2, 3, 1, 5, 6, 4,
        3, 1, 2, 6, 4, 5, 9, 7, 8,
        6, 4, 5, 9, 7, 8, 3, 1, 2,
        9, 7, 8, 3, 1, 2, 6, 4, 5,
    )
}

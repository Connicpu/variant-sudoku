package dev.connie.sudoku

import dev.connie.sudoku.draw.ArrowPill
import dev.connie.sudoku.draw.Plane
import org.junit.jupiter.api.Test
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ArrowPillTest {
    private val cell = 100f

    @Test
    fun adjacentCellsFormOneHorizontalOrVerticalPill() {
        val horizontal = ArrowPill.centerLine(listOf(Plane(450f, 50f), Plane(550f, 50f)), cell)
        assertEquals(Plane(450f, 50f), horizontal?.first)
        assertEquals(Plane(550f, 50f), horizontal?.second)
        val vertical = ArrowPill.centerLine(listOf(Plane(850f, 450f), Plane(850f, 350f)), cell)
        assertEquals(Plane(850f, 350f), vertical?.first)
        assertEquals(Plane(850f, 450f), vertical?.second)
        assertNull(ArrowPill.centerLine(listOf(Plane(450f, 50f)), cell))
        assertNull(ArrowPill.centerLine(listOf(Plane(450f, 50f), Plane(650f, 50f)), cell))
        assertNull(ArrowPill.centerLine(listOf(Plane(0f, 0f), Plane(100f, 0f), Plane(100f, 100f)), cell))
    }

    @Test
    fun theShaftLeavesThePillEdgeNearestTheFirstShaftCell() {
        val horizontal = listOf(Plane(450f, 50f), Plane(550f, 50f))
        val belowRight = ArrowPill.shaftAnchor(horizontal, Plane(550f, 150f), cell)
        assertEquals(550f, belowRight?.x ?: -1f, 0.5f)
        assertEquals(50f + cell * ArrowPill.RADIUS_CELLS, belowRight?.y ?: -1f, 0.5f)
        assertOnCapsule(belowRight!!, horizontal)

        val vertical = listOf(Plane(850f, 350f), Plane(850f, 450f))
        val leftOfBottom = ArrowPill.shaftAnchor(vertical, Plane(750f, 450f), cell)
        assertEquals(850f - cell * ArrowPill.RADIUS_CELLS, leftOfBottom?.x ?: -1f, 0.5f)
        assertEquals(450f, leftOfBottom?.y ?: -1f, 0.5f)
        assertOnCapsule(leftOfBottom!!, vertical)

        val pastTheEnd = ArrowPill.shaftAnchor(horizontal, Plane(650f, 50f), cell)
        assertEquals(550f + cell * ArrowPill.RADIUS_CELLS, pastTheEnd?.x ?: -1f, 0.5f)
        assertEquals(50f, pastTheEnd?.y ?: -1f, 0.5f)
        assertOnCapsule(pastTheEnd!!, horizontal)

        val angled = ArrowPill.shaftAnchor(horizontal, Plane(650f, 150f), cell)
        assertOnCapsule(angled!!, horizontal)
        assertTrue(angled.x > 550f && angled.y > 50f)
    }

    @Test
    fun aSingleCellKeepsTheCircleRadius() {
        assertEquals(0.36f, ArrowPill.RADIUS_CELLS)
        assertNull(ArrowPill.shaftAnchor(listOf(Plane(50f, 50f)), Plane(150f, 50f), cell))
    }

    private fun assertOnCapsule(point: Plane, centers: List<Plane>) {
        val (start, end) = ArrowPill.centerLine(centers, cell)!!
        val radius = cell * ArrowPill.RADIUS_CELLS
        val axis = end - start
        val length = axis.length()
        val along = axis * (1f / length)
        val fromStart = (point - start).dot(along).coerceIn(0f, length)
        val foot = start + along * fromStart
        val distance = hypot((point.x - foot.x).toDouble(), (point.y - foot.y).toDouble())
        assertTrue(abs(distance - radius) < 0.6, "distance $distance radius $radius")
    }
}

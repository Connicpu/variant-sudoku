package dev.connie.sudoku.generator

import dev.connie.sudoku.engine.load
import dev.connie.sudoku.model.*
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PartialViewTest {
    private val grid = Puzzle(id = "p", title = "p", rows = 9, cols = 9, digits = (1..9).toList(), boxRows = 3, boxCols = 3, constraints = listOf(RowsSpec())).load().grid
    private fun item(spec: ConstraintSpec) = SpecSplitter.split(listOf(spec)).single()
    private fun use(spec: ConstraintSpec, vararg visible: String, fogReach: Boolean = false) =
        PartialView.use(item(spec), grid, { it in visible.toSet() }, outsideCovered = false, fogReach = fogReach)

    @Test
    fun aThermoUsesItsVisibleBulbSegmentAndOnlyDistinctnessElsewhere() {
        val thermo = ThermometerSpec(lines = listOf(listOf("r1c1", "r1c2", "r1c3", "r1c4", "r1c5", "r1c6")))
        val u = use(thermo, "r1c1", "r1c2", "r1c4", "r1c5")
        assertEquals(listOf<ConstraintSpec>(ThermometerSpec(lines = listOf(listOf("r1c1", "r1c2"))), KillerSpec(cages = listOf(CageSpec(cells = listOf("r1c4", "r1c5"))))), u.specs)
        assertTrue(use(thermo, "r1c3").empty)
    }

    @Test
    fun thermoFogReachFollowsLineOnlyAndNeverRevealsAFoggedBulb() {
        // Lit bulb extends one cell along the line into fog, not deeper and not to non-consecutive neighbors.
        val bent = ThermometerSpec(lines = listOf(listOf("r1c1", "r1c2", "r2c2", "r2c1")))
        assertEquals(
            listOf<ConstraintSpec>(ThermometerSpec(lines = listOf(listOf("r1c1", "r1c2")))),
            use(bent, "r1c1", fogReach = true).specs,
            "r2c1 touches r1c1 but is not consecutive on the thermo",
        )
        assertEquals(
            listOf<ConstraintSpec>(ThermometerSpec(lines = listOf(listOf("r1c1", "r1c2", "r2c2")))),
            use(bent, "r1c1", "r1c2", fogReach = true).specs,
        )

        // Secret Kettle regression: r1c2 -> r1c3 -> r2c2 with only r2c2 lit.
        // r1c2 is king-adjacent to r2c2 but NOT consecutive on the thermo; only r1c3 is reached,
        // and because the bulb at r1c2 is fogged, direction is unseen (distinctness only).
        val kettle = ThermometerSpec(lines = listOf(listOf("r1c2", "r1c3", "r2c2")))
        val kettleUse = use(kettle, "r2c2", fogReach = true)
        assertFalse(kettleUse.whole)
        assertEquals(
            listOf<ConstraintSpec>(KillerSpec(cages = listOf(CageSpec(cells = listOf("r1c3", "r2c2"))))),
            kettleUse.specs,
        )

        // Even when a fogged bulb is consecutive to a lit cell, the bulb itself is not visible,
        // so direction stays unseen (distinctness only, never ThermometerSpec).
        val straight = ThermometerSpec(lines = listOf(listOf("r1c1", "r1c2", "r1c3")))
        val midLit = use(straight, "r1c2", fogReach = true)
        assertFalse(midLit.whole)
        assertEquals(
            listOf<ConstraintSpec>(KillerSpec(cages = listOf(CageSpec(cells = listOf("r1c1", "r1c2", "r1c3"))))),
            midLit.specs,
        )
    }

    @Test
    fun aCageUsesItsTotalOnlyWhenTheLabelCellIsVisible() {
        val cage = KillerSpec(cages = listOf(CageSpec(cells = listOf("r1c1", "r1c2", "r2c1"), sum = 10)))
        assertEquals(listOf<ConstraintSpec>(KillerSpec(cages = listOf(CageSpec(cells = listOf("r1c1", "r1c2"), sum = 10, op = "<=")))), use(cage, "r1c1", "r1c2").specs)
        assertEquals(listOf<ConstraintSpec>(KillerSpec(cages = listOf(CageSpec(cells = listOf("r1c2", "r2c1"))))), use(cage, "r1c2", "r2c1").specs)
        // With fogReach, a fogged label cell is still unread; a lit label reaches orthogonally adjacent cage cells with <= (never =).
        assertEquals(listOf<ConstraintSpec>(KillerSpec(cages = listOf(CageSpec(cells = listOf("r1c1", "r1c2", "r2c1"))))), use(cage, "r1c2", "r2c1", fogReach = true).specs)
        assertEquals(listOf<ConstraintSpec>(KillerSpec(cages = listOf(CageSpec(cells = listOf("r1c1", "r1c2", "r2c1"), sum = 10, op = "<=")))), use(cage, "r1c1", fogReach = true).specs)
    }

    @Test
    fun anArrowNeedsItsBulbAndAMarkNeedsOneOfItsCells() {
        val arrow = ArrowsSpec(arrows = listOf(ArrowSpec(bulb = listOf("r1c1"), lines = listOf(listOf("r1c1", "r1c2", "r1c3")))))
        assertEquals(listOf(grid.indexOf("r1c1") to listOf(grid.indexOf("r1c2"))), use(arrow, "r1c1", "r1c2").arrows)
        assertTrue(use(arrow, "r1c2", "r1c3").empty)
        // With fogReach, a fogged bulb still gives nothing; a lit bulb reaches only the consecutive shaft cell.
        assertTrue(use(arrow, "r1c2", "r1c3", fogReach = true).empty)
        assertEquals(listOf(grid.indexOf("r1c1") to listOf(grid.indexOf("r1c2"))), use(arrow, "r1c1", fogReach = true).arrows)
        val dots = SpecSplitter.split(listOf(KropkiSpec(white = listOf(DigitEdge(listOf("r1c1", "r1c2"))), black = listOf(DigitEdge(listOf("r5c5", "r5c6"))))))
        assertEquals(setOf("r1c1", "r1c2"), dots[0].cells)
        assertTrue(PartialView.use(dots[0], grid, { it == "r1c2" }, false).whole)
        assertTrue(PartialView.use(dots[1], grid, { it == "r1c2" }, false).empty)
    }

    @Test
    fun linesUseVisibleRunsAndNeverHiddenCells() {
        val whisper = GermanWhisperSpec(lines = listOf(listOf("r1c1", "r1c2", "r1c3", "r1c4")))
        assertEquals(listOf<ConstraintSpec>(GermanWhisperSpec(lines = listOf(listOf("r1c1", "r1c2")))), use(whisper, "r1c1", "r1c2", "r1c4").specs)
        assertEquals(listOf<ConstraintSpec>(GermanWhisperSpec(lines = listOf(listOf("r1c1", "r1c2", "r1c3")))), use(whisper, "r1c2", fogReach = true).specs)
        val between = BetweenSpec(lines = listOf(listOf("r1c1", "r1c2", "r1c3", "r1c4")))
        assertEquals(listOf<ConstraintSpec>(BetweenSpec(lines = listOf(listOf("r1c1", "r1c3", "r1c4")))), use(between, "r1c1", "r1c3", "r1c4").specs)
        assertTrue(use(between, "r1c2", "r1c3", "r1c4").empty)
        assertTrue(use(between, "r1c2", "r1c3", "r1c4", fogReach = true).empty)
        assertTrue(SpecSplitter.cellsOf(use(between, "r1c1", "r1c3", "r1c4").specs.single()).none { it == "r1c2" })
    }
}

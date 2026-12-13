package dev.connie.sudoku.generator

import dev.connie.sudoku.engine.load
import dev.connie.sudoku.grid.SolveState
import dev.connie.sudoku.model.*
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ClueLogicTest {
    private val nine = Puzzle(id = "c", title = "c", rows = 9, cols = 9, digits = (1..9).toList(), boxRows = 3, boxCols = 3, constraints = listOf(RowsSpec(), ColumnsSpec(), BoxesSpec()))
    private val grid = nine.load().grid
    private val houses = (0 until 9).map { grid.row(it) } + (0 until 9).map { grid.column(it) } + grid.boxes!!
    private fun at(a: String) = grid.indexOf(a)

    @Test
    fun aCageThatMustHoldDigitsClearsThemFromItsHouses() {
        val s = SolveState.initial(grid, IntArray(81) { EMPTY })
        CluePointing(grid, listOf(at("r1c1"), at("r1c2")), 3, houses).eliminate(s)
        for (a in listOf("r1c5", "r1c9", "r2c2", "r3c3")) {
            assertFalse(s.allows(at(a), 1), a)
            assertFalse(s.allows(at(a), 2), a)
        }
        assertTrue(s.allows(at("r2c4"), 1))
        assertTrue(s.allows(at("r1c1"), 1))
    }

    @Test
    fun aCageWithManyCombinationsRequiresOnlyTheirCommonDigits() {
        val s = SolveState.initial(grid, IntArray(81) { EMPTY })
        // 3 cells summing to 23: only {6,8,9}; a 2-cell 10 cage has many combinations and needs nothing.
        CluePointing(grid, listOf(at("r5c1"), at("r5c2"), at("r5c3")), 23, houses).eliminate(s)
        assertFalse(s.allows(at("r5c9"), 9))
        assertFalse(s.allows(at("r5c9"), 6))
        assertTrue(s.allows(at("r5c9"), 7))
        val t = SolveState.initial(grid, IntArray(81) { EMPTY })
        CluePointing(grid, listOf(at("r9c1"), at("r9c2")), 10, houses).eliminate(t)
        assertTrue((1..9).all { t.allows(at("r9c9"), it) })
    }

    @Test
    fun theFortyFiveRuleGivesInniesAndOuties() {
        val cages = listOf(
            0 to CageSpec(listOf("r1c1", "r1c2", "r1c3", "r1c4"), 10),
            1 to CageSpec(listOf("r1c5", "r1c6", "r1c7"), 21),
        )
        val derived = Innies.derive(grid, listOf("row 1" to grid.row(0)), cages)
        assertEquals(listOf(Innies.Derived(listOf("r1c8", "r1c9"), 14, true, "row 1", setOf(0, 1))), derived)
        val sticking = listOf(
            0 to CageSpec(listOf("r1c1", "r1c2", "r1c3", "r1c4", "r1c5"), 20),
            1 to CageSpec(listOf("r1c6", "r1c7", "r1c8", "r1c9", "r2c9"), 30),
        )
        assertEquals(listOf("r2c9"), Innies.derive(grid, listOf("row 1" to grid.row(0)), sticking).single().cells)
        assertEquals(5, Innies.derive(grid, listOf("row 1" to grid.row(0)), sticking).single().sum)
    }

    @Test
    fun aSingleMarkKropkiOrXvSpecUsesTheEitherCellRule() {
        for (spec in listOf(KropkiSpec(white = listOf(DigitEdge(listOf("r1c1", "r1c2")))), XvSpec(x = listOf(listOf("r1c1", "r1c2"))))) {
            val part = SpecSplitter.split(listOf(spec)).single()
            assertTrue(part.together, spec.toString())
            assertTrue(PartialView.use(part, grid, { it == "r1c2" }, false).whole)
        }
        assertFalse(SpecSplitter.split(listOf(XvSpec(x = listOf(listOf("r1c1", "r1c2")), negative = true))).single().together)
    }

    @Test
    fun anEliminationNeedingTwoThermosIsAnAha() {
        val four = Puzzle(
            id = "four", title = "four", rows = 4, cols = 4, digits = listOf(1, 2, 3, 4), boxRows = 2, boxCols = 2,
            solution = "1234341221434321".map { it - '0' },
            constraints = listOf(RowsSpec(), ColumnsSpec(), BoxesSpec(), ThermometerSpec(lines = listOf(listOf("r1c1", "r1c2", "r1c3"), listOf("r1c2", "r2c2")))),
        )
        val log = TracedSolver.solve(four.load())
        val aha = log.aha.filter { it.kind == StepKind.Elimination && it.cell == 5 }
        assertTrue(aha.any { it.sources == setOf(Source.Clue("thermometer-3#0"), Source.Clue("thermometer-3#1")) }, log.aha.toString())
    }
}

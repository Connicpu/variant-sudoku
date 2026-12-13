package dev.connie.sudoku.generator

import dev.connie.sudoku.engine.load
import dev.connie.sudoku.grid.SolveState
import dev.connie.sudoku.model.*
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TechniquesTest {
    private val puzzle = Puzzle(id = "t", title = "t", rows = 9, cols = 9, digits = (1..9).toList(), boxRows = 3, boxCols = 3, constraints = listOf(RowsSpec(), ColumnsSpec(), BoxesSpec()))
    private val grid = puzzle.load().grid
    private val logic = HouseLogic(grid, (0 until 9).map { grid.row(it) } + (0 until 9).map { grid.column(it) }, grid.boxes!!)
    private fun empty() = SolveState.initial(grid, IntArray(81) { EMPTY })
    private fun at(a: String) = grid.indexOf(a)

    @Test
    fun pointingClearsTheRestOfTheRow() {
        val s = empty()
        for (a in listOf("r2c1", "r2c2", "r2c3", "r3c1", "r3c2", "r3c3", "r1c3")) s.remove(at(a), 5)
        logic.runner(Technique.POINTING)(s)
        assertFalse(s.allows(at("r1c4"), 5))
        assertFalse(s.allows(at("r1c9"), 5))
        assertTrue(s.allows(at("r1c1"), 5))
        assertTrue(s.allows(at("r2c4"), 5))
    }

    @Test
    fun claimingClearsTheRestOfTheBox() {
        val s = empty()
        for (c in 4..9) s.remove(at("r1c$c"), 5)
        logic.runner(Technique.CLAIMING)(s)
        assertFalse(s.allows(at("r2c2"), 5))
        assertFalse(s.allows(at("r3c3"), 5))
        assertTrue(s.allows(at("r1c1"), 5))
        assertTrue(s.allows(at("r2c4"), 5))
    }

    @Test
    fun hiddenPairKeepsOnlyThePair() {
        val s = empty()
        for (c in 3..9) { s.remove(at("r1c$c"), 1); s.remove(at("r1c$c"), 2) }
        logic.runner(Technique.HIDDEN_PAIR)(s)
        assertEquals(listOf(1, 2), grid.codec.digitsIn(s.candidates[at("r1c1")]))
        assertEquals(listOf(1, 2), grid.codec.digitsIn(s.candidates[at("r1c2")]))
        assertEquals(7, grid.codec.digitsIn(s.candidates[at("r1c3")]).size)
    }

    @Test
    fun partialArrowBoundsBulbAndVisibleShaft() {
        val s = empty()
        for (d in 1..5) { s.remove(at("r1c2"), d); s.remove(at("r1c3"), d) } // shaft cells 6..9 each
        PartialArrow(grid, at("r1c1"), listOf(at("r1c2"))).eliminate(s)
        assertEquals(listOf(6, 7, 8, 9), grid.codec.digitsIn(s.candidates[at("r1c1")]))
        PartialArrow(grid, at("r2c1"), listOf(at("r1c2"), at("r1c3"))).eliminate(s)
        assertTrue(grid.codec.digitsIn(s.candidates[at("r2c1")]).isEmpty()) // 6+6 > 9: contradiction
    }
}

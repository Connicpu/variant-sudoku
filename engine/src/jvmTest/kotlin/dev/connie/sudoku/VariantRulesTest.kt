package dev.connie.sudoku

import dev.connie.sudoku.engine.load
import dev.connie.sudoku.io.PuzzleJson
import dev.connie.sudoku.model.AntiKnightSpec
import dev.connie.sudoku.model.CageSpec
import dev.connie.sudoku.model.CellSumGroupSpec
import dev.connie.sudoku.model.CellSumSpec
import dev.connie.sudoku.model.DutchFlatMatesSpec
import dev.connie.sudoku.model.KillerSpec
import dev.connie.sudoku.model.NegativeSumSpec
import dev.connie.sudoku.model.NonconsecutiveSpec
import dev.connie.sudoku.model.PalindromeSpec
import dev.connie.sudoku.model.PseudokuSpec
import dev.connie.sudoku.model.XvSpec
import dev.connie.sudoku.samples.SamplePuzzles
import dev.connie.sudoku.solver.CheckUnique
import dev.connie.sudoku.solver.Solver
import org.junit.jupiter.api.Test
import java.nio.file.Files
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class VariantRulesTest {
    @Test
    fun negativeSumsForbidTheListedTotals() {
        val spec = NegativeSumSpec(sums = listOf(3))
        assertTrue(evaluate(pair(1, 2), spec).isNotEmpty())
        assertClean(evaluate(pair(1, 3), spec))
        val xv = XvSpec(forbiddenSums = listOf(7))
        assertTrue(evaluate(pair(3, 4), xv).isNotEmpty())
        assertClean(evaluate(pair(3, 5), xv))
        val marked = XvSpec(x = listOf(listOf("r1c1", "r1c2")), xSum = 7, forbiddenSums = listOf(7))
        assertClean(evaluate(pair(3, 4), marked))
        assertTrue(evaluate(place(1, 2, 3, 1, 3, 4), marked).isNotEmpty())
    }

    @Test
    fun nonconsecutiveCanCoverTheGridOrACellSet() {
        assertTrue(evaluate(pair(1, 2), NonconsecutiveSpec()).isNotEmpty())
        assertClean(evaluate(pair(1, 3), NonconsecutiveSpec()))
        val scoped = NonconsecutiveSpec(cells = listOf("r1c1", "r1c2"))
        assertTrue(evaluate(pair(1, 2), scoped).isNotEmpty())
        assertClean(evaluate(place(1, 1, 1, 2, 1, 2), scoped))
    }

    @Test
    fun countingPalindromeMatchesCountsAndOrder() {
        val line = listOf("r1c1", "r1c2", "r1c3")
        val counting = PalindromeSpec(lines = listOf(line), counting = true)
        assertClean(evaluate(four("2 1 2 .", ". . . .", ". . . .", ". . . ."), counting))
        assertTrue(evaluate(four("1 2 1 .", ". . . .", ". . . .", ". . . ."), counting).isNotEmpty())
        assertTrue(evaluate(four("2 2 2 .", ". . . .", ". . . .", ". . . ."), counting).isNotEmpty())
        val fours = PalindromeSpec(
            lines = listOf(listOf("r1c1", "r1c2", "r1c3", "r1c4")),
            counting = true,
        )
        assertClean(evaluate(four("4 4 4 4", ". . . .", ". . . .", ". . . ."), fours))
        assertTrue(evaluate(four("2 2 2 2", ". . . .", ". . . .", ". . . ."), fours).isNotEmpty())
    }

    @Test
    fun dutchFlatMatesNeedOneVerticalNeighbour() {
        val spec = DutchFlatMatesSpec()
        assertClean(evaluate(place(1, 1, 5, 2, 1, 9), spec))
        assertTrue(evaluate(place(1, 1, 5, 2, 1, 8), spec).isNotEmpty())
        assertClean(evaluate(place(2, 1, 5, 1, 1, 1), spec))
        assertTrue(
            evaluate(
                cells(Triple(2, 1, 5), Triple(1, 1, 2), Triple(3, 1, 8)),
                spec,
            ).isNotEmpty(),
        )
        val small = DutchFlatMatesSpec(digit = 2, above = 1, below = 4)
        assertClean(evaluate(four("1 . . .", "2 . . .", ". . . .", ". . . ."), small))
        assertTrue(evaluate(four("2 . . .", "3 . . .", ". . . .", ". . . ."), small).isNotEmpty())
    }

    @Test
    fun cagesAcceptAnOperatorOrAContainedDigit() {
        val greater = KillerSpec(
            cages = listOf(CageSpec(listOf("r1c1", "r1c2"), sum = 3, op = ">")),
            unique = false,
        )
        assertTrue(evaluate(pair(1, 1), greater).isNotEmpty())
        assertClean(evaluate(pair(1, 3), greater))
        val contains = KillerSpec(
            cages = listOf(CageSpec(listOf("r1c1", "r1c2"), contains = listOf(7))),
            unique = false,
        )
        assertTrue(evaluate(pair(1, 2), contains).isNotEmpty())
        assertClean(evaluate(pair(1, 7), contains))
    }

    @Test
    fun aNamedSetOfCellsSumsToTheClue() {
        val spec = CellSumSpec(groups = listOf(CellSumGroupSpec(listOf("r1c1", "r1c2"), 5)))
        assertClean(evaluate(pair(2, 3), spec))
        assertTrue(evaluate(pair(1, 1), spec).isNotEmpty())
        val repeats = CellSumSpec(groups = listOf(CellSumGroupSpec(listOf("r1c1", "r1c2"), 4)))
        assertClean(evaluate(pair(2, 2), repeats))
    }

    @Test
    fun pseudokuAllowsExactlyOneRepeatInAHouse() {
        val spec = PseudokuSpec(houses = listOf("rows"))
        assertClean(evaluate(four("1 1 2 3", ". . . .", ". . . .", ". . . ."), spec))
        assertTrue(evaluate(four("1 2 3 4", ". . . .", ". . . .", ". . . ."), spec).isNotEmpty())
        assertTrue(evaluate(four("1 1 1 2", ". . . .", ". . . .", ". . . ."), spec).isNotEmpty())
        assertTrue(evaluate(four("1 1 2 2", ". . . .", ". . . .", ". . . ."), spec).isNotEmpty())
    }

    @Test
    fun catalogJsonRoundTripsTheNewRules() {
        val text = """
            {
              "id": "rules",
              "title": "rules",
              "rows": 4,
              "cols": 4,
              "digits": [1, 2, 3, 4],
              "constraints": [
                { "type": "little-killer", "clues": [{ "cells": ["r1c1", "r2c2"], "sum": 5, "direction": "DR", "start": "r1c1" }] },
                { "type": "x-sum", "clues": [{ "side": "left", "index": 0, "value": 6 }] },
                { "type": "skyscraper", "clues": [{ "side": "top", "index": 0, "value": 2 }] },
                { "type": "negative-sum", "sums": [3] },
                { "type": "nonconsecutive", "cells": ["r1c1", "r1c2"] },
                { "type": "palindrome", "lines": [["r1c1", "r1c2", "r1c3"]], "counting": true },
                { "type": "dutch-flat-mates", "digit": 2, "above": 1, "below": 4 },
                { "type": "killer", "unique": false, "cages": [{ "cells": ["r1c1", "r1c2"], "sum": 3, "op": ">", "contains": [1] }] },
                { "type": "cell-sum", "groups": [{ "cells": ["r2c1", "r2c2"], "sum": 5 }] },
                { "type": "pseudoku", "houses": ["rows", "columns"] }
              ]
            }
        """.trimIndent()
        val puzzle = PuzzleJson.decode(text)
        assertEquals(10, puzzle.load().constraints.size)
        val again = PuzzleJson.decode(PuzzleJson.encode(puzzle))
        assertEquals(puzzle.constraints, again.constraints)
    }

    @Test
    fun aPlainNineCountsWithinAFewSeconds() {
        val classic = SamplePuzzles.byId("classic-9")
        val started = System.nanoTime()
        val plain = Solver(classic.load(), limit = 2, nodeLimit = 200_000).solve()
        val millis = (System.nanoTime() - started) / 1_000_000
        assertTrue(plain.unique, "classic nodes=${plain.nodes}")
        assertTrue(millis < 3_000, "classic took ${millis}ms and ${plain.nodes} nodes")
        val knight = classic.copy(constraints = classic.constraints + AntiKnightSpec())
        val knightStarted = System.nanoTime()
        val extra = Solver(knight.load(), limit = 2, nodeLimit = 200_000).solve()
        val knightMillis = (System.nanoTime() - knightStarted) / 1_000_000
        assertTrue(extra.complete || extra.solutions.size == 2, "anti-knight nodes=${extra.nodes}")
        assertTrue(knightMillis < 5_000, "anti-knight took ${knightMillis}ms and ${extra.nodes} nodes")
    }

    @Test
    fun checkUniqueReportsACatalogFile() {
        val file = Files.createTempFile("classic-4", ".json").toFile()
        file.writeText(PuzzleJson.encode(SamplePuzzles.byId("classic-4")))
        assertEquals(0, CheckUnique.run(arrayOf(file.path)))
        val report = CheckUnique.report(SamplePuzzles.byId("classic-4"))
        assertEquals(1, report.solutions)
        assertTrue(report.complete)
        assertFalse(report.text.isBlank())
        file.delete()
    }
}

private fun pair(left: Int, right: Int): String = place(1, 1, left, 1, 2, right)

private fun place(r1: Int, c1: Int, d1: Int, r2: Int, c2: Int, d2: Int): String =
    cells(Triple(r1, c1, d1), Triple(r2, c2, d2))

private fun cells(vararg placed: Triple<Int, Int, Int>): String = buildString {
    val byCell = placed.associate { (row, col, digit) -> (row to col) to digit }
    for (row in 1..9) {
        append((1..9).joinToString(" ") { col -> byCell[row to col]?.toString() ?: "." })
        append('\n')
    }
}

private fun four(vararg rows: String): String = rows.joinToString("\n")

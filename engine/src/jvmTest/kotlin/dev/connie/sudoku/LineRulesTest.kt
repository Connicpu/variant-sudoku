package dev.connie.sudoku

import dev.connie.sudoku.catalog.variantTags
import dev.connie.sudoku.engine.load
import dev.connie.sudoku.io.PuzzleImporter
import dev.connie.sudoku.io.PuzzleJson
import dev.connie.sudoku.io.SudokuPadScl
import dev.connie.sudoku.model.LineFeature
import dev.connie.sudoku.model.NabnerSpec
import dev.connie.sudoku.model.ParityLineSpec
import dev.connie.sudoku.model.Puzzle
import dev.connie.sudoku.model.RowsSpec
import dev.connie.sudoku.model.ZipperSpec
import dev.connie.sudoku.solver.Solver
import kotlinx.serialization.json.jsonObject
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LineRulesTest {
    @Test
    fun oddZipperSumsToTheCentreAndEvenZipperSharesOneTotal() {
        val odd = ZipperSpec(lines = listOf(listOf("r1c1", "r1c2", "r1c3")))
        assertClean(evaluate("1 5 4 . . . . . .\n" + emptyRow(8), odd))
        assertTrue(evaluate("1 6 4 . . . . . .\n" + emptyRow(8), odd).isNotEmpty())
        assertTrue(evaluate("9 9 1 . . . . . .\n" + emptyRow(8), odd).isNotEmpty())
        val even = ZipperSpec(lines = listOf(listOf("r1c1", "r1c2", "r1c3", "r1c4")))
        assertClean(evaluate("1 2 3 4 . . . . .\n" + emptyRow(8), even))
        assertTrue(evaluate("1 2 4 6 . . . . .\n" + emptyRow(8), even).isNotEmpty())
        val forced = puzzle(odd).load().propagate(parseDiagram("1 . 2 . . . . . .\n" + emptyRow(8)))
        assertEquals(listOf(3), forced.digitsAt(1))
    }

    @Test
    fun nabnerForbidsAnyConsecutivePairAndAllowsRepeats() {
        val line = NabnerSpec(lines = listOf(listOf("r1c1", "r1c2", "r1c3")))
        assertClean(evaluate("1 1 3 . . . . . .\n" + emptyRow(8), line))
        assertClean(evaluate("2 4 2 . . . . . .\n" + emptyRow(8), line))
        assertTrue(evaluate("1 2 4 . . . . . .\n" + emptyRow(8), line).isNotEmpty())
        assertTrue(evaluate("5 5 6 . . . . . .\n" + emptyRow(8), line).isNotEmpty())
        val cleared = puzzle(line).load().propagate(parseDiagram("1 . . . . . . . .\n" + emptyRow(8)))
        assertTrue(2 !in cleared.digitsAt(1))
        assertTrue(2 !in cleared.digitsAt(2))
        assertTrue(1 in cleared.digitsAt(1))
    }

    @Test
    fun parityLineAlternatesAlongNeighbours() {
        val line = ParityLineSpec(lines = listOf(listOf("r1c1", "r1c2", "r1c3", "r1c4")))
        assertClean(evaluate("1 2 1 4 . . . . .\n" + emptyRow(8), line))
        assertTrue(evaluate("1 2 4 . . . . . .\n" + emptyRow(8), line).isNotEmpty())
        val conflicts = evaluate("1 2 4 . . . . . .\n" + emptyRow(8), line)
        assertTrue(conflicts.first().cells.map { it.toAddress() }.containsAll(listOf("r1c2", "r1c3")))
        val forced = puzzle(line).load().propagate(parseDiagram("1 . . . . . . . .\n" + emptyRow(8)))
        assertTrue(forced.digitsAt(1).all { it % 2 == 0 })
        assertTrue(forced.digitsAt(2).all { it % 2 == 1 })
        assertTrue(forced.digitsAt(3).all { it % 2 == 0 })
    }

    @Test
    fun solverFindsTheUniqueSmallExamples() {
        val zipper = Puzzle(
            id = "zipper",
            title = "zipper",
            rows = 1,
            cols = 4,
            digits = listOf(1, 2, 3, 4),
            givens = mapOf("r1c1" to 1, "r1c2" to 2),
            constraints = listOf(
                RowsSpec(),
                ZipperSpec(lines = listOf(listOf("r1c1", "r1c2", "r1c3", "r1c4"))),
            ),
        )
        val zipped = Solver(zipper.load(), limit = 2, nodeLimit = 20_000).solve()
        assertTrue(zipped.unique, "zipper nodes=${zipped.nodes}")
        assertEquals(listOf(1, 2, 3, 4), zipped.solutions.single())

        val nabner = Puzzle(
            id = "nabner",
            title = "nabner",
            rows = 1,
            cols = 3,
            digits = listOf(1, 2),
            givens = mapOf("r1c1" to 1, "r1c3" to 1),
            constraints = listOf(NabnerSpec(lines = listOf(listOf("r1c1", "r1c2", "r1c3")))),
        )
        val nabbed = Solver(nabner.load(), limit = 2, nodeLimit = 20_000).solve()
        assertTrue(nabbed.unique, "nabner nodes=${nabbed.nodes}")
        assertEquals(listOf(1, 1, 1), nabbed.solutions.single())

        val parity = Puzzle(
            id = "parity-line",
            title = "parity-line",
            rows = 1,
            cols = 4,
            digits = listOf(1, 2),
            givens = mapOf("r1c1" to 1),
            constraints = listOf(ParityLineSpec(lines = listOf(listOf("r1c1", "r1c2", "r1c3", "r1c4")))),
        )
        val alternated = Solver(parity.load(), limit = 2, nodeLimit = 20_000).solve()
        assertTrue(alternated.unique, "parity nodes=${alternated.nodes}")
        assertEquals(listOf(1, 2, 1, 2), alternated.solutions.single())
    }

    @Test
    fun importersRecogniseTheThreeLinesAndCatalogTags() {
        val fpuzzles = """
            {
              "size": 4,
              "grid": [[{},{},{},{}],[{},{},{},{}],[{},{},{},{}],[{},{},{},{}]],
              "nabner": [{"lines": [["R1C1", "R1C2", "R1C3"]]}],
              "parityline": [{"lines": [["R2C1", "R2C2", "R2C3", "R2C4"]]}]
            }
        """.trimIndent()
        val imported = PuzzleImporter.import(fpuzzles)
        assertTrue(imported.puzzle.constraints.any { it is NabnerSpec })
        assertTrue(imported.puzzle.constraints.any { it is ParityLineSpec })
        assertTrue(imported.puzzle.features.any { it is LineFeature && it.style == "nabner" })
        assertTrue(imported.puzzle.features.any { it is LineFeature && it.style == "parity-line" })
        assertEquals(listOf("nabner", "parity-line"), variantTags(imported.puzzle))

        val pad = PuzzleJson.json.parseToJsonElement(
            """
            {
              "cells": [[{},{},{},{}],[{},{},{},{}],[{},{},{},{}],[{},{},{},{}]],
              "metadata": {"rules": "Digits on a zipper line sum to the centre."},
              "lines": [{"wayPoints": [[0.5, 0.5], [0.5, 2.5]], "color": "#4A5560"}]
            }
            """.trimIndent(),
        ).jsonObject
        val fromPad = SudokuPadScl.import(pad)
        assertTrue(fromPad.puzzle.constraints.any { it is ZipperSpec })
        assertTrue(fromPad.puzzle.features.any { it is LineFeature && it.style == "zipper" })
        assertTrue("zipper" in variantTags(fromPad.puzzle))
    }
}

private fun emptyRow(count: Int) = List(count) { ". . . . . . . . ." }.joinToString("\n")

private fun puzzle(vararg specs: dev.connie.sudoku.model.ConstraintSpec) = Puzzle(
    id = "p",
    title = "p",
    rows = 9,
    cols = 9,
    digits = (1..9).toList(),
    boxRows = 3,
    boxCols = 3,
    constraints = specs.toList(),
)

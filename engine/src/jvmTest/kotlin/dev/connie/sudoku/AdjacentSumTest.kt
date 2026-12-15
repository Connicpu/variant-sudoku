package dev.connie.sudoku

import dev.connie.sudoku.engine.load
import dev.connie.sudoku.io.PuzzleImporter
import dev.connie.sudoku.io.diagonalAttackSpecs
import dev.connie.sudoku.io.textGlobalSpecs
import dev.connie.sudoku.model.AntiKingSpec
import dev.connie.sudoku.model.AntiQueenSpec
import dev.connie.sudoku.model.EMPTY
import dev.connie.sudoku.model.KillerSpec
import dev.connie.sudoku.model.NegativeSumSpec
import dev.connie.sudoku.model.Puzzle
import dev.connie.sudoku.model.XvSpec
import dev.connie.sudoku.samples.SamplePuzzles
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AdjacentSumTest {
    @Test
    fun orthogonalNeighboursCannotMakeAForbiddenSum() {
        val rule = NegativeSumSpec(sums = listOf(9))
        assertTrue(evaluate(mark(1, 1, 4, 1, 2, 5), rule).isNotEmpty())
        assertTrue(evaluate(mark(1, 1, 4, 2, 2, 5), rule).isEmpty())
        assertTrue(evaluate(mark(1, 1, 2, 1, 2, 3), rule).isEmpty())
        val loaded = SamplePuzzles.byId("classic-9").copy(
            constraints = Puzzle.classicHouses() + rule,
        ).load()
        val values = IntArray(81) { EMPTY }
        values[0] = 4
        val state = loaded.propagate(values)
        assertFalse(state.allows(1, 5))
        assertTrue(state.allows(1, 3))
    }

    @Test
    fun diagonalTouchOfANineIsAntiKingNotAntiQueen() {
        val touch = "9s cannot touch each other diagonally."
        val specs = textGlobalSpecs(touch)
        assertEquals(listOf(9), specs.filterIsInstance<AntiKingSpec>().single().digits)
        assertTrue(specs.none { it is AntiQueenSpec || it is NegativeSumSpec })
        assertTrue(diagonalAttackSpecs(touch).none { it is AntiQueenSpec })
        assertTrue(evaluate(mark(1, 1, 9, 2, 2, 9), AntiKingSpec(digits = listOf(9))).isNotEmpty())
        assertTrue(evaluate(mark(1, 1, 5, 2, 2, 5), AntiKingSpec(digits = listOf(9))).isEmpty())
        assertTrue(evaluate(mark(1, 1, 9, 1, 2, 9), AntiKingSpec(digits = listOf(9))).isNotEmpty())
        val wording = textGlobalSpecs("Diagonally adjacent 9s are not allowed.")
        assertEquals(listOf(9), wording.filterIsInstance<AntiKingSpec>().single().digits)
        val same = textGlobalSpecs("Diagonally adjacent cells cannot contain the same digit.")
        assertTrue(same.filterIsInstance<AntiKingSpec>().single().digits.isEmpty())
    }

    @Test
    fun neinImportsAsAntiKingNineNegativeSumNineAndKiller() {
        val rules = "9s cannot touch each other diagonally, and no two adjacent cells sum to 9."
        val raw = """
            {
              "size": 9,
              "title": "Nein!",
              "ruleset": "$rules",
              "grid": ${emptyGrid()},
              "cage": [{"cells": ["r1c1", "r1c2"], "value": "11"}]
            }
        """.trimIndent()
        val puzzle = PuzzleImporter.import(raw).puzzle
        assertEquals(listOf(9), puzzle.constraints.filterIsInstance<AntiKingSpec>().single().digits)
        assertEquals(listOf(9), puzzle.constraints.filterIsInstance<NegativeSumSpec>().single().sums)
        assertTrue(puzzle.constraints.any { it is KillerSpec })
        assertTrue(puzzle.constraints.none { it is AntiQueenSpec || it is XvSpec })
        assertEquals(listOf(10), textGlobalSpecs("Orthogonally adjacent digits may not sum to 10.").filterIsInstance<NegativeSumSpec>().single().sums)
        assertEquals(
            listOf(10),
            textGlobalSpecs("No orthogonally adjacent pair of digits sums to 10.").filterIsInstance<NegativeSumSpec>().single().sums,
        )
        assertTrue(textGlobalSpecs("Digits joined by an X sum to 10. Digits joined by a V sum to 5.").none { it is NegativeSumSpec })
    }

    @Test
    fun lineTotalsAndSnakeWordingAreNotGlobalBans() {
        val notASum = listOf(
            "The thermo can be any length.",
            "Lines can be any length.",
            "Adjacent digits along a line must sum to 10 or more.",
            "Pairs on the grey line sum to 10.",
            "Groups summing to 20 are cages.",
            "Digits joined by an X sum to 10.",
            "Touching it either orthogonally or diagonally contains digits summing to 109.",
            "Every adjacent pair of digits along the contains no repeats and sums to 13 or 14.",
            "Every adjacent pair of digits sums to 13 or 14.",
            "Adjacent cells must sum to 13 or 14.",
        )
        for (rules in notASum) {
            assertTrue(textGlobalSpecs(rules).none { it is NegativeSumSpec }, rules)
        }
        val notAKing = listOf(
            "The snake does not touch itself, not even diagonally.",
            "The path does not touch itself diagonally.",
            "Diagonally adjacent cells sum to 10.",
            "The digit 1 never touches two of the same digit.",
        )
        for (rules in notAKing) {
            assertTrue(textGlobalSpecs(rules).none { it is AntiKingSpec }, rules)
            assertTrue(diagonalAttackSpecs(rules).none { it is AntiQueenSpec || it is AntiKingSpec }, rules)
        }
    }

    @Test
    fun publishedAllergicReactionAndSmoggyKnightStayOnTheExistingTypes() {
        val allergic = PuzzleImporter.import(javaClass.getResource("/live/1930-allergic-reaction.scl")!!.readText()).puzzle
        val allergicSums = allergic.constraints.filterIsInstance<NegativeSumSpec>()
        assertEquals(listOf(NegativeSumSpec(sums = listOf(10))), allergicSums, allergic.constraints.map { it::class.simpleName }.toString())
        assertTrue(allergic.constraints.none { it is AntiKingSpec })

        val smoggy = PuzzleImporter.import(javaClass.getResource("/live/2486-smoggy-knight.scl")!!.readText()).puzzle
        val added = smoggy.constraints.filter { it is NegativeSumSpec || it is AntiKingSpec }
        assertTrue(added.isEmpty(), smoggy.constraints.map { it::class.simpleName }.toString())

        val allergicRules = "Normal sudoku rules apply. Digits on a thermometer increase from bulb to tip. The orange circle contains an odd digit. No orthogonally adjacent pair of digits sums to 10."
        assertEquals(listOf(10), textGlobalSpecs(allergicRules).filterIsInstance<NegativeSumSpec>().single().sums)
        val smoggyRules = "The ring of 16 cells on the outside of the central 3x3 box (ie touching it either orthogonally or diagonally) – sometimes called the Phistomefel Ring – contains digits summing to 109."
        assertTrue(textGlobalSpecs(smoggyRules).isEmpty())
    }

    private fun emptyGrid(n: Int = 9): String =
        (1..n).joinToString(",", prefix = "[", postfix = "]") {
            (1..n).joinToString(",", prefix = "[", postfix = "]") { "{}" }
        }

    private fun mark(r1: Int, c1: Int, d1: Int, r2: Int, c2: Int, d2: Int): String = buildString {
        for (row in 1..9) {
            val cells = (1..9).map { col ->
                when {
                    row == r1 && col == c1 -> d1.toString()
                    row == r2 && col == c2 -> d2.toString()
                    else -> "."
                }
            }
            append(cells.joinToString(" "))
            append('\n')
        }
    }
}

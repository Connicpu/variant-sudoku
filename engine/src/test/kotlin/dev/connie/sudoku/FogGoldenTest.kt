package dev.connie.sudoku

import dev.connie.sudoku.engine.load
import dev.connie.sudoku.grid.Grid
import dev.connie.sudoku.io.PuzzleJson
import dev.connie.sudoku.model.EMPTY
import dev.connie.sudoku.model.Puzzle
import dev.connie.sudoku.state.PlayState
import dev.connie.sudoku.state.visibleFog
import org.junit.jupiter.api.Test
import java.io.File
import kotlin.random.Random
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class FogGoldenTest {
    /** Today's visibleFog, kept verbatim as the reference for existing puzzles. */
    private fun legacyVisibleFog(puzzle: Puzzle, grid: Grid, values: List<Int>): List<Boolean> {
        val fog = puzzle.fog ?: return emptyList()
        val revealed = BooleanArray(grid.cellCount)
        for (light in fog.lights) {
            val index = runCatching { grid.indexOf(light) }.getOrNull() ?: continue
            revealed[index] = true
        }
        val solution = puzzle.solution
        if (fog.triggers.isNotEmpty()) {
            if (solution != null) {
                for (trigger in fog.triggers) {
                    val ready = trigger.cells.all { address ->
                        val index = runCatching { grid.indexOf(address) }.getOrNull() ?: return@all false
                        val expected = solution.getOrNull(index) ?: return@all false
                        expected != EMPTY && values.getOrNull(index) == expected
                    }
                    if (!ready) continue
                    for (address in trigger.reveal) {
                        val index = runCatching { grid.indexOf(address) }.getOrNull() ?: continue
                        revealed[index] = true
                    }
                }
            }
        } else if (solution != null) {
            for (index in values.indices) {
                val expected = solution.getOrNull(index) ?: continue
                if (expected == EMPTY || values.getOrNull(index) != expected) continue
                revealed[index] = true
                for (neighbor in grid.king(index)) revealed[neighbor] = true
            }
        }
        return revealed.toList()
    }

    private fun fogPuzzles(): List<Puzzle> {
        val dir = File("src/test/resources/fog")
        return dir.listFiles { f -> f.extension == "json" }.orEmpty().sortedBy { it.name }
            .map { PuzzleJson.decode(it.readText()) }
    }

    @Test
    fun fixturesCoverLightsAndTriggers() {
        val puzzles = fogPuzzles()
        assertTrue(puzzles.size >= 40, "only ${puzzles.size} fog fixtures")
        assertTrue(puzzles.any { it.fog!!.triggers.isEmpty() && it.fog!!.lights.isNotEmpty() })
        assertTrue(puzzles.any { it.fog!!.triggers.isNotEmpty() })
    }

    @Test
    fun visibilityMatchesTodaysRulesOnEveryCatalogFogPuzzle() {
        val random = Random(20261213)
        for (puzzle in fogPuzzles()) {
            val loaded = puzzle.load()
            val grid = loaded.grid
            val solution = puzzle.solution ?: continue
            val givens = PlayState.start(puzzle).values
            val states = mutableListOf(List(grid.cellCount) { EMPTY }, givens, solution)
            repeat(6) { k ->
                val share = (k + 1) / 7.0
                states += solution.indices.map { i ->
                    if (givens[i] != EMPTY || random.nextDouble() < share) solution[i] else EMPTY
                }
            }
            for (values in states) {
                assertEquals(
                    legacyVisibleFog(puzzle, grid, values),
                    visibleFog(puzzle, grid, values),
                    puzzle.id,
                )
            }
        }
    }
}

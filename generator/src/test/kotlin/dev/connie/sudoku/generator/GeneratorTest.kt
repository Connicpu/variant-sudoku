package dev.connie.sudoku.generator

import dev.connie.sudoku.catalog.CatalogFiles
import dev.connie.sudoku.catalog.PuzzleOrigin
import dev.connie.sudoku.engine.load
import dev.connie.sudoku.io.PuzzleJson
import dev.connie.sudoku.model.AntiKingSpec
import dev.connie.sudoku.model.AntiKnightSpec
import dev.connie.sudoku.model.AntiQueenSpec
import dev.connie.sudoku.model.ArrowFeature
import dev.connie.sudoku.model.CageFeature
import dev.connie.sudoku.model.EdgeFeature
import dev.connie.sudoku.model.LineFeature
import dev.connie.sudoku.solver.Solver
import org.junit.jupiter.api.Test
import java.nio.file.Files
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class GeneratorTest {
    private fun make(recipe: String, seed: Long): Generated {
        var current = seed
        repeat(40) {
            Generator(Recipes.byName(recipe), current).generate("gen-test-$recipe-$current", "Test $recipe")?.let { return it }
            current++
        }
        error("No $recipe puzzle from seed $seed")
    }

    @Test
    fun everyRecipeMakesAUniqueEasyPuzzle() {
        for (recipe in Recipes.all) {
            val result = make(recipe.name, 100)
            val puzzle = result.puzzle
            val loaded = puzzle.load()
            val search = Solver(loaded, limit = 2).solve()
            assertTrue(search.unique, "${recipe.name} is not unique")
            assertEquals(puzzle.solution, search.solutions.single(), recipe.name)
            assertTrue(puzzle.givens.size <= recipe.maxGivens, "${recipe.name} has ${puzzle.givens.size} givens")
            assertTrue(puzzle.givens.size >= recipe.minGivens, "${recipe.name} has ${puzzle.givens.size} givens, fewer than ${recipe.minGivens}")
            assertTrue(puzzle.givens.size < 81, "${recipe.name} prints the whole solution")
            assertTrue(result.grade.solved && result.grade.rounds <= recipe.maxRounds, recipe.name)
            assertEquals(recipe.fog, puzzle.fog != null, recipe.name)
            assertEquals("generated", puzzle.source)
            assertEquals(recipe.name, puzzle.generator?.recipe)
            assertEquals(Design.AUTHOR, puzzle.author)
            val tags = GeneratorCli.entryFor(result).tags
            if (GlobalRule.AntiKing in recipe.globals) {
                assertTrue(puzzle.constraints.any { it is AntiKingSpec }, recipe.name)
                assertTrue("king's move" in puzzle.rules.orEmpty(), recipe.name)
                assertTrue("anti-king" in tags && "king-move" in tags, recipe.name)
            }
            if (GlobalRule.Queen9 in recipe.globals) {
                val queen = puzzle.constraints.filterIsInstance<AntiQueenSpec>().single()
                assertEquals(listOf(9), queen.digits, recipe.name)
                assertTrue("9 cannot repeat" in puzzle.rules.orEmpty() || "digit 9" in puzzle.rules.orEmpty(), recipe.name)
                assertTrue("anti-queen" in tags && "queen-move" in tags, recipe.name)
            }
            if (GlobalRule.AntiKnight in recipe.globals) {
                assertTrue(puzzle.constraints.any { it is AntiKnightSpec }, recipe.name)
                assertTrue("knight's move" in puzzle.rules.orEmpty(), recipe.name)
                assertTrue("anti-knight" in tags && "knight-move" in tags, recipe.name)
            }
            val lines = puzzle.features.filterIsInstance<LineFeature>().map { feature ->
                feature.cells.map { loaded.grid.indexOf(it) }
            }
            val arrows = puzzle.features.filterIsInstance<ArrowFeature>().map { feature ->
                listOf(loaded.grid.indexOf(feature.bulb.single())) + feature.lines.single().map { loaded.grid.indexOf(it) }
            }
            for (path in lines) {
                assertTrue(path.size in recipe.thermoCells, "${recipe.name} thermometer length ${path.size} is outside ${recipe.thermoCells}")
                assertTrue(countTurns(path) <= recipe.thermoMaxTurns, recipe.name)
                assertFalse(reverses(path), recipe.name)
            }
            for (path in arrows) {
                assertTrue(countTurns(path) <= recipe.thermoMaxTurns, recipe.name)
                assertFalse(reverses(path), recipe.name)
            }
            val covered = (lines + arrows).flatten()
            assertEquals(covered.size, covered.toSet().size, recipe.name)
            if (recipe.thermos.last > 0) assertTrue(lines.size >= recipe.thermos.first, "${recipe.name} has ${lines.size} thermos")
            if (recipe.arrows.last > 0) assertTrue(arrows.size >= recipe.arrows.first, "${recipe.name} has ${arrows.size} arrows")
            if (recipe.cages.last > 0) {
                val cages = puzzle.features.filterIsInstance<CageFeature>()
                assertTrue(cages.size >= recipe.cages.first, "${recipe.name} has ${cages.size} cages")
            }
            if (recipe.dots.last > 0) {
                val dots = puzzle.features.filterIsInstance<EdgeFeature>().count { it.kind.startsWith("kropki") }
                assertTrue(dots >= recipe.dots.first, "${recipe.name} has $dots dots")
            }
            if (recipe.xv.last > 0) {
                val marks = puzzle.features.filterIsInstance<EdgeFeature>().count { it.kind.startsWith("xv") }
                assertTrue(marks >= recipe.xv.first, "${recipe.name} has $marks xv marks")
            }
        }
    }

    @Test
    fun sameSeedGivesTheSamePuzzle() {
        val a = Generator(Recipes.byName("thermo"), 42).generate("gen-a", "A")
        val b = Generator(Recipes.byName("thermo"), 42).generate("gen-a", "A")
        assertEquals(a?.puzzle, b?.puzzle)
    }

    @Test
    fun givensMatchTheSolution() {
        val puzzle = make("knight-thermo", 7).puzzle
        val loaded = puzzle.load()
        val solution = assertNotNull(puzzle.solution)
        for ((address, digit) in puzzle.givens) assertEquals(solution[loaded.grid.indexOf(address)], digit)
        assertTrue(loaded.validate(solution.toIntArray()).isEmpty())
    }

    @Test
    fun fogPuzzlesSolveFromWhatIsVisible() {
        val result = make("fog-thermo", 3)
        val design = Design(
            solution = result.puzzle.solution!!.toIntArray(),
            globals = emptySet(),
            clues = emptyList(),
            fog = true,
        )
        // Without its thermometers the fogged grid cannot be finished from the givens alone.
        val givens = result.puzzle.givens.keys.map { result.puzzle.load().grid.indexOf(it) }
        assertTrue(!Grader.grade(design, givens).solved)
        assertTrue(result.grade.solved)
    }

    @Test
    fun writtenRowsAreMarkedGenerated() {
        val dir = Files.createTempDirectory("gen").toFile()
        try {
            val result = make("arrow", 11)
            GeneratorCli.write(dir, result)
            val row = CatalogFiles.read(dir).puzzles.single()
            assertEquals(PuzzleOrigin.Generated, row.origin)
            assertEquals("generated", row.source)
            assertTrue("arrow" in row.tags && "easy" in row.tags)
            val file = PuzzleJson.decode(dir.resolve("puzzles/${row.id}.json").readText())
            assertEquals("generated", file.source)
        } finally {
            dir.deleteRecursively()
        }
    }
}

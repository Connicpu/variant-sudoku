package dev.connie.sudoku

import dev.connie.sudoku.catalog.variantTags
import dev.connie.sudoku.engine.load
import dev.connie.sudoku.io.PuzzleImporter
import dev.connie.sudoku.model.ArrowFeature
import dev.connie.sudoku.model.ArrowsSpec
import dev.connie.sudoku.model.CageFeature
import dev.connie.sudoku.model.EdgeFeature
import dev.connie.sudoku.model.EMPTY
import dev.connie.sudoku.model.Fog
import dev.connie.sudoku.model.FogTrigger
import dev.connie.sudoku.model.GermanWhisperSpec
import dev.connie.sudoku.model.KillerSpec
import dev.connie.sudoku.model.LineFeature
import dev.connie.sudoku.model.ModularSpec
import dev.connie.sudoku.model.RegionSumSpec
import dev.connie.sudoku.model.ShapeFeature
import dev.connie.sudoku.model.XvSpec
import dev.connie.sudoku.progress.isSolved
import dev.connie.sudoku.samples.SamplePuzzles
import dev.connie.sudoku.solver.Solver
import dev.connie.sudoku.state.PlayState
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class SclImportTest {
    @Test
    fun foggyFlatsImportsSclWithArrowsWhispersAndFog() {
        val puzzle = PuzzleImporter.import(resource("qcccbe8xug.scl")).puzzle
        assertEquals("5's live in Foggy Flats", puzzle.title)
        assertEquals("Antiknight", puzzle.author)
        assertEquals(81, puzzle.solution?.size)
        assertTrue(puzzle.fog?.lights?.contains("r9c2") == true)
        assertTrue(puzzle.features.any { it is ArrowFeature })
        assertTrue(puzzle.constraints.any { it is ArrowsSpec }, puzzle.notes.joinToString(" | "))
        assertTrue(puzzle.constraints.any { it is GermanWhisperSpec }, puzzle.notes.joinToString(" | "))
        assertTrue("classic" !in variantTags(puzzle))
        assertTrue("fog-of-war" in variantTags(puzzle))
        assertTrue("arrow" in variantTags(puzzle))
        assertTrue(puzzle.load().validate(puzzle.solution!!.toIntArray()).isEmpty())
    }

    @Test
    fun knightsArcheryReadsTheUncompressedSclObject() {
        val puzzle = PuzzleImporter.import(resource("Hh7BP9jBBG.scl")).puzzle
        assertEquals("A Knight's Archery", puzzle.title)
        assertEquals("Florian Wortmann", puzzle.author)
        assertTrue(puzzle.constraints.any { it is ArrowsSpec })
        assertTrue(puzzle.constraints.any { it is dev.connie.sudoku.model.AntiKnightSpec })
        assertTrue(puzzle.features.count { it is ArrowFeature } >= 4)
        assertTrue("classic" !in variantTags(puzzle))
    }

    @Test
    fun numberedCagesBecomeKillerAndAreNotTaggedClassic() {
        val puzzle = PuzzleImporter.import(resource("Tpb6rjjRtN.scl")).puzzle
        val killer = puzzle.constraints.filterIsInstance<KillerSpec>().single()
        assertTrue(killer.cages.size >= 8)
        assertTrue(killer.cages.all { it.sum != null })
        assertEquals(listOf("killer"), variantTags(puzzle))
        assertTrue(puzzle.features.any { it is CageFeature && it.total != null })
    }

    @Test
    fun xvLettersAreEdgesAndAClearRuleIsEnforced() {
        val puzzle = PuzzleImporter.import(resource("x56ymej4lq.scl")).puzzle
        assertEquals("Fakes in the Fog", puzzle.title)
        val marks = puzzle.features.filterIsInstance<EdgeFeature>().filter { it.kind == "xv-v" }
        assertTrue(marks.size >= 3)
        val xv = puzzle.constraints.filterIsInstance<XvSpec>().single()
        assertTrue(xv.v.isNotEmpty())
        assertTrue(xv.x.isEmpty())
        assertTrue(puzzle.fog != null)
        assertTrue("classic" !in variantTags(puzzle))
        assertTrue(puzzle.load().validate(puzzle.solution!!.toIntArray()).isEmpty())
    }

    @Test
    fun modularRegionSumPuzzleHasCirclesAndNoPhantomLines() {
        val puzzle = PuzzleImporter.import(resource("1838.fpuz")).puzzle
        assertEquals("Modular Region Sum Lines", puzzle.title)
        assertTrue(puzzle.constraints.none { it is RegionSumSpec || it is ModularSpec })
        assertTrue(puzzle.features.none { it is LineFeature })
        val circles = puzzle.features.filterIsInstance<ShapeFeature>()
        assertTrue(circles.any { it.kind == "circle" && it.fill?.contains("FF0000", ignoreCase = true) == true })
        assertTrue(puzzle.rules.orEmpty().contains("Region Sum"))
    }

    @Test
    fun fpuzzlesLineObjectsImportByLinesOrCells() {
        val grid = (1..4).joinToString(",") { "[{\"value\":null},{\"value\":null},{\"value\":null},{\"value\":null}]" }
        val puzzle = PuzzleImporter.import(
            """
            {"size":4,"title":"Lines","author":"Ada","grid":[$grid],
             "regionsumline":[{"lines":[["R1C1","R1C2","R2C2"]]}],
             "modularline":[{"cells":["R4C1","R3C1","R3C2"]}]}
            """.trimIndent(),
        ).puzzle
        assertEquals(listOf(listOf("r1c1", "r1c2", "r2c2")), puzzle.constraints.filterIsInstance<RegionSumSpec>().single().lines)
        assertEquals(listOf(listOf("r4c1", "r3c1", "r3c2")), puzzle.constraints.filterIsInstance<ModularSpec>().single().lines)
        assertEquals(2, puzzle.features.filterIsInstance<LineFeature>().size)
    }

    @Test
    fun customFogTriggerReplacesTheThreeByThree() {
        val base = SamplePuzzles.byId("classic-4")
        val puzzle = base.copy(
            fog = Fog(
                lights = emptyList(),
                triggers = listOf(FogTrigger(cells = listOf("r1c3"), reveal = listOf("r1c3", "r4c2"))),
            ),
        )
        val started = PlayState.start(puzzle)
        assertFalse(started.showsCell(puzzle, 2))
        val correct = started.enterDigit(puzzle.load(), 2, 3)
        assertTrue(correct.showsCell(puzzle, 2))
        assertTrue(correct.showsCell(puzzle, 13))
        assertFalse(correct.showsCell(puzzle, 1))
        assertFalse(correct.clearCell(puzzle.load(), 2).showsCell(puzzle, 13))
    }

    @Test
    fun emptySolutionCellsMustStayEmpty() {
        val puzzle = SamplePuzzles.byId("classic-4")
        val solution = puzzle.solution!!.toMutableList().also { it[it.lastIndex] = EMPTY }
        val partial = puzzle.copy(solution = solution)
        val matched = PlayState.start(partial).copy(values = solution)
        assertTrue(matched.isSolved(partial.load()))
        val filled = solution.toMutableList().also { it[it.lastIndex] = 1 }
        assertFalse(matched.copy(values = filled).isSolved(partial.load()))
    }

    @Test
    fun aDrawnLineIsNotTaggedClassic() {
        val puzzle = SamplePuzzles.byId("classic-4").copy(
            features = listOf(LineFeature("line-0", listOf("r1c1", "r1c2"), "plain")),
        )
        assertTrue(variantTags(puzzle).isEmpty())
    }

    @Test
    fun killerPropagationFinishesAUniquenessCheckQuickly() {
        val classic = SamplePuzzles.byId("classic-9")
        val solution = Solver(classic.load(), limit = 2, nodeLimit = 50_000).solve().solutions.single()
        val cages = (0 until 81 step 3).map { start ->
            val cells = (start until start + 3).map { index ->
                "r${index / 9 + 1}c${index % 9 + 1}"
            }
            dev.connie.sudoku.model.CageSpec(cells, solution.subList(start, start + 3).sum())
        }
        val puzzle = classic.copy(
            constraints = classic.constraints + KillerSpec(cages = cages),
        )
        val started = System.nanoTime()
        val result = Solver(puzzle.load(), limit = 2, nodeLimit = 50_000).solve()
        val millis = (System.nanoTime() - started) / 1_000_000
        assertTrue(result.unique, "nodes=${result.nodes} solutions=${result.solutions.size}")
        assertTrue(millis < 8_000, "killer uniqueness took ${millis}ms and ${result.nodes} nodes")
        assertNotNull(result.solutions.single())
    }

    private fun resource(name: String): String =
        checkNotNull(javaClass.getResource("/sudokupad/$name")) { name }.readText()
}

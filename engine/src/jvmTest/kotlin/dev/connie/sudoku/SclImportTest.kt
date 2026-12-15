package dev.connie.sudoku

import dev.connie.sudoku.catalog.variantTags
import dev.connie.sudoku.engine.load
import dev.connie.sudoku.io.PuzzleImporter
import dev.connie.sudoku.model.AntiKingSpec
import dev.connie.sudoku.model.AntiKnightSpec
import dev.connie.sudoku.model.ArrowFeature
import dev.connie.sudoku.model.ArrowsSpec
import dev.connie.sudoku.model.CageFeature
import dev.connie.sudoku.model.ConsecutiveSpec
import dev.connie.sudoku.model.DiagonalSpec
import dev.connie.sudoku.model.LittleKillerSpec
import dev.connie.sudoku.model.ParitySpec
import dev.connie.sudoku.model.RowsSpec
import dev.connie.sudoku.model.EdgeFeature
import dev.connie.sudoku.model.EMPTY
import dev.connie.sudoku.model.Fog
import dev.connie.sudoku.model.FogTrigger
import dev.connie.sudoku.model.GermanWhisperSpec
import dev.connie.sudoku.model.KillerSpec
import dev.connie.sudoku.model.LabelFeature
import dev.connie.sudoku.model.LineFeature
import dev.connie.sudoku.model.ModularSpec
import dev.connie.sudoku.model.RegionSumSpec
import dev.connie.sudoku.model.RenbanSpec
import dev.connie.sudoku.model.ShapeFeature
import dev.connie.sudoku.model.ThermometerSpec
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

    @Test
    fun catalogFixturesKeepFogRulesLabelsAndUniqueness() {
        val fogNote = PuzzleImporter.import(resource("1495.scl")).puzzle
        assertEquals(listOf("r3c3"), fogNote.fog?.lights)
        assertTrue(fogNote.solution?.size == 16)
        assertTrue(fogNote.load().validate(fogNote.solution!!.toIntArray()).isEmpty())

        val compact = PuzzleImporter.import(resource("1074.scl")).puzzle
        assertEquals(9, compact.fog?.lights?.size)
        assertTrue(compact.fog?.lights?.contains("r3c1") == true)
        assertTrue(compact.fog?.lights?.contains("r1c3") == true)

        val decoded = PuzzleImporter.import(resource("1917.scl")).puzzle
        assertEquals(81, decoded.solution?.size)
        assertTrue(decoded.digits.contains(0))
        assertNotNull(decoded.fog)

        val labels = PuzzleImporter.import(resource("1984.scl")).puzzle
        val pieces = labels.features.filterIsInstance<LabelFeature>().map { it.text }
        assertTrue("♗" in pieces && "♙" in pieces && "♘" in pieces)

        val where = PuzzleImporter.import(resource("2236.fpuz")).puzzle
        assertEquals(20, where.fog?.triggers?.size)
        assertTrue(where.fog?.triggers?.first()?.reveal?.contains("r1c9") == true)

        val partial = PuzzleImporter.import(resource("1075.scl")).puzzle
        assertTrue(partial.constraints.any { it is dev.connie.sudoku.model.RowsSpec })
        assertTrue(partial.constraints.any { it is dev.connie.sudoku.model.ColumnsSpec })
        assertNotNull(partial.fog)

        val started = System.nanoTime()
        assertUnique("514.scl")
        assertUnique("1321.scl")
        assertUnique("502.scl", tags = listOf("anti-knight"), title = "Antiknight Sudoku")
        assertUnique("1378.scl", tags = listOf("anti-knight", "anti-king", "nonconsecutive", "miracle"), title = "The Miracle Sudoku")
        assertUnique("2236.fpuz")
        val millis = (System.nanoTime() - started) / 1_000_000
        assertTrue(millis < 20_000, "batch uniqueness took ${millis}ms")
    }

    @Test
    fun olderArrowPuzzlesKeepTheirArrows() {
        val even = PuzzleImporter.import(
            resource("155.scl"),
            tags = listOf("anti-knight", "arrow", "odd-even"),
        ).puzzle
        assertTrue(even.features.count { it is ArrowFeature } >= 8)
        assertTrue(even.constraints.any { it is ArrowsSpec })
        assertTrue(even.constraints.filterIsInstance<ParitySpec>().any { it.even.isNotEmpty() })
        assertTrue(even.constraints.any { it is AntiKnightSpec })

        val thermoArrow = PuzzleImporter.import(resource("168.scl")).puzzle
        assertTrue(thermoArrow.features.count { it is ArrowFeature } >= 10)
        assertTrue(thermoArrow.constraints.any { it is ArrowsSpec })
        assertTrue(thermoArrow.constraints.any { it is ThermometerSpec })
    }

    @Test
    fun lineInferenceKeepsRenbanWhispersBetweenAndOffCentreThermos() {
        val thermos = PuzzleImporter.import(resource("1578.scl"), tags = listOf("thermo", "anti-knight")).puzzle
        val thermo = thermos.constraints.filterIsInstance<ThermometerSpec>().single()
        assertTrue(thermo.lines.size >= 5, "lines=${thermo.lines.size}")

        val between = PuzzleImporter.import(
            resource("353.scl"),
            tags = listOf("between-line", "anti-knight"),
        ).puzzle
        assertTrue(between.constraints.any { it is dev.connie.sudoku.model.BetweenSpec })

        val both = PuzzleImporter.import(resource("1630.scl"), tags = listOf("renban", "region-sum", "thermo")).puzzle
        assertTrue(both.constraints.filterIsInstance<RenbanSpec>().single().lines.size >= 8)
        assertTrue(both.constraints.filterIsInstance<RegionSumSpec>().single().lines.size >= 8)

        val whispers = PuzzleImporter.import(resource("561.scl"), tags = listOf("german-whispers")).puzzle
        val whisperLines = whispers.constraints.filterIsInstance<GermanWhisperSpec>().flatMap { it.lines }
        assertEquals(6, whisperLines.size, "kept=${whisperLines.size} notes=${whispers.notes}")
    }

    @Test
    fun littleKillersDiagonalsSandwichAndRepeatCages() {
        val little = PuzzleImporter.import(resource("351.scl"), tags = listOf("little-killer", "thermo", "anti-knight")).puzzle
        assertTrue(little.constraints.filterIsInstance<LittleKillerSpec>().single().clues.size >= 2)

        val diagonals = PuzzleImporter.import(resource("531.scl")).puzzle
        assertTrue(diagonals.constraints.any { it is DiagonalSpec })

        val killer = PuzzleImporter.import(resource("2143.scl"), tags = listOf("killer", "arrow", "kropki")).puzzle
        assertTrue(killer.constraints.filterIsInstance<KillerSpec>().single().cages.isNotEmpty())

        val repeats = PuzzleImporter.import(resource("1454.scl"), tags = listOf("killer", "kropki", "thermo")).puzzle
        val cages = repeats.constraints.filterIsInstance<KillerSpec>().single()
        assertTrue(cages.cages.size >= 4)
        assertFalse(cages.unique)
        assertTrue(repeats.features.count { it is EdgeFeature } >= 2)
    }

    @Test
    fun drawingsAndFogTriggersStayWithTheOtherRules() {
        val chaos = PuzzleImporter.import(resource("2253.scl"), tags = listOf("kropki")).puzzle
        val drawn = chaos.features.count { it is LineFeature || it is EdgeFeature || it is ShapeFeature }
        assertTrue(drawn >= 8, "drawn=$drawn types=${chaos.features.groupingBy { it::class.simpleName }.eachCount()}")

        val wrogn = PuzzleImporter.import(resource("1074.scl")).puzzle
        assertTrue(wrogn.features.count { it is ArrowFeature } >= 5, "arrows=${wrogn.features.count { it is ArrowFeature }}")

        val detail = PuzzleImporter.import(resource("2091.scl"), tags = listOf("killer", "modular", "region-sum")).puzzle
        assertTrue(detail.features.any { it is LabelFeature }, "labels=${detail.features.count { it is LabelFeature }}")
        assertTrue(detail.features.count { it is LineFeature } >= 6, "lines=${detail.features.count { it is LineFeature }}")

        val roots = PuzzleImporter.import(
            resource("2851.scl"),
            tags = listOf("killer", "german-whispers", "renban", "thermo"),
        ).puzzle
        assertTrue(roots.fog?.triggers?.isNotEmpty() == true)
        assertTrue(
            roots.constraints.any { it is KillerSpec || it is GermanWhisperSpec || it is RenbanSpec },
            roots.constraints.map { it::class.simpleName }.toString() + roots.notes,
        )

        val wide = PuzzleImporter.import(resource("2608.scl")).puzzle
        assertTrue(wide.constraints.none { it is RowsSpec }, wide.constraints.map { it::class.simpleName }.toString())
        assertTrue(wide.solution != null)
        val conflicts = wide.load().validate(wide.solution!!.toIntArray())
        assertTrue(conflicts.isEmpty(), conflicts.joinToString { it.message })
    }

    private fun assertUnique(name: String, tags: List<String> = emptyList(), title: String? = null) {
        val puzzle = PuzzleImporter.import(resource(name), tags = tags, titleHint = title).puzzle
        if (name == "514.scl") assertTrue(puzzle.constraints.any { it is ThermometerSpec })
        if (name == "1321.scl") {
            assertTrue(puzzle.constraints.any { it is AntiKnightSpec })
            assertTrue(puzzle.constraints.any { it is GermanWhisperSpec })
            assertTrue(puzzle.constraints.any { it is dev.connie.sudoku.model.KropkiSpec })
        }
        if (name == "502.scl") assertTrue(puzzle.constraints.any { it is AntiKnightSpec })
        if (name == "1378.scl") {
            assertTrue(puzzle.constraints.any { it is AntiKnightSpec })
            assertTrue(puzzle.constraints.any { it is AntiKingSpec })
            assertTrue(puzzle.constraints.any { it is ConsecutiveSpec && it.negative })
        }
        val result = Solver(puzzle.load(), limit = 2, nodeLimit = 200_000).solve()
        assertTrue(result.unique, "$name nodes=${result.nodes} solutions=${result.solutions.size}")
    }

    private fun resource(name: String): String =
        checkNotNull(javaClass.getResource("/sudokupad/$name")) { name }.readText()
}

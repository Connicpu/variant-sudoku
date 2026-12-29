package dev.connie.sudoku.generator

import dev.connie.sudoku.engine.load
import dev.connie.sudoku.model.*
import dev.connie.sudoku.state.visibleFog
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class TracedSolverTest {
    private fun make(recipe: String, seed: Long): Generated {
        var current = seed
        repeat(40) {
            Generator(Recipes.byName(recipe), current).generate("trace-$recipe-$current", "Trace $recipe")?.let { return it }
            current++
        }
        error("No $recipe puzzle from seed $seed")
    }

    private fun four(solution: String, constraints: List<ConstraintSpec>, givens: Map<String, Int> = emptyMap(), fog: Fog? = null) = Puzzle(
        id = "four", title = "four", rows = 4, cols = 4, digits = listOf(1, 2, 3, 4), boxRows = 2, boxCols = 2,
        givens = givens, solution = solution.map { it - '0' },
        constraints = listOf(RowsSpec(), ColumnsSpec(), BoxesSpec()) + constraints, fog = fog,
    )

    @Test
    fun graderCompatibleModeMatchesGraderAndSplitMatchesCombinedForEveryRecipe() {
        for (recipe in Recipes.all) {
            val generated = make(recipe.name, 100)
            val loaded = generated.puzzle.load()
            val compat = TracedSolver.Options(mode = TracedSolver.Mode.GraderCompatible)
            val combined = TracedSolver.solve(loaded, compat.copy(split = false))
            assertEquals(generated.grade.rounds, combined.rounds, recipe.name + " rounds vs Grader")
            assertEquals(generated.grade.solved, combined.solved, recipe.name + " solved vs Grader")
            val split = TracedSolver.solve(loaded, compat)
            assertEquals(combined.rounds, split.rounds, recipe.name + " split rounds")
            assertEquals(combined.solved, split.solved, recipe.name)
            assertEquals(combined.board, split.board, recipe.name)
            assertEquals(combined.placementsByBeat(), split.placementsByBeat(), recipe.name)
        }
    }

    @Test
    fun everyPlacementIsLoggedOnceWithSourcesAndBeatsCoverTheRounds() {
        for (recipe in Recipes.all) {
            val log = TracedSolver.solve(make(recipe.name, 100).puzzle.load())
            val placed = log.beats.flatMap { it.placements }
            assertEquals(placed.size, placed.map { it.cell }.toSet().size, recipe.name)
            assertTrue(placed.all { it.sources.isNotEmpty() }, recipe.name)
            assertEquals(log.rounds, log.beats.sumOf { it.rounds.last - it.rounds.first + 1 }, recipe.name)
            if (!log.fog) assertEquals(log.rounds, log.beats.size, recipe.name)
            assertTrue(log.aha.all { a -> a.sources.size >= 2 && Source.House !in a.sources }, recipe.name)
        }
    }

    @Test
    fun fullModeSolvesEveryRecipeWithNoMoreRoundsAndSplitMatchesCombined() {
        for (recipe in Recipes.all) {
            val generated = make(recipe.name, 100)
            val loaded = generated.puzzle.load()
            val full = TracedSolver.solve(loaded)
            assertTrue(full.solved, recipe.name)
            if (!full.fog) assertTrue(full.rounds <= generated.grade.rounds, recipe.name + " full " + full.rounds + " vs grader " + generated.grade.rounds)
            val combined = TracedSolver.solve(loaded, TracedSolver.Options(split = false))
            assertEquals(full.rounds, combined.rounds, recipe.name)
            assertEquals(full.placementsByBeat(), combined.placementsByBeat(), recipe.name)
            val steps = full.beats.flatMap { it.steps }
            assertTrue(steps.filter { it.sources == setOf(Source.House) && it.kind == StepKind.Elimination }.all { it.technique in Technique.EASY_HOUSE }, recipe.name)
            assertTrue(steps.filter { it.kind == StepKind.Placement }.all { it.technique == Technique.NAKED_SINGLE && it.via.isNotEmpty() }, recipe.name)
        }
    }

    @Test
    fun aProfileWithoutATechniqueNeverLogsIt() {
        val loaded = make("thermo", 100).puzzle.load()
        val log = TracedSolver.solve(loaded, TracedSolver.Options(houseTechniques = setOf(Technique.SEES, Technique.HIDDEN_SINGLE)))
        val used = log.beats.flatMap { it.steps }.map { it.technique }.toSet()
        assertTrue(Technique.POINTING !in used && Technique.HIDDEN_PAIR !in used && Technique.NAKED_PAIR !in used)
    }

    @Test
    fun splittingGivesOneSourcePerClueItem() {
        val parts = SpecSplitter.split(listOf(RowsSpec(), ThermometerSpec(lines = listOf(listOf("r1c1", "r1c2"), listOf("r2c1", "r2c2"))), AntiKingSpec()))
        assertEquals(listOf(Source.House, Source.Clue("thermometer-1#0"), Source.Clue("thermometer-1#1"), Source.Global("anti-king")), parts.map { it.source })
        assertEquals(setOf("r2c1", "r2c2"), parts[2].cells)
        val dots = SpecSplitter.split(listOf(KropkiSpec(white = listOf(DigitEdge(listOf("r1c1", "r1c2"))), black = listOf(DigitEdge(listOf("r2c1", "r2c2"))))))
        assertEquals(2, dots.size)
        assertTrue(dots.all { it.together && it.source == Source.Clue("kropki-0") })
        val negative = SpecSplitter.split(listOf(XvSpec(x = listOf(listOf("r1c1", "r1c2")), v = listOf(listOf("r2c1", "r2c2")), negative = true)))
        assertEquals(1, negative.size)
    }

    @Test
    fun twoThermosThatAreBothNeededMakeAnAha() {
        val puzzle = four("2341412312343412", listOf(ThermometerSpec(lines = listOf(listOf("r1c1", "r1c2", "r1c3"), listOf("r2c2", "r1c1")))))
        val log = TracedSolver.solve(puzzle.load())
        val first = log.beats.first().placements.single { it.cell == 0 }
        assertEquals(2, first.digits.single())
        val aha = log.aha.single { it.cell == 0 }
        assertEquals(setOf(Source.Clue("thermometer-3#0"), Source.Clue("thermometer-3#1")), aha.sources)
    }

    @Test
    fun aRedundantSecondClueIsNotAnAha() {
        val puzzle = four("1234341221434321", listOf(ThermometerSpec(lines = listOf(listOf("r1c1", "r1c2", "r1c3", "r1c4"), listOf("r1c1", "r2c1")))))
        val log = TracedSolver.solve(puzzle.load())
        assertEquals(1, log.beats.first().placements.single { it.cell == 0 }.digits.single())
        assertTrue(log.aha.none { it.cell == 0 })
    }

    private fun hiddenGivenPuzzle(hidden: Boolean): Puzzle {
        val lights = listOf("r4c1", "r4c2", "r4c3") + if (hidden) emptyList() else listOf("r4c4")
        val triggers = if (hidden) listOf(FogTrigger(cells = listOf("r4c4"), reveal = listOf("r4c4"), requiresReveal = true)) else emptyList()
        return four("1234341221434321", emptyList(), mapOf("r4c1" to 4, "r4c2" to 3, "r4c4" to 1), Fog(lights = lights, triggers = triggers))
    }

    @Test
    fun fogBeatsFollowVisibleFogAndPlaceOnlyInVisibleCells() {
        for (hidden in listOf(true, false)) {
            val puzzle = hiddenGivenPuzzle(hidden)
            val loaded = puzzle.load()
            val log = TracedSolver.solve(loaded)
            val board = IntArray(16) { EMPTY }.also { loaded.givenValues.copyInto(it) }
            for (beat in log.beats) {
                val visible = visibleFog(puzzle, loaded.grid, board.toList())
                assertEquals((0 until 16).filter { visible[it] }.toSet(), beat.visibleAtStart, "beat ${beat.index}")
                for (p in beat.placements.sortedBy { it.cell }) {
                    assertTrue(visibleFog(puzzle, loaded.grid, board.toList())[p.cell], "placed in a covered cell")
                    board[p.cell] = p.digits.single()
                }
            }
        }
    }

    @Test
    fun aHiddenGivenIsNotKnownUntilVisible() {
        val r4c3 = 14
        val hidden = TracedSolver.solve(hiddenGivenPuzzle(hidden = true).load())
        assertNotEquals(1, hidden.firstVisibleBeat[15])
        assertTrue(hidden.beats.first().placements.none { it.cell == r4c3 })
        val shown = TracedSolver.solve(hiddenGivenPuzzle(hidden = false).load())
        assertEquals(1, shown.firstVisibleBeat[15])
        assertTrue(shown.beats.first().placements.any { it.cell == r4c3 && it.digits.single() == 2 })
        assertFalse(hidden.board == shown.board && hidden.beats == shown.beats)
    }

    @Test
    fun fogReachDefaultsMatchProfiles() {
        assertEquals(false, TracedSolver.Options().fogClueReach)
        assertEquals(true, Difficulty.DesignedEasy.solverOptions().fogClueReach)
        assertEquals(false, Difficulty.Easy.solverOptions().fogClueReach)
    }

    @Test
    fun fogReachDoesNotSolveThroughHiddenThermoBulb() {
        // Reproduces Secret Kettle's Row 1-2 deadlock: rows 3-9 are filled (lighting row 2,
        // leaving row 1 completely fogged). The only clue touching rows 1-2 is the thermo
        // r1c2 -> r1c3 -> r2c2; r2c2 is lit, while r1c2 (the bulb) and r1c3 are fogged.
        val solution = listOf(
            9, 5, 6, 4, 8, 7, 3, 2, 1,
            8, 7, 1, 3, 5, 2, 6, 9, 4,
            4, 3, 2, 1, 9, 6, 8, 7, 5,
            6, 1, 7, 5, 4, 9, 2, 3, 8,
            2, 4, 5, 8, 6, 3, 7, 1, 9,
            3, 8, 9, 2, 7, 1, 4, 5, 6,
            1, 2, 8, 9, 3, 4, 5, 6, 7,
            7, 9, 4, 6, 2, 5, 1, 8, 3,
            5, 6, 3, 7, 1, 8, 9, 4, 2,
        )
        val givens = (18 until 81).associate { Board.address(it) to solution[it] }
        val baseLights = (9 until 81).map { Board.address(it) }
        val base = Puzzle(
            id = "kettle-endgame",
            title = "Kettle Endgame",
            rows = 9,
            cols = 9,
            digits = (1..9).toList(),
            boxRows = 3,
            boxCols = 3,
            givens = givens,
            solution = solution,
            constraints = listOf(
                RowsSpec(),
                ColumnsSpec(),
                BoxesSpec(),
                ThermometerSpec(lines = listOf(listOf("r1c2", "r1c3", "r2c2"))),
            ),
            fog = Fog(lights = baseLights),
        )
        val opts = Difficulty.DesignedEasy.solverOptions()
        // Without r1c2 uncovered, rows 1-2 cannot be deduced even with fogClueReach = true.
        assertFalse(TracedSolver.solve(base.load(), opts).solved)
        // Once the bulb r1c2 is uncovered, r1c2 < r1c3 forces 5 < 6 and the rest resolves cleanly.
        val withBulbLit = base.copy(fog = Fog(lights = baseLights + "r1c2"))
        assertTrue(TracedSolver.solve(withBulbLit.load(), opts).solved)
    }
}

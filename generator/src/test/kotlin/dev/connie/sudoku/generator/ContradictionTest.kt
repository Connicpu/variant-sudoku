package dev.connie.sudoku.generator

import dev.connie.sudoku.engine.load
import dev.connie.sudoku.model.*
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ContradictionTest {
    // A 2-cell cage of 3 across r1c1 and r2c4 holds 1 and 2. Cells that see both (r1c3, r1c4,
    // r2c1, r2c2) cannot hold 1 or 2: a 1 or 2 there leaves the cage two equal digits.
    private val four = Puzzle(
        id = "four", title = "four", rows = 4, cols = 4, digits = listOf(1, 2, 3, 4), boxRows = 2, boxCols = 2,
        solution = "1234341221434321".map { it - '0' },
        constraints = listOf(RowsSpec(), ColumnsSpec(), BoxesSpec(), KillerSpec(cages = listOf(CageSpec(cells = listOf("r1c1", "r2c4"), sum = 3)))),
    )
    private val grid = four.load().grid

    private fun refutations(depth: Int) = TracedSolver.solve(four.load(), TracedSolver.Options(contradictionDepth = depth))
        .beats.flatMap { it.steps }.filter { it.technique == Technique.ONE_STEP_CONTRADICTION || it.technique == Technique.TWO_STEP_CONTRADICTION }

    @Test
    fun oneRefutationPerStalledRoundNamingTheBrokenClue() {
        val steps = refutations(1)
        assertTrue(steps.groupBy { it.round }.values.all { it.size == 1 }, steps.toString())
        // Every cell has four candidates, so the first try is the lowest cell index that breaks: r1c3 = 1.
        val first = steps.minBy { it.round }
        assertEquals(grid.indexOf("r1c3") to listOf(1), first.cell to first.digits)
        assertTrue(steps.all { s -> s.depth == 1 && s.technique == Technique.ONE_STEP_CONTRADICTION && s.sources.single().let { it is Source.Clue && it.id.startsWith("killer") } }, steps.toString())
        val gone = steps.groupBy { it.cell }.mapValues { (_, s) -> s.flatMap { it.digits }.toSet() }
        assertEquals(setOf(1, 2), gone[grid.indexOf("r1c3")])
    }

    @Test
    fun contradictionsAreOffAtDepthZeroAndInGraderMode() {
        assertTrue(refutations(0).isEmpty())
        val grader = TracedSolver.solve(four.load(), TracedSolver.Options(mode = TracedSolver.Mode.GraderCompatible, contradictionDepth = 2))
        assertTrue(grader.beats.flatMap { it.steps }.none { it.depth > 0 })
    }

    @Test
    fun contradictionsRunOnlyInRoundsWhereNothingElseMoved() {
        val log = TracedSolver.solve(four.load(), TracedSolver.Options(contradictionDepth = 2))
        val steps = log.beats.flatMap { it.steps }
        for (round in steps.filter { it.depth > 0 }.map { it.round }.toSet())
            assertTrue(steps.none { it.round == round && it.kind == StepKind.Elimination && it.depth == 0 }, "round $round mixes techniques")
    }

    @Test
    fun budgetCountsOneUsePerSourcePerRoundAndEachRefutation() {
        val house = setOf<Source>(Source.House)
        val clue = setOf<Source>(Source.Clue("c#0"))
        val steps = listOf(
            Step(1, StepKind.Elimination, 0, listOf(1), house, Technique.POINTING),
            Step(1, StepKind.Elimination, 1, listOf(1), house, Technique.POINTING),
            Step(1, StepKind.Elimination, 2, listOf(1), house, Technique.SEES),
            Step(2, StepKind.Elimination, 3, listOf(2), clue, Technique.ONE_STEP_CONTRADICTION, depth = 1),
            Step(2, StepKind.Elimination, 4, listOf(2), clue, Technique.ONE_STEP_CONTRADICTION, depth = 1),
            Step(3, StepKind.Elimination, 5, listOf(3), clue, Technique.TWO_STEP_CONTRADICTION, depth = 2),
        )
        val log = SolveLog(listOf(Beat(1, 1..3, steps, emptySet())), true, 3, emptyList(), emptyList(), emptyMap(), false)
        val p = Difficulty.Easy
        val expected = p.techniqueCost.getValue(Technique.POINTING) + 2 * p.techniqueCost.getValue(Technique.ONE_STEP_CONTRADICTION) + p.techniqueCost.getValue(Technique.TWO_STEP_CONTRADICTION)
        assertEquals(expected, Scorer.budgetUsed(log, p))
    }
}

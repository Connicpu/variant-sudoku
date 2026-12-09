package dev.connie.sudoku.generator

import dev.connie.sudoku.engine.load
import dev.connie.sudoku.model.EMPTY
import dev.connie.sudoku.model.GeneratorInfo
import dev.connie.sudoku.model.Puzzle
import dev.connie.sudoku.solver.Solver
import kotlin.random.Random

/** A finished puzzle with the numbers the report needs. */
data class Generated(
    val puzzle: Puzzle,
    val recipe: Recipe,
    val seed: Long,
    val grade: Grade,
    val givens: Int,
    val clues: Int,
)

/**
 * Makes one easy 9×9 variant puzzle from a [Recipe] and a seed:
 *
 * 1. a random solved grid that obeys the recipe's whole-grid rules;
 * 2. one symmetry, and smooth clue shapes placed in matching sets, chosen by
 *    [aestheticScore] so the grid is full rather than trimmed back to the
 *    smallest set that still solves;
 * 3. givens removed in symmetric groups when [Grader] still finishes within the
 *    recipe's round limit, then one cell at a time if a group has to stay;
 * 4. checks: the engine's own search finds exactly one solution, the solution passes
 *    every rule, and no more than the recipe's givens are printed.
 *
 * The same recipe and seed always give the same puzzle.
 */
class Generator(private val recipe: Recipe, private val seed: Long) {
    private val random = Random(seed)

    fun generate(id: String, title: String): Generated? {
        val solution = randomSolution() ?: return null
        val placed = Layout(random).place(solution, recipe) ?: return null
        val design = Design(solution, recipe.globals, placed.clues, recipe.fog)
        if (!Grader.grade(design, (0 until Board.CELLS).toList()).solved) return null

        val givens = reduceGivens(design, placed.symmetry)
        restoreGivens(design, givens, placed.symmetry)
        val grade = Grader.grade(design, givens)
        if (!grade.solved || grade.rounds > recipe.maxRounds) return null
        if (givens.size > recipe.maxGivens || givens.size >= Board.CELLS) return null
        if (recipe.fog && givens.isEmpty()) return null

        val info = GeneratorInfo(TOOL, recipe.name, seed, grade.label, grade.rounds)
        val puzzle = design.puzzle(id, title, givens, info)
        check(puzzle) ?: return null
        return Generated(puzzle, recipe, seed, grade, givens.size, design.clues.size)
    }

    /** Engine-side checks; returns null when any fails. */
    private fun check(puzzle: Puzzle): Unit? {
        val loaded = puzzle.load()
        val solution = puzzle.solution ?: return null
        if (loaded.validate(solution.toIntArray()).isNotEmpty()) return null
        for ((address, digit) in puzzle.givens) {
            if (solution[loaded.grid.indexOf(address)] != digit) return null
        }
        val search = Solver(loaded, limit = 2, nodeLimit = 200_000).solve()
        if (!search.unique || search.solutions.single() != solution) return null
        return Unit
    }

    private fun accepts(design: Design, givens: Collection<Int>): Boolean {
        val grade = Grader.grade(design, givens)
        return grade.solved && grade.rounds <= recipe.maxRounds
    }

    /**
     * Drops a whole symmetric group when the puzzle still solves, and otherwise
     * tries the cells one by one. A group that cannot be split stays, which is
     * what keeps the givens symmetric when the logic allows it.
     */
    private fun reduceGivens(design: Design, symmetry: Symmetry): MutableSet<Int> {
        val givens = (0 until Board.CELLS).toMutableSet()
        val orbits = (0 until Board.CELLS).map { symmetry.orbit(it) }.distinctBy { it.minOrNull() }.shuffled(random)
        for (orbit in orbits) {
            givens -= orbit
            if (accepts(design, givens)) continue
            givens += orbit
            for (cell in orbit.shuffled(random)) {
                givens -= cell
                if (!accepts(design, givens)) givens += cell
            }
        }
        return givens
    }

    /**
     * Puts solution digits back until the recipe's minimum given count is met.
     * Symmetric groups are restored first so the board stays arranged when it can.
     */
    private fun restoreGivens(design: Design, givens: MutableSet<Int>, symmetry: Symmetry) {
        if (recipe.minGivens <= 0 || givens.size >= recipe.minGivens) return
        val orbits = (0 until Board.CELLS).map { symmetry.orbit(it) }.distinctBy { it.minOrNull() }.shuffled(random)
        for (orbit in orbits) {
            if (givens.size >= recipe.minGivens) return
            val missing = orbit.filter { it !in givens }
            if (missing.isEmpty()) continue
            if (givens.size + missing.size <= recipe.maxGivens) {
                givens += missing
            }
        }
        if (givens.size >= recipe.minGivens) return
        val rest = (0 until Board.CELLS).filter { it !in givens }.shuffled(random)
        for (cell in rest) {
            if (givens.size >= recipe.minGivens) return
            givens += cell
        }
    }

    /** Depth-first search with random branch order, using the engine's propagation. */
    private fun randomSolution(): IntArray? {
        val empty = Design(IntArray(Board.CELLS), recipe.globals, emptyList(), fog = false)
        val loaded = empty.puzzle("blank", "blank", emptyList(), withSolution = false).load()
        var nodes = 0
        fun search(values: IntArray): IntArray? {
            if (++nodes > 5_000) return null
            val state = loaded.propagate(values)
            if (state.contradiction() || loaded.validate(state.values).isNotEmpty()) return null
            if (state.values.none { it == EMPTY }) return state.values
            val open = state.values.indices.filter { state.values[it] == EMPTY }
            val fewest = open.minOf { state.candidates[it].countOneBits() }
            val branch = open.filter { state.candidates[it].countOneBits() == fewest }.random(random)
            for (digit in state.digitsAt(branch).shuffled(random)) {
                val next = state.values.copyOf()
                next[branch] = digit
                search(next)?.let { return it }
            }
            return null
        }
        repeat(20) {
            nodes = 0
            search(IntArray(Board.CELLS) { EMPTY })?.let { return it }
        }
        return null
    }

    companion object {
        const val TOOL = "variant-sudoku generator 1"
    }
}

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
 * 2. clues read off that grid (thermometers, arrows, cages, dots, X/V);
 * 3. givens removed one at a time, kept out whenever [Grader] still solves the
 *    puzzle by logic within the recipe's round limit;
 * 4. clues the solve does not need dropped the same way, then givens again;
 * 5. checks: the engine's own search finds exactly one solution, the solution passes
 *    every rule, and no more than the recipe's givens are printed.
 *
 * The same recipe and seed always give the same puzzle.
 */
class Generator(private val recipe: Recipe, private val seed: Long) {
    private val random = Random(seed)

    fun generate(id: String, title: String): Generated? {
        val solution = randomSolution() ?: return null
        var design = Design(solution, recipe.globals, clues(solution), recipe.fog)
        if (!Grader.grade(design, (0 until Board.CELLS).toList()).solved) return null

        var givens = reduceGivens(design, (0 until Board.CELLS).toMutableSet())
        design = pruneClues(design, givens)
        givens = reduceGivens(design, givens)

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

    private fun reduceGivens(design: Design, start: Set<Int>): MutableSet<Int> {
        val givens = start.toMutableSet()
        for (cell in givens.toList().shuffled(random)) {
            givens -= cell
            if (!accepts(design, givens)) givens += cell
        }
        return givens
    }

    private fun pruneClues(design: Design, givens: Set<Int>): Design {
        var current = design
        for (clue in design.clues.shuffled(random)) {
            val trial = current.withClues(current.clues - clue)
            if (accepts(trial, givens)) current = trial
        }
        return current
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

    private fun clues(solution: IntArray): List<Clue> {
        val lineCells = mutableSetOf<Int>()
        val diagonals = mutableSetOf<Int>()
        val out = mutableListOf<Clue>()
        repeat(recipe.thermos.pick()) { thermo(solution, lineCells, diagonals)?.let { out += it } }
        repeat(recipe.arrows.pick()) { arrow(solution, lineCells, diagonals)?.let { out += it } }
        val cageCells = mutableSetOf<Int>()
        repeat(recipe.cages.pick()) { cage(solution, cageCells)?.let { out += it } }
        out += dots(solution, recipe.dots.pick())
        out += xvs(solution, recipe.xv.pick())
        return out
    }

    private fun IntRange.pick(): Int = if (isEmpty()) 0 else random.nextInt(first, last + 1)

    private fun stepAllowed(a: Int, b: Int, diagonals: Set<Int>, pending: Set<Int>): Boolean {
        val block = Board.diagonalBlock(a, b) ?: return true
        return block !in diagonals && block !in pending
    }

    private fun thermo(solution: IntArray, used: MutableSet<Int>, diagonals: MutableSet<Int>): Clue.Thermo? {
        repeat(60) {
            val start = (0 until Board.CELLS).filter { it !in used && solution[it] <= 7 }.randomOrNull(random) ?: return null
            val target = random.nextInt(3, 7)
            val path = mutableListOf(start)
            val pending = mutableSetOf<Int>()
            while (path.size < target) {
                val last = path.last()
                val options = Board.neighbours(last, diagonal = true).filter {
                    it !in used && it !in path && solution[it] > solution[last] &&
                        stepAllowed(last, it, diagonals, pending)
                }
                if (options.isEmpty()) break
                // Small steps leave room for longer thermometers.
                val next = if (random.nextDouble() < 0.6) options.minBy { solution[it] } else options.random(random)
                Board.diagonalBlock(last, next)?.let { pending += it }
                path += next
            }
            if (path.size >= 3) {
                used += path
                diagonals += pending
                return Clue.Thermo(path)
            }
        }
        return null
    }

    private fun arrow(solution: IntArray, used: MutableSet<Int>, diagonals: MutableSet<Int>): Clue.Arrow? {
        val bulbs = (0 until Board.CELLS).filter { it !in used && solution[it] >= 3 }.shuffled(random)
        for (bulb in bulbs.take(30)) {
            val length = random.nextInt(2, 4)
            val shaft = shaftFrom(bulb, solution[bulb], length, solution, used, diagonals) ?: continue
            used += bulb
            used += shaft
            var prev = bulb
            for (cell in shaft) {
                Board.diagonalBlock(prev, cell)?.let { diagonals += it }
                prev = cell
            }
            return Clue.Arrow(bulb, shaft)
        }
        return null
    }

    private fun shaftFrom(bulb: Int, total: Int, length: Int, solution: IntArray, used: Set<Int>, diagonals: Set<Int>): List<Int>? {
        fun extend(path: List<Int>, sum: Int, pending: Set<Int>): List<Int>? {
            val shaft = path.drop(1)
            if (shaft.size == length) return if (sum == total) shaft else null
            val last = path.last()
            for (next in Board.neighbours(last, diagonal = true).shuffled(random)) {
                if (next in used || next in path || sum + solution[next] > total) continue
                if (!stepAllowed(last, next, diagonals, pending)) continue
                val block = Board.diagonalBlock(last, next)
                extend(path + next, sum + solution[next], if (block == null) pending else pending + block)?.let { return it }
            }
            return null
        }
        return extend(listOf(bulb), 0, emptySet())
    }

    private fun cage(solution: IntArray, used: MutableSet<Int>): Clue.Cage? {
        repeat(40) {
            val start = (0 until Board.CELLS).filter { it !in used }.randomOrNull(random) ?: return null
            val size = random.nextInt(2, 5)
            val cells = mutableListOf(start)
            while (cells.size < size) {
                val options = cells.flatMap { Board.neighbours(it, diagonal = false) }.distinct().filter { cell ->
                    cell !in used && cell !in cells && cells.none { solution[it] == solution[cell] }
                }
                if (options.isEmpty()) break
                cells += options.random(random)
            }
            if (cells.size >= 2) {
                used += cells
                return Clue.Cage(cells.sortedWith(compareBy({ Board.row(it) }, { Board.col(it) })), cells.sumOf { solution[it] })
            }
        }
        return null
    }

    private fun dots(solution: IntArray, count: Int): List<Clue.Dot> =
        Board.orthogonalEdges().mapNotNull { (a, b) ->
            val x = solution[a]
            val y = solution[b]
            val white = kotlin.math.abs(x - y) == 1
            val black = x == 2 * y || y == 2 * x
            when {
                white && black -> Clue.Dot(a, b, black = random.nextBoolean())
                white -> Clue.Dot(a, b, black = false)
                black -> Clue.Dot(a, b, black = true)
                else -> null
            }
        }.shuffled(random).take(count)

    private fun xvs(solution: IntArray, count: Int): List<Clue.Xv> =
        Board.orthogonalEdges().mapNotNull { (a, b) ->
            when (solution[a] + solution[b]) {
                10 -> Clue.Xv(a, b, x = true)
                5 -> Clue.Xv(a, b, x = false)
                else -> null
            }
        }.shuffled(random).take(count)

    companion object {
        const val TOOL = "variant-sudoku generator 1"
    }
}

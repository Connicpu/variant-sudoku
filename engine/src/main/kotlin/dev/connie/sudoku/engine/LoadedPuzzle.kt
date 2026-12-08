package dev.connie.sudoku.engine

import dev.connie.sudoku.grid.Grid
import dev.connie.sudoku.grid.SolveState
import dev.connie.sudoku.grid.ValueBoard
import dev.connie.sudoku.model.EMPTY
import dev.connie.sudoku.model.Puzzle
import dev.connie.sudoku.rules.Conflict
import dev.connie.sudoku.rules.Constraint
import dev.connie.sudoku.rules.ConstraintRegistry
import dev.connie.sudoku.state.placementTargets

/**
 * A [Puzzle] with its geometry parsed and its rules instantiated.
 * This is the object the validator, the solver, and the grid view share.
 */
class LoadedPuzzle(val puzzle: Puzzle) {
    val grid: Grid = Grid(puzzle)
    val constraints: List<Constraint> = puzzle.constraints.mapIndexed { index, spec ->
        ConstraintRegistry.create(spec, grid, index)
    }

    /** Givens only. In-progress digits stay on the play state. */
    val givenValues: IntArray = IntArray(grid.cellCount) { EMPTY }.also { values ->
        for ((address, digit) in puzzle.givens) {
            val index = grid.indexOf(address)
            require(grid.codec.supports(digit)) { "Given $digit at $address is not in the digit set." }
            values[index] = digit
        }
    }

    fun isGiven(index: Int): Boolean = givenValues[index] != EMPTY

    /**
     * Per-digit placement totals for this puzzle body. Built once: the solution
     * does not change while the puzzle is open.
     */
    val placementTargets: Map<Int, Int> =
        placementTargets(puzzle.digits, puzzle.solution, grid.rows)

    fun validate(values: IntArray): List<Conflict> {
        val board = ValueBoard(grid, values)
        return constraints.flatMap { it.validate(board) }
    }

    /**
     * Every other cell that an enforced rule says cannot hold the same digit as [index].
     * Rules that do not make cells see each other contribute nothing.
     * The set is cached: a drag asks for the same cells again and again, and the
     * geometry does not change during a solve.
     */
    fun seenCells(index: Int): Set<Int> {
        if (index !in 0 until grid.cellCount) return emptySet()
        seenCache[index]?.let { return it }
        val seen = LinkedHashSet<Int>()
        for (constraint in constraints) {
            for (other in constraint.sees(index)) {
                if (other != index && other in 0 until grid.cellCount) seen += other
            }
        }
        seenCache[index] = seen
        return seen
    }

    /**
     * Cells to tint for a selection.
     * The same placed digit in every cell: the union of [seenCells].
     * Every cell empty: the intersection of [seenCells], without the selection.
     * A mix of digits, or digits together with empties: nothing.
     * One empty cell is its own seen set. [visible] drops fogged cells from the tint.
     * Seen sets are cached, so a drag only unions or intersects them.
     */
    fun ruledOutBy(selected: Iterable<Int>, values: List<Int>, visible: (Int) -> Boolean = { true }): Set<Int> {
        val indexes = selected.asSequence().distinct().toList()
        if (indexes.isEmpty()) return emptySet()
        var digit = EMPTY
        var anyDigit = false
        var anyEmpty = false
        for (index in indexes) {
            if (index !in values.indices) return emptySet()
            val value = values[index]
            if (value == EMPTY) {
                anyEmpty = true
            } else {
                anyDigit = true
                if (digit == EMPTY) digit = value else if (value != digit) return emptySet()
            }
        }
        if (anyDigit && anyEmpty) return emptySet()
        if (anyDigit) {
            var seen: LinkedHashSet<Int>? = null
            for (index in indexes) {
                if (!visible(index)) continue
                val cells = seenCells(index, digit)
                val into = seen ?: LinkedHashSet<Int>(cells.size).also { seen = it }
                for (other in cells) {
                    if (visible(other)) into.add(other)
                }
            }
            return seen ?: emptySet()
        }
        val chosen = indexes.toSet()
        var shared: MutableSet<Int>? = null
        for (index in indexes) {
            if (index !in 0 until grid.cellCount) return emptySet()
            val cells = HashSet<Int>()
            for (other in seenCells(index)) {
                if (other !in chosen && visible(other)) cells.add(other)
            }
            if (shared == null) {
                shared = cells
            } else {
                shared.retainAll(cells)
            }
            if (shared.isEmpty()) return emptySet()
        }
        return shared ?: emptySet()
    }

    /**
     * Cells to tint for a selection, treating a showing letter as a value.
     * Every selected cell shows the same letter: the union of [letterPeers].
     * Every selected cell holds the same digit, or every cell is empty: [ruledOutBy].
     * A digit and a letter, two different letters, or a letter and an empty cell: nothing.
     * A digit covers a letter, so that cell counts as the digit.
     */
    fun selectionSeen(
        selected: Iterable<Int>,
        values: List<Int>,
        letters: List<Int>,
        visible: (Int) -> Boolean = { true },
    ): Set<Int> {
        val indexes = selected.asSequence().distinct().toList()
        if (indexes.isEmpty()) return emptySet()
        var kind = 0
        var symbol = EMPTY
        for (index in indexes) {
            if (index !in 0 until grid.cellCount) return emptySet()
            val digit = values.getOrNull(index) ?: EMPTY
            val letter = if (digit == EMPTY) letters.getOrNull(index) ?: EMPTY else EMPTY
            val cellKind = when {
                digit != EMPTY -> 1
                letter != EMPTY -> 2
                else -> 3
            }
            val cellSymbol = if (cellKind == 1) digit else letter
            if (kind == 0) {
                kind = cellKind
                symbol = cellSymbol
            } else if (cellKind != kind || (cellKind != 3 && cellSymbol != symbol)) {
                return emptySet()
            }
        }
        if (kind != 2) return ruledOutBy(indexes, values, visible)
        var seen: LinkedHashSet<Int>? = null
        for (index in indexes) {
            if (!visible(index)) continue
            val cells = letterPeers(index)
            val into = seen ?: LinkedHashSet<Int>(cells.size).also { seen = it }
            for (other in cells) {
                if (visible(other)) into.add(other)
            }
        }
        return seen ?: emptySet()
    }

    /**
     * Pencil digits each cell cannot still be, because a cell that sees it
     * already holds that digit. Corner marks and centre marks both use this.
     * The result depends only on placed digits, so a mark written after the
     * digit was entered is still listed. One pass over the placed cells reuses
     * the cached [seenCells] sets, which follow every rule that makes cells see
     * each other.
     */
    fun ruledOutCenterDigits(values: List<Int>): List<Set<Int>> {
        val ruled = Array(grid.cellCount) { HashSet<Int>() }
        val limit = minOf(values.size, grid.cellCount)
        for (index in 0 until limit) {
            val digit = values[index]
            if (digit == EMPTY) continue
            for (other in seenCells(index, digit)) {
                ruled[other].add(digit)
            }
        }
        return ruled.map { it.toSet() }
    }

    private val seenCache = arrayOfNulls<Set<Int>>(grid.cellCount)
    private val seenDigitCache = HashMap<Long, Set<Int>>()

    /**
     * Cells that cannot hold [digit] because [index] holds it. Rules that name
     * only some digits, such as anti-queen on 9, contribute only for those digits.
     */
    fun seenCells(index: Int, digit: Int): Set<Int> {
        if (index !in 0 until grid.cellCount) return emptySet()
        if (digit == EMPTY) return seenCells(index)
        val key = index.toLong().shl(32) or (digit.toLong() and 0xffffffffL)
        seenDigitCache[key]?.let { return it }
        val seen = LinkedHashSet<Int>()
        for (constraint in constraints) {
            for (other in constraint.sees(index, digit)) {
                if (other != index && other in 0 until grid.cellCount) seen += other
            }
        }
        seenDigitCache[key] = seen
        return seen
    }

    /** Cells that cannot share a letter with [index], using each no-repeat rule's full geometry. */
    fun letterPeers(index: Int): Set<Int> {
        if (index !in 0 until grid.cellCount) return emptySet()
        val seen = LinkedHashSet<Int>()
        for (constraint in constraints) {
            for (other in constraint.letterPeers(index)) {
                if (other != index && other in 0 until grid.cellCount) seen += other
            }
        }
        return seen
    }

    fun solveState(values: IntArray, record: Boolean = false): SolveState =
        SolveState.initial(grid, values, record)

    /**
     * One propagation pass: every rule deletes candidates, naked singles are filled,
     * and the loop repeats until nothing changes. The returned state is a copy.
     */
    fun propagate(values: IntArray, record: Boolean = false): SolveState {
        val state = SolveState.initial(grid, values, record)
        repeat(grid.cellCount * grid.digits.size + 1) {
            state.changed = false
            for (constraint in constraints) {
                state.constraintId = constraint.id
                constraint.eliminate(state)
                if (state.contradiction()) return state
            }
            assignNakedSingles(state)
            if (!state.changed || state.contradiction()) return state
        }
        return state
    }

    private fun assignNakedSingles(state: SolveState) {
        for (index in state.values.indices) {
            if (state.values[index] != EMPTY) {
                state.keepOnly(index, state.values[index])
                continue
            }
            val mask = state.candidates[index]
            if (mask == 0L || (mask and (mask - 1)) != 0L) continue
            val bit = mask.countTrailingZeroBits()
            state.values[index] = grid.codec.digitAt(bit)
            state.changed = true
        }
    }
}

fun Puzzle.load(): LoadedPuzzle = LoadedPuzzle(this)

/** Pencil digits, corner or centre, that should be drawn in the conflict colour. */
fun conflictingPencilDigits(marks: Collection<Int>, ruledOut: Set<Int>): Set<Int> =
    marks.filterTo(linkedSetOf()) { it in ruledOut }

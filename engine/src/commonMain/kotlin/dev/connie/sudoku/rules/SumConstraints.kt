package dev.connie.sudoku.rules

import dev.connie.sudoku.grid.BoardView
import dev.connie.sudoku.grid.Grid
import dev.connie.sudoku.grid.SolveState
import dev.connie.sudoku.model.CageSpec
import dev.connie.sudoku.model.EMPTY

class KillerConstraint(
    override val id: String,
    private val grid: Grid,
    cages: List<CageSpec>,
    private val unique: Boolean,
) : Constraint {
    override val type: String = "killer"

    private data class Cage(val cells: List<Int>, val sum: Int?, val op: String, val contains: List<Int>)

    private val cages: List<Cage> = cages.map { spec ->
        Cage(spec.cells.map(grid::indexOf).distinct(), spec.sum, normalizeOp(spec.op), spec.contains.distinct())
    }

    override fun validate(board: BoardView): List<Conflict> = buildList {
        for (cage in cages) {
            addAll(distinctConflictsIf(cage, board))
            addAll(containsConflicts(cage, board))
            val target = cage.sum ?: continue
            val (sum, unknown) = sumAndUnknown(board, cage.cells)
            if (unknown == 0) {
                if (!compare(sum, cage.op, target)) {
                    add(cageConflict(cage, "Cage total $sum does not satisfy ${cage.op} $target."))
                }
                continue
            }
            if (cage.op != "=") continue
            val available = availableDigits(board, cage.cells)
            if (unique && available.size < unknown) {
                add(cageConflict(cage, "Not enough distinct digits left for the cage."))
                continue
            }
            val low = if (unique) available.sorted().take(unknown).sum() else grid.codec.minimum * unknown
            val high = if (unique) available.sortedDescending().take(unknown).sum() else grid.codec.maximum * unknown
            if (sum + low > target || sum + high < target) {
                add(cageConflict(cage, "Cage cannot reach $target."))
            }
        }
    }

    override fun eliminate(state: SolveState) {
        for (cage in cages) {
            if (unique) distinctEliminate(cage.cells, state, permutation = false)
            eliminateContains(state, cage)
            val target = cage.sum ?: continue
            if (cage.op == "=") {
                retainExactDistinctSum(state, cage.cells, target, unique)
            } else {
                eliminateInequality(state, cage, target)
            }
        }
    }

    override fun sees(index: Int): List<Int> =
        if (unique) peersOf(index, cages.map { it.cells }) else emptyList()

    private fun distinctConflictsIf(cage: Cage, board: BoardView): List<Conflict> {
        if (!unique) return emptyList()
        return distinctConflicts(cage.cells, board, id, type, "Killer cage")
    }

    private fun cageConflict(cage: Cage, message: String) = Conflict(
        id,
        type,
        grid.cellsOf(cage.cells),
        message,
    )

    private fun sumAndUnknown(board: BoardView, cells: List<Int>): Pair<Int, Int> {
        var sum = 0
        var unknown = 0
        for (cell in cells) {
            val value = board.value(cell)
            if (value == EMPTY) unknown++ else sum += value
        }
        return sum to unknown
    }

    private fun availableDigits(board: BoardView, cells: List<Int>): List<Int> {
        val used = cells.map { board.value(it) }.filter { it != EMPTY }.toSet()
        return grid.digits.filter { it !in used }
    }

    private fun containsConflicts(cage: Cage, board: BoardView): List<Conflict> {
        if (cage.contains.isEmpty()) return emptyList()
        val filled = cage.cells.map { board.value(it) }.filter { it != EMPTY }
        val unknown = cage.cells.size - filled.size
        val missing = cage.contains.filter { digit -> filled.count { it == digit } == 0 }
        if (missing.size > unknown) {
            return listOf(cageConflict(cage, "Cage is missing ${missing.joinToString()}."))
        }
        return emptyList()
    }

    private fun eliminateContains(state: SolveState, cage: Cage) {
        for (digit in cage.contains) {
            if (cage.cells.any { state.value(it) == digit }) continue
            val homes = cage.cells.filter { state.value(it) == EMPTY && state.allows(it, digit) }
            if (homes.isEmpty()) {
                state.wipe(cage.cells.first())
                return
            }
            if (homes.size == 1) state.keepOnly(homes.first(), digit)
        }
    }

    private fun eliminateInequality(state: SolveState, cage: Cage, target: Int) {
        val bounds = relaxedBounds(state, cage.cells, null, null)
        if (bounds == null || !compare(bounds.first, bounds.second, cage.op, target)) {
            state.wipe(cage.cells.first())
            return
        }
        for (cell in cage.cells) {
            if (state.value(cell) != EMPTY) continue
            for (digit in state.digitsAt(cell)) {
                val next = relaxedBounds(state, cage.cells, cell, digit) ?: continue
                if (!compare(next.first, next.second, cage.op, target)) state.remove(cell, digit)
            }
        }
    }

    /** Independent min and max. Uniqueness is enforced separately, so these bounds stay safe. */
    private fun relaxedBounds(state: SolveState, cells: List<Int>, fixedCell: Int?, fixedDigit: Int?): Pair<Int, Int>? {
        var low = 0
        var high = 0
        for (cell in cells) {
            val value = if (cell == fixedCell) fixedDigit else state.value(cell)
            if (value != null && value != EMPTY) {
                low += value
                high += value
                continue
            }
            val options = state.digitsAt(cell)
            if (options.isEmpty()) return null
            low += options.min()
            high += options.max()
        }
        return low to high
    }
}

internal fun normalizeOp(op: String): String = when (op.trim()) {
    "=", "==", "eq" -> "="
    ">", "gt" -> ">"
    ">=", "ge", "gte" -> ">="
    "<", "lt" -> "<"
    "<=", "le", "lte" -> "<="
    "!=", "<>", "ne" -> "!="
    else -> op.trim()
}

internal fun compare(sum: Int, op: String, target: Int): Boolean = when (op) {
    ">" -> sum > target
    ">=" -> sum >= target
    "<" -> sum < target
    "<=" -> sum <= target
    "!=" -> sum != target
    else -> sum == target
}

internal fun compare(low: Int, high: Int, op: String, target: Int): Boolean = when (op) {
    ">" -> high > target
    ">=" -> high >= target
    "<" -> low < target
    "<=" -> low <= target
    "!=" -> low != target || high != target
    else -> low <= target && high >= target
}

class ArrowConstraint(
    override val id: String,
    private val grid: Grid,
    arrows: List<Pair<List<String>, List<List<String>>>>,
) : Constraint {
    override val type: String = "arrow"

    private data class Arrow(val bulb: List<Int>, val shaft: List<Int>)

    private val arrows: List<Arrow> = arrows.map { (bulb, lines) ->
        val bulbCells = bulb.map(grid::indexOf).distinct()
        require(bulbCells.isNotEmpty()) { "An arrow needs a bulb." }
        val bulbSet = bulbCells.toSet()
        val shaft = lines.flatten().map(grid::indexOf).filter { it !in bulbSet }.distinct()
        Arrow(bulbCells, shaft)
    }

    override fun validate(board: BoardView): List<Conflict> = buildList {
        for (arrow in arrows) {
            if (arrow.shaft.isEmpty()) {
                add(conflict(arrow, "Arrow has no cells outside the bulb to sum."))
                continue
            }
            val bulb = placeBounds(board, arrow.bulb)
            val shaft = range(board, arrow.shaft)
            if (!bulb.unknown && shaft.unknown == 0 && bulb.min != shaft.sum) {
                add(conflict(arrow, "Arrow total ${shaft.sum} does not match the bulb ${bulb.min}."))
            } else if (bulb.max < shaft.sum + shaft.unknown * grid.codec.minimum ||
                shaft.sum + shaft.unknown * grid.codec.maximum < bulb.min
            ) {
                add(conflict(arrow, "Arrow totals cannot meet."))
            }
        }
    }

    override fun eliminate(state: SolveState) {
        for (arrow in arrows) {
            if (arrow.shaft.isEmpty()) continue
            val bulbValues = possiblePlaceValues(state, arrow.bulb)
            val shaftSums = possibleSums(state, arrow.shaft)
            val shared = bulbValues.intersect(shaftSums)
            if (shared.isEmpty()) {
                state.wipe(arrow.shaft.first())
                continue
            }
            retainPlaceValues(state, arrow.bulb, shared)
            retainSums(state, arrow.shaft, shared)
        }
    }

    private data class Place(val min: Int, val max: Int, val unknown: Boolean)

    /** A one-cell bulb is that digit. A pill reads its cells as a multi-digit number. */
    private fun placeBounds(board: BoardView, cells: List<Int>): Place {
        var min = 0
        var max = 0
        var unknown = false
        for (cell in cells) {
            val value = board.value(cell)
            if (value == EMPTY) {
                unknown = true
                min = min * 10 + grid.codec.minimum
                max = max * 10 + grid.codec.maximum
            } else {
                min = min * 10 + value
                max = max * 10 + value
            }
        }
        return Place(min, max, unknown)
    }

    private data class Range(val sum: Int, val unknown: Int)

    private fun range(board: BoardView, cells: List<Int>): Range {
        var sum = 0
        var unknown = 0
        for (cell in cells) {
            val value = board.value(cell)
            if (value == EMPTY) unknown++ else sum += value
        }
        return Range(sum, unknown)
    }

    private fun conflict(arrow: Arrow, message: String) = Conflict(
        id,
        type,
        grid.cellsOf(arrow.bulb + arrow.shaft),
        message,
    )
}

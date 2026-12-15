package dev.connie.sudoku.rules

import dev.connie.sudoku.grid.BoardView
import dev.connie.sudoku.grid.Grid
import dev.connie.sudoku.grid.SolveState
import dev.connie.sudoku.model.CellRef
import dev.connie.sudoku.model.EMPTY

internal fun distinctConflicts(
    cells: List<Int>,
    board: BoardView,
    id: String,
    type: String,
    label: String,
): List<Conflict> {
    val byDigit = LinkedHashMap<Int, MutableList<Int>>()
    for (cell in cells) {
        val digit = board.value(cell)
        if (digit == EMPTY) continue
        byDigit.getOrPut(digit) { mutableListOf() }.add(cell)
    }
    val grid = board.grid
    return byDigit.mapNotNull { (digit, where) ->
        if (where.size < 2) return@mapNotNull null
        Conflict(
            constraintId = id,
            constraintType = type,
            cells = where.map { grid.cellOf(it) }.toSet(),
            message = "$label repeats $digit.",
        )
    }
}

/**
 * All-different elimination. Hidden singles are applied only when the group is a
 * permutation of the whole digit set (a row, box, or full extra region). A killer
 * cage is all-different without being a complete set, so it passes `permutation = false`.
 */
internal fun distinctEliminate(cells: List<Int>, state: SolveState, permutation: Boolean) {
    val placed = HashMap<Int, Int>()
    for (cell in cells) {
        val digit = state.value(cell)
        if (digit == EMPTY) continue
        state.keepOnly(cell, digit)
        if (digit !in placed) placed[digit] = cell
    }
    for ((digit, owner) in placed) {
        for (cell in cells) {
            if (cell != owner) state.remove(cell, digit)
        }
    }
    if (!permutation) return
    nakedPairs(cells, state)
    for (digit in state.grid.digits) {
        if (digit in placed) continue
        var only = -1
        var count = 0
        for (cell in cells) {
            if (state.value(cell) == EMPTY && state.allows(cell, digit)) {
                count++
                only = cell
                if (count > 1) break
            }
        }
        if (count == 1) state.keepOnly(only, digit)
    }
}

/** Two cells that share a two-digit mask claim those digits for themselves. */
private fun nakedPairs(cells: List<Int>, state: SolveState) {
    val open = cells.filter { state.value(it) == EMPTY }
    for (left in open.indices) {
        val mask = state.candidates[open[left]]
        if (mask.countOneBits() != 2) continue
        for (right in left + 1 until open.size) {
            if (state.candidates[open[right]] != mask) continue
            for (other in open) {
                if (other == open[left] || other == open[right]) continue
                var bits = mask
                while (bits != 0L) {
                    val bit = bits.countTrailingZeroBits()
                    bits = bits and (bits - 1)
                    state.remove(other, state.grid.codec.digitAt(bit))
                }
            }
        }
    }
}

internal fun Grid.cellsOf(indexes: Collection<Int>): Set<CellRef> =
    indexes.map { cellOf(it) }.toSet()

internal fun permutationSized(grid: Grid, cells: List<Int>): Boolean = cells.size == grid.digits.size

/** Cells in [groups] that share a group with [index], excluding [index] itself. */
internal fun peersOf(index: Int, groups: Iterable<Collection<Int>>): List<Int> {
    val out = ArrayList<Int>()
    for (group in groups) {
        if (index !in group) continue
        for (cell in group) if (cell != index) out.add(cell)
    }
    return out
}

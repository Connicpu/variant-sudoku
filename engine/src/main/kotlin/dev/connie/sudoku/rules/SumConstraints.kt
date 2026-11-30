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

    private data class Cage(val cells: List<Int>, val sum: Int?)

    private val cages: List<Cage> = cages.map { spec ->
        Cage(spec.cells.map(grid::indexOf).distinct(), spec.sum)
    }

    override fun validate(board: BoardView): List<Conflict> = buildList {
        for (cage in cages) {
            addAll(distinctConflictsIf(cage, board))
            val target = cage.sum ?: continue
            val (sum, unknown) = sumAndUnknown(board, cage.cells)
            if (unknown == 0) {
                if (sum != target) {
                    add(cageConflict(cage, "Cage sums to $sum, not $target."))
                }
                continue
            }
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
            val target = cage.sum ?: continue
            retainExactDistinctSum(state, cage.cells, target, unique)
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

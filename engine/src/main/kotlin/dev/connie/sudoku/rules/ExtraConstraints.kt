package dev.connie.sudoku.rules

import dev.connie.sudoku.grid.BoardView
import dev.connie.sudoku.grid.Grid
import dev.connie.sudoku.grid.SolveState
import dev.connie.sudoku.model.CellSumGroupSpec
import dev.connie.sudoku.model.EMPTY

class NegativeSumConstraint(
    override val id: String,
    private val grid: Grid,
    sums: List<Int>,
    except: List<List<String>>,
) : Constraint {
    override val type: String = "negative-sum"
    private val forbidden: Set<Int> = sums.toSet()
    private val exempt: Set<Pair<Int, Int>> = except.map { cells ->
        require(cells.size == 2) { "A negative-sum exception joins exactly two cells." }
        key(grid.indexOf(cells[0]), grid.indexOf(cells[1]))
    }.toSet()

    override fun validate(board: BoardView): List<Conflict> = buildList {
        if (forbidden.isEmpty()) return@buildList
        for ((a, b) in grid.orthogonalEdges) {
            if (key(a, b) in exempt) continue
            val av = board.value(a)
            val bv = board.value(b)
            if (av == EMPTY || bv == EMPTY) continue
            if (av + bv in forbidden) {
                add(Conflict(id, type, setOf(grid.cellOf(a), grid.cellOf(b)), "Adjacent cells sum to a forbidden total."))
            }
        }
    }

    override fun eliminate(state: SolveState) {
        if (forbidden.isEmpty()) return
        repeat(grid.digits.size) {
            var moved = false
            for ((a, b) in grid.orthogonalEdges) {
                if (key(a, b) in exempt) continue
                moved = filter(state, a, b) { x, y -> (x + y) !in forbidden } || moved
            }
            if (!moved) return
        }
    }
}

class NonconsecutiveConstraint(
    override val id: String,
    private val grid: Grid,
    cells: List<String>,
) : Constraint {
    override val type: String = "nonconsecutive"
    private val scope: Set<Int>? = cells.takeIf { it.isNotEmpty() }?.map(grid::indexOf)?.toSet()
    private val edges: List<Pair<Int, Int>> = grid.orthogonalEdges.filter { (a, b) ->
        scope == null || (a in scope && b in scope)
    }

    override fun validate(board: BoardView): List<Conflict> = buildList {
        for ((a, b) in edges) {
            val av = board.value(a)
            val bv = board.value(b)
            if (av != EMPTY && bv != EMPTY && kotlin.math.abs(av - bv) == 1) {
                add(Conflict(id, type, setOf(grid.cellOf(a), grid.cellOf(b)), "Adjacent cells are consecutive."))
            }
        }
    }

    override fun eliminate(state: SolveState) {
        repeat(grid.digits.size) {
            var moved = false
            for ((a, b) in edges) {
                moved = filter(state, a, b) { x, y -> kotlin.math.abs(x - y) != 1 } || moved
            }
            if (!moved) return
        }
    }
}

class DutchFlatMatesConstraint(
    override val id: String,
    private val grid: Grid,
    digit: Int?,
    above: Int?,
    below: Int?,
) : Constraint {
    override val type: String = "dutch-flat-mates"
    private val sorted = grid.digits.sorted()
    private val digit: Int = digit ?: sorted[sorted.size / 2]
    private val above: Int = above ?: grid.codec.minimum
    private val below: Int = below ?: grid.codec.maximum

    override fun validate(board: BoardView): List<Conflict> = buildList {
        for (cell in 0 until grid.cellCount) {
            if (board.value(cell) != digit) continue
            val upDead = optionDead(board, aboveOf(cell), above)
            val downDead = optionDead(board, belowOf(cell), below)
            if (upDead && downDead) {
                add(Conflict(id, type, setOf(grid.cellOf(cell)), "$digit needs $above above or $below below."))
            }
        }
    }

    override fun eliminate(state: SolveState) {
        for (cell in 0 until grid.cellCount) {
            val up = aboveOf(cell)
            val down = belowOf(cell)
            val placed = state.value(cell)
            if (placed == EMPTY) {
                if (!canBeFlat(state, up, down)) state.remove(cell, digit)
                continue
            }
            if (placed != digit) continue
            forcePartner(state, up, above, down, below)
            forcePartner(state, down, below, up, above)
        }
    }

    private fun canBeFlat(state: SolveState, up: Int, down: Int): Boolean {
        val upOk = up >= 0 && (state.value(up) == above || (state.value(up) == EMPTY && state.allows(up, above)))
        val downOk = down >= 0 && (state.value(down) == below || (state.value(down) == EMPTY && state.allows(down, below)))
        return upOk || downOk
    }

    private fun forcePartner(state: SolveState, cell: Int, need: Int, other: Int, otherNeed: Int) {
        if (cell < 0) return
        val otherValue = if (other < 0) EMPTY else state.value(other)
        val otherWorks = other >= 0 && (otherValue == otherNeed || (otherValue == EMPTY && state.allows(other, otherNeed)))
        if (otherWorks) return
        if (state.value(cell) == EMPTY) state.keepOnly(cell, need)
    }

    /** An empty neighbour can still take the required digit. A missing cell cannot. */
    private fun optionDead(board: BoardView, cell: Int, need: Int): Boolean {
        if (cell < 0) return true
        val value = board.value(cell)
        return value != EMPTY && value != need
    }

    private fun aboveOf(cell: Int): Int {
        val at = grid.cellOf(cell)
        return if (at.row == 0) -1 else grid.index(at.row - 1, at.col)
    }

    private fun belowOf(cell: Int): Int {
        val at = grid.cellOf(cell)
        return if (at.row == grid.rows - 1) -1 else grid.index(at.row + 1, at.col)
    }
}

class CellSumConstraint(
    override val id: String,
    private val grid: Grid,
    groups: List<CellSumGroupSpec>,
) : Constraint {
    override val type: String = "cell-sum"

    private data class Group(val cells: List<Int>, val sum: Int)

    private val groups: List<Group> = groups.map { spec ->
        Group(spec.cells.map(grid::indexOf).distinct(), spec.sum)
    }

    override fun validate(board: BoardView): List<Conflict> = buildList {
        for (group in groups) {
            val (sum, unknown) = filledSum(board, group.cells)
            if (unknown == 0 && sum != group.sum) {
                add(conflict(group, "Cells sum to $sum, not ${group.sum}."))
            } else if (group.sum < sum + unknown * grid.codec.minimum || group.sum > sum + unknown * grid.codec.maximum) {
                add(conflict(group, "Cells cannot total ${group.sum}."))
            }
        }
    }

    override fun eliminate(state: SolveState) {
        for (group in groups) retainSums(state, group.cells, setOf(group.sum))
    }

    private fun conflict(group: Group, message: String) =
        Conflict(id, type, grid.cellsOf(group.cells), message)

    private fun filledSum(board: BoardView, cells: List<Int>): Pair<Int, Int> {
        var sum = 0
        var unknown = 0
        for (cell in cells) {
            val value = board.value(cell)
            if (value == EMPTY) unknown++ else sum += value
        }
        return sum to unknown
    }
}

class PseudokuConstraint(
    override val id: String,
    private val grid: Grid,
    houses: List<String>,
) : Constraint {
    override val type: String = "pseudoku"
    private val groups: List<List<Int>> = buildList {
        val wanted = houses.map { it.lowercase() }.toSet()
        if ("rows" in wanted) {
            for (row in 0 until grid.rows) add(grid.row(row))
        }
        if ("columns" in wanted) {
            for (col in 0 until grid.cols) add(grid.column(col))
        }
        if ("boxes" in wanted) {
            grid.boxes?.let { addAll(it) }
        }
    }

    override fun validate(board: BoardView): List<Conflict> = buildList {
        for (group in groups) addAll(check(board, group))
    }

    override fun eliminate(state: SolveState) {
        for (group in groups) eliminateHouse(state, group)
    }

    private fun check(board: BoardView, group: List<Int>): List<Conflict> {
        val counts = HashMap<Int, MutableList<Int>>()
        var empty = 0
        for (cell in group) {
            val value = board.value(cell)
            if (value == EMPTY) empty++ else counts.getOrPut(value) { mutableListOf() }.add(cell)
        }
        val triples = counts.filter { it.value.size >= 3 }
        if (triples.isNotEmpty()) {
            val cells = triples.values.flatten()
            return listOf(Conflict(id, type, grid.cellsOf(cells), "A pseudoku house repeats a digit more than once."))
        }
        val doubles = counts.filter { it.value.size == 2 }
        if (doubles.size > 1) {
            val cells = doubles.values.flatten()
            return listOf(Conflict(id, type, grid.cellsOf(cells), "A pseudoku house has more than one repeated digit."))
        }
        if (empty == 0 && doubles.isEmpty()) {
            return listOf(Conflict(id, type, grid.cellsOf(group), "A full pseudoku house must repeat exactly one digit."))
        }
        return emptyList()
    }

    private fun eliminateHouse(state: SolveState, group: List<Int>) {
        val counts = HashMap<Int, Int>()
        val empty = ArrayList<Int>()
        for (cell in group) {
            val value = state.value(cell)
            if (value == EMPTY) empty += cell else counts[value] = (counts[value] ?: 0) + 1
        }
        val doubled = counts.entries.firstOrNull { it.value >= 2 }?.key
        if (doubled != null) {
            for (cell in empty) state.remove(cell, doubled)
            for ((digit, count) in counts) {
                if (digit == doubled || count == 0) continue
                for (cell in empty) state.remove(cell, digit)
            }
            return
        }
        if (empty.size == 1) {
            val last = empty.first()
            for (digit in state.digitsAt(last)) {
                if (digit !in counts) state.remove(last, digit)
            }
        }
    }
}

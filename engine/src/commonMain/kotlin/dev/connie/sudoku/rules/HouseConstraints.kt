package dev.connie.sudoku.rules

import dev.connie.sudoku.grid.BoardView
import dev.connie.sudoku.grid.Grid
import dev.connie.sudoku.grid.SolveState

class RowsConstraint(override val id: String, private val grid: Grid) : Constraint {
    override val type: String = "rows"

    override fun validate(board: BoardView): List<Conflict> = buildList {
        for (row in 0 until grid.rows) {
            addAll(distinctConflicts(grid.row(row), board, id, type, "Row ${row + 1}"))
        }
    }

    override fun eliminate(state: SolveState) {
        for (row in 0 until grid.rows) {
            val cells = grid.row(row)
            distinctEliminate(cells, state, permutationSized(grid, cells))
        }
    }

    override fun sees(index: Int): List<Int> = peersOf(index, listOf(grid.row(grid.cellOf(index).row)))
}

class ColumnsConstraint(override val id: String, private val grid: Grid) : Constraint {
    override val type: String = "columns"

    override fun validate(board: BoardView): List<Conflict> = buildList {
        for (col in 0 until grid.cols) {
            addAll(distinctConflicts(grid.column(col), board, id, type, "Column ${col + 1}"))
        }
    }

    override fun eliminate(state: SolveState) {
        for (col in 0 until grid.cols) {
            val cells = grid.column(col)
            distinctEliminate(cells, state, permutationSized(grid, cells))
        }
    }

    override fun sees(index: Int): List<Int> = peersOf(index, listOf(grid.column(grid.cellOf(index).col)))
}

class BoxesConstraint(override val id: String, private val grid: Grid) : Constraint {
    override val type: String = "boxes"

    private val boxes: List<List<Int>> = requireNotNull(grid.boxes) {
        "The boxes rule needs a regular box size. Set boxRows and boxCols."
    }

    override fun validate(board: BoardView): List<Conflict> = buildList {
        boxes.forEachIndexed { index, cells ->
            addAll(distinctConflicts(cells, board, id, type, "Box ${index + 1}"))
        }
    }

    override fun eliminate(state: SolveState) {
        for (cells in boxes) distinctEliminate(cells, state, permutationSized(grid, cells))
    }

    override fun sees(index: Int): List<Int> = peersOf(index, boxes)
}

class RegionsConstraint(override val id: String, private val grid: Grid) : Constraint {
    override val type: String = "regions"

    init {
        require(grid.regions.isNotEmpty()) { "The regions rule needs a region partition." }
    }

    override fun validate(board: BoardView): List<Conflict> = buildList {
        grid.regions.forEachIndexed { index, cells ->
            addAll(distinctConflicts(cells, board, id, type, "Region ${index + 1}"))
        }
    }

    override fun eliminate(state: SolveState) {
        for (cells in grid.regions) distinctEliminate(cells, state, permutationSized(grid, cells))
    }

    override fun sees(index: Int): List<Int> = peersOf(index, grid.regions)
}

class ExtraRegionConstraint(
    override val id: String,
    private val grid: Grid,
    regions: List<List<String>>,
) : Constraint {
    override val type: String = "extra-region"
    private val groups: List<List<Int>> = regions.map { it.map(grid::indexOf).distinct() }

    override fun validate(board: BoardView): List<Conflict> = buildList {
        groups.forEachIndexed { index, cells ->
            addAll(distinctConflicts(cells, board, id, type, "Extra region ${index + 1}"))
        }
    }

    override fun eliminate(state: SolveState) {
        for (cells in groups) distinctEliminate(cells, state, permutationSized(grid, cells))
    }

    override fun sees(index: Int): List<Int> = peersOf(index, groups)
}

class DiagonalConstraint(
    override val id: String,
    private val grid: Grid,
    which: String,
) : Constraint {
    override val type: String = "diagonal"

    private val lines: List<Pair<String, List<Int>>> = buildList {
        require(grid.rows == grid.cols) { "Diagonals need a square grid." }
        val n = grid.rows
        if (which == "main" || which == "both") {
            add("main diagonal" to List(n) { grid.index(it, it) })
        }
        if (which == "anti" || which == "both") {
            add("anti diagonal" to List(n) { grid.index(it, n - 1 - it) })
        }
        require(isNotEmpty()) { "diagonal.which must be main, anti, or both." }
    }

    override fun validate(board: BoardView): List<Conflict> = buildList {
        for ((label, cells) in lines) addAll(distinctConflicts(cells, board, id, type, "The $label"))
    }

    override fun eliminate(state: SolveState) {
        for ((_, cells) in lines) distinctEliminate(cells, state, permutationSized(grid, cells))
    }

    override fun sees(index: Int): List<Int> = peersOf(index, lines.map { it.second })
}

class DisjointGroupsConstraint(override val id: String, private val grid: Grid) : Constraint {
    override val type: String = "disjoint-groups"

    private val groups: List<List<Int>>

    init {
        val br = requireNotNull(grid.boxRows) { "Disjoint groups need a regular box size." }
        val bc = requireNotNull(grid.boxCols) { "Disjoint groups need a regular box size." }
        groups = buildList {
            for (offsetRow in 0 until br) {
                for (offsetCol in 0 until bc) {
                    add(buildList {
                        var row = offsetRow
                        while (row < grid.rows) {
                            var col = offsetCol
                            while (col < grid.cols) {
                                add(grid.index(row, col))
                                col += bc
                            }
                            row += br
                        }
                    })
                }
            }
        }
    }

    override fun validate(board: BoardView): List<Conflict> = buildList {
        groups.forEachIndexed { index, cells ->
            addAll(distinctConflicts(cells, board, id, type, "Disjoint group ${index + 1}"))
        }
    }

    override fun eliminate(state: SolveState) {
        for (cells in groups) distinctEliminate(cells, state, permutationSized(grid, cells))
    }

    override fun sees(index: Int): List<Int> = peersOf(index, groups)
}

class CloneConstraint(
    override val id: String,
    private val grid: Grid,
    pairs: List<Pair<List<String>, List<String>>>,
) : Constraint {
    override val type: String = "clone"

    private val links: List<List<Pair<Int, Int>>> = pairs.map { (left, right) ->
        val a = left.map(grid::indexOf)
        val b = right.map(grid::indexOf)
        require(a.size == b.size) { "Clone regions must be the same size." }
        a.zip(b)
    }

    override fun validate(board: BoardView): List<Conflict> = buildList {
        for (link in links) {
            for ((left, right) in link) {
                val lv = board.value(left)
                val rv = board.value(right)
                if (lv != dev.connie.sudoku.model.EMPTY && rv != dev.connie.sudoku.model.EMPTY && lv != rv) {
                    add(
                        Conflict(
                            id,
                            type,
                            setOf(grid.cellOf(left), grid.cellOf(right)),
                            "Clone cells must match.",
                        ),
                    )
                }
            }
        }
    }

    override fun eliminate(state: SolveState) {
        for (link in links) {
            for ((left, right) in link) {
                val shared = state.candidates[left] and state.candidates[right]
                if (shared != state.candidates[left]) {
                    for (digit in state.digitsAt(left)) {
                        if (shared and grid.codec.bit(digit) == 0L) state.remove(left, digit)
                    }
                }
                if (shared != state.candidates[right]) {
                    for (digit in state.digitsAt(right)) {
                        if (shared and grid.codec.bit(digit) == 0L) state.remove(right, digit)
                    }
                }
            }
        }
    }
}

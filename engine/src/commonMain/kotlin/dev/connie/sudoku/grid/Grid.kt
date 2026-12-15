package dev.connie.sudoku.grid

import dev.connie.sudoku.model.CellRef
import dev.connie.sudoku.model.DigitCodec
import dev.connie.sudoku.model.EMPTY
import dev.connie.sudoku.model.Puzzle

/**
 * Parsed geometry for a [Puzzle]: cell indexes, the region partition used to draw
 * borders, and regular boxes when the grid has them.
 */
class Grid(val puzzle: Puzzle) {
    val rows: Int = puzzle.rows
    val cols: Int = puzzle.cols
    val digits: List<Int> = puzzle.digits
    val codec = DigitCodec(digits)
    val cellCount: Int = rows * cols
    val rowCells: List<List<Int>> = List(rows) { r -> List(cols) { c -> index(r, c) } }
    val columnCells: List<List<Int>> = List(cols) { c -> List(rows) { r -> index(r, c) } }
    val knightPeers: List<List<Int>> = List(cellCount) { cell -> peers(cell, KNIGHT) }
    val kingPeers: List<List<Int>> = List(cellCount) { cell -> peers(cell, KING) }
    val bishopPeers: List<List<Int>> = List(cellCount) { cell -> bishopRays(cell) }
    /** Every diagonal of length at least 2, in both diagonal directions. */
    val bishopLines: List<List<Int>> = computeBishopLines()

    val boxRows: Int?
    val boxCols: Int?
    /** Regular boxes, each a list of cell indexes. Null when the grid is not boxed. */
    val boxes: List<List<Int>>?
    /** Region partition used for borders and region-sum lines. Empty when the puzzle has none. */
    val regions: List<List<Int>>
    /** Region index per cell, or -1 when the cell is in no region. */
    val regionOf: IntArray
    val orthogonalEdges: List<Pair<Int, Int>>

    init {
        val explicit = puzzle.regions?.map { addresses ->
            addresses.map { indexOf(it) }.distinct()
        }
        if (explicit != null) {
            val seen = HashSet<Int>()
            for (region in explicit) {
                for (cell in region) {
                    require(seen.add(cell)) {
                        "Cell ${cellOf(cell).toAddress()} is in more than one region."
                    }
                }
            }
        }

        val requestedRows = puzzle.boxRows
        val requestedCols = puzzle.boxCols
        val inferred = if (requestedRows == null && requestedCols == null && explicit == null && rows == cols) {
            classicBox(rows)
        } else {
            null
        }
        val br = requestedRows ?: inferred?.first
        val bc = requestedCols ?: inferred?.second
        if (br != null || bc != null) {
            require(br != null && bc != null && br > 0 && bc > 0) {
                "boxRows and boxCols must be set together."
            }
            require(rows % br == 0 && cols % bc == 0) {
                "Box ${br}×$bc does not tile a ${rows}×$cols grid."
            }
        }
        boxRows = br
        boxCols = bc
        boxes = if (br != null && bc != null) generateBoxes(br, bc) else null
        regions = explicit ?: boxes ?: emptyList()
        regionOf = IntArray(cellCount) { -1 }
        regions.forEachIndexed { regionIndex, cells ->
            for (cell in cells) regionOf[cell] = regionIndex
        }
        orthogonalEdges = buildOrthogonalEdges()
    }

    fun index(row: Int, col: Int): Int = row * cols + col

    fun index(cell: CellRef): Int {
        require(inGrid(cell)) { "Cell $cell is outside the ${rows}×$cols grid." }
        return index(cell.row, cell.col)
    }

    fun indexOf(address: String): Int = index(CellRef.parse(address))

    fun cellOf(index: Int): CellRef = CellRef(index / cols, index % cols)

    fun inGrid(cell: CellRef): Boolean = cell.row in 0 until rows && cell.col in 0 until cols

    fun inGrid(row: Int, col: Int): Boolean = row in 0 until rows && col in 0 until cols

    fun row(row: Int): List<Int> = rowCells[row]

    fun column(col: Int): List<Int> = columnCells[col]

    fun orthogonal(index: Int): List<Int> {
        val cell = cellOf(index)
        return NEIGHBORS.mapNotNull { (dr, dc) ->
            val r = cell.row + dr
            val c = cell.col + dc
            if (inGrid(r, c)) index(r, c) else null
        }
    }

    fun king(index: Int): List<Int> = kingPeers[index]

    fun knight(index: Int): List<Int> = knightPeers[index]

    /** Every other cell on a diagonal through [index], of any length. */
    fun bishop(index: Int): List<Int> = bishopPeers[index]

    private fun bishopRays(cell: Int): List<Int> {
        val at = cellOf(cell)
        val out = ArrayList<Int>()
        for ((dr, dc) in DIAGONAL) {
            var row = at.row + dr
            var col = at.col + dc
            while (inGrid(row, col)) {
                out += index(row, col)
                row += dr
                col += dc
            }
        }
        return out
    }

    private fun computeBishopLines(): List<List<Int>> {
        val lines = ArrayList<List<Int>>()
        fun walk(startRow: Int, startCol: Int, dr: Int, dc: Int) {
            val line = ArrayList<Int>()
            var row = startRow
            var col = startCol
            while (inGrid(row, col)) {
                line += index(row, col)
                row += dr
                col += dc
            }
            if (line.size >= 2) lines += line
        }
        for (col in 0 until cols) walk(0, col, 1, 1)
        for (row in 1 until rows) walk(row, 0, 1, 1)
        for (col in 0 until cols) walk(0, col, 1, -1)
        for (row in 1 until rows) walk(row, cols - 1, 1, -1)
        return lines
    }

    private fun peers(cell: Int, steps: List<Pair<Int, Int>>): List<Int> {
        val at = cellOf(cell)
        return steps.mapNotNull { (dr, dc) ->
            val r = at.row + dr
            val c = at.col + dc
            if (inGrid(r, c)) index(r, c) else null
        }
    }

    /** Cells of one row or column, ordered from the outside clue inward. */
    fun lineFrom(side: String, index: Int): List<Int> = when (side.lowercase()) {
        "top" -> column(index)
        "bottom" -> column(index).asReversed()
        "left" -> row(index)
        "right" -> row(index).asReversed()
        else -> throw IllegalArgumentException("Unknown side '$side'.")
    }

    /**
     * Key that splits a line into region-sum segments. Cells that belong to no
     * region each form their own segment.
     */
    fun regionKey(index: Int): Int = if (regionOf[index] >= 0) regionOf[index] else -(index + 1)

    private fun generateBoxes(br: Int, bc: Int): List<List<Int>> {
        val across = cols / bc
        val down = rows / br
        return List(across * down) { box ->
            val boxRow = box / across
            val boxCol = box % across
            buildList {
                for (r in 0 until br) {
                    for (c in 0 until bc) {
                        add(index(boxRow * br + r, boxCol * bc + c))
                    }
                }
            }
        }
    }

    private fun buildOrthogonalEdges(): List<Pair<Int, Int>> {
        val edges = ArrayList<Pair<Int, Int>>(rows * cols * 2)
        for (r in 0 until rows) {
            for (c in 0 until cols) {
                val here = index(r, c)
                if (c + 1 < cols) edges += here to index(r, c + 1)
                if (r + 1 < rows) edges += here to index(r + 1, c)
            }
        }
        return edges
    }

    companion object {
        private val NEIGHBORS = listOf(0 to 1, 0 to -1, 1 to 0, -1 to 0)
        private val KING = listOf(
            -1 to -1, -1 to 0, -1 to 1,
            0 to -1, 0 to 1,
            1 to -1, 1 to 0, 1 to 1,
        )
        private val DIAGONAL = listOf(-1 to -1, -1 to 1, 1 to -1, 1 to 1)
        private val KNIGHT = listOf(
            1 to 2, 1 to -2, -1 to 2, -1 to -2,
            2 to 1, 2 to -1, -2 to 1, -2 to -1,
        )

        fun classicBox(size: Int): Pair<Int, Int>? = when (size) {
            6 -> 2 to 3
            8 -> 2 to 4
            else -> {
                val root = kotlin.math.sqrt(size.toDouble()).toInt()
                if (root * root == size) root to root else null
            }
        }
    }
}

/** Read-only view of filled digits. [EMPTY] is an unfilled cell. */
interface BoardView {
    val grid: Grid
    fun value(index: Int): Int
}

class ValueBoard(
    override val grid: Grid,
    private val values: IntArray,
) : BoardView {
    init {
        require(values.size == grid.cellCount) {
            "Expected ${grid.cellCount} cells, got ${values.size}."
        }
    }

    override fun value(index: Int): Int = values[index]
}

data class Elimination(val index: Int, val digit: Int, val constraintId: String)

/**
 * Candidates plus the current digits. Constraint eliminators mutate [candidates]
 * and, when [record] is set, append to [eliminations].
 */
class SolveState(
    override val grid: Grid,
    val values: IntArray,
    val candidates: LongArray,
    val record: Boolean = false,
) : BoardView {
    val eliminations: MutableList<Elimination> = mutableListOf()
    var constraintId: String = ""
    var changed: Boolean = false

    override fun value(index: Int): Int = values[index]

    fun allows(index: Int, digit: Int): Boolean =
        candidates[index] and grid.codec.bit(digit) != 0L

    fun digitsAt(index: Int): List<Int> = grid.codec.digitsIn(candidates[index])

    fun remove(index: Int, digit: Int): Boolean {
        if (!grid.codec.supports(digit)) return false
        val bit = grid.codec.bit(digit)
        if (candidates[index] and bit == 0L) return false
        candidates[index] = candidates[index] and bit.inv()
        changed = true
        if (record) eliminations += Elimination(index, digit, constraintId)
        return true
    }

    /** Keep [digit] only when it is still a candidate; otherwise the mask becomes empty. */
    fun keepOnly(index: Int, digit: Int) {
        val next = candidates[index] and grid.codec.bit(digit)
        if (next != candidates[index]) {
            candidates[index] = next
            changed = true
            if (record) {
                for (other in grid.digits) {
                    if (other != digit) eliminations += Elimination(index, other, constraintId)
                }
            }
        }
    }

    fun wipe(index: Int) {
        if (candidates[index] != 0L) {
            candidates[index] = 0L
            changed = true
        }
    }

    fun contradiction(): Boolean {
        for (i in values.indices) {
            if (candidates[i] == 0L) return true
            val placed = values[i]
            if (placed != EMPTY && candidates[i] and grid.codec.bit(placed) == 0L) return true
        }
        return false
    }

    fun copy(): SolveState = SolveState(
        grid = grid,
        values = values.copyOf(),
        candidates = candidates.copyOf(),
        record = false,
    )

    companion object {
        fun initial(grid: Grid, values: IntArray, record: Boolean = false): SolveState {
            require(values.size == grid.cellCount)
            val masks = LongArray(grid.cellCount) { index ->
                val placed = values[index]
                if (placed == EMPTY) grid.codec.allMask else grid.codec.bit(placed)
            }
            return SolveState(grid, values.copyOf(), masks, record)
        }
    }
}

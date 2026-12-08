package dev.connie.sudoku.rules

import dev.connie.sudoku.grid.BoardView
import dev.connie.sudoku.grid.Grid
import dev.connie.sudoku.grid.SolveState
import dev.connie.sudoku.model.DigitEdge
import dev.connie.sudoku.model.EMPTY
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

class KropkiConstraint(
    override val id: String,
    private val grid: Grid,
    white: List<DigitEdge>,
    black: List<DigitEdge>,
    private val negativeWhite: Boolean,
    private val negativeBlack: Boolean,
) : Constraint {
    override val type: String = "kropki"

    private data class Dot(val a: Int, val b: Int, val amount: Int)

    private val whiteDots: List<Dot> = white.map { edge(it, defaultAmount = 1) }
    private val blackDots: List<Dot> = black.map { edge(it, defaultAmount = 2) }
    private val whiteMarked: Set<Pair<Int, Int>> = whiteDots.map { key(it.a, it.b) }.toSet()
    private val blackMarked: Set<Pair<Int, Int>> = blackDots.map { key(it.a, it.b) }.toSet()

    override fun validate(board: BoardView): List<Conflict> = buildList {
        for (dot in whiteDots) {
            val a = board.value(dot.a)
            val b = board.value(dot.b)
            if (a != EMPTY && b != EMPTY && abs(a - b) != dot.amount) {
                add(pair(dot.a, dot.b, "White dot wants a difference of ${dot.amount}."))
            }
        }
        for (dot in blackDots) {
            val a = board.value(dot.a)
            val b = board.value(dot.b)
            if (a != EMPTY && b != EMPTY && !ratio(a, b, dot.amount)) {
                add(pair(dot.a, dot.b, "Black dot wants a ratio of ${dot.amount}."))
            }
        }
        if (!negativeWhite && !negativeBlack) return@buildList
        for ((a, b) in grid.orthogonalEdges) {
            val av = board.value(a)
            val bv = board.value(b)
            if (av == EMPTY || bv == EMPTY) continue
            val mark = key(a, b)
            if (negativeWhite && mark !in whiteMarked && abs(av - bv) == 1) {
                add(pair(a, b, "Unmarked edge cannot be consecutive."))
            }
            if (negativeBlack && mark !in blackMarked && ratio(av, bv, 2)) {
                add(pair(a, b, "Unmarked edge cannot be a 1:2 ratio."))
            }
        }
    }

    override fun eliminate(state: SolveState) {
        repeat(grid.digits.size) {
            var moved = false
            for (dot in whiteDots) moved = filter(state, dot.a, dot.b) { a, b -> abs(a - b) == dot.amount } || moved
            for (dot in blackDots) moved = filter(state, dot.a, dot.b) { a, b -> ratio(a, b, dot.amount) } || moved
            if (negativeWhite || negativeBlack) {
                for ((a, b) in grid.orthogonalEdges) {
                    val mark = key(a, b)
                    if (negativeWhite && mark !in whiteMarked) {
                        moved = filter(state, a, b) { x, y -> abs(x - y) != 1 } || moved
                    }
                    if (negativeBlack && mark !in blackMarked) {
                        moved = filter(state, a, b) { x, y -> !ratio(x, y, 2) } || moved
                    }
                }
            }
            if (!moved) return
        }
    }

    private fun edge(spec: DigitEdge, defaultAmount: Int): Dot {
        require(spec.cells.size == 2) { "A kropki dot joins exactly two cells." }
        return Dot(grid.indexOf(spec.cells[0]), grid.indexOf(spec.cells[1]), spec.value ?: defaultAmount)
    }

    private fun pair(a: Int, b: Int, message: String) = Conflict(
        id,
        type,
        setOf(grid.cellOf(a), grid.cellOf(b)),
        message,
    )
}

class XvConstraint(
    override val id: String,
    private val grid: Grid,
    x: List<List<String>>,
    v: List<List<String>>,
    private val xSum: Int,
    private val vSum: Int,
    private val negative: Boolean,
    forbiddenSums: List<Int> = emptyList(),
) : Constraint {
    override val type: String = "xv"

    private val xEdges: List<Pair<Int, Int>> = x.map { pair(it) }
    private val vEdges: List<Pair<Int, Int>> = v.map { pair(it) }
    private val marked: Set<Pair<Int, Int>> = (xEdges + vEdges).map { key(it.first, it.second) }.toSet()
    private val forbidden: Set<Int> = buildSet {
        if (negative) {
            add(xSum)
            add(vSum)
        }
        addAll(forbiddenSums)
    }

    override fun validate(board: BoardView): List<Conflict> = buildList {
        for ((a, b) in xEdges) checkSum(board, a, b, xSum, "X")?.let { add(it) }
        for ((a, b) in vEdges) checkSum(board, a, b, vSum, "V")?.let { add(it) }
        if (forbidden.isEmpty()) return@buildList
        for ((a, b) in grid.orthogonalEdges) {
            if (key(a, b) in marked) continue
            val av = board.value(a)
            val bv = board.value(b)
            if (av == EMPTY || bv == EMPTY) continue
            if (av + bv in forbidden) {
                add(Conflict(id, type, setOf(grid.cellOf(a), grid.cellOf(b)), "Unmarked edge sums to a forbidden total."))
            }
        }
    }

    override fun eliminate(state: SolveState) {
        repeat(grid.digits.size) {
            var moved = false
            for ((a, b) in xEdges) moved = filter(state, a, b) { x, y -> x + y == xSum } || moved
            for ((a, b) in vEdges) moved = filter(state, a, b) { x, y -> x + y == vSum } || moved
            if (forbidden.isNotEmpty()) {
                for ((a, b) in grid.orthogonalEdges) {
                    if (key(a, b) in marked) continue
                    moved = filter(state, a, b) { x, y -> (x + y) !in forbidden } || moved
                }
            }
            if (!moved) return
        }
    }

    private fun pair(cells: List<String>): Pair<Int, Int> {
        require(cells.size == 2) { "An XV mark joins exactly two cells." }
        return grid.indexOf(cells[0]) to grid.indexOf(cells[1])
    }

    private fun checkSum(board: BoardView, a: Int, b: Int, target: Int, label: String): Conflict? {
        val av = board.value(a)
        val bv = board.value(b)
        if (av == EMPTY || bv == EMPTY || av + bv == target) return null
        return Conflict(id, type, setOf(grid.cellOf(a), grid.cellOf(b)), "$label wants a sum of $target.")
    }
}

class ConsecutiveConstraint(
    override val id: String,
    private val grid: Grid,
    edges: List<List<String>>,
    private val negative: Boolean,
) : Constraint {
    override val type: String = "consecutive"
    private val marked: List<Pair<Int, Int>> = edges.map { cells ->
        require(cells.size == 2) { "A consecutive mark joins exactly two cells." }
        grid.indexOf(cells[0]) to grid.indexOf(cells[1])
    }
    private val markedKeys: Set<Pair<Int, Int>> = marked.map { key(it.first, it.second) }.toSet()

    override fun validate(board: BoardView): List<Conflict> = buildList {
        for ((a, b) in marked) {
            val av = board.value(a)
            val bv = board.value(b)
            if (av != EMPTY && bv != EMPTY && abs(av - bv) != 1) {
                add(Conflict(id, type, setOf(grid.cellOf(a), grid.cellOf(b)), "Consecutive edge differs by ${abs(av - bv)}."))
            }
        }
        if (!negative) return@buildList
        for ((a, b) in grid.orthogonalEdges) {
            if (key(a, b) in markedKeys) continue
            val av = board.value(a)
            val bv = board.value(b)
            if (av != EMPTY && bv != EMPTY && abs(av - bv) == 1) {
                add(Conflict(id, type, setOf(grid.cellOf(a), grid.cellOf(b)), "Unmarked edge cannot be consecutive."))
            }
        }
    }

    override fun eliminate(state: SolveState) {
        repeat(grid.digits.size) {
            var moved = false
            for ((a, b) in marked) moved = filter(state, a, b) { x, y -> abs(x - y) == 1 } || moved
            if (negative) {
                for ((a, b) in grid.orthogonalEdges) {
                    if (key(a, b) in markedKeys) continue
                    moved = filter(state, a, b) { x, y -> abs(x - y) != 1 } || moved
                }
            }
            if (!moved) return
        }
    }
}

class InequalityConstraint(
    override val id: String,
    private val grid: Grid,
    less: List<List<String>>,
) : Constraint {
    override val type: String = "inequality"
    private val pairs: List<Pair<Int, Int>> = less.map { cells ->
        require(cells.size == 2) { "An inequality joins exactly two cells." }
        grid.indexOf(cells[0]) to grid.indexOf(cells[1])
    }

    override fun validate(board: BoardView): List<Conflict> = buildList {
        for ((smaller, larger) in pairs) {
            val a = board.value(smaller)
            val b = board.value(larger)
            if (a != EMPTY && b != EMPTY && a >= b) {
                add(
                    Conflict(
                        id,
                        type,
                        setOf(grid.cellOf(smaller), grid.cellOf(larger)),
                        "Inequality is not satisfied.",
                    ),
                )
            }
        }
    }

    override fun eliminate(state: SolveState) {
        repeat(grid.digits.size) {
            var moved = false
            for ((smaller, larger) in pairs) {
                moved = filter(state, smaller, larger) { low, high -> low < high } || moved
            }
            if (!moved) return
        }
    }
}

class AntiKnightConstraint(override val id: String, private val grid: Grid) : Constraint {
    override val type: String = "anti-knight"

    override fun validate(board: BoardView): List<Conflict> =
        attackConflicts(board, id, type, "A knight move repeats a digit.") { grid.knight(it) }

    override fun eliminate(state: SolveState) {
        attackEliminate(state) { grid.knight(it) }
    }

    override fun sees(index: Int): List<Int> = grid.knight(index)
}

class AntiKingConstraint(
    override val id: String,
    private val grid: Grid,
    digits: Collection<Int> = emptyList(),
) : Constraint {
    override val type: String = "anti-king"
    private val restricted: Set<Int> = digits.toSet()
    private val everyDigit = restricted.isEmpty()

    override fun validate(board: BoardView): List<Conflict> =
        attackConflicts(board, id, type, "A king move repeats a digit.") { cell ->
            val digit = board.value(cell)
            if (!everyDigit && (digit == EMPTY || digit !in restricted)) emptyList() else grid.king(cell)
        }

    override fun eliminate(state: SolveState) {
        attackEliminate(state) { cell ->
            val digit = state.value(cell)
            if (!everyDigit && (digit == EMPTY || digit !in restricted)) emptyList() else grid.king(cell)
        }
    }

    override fun sees(index: Int): List<Int> = if (everyDigit) grid.king(index) else emptyList()

    override fun sees(index: Int, digit: Int): List<Int> =
        if (everyDigit || digit in restricted) grid.king(index) else emptyList()

    override fun letterPeers(index: Int): List<Int> = grid.king(index)
}

class AdjacentSumConstraint(
    override val id: String,
    private val grid: Grid,
    sums: Collection<Int>,
) : Constraint {
    override val type: String = "adjacent-sum"
    private val forbidden: Set<Int> = sums.toSet()

    override fun validate(board: BoardView): List<Conflict> = buildList {
        for ((a, b) in grid.orthogonalEdges) {
            val left = board.value(a)
            val right = board.value(b)
            if (left == EMPTY || right == EMPTY || (left + right) !in forbidden) continue
            add(
                Conflict(
                    id,
                    type,
                    setOf(grid.cellOf(a), grid.cellOf(b)),
                    "Adjacent cells sum to ${left + right}.",
                ),
            )
        }
    }

    override fun eliminate(state: SolveState) {
        if (forbidden.isEmpty()) return
        repeat(grid.digits.size) {
            var moved = false
            for ((a, b) in grid.orthogonalEdges) {
                moved = filter(state, a, b) { left, right -> (left + right) !in forbidden } || moved
            }
            if (!moved) return
        }
    }
}

/**
 * Shared by anti-bishop and anti-queen. [digits] empty means every digit; otherwise
 * only those digits are forbidden from repeating on a diagonal.
 */
class DiagonalAttackConstraint(
    override val id: String,
    override val type: String,
    private val grid: Grid,
    digits: Collection<Int>,
    private val move: String,
) : Constraint {
    private val restricted: Set<Int> = digits.toSet()
    private val everyDigit = restricted.isEmpty()

    override fun validate(board: BoardView): List<Conflict> = buildList {
        for (line in grid.bishopLines) {
            if (everyDigit) {
                addAll(distinctConflicts(line, board, id, type, "A $move"))
            } else {
                addAll(restrictedConflicts(line, board))
            }
        }
    }

    override fun eliminate(state: SolveState) {
        if (everyDigit) {
            for (line in grid.bishopLines) {
                distinctEliminate(line, state, permutationSized(grid, line))
            }
        } else {
            attackEliminate(state) { cell ->
                val digit = state.value(cell)
                if (digit == EMPTY || digit !in restricted) emptyList() else grid.bishop(cell)
            }
        }
    }

    override fun sees(index: Int): List<Int> = if (everyDigit) grid.bishop(index) else emptyList()

    override fun sees(index: Int, digit: Int): List<Int> =
        if (everyDigit || digit in restricted) grid.bishop(index) else emptyList()

    override fun letterPeers(index: Int): List<Int> = grid.bishop(index)

    private fun restrictedConflicts(line: List<Int>, board: BoardView): List<Conflict> {
        val where = LinkedHashMap<Int, MutableList<Int>>()
        for (cell in line) {
            val digit = board.value(cell)
            if (digit == EMPTY || digit !in restricted) continue
            where.getOrPut(digit) { mutableListOf() }.add(cell)
        }
        return where.mapNotNull { (digit, cells) ->
            if (cells.size < 2) return@mapNotNull null
            Conflict(id, type, cells.map { grid.cellOf(it) }.toSet(), "A $move repeats $digit.")
        }
    }
}

internal fun key(a: Int, b: Int): Pair<Int, Int> = if (a < b) a to b else b to a

private fun ratio(a: Int, b: Int, factor: Int): Boolean {
    if (a <= 0 || b <= 0 || factor <= 1) return false
    val high = max(a, b)
    val low = min(a, b)
    return high == low * factor
}

internal fun filter(state: SolveState, a: Int, b: Int, ok: (Int, Int) -> Boolean): Boolean {
    var moved = false
    for (digit in state.digitsAt(a)) {
        val partner = options(state, b).any { ok(digit, it) }
        if (!partner) moved = state.remove(a, digit) || moved
    }
    for (digit in state.digitsAt(b)) {
        val partner = options(state, a).any { ok(it, digit) }
        if (!partner) moved = state.remove(b, digit) || moved
    }
    return moved
}

private fun attackConflicts(
    board: BoardView,
    id: String,
    type: String,
    message: String,
    attacks: (Int) -> List<Int>,
): List<Conflict> = buildList {
    val grid = board.grid
    for (cell in 0 until grid.cellCount) {
        val digit = board.value(cell)
        if (digit == EMPTY) continue
        for (other in attacks(cell)) {
            if (other <= cell) continue
            if (board.value(other) == digit) {
                add(Conflict(id, type, setOf(grid.cellOf(cell), grid.cellOf(other)), message))
            }
        }
    }
}

private fun attackEliminate(state: SolveState, attacks: (Int) -> List<Int>) {
    for (cell in 0 until state.grid.cellCount) {
        val digit = state.value(cell)
        if (digit == EMPTY) continue
        for (other in attacks(cell)) state.remove(other, digit)
    }
}

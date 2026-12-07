package dev.connie.sudoku.generator

import kotlin.math.abs
import kotlin.math.max

/**
 * How a generated puzzle is reflected. [MirrorH] is left-right, [MirrorV] is
 * top-bottom, and [Rot90] is the four-way turn.
 */
internal enum class Symmetry {
    Rot180,
    MirrorH,
    MirrorV,
    Rot90,
    ;

    fun apply(cell: Int): Int {
        val row = Board.row(cell)
        val col = Board.col(cell)
        val (nextRow, nextCol) = when (this) {
            Rot180 -> Board.SIZE - 1 - row to Board.SIZE - 1 - col
            MirrorH -> row to Board.SIZE - 1 - col
            MirrorV -> Board.SIZE - 1 - row to col
            Rot90 -> col to Board.SIZE - 1 - row
        }
        return nextRow * Board.SIZE + nextCol
    }

    /** Every cell this symmetry sends [cell] to, including itself. */
    fun orbit(cell: Int): Set<Int> {
        val cells = LinkedHashSet<Int>()
        var current = cell
        repeat(4) {
            if (!cells.add(current)) return cells
            current = apply(current)
        }
        return cells
    }
}

internal fun countTurns(path: List<Int>): Int {
    val steps = stepsOf(path)
    return steps.zipWithNext().count { (first, second) -> first != second }
}

internal fun reverses(path: List<Int>): Boolean {
    val steps = stepsOf(path)
    return steps.zipWithNext().any { (first, second) -> first.first == -second.first && first.second == -second.second }
}

/** 100 for a straight run, less for one bend, and a low score for a zig-zag. */
internal fun lineSmoothness(path: List<Int>): Int {
    if (path.size < 2 || reverses(path)) return 0
    return when (countTurns(path)) {
        0 -> 100
        1 -> if (bendSitsOnABoxEdge(path)) 80 else 65
        else -> 15
    }
}

internal fun cageSmoothness(cells: List<Int>): Int {
    if (cells.isEmpty()) return 0
    val rows = cells.map { Board.row(it) }
    val cols = cells.map { Board.col(it) }
    val straight = rows.distinct().size == 1 || cols.distinct().size == 1
    val square = cells.size == 4 &&
        rows.max() - rows.min() == 1 &&
        cols.max() - cols.min() == 1 &&
        rows.distinct().size == 2 &&
        cols.distinct().size == 2
    return when {
        square -> 100
        straight -> 90
        cells.size <= 3 -> 75
        else -> 55
    }
}

internal fun shapeSmoothness(clue: Clue): Int = when (clue) {
    is Clue.Thermo -> lineSmoothness(clue.path)
    is Clue.Arrow -> lineSmoothness(listOf(clue.bulb) + clue.shaft)
    is Clue.Cage -> cageSmoothness(clue.cells)
    is Clue.Dot, is Clue.Xv -> 100
}

/** Share of clues whose reflection is also in the set. A shape on the axis counts. */
internal fun symmetryPercent(clues: List<Clue>, symmetry: Symmetry): Int {
    if (clues.isEmpty()) return 0
    val sets = clues.map { it.cells.toSet() }
    val hit = sets.count { cells -> cells.map { symmetry.apply(it) }.toSet() in sets }
    return hit * 100 / sets.size
}

/** How many boxes the clues reach, with a penalty when two clues sit in one box. */
internal fun spreadPercent(clues: List<Clue>): Int {
    if (clues.isEmpty()) return 0
    val boxes = clues.flatMap { it.cells }.map { Board.box(it) }.toSet()
    var score = boxes.size * 100 / 9
    var clusters = 0
    for (left in clues.indices) {
        for (right in left + 1 until clues.size) {
            val leftBoxes = clues[left].cells.map { Board.box(it) }.toSet()
            val rightBoxes = clues[right].cells.map { Board.box(it) }.toSet()
            if (leftBoxes.size == 1 && leftBoxes == rightBoxes) clusters++
        }
    }
    score -= clusters * 20
    return score.coerceIn(0, 100)
}

/**
 * Lines do not share cells or cross in one 2×2, cages do not share cells, and
 * two edge marks do not sit on the same border.
 */
internal fun layoutIsClean(clues: List<Clue>): Boolean {
    val lines = clues.filter { it is Clue.Thermo || it is Clue.Arrow }
    val cages = clues.filterIsInstance<Clue.Cage>()
    val edges = clues.filter { it is Clue.Dot || it is Clue.Xv }
    return !cellsOverlap(lines) && !hasLineCrossing(lines) && !cellsOverlap(cages) && !edgesOverlap(edges)
}

/**
 * Higher is better. Symmetry and a clean grid weigh the most, then how smooth
 * each shape is, then how widely the clues are spread.
 */
internal fun aestheticScore(clues: List<Clue>, symmetry: Symmetry): Int {
    val clean = if (layoutIsClean(clues)) 100 else 0
    val smoothness = if (clues.isEmpty()) 100 else clues.sumOf { shapeSmoothness(it) } / clues.size
    return symmetryPercent(clues, symmetry) * 4 + smoothness * 3 + spreadPercent(clues) * 2 + clean * 3
}

private fun stepsOf(path: List<Int>): List<Pair<Int, Int>> =
    path.zipWithNext { from, to -> Board.row(to) - Board.row(from) to Board.col(to) - Board.col(from) }

private fun bendSitsOnABoxEdge(path: List<Int>): Boolean {
    val steps = stepsOf(path)
    for (index in 1 until steps.size) {
        if (steps[index] == steps[index - 1]) continue
        val cell = path[index]
        val row = Board.row(cell)
        val col = Board.col(cell)
        val onEdge = row % 3 == 0 || row % 3 == 2 || col % 3 == 0 || col % 3 == 2
        if (!onEdge) return false
    }
    return true
}

private fun linePath(clue: Clue): List<Int>? = when (clue) {
    is Clue.Thermo -> clue.path
    is Clue.Arrow -> listOf(clue.bulb) + clue.shaft
    else -> null
}

private fun cellsOverlap(clues: List<Clue>): Boolean {
    val seen = HashSet<Int>()
    for (clue in clues) {
        for (cell in clue.cells) if (!seen.add(cell)) return true
    }
    return false
}

private fun hasLineCrossing(lines: List<Clue>): Boolean {
    val used = HashSet<Int>()
    for (clue in lines) {
        val path = linePath(clue) ?: continue
        val blocks = diagonalBlocks(path) ?: return true
        for (block in blocks) if (!used.add(block)) return true
    }
    return false
}

/** Null when the path's own diagonal steps cross. */
internal fun diagonalBlocks(path: List<Int>): Set<Int>? {
    val blocks = HashSet<Int>()
    for ((from, to) in path.zipWithNext()) {
        val block = Board.diagonalBlock(from, to) ?: continue
        if (!blocks.add(block)) return null
    }
    return blocks
}

private fun edgesOverlap(clues: List<Clue>): Boolean {
    val seen = HashSet<Pair<Int, Int>>()
    for (clue in clues) {
        val edge = when (clue) {
            is Clue.Dot -> orderedEdge(clue.a, clue.b)
            is Clue.Xv -> orderedEdge(clue.a, clue.b)
            else -> continue
        }
        if (!seen.add(edge)) return true
    }
    return false
}

private fun orderedEdge(a: Int, b: Int): Pair<Int, Int> = if (a < b) a to b else b to a

internal fun centroid(cells: List<Int>): Pair<Int, Int> {
    val row = cells.sumOf { Board.row(it) } / cells.size
    val col = cells.sumOf { Board.col(it) } / cells.size
    return row to col
}

internal fun separated(left: Pair<Int, Int>, right: Pair<Int, Int>): Boolean =
    max(abs(left.first - right.first), abs(left.second - right.second)) >= 2

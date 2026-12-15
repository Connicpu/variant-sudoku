package dev.connie.sudoku.rules

import dev.connie.sudoku.grid.Grid
import dev.connie.sudoku.model.EMPTY
import dev.connie.sudoku.model.KillerSpec

/**
 * One killer cage the combination list can describe: distinct digits, an exact sum,
 * and a known size. Cages that repeat digits or use an inequality are left out.
 */
data class CageTarget(
    val key: String,
    val cells: List<Int>,
    val sum: Int,
    val mustContain: List<Int>,
)

/** One combination row: [ruledOut] means placed digits already make it impossible. */
data class CageComboLine(
    val digits: List<Int>,
    val key: String,
    val ruledOut: Boolean,
)

fun comboKey(digits: List<Int>): String = digits.joinToString("+")

/**
 * The exact unique killer cage that contains [cell], if the combinations are a
 * plain list of distinct digits. The first such cage wins when a cell is drawn in two.
 */
fun cageTargetAt(grid: Grid, cell: Int): CageTarget? {
    if (cell !in 0 until grid.cellCount) return null
    for (spec in grid.puzzle.constraints) {
        if (spec !is KillerSpec || !spec.unique) continue
        for (cage in spec.cages) {
            val sum = cage.sum ?: continue
            if (normalizeOp(cage.op) != "=") continue
            val cells = cage.cells.mapNotNull { address ->
                runCatching { grid.indexOf(address) }.getOrNull()
            }.distinct()
            if (cell !in cells || cells.isEmpty() || cells.size > grid.digits.distinct().size) continue
            val key = cells.map { grid.cellOf(it).toAddress() }.sorted().joinToString(",")
            return CageTarget(key, cells, sum, cage.contains.distinct().sorted())
        }
    }
    return null
}

/** Every ascending combination of [size] distinct [digits] that adds to [sum]. */
fun killerCombinations(digits: List<Int>, size: Int, sum: Int): List<List<Int>> {
    if (size <= 0) return emptyList()
    val sorted = digits.distinct().sorted()
    if (size > sorted.size) return emptyList()
    val out = ArrayList<List<Int>>()
    val chosen = IntArray(size)
    fun walk(start: Int, left: Int, remain: Int) {
        if (left == 0) {
            if (remain == 0) out += chosen.toList()
            return
        }
        val last = sorted.size - left
        for (index in start..last) {
            val digit = sorted[index]
            if (digit > remain) break
            chosen[size - left] = digit
            walk(index + 1, left - 1, remain - digit)
        }
    }
    walk(0, size, sum)
    return out
}

/**
 * Combinations for [target]. A row is ruled out when it omits a digit already
 * placed in the cage, or when a digit it still needs cannot sit in any empty
 * cage cell because that digit is already in the same row, column, or box.
 * Letters are not consulted. A cell [visible] rejects is treated as empty, so a
 * digit still under fog cannot rule a combination out. This does not check
 * whether the missing digits can be placed at the same time.
 */
fun cageComboLines(
    grid: Grid,
    target: CageTarget,
    values: List<Int>,
    visible: (Int) -> Boolean = { true },
): List<CageComboLine> {
    val seen = List(maxOf(values.size, grid.cellCount)) { index ->
        val value = values.getOrNull(index) ?: EMPTY
        if (visible(index)) value else EMPTY
    }
    val combos = killerCombinations(grid.digits, target.cells.size, target.sum)
        .filter { combo -> target.mustContain.all { it in combo } }
    return combos.map { combo ->
        CageComboLine(combo, comboKey(combo), combinationRuledOut(grid, target.cells, combo, seen))
    }
}

internal fun combinationRuledOut(
    grid: Grid,
    cageCells: List<Int>,
    combo: List<Int>,
    values: List<Int>,
): Boolean {
    val placed = ArrayList<Int>()
    val empty = ArrayList<Int>()
    for (cell in cageCells) {
        val value = values.getOrNull(cell) ?: EMPTY
        if (value == EMPTY) empty += cell else placed += value
    }
    val remaining = combo.toMutableList()
    for (digit in placed) {
        if (!remaining.remove(digit)) return true
    }
    for (digit in remaining) {
        val fits = empty.any { cell -> !digitSeenBy(grid, values, cell, digit) }
        if (!fits) return true
    }
    return false
}

/** True when [digit] is already placed in the same row, column, or box as [cell]. */
internal fun digitSeenBy(grid: Grid, values: List<Int>, cell: Int, digit: Int): Boolean {
    if (cell !in 0 until grid.cellCount) return true
    val at = grid.cellOf(cell)
    if (grid.row(at.row).any { it != cell && values.getOrNull(it) == digit }) return true
    if (grid.column(at.col).any { it != cell && values.getOrNull(it) == digit }) return true
    val box = grid.boxes?.firstOrNull { cell in it }
        ?: grid.regionOf.getOrNull(cell)?.takeIf { it >= 0 }?.let { grid.regions[it] }
    return box?.any { it != cell && values.getOrNull(it) == digit } == true
}

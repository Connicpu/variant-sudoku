package dev.connie.sudoku.draw

import dev.connie.sudoku.model.CellRef
import kotlin.math.abs

/**
 * Where an inequality chevron points. [col] and [row] are a unit step from the
 * larger cell toward the smaller one. Positive [col] is right. Positive [row] is down.
 */
data class InequalityDirection(val col: Int, val row: Int)

/**
 * The chevron point faces [pointsTo], the smaller cell. The open side faces the other
 * cell. Only orthogonal neighbours have a direction.
 */
fun inequalityDirection(cells: List<String>, pointsTo: String?): InequalityDirection? {
    if (cells.size != 2 || pointsTo.isNullOrBlank()) return null
    val smaller = runCatching { CellRef.parse(pointsTo) }.getOrNull() ?: return null
    val ends = cells.mapNotNull { runCatching { CellRef.parse(it) }.getOrNull() }
    if (ends.size != 2 || smaller !in ends) return null
    val larger = ends.first { it != smaller }
    val col = smaller.col - larger.col
    val row = smaller.row - larger.row
    if (abs(col) + abs(row) != 1) return null
    return InequalityDirection(col, row)
}

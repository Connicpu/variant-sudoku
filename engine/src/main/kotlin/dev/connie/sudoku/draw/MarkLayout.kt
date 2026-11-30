package dev.connie.sudoku.draw

/**
 * Center pencil marks, about 30% larger than the previous 0.18 cell ratio.
 * Up to nine digits stay on one line when they fit, otherwise two, and the
 * size drops only when two lines would still overflow the cell.
 */
const val CENTER_MARK_RATIO = 0.18f * 1.30f

/** Corner pencil marks, about 30% larger than the previous 0.16 cell ratio. */
const val CORNER_MARK_RATIO = 0.16f * 1.30f

data class CenterMarkLayout(val lines: List<String>, val textSize: Float)

fun layoutCenterMarks(
    digits: String,
    cell: Float,
    measure: (text: String, textSize: Float) -> Float,
): CenterMarkLayout {
    if (digits.isEmpty()) return CenterMarkLayout(emptyList(), cell * CENTER_MARK_RATIO)
    val preferred = cell * CENTER_MARK_RATIO
    val maxWidth = cell * 0.86f
    if (measure(digits, preferred) <= maxWidth) return CenterMarkLayout(listOf(digits), preferred)
    val mid = (digits.length + 1) / 2
    val lines = listOf(digits.substring(0, mid), digits.substring(mid))
    var size = preferred
    val floor = preferred * 0.55f
    while (size > floor && lines.any { measure(it, size) > maxWidth }) {
        size *= 0.92f
    }
    return CenterMarkLayout(lines, size)
}

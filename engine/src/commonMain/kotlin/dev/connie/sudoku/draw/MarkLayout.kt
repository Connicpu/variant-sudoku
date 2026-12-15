package dev.connie.sudoku.draw

/**
 * Center pencil marks, about 30% larger than the previous 0.18 cell ratio.
 * Up to nine digits stay on one line when they fit, otherwise two, and the
 * size drops only when two lines would still overflow the cell.
 */
const val CENTER_MARK_RATIO = 0.18f * 1.30f

/** Corner pencil marks, about 30% larger than the previous 0.16 cell ratio. */
const val CORNER_MARK_RATIO = 0.16f * 1.30f

/** Centre marks never shrink below this, even when nine digits share the band. */
const val CENTER_MARK_MIN_RATIO = CENTER_MARK_RATIO * 0.5f

/**
 * The free rectangle between the corner ring. A centre string keeps
 * [CENTER_MARK_RATIO] when it fits here, and only then scales down.
 */
fun centerBand(cell: Float): Pair<Float, Float> {
    val inset = 0.20f + CORNER_MARK_RATIO * 0.5f
    val span = cell * (1f - 2f * inset).coerceAtLeast(0.24f)
    return span to span
}

data class CenterMarkLayout(val lines: List<String>, val textSize: Float)

fun layoutCenterMarks(
    digits: String,
    cell: Float,
    measure: (text: String, textSize: Float) -> Float,
    maxWidth: Float = cell * 0.86f,
    maxBlock: Float = cell,
): CenterMarkLayout {
    if (digits.isEmpty()) return CenterMarkLayout(emptyList(), cell * CENTER_MARK_RATIO)
    val preferred = cell * CENTER_MARK_RATIO
    val single = listOf(digits)
    if (fits(single, preferred, measure, maxWidth, maxBlock)) return CenterMarkLayout(single, preferred)
    val mid = (digits.length + 1) / 2
    val lines = listOf(digits.substring(0, mid), digits.substring(mid)).filter { it.isNotEmpty() }
    if (fits(lines, preferred, measure, maxWidth, maxBlock)) return CenterMarkLayout(lines, preferred)
    return CenterMarkLayout(lines, shrinkToFit(lines, preferred, measure, maxWidth, maxBlock))
}

/** Largest size that fits, down to [CENTER_MARK_MIN_RATIO]. A hair larger must not fit. */
private fun shrinkToFit(
    lines: List<String>,
    preferred: Float,
    measure: (text: String, textSize: Float) -> Float,
    maxWidth: Float,
    maxBlock: Float,
): Float {
    val minimum = preferred * (CENTER_MARK_MIN_RATIO / CENTER_MARK_RATIO)
    if (!fits(lines, minimum, measure, maxWidth, maxBlock)) return minimum
    var low = minimum
    var high = preferred
    repeat(16) {
        val mid = (low + high) / 2f
        if (fits(lines, mid, measure, maxWidth, maxBlock)) low = mid else high = mid
    }
    return low
}

private fun fits(
    lines: List<String>,
    size: Float,
    measure: (text: String, textSize: Float) -> Float,
    maxWidth: Float,
    maxBlock: Float,
): Boolean {
    if (lines.any { measure(it, size) > maxWidth }) return false
    return size * 1.15f * lines.size <= maxBlock
}

/**
 * Where a corner mark is drawn, as a fraction of the cell.
 * Order matches SudokuPad's `.pm-0` … `.pm-9`: four corners, then the four
 * edge middles, then the two marks SudokuPad tucks just off the centre.
 * The ninth and tenth sit on the top edge, between the corner and the middle,
 * so a full-size centre digit in the band does not cross them.
 */
enum class CornerSlot(val x: Float, val y: Float) {
    TopLeft(0.20f, 0.20f),
    TopRight(0.80f, 0.20f),
    BottomLeft(0.20f, 0.80f),
    BottomRight(0.80f, 0.80f),
    Top(0.50f, 0.20f),
    Bottom(0.50f, 0.80f),
    Left(0.20f, 0.50f),
    Right(0.80f, 0.50f),
    InnerLeft(0.35f, 0.20f),
    InnerRight(0.65f, 0.20f),
}

data class PlacedCorner(val digit: Int, val slot: CornerSlot)

/**
 * Sorted digits fill the ring in order. A cage sum occupies the top-left, so
 * that slot is skipped and the marks use the following ones.
 */
fun placeCornerMarks(digits: List<Int>, avoidCage: Boolean): List<PlacedCorner> {
    val ordered = digits.distinct().sorted()
    val slots = if (avoidCage) CornerSlot.entries.drop(1) else CornerSlot.entries
    return ordered.mapIndexed { index, digit ->
        PlacedCorner(digit, slots[index.coerceAtMost(slots.lastIndex)])
    }
}

/** Every cell a straight stroke crosses, including the diagonal steps between the ends. */
fun cellsCrossed(fromRow: Int, fromCol: Int, toRow: Int, toCol: Int): List<Pair<Int, Int>> {
    val crossed = mutableListOf<Pair<Int, Int>>()
    var row = fromRow
    var col = fromCol
    val rowDelta = kotlin.math.abs(toRow - fromRow)
    val colDelta = kotlin.math.abs(toCol - fromCol)
    val rowStep = if (fromRow < toRow) 1 else -1
    val colStep = if (fromCol < toCol) 1 else -1
    var error = rowDelta - colDelta
    while (true) {
        crossed += row to col
        if (row == toRow && col == toCol) break
        val doubled = error * 2
        if (doubled > -colDelta) {
            error -= colDelta
            row += rowStep
        }
        if (doubled < rowDelta) {
            error += rowDelta
            col += colStep
        }
    }
    return crossed
}

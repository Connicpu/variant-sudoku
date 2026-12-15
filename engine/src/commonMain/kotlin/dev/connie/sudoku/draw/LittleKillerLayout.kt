package dev.connie.sudoku.draw

import dev.connie.sudoku.model.CellRef
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sqrt

data class BoardFrame(val cell: Float, val originX: Float, val originY: Float)

data class SideMargins(val left: Float, val right: Float, val top: Float, val bottom: Float)

/** How much of a cell to keep outside each edge. Only a side with a clue pays for it. */
fun sideMargins(clueSides: Set<String>, littleKillerSides: Set<String>): SideMargins {
    fun one(side: String) = when {
        side in littleKillerSides -> LittleKillerLayout.MARGIN
        side in clueSides -> LittleKillerLayout.CLUE_MARGIN
        else -> LittleKillerLayout.INSET
    }
    return SideMargins(one("left"), one("right"), one("top"), one("bottom"))
}

fun boardFrame(
    width: Float,
    height: Float,
    rows: Int,
    cols: Int,
    left: Float,
    right: Float,
    top: Float,
    bottom: Float,
): BoardFrame {
    val cell = min(
        width / (cols + left + right),
        if (height > 0f) height / (rows + top + bottom) else width / cols,
    )
    val slack = (width - cell * (cols + left + right)).coerceAtLeast(0f)
    return BoardFrame(cell, cell * left + slack / 2f, cell * top)
}

fun boardFrame(width: Float, height: Float, rows: Int, cols: Int, marginCells: Float): BoardFrame =
    boardFrame(width, height, rows, cols, marginCells, marginCells, marginCells, marginCells)

/**
 * A little-killer sum and the diagonal arrow that points from it into the grid.
 * [numberX] and [numberY] are the centre of the sum. The arrow runs from
 * [tailX]/[tailY] to the head at [tipX]/[tipY].
 */
data class PlacedClue(
    val numberX: Float,
    val numberY: Float,
    val tailX: Float,
    val tailY: Float,
    val tipX: Float,
    val tipY: Float,
    val textSize: Float,
    val stroke: Float,
) {
    fun arrowLength(): Float = hypot(tipX - tailX, tipY - tailY)
}

object LittleKillerLayout {
    /** A side with no outside clue. The grid keeps almost the full width. */
    const val INSET = 0.04f
    /** A side with a plain outside number. */
    const val CLUE_MARGIN = 0.75f
    /** A side with a little-killer arrow. One margin cell, plus a hair of pad. */
    const val MARGIN = 1.05f
    /** Between the old 0.28 cell label and the 0.50 cell label. */
    const val TEXT_SIZE = 0.38f
    /** Between the old 0.045 cell shaft and the 0.09 cell shaft. */
    const val STROKE = 0.062f
    /** Between the old 0.22 cell arrow and the 0.86 cell arrow. */
    const val ARROW_LENGTH = 0.50f
    const val HEAD = 0.16f
    const val WING = 0.10f

    private const val DIGIT_WIDTH = 0.62f

    /**
     * The margin cell for this clue. [index] is that cell when it already sits on the
     * diagonal. A start cell whose own row or column was stored as the index is stepped
     * back so the diagonal still runs through the start.
     */
    fun clueIndex(side: String, index: Int, direction: String, start: String?, rows: Int, cols: Int): Int {
        if (start.isNullOrBlank()) return index
        val cell = runCatching { CellRef.parse(start) }.getOrNull() ?: return index
        val (dc, dr) = gridStep(direction)
        val outsideCol = cell.col - dc
        val outsideRow = cell.row - dr
        val onSide = when (side) {
            "left" -> outsideCol == -1 && outsideRow in 0 until rows
            "right" -> outsideCol == cols && outsideRow in 0 until rows
            "top" -> outsideRow == -1 && outsideCol in 0 until cols
            "bottom" -> outsideRow == rows && outsideCol in 0 until cols
            else -> false
        }
        if (!onSide) return index
        return when (side) {
            "left", "right" -> outsideRow
            else -> outsideCol
        }
    }

    /** Column and row of the virtual outside cell. */
    fun outsideCell(side: String, index: Int, rows: Int, cols: Int): Pair<Int, Int> = when (side) {
        "right" -> cols to index
        "top" -> index to -1
        "bottom" -> index to rows
        else -> -1 to index
    }

    /** The in-grid cell whose centre lies on this outside cell's diagonal, or null. */
    fun enteredCell(side: String, index: Int, direction: String, rows: Int, cols: Int): Pair<Int, Int>? {
        val (col, row) = outsideCell(side, index, rows, cols)
        val (dc, dr) = gridStep(direction)
        val forward = (col + dc) to (row + dr)
        val back = (col - dc) to (row - dr)
        fun inside(cell: Pair<Int, Int>) = cell.first in 0 until cols && cell.second in 0 until rows
        return when {
            inside(forward) -> forward
            inside(back) -> back
            else -> null
        }
    }

    fun place(
        side: String,
        index: Int,
        direction: String,
        text: String,
        rows: Int,
        cols: Int,
        cell: Float,
        originX: Float,
        originY: Float,
        canvasWidth: Float,
        canvasHeight: Float,
        start: String? = null,
    ): PlacedClue {
        val at = clueIndex(side, index, direction, start, rows, cols)
        val (sx, sy) = gridStep(direction).let { it.first.toFloat() to it.second.toFloat() }
        val unit = sqrt(2f)
        val ux = sx / unit
        val uy = sy / unit
        val (outsideCol, outsideRow) = outsideCell(side, at, rows, cols)
        val anchorX = originX + (outsideCol + 0.5f) * cell
        val anchorY = originY + (outsideRow + 0.5f) * cell
        val textSize = cell * TEXT_SIZE
        val digits = text.length.coerceAtLeast(1)
        val halfWidth = digits * textSize * DIGIT_WIDTH / 2f
        val halfHeight = textSize * 0.55f
        val exitX = if (ux == 0f) Float.POSITIVE_INFINITY else halfWidth / abs(ux)
        val exitY = if (uy == 0f) Float.POSITIVE_INFINITY else halfHeight / abs(uy)
        val clear = min(exitX, exitY) + cell * 0.04f
        val arrow = cell * ARROW_LENGTH
        val tailX = anchorX + ux * clear
        val tailY = anchorY + uy * clear
        val tipX = tailX + ux * arrow
        val tipY = tailY + uy * arrow
        val number = clamp(anchorX, anchorY, halfWidth, halfHeight, canvasWidth, canvasHeight)
        return PlacedClue(
            numberX = number.first,
            numberY = number.second,
            tailX = tailX,
            tailY = tailY,
            tipX = tipX,
            tipY = tipY,
            textSize = textSize,
            stroke = cell * STROKE,
        )
    }

    /** Keep a label's box inside the canvas. A label wider than the canvas is centred. */
    fun clamp(
        x: Float,
        y: Float,
        halfWidth: Float,
        halfHeight: Float,
        canvasWidth: Float,
        canvasHeight: Float,
        pad: Float = 3f,
    ): Pair<Float, Float> {
        fun axis(value: Float, half: Float, limit: Float): Float {
            val low = pad + half
            val high = limit - pad - half
            if (high < low) return limit / 2f
            return value.coerceIn(low, high)
        }
        return axis(x, halfWidth, canvasWidth) to axis(y, halfHeight, canvasHeight)
    }

    private fun gridStep(direction: String): Pair<Int, Int> = when (direction) {
        "DL" -> -1 to 1
        "UR" -> 1 to -1
        "UL" -> -1 to -1
        else -> 1 to 1
    }
}

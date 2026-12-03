package dev.connie.sudoku.draw

import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sqrt

data class BoardFrame(val cell: Float, val originX: Float, val originY: Float)

fun boardFrame(width: Float, height: Float, rows: Int, cols: Int, marginCells: Float): BoardFrame {
    val cell = min(
        width / (cols + marginCells * 2f),
        if (height > 0f) height / (rows + marginCells * 2f) else width / cols,
    )
    return BoardFrame(cell, (width - cell * cols) / 2f, cell * marginCells)
}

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
    /** Cells of padding around a grid that has a little-killer clue. */
    const val MARGIN = 2.05f
    /** Sum text size, as a fraction of the cell. */
    const val TEXT_SIZE = 0.50f
    /** Arrow shaft, as a fraction of the cell. */
    const val STROKE = 0.09f
    /** Arrow length, as a fraction of the cell. */
    const val ARROW_LENGTH = 0.86f

    /** Width reserved for one digit, as a fraction of the text size. Wider than a typical digit. */
    private const val DIGIT_WIDTH = 0.66f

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
    ): PlacedClue {
        val (sx, sy) = step(direction)
        val unit = sqrt(2f)
        val ux = sx / unit
        val uy = sy / unit
        val col = when (side) {
            "right" -> cols - 1
            "top", "bottom" -> index
            else -> 0
        }
        val row = when (side) {
            "top" -> 0
            "bottom" -> rows - 1
            else -> index
        }
        val centerX = originX + (col + 0.5f) * cell
        val centerY = originY + (row + 0.5f) * cell
        val cornerX = centerX - sx * cell * 0.5f
        val cornerY = centerY - sy * cell * 0.5f
        val tipGap = cell * 0.10f
        val tipX = cornerX - ux * tipGap
        val tipY = cornerY - uy * tipGap
        val arrow = cell * ARROW_LENGTH
        val tailX = tipX - ux * arrow
        val tailY = tipY - uy * arrow
        val textSize = cell * TEXT_SIZE
        val digits = text.length.coerceAtLeast(1)
        val halfWidth = digits * textSize * DIGIT_WIDTH / 2f
        val halfHeight = textSize * 0.62f
        val gap = cell * 0.18f
        val rawX = tailX - ux * (gap + halfWidth)
        val rawY = tailY - uy * (gap + halfHeight)
        val number = clamp(rawX, rawY, halfWidth, halfHeight, canvasWidth, canvasHeight)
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

    private fun step(direction: String): Pair<Float, Float> = when (direction) {
        "DL" -> -1f to 1f
        "UR" -> 1f to -1f
        "UL" -> -1f to -1f
        else -> 1f to 1f
    }
}

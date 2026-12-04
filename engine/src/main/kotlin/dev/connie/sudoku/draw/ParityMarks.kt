package dev.connie.sudoku.draw

/**
 * Odd and even cells are filled grey circles and squares. A one-cell circle
 * whose fill is missing, white, or near-white is an open ring instead, unless
 * that cell belongs to a parity constraint.
 */
enum class MarkShape { Circle, Square }

data class FilledMark(val shape: MarkShape, val color: String, val sizeRatio: Float)

/** A hollow circle: paper inside, a dark ring, sized like a SudokuPad cell circle. */
data class OpenCircle(val outline: String, val diameter: Float)

object ParityMarks {
    /** Mid grey. Dark enough to read on the cream paper, light enough for a digit. */
    const val GREY = "#A8AEB6"
    /** Diameter of a filled parity circle, as a fraction of the cell. */
    const val CIRCLE = 0.74f
    /** Side of a square, as a fraction of the cell. */
    const val SQUARE = 0.68f
    /** Diameter of an open circle. SudokuPad draws these at about four-fifths of the cell. */
    const val OPEN = 0.80f
    /** Outline used when the source stroke is missing or too light to see. */
    const val OUTLINE = "#24312C"

    fun cellMark(kind: String, color: String? = null, parityCell: Boolean = false): FilledMark? = when (kind) {
        "circle" -> when {
            lightFill(color) && parityCell -> FilledMark(MarkShape.Circle, GREY, CIRCLE)
            lightFill(color) -> null
            else -> FilledMark(MarkShape.Circle, color!!.trim(), CIRCLE)
        }
        "square" -> FilledMark(MarkShape.Square, fill(color), SQUARE)
        else -> null
    }

    /**
     * A one-cell circle on a parity cell, with no real colour, uses the filled
     * grey circle. A coloured circle stays with the shape painter.
     */
    fun shapeCircle(
        kind: String,
        text: String?,
        fill: String?,
        cells: Int,
        parityCell: Boolean = false,
    ): FilledMark? {
        if (kind != "circle" || cells != 1 || !text.isNullOrBlank()) return null
        if (!parityCell || !lightFill(fill)) return null
        return FilledMark(MarkShape.Circle, GREY, CIRCLE)
    }

    /**
     * A one-cell circle with no fill, a white fill, or a near-white fill.
     * Parity cells and arrow bulbs are not open circles.
     */
    fun openCircle(
        kind: String,
        text: String?,
        fill: String?,
        stroke: String?,
        cells: Int,
        parityCell: Boolean = false,
        arrowBulb: Boolean = false,
    ): OpenCircle? {
        if (kind != "circle" || cells != 1 || !text.isNullOrBlank()) return null
        if (arrowBulb || parityCell || !lightFill(fill)) return null
        val outline = if (!stroke.isNullOrBlank() && !lightFill(stroke)) stroke.trim() else OUTLINE
        return OpenCircle(outline, OPEN)
    }

    /**
     * Missing, transparent, white, or a near-white grey such as `#CFCFCF`.
     * A four-digit value is SudokuPad `#RGBA`. A tinted fill, even a pale one, is not light.
     */
    fun lightFill(hex: String?): Boolean {
        if (hex.isNullOrBlank() || hex.equals("none", ignoreCase = true)) return true
        val body = hex.trim().removePrefix("#")
        val (rgb, alpha) = when (body.length) {
            3 -> body.flatMap { listOf(it, it) }.joinToString("") to 255
            4 -> body.take(3).flatMap { listOf(it, it) }.joinToString("") to nibble(body[3])
            6 -> body to 255
            8 -> body.substring(2) to (body.substring(0, 2).toIntOrNull(16) ?: 255)
            else -> return true
        }
        if (alpha < 24) return true
        val color = Srgb.parse("#$rgb")
        val minChannel = minOf(color.red, color.green, color.blue)
        val maxChannel = maxOf(color.red, color.green, color.blue)
        return minChannel >= 200 && maxChannel - minChannel <= 24
    }

    private fun nibble(char: Char): Int = char.toString().repeat(2).toIntOrNull(16) ?: 255

    private fun fill(color: String?): String = if (color.isNullOrBlank() || unpainted(color)) GREY else color

    /** No colour, a transparent colour, or a near-white that would vanish on the paper. */
    fun unpainted(hex: String): Boolean {
        val body = hex.trim().removePrefix("#")
        if (body.length == 8) {
            val alpha = body.substring(0, 2).toIntOrNull(16) ?: return true
            if (alpha < 24) return true
        } else if (body.length == 4) {
            val alpha = body.substring(0, 1).repeat(2).toIntOrNull(16) ?: return true
            if (alpha < 24) return true
        }
        val color = Srgb.parse(hex)
        return color.red >= 230 && color.green >= 230 && color.blue >= 230
    }
}

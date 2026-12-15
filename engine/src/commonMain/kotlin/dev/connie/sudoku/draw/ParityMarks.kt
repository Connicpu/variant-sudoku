package dev.connie.sudoku.draw

/**
 * Odd and even cells, and thermometer bulbs, stay filled. A one-cell circle
 * with no fill or a pure white fill is an open ring. A light grey circle is an
 * open ring only at the end of a between line.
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

    fun cellMark(
        kind: String,
        color: String? = null,
        parityCell: Boolean = false,
        thermoBulb: Boolean = false,
        betweenEnd: Boolean = false,
    ): FilledMark? = when (kind) {
        "circle" -> if (opens(color, parityCell, thermoBulb, betweenEnd, arrowBulb = false)) {
            null
        } else {
            FilledMark(MarkShape.Circle, fill(color), CIRCLE)
        }
        "square" -> FilledMark(MarkShape.Square, fill(color), SQUARE)
        else -> null
    }

    /**
     * A one-cell circle on a parity cell or a thermometer bulb, with no real
     * colour, uses the filled grey circle. A coloured or light-grey circle stays
     * with the shape painter unless [openCircle] claims it.
     */
    fun shapeCircle(
        kind: String,
        text: String?,
        fill: String?,
        cells: Int,
        parityCell: Boolean = false,
        thermoBulb: Boolean = false,
    ): FilledMark? {
        if (!oneCellCircle(kind, text, cells)) return null
        if (!fill.isNullOrBlank() && !fill.equals("none", ignoreCase = true) && !unpainted(fill)) return null
        if (opens(fill, parityCell, thermoBulb, betweenEnd = false, arrowBulb = false)) return null
        if (!parityCell && !thermoBulb) return null
        return FilledMark(MarkShape.Circle, GREY, CIRCLE)
    }

    /**
     * An open ring. Pure white and no fill qualify unless the cell is parity,
     * a thermometer bulb, or an arrow bulb. Light grey qualifies only at a
     * between-line end, and never on a thermometer bulb.
     */
    fun openCircle(
        kind: String,
        text: String?,
        fill: String?,
        stroke: String?,
        cells: Int,
        parityCell: Boolean = false,
        arrowBulb: Boolean = false,
        thermoBulb: Boolean = false,
        betweenEnd: Boolean = false,
    ): OpenCircle? {
        if (!oneCellCircle(kind, text, cells)) return null
        if (!opens(fill, parityCell, thermoBulb, betweenEnd, arrowBulb)) return null
        val outline = if (!stroke.isNullOrBlank() && !lightGrey(stroke) && !pureWhiteOrNone(stroke)) {
            stroke.trim()
        } else {
            OUTLINE
        }
        return OpenCircle(outline, OPEN)
    }

    private fun oneCellCircle(kind: String, text: String?, cells: Int): Boolean =
        kind == "circle" && cells == 1 && text.isNullOrBlank()

    private fun opens(
        fill: String?,
        parityCell: Boolean,
        thermoBulb: Boolean,
        betweenEnd: Boolean,
        arrowBulb: Boolean,
    ): Boolean {
        if (arrowBulb || parityCell || thermoBulb) return false
        if (pureWhiteOrNone(fill)) return true
        return lightGrey(fill) && betweenEnd
    }

    /** No colour, a transparent colour, or `#FFF` / `#FFFFFF`. */
    fun pureWhiteOrNone(hex: String?): Boolean {
        val color = channels(hex) ?: return true
        if (color.alpha < 24) return true
        return color.red >= 250 && color.green >= 250 && color.blue >= 250
    }

    /** A neutral light grey such as `#CFCFCF`, `#CCCCCC`, or SudokuPad `#cccf`. Not white. */
    fun lightGrey(hex: String?): Boolean {
        val color = channels(hex) ?: return false
        if (color.alpha < 24) return false
        if (color.red >= 250 && color.green >= 250 && color.blue >= 250) return false
        val minChannel = minOf(color.red, color.green, color.blue)
        val maxChannel = maxOf(color.red, color.green, color.blue)
        return minChannel >= 200 && maxChannel - minChannel <= 24
    }

    private data class Channels(val red: Int, val green: Int, val blue: Int, val alpha: Int)

    /** A four-digit value is SudokuPad `#RGBA`. Eight digits are `#AARRGGBB`. */
    private fun channels(hex: String?): Channels? {
        if (hex.isNullOrBlank() || hex.equals("none", ignoreCase = true)) return null
        val body = hex.trim().removePrefix("#")
        val (rgb, alpha) = when (body.length) {
            3 -> body.flatMap { listOf(it, it) }.joinToString("") to 255
            4 -> body.take(3).flatMap { listOf(it, it) }.joinToString("") to nibble(body[3])
            6 -> body to 255
            8 -> body.substring(2) to (body.substring(0, 2).toIntOrNull(16) ?: 255)
            else -> return Channels(0, 0, 0, 255)
        }
        val color = Srgb.parse("#$rgb")
        return Channels(color.red, color.green, color.blue, alpha)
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

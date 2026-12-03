package dev.connie.sudoku.draw

/**
 * A cell-mark `circle` or `square` is a filled grey shape, the way SudokuPad
 * fills a parity cell. A one-cell `shape` circle with no real colour uses the
 * same circle, so a white outline does not stand in for the mark.
 */
enum class MarkShape { Circle, Square }

data class FilledMark(val shape: MarkShape, val color: String, val sizeRatio: Float)

object ParityMarks {
    /** Mid grey. Dark enough to read on the cream paper, light enough for a digit. */
    const val GREY = "#A8AEB6"
    /** Diameter of a circle, as a fraction of the cell. */
    const val CIRCLE = 0.74f
    /** Side of a square, as a fraction of the cell. */
    const val SQUARE = 0.68f

    fun cellMark(kind: String, color: String? = null): FilledMark? = when (kind) {
        "circle" -> FilledMark(MarkShape.Circle, fill(color), CIRCLE)
        "square" -> FilledMark(MarkShape.Square, fill(color), SQUARE)
        else -> null
    }

    /** A cosmetic circle that should look like the parity circle. Coloured circles stay as drawn. */
    fun shapeCircle(kind: String, text: String?, fill: String?, cells: Int): FilledMark? {
        if (kind != "circle" || cells != 1 || !text.isNullOrBlank()) return null
        if (!fill.isNullOrBlank() && !unpainted(fill)) return null
        return FilledMark(MarkShape.Circle, GREY, CIRCLE)
    }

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

package dev.connie.sudoku.draw

import kotlin.math.sqrt

/**
 * The colour actually painted for a [dev.connie.sudoku.model.CellShadeFeature].
 * The catalog keeps the original fill. The grid shows a pastel: most of the
 * fill, the rest the paper. A fill that would disappear into the paper keeps
 * more of itself, so a light grey or white still reads as a tint.
 */
object CellShade {
    /** Share of the catalog fill. The rest is the paper. */
    const val FILL = 0.60

    /** Used when [FILL] would leave a light colour too close to the paper. */
    private const val LIGHT_FILL = 0.88

    private const val MIN_SEPARATION = 22.0

    fun drawn(fill: Srgb, paper: Srgb = Readable.paper): Srgb {
        val tint = fill.over(paper, FILL)
        if (separation(tint, paper) >= MIN_SEPARATION) return tint
        val stronger = fill.over(paper, LIGHT_FILL)
        return if (separation(stronger, paper) > separation(tint, paper)) stronger else tint
    }

    fun separation(a: Srgb, b: Srgb): Double {
        val dr = (a.red - b.red).toDouble()
        val dg = (a.green - b.green).toDouble()
        val db = (a.blue - b.blue).toDouble()
        return sqrt(dr * dr + dg * dg + db * db)
    }
}

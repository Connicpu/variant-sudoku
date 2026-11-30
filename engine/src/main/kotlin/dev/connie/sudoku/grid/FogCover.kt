package dev.connie.sudoku.grid

import dev.connie.sudoku.model.CellRef
import dev.connie.sudoku.model.Fog
import dev.connie.sudoku.model.OutsideFeature

/**
 * What a fogged cell is allowed to show. Features are clipped to revealed cells;
 * an outside clue is hidden only when the puzzle lists that clue as covered.
 */
object FogCover {
    /** Maximal runs of [cells] that stay on visible cells. A fogged cell splits the path. */
    fun visibleRuns(cells: List<Int>, visible: (Int) -> Boolean): List<List<Int>> {
        val runs = mutableListOf<MutableList<Int>>()
        var current: MutableList<Int>? = null
        for (cell in cells) {
            if (visible(cell)) {
                if (current == null) {
                    current = mutableListOf(cell)
                    runs += current
                } else {
                    current += cell
                }
            } else {
                current = null
            }
        }
        return runs
    }

    /**
     * True when the puzzle data marks this outside clue as fogged.
     * A clue that is not listed stays visible, even if the cells it points at are covered.
     */
    fun outsideFogged(feature: OutsideFeature, fog: Fog?, rows: Int, cols: Int): Boolean {
        val covered = fog?.outsideCovered?.toSet().orEmpty()
        if (covered.isEmpty()) return false
        val address = outsideAddress(feature.side, feature.index, rows, cols)
        return address in covered || "${feature.side}:${feature.index}" in covered
    }

    fun outsideAddress(side: String, index: Int, rows: Int, cols: Int): String = when (side) {
        "top" -> CellRef(-1, index).toAddress()
        "bottom" -> CellRef(rows, index).toAddress()
        "left" -> CellRef(index, -1).toAddress()
        "right" -> CellRef(index, cols).toAddress()
        else -> ""
    }
}

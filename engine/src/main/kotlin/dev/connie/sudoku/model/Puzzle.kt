package dev.connie.sudoku.model

import kotlinx.serialization.Serializable

/**
 * A variant sudoku, independent of any player session.
 *
 * [regions] null means "use the regular boxes" for drawing and for a `regions` rule.
 * An empty list means the grid has no region borders. [boxRows] and [boxCols] describe
 * the regular box geometry used by `boxes` and `disjoint-groups`. When they are omitted
 * on a square grid, the usual factorization is used (9 → 3×3, 6 → 2×3, 8 → 2×4,
 * other perfect squares → √n × √n).
 *
 * [givens] are clues. [entered], pencil marks, and [startingColors] are optional
 * in-progress state copied into a new [dev.connie.sudoku.state.PlayState].
 * [solution] is row-major, using [EMPTY] for unknown cells.
 * [notes] records importer warnings and rules that were preserved but not enforced.
 */
@Serializable
data class Puzzle(
    val version: Int = FORMAT_VERSION,
    val id: String,
    val title: String,
    val author: String? = null,
    val rules: String? = null,
    val rows: Int,
    val cols: Int,
    val digits: List<Int>,
    val boxRows: Int? = null,
    val boxCols: Int? = null,
    val regions: List<List<String>>? = null,
    val givens: Map<String, Int> = emptyMap(),
    val entered: Map<String, Int> = emptyMap(),
    val solution: List<Int>? = null,
    val features: List<Feature> = emptyList(),
    val constraints: List<ConstraintSpec> = emptyList(),
    val startingCornerMarks: Map<String, List<Int>> = emptyMap(),
    val startingCenterMarks: Map<String, List<Int>> = emptyMap(),
    val startingColors: Map<String, String> = emptyMap(),
    val notes: List<String> = emptyList(),
) {
    init {
        require(rows > 0 && cols > 0) { "Grid size must be positive." }
        require(digits.isNotEmpty()) { "Digits must not be empty." }
        require(solution == null || solution.size == rows * cols) {
            "Solution length ${solution?.size} does not match ${rows * cols} cells."
        }
    }

    val cellCount: Int get() = rows * cols

    companion object {
        const val FORMAT_VERSION = 1

        fun squareDigits(size: Int): List<Int> = (1..size).toList()

        /** Rows, columns, and regular boxes. */
        fun classicHouses(): List<ConstraintSpec> = listOf(RowsSpec(), ColumnsSpec(), BoxesSpec())

        /** Rows, columns, and the explicit region partition. */
        fun irregularHouses(): List<ConstraintSpec> = listOf(RowsSpec(), ColumnsSpec(), RegionsSpec())
    }
}

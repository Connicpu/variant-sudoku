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
    @Serializable(with = FeatureListSerializer::class)
    val features: List<Feature> = emptyList(),
    val constraints: List<ConstraintSpec> = emptyList(),
    val startingCornerMarks: Map<String, List<Int>> = emptyMap(),
    val startingCenterMarks: Map<String, List<Int>> = emptyMap(),
    val startingColors: Map<String, String> = emptyMap(),
    val notes: List<String> = emptyList(),
    /**
     * Fog of war, matching SudokuPad. [Fog.lights] are visible at the start and every
     * other cell is covered. With no [Fog.triggers], a correct digit clears the 3×3
     * block around that cell. When triggers are present they replace that 3×3:
     * each one reveals its cells once every listed cell matches [solution].
     * Without a solution the cover can be drawn, but placements cannot lift it.
     */
    val fog: Fog? = null,
    /**
     * `generated` for a puzzle made by the generator, `human` for a hand-set one.
     * Absent means hand-set. The catalog index row carries the same value.
     */
    val source: String? = null,
    /** How a generated puzzle was made. Null for hand-set puzzles. */
    val generator: GeneratorInfo? = null,
    /**
     * Optional designed-build replay. Absent on puzzles that have none.
     * Not part of [dev.connie.sudoku.progress.contentHash], so adding or
     * refreshing a trace does not invalidate saved solve progress.
     */
    val buildTrace: BuildTrace? = null,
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

/**
 * Provenance of a generated puzzle: the generator [tool] and its version, the
 * [recipe] of rules it drew from, the random [seed], and the [grade] its logical
 * solver gave. [rounds] is the number of propagation rounds that solver needed.
 */
@Serializable
data class GeneratorInfo(
    val tool: String,
    val recipe: String,
    val seed: Long,
    val grade: String,
    val rounds: Int,
)

/**
 * Starting lights for a fog-of-war puzzle. An empty [lights] list means the whole
 * grid starts covered. [triggers] are SudokuPad fog links: when every cell in
 * [FogTrigger.cells] holds its solution digit, [FogTrigger.reveal] is uncovered.
 * A trigger with [FogTrigger.requiresReveal] also waits until every cell in its
 * [FogTrigger.cells] is uncovered. Triggers are re-checked until nothing new is
 * revealed, so one reveal can set off the next.
 * A non-empty trigger list replaces the default 3×3 clear.
 */
@Serializable
data class Fog(
    val lights: List<String> = emptyList(),
    val triggers: List<FogTrigger> = emptyList(),
    /**
     * Outside-grid clues the puzzle itself marks as fogged, such as an f-puzzles
     * `fogofwar` cell that sits off the grid. Clues that are not listed stay visible.
     */
    val outsideCovered: List<String> = emptyList(),
)

@Serializable
data class FogTrigger(
    val cells: List<String> = emptyList(),
    val reveal: List<String> = emptyList(),
    /** Fire only once every cell in [cells] is correct and already uncovered. */
    val requiresReveal: Boolean = false,
)

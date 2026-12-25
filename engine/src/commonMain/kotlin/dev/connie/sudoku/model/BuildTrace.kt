package dev.connie.sudoku.model

import kotlinx.serialization.Serializable

/**
 * Compact record of how a designed puzzle was built: each beat adds a clue or
 * given, then the logical steps that beat unlocks. Stored as an optional field
 * on [Puzzle] so Android and Web load it with the puzzle body.
 */
@Serializable
data class BuildTrace(
    val version: Int = 1,
    val fog: Boolean = false,
    val clues: List<TraceClue> = emptyList(),
    val beats: List<TraceBeat> = emptyList(),
)

/** One drawn clue, given, or the fog starting window. */
@Serializable
data class TraceClue(
    val id: String,
    val kind: String,
    val cells: List<String> = emptyList(),
    val digit: Int? = null,
)

/**
 * One construction beat: the clues or givens introduced, fog cells that lift,
 * and the deductions that follow. A beat with no [added] clues is a solver
 * pause, such as the stuck point before the next clue is drawn.
 */
@Serializable
data class TraceBeat(
    val index: Int,
    val caption: String,
    val added: List<String> = emptyList(),
    val reveals: List<String> = emptyList(),
    val steps: List<TraceStep> = emptyList(),
)

/**
 * One replayable deduction. [kind] is `place`, `eliminate`, `reveal`, `aha`,
 * or `stuck`. [considered] are the reason cells; [arrows] point from those
 * cells to [cell]. [marks] are the pencil-mark candidates shown on those
 * cells before the step; [struck] are the digits this step removes.
 * A mark's [TraceMarks.style] is `center` for cell candidates and `corner`
 * for box-level places a digit can still go.
 */
@Serializable
data class TraceStep(
    val kind: String,
    val cell: String = "",
    val digit: Int? = null,
    val digits: List<Int> = emptyList(),
    val technique: String = "",
    val sources: List<String> = emptyList(),
    val considered: List<String> = emptyList(),
    val arrows: List<TraceArrow> = emptyList(),
    val aha: Boolean = false,
    val caption: String = "",
    val reveals: List<String> = emptyList(),
    val marks: List<TraceMarks> = emptyList(),
    val struck: List<Int> = emptyList(),
)

/** Pencil-mark candidates on one cell at a replay step. [style] is `center` or `corner`. */
@Serializable
data class TraceMarks(
    val cell: String,
    val digits: List<Int> = emptyList(),
    val style: String = "center",
)

@Serializable
data class TraceArrow(
    val from: String,
    val to: String,
)

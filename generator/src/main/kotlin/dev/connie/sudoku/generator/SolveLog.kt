package dev.connie.sudoku.generator

/** What a logged step relied on: the row/column/box rules, a whole-grid rule, or one clue item. */
sealed interface Source {
    data object House : Source { override fun toString() = "house" }
    data class Global(val rule: String) : Source { override fun toString() = rule }
    /** One clue item: a single line, cage, dot, arrow or outside clue, id "<spec id>#<k>" when split. */
    data class Clue(val id: String) : Source { override fun toString() = id }
}

enum class StepKind { Placement, Elimination }

/** One logged deduction. Eliminations carry every digit one source and technique removed from [cell] in [round]. */
data class Step(
    val round: Int,
    val kind: StepKind,
    val cell: Int,
    val digits: List<Int>,
    val sources: Set<Source>,
    /** The technique of this step: a house technique, a clue's constraint type, or naked-single for a placement. */
    val technique: String = "",
    /** For a placement, every technique that removed a candidate from the cell. */
    val via: Set<String> = emptySet(),
)

/**
 * A beat is the unit the scorer counts: one round for a plain puzzle, one reveal pass
 * (everything deducible from what is visible) for a fog puzzle.
 */
data class Beat(val index: Int, val rounds: IntRange, val steps: List<Step>, val visibleAtStart: Set<Int>) {
    val placements: List<Step> get() = steps.filter { it.kind == StepKind.Placement }
}

/** A placement that needs two or more clue or global sources together (the pairwise test). */
data class AhaStep(val beat: Int, val round: Int, val cell: Int, val sources: Set<Source>)

data class SolveLog(
    val beats: List<Beat>,
    val solved: Boolean,
    val rounds: Int,
    val board: List<Int>,
    val aha: List<AhaStep>,
    /** Beat at whose start each cell is first visible; every cell is 1 without fog, absent if never visible. */
    val firstVisibleBeat: Map<Int, Int>,
    val fog: Boolean,
) {
    fun placementsByBeat(): List<Set<Pair<Int, Int>>> =
        beats.map { beat -> beat.placements.map { it.cell to it.digits.single() }.toSet() }
}

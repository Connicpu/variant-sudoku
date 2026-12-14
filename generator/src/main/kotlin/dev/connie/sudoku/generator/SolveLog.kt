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
    /** For a contradiction step, how many rounds the refutation used (1 or 2); 0 otherwise. */
    val depth: Int = 0,
)

/**
 * A beat is the unit the scorer counts: one round for a plain puzzle, one reveal pass
 * (everything deducible from what is visible) for a fog puzzle.
 */
data class Beat(val index: Int, val rounds: IntRange, val steps: List<Step>, val visibleAtStart: Set<Int>) {
    val placements: List<Step> get() = steps.filter { it.kind == StepKind.Placement }
}

/** A placement or elimination that needs two or more clue or global sources together (the pairwise test). */
data class AhaStep(val beat: Int, val round: Int, val cell: Int, val sources: Set<Source>, val kind: StepKind = StepKind.Placement)

/** Values and candidates where an unsolved run stopped (the last pass under fog). */
data class Stall(val values: List<Int>, val candidates: List<Long>)

data class SolveLog(
    val beats: List<Beat>,
    val solved: Boolean,
    val rounds: Int,
    val board: List<Int>,
    val aha: List<AhaStep>,
    /** Beat at whose start each cell is first visible; every cell is 1 without fog, absent if never visible. */
    val firstVisibleBeat: Map<Int, Int>,
    val fog: Boolean,
    val stall: Stall? = null,
) {
    fun placementsByBeat(): List<Set<Pair<Int, Int>>> =
        beats.map { beat -> beat.placements.map { it.cell to it.digits.single() }.toSet() }
}

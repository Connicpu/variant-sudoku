package dev.connie.sudoku.generator

/** Every tunable the scorer (and later the builder) reads, per difficulty level. */
data class DifficultyProfile(
    val name: String,
    /** The first placing beat must come at or before this beat. */
    val breakInBeat: Int = 2,
    /** Digits a builder step should unlock: full progress credit inside this range. */
    val progressRange: IntRange = 2..8,
    val breakInMin: Int = 1,
    val breakInMax: Int = 6,
    /** The break-in may span this many boxes, or lie along one clue. */
    val breakInBoxes: Int = 2,
    /** A first beat with more digits or boxes still passes when at most this many clues place on their own. */
    val breakInClues: Int = 2,
    /**
     * When above 0, the break-in must be earned: by the first placement the solve uses a step
     * costing at least this much (see [techniqueCost]) or an elimination needing two sources
     * together (an aha). A clue's own logic, sees and singles never qualify. 0 turns it off.
     */
    val breakInTechniqueCost: Double = 0.0,
    /** Consecutive beats that only refute a candidate before they count as a stall. */
    val maxRefutationRun: Int = 2,
    /** Longest allowed run of consecutive beats that place nothing. */
    val maxStall: Int = 1,
    /** One beat may place at most this share of the cells... */
    val floodShare: Double = 0.30,
    /** ...unless at least this share of the cells is already filled. */
    val cleanupShare: Double = 0.60,
    /** Longest run of consecutive placing beats inside one box. */
    val maxBoxRun: Int = 3,
    /** Largest share of the first half of placements one box may take. */
    val maxBoxShare: Double = 1.0 / 3.0,
    /** Aha steps required; 0 makes aha a bonus only. Harder profiles can require them. */
    val minAha: Int = 0,
    /** Score bonus per aha step, up to [ahaBonusCap] steps. */
    val ahaBonus: Double = 1.0,
    val ahaBonusCap: Int = 3,
    val plainBand: IntRange = 3..7,
    val fogBand: IntRange = 6..24,
    val latenessCeiling: Double = 0.5,
    val givenBaseCost: Double = 4.0,
    val latenessCost: Double = 8.0,
    val expectedBeatsPlain: Int = 5,
    val expectedBeatsFog: Int = 15,
    val weights: Weights = Weights(),
    /** House techniques the traced solver may use at this level. Clue logic is always on. */
    val houseTechniques: Set<String> = Technique.EASY_HOUSE,
    /** Clue-and-house techniques (clue pointing, the 45 rule) allowed at this level. */
    val clueTechniques: Set<String> = Technique.EASY_CLUE,
    /** Deepest contradiction the solver may use: 0 none, 1 one-step, 2 two-step. */
    val contradictionDepth: Int = 2,
    /** Cost of one use of each technique; techniques not listed (sees, singles, clues on their own) cost 0. */
    val techniqueCost: Map<String, Double> = mapOf(
        Technique.NAKED_PAIR to 0.5,
        Technique.HIDDEN_PAIR to 1.0,
        Technique.POINTING to 1.0,
        Technique.CLAIMING to 1.0,
        Technique.CLUE_POINTING to 1.0,
        Technique.INNIES to 2.0,
        Technique.ONE_STEP_CONTRADICTION to 2.0,
        Technique.TWO_STEP_CONTRADICTION to 5.0,
    ),
    /**
     * Fog discount: in a fog puzzle each technique use costs its [techniqueCost] times
     * clamp(lit cells / all cells, this floor, 1), using the cells lit when its beat starts,
     * because early logic searches a small lit area. 1 turns the discount off.
     */
    val fogCostFloor: Double = 1.0,
    /** Fog: let a visible clue read its covered cells next to its visible ones (see [TracedSolver.Options.fogClueReach]). */
    val fogClueReach: Boolean = false,
    /** Most total technique cost a puzzle may use. */
    val budget: Double = 18.5,
) {
    /** Solver options with this profile's techniques. */
    fun solverOptions(deadline: Long = Long.MAX_VALUE) = TracedSolver.Options(deadline = deadline, houseTechniques = houseTechniques, clueTechniques = clueTechniques, contradictionDepth = contradictionDepth, fogClueReach = fogClueReach)

    fun band(fog: Boolean): IntRange = if (fog) fogBand else plainBand
}

/** Builder scoring weights (used from phase 3). */
data class Weights(
    val progress: Double = 3.0,
    val freshness: Double = 2.0,
    val interactionPair: Double = 2.0,
    val interactionTriple: Double = 6.0,
    val reveal: Double = 2.0,
    val shape: Double = 1.0,
    val length: Double = 1.0,
    val symmetry: Double = 0.5,
)

object Difficulty {
    val Easy = DifficultyProfile("easy")

    /**
     * Easy for designed puzzles: [Easy] plus an earned break-in (a step of cost 1 or more, or a
     * two-source elimination, by the first placement), a budget of 22 (about the upper quartile
     * of hand-made easy puzzles that need no contradiction), the fog discount with floor 0.25,
     * and fog clue reach (a visible clue reads its covered cells next to its visible ones).
     * Harder designed profiles copy this one. Calibration of hand-made puzzles keeps [Easy].
     */
    val DesignedEasy = Easy.copy(breakInTechniqueCost = 1.0, budget = 22.0, fogCostFloor = 0.25, fogClueReach = true)
}

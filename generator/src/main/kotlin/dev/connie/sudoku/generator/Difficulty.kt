package dev.connie.sudoku.generator

/** Every tunable the scorer (and later the builder) reads, per difficulty level. */
data class DifficultyProfile(
    val name: String,
    /** The first placing beat must come at or before this beat. */
    val breakInBeat: Int = 2,
    val breakInMin: Int = 1,
    val breakInMax: Int = 6,
    /** Longest allowed run of consecutive beats that place nothing. */
    val maxStall: Int = 1,
    /** One beat may place at most this share of the cells... */
    val floodShare: Double = 0.25,
    /** ...unless at least this share of the cells is already filled. */
    val cleanupShare: Double = 0.60,
    /** Longest run of consecutive placing beats inside one box. */
    val maxBoxRun: Int = 3,
    /** Largest share of the first half of placements one box may take. */
    val maxBoxShare: Double = 1.0 / 3.0,
    val minAha: Int = 1,
    val plainBand: IntRange = 4..8,
    val fogBand: IntRange = 6..24,
    val latenessCeiling: Double = 0.5,
    val givenBaseCost: Double = 4.0,
    val latenessCost: Double = 8.0,
    val expectedBeatsPlain: Int = 6,
    val expectedBeatsFog: Int = 15,
    val weights: Weights = Weights(),
    /** House techniques the traced solver may use at this level. Clue logic is always on. */
    val houseTechniques: Set<String> = Technique.EASY_HOUSE,
) {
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
}

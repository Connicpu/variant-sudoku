package dev.connie.sudoku.generator

import dev.connie.sudoku.engine.load
import dev.connie.sudoku.model.EMPTY
import dev.connie.sudoku.model.Puzzle
import kotlin.math.exp

/**
 * Post-generation difficulty tiers for designed puzzles, mapped onto the catalog's 1..5
 * difficulty scale and the Daily app's Breezy / Moderate / Tricky / Chewy scale.
 * Breezy keeps the catalog tag "easy" and rating "Generated: easy".
 */
enum class DesignedTier(
    val difficulty: Int,
    val label: String,
    val tag: String,
    val rating: String,
) {
    Breezy(2, "Breezy", "easy", "Generated: easy"),
    Moderate(3, "Moderate", "moderate", "Generated: moderate"),
    Tricky(4, "Tricky", "tricky", "Generated: tricky"),
    Chewy(5, "Chewy", "chewy", "Generated: chewy"),
}

/**
 * Classification result for a designed puzzle.
 *
 * [score] is the continuous predicted active solve time in minutes calibrated against real
 * solve traces; [tier] maps [score] onto Breezy (2), Moderate (3), Tricky (4), or Chewy (5).
 */
data class DesignedDifficulty(
    val score: Double,
    val tier: DesignedTier,
    val clueCells: Int,
    val oneStepContradictions: Int,
    val twoStepContradictions: Int,
    val contradictionBeats: Int,
    val breakInContradiction: Boolean,
    val breakInTechnique: String,
) {
    val difficulty: Int get() = tier.difficulty
    val rating: String get() = tier.rating
    val tag: String get() = tier.tag
}

/**
 * Calibrated post-generation difficulty classifier for designed puzzles.
 *
 * Uses four monotonic, human-interpretable features extracted from the puzzle and its
 * deterministic [TracedSolver] solve log under [Difficulty.DesignedEasy]:
 *  - [clueCells]: unique grid cells covered by clues (visual & bookkeeping load)
 *  - hasContradiction: whether the solve requires any 1-step or 2-step contradiction
 *  - breakInContradiction: whether the opening deduction itself requires a contradiction
 *  - extraContradictions: additional contradiction beats or 2-step depth (capped at 3)
 *
 * The continuous curve score = exp(logMinutes) predicts active solve minutes and maps to:
 *  - Breezy (difficulty = 2): score < 11.0
 *  - Moderate (difficulty = 3): 11.0 <= score < 16.0
 *  - Tricky (difficulty = 4): 16.0 <= score < 23.0
 *  - Chewy (difficulty = 5): score >= 23.0
 */
object DesignedDifficultyClassifier {
    const val INTERCEPT = 0.34
    const val CLUE_CELLS_WEIGHT = 0.050
    const val CONTRADICTION_WEIGHT = 0.594
    const val BREAK_IN_CONTRADICTION_WEIGHT = 0.414
    const val EXTRA_CONTRADICTION_WEIGHT = 0.12
    const val MAX_EXTRA_CONTRADICTIONS = 3

    const val MODERATE_CUTOFF = 11.0
    const val TRICKY_CUTOFF = 16.0
    const val CHEWY_CUTOFF = 23.0

    val DIFFICULTY_TAGS: Set<String> = DesignedTier.entries.map { it.tag }.toSet()

    fun scoreFromFeatures(
        clueCells: Int,
        oneStepContradictions: Int,
        twoStepContradictions: Int,
        contradictionBeats: Int,
        breakInContradiction: Boolean,
    ): Double {
        val hasContra = if (oneStepContradictions + twoStepContradictions > 0) 1.0 else 0.0
        val breakIn = if (breakInContradiction) 1.0 else 0.0
        val extra = (maxOf(0, contradictionBeats - 1) + twoStepContradictions)
            .coerceAtMost(MAX_EXTRA_CONTRADICTIONS)
            .toDouble()
        val logMinutes = INTERCEPT +
            CLUE_CELLS_WEIGHT * clueCells +
            CONTRADICTION_WEIGHT * hasContra +
            BREAK_IN_CONTRADICTION_WEIGHT * breakIn +
            EXTRA_CONTRADICTION_WEIGHT * extra
        return exp(logMinutes)
    }

    fun tierFor(score: Double): DesignedTier = when {
        score < MODERATE_CUTOFF -> DesignedTier.Breezy
        score < TRICKY_CUTOFF -> DesignedTier.Moderate
        score < CHEWY_CUTOFF -> DesignedTier.Tricky
        else -> DesignedTier.Chewy
    }

    /**
     * Classifies [puzzle]. If a [SolveLog] produced under [Difficulty.DesignedEasy] is already
     * available (such as during --designed generation), pass [log] to avoid re-solving.
     */
    fun classify(puzzle: Puzzle, log: SolveLog? = null): DesignedDifficulty {
        val profile = Difficulty.DesignedEasy
        val parts = SpecSplitter.split(puzzle.constraints)
        val solveLog = log ?: if (puzzle.solution == null) null else run {
            val loaded = puzzle.load()
            val givens = IntArray(loaded.grid.cellCount) { EMPTY }.also { loaded.givenValues.copyInto(it) }
            TracedSolver.solveParts(puzzle, parts, givens, profile.solverOptions())
        }
        val clueCells = parts
            .filter { it.source is Source.Clue }
            .flatMap { it.cells }
            .toSet()
            .size
        val elims = solveLog?.beats?.flatMap { it.steps }?.filter { it.kind == StepKind.Elimination }.orEmpty()
        val oneStep = elims.count { it.technique == Technique.ONE_STEP_CONTRADICTION }
        val twoStep = elims.count { it.technique == Technique.TWO_STEP_CONTRADICTION }
        val contraBeats = solveLog?.beats?.count { b -> b.steps.any { it.depth > 0 } } ?: 0
        val breakInTech = solveLog?.let { Scorer.breakInTechnique(it, profile) } ?: "none"
        val breakInContra = "contradiction" in breakInTech

        val score = scoreFromFeatures(
            clueCells = clueCells,
            oneStepContradictions = oneStep,
            twoStepContradictions = twoStep,
            contradictionBeats = contraBeats,
            breakInContradiction = breakInContra,
        )
        return DesignedDifficulty(
            score = score,
            tier = tierFor(score),
            clueCells = clueCells,
            oneStepContradictions = oneStep,
            twoStepContradictions = twoStep,
            contradictionBeats = contraBeats,
            breakInContradiction = breakInContra,
            breakInTechnique = breakInTech,
        )
    }
}

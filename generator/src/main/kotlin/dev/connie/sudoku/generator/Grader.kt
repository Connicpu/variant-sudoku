package dev.connie.sudoku.generator

import dev.connie.sudoku.engine.LoadedPuzzle
import dev.connie.sudoku.engine.load
import dev.connie.sudoku.grid.SolveState
import dev.connie.sudoku.model.EMPTY

/**
 * Result of solving with logic only.
 * [rounds] counts passes in which every rule removes candidates and then naked
 * singles are placed; a puzzle that needs few passes is quick.
 */
data class Grade(val solved: Boolean, val rounds: Int) {
    /** Catalog difficulty on the 1–5 scale. The generator only keeps easy puzzles. */
    val difficulty: Int get() = if (rounds <= QUICK_ROUNDS) 1 else 2
    val label: String get() = if (difficulty == 1) "very easy" else "easy"

    companion object {
        const val QUICK_ROUNDS = 6
    }
}

/**
 * Logical solver used to grade generated puzzles. It never guesses: each round runs
 * every rule's candidate elimination from the app engine (hidden singles and naked
 * pairs in houses, thermometer, arrow, cage, dot and chess-move eliminations) and
 * places naked singles. A puzzle it finishes has exactly one solution.
 */
object Grader {
    const val ROUND_CAP = 200

    fun grade(design: Design, givens: Collection<Int>): Grade =
        if (design.fog) fogGrade(design, givens) else plainGrade(design, givens)

    private fun plainGrade(design: Design, givens: Collection<Int>): Grade {
        val loaded = design.puzzle("grading", "grading", givens, withSolution = false).load()
        val start = IntArray(Board.CELLS) { EMPTY }
        for (cell in givens) start[cell] = design.solution[cell]
        val (state, rounds) = run(loaded, start)
        val solved = state != null && state.values.contentEquals(design.solution)
        return Grade(solved, rounds)
    }

    /**
     * Fog of war, as the app plays it: a correct digit (a given counts) clears its
     * cell and the eight around it. The player reasons only with what is visible:
     * the whole-grid rules, the digits on the board, and drawn clues that are fully
     * uncovered. A digit is placed only in an uncovered cell. The puzzle passes when
     * that loop fills the grid.
     */
    private fun fogGrade(design: Design, givens: Collection<Int>): Grade {
        val visible = BooleanArray(Board.CELLS)
        val known = IntArray(Board.CELLS) { EMPTY }
        fun reveal(cell: Int) {
            visible[cell] = true
            for (n in Board.neighbours(cell, diagonal = true)) visible[n] = true
        }
        for (cell in givens) {
            known[cell] = design.solution[cell]
            reveal(cell)
        }
        var rounds = 0
        while (known.any { it == EMPTY }) {
            val seen = design.withClues(design.clues.filter { clue -> clue.cells.all { visible[it] } }).copy(fog = false)
            val loaded = seen.puzzle("grading", "grading", emptyList(), withSolution = false).load()
            val (state, used) = run(loaded, known, stopWhenStuck = true)
            rounds += used
            if (state == null || rounds > ROUND_CAP) return Grade(false, rounds)
            var placed = false
            for (cell in 0 until Board.CELLS) {
                if (known[cell] != EMPTY || !visible[cell] || state.values[cell] == EMPTY) continue
                if (state.values[cell] != design.solution[cell]) return Grade(false, rounds)
                known[cell] = state.values[cell]
                reveal(cell)
                placed = true
            }
            if (!placed) return Grade(false, rounds)
        }
        return Grade(true, rounds)
    }

    /**
     * Rounds of elimination plus naked singles until the grid is full or nothing
     * changes. Returns null on a contradiction, or when [stopWhenStuck] is false
     * and the grid is not full.
     */
    private fun run(loaded: LoadedPuzzle, start: IntArray, stopWhenStuck: Boolean = false): Pair<SolveState?, Int> {
        val state = SolveState.initial(loaded.grid, start)
        var rounds = 0
        while (rounds < ROUND_CAP) {
            rounds++
            state.changed = false
            for (constraint in loaded.constraints) {
                state.constraintId = constraint.id
                constraint.eliminate(state)
                if (state.contradiction()) return null to rounds
            }
            for (index in state.values.indices) {
                if (state.values[index] != EMPTY) continue
                val mask = state.candidates[index]
                if (mask == 0L || (mask and (mask - 1)) != 0L) continue
                state.values[index] = loaded.grid.codec.digitAt(mask.countTrailingZeroBits())
                state.changed = true
            }
            if (state.values.none { it == EMPTY }) {
                return (if (loaded.validate(state.values).isEmpty()) state else null) to rounds
            }
            if (!state.changed) break
        }
        return (if (stopWhenStuck) state else null) to rounds
    }
}

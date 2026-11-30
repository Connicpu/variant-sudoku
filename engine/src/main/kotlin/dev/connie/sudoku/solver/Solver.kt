package dev.connie.sudoku.solver

import dev.connie.sudoku.engine.LoadedPuzzle
import dev.connie.sudoku.model.EMPTY

data class SolveResult(
    val solutions: List<List<Int>>,
    val nodes: Int,
    /** True when the search finished. False when it stopped at [SolveResult.solutions] size or the node cap. */
    val complete: Boolean,
) {
    val unique: Boolean get() = solutions.size == 1 && complete
}

/**
 * Depth-first search over the plug-in rules. Each node runs candidate propagation,
 * rejects grids the rules already call illegal, and branches on the cell with the
 * fewest candidates. [limit] stops the search once that many solutions exist, which
 * is enough to test uniqueness.
 */
class Solver(
    private val loaded: LoadedPuzzle,
    private val limit: Int = 2,
    private val nodeLimit: Int = 250_000,
) {
    fun solve(): SolveResult {
        val root = IntArray(loaded.grid.cellCount) { EMPTY }
        loaded.givenValues.copyInto(root)
        for ((address, digit) in loaded.puzzle.entered) {
            val index = loaded.grid.indexOf(address)
            if (!loaded.isGiven(index)) root[index] = digit
        }
        val found = mutableListOf<List<Int>>()
        var nodes = 0
        var capped = false

        fun search(values: IntArray) {
            if (found.size >= limit || capped) return
            nodes++
            if (nodes > nodeLimit) {
                capped = true
                return
            }
            val state = loaded.propagate(values)
            if (state.contradiction()) return
            if (loaded.validate(state.values).isNotEmpty()) return
            if (state.values.none { it == EMPTY }) {
                found += state.values.toList()
                return
            }
            var branch = -1
            var best = Int.MAX_VALUE
            for (index in state.values.indices) {
                if (state.values[index] != EMPTY) continue
                val count = state.candidates[index].countOneBits()
                if (count < best) {
                    best = count
                    branch = index
                }
            }
            if (branch < 0 || best == 0) return
            var mask = state.candidates[branch]
            while (mask != 0L) {
                if (found.size >= limit) return
                val bit = mask.countTrailingZeroBits()
                mask = mask and (mask - 1)
                val next = state.values.copyOf()
                next[branch] = loaded.grid.codec.digitAt(bit)
                search(next)
            }
        }

        search(root)
        return SolveResult(found, nodes, complete = !capped && found.size < limit)
    }
}

package dev.connie.sudoku.generator

import dev.connie.sudoku.engine.load
import dev.connie.sudoku.grid.Grid
import dev.connie.sudoku.model.EMPTY
import dev.connie.sudoku.model.Puzzle

/**
 * Calibration aid: at the point an unsolved run stalls, tries techniques beyond the Easy
 * set to name what a solver would need next. It never feeds back into scoring.
 */
object StallProbe {
    const val NAKED_TRIPLE = "naked-triple"
    const val HIDDEN_TRIPLE = "hidden-triple"
    const val X_WING = "x-wing"
    const val CONTRADICTION = "refuted guess"

    fun probe(grid: Grid, rowsCols: Pair<List<List<Int>>, List<List<Int>>>, boxes: List<List<Int>>, stall: Stall): List<String> {
        val cand = stall.candidates
        val open = { c: Int -> stall.values[c] == EMPTY }
        val houses = rowsCols.first + rowsCols.second + boxes
        val found = mutableListOf<String>()
        fun digits(c: Int) = grid.codec.digitsIn(cand[c])
        // Naked triple: three open cells whose candidates together are three digits, which still appear elsewhere.
        if (houses.any { h ->
                val cells = h.filter(open)
                val small = cells.filter { digits(it).size in 2..3 }
                CluePointing.combinations(small, 3).any { trio ->
                    val union = trio.flatMap(::digits).toSet()
                    union.size == 3 && cells.any { it !in trio && digits(it).any { d -> d in union } }
                }
            }) found += NAKED_TRIPLE
        if (houses.any { h ->
                val cells = h.filter(open)
                val spots = grid.digits.associateWith { d -> cells.filter { d in digits(it) }.toSet() }.filterValues { it.size in 2..3 }
                CluePointing.combinations(spots.keys.toList(), 3).any { trio ->
                    val union = trio.flatMap { spots.getValue(it) }.toSet()
                    union.size == 3 && union.any { c -> digits(c).any { it !in trio } }
                }
            }) found += HIDDEN_TRIPLE
        for ((lines, cross) in listOf(rowsCols, rowsCols.second to rowsCols.first)) {
            var wing = false
            for (d in grid.digits) {
                val pairs = lines.map { l -> l.filter { open(it) && d in digits(it) } }.withIndex().filter { it.value.size == 2 }
                for (a in pairs.indices) for (b in a + 1 until pairs.size) {
                    val ca = pairs[a].value.map { c -> cross.indexOfFirst { c in it } }.toSet()
                    val cb = pairs[b].value.map { c -> cross.indexOfFirst { c in it } }.toSet()
                    if (ca != cb) continue
                    val rows = setOf(pairs[a].index, pairs[b].index)
                    if (ca.any { x -> cross[x].any { c -> open(c) && d in digits(c) && lines.indexOfFirst { c in it } !in rows } }) wing = true
                }
            }
            if (wing) { found += X_WING; break }
        }
        return found
    }

    /** True when setting some open cell to one of its candidates and solving (fog off) hits a contradiction. */
    /** A guess at the stall that the Easy techniques refute: [cell] cannot be [digit], shown after [rounds] rounds. */
    data class Trial(val cell: Int, val digit: Int, val rounds: Int)

    /** The quickest refuted guess among the first [maxTrials] (fewest-candidate cells first), or null. */
    fun contradiction(puzzle: Puzzle, parts: List<SplitSpec>, stall: Stall, options: TracedSolver.Options, maxTrials: Int = 80): Trial? {
        val bare = puzzle.copy(fog = null, solution = List(puzzle.rows * puzzle.cols) { 0 })
        val grid = bare.load().grid
        var trials = 0
        var best: Trial? = null
        val order = stall.values.indices.filter { stall.values[it] == EMPTY }.sortedBy { grid.codec.digitsIn(stall.candidates[it]).size }
        for (cell in order) for (d in grid.codec.digitsIn(stall.candidates[cell])) {
            if (++trials > maxTrials) return best
            val start = stall.values.toIntArray().also { it[cell] = d }
            val log = TracedSolver.solveParts(bare, parts, start, options.copy(aha = false, contradictionDepth = 0))
            if (!log.solved && log.stall == null && (best == null || log.rounds < best.rounds)) best = Trial(cell, d, log.rounds)
            if (best != null && best.rounds <= 1) return best
        }
        return best
    }
}

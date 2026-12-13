package dev.connie.sudoku.generator

import dev.connie.sudoku.engine.LoadedPuzzle
import dev.connie.sudoku.engine.load
import dev.connie.sudoku.grid.SolveState
import dev.connie.sudoku.model.EMPTY
import dev.connie.sudoku.model.Puzzle
import dev.connie.sudoku.state.visibleFog

/**
 * The grader's logic with a log: the same rounds (every rule's elimination, then naked
 * singles), run per clue item so each step names its sources. Without fog a beat is one
 * round. With fog it mirrors the app through [visibleFog]: givens and placed digits are
 * the board, the solver knows only visible digits, uses only fully visible clue items,
 * places only in visible cells (in cell order, so a placement can uncover
 * the next one within a pass), and a beat is one reveal pass. Lights, triggers and
 * reveal-gated triggers all come from [visibleFog], so hand-made fog puzzles work.
 */
object TracedSolver {
    const val ROUND_CAP = Grader.ROUND_CAP
    private const val AHA_SOURCE_CAP = 8

    /** [deadline] is a System.nanoTime() value; past it the solver throws [OutOfTime]. */
    data class Options(val split: Boolean = true, val aha: Boolean = true, val deadline: Long = Long.MAX_VALUE)

    class OutOfTime : RuntimeException("solver time budget used up")

    fun solve(loaded: LoadedPuzzle, options: Options = Options()): SolveLog {
        val puzzle = loaded.puzzle
        val board = IntArray(loaded.grid.cellCount) { EMPTY }
        loaded.givenValues.copyInto(board)
        return solveParts(puzzle, SpecSplitter.split(puzzle.constraints, options.split), board, options)
    }

    /** Solves [puzzle] with the constraint items [parts] and the given digits in [givens] (EMPTY elsewhere). */
    fun solveParts(puzzle: Puzzle, parts: List<SplitSpec>, givens: IntArray, options: Options = Options()): SolveLog {
        val solution = puzzle.solution?.toIntArray() ?: error(puzzle.id + " has no solution")
        return Trace(puzzle, parts, givens, solution, options).run()
    }

    private class Pending(val round: Int, val cell: Int, val digit: Int, val snapshot: Snapshot)
    private class Snapshot(val values: IntArray, val candidates: LongArray, val loaded: LoadedPuzzle, val sources: List<Source>)
    private class PassResult(val state: SolveState?, val rounds: Int, val pending: Map<Int, Pending>)

    private class Trace(val puzzle: Puzzle, val parts: List<SplitSpec>, givens: IntArray, val solution: IntArray, val options: Options) {
        val grid = puzzle.load().grid
        val n = grid.cellCount
        val board = givens.copyOf()
        val partCells = parts.map { p -> p.cells.map { grid.indexOf(it) } }
        val logged = HashSet<Long>()
        val cellSources = Array(n) { LinkedHashSet<Source>() }
        val beats = mutableListOf<Beat>()
        val aha = mutableListOf<AhaStep>()
        val firstVisible = HashMap<Int, Int>()
        var rounds = 0
        var beatSteps = mutableListOf<Step>()

        /** Constraint groups for a pass: one per item when split (Kropki/XV marks of one spec always merged), items of one spec merged back when not. */
        fun groups(subset: List<Int>): List<List<Int>> =
            subset.fold(mutableListOf<MutableList<Int>>()) { acc, i ->
                val last = acc.lastOrNull()
                val merge = !options.split || parts[i].together
                if (merge && last != null && parts[i].parent >= 0 && parts[last.first()].parent == parts[i].parent) last += i else acc += mutableListOf(i)
                acc
            }

        fun load(groups: List<List<Int>>): LoadedPuzzle =
            puzzle.copy(constraints = groups.map { g -> SpecSplitter.merge(g.map { parts[it].spec }) }, givens = emptyMap(), entered = emptyMap(), fog = null, solution = null).load()

        fun run(): SolveLog = if (puzzle.fog == null) plain() else fog()

        fun finish(solved: Boolean) = SolveLog(beats.toList(), solved, rounds, board.toList(), aha.toList(), firstVisible.toMap(), puzzle.fog != null)

        fun plain(): SolveLog {
            for (i in 0 until n) firstVisible[i] = 1
            val all = groups(parts.indices.toList())
            val result = pass(load(all), all.map { parts[it.first()].source }, board, stopWhenStuck = false, perRoundBeats = true)
            rounds = result.rounds
            val state = result.state
            val solved = state != null && state.values.contentEquals(solution)
            if (state != null) state.values.copyInto(board)
            return finish(solved)
        }

        fun fog(): SolveLog {
            var beat = 0
            while (board.any { it == EMPTY }) {
                beat++
                val visible = visibleFog(puzzle, grid, board.toList())
                val visibleSet = (0 until n).filter { visible[it] }.toSet()
                for (cell in visibleSet) firstVisible.putIfAbsent(cell, beat)
                val known = IntArray(n) { if (visible[it]) board[it] else EMPTY }
                val subset = groups(parts.indices.filter { i -> partCells[i].all { visible[it] } })
                val start = rounds
                beatSteps = mutableListOf()
                val result = pass(load(subset), subset.map { parts[it.first()].source }, known, stopWhenStuck = true, perRoundBeats = false)
                rounds += result.rounds
                val state = result.state
                if (state == null || rounds > ROUND_CAP) {
                    closeBeat(beat, start + 1..rounds, visibleSet)
                    return finish(false)
                }
                var placed = false
                // Cells in index order; a placement that uncovers a cell lets a digit already
                // deduced there be placed in the same beat, as the grader does.
                var now = visible
                for (cell in 0 until n) {
                    if (board[cell] != EMPTY || !now[cell] || state.values[cell] == EMPTY) continue
                    if (state.values[cell] != solution[cell]) {
                        closeBeat(beat, start + 1..rounds, visibleSet)
                        return finish(false)
                    }
                    board[cell] = state.values[cell]
                    commit(result.pending.getValue(cell), beat)
                    placed = true
                    now = visibleFog(puzzle, grid, board.toList())
                }
                closeBeat(beat, start + 1..rounds, visibleSet)
                if (!placed) return finish(false)
            }
            return finish(board.contentEquals(solution))
        }

        fun closeBeat(index: Int, range: IntRange, visible: Set<Int>) {
            beats += Beat(index, range, beatSteps.sortedBy { it.round }, visible)
            beatSteps = mutableListOf()
        }

        fun commit(p: Pending, beat: Int) {
            val sources = cellSources[p.cell].toSet()
            beatSteps += Step(p.round, StepKind.Placement, p.cell, listOf(p.digit), sources)
            if (!options.aha) return
            val candidates = sources.filter { it != Source.House }
            if (candidates.size < 2 || candidates.size > AHA_SOURCE_CAP) return
            val necessary = candidates.filter { !placedWithout(p.snapshot, p.cell, it) }
            if (necessary.size >= 2) aha += AhaStep(beat, p.round, p.cell, necessary.toSet())
        }

        /** Replays the placing round from its start without [source]; true when [cell] still comes out single. */
        fun placedWithout(s: Snapshot, cell: Int, source: Source): Boolean {
            val state = SolveState(grid, s.values.copyOf(), s.candidates.copyOf())
            for ((i, c) in s.loaded.constraints.withIndex()) {
                if (s.sources[i] == source) continue
                state.constraintId = c.id
                c.eliminate(state)
                if (state.contradiction()) return false
            }
            val mask = state.candidates[cell]
            return mask != 0L && (mask and (mask - 1)) == 0L
        }

        /** One run to a fixpoint, as Grader.run, logging each first elimination and each placement. */
        fun pass(loaded: LoadedPuzzle, sources: List<Source>, start: IntArray, stopWhenStuck: Boolean, perRoundBeats: Boolean): PassResult {
            val state = SolveState.initial(grid, start)
            val pending = HashMap<Int, Pending>()
            var local = 0
            fun endRound(fresh: List<Pending>) {
                if (!perRoundBeats) return
                for (p in fresh) commit(p, rounds + local)
                closeBeat(rounds + local, (rounds + local)..(rounds + local), (0 until n).toSet())
            }
            while (local < ROUND_CAP) {
                local++
                if (System.nanoTime() > options.deadline) throw OutOfTime()
                val round = rounds + local
                val snapshot = Snapshot(state.values.copyOf(), state.candidates.copyOf(), loaded, sources)
                state.changed = false
                for ((i, constraint) in loaded.constraints.withIndex()) {
                    val before = state.candidates.copyOf()
                    state.constraintId = constraint.id
                    constraint.eliminate(state)
                    for (cell in 0 until n) {
                        val gone = before[cell] and state.candidates[cell].inv()
                        if (gone == 0L) continue
                        val digits = mutableListOf<Int>()
                        var bits = gone
                        while (bits != 0L) {
                            val bit = bits.countTrailingZeroBits()
                            bits = bits and (bits - 1)
                            if (logged.add(cell.toLong() * 64 + bit)) digits += grid.codec.digitAt(bit)
                        }
                        if (digits.isEmpty()) continue
                        cellSources[cell] += sources[i]
                        beatSteps += Step(round, StepKind.Elimination, cell, digits, setOf(sources[i]))
                    }
                    if (state.contradiction()) {
                        endRound(emptyList())
                        return PassResult(null, local, pending)
                    }
                }
                val fresh = mutableListOf<Pending>()
                for (index in state.values.indices) {
                    if (state.values[index] != EMPTY) continue
                    val mask = state.candidates[index]
                    if (mask == 0L || (mask and (mask - 1)) != 0L) continue
                    state.values[index] = grid.codec.digitAt(mask.countTrailingZeroBits())
                    state.changed = true
                    val p = Pending(round, index, state.values[index], snapshot)
                    pending[index] = p
                    fresh += p
                }
                endRound(fresh)
                if (state.values.none { it == EMPTY }) return PassResult(if (loaded.validate(state.values).isEmpty()) state else null, local, pending)
                if (!state.changed) break
            }
            return PassResult(if (stopWhenStuck) state else null, local, pending)
        }
    }
}

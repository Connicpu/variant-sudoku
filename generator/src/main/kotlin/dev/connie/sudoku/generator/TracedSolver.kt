package dev.connie.sudoku.generator

import dev.connie.sudoku.engine.LoadedPuzzle
import dev.connie.sudoku.engine.load
import dev.connie.sudoku.grid.SolveState
import dev.connie.sudoku.model.CageSpec
import dev.connie.sudoku.model.ConstraintSpec
import dev.connie.sudoku.model.KillerSpec
import dev.connie.sudoku.model.EMPTY
import dev.connie.sudoku.model.Puzzle
import dev.connie.sudoku.rules.ConstraintRegistry
import dev.connie.sudoku.state.visibleFog

/**
 * Logic-only solving with a log. Each round runs every rule's elimination, then places
 * naked singles; rules run per clue item so each step names its sources and technique.
 * Without fog a beat is one round. With fog it mirrors the app through [visibleFog]:
 * givens and placed digits are the board, the solver knows only visible digits, places
 * only in visible cells (in cell order, so a placement can uncover the next one within a
 * pass), and a beat is one reveal pass.
 *
 * Two modes. [Mode.GraderCompatible] is the grader's logic exactly: the engine's house
 * elimination (placed digits, naked pairs, hidden singles) and only fully visible clue
 * items. [Mode.Full] runs house logic split by technique (the profile's set: sees, naked
 * pairs, hidden singles, hidden pairs, pointing, claiming) and, under fog, the visible part
 * of partly covered clues ([PartialView]).
 */
object TracedSolver {
    const val ROUND_CAP = Grader.ROUND_CAP
    private const val AHA_SOURCE_CAP = 8
    private const val ELIMINATION_AHA_CAP = 6
    const val TWO_STEP_MAX_CANDIDATES = 3

    enum class Mode { GraderCompatible, Full }

    /** [deadline] is a System.nanoTime() value; past it the solver throws [OutOfTime]. */
    data class Options(
        val split: Boolean = true,
        val aha: Boolean = true,
        val deadline: Long = Long.MAX_VALUE,
        val mode: Mode = Mode.Full,
        val houseTechniques: Set<String> = Technique.EASY_HOUSE,
        val clueTechniques: Set<String> = Technique.EASY_CLUE,
        /** Contradiction depth in full mode: 0 off, 1 one-step, 2 also two-step. */
        val contradictionDepth: Int = 0,
        /**
         * Fog: a visible clue may also read the covered cells of that clue that touch one of its
         * visible cells (orthogonally or diagonally), such as the next cell of a thermometer that
         * runs into the fog. Deeper covered cells, and clues with no visible cell, stay unread.
         */
        val fogClueReach: Boolean = false,
    )

    /**
     * The covered cells of one clue that [Options.fogClueReach] lets it read: cells of the clue that
     * are not visible but touch (king-adjacent) a visible cell of the same clue.
     */
    fun fogReach(clueCells: Collection<Int>, visible: (Int) -> Boolean, cols: Int): Set<Int> {
        val lit = clueCells.filter(visible)
        if (lit.isEmpty()) return emptySet()
        fun touches(a: Int, b: Int) = a != b && kotlin.math.abs(a / cols - b / cols) <= 1 && kotlin.math.abs(a % cols - b % cols) <= 1
        return clueCells.filter { c -> !visible(c) && lit.any { touches(it, c) } }.toSet()
    }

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

    private class Runner(val source: Source, val technique: String, val run: (SolveState) -> Unit)
    private class Pending(val round: Int, val cell: Int, val digit: Int, val snapshot: Snapshot, val afterContradiction: Boolean = false)
    private class Snapshot(val values: IntArray, val candidates: LongArray, val runners: List<Runner>)
    private class PassResult(val state: SolveState?, val rounds: Int, val pending: Map<Int, Pending>)
    private class Pass(val loaded: LoadedPuzzle, val runners: List<Runner>, val trialRunners: List<Runner> = runners)

    private class Trace(val puzzle: Puzzle, val parts: List<SplitSpec>, givens: IntArray, val solution: IntArray, val options: Options) {
        val grid = puzzle.load().grid
        val n = grid.cellCount
        val full = options.mode == Mode.Full
        val board = givens.copyOf()
        val partCells = parts.map { p -> p.cells.map { grid.indexOf(it) } }
        val logged = HashSet<Long>()
        val cellSources = Array(n) { LinkedHashSet<Source>() }
        val cellTechniques = Array(n) { LinkedHashSet<String>() }
        val beats = mutableListOf<Beat>()
        val aha = mutableListOf<AhaStep>()
        val firstVisible = HashMap<Int, Int>()
        var rounds = 0
        var beatSteps = mutableListOf<Step>()
        var stall: Stall? = null
        var currentBeat = 0
        val peers: Array<Set<Int>> = Array(n) { c ->
            val r = grid.cellOf(c).row
            val col = grid.cellOf(c).col
            (grid.row(r) + grid.column(col) + (0 until n).filter { grid.regionOf[c] >= 0 && grid.regionOf[it] == grid.regionOf[c] }).toSet()
        }
        val houseLists: List<Pair<String, List<Int>>> = run {
            val types = parts.filter { it.source == Source.House }.map { ConstraintRegistry.typeName(it.spec) }.toSet()
            (if ("rows" in types) (0 until grid.rows).map { "row " + (it + 1) to grid.row(it) } else emptyList()) +
                (if ("columns" in types) (0 until grid.cols).map { "column " + (it + 1) to grid.column(it) } else emptyList()) +
                (if ("boxes" in types) grid.boxes.orEmpty().mapIndexed { i, b -> "box " + (i + 1) to b } else emptyList()) +
                (if ("regions" in types) grid.regions.mapIndexed { i, b -> "region " + (i + 1) to b } else emptyList())
        }
        val houseLogic: HouseLogic? = if (!full) null else {
            val types = parts.filter { it.source == Source.House }.map { ConstraintRegistry.typeName(it.spec) }.toSet()
            val lines = (if ("rows" in types) (0 until grid.rows).map { grid.row(it) } else emptyList()) +
                (if ("columns" in types) (0 until grid.cols).map { grid.column(it) } else emptyList())
            val boxes = (if ("boxes" in types) grid.boxes.orEmpty() else emptyList()) + (if ("regions" in types) grid.regions else emptyList())
            HouseLogic(grid, lines, boxes)
        }

        /**
         * Builds one pass from the usable items. Whole items of one spec merge back when
         * solving unsplit (and Kropki/XV marks always merge); partial views run on their own.
         */
        fun build(uses: List<Pair<Int, PartialView.Use>>): Pass {
            val pass = buildRunners(uses, options.split)
            // Trials judge one clue item at a time in both forms, so they always use the split runners.
            return if (options.split || depthLimit == 0) pass else Pass(pass.loaded, pass.runners, buildRunners(uses, true).runners)
        }

        fun buildRunners(uses: List<Pair<Int, PartialView.Use>>, split: Boolean): Pass {
            val specs = mutableListOf<ConstraintSpec>()
            val sources = mutableListOf<Source>()
            var lastWhole = -1
            val arrows = mutableListOf<Runner>()
            for ((i, use) in uses) {
                val part = parts[i]
                if (use.whole) {
                    val merge = (!split || part.together) && part.parent >= 0 && lastWhole >= 0 && parts[lastWhole].parent == part.parent && sources.last() == part.source
                    if (merge) specs[specs.lastIndex] = SpecSplitter.merge(listOf(specs.last(), part.spec)) else { specs += part.spec; sources += part.source }
                    lastWhole = i
                } else {
                    lastWhole = -1
                    for (spec in use.specs) { specs += spec; sources += part.source }
                    for ((bulb, shaft) in use.arrows) arrows += Runner(part.source, Technique.PARTIAL_ARROW, PartialArrow(grid, bulb, shaft)::eliminate)
                }
            }
            val techniqueOf = HashMap<Int, String>()
            if (full && Technique.INNIES in options.clueTechniques) {
                // The 45 rule over exact cages whose items are wholly usable this pass.
                val cages = uses.filter { (i, u) -> u.whole && parts[i].spec is KillerSpec && (parts[i].spec as KillerSpec).unique }
                    .flatMap { (i, _) -> (parts[i].spec as KillerSpec).cages.map { i to it } }
                for (d in Innies.derive(grid, houseLists, cages)) {
                    techniqueOf[specs.size] = Technique.INNIES
                    specs += KillerSpec(cages = listOf(CageSpec(cells = d.cells, sum = d.sum)), unique = d.unique)
                    sources += Source.Clue("45:" + d.house)
                }
            }
            val loaded = puzzle.copy(constraints = specs, givens = emptyMap(), entered = emptyMap(), fog = null, solution = null).load()
            val runners = mutableListOf<Runner>()
            var housesAdded = false
            for ((k, c) in loaded.constraints.withIndex()) {
                if (sources[k] == Source.House) {
                    if (!full) { runners += Runner(Source.House, Technique.HOUSE, c::eliminate); continue }
                    if (!housesAdded) {
                        for (t in Technique.HOUSE_ORDER) if (t in options.houseTechniques) runners += Runner(Source.House, t, houseLogic!!.runner(t))
                        housesAdded = true
                    }
                    continue
                }
                runners += Runner(sources[k], techniqueOf[k] ?: c.type, c::eliminate)
            }
            if (full && Technique.CLUE_POINTING in options.clueTechniques) {
                val houses = houseLists.map { it.second }
                for ((k, spec) in specs.withIndex()) for ((cells, sum) in CluePointing.groups(spec, grid))
                    arrows += Runner(sources[k], Technique.CLUE_POINTING, CluePointing(grid, cells, sum, houses)::eliminate)
            }
            return Pass(loaded, runners + arrows)
        }

        fun run(): SolveLog = if (puzzle.fog == null) plain() else fog()

        fun finish(solved: Boolean) = SolveLog(beats.toList(), solved, rounds, board.toList(), aha.toList(), firstVisible.toMap(), puzzle.fog != null, if (solved) null else stall)

        fun noteStall(state: SolveState?) {
            stall = state?.let { Stall(it.values.toList(), it.candidates.toList()) }
        }

        fun plain(): SolveLog {
            for (i in 0 until n) firstVisible[i] = 1
            val result = pass(build(parts.indices.map { it to PartialView.Use(whole = true) }), board, stopWhenStuck = false, perRoundBeats = true)
            rounds = result.rounds
            val state = result.state
            val solved = state != null && state.values.contentEquals(solution)
            if (state != null) state.values.copyInto(board)
            val contradiction = state == null && lastState.let { it == null || it.contradiction() || it.values.none { v -> v == EMPTY } }
            if (!solved && !contradiction) noteStall(lastState)
            return finish(solved)
        }

        fun fog(): SolveLog {
            var beat = 0
            val outsideCovered = puzzle.fog?.outsideCovered.orEmpty().isNotEmpty()
            while (board.any { it == EMPTY }) {
                beat++
                currentBeat = beat
                val visible = visibleFog(puzzle, grid, board.toList())
                val visibleSet = (0 until n).filter { visible[it] }.toSet()
                for (cell in visibleSet) firstVisible.putIfAbsent(cell, beat)
                val known = IntArray(n) { if (visible[it]) board[it] else EMPTY }
                val seen = { address: String -> visible[grid.indexOf(address)] }
                val uses = parts.indices.mapNotNull { i ->
                    val reach = if (options.fogClueReach && parts[i].source is Source.Clue) fogReach(partCells[i], { visible[it] }, grid.cols) else emptySet()
                    val use = when {
                        partCells[i].all { visible[it] || it in reach } -> PartialView.Use(whole = true)
                        full && reach.isEmpty() -> PartialView.use(parts[i], grid, seen, outsideCovered)
                        full -> PartialView.use(parts[i], grid, { address -> seen(address) || grid.indexOf(address) in reach }, outsideCovered)
                        else -> null
                    }
                    if (use == null || use.empty) null else i to use
                }
                val start = rounds
                beatSteps = mutableListOf()
                val result = pass(build(uses), known, stopWhenStuck = true, perRoundBeats = false)
                rounds += result.rounds
                val state = result.state
                if (state == null || rounds > ROUND_CAP) {
                    closeBeat(beat, start + 1..rounds, visibleSet)
                    noteStall(state)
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
                if (!placed) {
                    noteStall(state)
                    return finish(false)
                }
            }
            return finish(board.contentEquals(solution))
        }

        fun closeBeat(index: Int, range: IntRange, visible: Set<Int>) {
            beats += Beat(index, range, beatSteps.sortedBy { it.round }, visible)
            beatSteps = mutableListOf()
        }

        fun commit(p: Pending, beat: Int) {
            val sources = cellSources[p.cell].toSet()
            beatSteps += Step(p.round, StepKind.Placement, p.cell, listOf(p.digit), sources, Technique.NAKED_SINGLE, cellTechniques[p.cell].toSet())
            // A round that refuted a guess cannot be replayed by the necessity test, so it has no aha.
            if (!options.aha || p.afterContradiction) return
            val candidates = sources.filter { it != Source.House }
            if (candidates.size < 2 || candidates.size > AHA_SOURCE_CAP) return
            val necessary = candidates.filter { !placedWithout(p.snapshot, p.cell, it) }
            if (necessary.size >= 2) aha += AhaStep(beat, p.round, p.cell, necessary.toSet())
        }

        /** Replays a round from its start through runner [upTo] without [source]; true when [digits] are still gone from [cell]. */
        fun eliminatedWithout(s: Snapshot, upTo: Int, cell: Int, digits: List<Int>, source: Source): Boolean {
            val state = SolveState(grid, s.values.copyOf(), s.candidates.copyOf())
            for (r in s.runners.subList(0, upTo + 1)) {
                if (r.source == source) continue
                r.run(state)
                if (state.contradiction()) return false
            }
            return digits.none { state.allows(cell, it) }
        }

        /** Replays the placing round from its start without [source]; true when [cell] still comes out single. */
        fun placedWithout(s: Snapshot, cell: Int, source: Source): Boolean {
            val state = SolveState(grid, s.values.copyOf(), s.candidates.copyOf())
            for (r in s.runners) {
                if (r.source == source) continue
                r.run(state)
                if (state.contradiction()) return false
            }
            val mask = state.candidates[cell]
            return mask != 0L && (mask and (mask - 1)) == 0L
        }

        var lastState: SolveState? = null

        val depthLimit = if (full) options.contradictionDepth else 0
        val seesRunner: ((SolveState) -> Unit)? = houseLogic?.let { h -> if (Technique.SEES in options.houseTechniques) h.runner(Technique.SEES) else null }

        /** Plain sees after a tentative placement: the houses, then each whole-grid rule. Returns the rule that breaks, if any. */
        fun seesAfter(s: SolveState, globals: List<Runner>): Source? {
            if (seesRunner != null) for (c in 0 until n) {
                val v = s.values[c]
                if (v == EMPTY) continue
                for (q in peers[c]) if (q != c && s.allows(q, v)) s.remove(q, v)
            }
            if (s.contradiction()) return Source.House
            for (g in globals) {
                g.run(s)
                if (s.contradiction()) return g.source
            }
            return null
        }

        /** True when a full house has lost every place for a digit it needs ([required] holds each house's digits). */
        fun houseBroken(s: SolveState, required: LongArray): Boolean {
            for ((h, house) in houseLists.withIndex()) {
                val need = required[h]
                if (java.lang.Long.bitCount(need) != house.second.size) continue
                var have = 0L
                for (c in house.second) have = have or (if (s.values[c] != EMPTY) grid.codec.bit(s.values[c]) else s.candidates[c])
                if (have and need != need) return true
            }
            return false
        }

        /** Cells each clue source covers; a source not listed (a whole-grid rule, a derived cage) may act anywhere. */
        val sourceCells: Map<Source, IntArray> = parts.indices.filter { parts[it].source is Source.Clue }
            .groupBy({ parts[it].source }, { partCells[it] }).mapValues { (_, l) -> l.flatten().distinct().toIntArray() }

        /** Cells where [s] differs from [base]. */
        fun changedFrom(s: SolveState, base: SolveState) = BooleanArray(n) { s.candidates[it] != base.candidates[it] || s.values[it] != base.values[it] }

        /** True when [r] can act on [s]: [base] is a fixpoint, so a clue whose cells did not change finds nothing new. */
        fun canAct(r: Runner, changed: BooleanArray): Boolean = sourceCells[r.source]?.any { changed[it] } ?: true

        /** The single clue items (split form) and their cells, from this pass's trial runners. */
        fun trialClues(pass: Pass): List<Pair<Runner, IntArray?>> =
            pass.trialRunners.filter { r -> r.source is Source.Clue && r.technique != Technique.INNIES && r.technique != Technique.CLUE_POINTING }
                .map { it to sourceCells[it.source] }

        /** The first single clue item that finds no fill in [s], each judged on its own copy. */
        fun clueBreaks(s: SolveState, clues: List<Pair<Runner, IntArray?>>, changed: BooleanArray): Source? {
            for ((r, cells) in clues) {
                if (cells != null && cells.none { changed[it] }) continue
                val t = SolveState(grid, s.values.copyOf(), s.candidates.copyOf())
                r.run(t)
                if (t.contradiction()) return r.source
            }
            return null
        }

        /**
         * Tries [digit] in [cell]. Depth 1: sees, then one clue alone, a house or a cell breaks.
         * Depth 2: one round of the other techniques and its singles may come first. Returns the
         * source that breaks, or null when the guess survives.
         */
        fun refute(pass: Pass, base: SolveState, required: LongArray, globals: List<Runner>, clues: List<Pair<Runner, IntArray?>>, cell: Int, digit: Int, depth: Int): Source? {
            val s = SolveState(grid, base.values.copyOf(), base.candidates.copyOf())
            s.values[cell] = digit
            s.candidates[cell] = grid.codec.bit(digit)
            seesAfter(s, globals)?.let { return it }
            if (houseBroken(s, required)) return Source.House
            if (depth >= 2) {
                var changed = changedFrom(s, base)
                for (r in pass.trialRunners) {
                    if (!canAct(r, changed)) continue
                    val before = s.candidates.copyOf()
                    r.run(s)
                    if (s.contradiction()) return r.source
                    if (!before.contentEquals(s.candidates)) changed = changedFrom(s, base)
                }
                for (i in 0 until n) {
                    if (s.values[i] != EMPTY) continue
                    val m = s.candidates[i]
                    if (m != 0L && (m and (m - 1)) == 0L) s.values[i] = grid.codec.digitAt(m.countTrailingZeroBits())
                }
                seesAfter(s, globals)?.let { return it }
                if (houseBroken(s, required)) return Source.House
            }
            return clueBreaks(s, clues, changedFrom(s, base))
        }

        /**
         * Runs only in a round where nothing else made progress, as a person would: depth 1 before
         * depth 2, and within a depth cells with fewer candidates first (then by index, digits
         * ascending). Removes only the first refuted candidate and returns true; the next round
         * goes back to the cheaper techniques.
         */
        fun contradictions(pass: Pass, state: SolveState, round: Int): Boolean {
            val globals = pass.runners.filter { it.source is Source.Global }
            val clues = trialClues(pass)
            val required = LongArray(houseLists.size) { h -> houseLists[h].second.fold(0L) { acc, c -> acc or (if (state.values[c] != EMPTY) grid.codec.bit(state.values[c]) else state.candidates[c]) } }
            val base = SolveState(grid, state.values.copyOf(), state.candidates.copyOf())
            val order = (0 until n).filter { base.values[it] == EMPTY }.sortedWith(compareBy({ java.lang.Long.bitCount(base.candidates[it]) }, { it }))
            for (depth in 1..depthLimit) {
                for (cell in order) {
                    if (depth >= 2 && java.lang.Long.bitCount(base.candidates[cell]) > TWO_STEP_MAX_CANDIDATES) continue
                    for (d in grid.codec.digitsIn(base.candidates[cell])) {
                        if (System.nanoTime() > options.deadline) throw OutOfTime()
                        val source = refute(pass, base, required, globals, clues, cell, d, depth) ?: continue
                        val technique = Technique.contradiction(depth)
                        state.remove(cell, d)
                        state.changed = true
                        if (logged.add(cell.toLong() * 64 + grid.codec.bit(d).countTrailingZeroBits())) {
                            cellSources[cell] += source
                            cellTechniques[cell] += technique
                            beatSteps += Step(round, StepKind.Elimination, cell, listOf(d), setOf(source), technique, depth = depth)
                        }
                        return true
                    }
                }
            }
            return false
        }

        /**
         * Pairwise test for an elimination: the candidate sources are the eliminating rule and
         * the clue or global rules that changed this cell or its peers earlier in the round.
         * Two or more that each cannot be left out make an aha.
         */
        fun eliminationAha(snapshot: Snapshot, runners: List<Runner>, touched: List<Pair<Int, Set<Int>>>, k: Int, round: Int, cell: Int, digits: List<Int>) {
            val near = peers[cell] + cell
            val candidates = (touched.filter { (_, cells) -> cells.any { it in near } }.map { runners[it.first].source } + runners[k].source)
                .filter { it != Source.House }.distinct()
            if (candidates.size < 2 || candidates.size > ELIMINATION_AHA_CAP) return
            val necessary = candidates.filter { !eliminatedWithout(snapshot, k, cell, digits, it) }
            if (necessary.size >= 2) aha += AhaStep(if (puzzle.fog == null) round else currentBeat, round, cell, necessary.toSet(), StepKind.Elimination)
        }

        /** One run to a fixpoint, as Grader.run, logging each first elimination and each placement. */
        fun pass(pass: Pass, start: IntArray, stopWhenStuck: Boolean, perRoundBeats: Boolean): PassResult {
            val state = SolveState.initial(grid, start)
            val pending = HashMap<Int, Pending>()
            var local = 0
            lastState = state
            fun endRound(fresh: List<Pending>) {
                if (!perRoundBeats) return
                for (p in fresh) commit(p, rounds + local)
                closeBeat(rounds + local, (rounds + local)..(rounds + local), (0 until n).toSet())
            }
            while (local < ROUND_CAP) {
                local++
                if (System.nanoTime() > options.deadline) throw OutOfTime()
                val round = rounds + local
                val snapshot = Snapshot(state.values.copyOf(), state.candidates.copyOf(), pass.runners)
                state.changed = false
                val touched = mutableListOf<Pair<Int, Set<Int>>>()
                for ((k, runner) in pass.runners.withIndex()) {
                    val before = state.candidates.copyOf()
                    runner.run(state)
                    val changedCells = HashSet<Int>()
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
                        cellSources[cell] += runner.source
                        cellTechniques[cell] += runner.technique
                        beatSteps += Step(round, StepKind.Elimination, cell, digits, setOf(runner.source), runner.technique)
                        changedCells += cell
                        if (options.aha) eliminationAha(snapshot, pass.runners, touched, k, round, cell, digits)
                    }
                    if (changedCells.isNotEmpty()) touched += k to changedCells
                    if (state.contradiction()) {
                        endRound(emptyList())
                        return PassResult(null, local, pending)
                    }
                }
                // Last in the order: a refuted guess, only when nothing cheaper moved this round.
                val refuted = depthLimit > 0 && state.candidates.contentEquals(snapshot.candidates) && state.values.any { it == EMPTY } && contradictions(pass, state, round)
                if (refuted && state.contradiction()) {
                    endRound(emptyList())
                    return PassResult(null, local, pending)
                }
                val fresh = mutableListOf<Pending>()
                for (index in state.values.indices) {
                    if (state.values[index] != EMPTY) continue
                    val mask = state.candidates[index]
                    if (mask == 0L || (mask and (mask - 1)) != 0L) continue
                    state.values[index] = grid.codec.digitAt(mask.countTrailingZeroBits())
                    state.changed = true
                    val p = Pending(round, index, state.values[index], snapshot, refuted)
                    pending[index] = p
                    fresh += p
                }
                endRound(fresh)
                if (state.values.none { it == EMPTY }) return PassResult(if (pass.loaded.validate(state.values).isEmpty()) state else null, local, pending)
                if (!state.changed) break
            }
            return PassResult(if (stopWhenStuck) state else null, local, pending)
        }
    }
}

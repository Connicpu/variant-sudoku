package dev.connie.sudoku.generator

import dev.connie.sudoku.engine.load
import dev.connie.sudoku.model.EMPTY
import dev.connie.sudoku.model.Fog
import dev.connie.sudoku.model.FogTrigger
import dev.connie.sudoku.model.GeneratorInfo
import dev.connie.sudoku.model.Puzzle
import dev.connie.sudoku.solver.Solver
import dev.connie.sudoku.state.visibleFog
import kotlin.random.Random

/** Where a designed fog puzzle starts uncovered. */
enum class StartWindow(val box: Int) { TopLeft(0), TopRight(2), Center(4), BottomLeft(6), BottomRight(8) }

/** A designed puzzle with what the report needs. */
internal data class Designed(val puzzle: Puzzle, val report: ScoreReport, val symmetry: Symmetry?, val window: StartWindow?, val steps: Int, val wishes: Int)

/**
 * Builds one puzzle along its solve path (spec: Witness grid and wishes, Clue proposer, Builder).
 * It keeps a witness grid consistent with everything placed, adds the best-scoring thermometer,
 * wished thermometer or given whenever the traced solver is stuck, prunes what the solve does
 * not need, and hands the result to the scorer and the uniqueness search as the final gate.
 * The same recipe and seed give the same result.
 */
internal class Builder(
    private val recipe: Recipe,
    private val seed: Long,
    private val profile: DifficultyProfile = Difficulty.DesignedEasy,
    private val symmetryPin: Symmetry? = null,
    private val windowPin: StartWindow? = null,
    private val maxClues: Int? = null,
) {
    /** Why the last [build] returned null. */
    var failure: String = ""
        private set

    private val random = Random(seed)
    private val globals = recipe.globals
    private val fog = recipe.fog
    private var witness = IntArray(Board.CELLS)
    private val clues = mutableListOf<Clue>()
    private val givens = LinkedHashMap<Int, Int>()
    private var symmetry: Symmetry? = null
    private var window: StartWindow? = null
    private var step = 0
    private var wishes = 0
    private var pendingClue: Clue? = null

    fun build(id: String, title: String): Designed? {
        symmetry = symmetryPin ?: drawSymmetry(Random(seed * 7 + 1))
        if (fog) window = windowPin ?: drawWindow(Random(seed * 7 + 2))
        witness = GridSearch(globals, Random(seed * 7 + 3)).find(emptyList(), emptyMap()) ?: return fail("no witness grid")
        var current = solve()
        while (!current.log.solved) {
            if (++step > MAX_STEPS) return fail("no solve after " + MAX_STEPS + " steps")
            val next = bestMove(current) ?: return fail("stuck at step " + step + " with no move that places a digit")
            apply(next)
            current = next.trial
        }
        // Tighten: while the solve is longer than the band, add the shortening move whose log
        // fails the fewest scorer checks. (A move added only to fix a check once the solve fits
        // the band would be an unused clue or given.)
        var extra = 0
        while (current.log.rounds > profile.band(fog).last) {
            if (++extra > MAX_TIGHTEN) return fail("solve stays longer than the band (" + current.log.rounds + " rounds)")
            step++
            val next = tighten(current) ?: return fail("nothing shortens the solve")
            apply(next)
            current = next.trial
        }
        prune()
        if (givens.size > recipe.maxGivens) return fail("too many givens (" + givens.size + ")")
        if (maxClues != null && clues.size > maxClues) return fail("too many clues (" + clues.size + ")")
        val puzzle = puzzle(id, title, solve())
        val loaded = puzzle.load()
        val report = Scorer.score(loaded, profile)
        if (!report.passed) return fail("scorer: " + report.checks.filter { !it.passed }.joinToString(", ") { it.reason ?: it.name })
        val search = Solver(loaded, limit = 2, nodeLimit = 200_000).solve()
        if (!search.unique || search.solutions.single() != puzzle.solution) return fail("not unique")
        val order = BuildTraceGen.builderOrder(puzzle, clues.toList(), givens)
        return Designed(BuildTraceGen.attach(puzzle, order), report, symmetry, window, step, wishes)
    }

    private fun fail(reason: String): Designed? { failure = reason; return null }

    // ---- solving the design as it stands ----

    /** The traced solve of the current design, with its derived numbers. */
    inner class Trial(val log: SolveLog, val puzzle: Puzzle, val witness: IntArray) {
        val placed: Set<Int> = log.beats.flatMap { b -> b.placements.map { it.cell } }.toSet()
        val known: IntArray = IntArray(Board.CELLS) { EMPTY }.also { k ->
            for ((c, d) in givens) k[c] = d
            for (b in log.beats) for (p in b.placements) k[p.cell] = p.digits.single()
        }
        val visible: Set<Int> = if (!fog) (0 until Board.CELLS).toSet() else
            visibleFog(puzzle, puzzle.load().grid, known.toList()).withIndex().filter { it.value }.map { it.index }.toSet()
        val placementAha: Int = log.aha.count { it.kind == StepKind.Placement }
    }

    private fun solve(extra: Clue? = null, given: Pair<Int, Int>? = null, grid: IntArray = witness): Trial {
        val savedClues = clues.toList()
        if (extra != null) clues += extra
        if (given != null) givens[given.first] = given.second
        try {
            val puzzle = puzzle("trial", "trial", null, grid)
            val loaded = puzzle.load()
            val start = IntArray(Board.CELLS) { EMPTY }.also { s -> for ((c, d) in givens) s[c] = d }
            val log = TracedSolver.solveParts(puzzle, SpecSplitter.split(puzzle.constraints), start, profile.solverOptions(System.nanoTime() + TRIAL_NANOS))
            check(loaded.grid.cellCount == Board.CELLS)
            return Trial(log, puzzle, grid)
        } finally {
            clues.clear(); clues += savedClues
            if (given != null) givens.remove(given.first)
        }
    }

    private fun solveOrNull(extra: Clue? = null, given: Pair<Int, Int>? = null, grid: IntArray = witness): Trial? =
        try { solve(extra, given, grid) } catch (e: TracedSolver.OutOfTime) { null }

    // ---- choosing the next move ----

    private class Move(val clue: Clue?, val given: Pair<Int, Int>?, val grid: IntArray, val trial: Trial, val score: Double, val added: Int)

    private fun apply(m: Move) {
        if (m.clue != null) clues += m.clue
        if (m.given != null) givens[m.given.first] = m.given.second
        witness = m.grid
    }

    private fun bestMove(current: Trial): Move? {
        val tie = Random(seed * 31 + step)
        val moves = mutableListOf<Move>()
        for (t in candidates(current, tie)) evaluate(current, t, null, witness)?.let { moves += it }
        if (moves.none { it.added >= 2 }) {
            for (shape in wishShapes(current, tie)) {
                val grid = GridSearch(globals, Random(seed * 1_000_003 + step * 97 + wishes)).find(clues + shape, givens, nodes = 5_000, restarts = 5) ?: continue
                wishes++
                evaluate(current, shape, null, grid)?.let { moves += it }
            }
        }
        if (moves.none { it.added >= 2 } && givens.size < recipe.maxGivens) {
            for (cell in givenCells(current, tie)) {
                val m = evaluate(current, null, cell to witness[cell], witness) ?: continue
                moves += Move(null, m.given, m.grid, m.trial, m.score - givenCost(current), m.added)
            }
        }
        // Placing moves win; otherwise the clue that removes the most candidates (a setup step);
        // in fog, otherwise a given that uncovers more of the grid.
        val pool = moves.filter { it.added > 0 }.ifEmpty { moves.filter { it.clue != null && it.score > 0 } }
            .ifEmpty { moves.filter { it.given != null && fog && it.trial.visible.size > current.visible.size } }
        if (pool.isEmpty()) return null
        val best = pool.maxOf { it.score }
        return pool.filter { it.score >= best - 1e-9 }.random(tie)
    }

    /**
     * The shortening move whose log fails the fewest scorer checks, then has the fewest rounds.
     * It aims at the cells the solve reaches late: thermometers through them, then
     * wished thermometers, then givens on them. Ties prefer clues.
     */
    private fun tighten(current: Trial): Move? {
        val tie = Random(seed * 31 + step)
        val beats = current.log.beats.filter { it.placements.isNotEmpty() }
        val late = beats.drop(beats.size / 2).flatMap { b -> b.placements.map { it.cell } }.toSet()
        val moves = mutableListOf<Pair<Move, Int>>()
        fun consider(clue: Clue?, given: Pair<Int, Int>?, grid: IntArray) {
            val t = solveOrNull(clue, given, grid) ?: return
            if (!t.log.solved) return
            if (t.log.rounds < current.log.rounds) moves += Move(clue, given, grid, t, 0.0, 0) to failedChecks(t, clue)
        }
        for (t in candidates(current, tie, late)) consider(t, null, witness)
        if (moves.isEmpty()) {
            for (shape in wishShapes(current, tie, late)) {
                val grid = GridSearch(globals, Random(seed * 1_000_003 + step * 97 + wishes)).find(clues + shape, givens, nodes = 5_000, restarts = 5) ?: continue
                wishes++
                consider(shape, null, grid)
            }
        }
        if (moves.isEmpty() && givens.size < recipe.maxGivens) for (c in late.shuffled(tie).take(GIVEN_CAP)) consider(null, c to witness[c], witness)
        if (moves.isEmpty()) return null
        val fewest = moves.minOf { it.second }
        val rounds = moves.filter { it.second == fewest }.minOf { it.first.trial.log.rounds }
        val best = moves.filter { it.second == fewest && it.first.trial.log.rounds == rounds }.map { it.first }
        return best.filter { it.clue != null }.ifEmpty { best }.random(tie)
    }

    /** Scorer checks the trial log fails (no uniqueness search), with [extra] counted as placed. */
    private fun failedChecks(t: Trial, extra: Clue?): Int = checks(t, extra).count { it.evaluated && !it.passed }

    private var stepChecksFor: Trial? = null
    private var stepChecksValue: List<CheckResult> = emptyList()

    /** [checks] of the current trial, computed once per step. */
    private fun stepChecks(current: Trial): List<CheckResult> {
        if (stepChecksFor !== current) { stepChecksFor = current; stepChecksValue = checks(current, null) }
        return stepChecksValue
    }

    private fun List<CheckResult>.passes(number: Int) = single { it.number == number }.passed
    private fun List<CheckResult>.flood() = any { it.reason == "flow: flood" }

    /** Most digits one beat places. */
    private fun burst(t: Trial): Int = t.log.beats.maxOfOrNull { it.placements.size } ?: 0

    /** Checks 3 to 8 from the log, plus the budget (check 9). */
    private fun checks(t: Trial, extra: Clue?): List<CheckResult> {
        val grid = t.puzzle.load().grid
        val clueCells = (clues + listOfNotNull(extra)).map { it.cells.toSet() }
        val budget = Scorer.budgetUsed(t.log, profile) <= profile.budget
        return Scorer.evaluate(t.log, grid, clueCells, emptyList(), profile) +
            CheckResult(9, Scorer.NAMES[8], budget, reason = if (budget) null else "budget: over")
    }

    private fun evaluate(current: Trial, clue: Clue?, given: Pair<Int, Int>?, grid: IntArray): Move? {
        val trial = solveOrNull(clue, given, grid) ?: return null
        val newCells = trial.placed - current.placed
        val added = newCells.size
        pendingClue = clue
        if (added > 0 && current.placed.isEmpty() && !breakInOk(trial)) return null
        // Every later move must keep an earned break-in and must not set off a flood: both are
        // checked on the move's own log, since a new clue can shift earlier beats.
        if (added > 0 && current.placed.isNotEmpty()) {
            val before = stepChecks(current)
            val after = checks(trial, clue)
            if (before.passes(3) && !after.passes(3)) return null
            if (!before.flood() && after.flood()) return null
        }
        if (fog && clue != null && !clue.cells.all { it in current.visible }) return null
        val w = profile.weights
        // Before anything places, a step is judged by the candidates it removes (spec: setup steps).
        var score = if (added > 0) w.progress * progress(added) else minOf(1.0, eliminations(trial) / 40.0) - minOf(1.0, eliminations(current) / 40.0)
        // Before the break-in, a setup step that adds an earning step (one the profile's break-in
        // rule accepts) is worth more: it is what the first placement will need.
        if (added == 0 && current.placed.isEmpty() && profile.breakInTechniqueCost > 0 && earning(trial) > earning(current)) score += w.interactionPair
        val recent = current.log.beats.filter { it.placements.isNotEmpty() }.takeLast(2).flatMap { b -> b.placements.map { Board.box(it.cell) } }.toSet()
        if (added > 0) score += w.freshness * newCells.count { Board.box(it) !in recent }.toDouble() / added
        val filledShare = (givens.size + current.placed.size).toDouble() / Board.CELLS
        val slotOpen = current.placementAha == 0 && filledShare >= 0.33
        if (trial.placementAha > current.placementAha) score += if (slotOpen) w.interactionTriple else w.interactionPair
        if (fog) score += w.reveal * minOf(1.0, (trial.visible - current.visible).size / 9.0)
        // In fog, prefer reveals that open a few cells per beat over a cascade.
        if (fog && added > 0) score -= w.reveal * maxOf(0, burst(trial) - maxOf(burst(current), profile.progressRange.last)) / 9.0
        if (clue != null) {
            score += w.shape * shapeSmoothness(clue) / 100.0
            if (recipe.preferLongThermos && clue is Clue.Thermo) score += w.length * clue.path.size / 9.0
            if (symmetric(clue)) score += w.symmetry
        }
        return Move(clue, given, grid, trial, score, added)
    }

    /** Eliminations that would earn the break-in: a costly technique, or two sources together. */
    private fun earning(t: Trial): Int =
        t.log.beats.sumOf { b -> b.steps.count { it.kind == StepKind.Elimination && (profile.techniqueCost[it.technique] ?: 0.0) >= profile.breakInTechniqueCost } } +
            t.log.aha.count { it.kind == StepKind.Elimination }

    private fun eliminations(t: Trial): Int = t.log.beats.sumOf { b -> b.steps.filter { it.kind == StepKind.Elimination }.sumOf { it.digits.size } }

    /** The scorer's break-in check on the trial log, for the first clue. */
    private fun breakInOk(trial: Trial): Boolean {
        val grid = trial.puzzle.load().grid
        val clueCells = (clues + listOfNotNull(pendingClue)).map { it.cells.toSet() }
        return Scorer.evaluate(trial.log, grid, clueCells, emptyList(), profile).single { it.number == 3 }.passed
    }

    private fun progress(n: Int): Double = when {
        n <= 0 -> 0.0
        n < profile.progressRange.first -> n.toDouble() / profile.progressRange.first
        n <= profile.progressRange.last -> 1.0
        else -> maxOf(0.0, (2.0 * profile.progressRange.last - n) / profile.progressRange.last)
    }

    private fun givenCost(current: Trial): Double {
        val beat = current.log.beats.size + 1
        val visibleBeat = if (fog) beat else 1
        val lateness = (beat - visibleBeat).toDouble() / (if (fog) profile.expectedBeatsFog else profile.expectedBeatsPlain)
        return profile.givenBaseCost + profile.latenessCost * lateness
    }

    private fun symmetric(clue: Clue): Boolean {
        val s = symmetry ?: return false
        val image = clue.cells.map { s.apply(it) }
        return clues.any { it.cells == image }
    }

    // ---- proposer ----

    /** Clues of the recipe's kinds that hold in the witness and fit beside the placed ones (spec: Clue proposer). */
    private fun candidates(current: Trial, tie: Random, target: Set<Int>? = null): List<Clue> {
        val open = target ?: (0 until Board.CELLS).filter { it !in givens && it !in current.placed }.toSet()
        val area = if (fog) current.visible else null
        val out = ArrayList<Clue>()
        if (thermos) out += thermoCandidates(open, area, tie)
        if (arrows) out += arrowCandidates(open, area, tie)
        return out
    }

    /** Thermometers rising in the witness. */
    private fun thermoCandidates(open: Set<Int>, area: Set<Int>?, tie: Random): List<Clue.Thermo> {
        val found = ClueShapes.thermoWalks(thermoCells, recipe.thermoMaxTurns, used(), area) { path ->
            witness[path.last()] > witness[path[path.size - 2]]
        }.filter { p -> p.any { it in open } }
        return found.shuffled(tie).sortedByDescending { p -> shapeSmoothness(Clue.Thermo(p)) + 10 * p.count { it in open } }
            .take(CANDIDATE_CAP).map { Clue.Thermo(it) }
    }

    /** Arrows (a bulb and a 2- or 3-cell shaft, one bend at most) whose shaft sums to the bulb in the witness. */
    private fun arrowCandidates(open: Set<Int>, area: Set<Int>?, tie: Random): List<Clue.Arrow> {
        val found = ClueShapes.thermoWalks(ARROW_CELLS, ARROW_TURNS, used(), area) { true }
            .filter { p -> p.size >= ARROW_CELLS.first && p.drop(1).sumOf { witness[it] } == witness[p[0]] && p.any { it in open } }
        return found.shuffled(tie).sortedByDescending { p -> shapeSmoothness(Clue.Arrow(p[0], p.drop(1))) + 10 * p.count { it in open } }
            .take(CANDIDATE_CAP).map { Clue.Arrow(it[0], it.drop(1)) }
    }

    /** Shapes without values for wishes: random walks of the recipe's lengths that fit. */
    private fun wishShapes(current: Trial, tie: Random, target: Set<Int>? = null): List<Clue> {
        val open = target?.toList() ?: (0 until Board.CELLS).filter { it !in givens && it !in current.placed }
        val area = if (fog) current.visible else null
        val out = LinkedHashSet<Pair<List<Int>, Boolean>>()
        var tries = 0
        while (out.size < WISHES_PER_STEP && tries++ < 400) {
            val start = (area?.filter { it in open } ?: open).randomOrNull(tie) ?: break
            val arrow = arrows && (!thermos || tie.nextBoolean())
            val length = if (arrow) ARROW_CELLS.random(tie) else thermoCells.random(tie)
            ClueShapes.randomWalk(start, length, if (arrow) ARROW_TURNS else recipe.thermoMaxTurns, used(), area, tie)?.let { out += it to arrow }
        }
        return out.map { (p, arrow) -> if (arrow) Clue.Arrow(p[0], p.drop(1)) else Clue.Thermo(if (tie.nextBoolean()) p else p.reversed()) }
    }

    /** Clue kinds the recipe allows. */
    private val thermos = recipe.thermos.last > 0
    private val arrows = recipe.arrows.last > 0

    /** The recipe's thermometer lengths, capped at [MAX_THERMO]: a 9-cell thermometer fixes every digit on its own. */
    private val thermoCells = recipe.thermoCells.first..minOf(recipe.thermoCells.last, MAX_THERMO)

    private fun used(): ClueShapes.Space = ClueShapes.Space(clues.map { it.cells })

    /** Visible, undetermined cells for a given, a seeded sample. */
    private fun givenCells(current: Trial, tie: Random): List<Int> =
        current.visible.filter { it !in givens && it !in current.placed }.shuffled(tie).take(GIVEN_CAP)

    // ---- output ----

    private fun puzzle(id: String, title: String, log: Trial?, grid: IntArray = witness): Puzzle {
        val design = Design(grid, globals, clues.toList(), fog = false)
        val info = log?.let { GeneratorInfo(TOOL, recipe.name, seed, "designed " + profile.name, it.log.rounds) }
        val base = design.puzzle(id, title, givens.keys, info)
        if (!fog) return base
        val win = window!!
        val lights = (0 until Board.CELLS).filter { Board.box(it) == win.box }
        val triggers = (0 until Board.CELLS).map { c ->
            FogTrigger(listOf(Board.address(c)), (Board.neighbours(c, diagonal = true) + c).sorted().map(Board::address), requiresReveal = c in givens)
        }
        val rules = base.rules + " The grid is covered in fog, except one box that starts uncovered. Placing a correct digit clears the fog from that cell and the cells around it." +
            (if (givens.isNotEmpty()) " A given digit clears the fog around it only once its own cell has been uncovered." else "")
        return base.copy(fog = Fog(lights = lights.map(Board::address), triggers = triggers), rules = rules)
    }

    /** Drops clues and givens the solve does not need (later ones first), keeping it solved inside the band. */
    private fun prune() {
        // A removal must keep the solve inside the band and must not undo an earned break-in.
        val breakIn = solveOrNull()?.let { t -> checks(t, null).single { it.number == 3 }.passed } ?: false
        fun keeps(t: Trial?) = t != null && t.log.solved && t.log.rounds <= profile.band(fog).last &&
            (!breakIn || checks(t, null).single { it.number == 3 }.passed)
        for (cell in givens.keys.toList().reversed()) {
            val digit = givens.remove(cell)!!
            val t = solveOrNull()
            if (!keeps(t)) givens[cell] = digit
        }
        for (clue in clues.toList().reversed()) {
            val at = clues.indexOf(clue)
            clues.removeAt(at)
            val t = solveOrNull()
            if (!keeps(t)) clues.add(at, clue)
        }
    }

    companion object {
        const val TOOL = "variant-sudoku designer 1"
        const val MAX_STEPS = 40
        const val MAX_TIGHTEN = 12
        const val MAX_THERMO = 8
        /** Arrow cells counting the bulb (shaft 2 or 3), and bends allowed. */
        val ARROW_CELLS = 3..4
        const val ARROW_TURNS = 1
        const val CANDIDATE_CAP = 60
        const val WISHES_PER_STEP = 6
        const val GIVEN_CAP = 30
        const val TRIAL_NANOS = 5_000_000_000L

        /** Rot180 30%, MirrorH 15%, MirrorV 15%, Rot90 10%, none 30%. */
        fun drawSymmetry(r: Random): Symmetry? {
            val x = r.nextDouble()
            return when {
                x < 0.30 -> Symmetry.Rot180
                x < 0.45 -> Symmetry.MirrorH
                x < 0.60 -> Symmetry.MirrorV
                x < 0.70 -> Symmetry.Rot90
                else -> null
            }
        }

        /** Top-left 50%, each other corner and the center 12.5%. */
        fun drawWindow(r: Random): StartWindow {
            val x = r.nextDouble()
            return when {
                x < 0.5 -> StartWindow.TopLeft
                x < 0.625 -> StartWindow.TopRight
                x < 0.75 -> StartWindow.BottomLeft
                x < 0.875 -> StartWindow.BottomRight
                else -> StartWindow.Center
            }
        }
    }
}

/** Random depth-first search for a full grid that satisfies the rules, clues and givens (spec: grid search). */
internal class GridSearch(private val globals: Set<GlobalRule>, private val random: Random) {
    fun find(clues: List<Clue>, givens: Map<Int, Int>, nodes: Int = 5_000, restarts: Int = 20): IntArray? {
        val design = Design(IntArray(Board.CELLS), globals, clues, fog = false)
        val loaded = design.puzzle("search", "search", emptyList(), withSolution = false).load()
        var count = 0
        fun search(values: IntArray): IntArray? {
            if (++count > nodes) return null
            val state = loaded.propagate(values)
            if (state.contradiction()) return null
            if (state.values.none { it == EMPTY }) return state.values.takeIf { loaded.validate(it).isEmpty() }
            val open = state.values.indices.filter { state.values[it] == EMPTY }
            val fewest = open.minOf { state.candidates[it].countOneBits() }
            val branch = open.filter { state.candidates[it].countOneBits() == fewest }.random(random)
            for (digit in state.digitsAt(branch).shuffled(random)) {
                val next = state.values.copyOf()
                next[branch] = digit
                search(next)?.let { return it }
            }
            return null
        }
        repeat(restarts) {
            count = 0
            search(IntArray(Board.CELLS) { givens[it] ?: EMPTY })?.let { return it }
        }
        return null
    }
}

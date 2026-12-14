package dev.connie.sudoku.generator

import dev.connie.sudoku.engine.LoadedPuzzle
import dev.connie.sudoku.engine.load
import dev.connie.sudoku.grid.Grid
import dev.connie.sudoku.model.EMPTY
import dev.connie.sudoku.model.Puzzle
import kotlin.math.ceil

/** One scorer check. [evaluated] is false when the puzzle did not solve. [reason] is a stable key for counting. */
data class CheckResult(val number: Int, val name: String, val passed: Boolean, val evaluated: Boolean = true, val reason: String? = null, val detail: String? = null)

data class GivenUse(val cell: Int, val address: String, val visibleBeat: Int?, val firstUseBeat: Int?, val lateness: Double?)

data class ScoreReport(
    val log: SolveLog,
    val checks: List<CheckResult>,
    val givens: List<GivenUse>,
    val unused: List<String>,
    val totalLateness: Double,
    /** Score bonus for aha steps (see [DifficultyProfile.ahaBonus]). */
    val ahaBonus: Double = 0.0,
    /** Total technique cost the solve used (see [DifficultyProfile.techniqueCost]). */
    val budgetUsed: Double = 0.0,
) {
    val passed: Boolean get() = checks.all { it.passed }
}

data class PruneResult(val puzzle: Puzzle, val removed: List<String>)

/**
 * Scores a finished puzzle against the solve-path checks. Works on any [LoadedPuzzle]
 * with a solution, generated or hand-made.
 */
object Scorer {
    val NAMES = listOf("solved", "used", "break-in", "flow", "hogging", "aha", "band", "given lateness", "budget")
    private val ADDRESS = Regex("r\\d+c\\d+")

    fun score(loaded: LoadedPuzzle, profile: DifficultyProfile = Difficulty.Easy, deadline: Long = Long.MAX_VALUE): ScoreReport {
        val full = profile.solverOptions(deadline)
        val quick = full.copy(aha = false)
        val puzzle = loaded.puzzle
        val grid = loaded.grid
        val parts = SpecSplitter.split(puzzle.constraints)
        val givens = IntArray(grid.cellCount) { EMPTY }.also { loaded.givenValues.copyInto(it) }
        val log = TracedSolver.solveParts(puzzle, parts, givens, full)
        if (!log.solved) {
            val stuck = CheckResult(1, NAMES[0], false, reason = "not solved", detail = "stuck after ${log.beats.size} beats")
            return ScoreReport(log, listOf(stuck) + (2..NAMES.size).map { CheckResult(it, NAMES[it - 1], false, evaluated = false) }, emptyList(), emptyList(), 0.0)
        }
        val limit = maxOf(profile.band(log.fog).last, log.rounds)
        fun decorative(other: SolveLog) = other.solved && other.rounds <= limit
        val usedSources = log.beats.flatMap { b -> b.steps.flatMap { it.sources } }.toSet()
        val unused = mutableListOf<String>()
        for ((i, part) in parts.withIndex()) {
            val src = part.source as? Source.Clue ?: continue
            if (src !in usedSources) { unused += src.id; continue }
            if (decorative(TracedSolver.solveParts(puzzle, parts.filterIndexed { j, _ -> j != i }, givens, quick))) unused += src.id
        }
        val reference = log.placementsByBeat()
        val uses = mutableListOf<GivenUse>()
        for (cell in givens.indices.filter { givens[it] != EMPTY }) {
            val without = TracedSolver.solveParts(puzzle, parts, givens.copyOf().also { it[cell] = EMPTY }, quick)
            val address = grid.cellOf(cell).toAddress()
            val visible = log.firstVisibleBeat[cell]
            if (decorative(without)) {
                unused += address
                uses += GivenUse(cell, address, visible, null, null)
                continue
            }
            val other = without.placementsByBeat()
            val first = (reference.indices.firstOrNull { it >= other.size || reference[it] != other[it] } ?: reference.lastIndex) + 1
            val lateness = if (visible == null) 1.0 else maxOf(0, first - visible).toDouble() / log.beats.size
            uses += GivenUse(cell, address, visible, first, lateness)
        }
        val clueCells = parts.filter { it.source is Source.Clue }.map { p -> p.cells.map { grid.indexOf(it) }.toSet() }
        val checks = listOf(
            CheckResult(1, NAMES[0], true),
            if (unused.isEmpty()) CheckResult(2, NAMES[1], true)
            else CheckResult(2, NAMES[1], false, reason = if (unused.any { ADDRESS.matches(it) }) "used: unused given" else "used: unused clue", detail = unused.joinToString(", ")),
        ) + evaluate(log, grid, clueCells, uses, profile)
        val used = budgetUsed(log, profile)
        val budget = if (used <= profile.budget) CheckResult(9, NAMES[8], true, detail = "%.1f of %.1f".format(used, profile.budget))
        else CheckResult(9, NAMES[8], false, reason = "budget: over", detail = "%.1f of %.1f".format(used, profile.budget))
        return ScoreReport(log, checks + budget, uses, unused, uses.sumOf { it.lateness ?: 0.0 }, minOf(log.aha.size, profile.ahaBonusCap) * profile.ahaBonus, used)
    }

    /**
     * Technique cost of a solve. One use is one technique applied by one source in one round
     * (a pointing that clears three cells is one use); each refuted guess is its own use.
     */
    fun budgetUsed(log: SolveLog, profile: DifficultyProfile): Double {
        val contradiction = setOf(Technique.ONE_STEP_CONTRADICTION, Technique.TWO_STEP_CONTRADICTION)
        var single = 0.0
        val grouped = LinkedHashMap<Triple<Int, String, Set<Source>>, Double>()
        for (beat in log.beats) {
            val m = fogMultiplier(log, beat, profile)
            for (step in beat.steps) {
                if (step.kind != StepKind.Elimination) continue
                val cost = (profile.techniqueCost[step.technique] ?: 0.0) * m
                if (step.technique in contradiction) single += cost
                else grouped.putIfAbsent(Triple(step.round, step.technique, step.sources), cost)
            }
        }
        return single + grouped.values.sum()
    }

    /** The fog discount for steps in [beat]: clamp(lit share at the beat's start, floor, 1); 1 without fog. */
    fun fogMultiplier(log: SolveLog, beat: Beat, profile: DifficultyProfile): Double =
        if (!log.fog || profile.fogCostFloor >= 1.0) 1.0
        else (beat.visibleAtStart.size.toDouble() / log.board.size).coerceIn(profile.fogCostFloor, 1.0)

    /** A report for a puzzle the solver does not finish: check 1 fails, 2-9 are not evaluated. */
    fun unsolved(log: SolveLog, detail: String): ScoreReport =
        ScoreReport(log, listOf(CheckResult(1, NAMES[0], false, reason = "not solved", detail = detail)) + (2..NAMES.size).map { CheckResult(it, NAMES[it - 1], false, evaluated = false) }, emptyList(), emptyList(), 0.0)

    /**
     * What earns the break-in: the first technique costing at least [DifficultyProfile.breakInTechniqueCost]
     * used before the first placement round (or by a cell placed in that round), else "two-source
     * elimination" for an aha elimination before that round or an aha on a cell placed in it.
     * Null when the first placements rest only on sees, singles and clues on their own.
     */
    fun breakInTechnique(log: SolveLog, profile: DifficultyProfile): String? {
        val steps = log.beats.flatMap { it.steps }
        val r0 = steps.filter { it.kind == StepKind.Placement }.minOfOrNull { it.round } ?: return null
        fun costly(t: String) = (profile.techniqueCost[t] ?: 0.0) >= profile.breakInTechniqueCost
        steps.firstOrNull { it.kind == StepKind.Elimination && it.round < r0 && costly(it.technique) }?.let { return it.technique }
        val first = steps.filter { it.kind == StepKind.Placement && it.round == r0 }
        first.flatMap { it.via }.firstOrNull(::costly)?.let { return it }
        val placed = first.map { it.cell }.toSet()
        if (log.aha.any { it.kind == StepKind.Elimination && it.round < r0 || it.round == r0 && it.cell in placed }) return "two-source elimination"
        return null
    }

    /** Checks 3 to 8, which read only the log (check 9, the budget, is added by [score]). */
    fun evaluate(log: SolveLog, grid: Grid, clueCells: List<Set<Int>>, givens: List<GivenUse>, profile: DifficultyProfile): List<CheckResult> {
        val n = grid.cellCount
        val boxOf = { cell: Int -> grid.regionKey(cell) }
        val out = mutableListOf<CheckResult>()

        // A beat that places nothing but refutes a candidate is progress, not idle; at most
        // profile.maxRefutationRun of them in a row stay free.
        fun refutationOnly(beat: Beat) = beat.placements.isEmpty() && beat.steps.any { it.depth > 0 }

        // 3 break-in
        val firstPlacing = log.beats.firstOrNull { it.placements.isNotEmpty() }
        var effective = 0
        run {
            var free = 0
            for (beat in log.beats) {
                if (refutationOnly(beat)) { free++; if (free <= profile.maxRefutationRun) continue } else free = 0
                effective++
                if (beat === firstPlacing) break
            }
        }
        out += when {
            firstPlacing == null -> CheckResult(3, NAMES[2], false, reason = "break-in: nothing placed")
            effective > profile.breakInBeat -> CheckResult(3, NAMES[2], false, reason = "break-in: late", detail = "first placement in beat ${firstPlacing.index}")
            firstPlacing.placements.size < profile.breakInMin -> CheckResult(3, NAMES[2], false, reason = "break-in: too few digits", detail = "${firstPlacing.placements.size} digits in beat ${firstPlacing.index}")
            else -> {
                val cells = firstPlacing.placements.map { it.cell }.toSet()
                val boxes = cells.map(boxOf).toSet().size
                val oneClue = clueCells.any { it.containsAll(cells) }
                val inView = !log.fog || log.beats.first().visibleAtStart.containsAll(cells)
                // Placements that rest on exactly one clue or rule alone; the rest are follow-ons.
                val alone = firstPlacing.placements.mapNotNull { p -> p.sources.filter { it != Source.House }.singleOrNull() }.toSet()
                val fewClues = alone.size in 1..profile.breakInClues
                val digits = firstPlacing.placements.size
                val earned = if (profile.breakInTechniqueCost > 0) breakInTechnique(log, profile) else null
                when {
                    !inView -> CheckResult(3, NAMES[2], false, reason = "break-in: outside the start view")
                    digits > profile.breakInMax && !fewClues -> CheckResult(3, NAMES[2], false, reason = "break-in: too many digits", detail = "${digits} digits from ${alone.size} clues alone in beat ${firstPlacing.index}")
                    boxes > profile.breakInBoxes && !oneClue && !fewClues -> CheckResult(3, NAMES[2], false, reason = "break-in: spread out", detail = "${boxes} boxes")
                    profile.breakInTechniqueCost > 0 && earned == null -> CheckResult(3, NAMES[2], false, reason = "break-in: trivial", detail = "no step of cost " + profile.breakInTechniqueCost + " or two-source elimination by the first placement")
                    earned != null -> CheckResult(3, NAMES[2], true, detail = "via " + earned)
                    else -> CheckResult(3, NAMES[2], true)
                }
            }
        }

        // 4 flow
        val flood = (profile.floodShare * n).toInt()
        val cleanup = ceil(profile.cleanupShare * n).toInt()
        var filled = log.board.count { it != EMPTY } - log.beats.sumOf { it.placements.size }
        var idle = 0
        var refuting = 0
        var flow: CheckResult? = null
        for (beat in log.beats) {
            val placed = beat.placements.size
            refuting = if (refutationOnly(beat)) refuting + 1 else 0
            idle = if (placed == 0 && refuting == 0) idle + 1 else 0
            if (flow == null && refuting > profile.maxRefutationRun) flow = CheckResult(4, NAMES[3], false, reason = "flow: stall", detail = "${refuting} refutation-only beats in a row ending at beat ${beat.index}")
            if (flow == null && idle > profile.maxStall) flow = CheckResult(4, NAMES[3], false, reason = "flow: stall", detail = "beats ${beat.index - idle + 1}-${beat.index} place nothing")
            if (flow == null && placed > flood && filled < cleanup) flow = CheckResult(4, NAMES[3], false, reason = "flow: flood", detail = "beat ${beat.index} places $placed digits with $filled filled")
            filled += placed
        }
        out += flow ?: CheckResult(4, NAMES[3], true)

        // 5 hogging
        var run = 0
        var runBox: Int? = null
        var hog: CheckResult? = null
        for (beat in log.beats) {
            val boxes = beat.placements.map { boxOf(it.cell) }.toSet()
            if (boxes.size == 1 && boxes.single() == runBox) run++ else { run = if (boxes.size == 1) 1 else 0; runBox = boxes.singleOrNull() }
            if (hog == null && run > profile.maxBoxRun) hog = CheckResult(5, NAMES[4], false, reason = "hogging: box run", detail = "$run beats in one box ending at beat ${beat.index}")
        }
        val placements = log.beats.flatMap { it.placements }
        val half = placements.take(ceil(placements.size / 2.0).toInt())
        val top = half.groupingBy { boxOf(it.cell) }.eachCount().maxByOrNull { it.value }
        if (hog == null && top != null && half.size >= 3 && top.value > half.size * profile.maxBoxShare)
            hog = CheckResult(5, NAMES[4], false, reason = "hogging: box share", detail = "${top.value} of the first ${half.size} placements in one box")
        out += hog ?: CheckResult(5, NAMES[4], true)

        // 6 aha
        out += if (log.aha.size >= profile.minAha) CheckResult(6, NAMES[5], true, detail = "${log.aha.size} aha steps") else CheckResult(6, NAMES[5], false, reason = "aha: none")

        // 7 band
        val band = profile.band(log.fog)
        out += when {
            log.rounds in band -> CheckResult(7, NAMES[6], true)
            log.rounds < band.first -> CheckResult(7, NAMES[6], false, reason = "band: too short", detail = "${log.rounds} rounds")
            else -> CheckResult(7, NAMES[6], false, reason = "band: too long", detail = "${log.rounds} rounds")
        }

        // 8 given lateness
        val late = givens.filter { (it.lateness ?: 0.0) > profile.latenessCeiling }
        out += if (late.isEmpty()) CheckResult(8, NAMES[7], true)
        else CheckResult(8, NAMES[7], false, reason = "given lateness: over ceiling", detail = late.joinToString(", ") { g -> "${g.address} first used beat ${g.firstUseBeat} of ${log.beats.size}" })
        return out
    }

    /** Builder cost of one given: base plus a charge that grows the later its first use comes after it is visible. */
    fun givenCost(firstUseBeat: Int, visibleBeat: Int, fog: Boolean, profile: DifficultyProfile = Difficulty.Easy): Double {
        val expected = if (fog) profile.expectedBeatsFog else profile.expectedBeatsPlain
        return profile.givenBaseCost + profile.latenessCost * maxOf(0, firstUseBeat - visibleBeat) / expected
    }

    /**
     * Removes decoration: clue items no step uses, then items (clues by fewest logged
     * steps, then givens in cell order) whose removal leaves the puzzle solved within
     * the band. Returns the puzzle with split constraints and the removed item ids.
     */
    fun prune(puzzle: Puzzle, profile: DifficultyProfile = Difficulty.Easy): PruneResult {
        val NO_AHA = profile.solverOptions().copy(aha = false)
        val grid = puzzle.load().grid
        var parts = SpecSplitter.split(puzzle.constraints)
        val givens = IntArray(grid.cellCount) { EMPTY }
        for ((address, digit) in puzzle.givens) givens[grid.indexOf(address)] = digit
        val removed = mutableListOf<String>()
        var log = TracedSolver.solveParts(puzzle, parts, givens, NO_AHA)
        require(log.solved) { "cannot prune an unsolved puzzle" }
        val band = profile.band(log.fog).last
        val used = log.beats.flatMap { b -> b.steps.flatMap { it.sources } }.toSet()
        parts.filter { it.source is Source.Clue && it.source !in used }.forEach { removed += (it.source as Source.Clue).id }
        parts = parts.filter { it.source !is Source.Clue || it.source in used }
        log = TracedSolver.solveParts(puzzle, parts, givens, NO_AHA)
        val stepCount = log.beats.flatMap { it.steps }.flatMap { it.sources }.groupingBy { it }.eachCount()
        val clueOrder = parts.withIndex().filter { it.value.source is Source.Clue }.sortedWith(compareBy({ stepCount[it.value.source] ?: 0 }, { it.index })).map { it.value }
        for (part in clueOrder) {
            val trial = parts - part
            val result = TracedSolver.solveParts(puzzle, trial, givens, NO_AHA)
            if (result.solved && result.rounds <= band) { parts = trial; removed += (part.source as Source.Clue).id }
        }
        for (cell in givens.indices.filter { givens[it] != EMPTY }) {
            val trial = givens.copyOf().also { it[cell] = EMPTY }
            val result = TracedSolver.solveParts(puzzle, parts, trial, NO_AHA)
            if (result.solved && result.rounds <= band) { givens[cell] = EMPTY; removed += grid.cellOf(cell).toAddress() }
        }
        val kept = givens.indices.filter { givens[it] != EMPTY }.associate { grid.cellOf(it).toAddress() to givens[it] }
        return PruneResult(puzzle.copy(constraints = parts.map { it.spec }, givens = kept), removed)
    }
}

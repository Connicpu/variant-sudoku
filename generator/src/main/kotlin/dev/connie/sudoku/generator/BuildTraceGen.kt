package dev.connie.sudoku.generator

import dev.connie.sudoku.engine.load
import dev.connie.sudoku.model.ArrowFeature
import dev.connie.sudoku.model.BuildTrace
import dev.connie.sudoku.model.CageFeature
import dev.connie.sudoku.model.ConstraintSpec
import dev.connie.sudoku.model.EMPTY
import dev.connie.sudoku.model.EdgeFeature
import dev.connie.sudoku.model.Feature
import dev.connie.sudoku.model.LineFeature
import dev.connie.sudoku.model.Puzzle
import dev.connie.sudoku.model.ShapeFeature
import dev.connie.sudoku.model.TraceArrow
import dev.connie.sudoku.model.TraceBeat
import dev.connie.sudoku.model.TraceClue
import dev.connie.sudoku.model.TraceMarks
import dev.connie.sudoku.model.TraceStep
import dev.connie.sudoku.replay.snapshotPuzzle
import dev.connie.sudoku.rules.ConstraintRegistry
import dev.connie.sudoku.state.visibleFog

/**
 * Builds a [BuildTrace] for a finished designed puzzle. Clues and givens are
 * introduced in [order] when that list is given (the builder's add order after
 * pruning); otherwise they follow first use in the finished solve.
 */
object BuildTraceGen {
    private val KEEP_ELIMINATION = setOf(
        Technique.HIDDEN_SINGLE, Technique.NAKED_PAIR, Technique.HIDDEN_PAIR,
        Technique.POINTING, Technique.CLAIMING, Technique.CLUE_POINTING, Technique.INNIES,
        Technique.ONE_STEP_CONTRADICTION, Technique.TWO_STEP_CONTRADICTION,
    )
    private const val ELIMINATION_CAP = 8

    fun attach(puzzle: Puzzle, order: List<String>? = null): Puzzle =
        puzzle.copy(buildTrace = generate(puzzle, order))

    fun generate(puzzle: Puzzle, order: List<String>? = null): BuildTrace {
        val loaded = puzzle.load()
        val grid = loaded.grid
        val clues = items(puzzle)
        val sequence = sequence(puzzle, clues, order)
        val beats = mutableListOf<TraceBeat>()
        val added = LinkedHashSet<String>()
        val seenPlace = HashSet<Int>()
        val replayFilled = HashSet<Int>()
        val replayValues = IntArray(grid.cellCount) { EMPTY }
        var previousVisible = visibility(puzzle, emptyBoard(puzzle))
        val byId = clues.associateBy { it.id }
        if (puzzle.fog != null) {
            val window = TraceClue("fog-window", "fog-window", puzzle.fog!!.lights)
            beats += TraceBeat(
                index = 1,
                caption = "The opening window is cleared.",
                added = listOf(window.id),
                reveals = puzzle.fog!!.lights,
            )
            added += window.id
        }
        var beatIndex = beats.size
        var lastLog: SolveLog? = null
        var lastFilled = 0
        val seenElim = HashSet<String>()
        for (id in sequence) {
            val clue = byId[id] ?: continue
            if (lastLog != null && !lastLog.solved && replayFilled.size < grid.cellCount) {
                beatIndex++
                val placed = added.mapNotNull { byId[it] }.filter { it.kind != "given" && it.kind != "fog-window" }
                beats += stuckBeat(puzzle, lastLog, beatIndex, lastFilled, placed)
            }
            val alreadySolved = replayFilled.size >= grid.cellCount
            added += id
            beatIndex++
            val partial = snapshotPuzzle(puzzle, BuildTrace(fog = puzzle.fog != null, clues = clues + fogClue(puzzle), beats = emptyList()), added)
            if (clue.kind == "given") {
                for (address in clue.cells) {
                    val cell = grid.indexOf(address)
                    val digit = clue.digit ?: partial.givens[address] ?: EMPTY
                    if (digit != EMPTY) {
                        replayFilled += cell
                        replayValues[cell] = digit
                        seenPlace += cell
                    }
                }
            }
            val steps = mutableListOf<TraceStep>()
            if (!alreadySolved && replayFilled.size < grid.cellCount) {
                val start = IntArray(grid.cellCount) { EMPTY }
                for ((address, digit) in partial.givens) start[grid.indexOf(address)] = digit
                val log = TracedSolver.solveParts(
                    partial.copy(solution = puzzle.solution),
                    SpecSplitter.split(partial.constraints),
                    start,
                    Difficulty.DesignedEasy.solverOptions(),
                )
                lastLog = log
                val values = start.toMutableList()
                val candidates = CandidateBoard(puzzle, values)
                val ahaCells = log.aha.map { it.cell to it.round }.toSet()
                val newPlaces = log.beats.flatMap { it.placements }.map { it.cell }.filter { it !in replayFilled && seenPlace.add(it) }.toSet()
                var shownEliminations = 0
                for (solveBeat in log.beats) {
                    for (step in solveBeat.steps) {
                        if (step.kind == StepKind.Elimination) {
                            val before = candidates.snapshot(step.cell)
                            candidates.eliminate(step.cell, step.digits)
                            if (step.cell in replayFilled || values[step.cell] != EMPTY) continue
                            val key = step.cell.toString() + ":" + step.digits.sorted().joinToString(",")
                            if (seenElim.add(key) && showElimination(step, ahaCells, newPlaces, shownEliminations)) {
                                shownEliminations++
                                steps += paint(partial, values, candidates, step, ahaCells, byId, before)
                            }
                        } else {
                            val before = candidates.snapshot(step.cell)
                            val digit = step.digits.single()
                            if (step.cell in newPlaces) {
                                steps += paint(partial, values, candidates, step, ahaCells, byId, before)
                                replayFilled += step.cell
                                replayValues[step.cell] = digit
                            }
                            values[step.cell] = digit
                            candidates.place(step.cell, digit)
                        }
                    }
                }
            } else {
                lastLog = null
            }
            val nowVisible = visibility(partial, replayValues.toList())
            val lifted = nowVisible.indices.filter { nowVisible[it] && !previousVisible.getOrElse(it) { false } }.map { grid.cellOf(it).toAddress() }
            previousVisible = nowVisible
            if (lifted.isNotEmpty()) {
                steps += TraceStep(
                    kind = "reveal",
                    caption = "Fog lifts from ${lifted.size} cell${if (lifted.size == 1) "" else "s"}.",
                    considered = lifted,
                    reveals = lifted,
                )
            }
            beats += TraceBeat(
                index = beatIndex,
                caption = captionFor(clue),
                added = listOf(id),
                reveals = lifted,
                steps = steps,
            )
            lastFilled = replayFilled.size
        }
        val all = clues + fogClue(puzzle)
        return BuildTrace(fog = puzzle.fog != null, clues = all, beats = beats)
    }

    fun items(puzzle: Puzzle): List<TraceClue> {
        val out = mutableListOf<TraceClue>()
        SpecSplitter.split(puzzle.constraints).forEach { part ->
            val source = part.source
            if (source !is Source.Clue) return@forEach
            out += TraceClue(source.id, kindOf(part.spec), part.cells.toList())
        }
        for ((address, digit) in puzzle.givens.entries.sortedBy { it.key }) {
            out += TraceClue("given:$address", "given", listOf(address), digit)
        }
        return out
    }

    fun builderOrder(puzzle: Puzzle, clues: List<Clue>, givens: Map<Int, Int>): List<String> {
        val items = items(puzzle)
        val ids = mutableListOf<String>()
        val remaining = items.toMutableList()
        for (clue in clues) {
            val cells = clue.cells.map { puzzle.load().grid.cellOf(it).toAddress() }.toSet()
            val match = remaining.firstOrNull { it.kind != "given" && it.cells.toSet() == cells }
                ?: remaining.firstOrNull { it.kind != "given" && cells.all { c -> c in it.cells } }
            if (match != null) {
                ids += match.id
                remaining.remove(match)
            }
        }
        val grid = puzzle.load().grid
        for (cell in givens.keys) {
            val id = "given:" + grid.cellOf(cell).toAddress()
            if (remaining.any { it.id == id }) {
                ids += id
                remaining.removeAll { it.id == id }
            }
        }
        ids += remaining.map { it.id }
        return ids
    }

    private fun sequence(puzzle: Puzzle, clues: List<TraceClue>, order: List<String>?): List<String> {
        if (order != null) {
            val known = clues.map { it.id }.toSet()
            return order.filter { it in known } + clues.map { it.id }.filter { it !in order }
        }
        val loaded = puzzle.load()
        val start = IntArray(loaded.grid.cellCount) { EMPTY }.also { loaded.givenValues.copyInto(it) }
        val log = TracedSolver.solveParts(puzzle, SpecSplitter.split(puzzle.constraints), start, Difficulty.DesignedEasy.solverOptions())
        val first = LinkedHashMap<String, Int>()
        for (beat in log.beats) {
            for (step in beat.steps) {
                for (source in step.sources) {
                    if (source is Source.Clue) first.putIfAbsent(source.id, beat.index)
                }
            }
        }
        val givensFirst = puzzle.givens.keys.associate { address ->
            val cell = loaded.grid.indexOf(address)
            val used = log.beats.firstOrNull { beat ->
                beat.steps.any { step ->
                    cell in consideredHint(puzzle, step) || step.cell == cell
                }
            }?.index
            "given:$address" to (used ?: log.firstVisibleBeat[cell] ?: Int.MAX_VALUE)
        }
        val clueOrder = clues.filter { it.kind != "given" }.sortedWith(
            compareBy<TraceClue> { first[it.id] ?: Int.MAX_VALUE }.thenBy { it.id },
        )
        val givenOrder = clues.filter { it.kind == "given" }.sortedWith(
            compareBy<TraceClue> { givensFirst[it.id] ?: Int.MAX_VALUE }.thenBy { it.id },
        )
        return (clueOrder + givenOrder).map { it.id }
    }

    private fun consideredHint(puzzle: Puzzle, step: Step): Set<Int> {
        val grid = puzzle.load().grid
        val cells = mutableSetOf(step.cell)
        val at = grid.cellOf(step.cell)
        cells += grid.row(at.row)
        cells += grid.column(at.col)
        return cells
    }

    private fun stuckBeat(puzzle: Puzzle, log: SolveLog, index: Int, filled: Int, placed: List<TraceClue>): TraceBeat {
        val grid = puzzle.load().grid
        val emptyCount = (puzzle.cellCount - filled).coerceAtLeast(0)
        val empty = (0 until puzzle.cellCount).filter { cell ->
            log.stall?.values?.getOrNull(cell).let { it == null || it == EMPTY }
        }.ifEmpty { (0 until puzzle.cellCount).toList() }
        val clueCells = placed.flatMap { clue ->
            clue.cells.mapNotNull { runCatching { grid.indexOf(it) }.getOrNull() }
        }.toSet()
        val narrowed = empty.filter { cell ->
            val count = log.stall?.candidates?.getOrNull(cell)?.let { java.lang.Long.bitCount(it) } ?: 9
            count in 1 until puzzle.digits.size
        }
        val frontier = (narrowed.filter { it in clueCells } + narrowed + empty.filter { it in clueCells })
            .distinct()
            .take(12)
            .ifEmpty { empty.filter { it in clueCells }.take(12) }
        val marks = frontier.mapNotNull { cell ->
            val mask = log.stall?.candidates?.getOrNull(cell) ?: return@mapNotNull null
            TraceMarks(grid.cellOf(cell).toAddress(), digitsOf(puzzle, mask))
        }
        val caption = if (emptyCount == 0) {
            "The solver has filled every cell it can."
        } else {
            "The solver is stuck: $emptyCount cell${if (emptyCount == 1) "" else "s"} still empty, so the next clue is needed."
        }
        return TraceBeat(
            index = index,
            caption = caption,
            steps = listOf(
                TraceStep(
                    kind = "stuck",
                    caption = caption,
                    considered = frontier.map { grid.cellOf(it).toAddress() },
                    marks = marks,
                ),
            ),
        )
    }

    private fun showElimination(step: Step, ahaCells: Set<Pair<Int, Int>>, placing: Set<Int>, shown: Int): Boolean {
        if (step.cell to step.round in ahaCells) return true
        if (step.technique in KEEP_ELIMINATION || step.depth > 0) return shown < ELIMINATION_CAP + 4
        if (step.cell in placing && shown < ELIMINATION_CAP) return true
        return false
    }

    private fun paint(
        puzzle: Puzzle,
        values: List<Int>,
        candidates: CandidateBoard,
        step: Step,
        ahaCells: Set<Pair<Int, Int>>,
        clues: Map<String, TraceClue>,
        before: List<Int>,
    ): TraceStep {
        val grid = puzzle.load().grid
        val target = step.cell
        val labels = labelMap(puzzle, clues)
        val considered = considered(puzzle, values, step)
        val arrows = considered.filter { it != target }.take(8).map { TraceArrow(grid.cellOf(it).toAddress(), grid.cellOf(target).toAddress()) }
        val aha = step.cell to step.round in ahaCells || step.sources.count { it != Source.House } >= 2
        val kind = when {
            step.kind == StepKind.Placement -> "place"
            aha -> "aha"
            else -> "eliminate"
        }
        val corners = boxCornerMarks(puzzle, values, candidates, step, considered)
        val boxHidden = step.technique == Technique.HIDDEN_SINGLE && corners.isNotEmpty()
        val marks = considered.mapNotNull { cell ->
            if (boxHidden && cell == target) return@mapNotNull null
            if (step.kind == StepKind.Placement && cell == target) return@mapNotNull null
            if (values[cell] != EMPTY && cell != target) return@mapNotNull null
            val digits = if (cell == target && step.kind == StepKind.Elimination) before else candidates.snapshot(cell)
            if (digits.isEmpty()) return@mapNotNull null
            TraceMarks(grid.cellOf(cell).toAddress(), digits)
        } + corners
        return TraceStep(
            kind = kind,
            cell = grid.cellOf(target).toAddress(),
            digit = if (step.kind == StepKind.Placement) step.digits.single() else null,
            digits = if (step.kind == StepKind.Elimination) step.digits else emptyList(),
            technique = step.technique,
            sources = step.sources.map { sourceLabel(it, labels) }.sorted(),
            considered = considered.map { grid.cellOf(it).toAddress() },
            arrows = arrows,
            aha = aha,
            caption = stepCaption(puzzle, step, aha, labels, before),
            marks = marks,
            struck = if (step.kind == StepKind.Elimination) step.digits else emptyList(),
        )
    }

    /** Corner marks for box-level logic: the cells in the box where the digit can still go. */
    private fun boxCornerMarks(
        puzzle: Puzzle,
        values: List<Int>,
        candidates: CandidateBoard,
        step: Step,
        considered: List<Int>,
    ): List<TraceMarks> {
        val grid = puzzle.load().grid
        val boxes = grid.boxes ?: return emptyList()
        val boxLevel = step.technique == Technique.POINTING || step.technique == Technique.CLAIMING ||
            step.technique == Technique.CLUE_POINTING || step.technique == Technique.HIDDEN_SINGLE
        if (!boxLevel) return emptyList()
        val digit = when {
            step.kind == StepKind.Placement -> step.digits.singleOrNull()
            step.kind == StepKind.Elimination && step.technique == Technique.HIDDEN_SINGLE ->
                candidates.snapshot(step.cell).singleOrNull() ?: step.digits.singleOrNull()
            step.kind == StepKind.Elimination -> step.digits.singleOrNull() ?: step.digits.firstOrNull()
            else -> null
        } ?: return emptyList()
        fun holds(cell: Int) = values[cell] == EMPTY && (digit in candidates.snapshot(cell) || cell == step.cell && digit in step.digits)
        val box = when (step.technique) {
            Technique.POINTING, Technique.CLUE_POINTING -> boxes.firstOrNull { box ->
                val spots = box.filter(::holds)
                step.cell !in box && spots.isNotEmpty() &&
                    spots.all { grid.cellOf(it).row == grid.cellOf(step.cell).row || grid.cellOf(it).col == grid.cellOf(step.cell).col }
            }
            else -> boxes.firstOrNull { step.cell in it }
        } ?: return emptyList()
        if (step.technique == Technique.HIDDEN_SINGLE) {
            val row = grid.row(grid.cellOf(step.cell).row)
            val col = grid.column(grid.cellOf(step.cell).col)
            fun spots(cells: List<Int>) = cells.count { cell ->
                values[cell] == EMPTY && (digit in candidates.snapshot(cell) || cell == step.cell)
            }
            // Corner marks only when the box is what forces the digit, not the row or column.
            if (spots(box) > 3 || spots(row) <= 1 || spots(col) <= 1) return emptyList()
        }
        return box.mapNotNull { cell ->
            if (values[cell] != EMPTY) return@mapNotNull null
            if (!holds(cell) && digit !in candidates.snapshot(cell)) return@mapNotNull null
            TraceMarks(grid.cellOf(cell).toAddress(), listOf(digit), style = "corner")
        }
    }

    private fun considered(puzzle: Puzzle, values: List<Int>, step: Step): List<Int> {
        val loaded = puzzle.load()
        val grid = loaded.grid
        val target = step.cell
        val cells = LinkedHashSet<Int>()
        cells += target
        val parts = SpecSplitter.split(puzzle.constraints)
        for (source in step.sources) {
            when (source) {
                Source.House -> {
                    val row = grid.cellOf(target).row
                    val col = grid.cellOf(target).col
                    (grid.row(row) + grid.column(col)).filter { values[it] != EMPTY }.forEach { cells += it }
                    grid.boxes?.firstOrNull { target in it }?.filter { values[it] != EMPTY }?.forEach { cells += it }
                }
                is Source.Global -> {
                    val peers = when (source.rule) {
                        "anti-knight" -> grid.knight(target)
                        "anti-king" -> grid.king(target)
                        else -> emptyList()
                    }
                    peers.filter { values[it] != EMPTY }.forEach { cells += it }
                    if (cells.size == 1) peers.take(4).forEach { cells += it }
                }
                is Source.Clue -> {
                    val part = parts.firstOrNull { it.source == source }
                    part?.cells?.mapNotNull { runCatching { grid.indexOf(it) }.getOrNull() }?.forEach { cells += it }
                }
            }
        }
        if (step.kind == StepKind.Placement) {
            val digit = step.digits.single()
            grid.knight(target).filter { values[it] == digit }.forEach { cells += it }
            grid.king(target).filter { values[it] == digit }.forEach { cells += it }
        }
        return cells.toList()
    }

    private fun captionFor(clue: TraceClue): String = when (clue.kind) {
        "given" -> "A given ${clue.digit} appears in ${clue.cells.single()}."
        "thermometer" -> "A thermometer is drawn through ${clue.cells.joinToString(" → ")}."
        "arrow" -> "An arrow is drawn through ${clue.cells.joinToString(" → ")}."
        "killer" -> "A killer cage is drawn on ${clue.cells.joinToString(", ")}."
        "kropki" -> "A kropki dot is drawn between ${clue.cells.joinToString(" and ")}."
        "xv" -> "An XV mark is drawn between ${clue.cells.joinToString(" and ")}."
        "fog-window" -> "The opening window is cleared."
        else -> "A ${clue.kind.replace('-', ' ')} clue is drawn on ${clue.cells.joinToString(", ")}."
    }

    private fun stepCaption(puzzle: Puzzle, step: Step, aha: Boolean, clues: Map<String, TraceClue>, before: List<Int>): String {
        val address = puzzle.load().grid.cellOf(step.cell).toAddress()
        val sources = step.sources.filter { it != Source.House }.joinToString(" and ") { sourceLabel(it, clues) }.ifEmpty { "the houses" }
        val technique = techniqueLabel(step.technique)
        return when {
            step.kind == StepKind.Placement && aha ->
                "Aha: $sources together leave only ${step.digits.single()} in $address."
            step.kind == StepKind.Placement ->
                "${placementSubject(step, clues)} ${step.digits.single()} in $address."
            aha ->
                "Aha: $sources together rule ${digitPhrase(step.digits)} out of $address, leaving ${digitPhrase(before.filter { it !in step.digits }).ifEmpty { "no candidate" }}."
            step.depth > 0 ->
                "A guess of ${step.digits.single()} in $address breaks $sources, so that digit is removed."
            else ->
                "${eliminationLead(step, clues, technique, sources)} ${digitPhrase(step.digits)} from $address, leaving ${digitPhrase(before.filter { it !in step.digits }).ifEmpty { "no candidate" }}."
        }
    }

    private fun placementSubject(step: Step, clues: Map<String, TraceClue>): String {
        val named = step.sources.filter { it != Source.House }
        return when {
            named.isEmpty() -> "House logic places"
            named.size == 1 -> "${sourceLabel(named.single(), clues).replaceFirstChar { it.uppercase() }} places"
            else -> named.joinToString(" and ") { sourceLabel(it, clues) }.replaceFirstChar { it.uppercase() } + " place"
        }
    }

    private fun eliminationLead(step: Step, clues: Map<String, TraceClue>, technique: String, sources: String): String {
        val named = step.sources.filter { it != Source.House }
        val clueOnly = named.singleOrNull() as? Source.Clue
        val clueName = clueOnly?.let { sourceLabel(it, clues) }
        return when {
            clueOnly != null && (step.technique !in KEEP_ELIMINATION || technique.contains(clueName!!.removePrefix("the "), ignoreCase = true)) ->
                "${clueName!!.replaceFirstChar { it.uppercase() }} removes"
            named.isEmpty() -> "$technique removes"
            else -> "$technique from $sources removes"
        }
    }

    private fun digitPhrase(digits: List<Int>): String {
        if (digits.isEmpty()) return ""
        val sorted = digits.distinct().sorted()
        return if (sorted.size >= 3 && sorted == (sorted.first()..sorted.last()).toList()) "${sorted.first()}–${sorted.last()}"
        else sorted.joinToString(", ")
    }

    /** Maps each split clue id on [puzzle] to the original clue, by cells rather than by reindexed id. */
    private fun labelMap(puzzle: Puzzle, clues: Map<String, TraceClue>): Map<String, TraceClue> {
        val byCells = clues.values.filter { it.kind != "given" && it.kind != "fog-window" }.associateBy { it.cells.toSet() }
        val out = HashMap<String, TraceClue>()
        for (part in SpecSplitter.split(puzzle.constraints)) {
            val source = part.source as? Source.Clue ?: continue
            val match = byCells[part.cells] ?: clues.values.firstOrNull { clue ->
                clue.kind != "given" && part.cells.isNotEmpty() && part.cells.all { it in clue.cells }
            }
            if (match != null) out[source.id] = match
        }
        return out
    }

    private fun sourceLabel(source: Source, clues: Map<String, TraceClue>): String = when (source) {
        Source.House -> "the houses"
        is Source.Global -> source.rule.replace('-', ' ')
        is Source.Clue -> when (clues[source.id]?.kind) {
            "thermometer" -> "the thermometer"
            "arrow" -> "the arrow"
            "killer" -> "the cage"
            "kropki" -> "the kropki dot"
            "xv" -> "the XV mark"
            else -> "the clue"
        }
    }

    private fun techniqueLabel(technique: String): String = when (technique) {
        Technique.SEES -> "Seeing a placed digit"
        Technique.HIDDEN_SINGLE -> "A hidden single"
        Technique.NAKED_PAIR -> "A naked pair"
        Technique.HIDDEN_PAIR -> "A hidden pair"
        Technique.POINTING -> "Pointing"
        Technique.CLAIMING -> "Claiming"
        Technique.CLUE_POINTING -> "Clue pointing"
        Technique.INNIES -> "The 45 rule"
        Technique.ONE_STEP_CONTRADICTION -> "A one-step contradiction"
        Technique.TWO_STEP_CONTRADICTION -> "A two-step contradiction"
        Technique.NAKED_SINGLE -> "A naked single"
        else -> technique.replace('-', ' ').replaceFirstChar { it.uppercase() }.ifEmpty { "A deduction" }
    }

    private fun kindOf(spec: ConstraintSpec): String = ConstraintRegistry.typeName(spec)

    private fun fogClue(puzzle: Puzzle): List<TraceClue> =
        if (puzzle.fog == null) emptyList() else listOf(TraceClue("fog-window", "fog-window", puzzle.fog!!.lights))

    private fun emptyBoard(puzzle: Puzzle) = List(puzzle.cellCount) { EMPTY }

    private fun visibility(puzzle: Puzzle, values: List<Int>): List<Boolean> {
        if (puzzle.fog == null) return List(puzzle.cellCount) { true }
        return visibleFog(puzzle, puzzle.load().grid, values)
    }

    private fun digitsOf(puzzle: Puzzle, mask: Long): List<Int> =
        puzzle.load().grid.codec.digitsIn(mask)

    fun featureCells(feature: Feature): Set<String>? = when (feature) {
        is LineFeature -> feature.cells.toSet()
        is ArrowFeature -> (feature.bulb + feature.lines.flatten()).toSet()
        is CageFeature -> feature.cells.toSet()
        is EdgeFeature -> feature.cells.toSet()
        is ShapeFeature -> feature.cells.toSet()
        else -> null
    }
}

/** Candidate digits still possible in each cell while a beat is replayed. */
private class CandidateBoard(puzzle: Puzzle, values: List<Int>) {
    private val digits = puzzle.digits
    private val left = Array(puzzle.cellCount) { cell ->
        if (values[cell] != EMPTY) mutableListOf(values[cell]) else digits.toMutableList()
    }

    fun snapshot(cell: Int): List<Int> = left[cell].toList()

    fun eliminate(cell: Int, digits: List<Int>) {
        left[cell].removeAll(digits.toSet())
    }

    fun place(cell: Int, digit: Int) {
        left[cell].clear()
        left[cell] += digit
    }
}

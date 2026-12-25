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
    private val HOUSES = setOf("rows", "columns", "boxes", "regions")
    private val GLOBALS = setOf(
        "anti-knight", "anti-king", "anti-bishop", "anti-queen", "negative-sum", "nonconsecutive",
        "diagonal", "disjoint-groups", "extra-region", "dutch-flat-mates", "pseudoku",
    )
    private val KEEP_ELIMINATION = setOf(
        Technique.ONE_STEP_CONTRADICTION, Technique.TWO_STEP_CONTRADICTION,
    )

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
        var previousVisible = visibility(puzzle, emptyBoard(puzzle))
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
        val byId = clues.associateBy { it.id }
        for (id in sequence) {
            val clue = byId[id] ?: continue
            added += id
            beatIndex++
            val partial = snapshotPuzzle(puzzle, BuildTrace(fog = puzzle.fog != null, clues = clues + fogClue(puzzle), beats = emptyList()), added)
            val start = IntArray(grid.cellCount) { EMPTY }
            for ((address, digit) in partial.givens) start[grid.indexOf(address)] = digit
            val log = TracedSolver.solveParts(
                partial.copy(solution = puzzle.solution),
                SpecSplitter.split(partial.constraints),
                start,
                Difficulty.DesignedEasy.solverOptions(),
            )
            val values = start.toMutableList()
            val steps = mutableListOf<TraceStep>()
            val ahaCells = log.aha.map { it.cell to it.round }.toSet()
            for (solveBeat in log.beats) {
                for (step in solveBeat.steps) {
                    if (step.kind == StepKind.Placement) {
                        if (!seenPlace.add(step.cell)) continue
                        values[step.cell] = step.digits.single()
                        steps += paint(puzzle, values, step, ahaCells, byId)
                    } else if (keepElimination(step, ahaCells)) {
                        steps += paint(puzzle, values, step, ahaCells, byId)
                    }
                }
            }
            val nowVisible = visibility(partial, values)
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
        }
        val all = clues + fogClue(puzzle)
        return BuildTrace(fog = puzzle.fog != null, clues = all, beats = beats)
    }

    fun items(puzzle: Puzzle): List<TraceClue> {
        val out = mutableListOf<TraceClue>()
        SpecSplitter.split(puzzle.constraints).forEach { part ->
            val source = part.source
            if (source !is Source.Clue) return@forEach
            val kind = kindOf(part.spec)
            out += TraceClue(source.id, kind, part.cells.toList())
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
            val beat = log.beats.firstOrNull { b -> b.placements.any { it.cell == cell } }?.index
                ?: log.firstVisibleBeat[cell]
                ?: 1
            "given:$address" to beat
        }
        return clues.sortedWith(
            compareBy<TraceClue> { clue ->
                when (clue.kind) {
                    "given" -> givensFirst[clue.id] ?: Int.MAX_VALUE
                    else -> first[clue.id] ?: Int.MAX_VALUE
                }
            }.thenBy { it.id },
        ).map { it.id }
    }

    private fun fogClue(puzzle: Puzzle): List<TraceClue> =
        if (puzzle.fog == null) emptyList() else listOf(TraceClue("fog-window", "fog-window", puzzle.fog!!.lights))

    private fun emptyBoard(puzzle: Puzzle) = List(puzzle.cellCount) { EMPTY }

    private fun visibility(puzzle: Puzzle, values: List<Int>): List<Boolean> {
        if (puzzle.fog == null) return List(puzzle.cellCount) { true }
        return visibleFog(puzzle, puzzle.load().grid, values)
    }

    private fun keepElimination(step: Step, ahaCells: Set<Pair<Int, Int>>): Boolean {
        if (step.cell to step.round in ahaCells) return true
        if (step.technique in KEEP_ELIMINATION || step.depth > 0) return true
        return false
    }

    private fun paint(puzzle: Puzzle, values: List<Int>, step: Step, ahaCells: Set<Pair<Int, Int>>, clues: Map<String, TraceClue>): TraceStep {
        val grid = puzzle.load().grid
        val target = step.cell
        val considered = considered(puzzle, values, step)
        val arrows = considered.filter { it != target }.take(8).map { TraceArrow(grid.cellOf(it).toAddress(), grid.cellOf(target).toAddress()) }
        val aha = step.cell to step.round in ahaCells || step.sources.count { it != Source.House } >= 2
        val kind = when {
            step.kind == StepKind.Placement -> "place"
            aha -> "aha"
            else -> "eliminate"
        }
        return TraceStep(
            kind = kind,
            cell = grid.cellOf(target).toAddress(),
            digit = if (step.kind == StepKind.Placement) step.digits.single() else null,
            digits = if (step.kind == StepKind.Elimination) step.digits else emptyList(),
            technique = step.technique,
            sources = step.sources.map { it.toString() }.sorted(),
            considered = considered.map { grid.cellOf(it).toAddress() },
            arrows = arrows,
            aha = aha,
            caption = stepCaption(puzzle, step, aha, clues),
        )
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
                    if (cells.size == 1) peers.forEach { cells += it }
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
        else -> "A ${clue.kind} clue is drawn on ${clue.cells.joinToString(", ")}."
    }

    private fun stepCaption(puzzle: Puzzle, step: Step, aha: Boolean, clues: Map<String, TraceClue>): String {
        val address = puzzle.load().grid.cellOf(step.cell).toAddress()
        val sources = step.sources.filter { it != Source.House }.joinToString(" and ") { sourceLabel(it, clues) }.ifEmpty { "the houses" }
        return when {
            step.kind == StepKind.Placement && aha ->
                "Aha: $sources together place ${step.digits.single()} in $address."
            step.kind == StepKind.Placement ->
                "${sources.replaceFirstChar { it.uppercase() }} ${if (step.sources.filter { it != Source.House }.size <= 1) "places" else "place"} ${step.digits.single()} in $address."
            aha ->
                "Aha: $sources together rule ${step.digits.joinToString(", ")} out of $address."
            step.depth > 0 ->
                "A guess of ${step.digits.single()} in $address breaks $sources, so that digit is removed."
            else ->
                "$sources remove ${step.digits.joinToString(", ")} from $address (${step.technique})."
        }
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
            else -> clues[source.id]?.kind ?: "the clue"
        }
    }

    private fun kindOf(spec: ConstraintSpec): String = ConstraintRegistry.typeName(spec)

    fun featureCells(feature: Feature): Set<String>? = when (feature) {
        is LineFeature -> feature.cells.toSet()
        is ArrowFeature -> (feature.bulb + feature.lines.flatten()).toSet()
        is CageFeature -> feature.cells.toSet()
        is EdgeFeature -> feature.cells.toSet()
        is ShapeFeature -> feature.cells.toSet()
        else -> null
    }
}

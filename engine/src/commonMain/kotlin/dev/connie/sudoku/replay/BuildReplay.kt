package dev.connie.sudoku.replay

import dev.connie.sudoku.engine.load
import dev.connie.sudoku.model.ArrowFeature
import dev.connie.sudoku.model.ArrowsSpec
import dev.connie.sudoku.model.BuildTrace
import dev.connie.sudoku.model.CageFeature
import dev.connie.sudoku.model.CellMarkFeature
import dev.connie.sudoku.model.ConstraintSpec
import dev.connie.sudoku.model.EMPTY
import dev.connie.sudoku.model.EdgeFeature
import dev.connie.sudoku.model.Feature
import dev.connie.sudoku.model.KillerSpec
import dev.connie.sudoku.model.KropkiSpec
import dev.connie.sudoku.model.LineFeature
import dev.connie.sudoku.model.Puzzle
import dev.connie.sudoku.model.ShapeFeature
import dev.connie.sudoku.model.ThermometerSpec
import dev.connie.sudoku.model.XvSpec
import dev.connie.sudoku.model.TraceClue
import dev.connie.sudoku.model.TraceStep
import dev.connie.sudoku.rules.ConstraintRegistry
import dev.connie.sudoku.state.PlayState
import dev.connie.sudoku.state.visibleFog

/** One paused moment of a build replay, ready to draw. */
data class ReplayFrame(
    val index: Int,
    val beat: Int,
    val step: Int,
    val caption: String,
    val puzzle: Puzzle,
    val play: PlayState,
    val considered: Set<Int>,
    val target: Int?,
    val addedCells: Set<Int>,
    val addedPath: List<Int> = emptyList(),
    val arrows: List<Pair<Int, Int>>,
    val aha: Boolean,
    val placedCell: Int?,
    val placedDigit: Int?,
    val reveal: Boolean,
    val kind: String = "open",
    val marks: Map<Int, List<Int>> = emptyMap(),
    val corners: Map<Int, List<Int>> = emptyMap(),
    val struck: List<Int> = emptyList(),
    val holdMs: Long = 900,
)

/**
 * Steps through a [BuildTrace] on [puzzle]. Frames start from the empty or
 * fog-window board, pause when the solver is stuck, introduce each clue on
 * its own, then play the deductions and the candidates they narrow.
 */
class BuildReplay(
    val puzzle: Puzzle,
    val trace: BuildTrace,
) {
    val frames: List<ReplayFrame> = buildFrames()
    val lastIndex: Int get() = (frames.size - 1).coerceAtLeast(0)

    fun frame(index: Int): ReplayFrame = frames[index.coerceIn(0, lastIndex)]

    fun next(index: Int): Int = (index + 1).coerceAtMost(lastIndex)

    fun previous(index: Int): Int = (index - 1).coerceAtLeast(0)

    private fun buildFrames(): List<ReplayFrame> {
        val grid = puzzle.load().grid
        val clues = trace.clues.associateBy { it.id }
        val added = LinkedHashSet<String>()
        val values = MutableList(grid.cellCount) { EMPTY }
        val frames = mutableListOf<ReplayFrame>()
        fun snapshot(): Puzzle = snapshotPuzzle(puzzle, trace, added)
        fun emit(
            beat: Int,
            step: Int,
            caption: String,
            considered: Set<Int> = emptySet(),
            target: Int? = null,
            addedCells: Set<Int> = emptySet(),
            addedPath: List<Int> = emptyList(),
            arrows: List<Pair<Int, Int>> = emptyList(),
            aha: Boolean = false,
            placedCell: Int? = null,
            placedDigit: Int? = null,
            reveal: Boolean = false,
            kind: String = "open",
            marks: Map<Int, List<Int>> = emptyMap(),
            corners: Map<Int, List<Int>> = emptyMap(),
            struck: List<Int> = emptyList(),
        ) {
            val body = snapshot()
            val play = playOf(body, values)
            frames += ReplayFrame(
                index = frames.size,
                beat = beat,
                step = step,
                caption = caption,
                puzzle = body,
                play = play,
                considered = considered,
                target = target,
                addedCells = addedCells,
                addedPath = addedPath,
                arrows = arrows,
                aha = aha,
                placedCell = placedCell,
                placedDigit = placedDigit,
                reveal = reveal,
                kind = kind,
                marks = marks,
                corners = corners,
                struck = struck,
                holdMs = holdFor(kind),
            )
        }
        emit(beat = 0, step = 0, caption = openingCaption(puzzle, trace), kind = "open")
        for (beat in trace.beats) {
            if (beat.added.isEmpty()) {
                var stepIndex = 0
                for (step in beat.steps) {
                    stepIndex++
                    emitStep(grid::indexOf, beat.index, stepIndex, step, beat.caption, ::emit)
                }
                if (beat.steps.isEmpty()) {
                    emit(beat = beat.index, step = 0, caption = beat.caption, kind = "stuck")
                }
                continue
            }
            val newCells = LinkedHashSet<Int>()
            val path = mutableListOf<Int>()
            val pendingGivens = mutableListOf<Pair<Int, Int>>()
            var drawingClue = false
            for (id in beat.added) {
                val clue = clues[id] ?: continue
                if (clue.kind == "given") {
                    val cell = clue.cells.singleOrNull()?.let { runCatching { grid.indexOf(it) }.getOrNull() } ?: continue
                    val digit = clue.digit ?: continue
                    pendingGivens += cell to digit
                    newCells += cell
                    path += cell
                    added += id
                    values[cell] = digit
                } else {
                    drawingClue = true
                    for (address in clue.cells) {
                        runCatching { grid.indexOf(address) }.getOrNull()?.let {
                            newCells += it
                            path += it
                        }
                    }
                }
            }
            emit(
                beat = beat.index,
                step = 0,
                caption = beat.caption,
                addedCells = newCells,
                addedPath = path,
                considered = newCells,
                placedCell = pendingGivens.singleOrNull()?.first,
                placedDigit = pendingGivens.singleOrNull()?.second,
                kind = "clue",
            )
            if (drawingClue) for (id in beat.added) added += id
            var stepIndex = 0
            for (step in beat.steps) {
                stepIndex++
                applyStep(grid.cellCount, grid::indexOf, values, step)
                emitStep(grid::indexOf, beat.index, stepIndex, step, beat.caption, ::emit)
            }
            if (beat.reveals.isNotEmpty() && beat.steps.none { it.kind == "reveal" }) {
                emit(
                    beat = beat.index,
                    step = stepIndex + 1,
                    caption = "Fog lifts from ${beat.reveals.size} cell${if (beat.reveals.size == 1) "" else "s"}.",
                    considered = beat.reveals.mapNotNull { runCatching { grid.indexOf(it) }.getOrNull() }.toSet(),
                    reveal = true,
                    kind = "reveal",
                )
            }
        }
        return frames
    }

    companion object {
        fun of(puzzle: Puzzle): BuildReplay? {
            val trace = puzzle.buildTrace ?: return null
            if (trace.beats.isEmpty()) return null
            return BuildReplay(puzzle, trace)
        }
    }
}

private fun emitStep(
    indexOf: (String) -> Int,
    beat: Int,
    stepIndex: Int,
    step: TraceStep,
    beatCaption: String,
    emit: (
        beat: Int,
        step: Int,
        caption: String,
        considered: Set<Int>,
        target: Int?,
        addedCells: Set<Int>,
        addedPath: List<Int>,
        arrows: List<Pair<Int, Int>>,
        aha: Boolean,
        placedCell: Int?,
        placedDigit: Int?,
        reveal: Boolean,
        kind: String,
        marks: Map<Int, List<Int>>,
        corners: Map<Int, List<Int>>,
        struck: List<Int>,
    ) -> Unit,
) {
    val target = step.cell.takeIf { it.isNotEmpty() }?.let { runCatching { indexOf(it) }.getOrNull() }
    val considered = step.considered.mapNotNull { runCatching { indexOf(it) }.getOrNull() }.toSet()
    val arrows = step.arrows.mapNotNull { arrow ->
        val from = runCatching { indexOf(arrow.from) }.getOrNull() ?: return@mapNotNull null
        val to = runCatching { indexOf(arrow.to) }.getOrNull() ?: return@mapNotNull null
        from to to
    }
    val marks = step.marks.filter { it.style != "corner" }.mapNotNull { mark ->
        val cell = runCatching { indexOf(mark.cell) }.getOrNull() ?: return@mapNotNull null
        cell to mark.digits
    }.toMap()
    val corners = step.marks.filter { it.style == "corner" }.mapNotNull { mark ->
        val cell = runCatching { indexOf(mark.cell) }.getOrNull() ?: return@mapNotNull null
        cell to mark.digits
    }.toMap()
    val kind = when (step.kind) {
        "place" -> "place"
        "eliminate", "aha" -> "eliminate"
        "reveal" -> "reveal"
        "stuck" -> "stuck"
        else -> step.kind
    }
    emit(
        beat,
        stepIndex,
        step.caption.ifEmpty { beatCaption },
        considered,
        target,
        emptySet(),
        emptyList(),
        arrows,
        step.aha || step.kind == "aha",
        if (step.kind == "place") target else null,
        if (step.kind == "place") step.digit else null,
        step.kind == "reveal" || step.reveals.isNotEmpty(),
        kind,
        marks,
        corners,
        step.struck.ifEmpty { step.digits },
    )
}

internal fun holdFor(kind: String): Long = when (kind) {
    "open", "stuck" -> 1500
    "clue" -> 1700
    "place" -> 1100
    "eliminate" -> 1200
    "reveal" -> 1000
    else -> 900
}

internal fun openingCaption(puzzle: Puzzle, trace: BuildTrace): String =
    if (trace.fog || puzzle.fog != null) "The grid starts under fog, with the opening window clear."
    else "The empty grid, before any clue is drawn."

internal fun playOf(puzzle: Puzzle, values: List<Int>): PlayState {
    val start = PlayState.start(puzzle)
    val loaded = puzzle.load()
    val next = values.toMutableList()
    for ((address, digit) in puzzle.givens) {
        val index = loaded.grid.indexOf(address)
        next[index] = digit
    }
    val revealed = if (puzzle.fog == null) emptyList() else visibleFog(puzzle, loaded.grid, next)
    return start.copy(values = next, revealed = revealed, timerRunning = false)
}

internal fun applyStep(
    cellCount: Int,
    indexOf: (String) -> Int,
    values: MutableList<Int>,
    step: TraceStep,
) {
    if (step.kind != "place") return
    val cell = step.cell.takeIf { it.isNotEmpty() } ?: return
    val digit = step.digit ?: return
    val index = runCatching { indexOf(cell) }.getOrNull() ?: return
    if (index in 0 until cellCount) values[index] = digit
}

/** The puzzle as it stands after the clues in [added] have been drawn. */
fun snapshotPuzzle(puzzle: Puzzle, trace: BuildTrace, added: Set<String>): Puzzle {
    val clues = trace.clues.filter { it.id in added }
    val givenClues = clues.filter { it.kind == "given" }
    val drawn = clues.filter { it.kind != "given" && it.kind != "fog-window" }
    val givens = givenClues.mapNotNull { clue ->
        val cell = clue.cells.singleOrNull() ?: return@mapNotNull null
        val digit = clue.digit ?: return@mapNotNull null
        cell to digit
    }.toMap()
    val cellSets = drawn.map { it.cells.toSet() }
    val features = puzzle.features.filter { feature -> featureKept(feature, cellSets) }
    val constraints = puzzle.constraints.mapNotNull { spec -> filterConstraint(spec, drawn) }
    return puzzle.copy(
        givens = givens,
        features = features,
        constraints = constraints,
        entered = emptyMap(),
        startingCornerMarks = emptyMap(),
        startingCenterMarks = emptyMap(),
        startingColors = emptyMap(),
        buildTrace = null,
    )
}

private fun featureKept(feature: Feature, cellSets: List<Set<String>>): Boolean {
    val cells = featureCells(feature) ?: return true
    if (cells.isEmpty()) return true
    return cellSets.any { set -> cells == set || cells.all { it in set } || set.all { it in cells } }
}

private fun featureCells(feature: Feature): Set<String>? = when (feature) {
    is LineFeature -> feature.cells.toSet()
    is ArrowFeature -> (feature.bulb + feature.lines.flatten()).toSet()
    is CageFeature -> feature.cells.toSet()
    is EdgeFeature -> feature.cells.toSet()
    is CellMarkFeature -> setOf(feature.cell)
    is ShapeFeature -> feature.cells.toSet()
    else -> null
}

private val HOUSES = setOf("rows", "columns", "boxes", "regions")
private val GLOBALS = setOf(
    "anti-knight", "anti-king", "anti-bishop", "anti-queen", "negative-sum", "nonconsecutive",
    "diagonal", "disjoint-groups", "extra-region", "dutch-flat-mates", "pseudoku",
)

private fun filterConstraint(spec: ConstraintSpec, drawn: List<TraceClue>): ConstraintSpec? {
    val type = ConstraintRegistry.typeName(spec)
    if (type in HOUSES || type in GLOBALS) return spec
    val sets = drawn.map { clue -> clue.cells.map { it.lowercase() }.toSet() }
    fun kept(cells: Collection<String>): Boolean {
        val set = cells.map { it.lowercase() }.toSet()
        return sets.any { clue -> set == clue || set.all { it in clue } || clue.all { it in set } }
    }
    return when (spec) {
        is ThermometerSpec -> spec.copy(lines = spec.lines.filter(::kept)).takeIf { it.lines.isNotEmpty() }
        is ArrowsSpec -> spec.copy(arrows = spec.arrows.filter { arrow -> kept(arrow.bulb + arrow.lines.flatten()) }).takeIf { it.arrows.isNotEmpty() }
        is KillerSpec -> spec.copy(cages = spec.cages.filter { kept(it.cells) }).takeIf { it.cages.isNotEmpty() }
        is KropkiSpec -> spec.copy(
            white = spec.white.filter { kept(it.cells) },
            black = spec.black.filter { kept(it.cells) },
        ).takeIf { it.white.isNotEmpty() || it.black.isNotEmpty() || it.negativeWhite || it.negativeBlack }
        is XvSpec -> spec.copy(
            x = spec.x.filter(::kept),
            v = spec.v.filter(::kept),
        ).takeIf { it.x.isNotEmpty() || it.v.isNotEmpty() || it.negative || it.forbiddenSums.isNotEmpty() }
        else -> {
            val cells = constraintCells(spec)
            if (cells.isEmpty() || kept(cells)) spec else null
        }
    }
}

private fun constraintCells(spec: ConstraintSpec): Set<String> {
    val text = spec.toString()
    return Regex("""r\d+c\d+""", RegexOption.IGNORE_CASE).findAll(text).map { it.value.lowercase() }.toSet()
}

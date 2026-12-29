package dev.connie.sudoku.generator

import dev.connie.sudoku.grid.Grid
import dev.connie.sudoku.model.*

/**
 * What a player can use of one clue item under fog. The app draws clues clipped to the
 * uncovered cells, so a player sees the parts of a line, cage or arrow inside uncovered
 * cells and nothing else. Each rule below uses only deductions that hold for any way the
 * covered part could continue; covered digits are never known.
 */
object PartialView {
    /** [specs] run as ordinary constraints; [arrows] are partial arrows; [whole] means the item is fully usable. */
    data class Use(val whole: Boolean = false, val specs: List<ConstraintSpec> = emptyList(), val arrows: List<Pair<Int, List<Int>>> = emptyList()) {
        val empty: Boolean get() = !whole && specs.isEmpty() && arrows.isEmpty()
    }

    private val NONE = Use()
    private val WHOLE = Use(whole = true)

    /** Maximal index ranges of consecutive positions on [line] that are uncovered. */
    fun runRanges(line: List<String>, visible: (String) -> Boolean): List<IntRange> {
        val out = mutableListOf<IntRange>()
        var start = -1
        for (i in line.indices) {
            if (visible(line[i])) {
                if (start < 0) start = i
            } else if (start >= 0) {
                out += start until i
                start = -1
            }
        }
        if (start >= 0) out += start..line.lastIndex
        return out
    }

    /** Maximal runs of consecutive positions on [line] that are uncovered (as FogCover.visibleRuns). */
    fun runs(line: List<String>, visible: (String) -> Boolean): List<List<String>> =
        runRanges(line, visible).map { line.subList(it.first, it.last + 1) }

    /**
     * What a player can use of [part] when [visible] marks the uncovered cells.
     *
     * When [fogReach] is true, a visible clue also reads the covered cells that a visible part of
     * the clue directly enters across the fog boundary (the next cell along a line or arrow shaft,
     * or an orthogonally adjacent cell of a cage). Hidden clue markers — a fogged thermo bulb,
     * arrow bulb, cage total label, or between-line endpoint — are never treated as visible, and
     * covered cells that merely touch a visible cell without a clue segment between them are never
     * reached.
     */
    fun use(
        part: SplitSpec,
        grid: Grid,
        visible: (String) -> Boolean,
        outsideCovered: Boolean,
        fogReach: Boolean = false,
    ): Use {
        val spec = part.spec
        if (part.cells.all(visible)) return WHOLE
        return when (spec) {
            // A mark sits on the edge between its two cells; the app shows it (clipped) when either is uncovered.
            is KropkiSpec -> if (part.together && part.cells.any(visible)) WHOLE else NONE
            is XvSpec -> if (part.together && part.cells.any(visible)) WHOLE else NONE
            // Outside clues are hidden only when the puzzle lists them as covered.
            is LittleKillerSpec -> if (!outsideCovered) WHOLE else NONE
            is ThermometerSpec -> {
                val line = spec.lines.single()
                val specs = mutableListOf<ConstraintSpec>()
                for (range in runRanges(line, visible)) {
                    val lo = if (fogReach && range.first > 0) range.first - 1 else range.first
                    val hi = if (fogReach && range.last < line.lastIndex) range.last + 1 else range.last
                    val run = line.subList(lo, hi + 1)
                    if (run.size < 2) continue
                    // Direction is known only when the bulb itself is uncovered; a fogged bulb is never visible.
                    if (range.first == 0) specs += ThermometerSpec(lines = listOf(run), slow = spec.slow)
                    else if (!spec.slow) specs += KillerSpec(cages = listOf(CageSpec(cells = run))) // direction unseen: still all different
                }
                Use(specs = specs)
            }
            is GermanWhisperSpec -> lineRuns(spec.lines.single(), visible, 2, fogReach) { spec.copy(id = null, lines = it) }
            is DutchWhisperSpec -> lineRuns(spec.lines.single(), visible, 2, fogReach) { spec.copy(id = null, lines = it) }
            is WhisperSpec -> lineRuns(spec.lines.single(), visible, 2, fogReach) { spec.copy(id = null, lines = it) }
            is ParityLineSpec -> lineRuns(spec.lines.single(), visible, 2, fogReach) { spec.copy(id = null, lines = it) }
            is EntropicSpec -> if (spec.lines.size == 1) lineRuns(spec.lines.single(), visible, 3, fogReach) { spec.copy(id = null, lines = it) } else NONE
            is NabnerSpec -> {
                val seen = lineCells(spec.lines.single(), visible, fogReach)
                if (seen.size >= 2) Use(specs = listOf(NabnerSpec(lines = listOf(seen)))) else NONE
            }
            is RenbanSpec -> {
                val seen = lineCells(spec.lines.single(), visible, fogReach)
                if (seen.size >= 2) Use(specs = listOf(KillerSpec(cages = listOf(CageSpec(cells = seen))))) else NONE
            }
            is BetweenSpec -> {
                val line = spec.lines.single()
                val middle = (1 until line.lastIndex).filter { i ->
                    visible(line[i]) || (fogReach && (visible(line[i - 1]) || visible(line[i + 1])))
                }.map { line[it] }
                if (line.size >= 3 && visible(line.first()) && visible(line.last()) && middle.isNotEmpty())
                    Use(specs = listOf(BetweenSpec(lines = listOf(listOf(line.first()) + middle + line.last()))))
                else NONE
            }
            is KillerSpec -> {
                val cage = spec.cages.single()
                val seen = if (!fogReach) cage.cells.filter(visible) else cageCells(cage.cells, grid, visible)
                // The total is printed in the cage's first cell in reading order; it must be truly uncovered.
                val label = cage.cells.minByOrNull { grid.indexOf(it) }
                val op = cage.op
                val bound = when {
                    cage.sum == null || label == null || !visible(label) -> null
                    op == "=" || op == "<=" -> "<="
                    op == "<" -> "<"
                    else -> null
                }
                when {
                    seen.isEmpty() -> NONE
                    bound != null -> Use(specs = listOf(KillerSpec(cages = listOf(CageSpec(cells = seen, sum = cage.sum, op = bound)), unique = spec.unique)))
                    spec.unique && seen.size >= 2 -> Use(specs = listOf(KillerSpec(cages = listOf(CageSpec(cells = seen)))))
                    else -> NONE
                }
            }
            is ArrowsSpec -> {
                val arrow = spec.arrows.single()
                val bulb = arrow.bulb.singleOrNull()
                val shaft = arrowShaft(arrow, visible, fogReach)
                if (bulb != null && visible(bulb) && shaft.isNotEmpty()) Use(arrows = listOf(grid.indexOf(bulb) to shaft.map(grid::indexOf))) else NONE
            }
            else -> NONE
        }
    }

    private fun lineRuns(line: List<String>, visible: (String) -> Boolean, min: Int, fogReach: Boolean, make: (List<List<String>>) -> ConstraintSpec): Use {
        val out = runRanges(line, visible).mapNotNull { range ->
            val lo = if (fogReach && range.first > 0) range.first - 1 else range.first
            val hi = if (fogReach && range.last < line.lastIndex) range.last + 1 else range.last
            val run = line.subList(lo, hi + 1)
            if (run.size >= min) run else null
        }
        return if (out.isEmpty()) NONE else Use(specs = listOf(make(out)))
    }

    private fun lineCells(line: List<String>, visible: (String) -> Boolean, fogReach: Boolean): List<String> =
        if (!fogReach) line.filter(visible)
        else line.filterIndexed { i, c -> visible(c) || (i > 0 && visible(line[i - 1])) || (i < line.lastIndex && visible(line[i + 1])) }

    private fun cageCells(cells: List<String>, grid: Grid, visible: (String) -> Boolean): List<String> {
        val lit = cells.filter(visible).map { grid.indexOf(it) }
        if (lit.isEmpty()) return emptyList()
        val cols = grid.cols
        fun ortho(a: Int, b: Int): Boolean {
            val dr = kotlin.math.abs(a / cols - b / cols)
            val dc = kotlin.math.abs(a % cols - b % cols)
            return dr + dc == 1
        }
        return cells.filter { c -> visible(c) || lit.any { ortho(it, grid.indexOf(c)) } }
    }

    private fun arrowShaft(arrow: ArrowSpec, visible: (String) -> Boolean, fogReach: Boolean): List<String> {
        val out = LinkedHashSet<String>()
        for (line in arrow.lines) {
            for (i in line.indices) {
                val c = line[i]
                if (c in arrow.bulb) continue
                val ok = visible(c) || (fogReach && ((i > 0 && visible(line[i - 1])) || (i < line.lastIndex && visible(line[i + 1]))))
                if (ok) out += c
            }
        }
        return out.toList()
    }
}

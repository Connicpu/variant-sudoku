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

    /** Maximal runs of consecutive positions on [line] that are uncovered (as FogCover.visibleRuns). */
    fun runs(line: List<String>, visible: (String) -> Boolean): List<List<String>> {
        val out = mutableListOf<MutableList<String>>()
        var current: MutableList<String>? = null
        for (cell in line) {
            if (visible(cell)) {
                if (current == null) { current = mutableListOf(); out += current }
                current += cell
            } else current = null
        }
        return out
    }

    fun use(part: SplitSpec, grid: Grid, visible: (String) -> Boolean, outsideCovered: Boolean): Use {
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
                for (run in runs(line, visible)) {
                    if (run.size < 2) continue
                    if (run.first() == line.first()) specs += ThermometerSpec(lines = listOf(run), slow = spec.slow)
                    else if (!spec.slow) specs += KillerSpec(cages = listOf(CageSpec(cells = run))) // direction unseen: still all different
                }
                Use(specs = specs)
            }
            is GermanWhisperSpec -> lineRuns(spec.lines.single(), visible, 2) { spec.copy(id = null, lines = it) }
            is DutchWhisperSpec -> lineRuns(spec.lines.single(), visible, 2) { spec.copy(id = null, lines = it) }
            is WhisperSpec -> lineRuns(spec.lines.single(), visible, 2) { spec.copy(id = null, lines = it) }
            is ParityLineSpec -> lineRuns(spec.lines.single(), visible, 2) { spec.copy(id = null, lines = it) }
            is EntropicSpec -> if (spec.lines.size == 1) lineRuns(spec.lines.single(), visible, 3) { spec.copy(id = null, lines = it) } else NONE
            is NabnerSpec -> {
                val seen = spec.lines.single().filter(visible)
                if (seen.size >= 2) Use(specs = listOf(NabnerSpec(lines = listOf(seen)))) else NONE
            }
            is RenbanSpec -> {
                val seen = spec.lines.single().filter(visible)
                if (seen.size >= 2) Use(specs = listOf(KillerSpec(cages = listOf(CageSpec(cells = seen))))) else NONE
            }
            is BetweenSpec -> {
                val line = spec.lines.single()
                val middle = line.drop(1).dropLast(1).filter(visible)
                if (line.size >= 3 && visible(line.first()) && visible(line.last()) && middle.isNotEmpty())
                    Use(specs = listOf(BetweenSpec(lines = listOf(listOf(line.first()) + middle + line.last()))))
                else NONE
            }
            is KillerSpec -> {
                val cage = spec.cages.single()
                val seen = cage.cells.filter(visible)
                // The total is printed in the cage's first cell in reading order.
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
                val shaft = arrow.lines.flatten().distinct().filter { it !in arrow.bulb && visible(it) }
                if (bulb != null && visible(bulb) && shaft.isNotEmpty()) Use(arrows = listOf(grid.indexOf(bulb) to shaft.map(grid::indexOf))) else NONE
            }
            else -> NONE
        }
    }

    private fun lineRuns(line: List<String>, visible: (String) -> Boolean, min: Int, make: (List<List<String>>) -> ConstraintSpec): Use {
        val runs = runs(line, visible).filter { it.size >= min }
        return if (runs.isEmpty()) NONE else Use(specs = listOf(make(runs)))
    }
}

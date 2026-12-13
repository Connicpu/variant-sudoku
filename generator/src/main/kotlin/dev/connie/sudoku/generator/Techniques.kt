package dev.connie.sudoku.generator

import dev.connie.sudoku.grid.Grid
import dev.connie.sudoku.grid.SolveState
import dev.connie.sudoku.model.EMPTY

/** Technique names recorded on solve-log steps. Clue steps carry their constraint type (e.g. "killer"). */
object Technique {
    const val SEES = "sees"
    const val NAKED_PAIR = "naked-pair"
    const val HIDDEN_SINGLE = "hidden-single"
    const val HIDDEN_PAIR = "hidden-pair"
    const val POINTING = "pointing"
    const val CLAIMING = "claiming"
    const val NAKED_SINGLE = "naked-single"
    /** The engine's own row/column/box elimination, used in Grader-compatible mode. */
    const val HOUSE = "house"
    const val PARTIAL_ARROW = "partial-arrow"
    const val CLUE_POINTING = "clue-pointing"
    const val INNIES = "innies"
    const val ONE_STEP_CONTRADICTION = "one-step-contradiction"
    const val TWO_STEP_CONTRADICTION = "two-step-contradiction"

    /** The technique name a contradiction of [depth] rounds is logged under. */
    fun contradiction(depth: Int) = if (depth <= 1) ONE_STEP_CONTRADICTION else TWO_STEP_CONTRADICTION

    /** House techniques in the order the full solver runs them each round. */
    val HOUSE_ORDER = listOf(SEES, NAKED_PAIR, HIDDEN_SINGLE, HIDDEN_PAIR, POINTING, CLAIMING)
    val EASY_HOUSE: Set<String> = HOUSE_ORDER.toSet()
    /** Clue-and-house techniques beyond each clue's own engine logic. */
    val EASY_CLUE: Set<String> = setOf(CLUE_POINTING, INNIES)
}

/**
 * Row, column and box logic split by technique so each elimination says which one it
 * used. [lines] are the rows and columns present, [boxes] the boxes or regions.
 */
class HouseLogic(private val grid: Grid, private val lines: List<List<Int>>, private val boxes: List<List<Int>>) {
    private val houses = lines + boxes
    private val size = grid.digits.size
    private val boxOf = IntArray(grid.cellCount) { -1 }.also { a -> boxes.forEachIndexed { b, cells -> cells.forEach { a[it] = b } } }

    fun runner(technique: String): (SolveState) -> Unit = when (technique) {
        Technique.SEES -> ::sees
        Technique.NAKED_PAIR -> ::nakedPairs
        Technique.HIDDEN_SINGLE -> ::hiddenSingles
        Technique.HIDDEN_PAIR -> ::hiddenPairs
        Technique.POINTING -> { s -> intersect(s, boxes, lines) }
        Technique.CLAIMING -> { s -> intersect(s, lines, boxes) }
        else -> error("unknown house technique " + technique)
    }

    private fun open(s: SolveState, cells: List<Int>) = cells.filter { s.value(it) == EMPTY }
    private fun placed(s: SolveState, cells: List<Int>, digit: Int) = cells.any { s.value(it) == digit }

    fun sees(s: SolveState) {
        for (house in houses) {
            val seen = HashMap<Int, Int>()
            for (cell in house) {
                val digit = s.value(cell)
                if (digit == EMPTY) continue
                s.keepOnly(cell, digit)
                seen.putIfAbsent(digit, cell)
            }
            for ((digit, owner) in seen) for (cell in house) if (cell != owner) s.remove(cell, digit)
        }
    }

    fun nakedPairs(s: SolveState) {
        for (house in houses) {
            val cells = open(s, house)
            for (a in cells.indices) {
                val mask = s.candidates[cells[a]]
                if (mask.countOneBits() != 2) continue
                for (b in a + 1 until cells.size) {
                    if (s.candidates[cells[b]] != mask) continue
                    for (other in cells) if (other != cells[a] && other != cells[b]) for (d in grid.codec.digitsIn(mask)) s.remove(other, d)
                }
            }
        }
    }

    fun hiddenSingles(s: SolveState) {
        for (house in houses) {
            if (house.size != size) continue
            for (digit in grid.digits) {
                if (placed(s, house, digit)) continue
                val spots = house.filter { s.value(it) == EMPTY && s.allows(it, digit) }
                if (spots.size == 1) s.keepOnly(spots.single(), digit)
            }
        }
    }

    fun hiddenPairs(s: SolveState) {
        for (house in houses) {
            if (house.size != size) continue
            val spots = grid.digits.filter { !placed(s, house, it) }
                .associateWith { d -> house.filter { s.value(it) == EMPTY && s.allows(it, d) } }
                .filterValues { it.size == 2 }
            val digits = spots.keys.toList()
            for (i in digits.indices) for (j in i + 1 until digits.size) {
                val a = digits[i]
                val b = digits[j]
                if (spots[a] != spots[b]) continue
                for (cell in spots.getValue(a)) for (d in grid.digits) if (d != a && d != b) s.remove(cell, d)
            }
        }
    }

    /** When a digit's spots in one house all lie in another house, the rest of that house loses it. */
    private fun intersect(s: SolveState, from: List<List<Int>>, to: List<List<Int>>) {
        for (house in from) {
            if (house.size != size) continue
            for (digit in grid.digits) {
                if (placed(s, house, digit)) continue
                val spots = house.filter { s.value(it) == EMPTY && s.allows(it, digit) }
                if (spots.size < 2) continue
                for (other in to) {
                    if (other.size != size || !other.containsAll(spots)) continue
                    for (cell in other) if (cell !in house) s.remove(cell, digit)
                }
            }
        }
    }
}

/**
 * The visible part of an arrow whose one-cell bulb is visible: the visible shaft cells sum
 * to at most the bulb (hidden shaft cells only add), so the bulb is at least their least
 * total and each shaft cell at most the bulb's largest digit minus the others' least.
 */
class PartialArrow(private val grid: Grid, private val bulb: Int, private val shaft: List<Int>) {
    private fun low(s: SolveState, cell: Int): Int? = grid.codec.digitsIn(s.candidates[cell]).minOrNull()
    private fun high(s: SolveState, cell: Int): Int? = grid.codec.digitsIn(s.candidates[cell]).maxOrNull()

    fun eliminate(s: SolveState) {
        val lows = shaft.map { low(s, it) ?: return }
        val least = lows.sum()
        for (d in grid.digits) if (d < least) s.remove(bulb, d)
        val top = high(s, bulb) ?: return
        shaft.forEachIndexed { i, cell ->
            val limit = top - (least - lows[i])
            for (d in grid.digits) if (d > limit) s.remove(cell, d)
        }
    }
}

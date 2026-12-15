package dev.connie.sudoku.state

import dev.connie.sudoku.model.EMPTY

/**
 * How many cells already hold [digit], givens and entries together.
 * The app passes [PlayState.shownValues], so a digit typed under fog still counts
 * and a given still under fog does not.
 */
fun placedDigitCount(values: List<Int>, digit: Int): Int {
    if (digit == EMPTY) return 0
    var count = 0
    for (value in values) if (value == digit) count++
    return count
}

/**
 * How many times each digit should be placed.
 * Counts come from the stored solution. A digit the solution never uses is
 * omitted, so it is not treated as already finished. With no solution at all,
 * every [digits] entry falls back to [fallbackRows].
 */
fun placementTargets(digits: Iterable<Int>, solution: List<Int>?, fallbackRows: Int): Map<Int, Int> {
    if (solution == null) {
        val rows = fallbackRows.coerceAtLeast(1)
        return digits.associateWith { rows }
    }
    val counts = HashMap<Int, Int>()
    for (value in solution) {
        if (value != EMPTY) counts[value] = (counts[value] ?: 0) + 1
    }
    return counts.filterValues { it > 0 }
}

/** True once [digit] has been placed as many times as [targets] asks. An unknown digit stays active. */
fun digitExhausted(values: List<Int>, digit: Int, targets: Map<Int, Int>): Boolean {
    val target = targets[digit] ?: return false
    return placedDigitCount(values, digit) >= target
}

/**
 * A letter key is complete once that letter has been placed [rows] times,
 * the same count a digit uses on a normal grid. Letters are not solution digits,
 * so the puzzle's solution does not decide this.
 */
fun letterExhausted(letters: List<Int>, letter: Int, rows: Int): Boolean {
    if (letter == EMPTY || rows <= 0) return false
    return placedDigitCount(letters, letter) >= rows
}

/**
 * Every cell that shows [letter]: the letter is placed and no digit covers it.
 * A letter kept under a digit is not showing. An empty letter matches nothing.
 */
fun cellsShowingLetter(values: List<Int>, letters: List<Int>, letter: Int): Set<Int> {
    if (letter == EMPTY) return emptySet()
    val found = LinkedHashSet<Int>()
    val count = maxOf(values.size, letters.size)
    for (index in 0 until count) {
        if ((values.getOrNull(index) ?: EMPTY) != EMPTY) continue
        if ((letters.getOrNull(index) ?: EMPTY) == letter) found += index
    }
    return found
}

/**
 * A second tap on a cell that shows a letter selects every cell showing it.
 * A digit on the cell wins, the same as a digit wins over an empty cell.
 * An empty cell stays just that cell; centre-mark highlighting is chosen by the caller.
 */
fun selectionAfterLetterDoubleTap(values: List<Int>, letters: List<Int>, cell: Int): Set<Int> {
    val digit = values.getOrNull(cell) ?: EMPTY
    if (digit != EMPTY) return selectionAfterDoubleTap(values, cell)
    val letter = letters.getOrNull(cell) ?: EMPTY
    if (letter == EMPTY) return setOf(cell)
    return cellsShowingLetter(values, letters, letter)
}

/**
 * Centre marks for a second tap on a cell with no digit and no letter.
 * Letter mode reads the letter marks. Digit mode reads the digit marks.
 * An empty list means there is nothing to highlight.
 */
fun centerMarksForDoubleTap(letterMode: Boolean, digitMarks: List<Int>, letterMarks: List<Int>): List<Int> =
    if (letterMode) letterMarks else digitMarks

/** Every cell that already holds [digit], given or entered. An empty digit matches nothing. */
fun cellsHoldingDigit(values: List<Int>, digit: Int): Set<Int> {
    if (digit == EMPTY) return emptySet()
    val found = LinkedHashSet<Int>()
    for (index in values.indices) {
        if (values[index] == digit) found += index
    }
    return found
}

/**
 * A long-press that does not drag. The cell is added to the selection, or
 * removed if it was already selected. Placed digits and empty cells both toggle.
 */
/**
 * The moment a long-press arms. The cell is in the selection immediately, so the
 * highlight appears before the finger lifts. A later drag keeps it and adds cells.
 */
fun selectionAtLongPressThreshold(current: Set<Int>, cell: Int): Set<Int> = current + cell

fun selectionAfterStationaryLongPress(current: Set<Int>, cell: Int): Set<Int> {
    val toggled = current.toMutableSet()
    if (!toggled.add(cell)) toggled.remove(cell)
    return toggled
}

/** Every cell painted with [color]. A blank colour matches nothing. */
fun cellsHoldingColor(colors: List<String?>, color: String): Set<Int> {
    if (color.isEmpty()) return emptySet()
    val found = LinkedHashSet<Int>()
    for (index in colors.indices) {
        if (colors[index] == color) found += index
    }
    return found
}

/**
 * A second tap on the same cell with no colour. A placed digit selects every
 * cell with that digit. An empty cell stays a normal tap: just that cell.
 */
fun selectionAfterDoubleTap(values: List<Int>, cell: Int): Set<Int> {
    val digit = values.getOrNull(cell) ?: EMPTY
    if (digit == EMPTY) return setOf(cell)
    return cellsHoldingDigit(values, digit)
}

/**
 * A second tap. A cell holds one colour, so that colour selects every cell
 * painted with it, ahead of a placed digit. With no colour, a placed digit
 * selects every cell with that digit. An empty uncoloured cell stays just that cell.
 */
fun selectionAfterDoubleTap(values: List<Int>, colors: List<String?>, cell: Int): Set<Int> {
    val color = colors.getOrNull(cell)?.takeIf { it.isNotEmpty() }
    if (color != null) return cellsHoldingColor(colors, color)
    return selectionAfterDoubleTap(values, cell)
}

/**
 * Cells whose center marks contain every digit in [required], including extras.
 * An empty [required] list matches nothing. Order does not matter.
 */
fun cellsWithAllCenterMarks(centerMarks: List<List<Int>>, required: Collection<Int>): Set<Int> {
    if (required.isEmpty()) return emptySet()
    val need = required.toSet()
    val found = LinkedHashSet<Int>()
    for (index in centerMarks.indices) {
        val marks = centerMarks[index]
        if (need.all { it in marks }) found += index
    }
    return found
}

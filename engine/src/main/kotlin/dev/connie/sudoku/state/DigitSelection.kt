package dev.connie.sudoku.state

import dev.connie.sudoku.model.EMPTY

/**
 * How many cells already hold [digit], givens and entries together.
 * Fog does not matter: a digit typed under fog still counts.
 */
fun placedDigitCount(values: List<Int>, digit: Int): Int {
    if (digit == EMPTY) return 0
    var count = 0
    for (value in values) if (value == digit) count++
    return count
}

/** True once [digit] has been placed [gridSize] times, the side length of the grid. */
fun digitExhausted(values: List<Int>, digit: Int, gridSize: Int): Boolean =
    gridSize > 0 && placedDigitCount(values, digit) >= gridSize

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
fun selectionAfterStationaryLongPress(current: Set<Int>, cell: Int): Set<Int> {
    val toggled = current.toMutableSet()
    if (!toggled.add(cell)) toggled.remove(cell)
    return toggled
}

/**
 * A second tap on the same cell. A placed digit selects every cell with that
 * digit. An empty cell stays a normal tap: just that cell.
 */
fun selectionAfterDoubleTap(values: List<Int>, cell: Int): Set<Int> {
    val digit = values.getOrNull(cell) ?: EMPTY
    if (digit == EMPTY) return setOf(cell)
    return cellsHoldingDigit(values, digit)
}

package dev.connie.sudoku.state

import dev.connie.sudoku.model.EMPTY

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
 * A long-press that does not drag. A placed digit selects every cell with that
 * digit. An empty cell toggles in the selection that was already there.
 */
fun selectionAfterStationaryLongPress(values: List<Int>, current: Set<Int>, cell: Int): Set<Int> {
    val digit = values.getOrNull(cell) ?: EMPTY
    if (digit != EMPTY) return cellsHoldingDigit(values, digit)
    val toggled = current.toMutableSet()
    if (!toggled.add(cell)) toggled.remove(cell)
    return toggled
}

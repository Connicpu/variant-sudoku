package dev.connie.sudoku.rules

import dev.connie.sudoku.grid.SolveState
import dev.connie.sudoku.model.EMPTY

/** Possible sums of [cells] given current candidates, allowing repeated digits. */
internal fun possibleSums(state: SolveState, cells: List<Int>): Set<Int> {
    var reach = setOf(0)
    for (cell in cells) {
        val options = options(state, cell)
        val next = HashSet<Int>(reach.size * options.size)
        for (sum in reach) {
            for (digit in options) next += sum + digit
        }
        reach = next
    }
    return reach
}

/**
 * Drops digits that cannot appear in any assignment of [cells] whose sum is in [allowed].
 * Repeats are allowed. Returns false when every assignment is impossible.
 */
internal fun retainSums(state: SolveState, cells: List<Int>, allowed: Set<Int>): Boolean {
    if (cells.isEmpty()) return 0 in allowed
    val options = cells.map { options(state, it) }
    val prefix = ArrayList<Set<Int>>(cells.size + 1)
    var reach = setOf(0)
    prefix += reach
    for (opts in options) {
        val next = HashSet<Int>()
        for (sum in reach) for (digit in opts) next += sum + digit
        reach = next
        prefix += reach
    }
    val suffix = Array(cells.size + 1) { emptySet<Int>() }
    suffix[cells.size] = setOf(0)
    for (i in cells.lastIndex downTo 0) {
        val next = HashSet<Int>()
        for (digit in options[i]) for (sum in suffix[i + 1]) next += digit + sum
        suffix[i] = next
    }
    if (reach.none { it in allowed }) return false
    for (i in cells.indices) {
        for (digit in options[i]) {
            val ok = prefix[i].any { before -> (allowed.any { target -> (target - before - digit) in suffix[i + 1] }) }
            if (!ok) state.remove(cells[i], digit)
        }
    }
    return true
}

/** Numbers formed by reading [cells] left to right as decimal digits. One cell is that digit. */
internal fun possiblePlaceValues(state: SolveState, cells: List<Int>): Set<Int> {
    var values = setOf(0)
    for (cell in cells) {
        val opts = options(state, cell)
        if (opts.isEmpty()) return emptySet()
        val next = HashSet<Int>(values.size * opts.size)
        for (value in values) {
            for (digit in opts) next += value * 10 + digit
        }
        values = next
    }
    return values
}

/**
 * Keeps digits that occur in some reading of [cells] whose value is in [allowed].
 * Returns false when no such reading exists.
 */
internal fun retainPlaceValues(state: SolveState, cells: List<Int>, allowed: Set<Int>): Boolean {
    if (cells.isEmpty()) return 0 in allowed
    val options = cells.map { options(state, it) }
    if (options.any { it.isEmpty() }) return false
    val prefix = ArrayList<Set<Int>>(cells.size + 1)
    var reach = setOf(0)
    prefix += reach
    for (opts in options) {
        val next = HashSet<Int>()
        for (value in reach) for (digit in opts) next += value * 10 + digit
        reach = next
        prefix += reach
    }
    val suffix = Array(cells.size + 1) { emptySet<Int>() }
    suffix[cells.size] = setOf(0)
    for (i in cells.lastIndex downTo 0) {
        val scale = pow10(cells.size - 1 - i)
        val next = HashSet<Int>()
        for (digit in options[i]) for (tail in suffix[i + 1]) next += digit * scale + tail
        suffix[i] = next
    }
    if (reach.none { it in allowed }) return false
    for (i in cells.indices) {
        val after = pow10(cells.size - i)
        val place = pow10(cells.size - 1 - i)
        for (digit in options[i]) {
            val ok = prefix[i].any { before ->
                val head = before * after + digit * place
                suffix[i + 1].any { tail -> head + tail in allowed }
            }
            if (!ok) state.remove(cells[i], digit)
        }
    }
    return true
}

/**
 * Digits that can appear in a combination summing to [target]. Distinct cages are
 * enumerated from the small set of digit combinations, then matched to cells.
 * A false return means the cage is impossible; candidates were wiped.
 */
internal fun retainExactDistinctSum(
    state: SolveState,
    cells: List<Int>,
    target: Int,
    distinct: Boolean,
): Boolean {
    val options = cells.map { options(state, it) }
    if (options.any { it.isEmpty() }) {
        state.wipe(cells.first())
        return false
    }
    if (!distinct) {
        val sums = possibleSums(state, cells)
        if (target !in sums) {
            state.wipe(cells.first())
            return false
        }
        return retainSums(state, cells, setOf(target))
    }
    val unknown = ArrayList<Int>()
    var placedSum = 0
    var used = 0L
    for (i in cells.indices) {
        val value = state.value(cells[i])
        if (value == EMPTY) {
            unknown += i
        } else {
            val bit = state.grid.codec.bit(value)
            if (used and bit != 0L) {
                state.wipe(cells[i])
                return false
            }
            used = used or bit
            placedSum += value
        }
    }
    val rest = target - placedSum
    if (unknown.isEmpty()) {
        if (rest != 0) state.wipe(cells.first())
        return rest == 0
    }
    val digits = state.grid.digits
    val masks = ArrayList<Long>()
    fun combinations(start: Int, left: Int, sum: Int, mask: Long) {
        if (sum > rest) return
        if (left == 0) {
            if (sum == rest) masks += mask
            return
        }
        for (index in start..digits.size - left) {
            val digit = digits[index]
            val bit = state.grid.codec.bit(digit)
            if (used and bit != 0L) continue
            combinations(index + 1, left - 1, sum + digit, mask or bit)
        }
    }
    combinations(0, unknown.size, 0, 0L)
    val possible = Array(unknown.size) { HashSet<Int>() }
    var any = false
    for (mask in masks) {
        if (assignCombination(state, unknown, options, mask, possible)) any = true
    }
    if (!any) {
        state.wipe(cells[unknown.first()])
        return false
    }
    for (slot in unknown.indices) {
        val cell = cells[unknown[slot]]
        for (digit in options[unknown[slot]]) {
            if (digit !in possible[slot]) state.remove(cell, digit)
        }
    }
    return true
}

private fun assignCombination(
    state: SolveState,
    unknown: List<Int>,
    options: List<List<Int>>,
    mask: Long,
    possible: Array<HashSet<Int>>,
): Boolean {
    fun search(slot: Int, used: Long): Boolean {
        if (slot == unknown.size) return true
        var matched = false
        for (digit in options[unknown[slot]]) {
            val bit = state.grid.codec.bit(digit)
            if (mask and bit == 0L || used and bit != 0L) continue
            if (search(slot + 1, used or bit)) {
                possible[slot] += digit
                matched = true
            }
        }
        return matched
    }
    return search(0, 0L)
}

private fun pow10(places: Int): Int {
    var value = 1
    repeat(places) { value *= 10 }
    return value
}

internal fun options(state: SolveState, cell: Int): List<Int> {
    val placed = state.value(cell)
    return if (placed != EMPTY) listOf(placed) else state.digitsAt(cell)
}

internal fun filledSum(state: SolveState, cells: List<Int>): Pair<Int, Int> {
    var sum = 0
    var unknown = 0
    for (cell in cells) {
        val value = state.value(cell)
        if (value == EMPTY) unknown++ else sum += value
    }
    return sum to unknown
}

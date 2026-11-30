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

/**
 * Killer-style search: distinct digits (when [distinct] is set) summing to [target].
 * A null return means the search budget ran out and nothing was removed.
 */
internal fun retainExactDistinctSum(
    state: SolveState,
    cells: List<Int>,
    target: Int,
    distinct: Boolean,
    budget: Int = 80_000,
): Boolean? {
    val options = cells.map { options(state, it) }
    if (options.any { it.isEmpty() }) return false
    val possible = Array(cells.size) { HashSet<Int>() }
    var nodes = 0
    var overflow = false

    fun minRest(from: Int, used: Long): Int {
        var sum = 0
        for (i in from until cells.size) {
            val pick = options[i].filter { !distinct || state.grid.codec.bit(it) and used == 0L }.minOrNull()
                ?: return Int.MAX_VALUE / 4
            sum += pick
        }
        return sum
    }

    fun maxRest(from: Int, used: Long): Int {
        var sum = 0
        for (i in from until cells.size) {
            val pick = options[i].filter { !distinct || state.grid.codec.bit(it) and used == 0L }.maxOrNull()
                ?: return Int.MIN_VALUE / 4
            sum += pick
        }
        return sum
    }

    fun dfs(index: Int, sum: Int, used: Long): Boolean {
        if (overflow) return false
        if (++nodes > budget) {
            overflow = true
            return false
        }
        if (index == cells.size) return sum == target
        if (sum > target) return false
        val restMin = minRest(index, used)
        val restMax = maxRest(index, used)
        if (sum + restMin > target || sum + restMax < target) return false
        var any = false
        for (digit in options[index]) {
            val bit = state.grid.codec.bit(digit)
            if (distinct && used and bit != 0L) continue
            if (dfs(index + 1, sum + digit, used or bit)) {
                possible[index] += digit
                any = true
            }
        }
        return any
    }

    val ok = dfs(0, 0, 0L)
    if (overflow) return null
    if (!ok) return false
    for (i in cells.indices) {
        for (digit in options[i]) {
            if (digit !in possible[i]) state.remove(cells[i], digit)
        }
    }
    return true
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

package dev.connie.sudoku.rules

import dev.connie.sudoku.grid.BoardView
import dev.connie.sudoku.grid.Grid
import dev.connie.sudoku.grid.SolveState
import dev.connie.sudoku.model.EMPTY
import dev.connie.sudoku.model.LittleKillerClueSpec
import dev.connie.sudoku.model.OutsideSpec
import dev.connie.sudoku.model.QuadrupleClueSpec

class SandwichConstraint(
    override val id: String,
    private val grid: Grid,
    clues: List<OutsideSpec>,
) : Constraint {
    override val type: String = "sandwich"
    private val clues: List<OutsideSpec> = clues

    override fun validate(board: BoardView): List<Conflict> = buildList {
        for (clue in clues) addAll(check(board, clue))
    }

    override fun eliminate(state: SolveState) {
        for (clue in clues) {
            val line = grid.lineFrom(clue.side, clue.index)
            val lowAt = line.indexOfFirst { state.value(it) == grid.codec.minimum }
            val highAt = line.indexOfFirst { state.value(it) == grid.codec.maximum }
            if (lowAt < 0 || highAt < 0) continue
            val between = between(line, lowAt, highAt)
            if (clue.value == 0) {
                if (between.isNotEmpty()) state.wipe(between.first())
                continue
            }
            retainSums(state, between, setOf(clue.value))
        }
    }

    private fun check(board: BoardView, clue: OutsideSpec): List<Conflict> {
        val line = grid.lineFrom(clue.side, clue.index)
        val lowAt = line.indexOfFirst { board.value(it) == grid.codec.minimum }
        val highAt = line.indexOfFirst { board.value(it) == grid.codec.maximum }
        if (lowAt < 0 || highAt < 0) return emptyList()
        val between = between(line, lowAt, highAt)
        if (clue.value == 0 && between.isNotEmpty()) {
            return listOf(lineConflict(line, "Sandwich ${clue.value} needs the ${grid.codec.minimum} and ${grid.codec.maximum} adjacent."))
        }
        val (sum, unknown) = totals(board, between)
        if (unknown == 0 && sum != clue.value) {
            return listOf(lineConflict(line, "Sandwich sums to $sum, not ${clue.value}."))
        }
        val minPossible = sum + unknown * grid.codec.minimum
        val maxPossible = sum + unknown * grid.codec.maximum
        if (clue.value < minPossible || clue.value > maxPossible) {
            return listOf(lineConflict(line, "Sandwich cannot total ${clue.value}."))
        }
        return emptyList()
    }

    private fun lineConflict(line: List<Int>, message: String): Conflict =
        Conflict(id, type, grid.cellsOf(line), message)
}

class LittleKillerConstraint(
    override val id: String,
    private val grid: Grid,
    clues: List<LittleKillerClueSpec>,
) : Constraint {
    override val type: String = "little-killer"

    private data class Diagonal(val cells: List<Int>, val sum: Int)

    private val diagonals: List<Diagonal> = clues.map { clue ->
        Diagonal(clue.cells.map(grid::indexOf), clue.sum)
    }

    override fun validate(board: BoardView): List<Conflict> = buildList {
        for (diagonal in diagonals) {
            val (sum, unknown) = totals(board, diagonal.cells)
            if (unknown == 0 && sum != diagonal.sum) {
                add(Conflict(id, type, grid.cellsOf(diagonal.cells), "Little killer sums to $sum, not ${diagonal.sum}."))
            } else if (diagonal.sum < sum + unknown * grid.codec.minimum ||
                diagonal.sum > sum + unknown * grid.codec.maximum
            ) {
                add(Conflict(id, type, grid.cellsOf(diagonal.cells), "Little killer cannot total ${diagonal.sum}."))
            }
        }
    }

    override fun eliminate(state: SolveState) {
        for (diagonal in diagonals) retainSums(state, diagonal.cells, setOf(diagonal.sum))
    }
}

class XSumConstraint(
    override val id: String,
    private val grid: Grid,
    clues: List<OutsideSpec>,
) : Constraint {
    override val type: String = "x-sum"
    private val clues: List<OutsideSpec> = clues

    override fun validate(board: BoardView): List<Conflict> = buildList {
        for (clue in clues) addAll(check(board, clue))
    }

    override fun eliminate(state: SolveState) {
        for (clue in clues) {
            val line = grid.lineFrom(clue.side, clue.index)
            val first = line.first()
            for (digit in options(state, first)) {
                if (!windowCanSum(state, line, digit, clue.value)) state.remove(first, digit)
            }
            val seen = state.value(first)
            if (seen != EMPTY) retainSums(state, line.take(seen), setOf(clue.value))
        }
    }

    private fun check(board: BoardView, clue: OutsideSpec): List<Conflict> {
        val line = grid.lineFrom(clue.side, clue.index)
        val first = board.value(line.first())
        if (first == EMPTY) return emptyList()
        if (first !in 1..line.size) {
            return listOf(Conflict(id, type, grid.cellsOf(line), "X-sum sees $first, which is off the line."))
        }
        val window = line.take(first)
        val (sum, unknown) = totals(board, window)
        if (unknown == 0 && sum != clue.value) {
            return listOf(Conflict(id, type, grid.cellsOf(window), "X-sum totals $sum, not ${clue.value}."))
        }
        if (clue.value < sum + unknown * grid.codec.minimum || clue.value > sum + unknown * grid.codec.maximum) {
            return listOf(Conflict(id, type, grid.cellsOf(window), "X-sum cannot total ${clue.value}."))
        }
        return emptyList()
    }

    private fun windowCanSum(state: SolveState, line: List<Int>, length: Int, target: Int): Boolean {
        if (length !in 1..line.size) return false
        val window = line.take(length)
        // The first cell is fixed to [length] for this attempt.
        var low = length
        var high = length
        for (cell in window.drop(1)) {
            val value = state.value(cell)
            if (value == EMPTY) {
                val opts = state.digitsAt(cell)
                if (opts.isEmpty()) return false
                low += opts.min()
                high += opts.max()
            } else {
                low += value
                high += value
            }
        }
        return target in low..high
    }
}

class SkyscraperConstraint(
    override val id: String,
    private val grid: Grid,
    clues: List<OutsideSpec>,
) : Constraint {
    override val type: String = "skyscraper"
    private val clues: List<OutsideSpec> = clues

    override fun validate(board: BoardView): List<Conflict> = buildList {
        for (clue in clues) {
            val line = grid.lineFrom(clue.side, clue.index)
            val seen = visibleCount(line.map { board.value(it) })
            if (seen.definite > clue.value || (seen.complete && seen.definite != clue.value)) {
                add(Conflict(id, type, grid.cellsOf(line), "Skyscraper sees ${seen.definite}, not ${clue.value}."))
            }
        }
    }

    override fun eliminate(state: SolveState) {
        // Seeing order depends on the whole line. Search handles the rest;
        // a placed first cell that is already too visible is caught by validate.
    }

    private data class Seen(val definite: Int, val complete: Boolean)

    private fun visibleCount(values: List<Int>): Seen {
        var count = 0
        var tallest = Int.MIN_VALUE
        for (value in values) {
            if (value == EMPTY) return Seen(count, complete = false)
            if (value > tallest) {
                count++
                tallest = value
            }
        }
        return Seen(count, complete = true)
    }
}

class QuadrupleConstraint(
    override val id: String,
    private val grid: Grid,
    clues: List<QuadrupleClueSpec>,
) : Constraint {
    override val type: String = "quadruple"

    private data class Clue(val cells: List<Int>, val need: Map<Int, Int>)

    private val clues: List<Clue> = clues.map { spec ->
        Clue(
            spec.cells.map(grid::indexOf).distinct(),
            spec.values.groupingBy { it }.eachCount(),
        )
    }

    override fun validate(board: BoardView): List<Conflict> = buildList {
        for (clue in clues) {
            val filled = clue.cells.map { board.value(it) }.filter { it != EMPTY }
            val have = filled.groupingBy { it }.eachCount()
            val unknown = clue.cells.size - filled.size
            val deficit = clue.need.entries.sumOf { (digit, count) ->
                (count - (have[digit] ?: 0)).coerceAtLeast(0)
            }
            if (deficit > unknown) {
                add(Conflict(id, type, grid.cellsOf(clue.cells), "Quadruple cannot place ${clue.need}."))
            }
        }
    }

    override fun eliminate(state: SolveState) {
        for (clue in clues) {
            val options = clue.cells.map { options(state, it) }
            if (options.any { it.isEmpty() } || options.map { it.size }.reduce(Int::times) > 20_000) continue
            val possible = Array(clue.cells.size) { HashSet<Int>() }
            fun search(index: Int, counts: MutableMap<Int, Int>): Boolean {
                if (index == clue.cells.size) {
                    return clue.need.all { (digit, count) -> (counts[digit] ?: 0) >= count }
                }
                var any = false
                for (digit in options[index]) {
                    counts[digit] = (counts[digit] ?: 0) + 1
                    if (search(index + 1, counts)) {
                        possible[index] += digit
                        any = true
                    }
                    val left = counts[digit]!! - 1
                    if (left == 0) counts.remove(digit) else counts[digit] = left
                }
                return any
            }
            if (!search(0, HashMap())) {
                state.wipe(clue.cells.first())
                continue
            }
            for (i in clue.cells.indices) {
                for (digit in options[i]) {
                    if (digit !in possible[i]) state.remove(clue.cells[i], digit)
                }
            }
        }
    }
}

class ParityConstraint(
    override val id: String,
    private val grid: Grid,
    even: List<String>,
    odd: List<String>,
) : Constraint {
    override val type: String = "parity"
    private val evenCells: List<Int> = even.map(grid::indexOf)
    private val oddCells: List<Int> = odd.map(grid::indexOf)

    override fun validate(board: BoardView): List<Conflict> = buildList {
        for (cell in evenCells) {
            val value = board.value(cell)
            if (value != EMPTY && value % 2 != 0) {
                add(Conflict(id, type, setOf(grid.cellOf(cell)), "$value is not even."))
            }
        }
        for (cell in oddCells) {
            val value = board.value(cell)
            if (value != EMPTY && value % 2 != 1) {
                add(Conflict(id, type, setOf(grid.cellOf(cell)), "$value is not odd."))
            }
        }
    }

    override fun eliminate(state: SolveState) {
        for (cell in evenCells) {
            for (digit in state.digitsAt(cell)) if (digit % 2 != 0) state.remove(cell, digit)
        }
        for (cell in oddCells) {
            for (digit in state.digitsAt(cell)) if (digit % 2 != 1) state.remove(cell, digit)
        }
    }
}

class MinMaxConstraint(
    override val id: String,
    private val grid: Grid,
    minimum: List<String>,
    maximum: List<String>,
) : Constraint {
    override val type: String = "min-max"
    private val minima: List<Int> = minimum.map(grid::indexOf)
    private val maxima: List<Int> = maximum.map(grid::indexOf)

    override fun validate(board: BoardView): List<Conflict> = buildList {
        for (cell in minima) addAll(check(board, cell, minimum = true))
        for (cell in maxima) addAll(check(board, cell, minimum = false))
    }

    override fun eliminate(state: SolveState) {
        for (cell in minima) filter(state, cell, minimum = true)
        for (cell in maxima) filter(state, cell, minimum = false)
    }

    private fun check(board: BoardView, cell: Int, minimum: Boolean): List<Conflict> {
        val neighbors = grid.orthogonal(cell)
        val value = board.value(cell)
        val label = if (minimum) "Minimum" else "Maximum"
        if (value != EMPTY) {
            val broken = neighbors.any { neighbor ->
                val other = board.value(neighbor)
                other != EMPTY && if (minimum) value >= other else value <= other
            }
            val impossible = if (minimum) value == grid.codec.maximum else value == grid.codec.minimum
            if (broken || impossible) {
                return listOf(Conflict(id, type, grid.cellsOf(listOf(cell) + neighbors), "$label cell fails."))
            }
        }
        val neighborExtreme = neighbors.any { neighbor ->
            val other = board.value(neighbor)
            other != EMPTY && if (minimum) other == grid.codec.minimum else other == grid.codec.maximum
        }
        if (neighborExtreme) {
            return listOf(Conflict(id, type, grid.cellsOf(listOf(cell) + neighbors), "$label cell has no legal digit."))
        }
        return emptyList()
    }

    private fun filter(state: SolveState, cell: Int, minimum: Boolean) {
        val neighbors = grid.orthogonal(cell)
        for (digit in options(state, cell)) {
            val possible = neighbors.all { neighbor ->
                options(state, neighbor).any { if (minimum) it > digit else it < digit }
            }
            if (!possible) state.remove(cell, digit)
        }
        for (neighbor in neighbors) {
            for (digit in options(state, neighbor)) {
                val possible = options(state, cell).any { extreme ->
                    (if (minimum) extreme < digit else extreme > digit) &&
                        neighbors.all { other ->
                            if (other == neighbor) true
                            else options(state, other).any { if (minimum) it > extreme else it < extreme }
                        }
                }
                if (!possible) state.remove(neighbor, digit)
            }
        }
    }
}

private fun between(line: List<Int>, a: Int, b: Int): List<Int> {
    val start = minOf(a, b) + 1
    val end = maxOf(a, b)
    return if (start >= end) emptyList() else line.subList(start, end)
}

private fun totals(board: BoardView, cells: List<Int>): Pair<Int, Int> {
    var sum = 0
    var unknown = 0
    for (cell in cells) {
        val value = board.value(cell)
        if (value == EMPTY) unknown++ else sum += value
    }
    return sum to unknown
}

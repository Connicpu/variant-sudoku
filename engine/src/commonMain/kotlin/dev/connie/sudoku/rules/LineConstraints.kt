package dev.connie.sudoku.rules

import dev.connie.sudoku.grid.BoardView
import dev.connie.sudoku.grid.Grid
import dev.connie.sudoku.grid.SolveState
import dev.connie.sudoku.model.EMPTY
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

class ThermometerConstraint(
    override val id: String,
    private val grid: Grid,
    lines: List<List<String>>,
    private val slow: Boolean,
) : Constraint {
    override val type: String = "thermometer"
    private val lines: List<List<Int>> = lines.map { it.map(grid::indexOf) }

    override fun validate(board: BoardView): List<Conflict> = buildList {
        for (line in lines) addAll(checkLine(board, line))
    }

    override fun eliminate(state: SolveState) {
        for (line in lines) filterMonotone(state, line, strict = !slow)
    }

    override fun sees(index: Int): List<Int> = if (slow) emptyList() else peersOf(index, lines)

    private fun checkLine(board: BoardView, line: List<Int>): List<Conflict> {
        val out = mutableListOf<Conflict>()
        for (i in line.indices) {
            val left = board.value(line[i])
            if (left == EMPTY) continue
            for (j in i + 1 until line.size) {
                val right = board.value(line[j])
                if (right == EMPTY) continue
                val ok = if (slow) {
                    right >= left
                } else {
                    right > left && grid.digits.count { it in (left + 1) until right } >= j - i - 1
                }
                if (!ok) {
                    out += Conflict(
                        id,
                        type,
                        grid.cellsOf(line.subList(i, j + 1)),
                        if (slow) "Slow thermometer decreases." else "Thermometer does not increase.",
                    )
                    return out
                }
            }
        }
        return out
    }
}

class WhisperConstraint(
    override val id: String,
    private val grid: Grid,
    lines: List<List<String>>,
    private val minDifference: Int,
    override val type: String,
) : Constraint {
    private val lines: List<List<Int>> = lines.map { it.map(grid::indexOf) }

    override fun validate(board: BoardView): List<Conflict> = buildList {
        for (line in lines) {
            for (i in 0 until line.lastIndex) {
                val a = board.value(line[i])
                val b = board.value(line[i + 1])
                if (a != EMPTY && b != EMPTY && abs(a - b) < minDifference) {
                    add(
                        Conflict(
                            id,
                            type,
                            setOf(grid.cellOf(line[i]), grid.cellOf(line[i + 1])),
                            "Adjacent whisper cells differ by ${abs(a - b)}, not at least $minDifference.",
                        ),
                    )
                }
            }
        }
    }

    override fun eliminate(state: SolveState) {
        for (line in lines) filterAdjacent(state, line) { a, b -> abs(a - b) >= minDifference }
    }

    override fun sees(index: Int): List<Int> {
        if (minDifference <= 0) return emptyList()
        val out = ArrayList<Int>(2)
        for (line in lines) {
            val at = line.indexOf(index)
            if (at < 0) continue
            if (at > 0) out += line[at - 1]
            if (at < line.lastIndex) out += line[at + 1]
        }
        return out
    }
}

class RenbanConstraint(
    override val id: String,
    private val grid: Grid,
    lines: List<List<String>>,
) : Constraint {
    override val type: String = "renban"
    private val lines: List<List<Int>> = lines.map { it.map(grid::indexOf) }

    override fun validate(board: BoardView): List<Conflict> = buildList {
        for (line in lines) {
            val filled = line.map { board.value(it) }.filter { it != EMPTY }
            if (filled.size != filled.toSet().size) {
                add(Conflict(id, type, grid.cellsOf(line), "Renban line repeats a digit."))
                continue
            }
            if (filled.isNotEmpty() && filled.max() - filled.min() + 1 > line.size) {
                add(Conflict(id, type, grid.cellsOf(line), "Renban line is not consecutive."))
            } else if (filled.size == line.size && filled.max() - filled.min() + 1 != line.size) {
                add(Conflict(id, type, grid.cellsOf(line), "Renban line is not a consecutive set."))
            }
        }
    }

    override fun eliminate(state: SolveState) {
        for (line in lines) {
            if (line.size <= 8) {
                filterRenban(state, line)
            } else {
                boundRenban(state, line)
            }
        }
    }

    override fun sees(index: Int): List<Int> = peersOf(index, lines)

    private fun boundRenban(state: SolveState, line: List<Int>) {
        val filled = line.map { state.value(it) }.filter { it != EMPTY }
        distinctEliminate(line, state, permutation = false)
        if (filled.isEmpty()) return
        val low = filled.min()
        val high = filled.max()
        for (cell in line) {
            if (state.value(cell) != EMPTY) continue
            for (digit in state.digitsAt(cell)) {
                val span = max(high, digit) - min(low, digit) + 1
                if (span > line.size) state.remove(cell, digit)
            }
        }
    }
}

class ZipperConstraint(
    override val id: String,
    private val grid: Grid,
    lines: List<List<String>>,
) : Constraint {
    override val type: String = "zipper"
    private val lines: List<List<Int>> = lines.map { it.map(grid::indexOf) }

    override fun validate(board: BoardView): List<Conflict> = buildList {
        for (line in lines) addAll(check(board, line))
    }

    override fun eliminate(state: SolveState) {
        for (line in lines) {
            if (line.size < 3) continue
            repeat(grid.digits.size) {
                val before = snapshot(state, line)
                if (line.size % 2 == 1) filterOddZipper(state, line) else filterEvenZipper(state, line)
                if (snapshot(state, line) == before) return@repeat
            }
        }
    }

    private fun check(board: BoardView, line: List<Int>): List<Conflict> {
        if (line.size < 3) return emptyList()
        val pairs = zipperPairs(line)
        if (line.size % 2 == 1) {
            val center = board.value(line[line.size / 2])
            for ((left, right) in pairs) {
                val a = board.value(left)
                val b = board.value(right)
                if (a != EMPTY && b != EMPTY && center != EMPTY && a + b != center) {
                    return listOf(conflict(line, "Zipper pair sums to ${a + b}, not the centre $center."))
                }
                if (a != EMPTY && b != EMPTY && center == EMPTY && a + b !in grid.digits) {
                    return listOf(conflict(line, "Zipper pair sums to ${a + b}, which is not a digit."))
                }
                if (center != EMPTY && a != EMPTY && b == EMPTY && center - a !in grid.digits) {
                    return listOf(conflict(line, "Zipper centre $center cannot be reached from $a."))
                }
                if (center != EMPTY && b != EMPTY && a == EMPTY && center - b !in grid.digits) {
                    return listOf(conflict(line, "Zipper centre $center cannot be reached from $b."))
                }
            }
            return emptyList()
        }
        val sums = pairs.mapNotNull { (left, right) ->
            val a = board.value(left)
            val b = board.value(right)
            if (a == EMPTY || b == EMPTY) null else a + b
        }
        if (sums.distinct().size > 1) {
            return listOf(conflict(line, "Zipper pairs sum to ${sums.distinct().sorted().joinToString(" and ")}."))
        }
        return emptyList()
    }

    private fun filterOddZipper(state: SolveState, line: List<Int>) {
        val center = line[line.size / 2]
        val pairs = zipperPairs(line)
        for (digit in options(state, center)) {
            val possible = pairs.all { (left, right) ->
                options(state, left).any { a -> options(state, right).any { b -> a + b == digit } }
            }
            if (!possible) state.remove(center, digit)
        }
        for ((left, right) in pairs) {
            for (digit in options(state, left)) {
                val possible = options(state, center).any { middle ->
                    options(state, right).any { other -> digit + other == middle }
                }
                if (!possible) state.remove(left, digit)
            }
            for (digit in options(state, right)) {
                val possible = options(state, center).any { middle ->
                    options(state, left).any { other -> digit + other == middle }
                }
                if (!possible) state.remove(right, digit)
            }
        }
    }

    private fun filterEvenZipper(state: SolveState, line: List<Int>) {
        val pairs = zipperPairs(line)
        val achievable = pairs.map { (left, right) ->
            options(state, left).flatMap { a -> options(state, right).map { b -> a + b } }.toSet()
        }
        if (achievable.any { it.isEmpty() }) {
            state.wipe(line.first())
            return
        }
        val common = achievable.reduce { acc, sums -> acc intersect sums }
        if (common.isEmpty()) {
            state.wipe(line.first())
            return
        }
        for ((left, right) in pairs) {
            for (digit in options(state, left)) {
                if (options(state, right).none { digit + it in common }) state.remove(left, digit)
            }
            for (digit in options(state, right)) {
                if (options(state, left).none { digit + it in common }) state.remove(right, digit)
            }
        }
    }

    private fun conflict(line: List<Int>, message: String) =
        Conflict(id, type, grid.cellsOf(line), message)
}

class NabnerConstraint(
    override val id: String,
    private val grid: Grid,
    lines: List<List<String>>,
) : Constraint {
    override val type: String = "nabner"
    private val lines: List<List<Int>> = lines.map { it.map(grid::indexOf) }

    override fun validate(board: BoardView): List<Conflict> = buildList {
        for (line in lines) {
            for (i in line.indices) {
                val left = board.value(line[i])
                if (left == EMPTY) continue
                for (j in i + 1 until line.size) {
                    val right = board.value(line[j])
                    if (right != EMPTY && abs(left - right) == 1) {
                        add(
                            Conflict(
                                id,
                                type,
                                setOf(grid.cellOf(line[i]), grid.cellOf(line[j])),
                                "Nabner line holds consecutive digits $left and $right.",
                            ),
                        )
                    }
                }
            }
        }
    }

    override fun eliminate(state: SolveState) {
        for (line in lines) {
            val choices = line.map { options(state, it) }
            for (i in line.indices) {
                for (digit in choices[i]) {
                    val blocked = line.indices.any { j ->
                        j != i && choices[j].none { other -> abs(digit - other) != 1 }
                    }
                    if (blocked) state.remove(line[i], digit)
                }
            }
        }
    }
}

class ParityLineConstraint(
    override val id: String,
    private val grid: Grid,
    lines: List<List<String>>,
) : Constraint {
    override val type: String = "parity-line"
    private val lines: List<List<Int>> = lines.map { it.map(grid::indexOf) }

    override fun validate(board: BoardView): List<Conflict> = buildList {
        for (line in lines) {
            for (i in 0 until line.lastIndex) {
                val left = board.value(line[i])
                val right = board.value(line[i + 1])
                if (left != EMPTY && right != EMPTY && left % 2 == right % 2) {
                    add(
                        Conflict(
                            id,
                            type,
                            setOf(grid.cellOf(line[i]), grid.cellOf(line[i + 1])),
                            "Parity line neighbours are both ${if (left % 2 == 0) "even" else "odd"}.",
                        ),
                    )
                }
            }
        }
    }

    override fun eliminate(state: SolveState) {
        for (line in lines) filterAdjacent(state, line) { left, right -> left % 2 != right % 2 }
    }
}

class RegionSumConstraint(
    override val id: String,
    private val grid: Grid,
    lines: List<List<String>>,
) : Constraint {
    override val type: String = "region-sum"
    private val lines: List<List<Int>> = lines.map { it.map(grid::indexOf) }

    override fun validate(board: BoardView): List<Conflict> = buildList {
        for (line in lines) {
            val segments = segments(line)
            if (segments.size <= 1) continue
            val ranges = segments.map { segmentRange(board, it) }
            val low = ranges.maxOf { it.first }
            val high = ranges.minOf { it.second }
            if (low > high) {
                add(Conflict(id, type, grid.cellsOf(line), "Region sums on the line cannot match."))
            }
        }
    }

    override fun eliminate(state: SolveState) {
        for (line in lines) {
            val segments = segments(line)
            if (segments.size <= 1) continue
            val sums = segments.map { possibleSums(state, it) }
            val shared = sums.reduce { acc, set -> acc.intersect(set) }
            if (shared.isEmpty()) {
                state.wipe(line.first())
                continue
            }
            for (segment in segments) retainSums(state, segment, shared)
        }
    }

    private fun segments(line: List<Int>): List<List<Int>> {
        if (line.isEmpty()) return emptyList()
        val out = mutableListOf<MutableList<Int>>()
        var current = mutableListOf(line.first())
        for (i in 1 until line.size) {
            if (grid.regionKey(line[i]) == grid.regionKey(line[i - 1])) {
                current += line[i]
            } else {
                out += current
                current = mutableListOf(line[i])
            }
        }
        out += current
        return out
    }

    private fun segmentRange(board: BoardView, cells: List<Int>): Pair<Int, Int> {
        var sum = 0
        var unknown = 0
        for (cell in cells) {
            val value = board.value(cell)
            if (value == EMPTY) unknown++ else sum += value
        }
        return (sum + unknown * grid.codec.minimum) to (sum + unknown * grid.codec.maximum)
    }
}

class PalindromeConstraint(
    override val id: String,
    private val grid: Grid,
    lines: List<List<String>>,
    private val counting: Boolean = false,
) : Constraint {
    override val type: String = "palindrome"
    private val lines: List<List<Int>> = lines.map { it.map(grid::indexOf) }

    override fun validate(board: BoardView): List<Conflict> = buildList {
        for (line in lines) {
            var i = 0
            var j = line.lastIndex
            while (i < j) {
                val a = board.value(line[i])
                val b = board.value(line[j])
                if (a != EMPTY && b != EMPTY && a != b) {
                    add(
                        Conflict(
                            id,
                            type,
                            setOf(grid.cellOf(line[i]), grid.cellOf(line[j])),
                            "Palindrome pair does not match.",
                        ),
                    )
                }
                i++
                j--
            }
            if (counting) addAll(countingConflicts(board, line))
        }
    }

    override fun eliminate(state: SolveState) {
        for (line in lines) {
            var i = 0
            var j = line.lastIndex
            while (i < j) {
                intersect(state, line[i], line[j])
                i++
                j--
            }
            if (counting) eliminateCounts(state, line)
        }
    }

    private fun countingConflicts(board: BoardView, line: List<Int>): List<Conflict> {
        if (feasibleCounts(line) { board.value(it) }.isEmpty()) {
            return listOf(Conflict(id, type, grid.cellsOf(line), "Counting palindrome counts do not match."))
        }
        return emptyList()
    }

    /**
     * A digit on the line appears that many times. Subsets of the digit set whose
     * members sum to the line length are the only legal counts.
     */
    private fun eliminateCounts(state: SolveState, line: List<Int>) {
        val feasible = feasibleCounts(line) { state.value(it) }
        if (feasible.isEmpty()) {
            state.wipe(line.first())
            return
        }
        val allowed = feasible.fold(0L) { mask, next -> mask or next }
        for (cell in line) {
            if (state.value(cell) != EMPTY) continue
            for (digit in state.digitsAt(cell)) {
                if (state.grid.codec.bit(digit) and allowed == 0L) state.remove(cell, digit)
            }
        }
    }

    private fun feasibleCounts(line: List<Int>, valueAt: (Int) -> Int): List<Long> {
        val length = line.size
        val digits = grid.digits.filter { it in 1..length }
        if (digits.size > 16) return listOf(grid.codec.allMask)
        val placed = HashMap<Int, Int>()
        var empty = 0
        for (cell in line) {
            val value = valueAt(cell)
            if (value == EMPTY) empty++ else placed[value] = (placed[value] ?: 0) + 1
        }
        if (placed.any { (digit, count) -> digit !in 1..length || count > digit }) return emptyList()
        val out = ArrayList<Long>()
        val masks = 1 shl digits.size
        for (mask in 0 until masks) {
            var sum = 0
            var need = 0
            var bits = 0L
            var ok = true
            for (index in digits.indices) {
                if (mask and (1 shl index) == 0) continue
                val digit = digits[index]
                val have = placed[digit] ?: 0
                if (have > digit) ok = false
                sum += digit
                need += digit - have
                bits = bits or grid.codec.bit(digit)
            }
            if (!ok || sum != length || need != empty) continue
            if (placed.keys.any { grid.codec.bit(it) and bits == 0L }) continue
            out += bits
        }
        return out
    }
}

class BetweenConstraint(
    override val id: String,
    private val grid: Grid,
    lines: List<List<String>>,
) : Constraint {
    override val type: String = "between"
    private val lines: List<List<Int>> = lines.map { it.map(grid::indexOf) }

    override fun validate(board: BoardView): List<Conflict> = buildList {
        for (line in lines) {
            if (line.size < 3) continue
            val a = board.value(line.first())
            val b = board.value(line.last())
            val middle = line.subList(1, line.lastIndex)
            if (a != EMPTY && b != EMPTY) {
                val lo = min(a, b)
                val hi = max(a, b)
                if (lo == hi || grid.digits.none { it in (lo + 1) until hi }) {
                    if (middle.isNotEmpty()) {
                        add(Conflict(id, type, grid.cellsOf(line), "Nothing fits between the endpoints."))
                    }
                    continue
                }
                for (cell in middle) {
                    val value = board.value(cell)
                    if (value != EMPTY && value !in (lo + 1) until hi) {
                        add(Conflict(id, type, grid.cellsOf(line), "Digit $value is not between $lo and $hi."))
                    }
                }
            }
        }
    }

    override fun eliminate(state: SolveState) {
        for (line in lines) filterBetween(state, line)
    }
}

class EntropicConstraint(
    override val id: String,
    private val grid: Grid,
    lines: List<List<String>>,
    groups: List<List<Int>>?,
) : Constraint {
    override val type: String = "entropic"
    private val lines: List<List<Int>> = lines.map { it.map(grid::indexOf) }
    private val bandOf: Map<Int, Int> = bands(groups).flatMapIndexed { index, group ->
        group.map { it to index }
    }.toMap()

    override fun validate(board: BoardView): List<Conflict> =
        groupedWindowConflicts(board, lines) { digits ->
            val bands = digits.map { bandOf[it] }
            bands.none { it == null } && bands.size == bands.toSet().size
        }

    override fun eliminate(state: SolveState) {
        for (line in lines) filterWindows(state, line) { values ->
            val bands = values.map { bandOf[it] }
            bands.size == bands.toSet().size && bands.none { it == null }
        }
    }

    private fun bands(groups: List<List<Int>>?): List<Set<Int>> {
        if (groups != null) return groups.map { it.toSet() }
        val sorted = grid.digits.sorted()
        val base = sorted.size / 3
        val extra = sorted.size % 3
        var at = 0
        return List(3) { group ->
            val size = base + if (group < extra) 1 else 0
            sorted.subList(at, at + size).toSet().also { at += size }
        }
    }
}

class ModularConstraint(
    override val id: String,
    private val grid: Grid,
    lines: List<List<String>>,
) : Constraint {
    override val type: String = "modular"
    private val lines: List<List<Int>> = lines.map { it.map(grid::indexOf) }

    override fun validate(board: BoardView): List<Conflict> =
        groupedWindowConflicts(board, lines) { digits ->
            val mods = digits.map { it % 3 }
            mods.size == mods.toSet().size
        }

    override fun eliminate(state: SolveState) {
        for (line in lines) filterWindows(state, line) { values ->
            val mods = values.map { it % 3 }
            mods.size == mods.toSet().size
        }
    }
}

private fun rawWindowConflicts(
    board: BoardView,
    lines: List<List<Int>>,
    ok: (List<Int>) -> Boolean,
): List<Conflict> = buildList {
    for (line in lines) {
        if (line.size < 3) continue
        for (start in 0..line.size - 3) {
            val window = line.subList(start, start + 3)
            val filled = window.map { board.value(it) }.filter { it != EMPTY }
            if (filled.size >= 2 && !ok(filled)) {
                add(
                    Conflict(
                        constraintId = "",
                        constraintType = "",
                        cells = board.grid.cellsOf(window),
                        message = "Three adjacent cells on the line break the grouping.",
                    ),
                )
            }
        }
    }
}

private fun Constraint.groupedWindowConflicts(
    board: BoardView,
    lines: List<List<Int>>,
    ok: (List<Int>) -> Boolean,
): List<Conflict> = rawWindowConflicts(board, lines, ok).map {
    it.copy(constraintId = id, constraintType = type)
}

private fun zipperPairs(line: List<Int>): List<Pair<Int, Int>> {
    val half = line.size / 2
    return (0 until half).map { index -> line[index] to line[line.lastIndex - index] }
}

private fun snapshot(state: SolveState, cells: List<Int>): List<Long> = cells.map { state.candidates[it] }

private fun filterMonotone(state: SolveState, cells: List<Int>, strict: Boolean) {
    if (cells.size <= 1) return
    val options = cells.map { options(state, it) }
    val width = state.grid.digits.size
    val reach = Array(cells.size) { BooleanArray(width) }
    val finish = Array(cells.size) { BooleanArray(width) }
    fun at(digit: Int) = state.grid.codec.indexOf(digit)
    fun step(previous: Int, next: Int) = if (strict) next > previous else next >= previous
    for (digit in options.first()) reach[0][at(digit)] = true
    for (i in 1 until cells.size) {
        for (digit in options[i]) {
            reach[i][at(digit)] = options[i - 1].any { previous ->
                step(previous, digit) && reach[i - 1][at(previous)]
            }
        }
    }
    for (digit in options.last()) finish[cells.lastIndex][at(digit)] = true
    for (i in cells.lastIndex - 1 downTo 0) {
        for (digit in options[i]) {
            finish[i][at(digit)] = options[i + 1].any { next ->
                step(digit, next) && finish[i + 1][at(next)]
            }
        }
    }
    for (i in cells.indices) {
        for (digit in options[i]) {
            if (!reach[i][at(digit)] || !finish[i][at(digit)]) state.remove(cells[i], digit)
        }
    }
}

private fun filterAdjacent(state: SolveState, cells: List<Int>, ok: (Int, Int) -> Boolean) {
    if (cells.size <= 1) return
    val options = cells.map { options(state, it) }
    val width = state.grid.digits.size
    val reach = Array(cells.size) { BooleanArray(width) }
    val finish = Array(cells.size) { BooleanArray(width) }
    fun at(digit: Int) = state.grid.codec.indexOf(digit)
    for (digit in options.first()) reach[0][at(digit)] = true
    for (i in 1 until cells.size) {
        for (digit in options[i]) {
            reach[i][at(digit)] = options[i - 1].any { previous ->
                ok(previous, digit) && reach[i - 1][at(previous)]
            }
        }
    }
    for (digit in options.last()) finish[cells.lastIndex][at(digit)] = true
    for (i in cells.lastIndex - 1 downTo 0) {
        for (digit in options[i]) {
            finish[i][at(digit)] = options[i + 1].any { next ->
                ok(digit, next) && finish[i + 1][at(next)]
            }
        }
    }
    for (i in cells.indices) {
        for (digit in options[i]) {
            if (!reach[i][at(digit)] || !finish[i][at(digit)]) state.remove(cells[i], digit)
        }
    }
}

private fun filterRenban(state: SolveState, cells: List<Int>) {
    val sorted = state.grid.digits.sorted()
    val length = cells.size
    val options = cells.map { options(state, it) }
    val possible = Array(length) { HashSet<Int>() }
    val windows = buildList {
        for (start in sorted.indices) {
            if (start + length > sorted.size) break
            val slice = sorted.subList(start, start + length)
            if (slice.last() - slice.first() + 1 == length) add(slice.toSet())
        }
    }
    for (window in windows) {
        fun search(index: Int, left: Set<Int>): Boolean {
            if (index == length) return true
            var matched = false
            for (digit in options[index]) {
                if (digit !in left) continue
                if (search(index + 1, left - digit)) {
                    possible[index] += digit
                    matched = true
                }
            }
            return matched
        }
        search(0, window)
    }
    for (i in cells.indices) {
        for (digit in options[i]) {
            if (digit !in possible[i]) state.remove(cells[i], digit)
        }
    }
}

private fun filterBetween(state: SolveState, cells: List<Int>) {
    if (cells.size < 3) return
    val left = cells.first()
    val right = cells.last()
    val middle = cells.subList(1, cells.lastIndex)
    repeat(3) {
        val leftOptions = options(state, left)
        val rightOptions = options(state, right)
        for (cell in middle) {
            for (digit in options(state, cell)) {
                val fits = leftOptions.any { a ->
                    rightOptions.any { b ->
                        val lo = min(a, b)
                        val hi = max(a, b)
                        digit in (lo + 1) until hi
                    }
                }
                if (!fits) state.remove(cell, digit)
            }
        }
        fun endWorks(digit: Int, other: List<Int>): Boolean = other.any { partner ->
            val lo = min(digit, partner)
            val hi = max(digit, partner)
            middle.all { cell -> options(state, cell).any { it in (lo + 1) until hi } }
        }
        for (digit in leftOptions) {
            if (!endWorks(digit, rightOptions)) state.remove(left, digit)
        }
        val refreshedLeft = options(state, left)
        for (digit in rightOptions) {
            if (!endWorks(digit, refreshedLeft)) state.remove(right, digit)
        }
    }
}

private fun filterWindows(state: SolveState, cells: List<Int>, ok: (List<Int>) -> Boolean) {
    if (cells.size < 3) return
    val options = cells.map { options(state, it) }
    repeat(cells.size) {
        var moved = false
        for (start in 0..cells.size - 3) {
            val window = listOf(start, start + 1, start + 2)
            for (slot in window) {
                for (digit in options[slot]) {
                    if (!state.allows(cells[slot], digit)) continue
                    val others = window.filter { it != slot }
                    val possible = others[0].let { first ->
                        options[first].any { a ->
                            state.allows(cells[first], a) && options[others[1]].any { b ->
                                state.allows(cells[others[1]], b) && ok(listOf(digit, a, b).let { values ->
                                    // ok() sees values in window order
                                    window.map { index ->
                                        when (index) {
                                            slot -> digit
                                            first -> a
                                            else -> b
                                        }
                                    }
                                })
                            }
                        }
                    }
                    if (!possible) {
                        state.remove(cells[slot], digit)
                        moved = true
                    }
                }
            }
        }
        if (!moved) return
    }
}

private fun intersect(state: SolveState, left: Int, right: Int) {
    val shared = state.candidates[left] and state.candidates[right]
    for (digit in state.digitsAt(left)) {
        if (shared and state.grid.codec.bit(digit) == 0L) state.remove(left, digit)
    }
    for (digit in state.digitsAt(right)) {
        if (shared and state.grid.codec.bit(digit) == 0L) state.remove(right, digit)
    }
}

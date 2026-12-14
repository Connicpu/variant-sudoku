package dev.connie.sudoku.generator

import kotlin.random.Random

/** Line shapes for the designed build: walks that fit beside placed lines (spec: Clue proposer). */
internal object ClueShapes {
    /** Cells and diagonal crossings taken by placed lines; a new line may share neither. */
    class Space(lines: List<List<Int>>) {
        val cells: Set<Int> = lines.flatten().toSet()
        val diagonals: Set<Int> = lines.flatMap { l -> l.zipWithNext().mapNotNull { (a, b) -> Board.diagonalBlock(a, b) } }.toSet()
        fun allows(prev: Int?, next: Int, path: List<Int>): Boolean {
            if (next in cells || next in path) return false
            if (prev == null) return true
            val block = Board.diagonalBlock(prev, next) ?: return true
            return block !in diagonals && path.zipWithNext().none { (a, b) -> Board.diagonalBlock(a, b) == block }
        }
    }

    /** Every self-avoiding king walk of [lengths] with at most [maxTurns] turns, kept by [rises] step by step. */
    fun thermoWalks(lengths: IntRange, maxTurns: Int, space: Space, area: Set<Int>?, rises: (List<Int>) -> Boolean): List<List<Int>> {
        val found = ArrayList<List<Int>>()
        val minLen = lengths.first.coerceAtLeast(2)
        for (start in 0 until Board.CELLS) {
            if (area != null && start !in area || !space.allows(null, start, emptyList())) continue
            val path = mutableListOf(start)
            fun walk() {
                if (path.size >= minLen) found += path.toList()
                if (path.size >= lengths.last) return
                for (next in Board.neighbours(path.last(), diagonal = true)) {
                    if (area != null && next !in area || !space.allows(path.last(), next, path)) continue
                    path += next
                    if (rises(path) && countTurns(path) <= maxTurns && !reverses(path)) walk()
                    path.removeAt(path.lastIndex)
                }
            }
            walk()
        }
        return found
    }

    /** One random walk of exactly [length] cells from [start], or null when it gets boxed in. */
    fun randomWalk(start: Int, length: Int, maxTurns: Int, space: Space, area: Set<Int>?, random: Random): List<Int>? {
        if (!space.allows(null, start, emptyList())) return null
        val path = mutableListOf(start)
        while (path.size < length) {
            val options = Board.neighbours(path.last(), diagonal = true).filter { n ->
                (area == null || n in area) && space.allows(path.last(), n, path) && (path + n).let { countTurns(it) <= maxTurns && !reverses(it) }
            }
            path += options.randomOrNull(random) ?: return null
        }
        return path
    }
}

package dev.connie.sudoku.generator

import dev.connie.sudoku.grid.Grid
import dev.connie.sudoku.grid.SolveState
import dev.connie.sudoku.model.*

/**
 * Clue-and-house techniques a person uses on easy killer, renban and thermo puzzles.
 *
 * Clue pointing: a group of cells that must all differ (a killer cage, a renban line, a
 * strict thermometer) must contain some digits: every digit of every sum combination still
 * possible for a cage, or all of a group's candidates when there are exactly as many as
 * cells. When such a digit's spots in the group all lie in one row, column or box, the
 * rest of that house loses it. This includes a cage acting as a naked pair or triple.
 */
class CluePointing(private val grid: Grid, private val cells: List<Int>, private val sum: Int?, private val houses: List<List<Int>>) {
    private val digits = grid.digits

    fun eliminate(s: SolveState) {
        val required = required(s) ?: return
        for (d in required) {
            if (cells.any { s.value(it) == d }) continue
            val spots = cells.filter { s.value(it) == EMPTY && s.allows(it, d) }
            if (spots.isEmpty()) continue
            for (house in houses) {
                if (!house.containsAll(spots)) continue
                for (cell in house) if (cell !in cells) s.remove(cell, d)
            }
        }
    }

    private fun required(s: SolveState): Set<Int>? {
        val k = cells.size
        if (sum == null) {
            val union = cells.flatMap { grid.codec.digitsIn(s.candidates[it]) }.toSet()
            return if (union.size == k) union else null
        }
        var result: Set<Int>? = null
        for (combo in combinations(digits, k)) {
            if (combo.sum() != sum || !fits(s, combo)) continue
            result = result?.intersect(combo.toSet()) ?: combo.toSet()
        }
        return result
    }

    /** True when the cells can take the digits of [combo] one each (a small matching). */
    private fun fits(s: SolveState, combo: List<Int>): Boolean {
        val used = BooleanArray(combo.size)
        fun place(i: Int): Boolean {
            if (i == cells.size) return true
            for ((j, d) in combo.withIndex()) {
                if (used[j] || !s.allows(cells[i], d)) continue
                used[j] = true
                if (place(i + 1)) return true
                used[j] = false
            }
            return false
        }
        return place(0)
    }

    companion object {
        fun combinations(items: List<Int>, k: Int): Sequence<List<Int>> = sequence {
            if (k == 0) { yield(emptyList()); return@sequence }
            for (i in items.indices) for (rest in combinations(items.subList(i + 1, items.size), k - 1)) yield(listOf(items[i]) + rest)
        }

        /** Groups that must all differ, with a cage total when it is exact. */
        fun groups(spec: ConstraintSpec, grid: Grid): List<Pair<List<Int>, Int?>> = when (spec) {
            is KillerSpec -> if (!spec.unique) emptyList() else spec.cages.filter { it.contains.isEmpty() }.map { c -> c.cells.map(grid::indexOf).distinct() to (if (c.op == "=") c.sum else null) }
            is RenbanSpec -> spec.lines.map { l -> l.map(grid::indexOf).distinct() to null }
            is ThermometerSpec -> if (spec.slow) emptyList() else spec.lines.map { l -> l.map(grid::indexOf).distinct() to null }
            else -> emptyList()
        }.filter { it.first.size >= 2 }
    }
}

/**
 * The 45 rule. A full row, column or box holds every digit once, so its total is fixed.
 * Exact killer cages inside it leave the remaining cells (innies) a known total; cages that
 * cover it and stick out leave the cells outside it (outies) a known total. Up to three
 * innies or two outies become a derived cage for the engine's cage logic.
 */
object Innies {
    data class Derived(val cells: List<String>, val sum: Int, val unique: Boolean, val house: String, val cages: Set<Int>)

    fun derive(grid: Grid, houses: List<Pair<String, List<Int>>>, cages: List<Pair<Int, CageSpec>>): List<Derived> {
        val total = grid.digits.sum()
        val exact = cages.filter { (_, c) -> c.op == "=" && c.sum != null }.map { (i, c) -> Triple(i, c.cells.map(grid::indexOf).toSet(), c.sum!!) }
        val out = mutableListOf<Derived>()
        for ((name, house) in houses) {
            if (house.size != grid.digits.size) continue
            val set = house.toSet()
            val inside = exact.filter { set.containsAll(it.second) }
            val covered = inside.flatMap { it.second }
            if (covered.size == covered.toSet().size && inside.isNotEmpty()) {
                val rest = house.filter { it !in covered }
                if (rest.size in 1..3) out += Derived(rest.map { grid.cellOf(it).toAddress() }, total - inside.sumOf { it.third }, true, name, inside.map { it.first }.toSet())
            }
            val touching = exact.filter { it.second.any { c -> c in set } }
            val union = touching.flatMap { it.second }
            if (touching.size > inside.size && union.size == union.toSet().size && union.toSet().containsAll(set)) {
                val outside = union.filter { it !in set }
                if (outside.size in 1..2) out += Derived(outside.map { grid.cellOf(it).toAddress() }, touching.sumOf { it.third } - total, false, name, touching.map { it.first }.toSet())
            }
        }
        return out.distinctBy { it.cells.toSet() to it.sum }
    }
}

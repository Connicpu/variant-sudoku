package dev.connie.sudoku.generator

import kotlin.random.Random

/** The symmetry and clues chosen for one solved grid. */
internal data class Placed(val symmetry: Symmetry, val clues: List<Clue>)

/**
 * Places clue shapes so a puzzle looks arranged: one symmetry for the whole
 * grid, smooth runs rather than zig-zags, and no shared or crossing lines.
 * Among the symmetries that fill the recipe, the highest [aestheticScore] wins.
 */
internal class Layout(private val random: Random) {
    fun place(solution: IntArray, recipe: Recipe): Placed? {
        if (!recipe.wantsClues()) return Placed(Symmetry.entries.random(random), emptyList())
        val pool = Pool(solution, recipe)
        var best: Placed? = null
        var bestSize = -1
        var bestScore = Int.MIN_VALUE
        for (symmetry in Symmetry.entries.shuffled(random)) {
            val clues = arrange(pool, recipe, symmetry) ?: continue
            val score = aestheticScore(clues, symmetry)
            if (clues.size > bestSize || (clues.size == bestSize && score > bestScore)) {
                best = Placed(symmetry, clues)
                bestSize = clues.size
                bestScore = score
            }
        }
        return best
    }

    private fun arrange(pool: Pool, recipe: Recipe, symmetry: Symmetry): List<Clue>? {
        val lines = LineSpace()
        val thermos = pick(pool.thermos, recipe.thermos.draw(), symmetry, lines, recipe) { thermoOrbit(it, pool.solution, symmetry, recipe) }
        if (thermos.size < recipe.thermos.least()) return null
        val arrows = pick(pool.arrows, recipe.arrows.draw(), symmetry, lines) { arrowOrbit(it, pool.solution, symmetry) }
        if (arrows.size < recipe.arrows.least()) return null
        val cages = pick(pool.cages, recipe.cages.draw(), symmetry, LineSpace()) { cageOrbit(it, pool.solution, symmetry) }
        if (cages.size < recipe.cages.least()) return null
        val dots = pick(pool.dots, recipe.dots.draw(), symmetry, LineSpace()) { dotOrbit(it, pool.solution, symmetry) }
        if (dots.size < recipe.dots.least()) return null
        val xvs = pick(pool.xvs, recipe.xv.draw(), symmetry, LineSpace()) { xvOrbit(it, pool.solution, symmetry) }
        if (xvs.size < recipe.xv.least()) return null
        return thermos + arrows + cages + dots + xvs
    }

    /**
     * Several greedy passes. Pairs and four-way sets are placed first; a single
     * shape fills a gap only when its reflection will not fit.
     */
    private fun <T : Clue> pick(
        candidates: List<T>,
        target: Int,
        symmetry: Symmetry,
        space: LineSpace,
        recipe: Recipe? = null,
        orbitOf: (T) -> List<T>?,
    ): List<T> {
        if (target <= 0 || candidates.isEmpty()) return emptyList()
        var best = emptyList<T>()
        var bestScore = Int.MIN_VALUE
        repeat(8) {
            val ordered = candidates.shuffled(random).sortedWith(
                compareByDescending<T> { if (recipe?.preferLongThermos == true && it is Clue.Thermo) it.path.size else 0 }
                    .thenByDescending { shapeSmoothness(it) },
            )
            val chosen = assemble(ordered, target, symmetry, space, orbitOf, strictSpread = true)
            val filled = if (chosen.size < target) {
                assemble(ordered, target, symmetry, space, orbitOf, strictSpread = false, already = chosen)
            } else {
                chosen
            }
            val score = aestheticScore(filled, symmetry)
            if (filled.size > best.size || (filled.size == best.size && score > bestScore)) {
                best = filled
                bestScore = score
            }
        }
        space.take(best)
        return best
    }

    private fun <T : Clue> assemble(
        ordered: List<T>,
        target: Int,
        symmetry: Symmetry,
        blocked: LineSpace,
        orbitOf: (T) -> List<T>?,
        strictSpread: Boolean,
        already: List<T> = emptyList(),
    ): List<T> {
        val space = LineSpace()
        space.take(blocked.clues())
        val out = ArrayList<T>(target)
        out += already
        space.take(already)
        fun consider(group: List<T>) {
            if (out.size >= target || group.isEmpty()) return
            if (out.size + group.size > target) return
            if (!space.fits(group)) return
            if (strictSpread && space.tooClose(group)) return
            out += group
            space.take(group)
        }
        for (candidate in ordered) consider(orbitOf(candidate).orEmpty())
        if (out.size < target) {
            for (candidate in ordered) consider(listOf(candidate))
        }
        return out
    }

    private fun thermoOrbit(thermo: Clue.Thermo, solution: IntArray, symmetry: Symmetry, recipe: Recipe): List<Clue.Thermo>? =
        orbit(thermo, { it.path.toSet() }) { current ->
            val mapped = current.path.map { symmetry.apply(it) }
            val oriented = when {
                increasing(solution, mapped) -> mapped
                increasing(solution, mapped.asReversed()) -> mapped.asReversed()
                else -> null
            } ?: return@orbit null
            if (countTurns(oriented) > recipe.thermoMaxTurns || reverses(oriented)) return@orbit null
            Clue.Thermo(oriented)
        }

    private fun arrowOrbit(arrow: Clue.Arrow, solution: IntArray, symmetry: Symmetry): List<Clue.Arrow>? =
        orbit(arrow, { it.bulb to it.shaft }) { current ->
            val bulb = symmetry.apply(current.bulb)
            val shaft = current.shaft.map { symmetry.apply(it) }
            val next = Clue.Arrow(bulb, shaft)
            if (!validArrow(solution, next)) null else next
        }

    private fun cageOrbit(cage: Clue.Cage, solution: IntArray, symmetry: Symmetry): List<Clue.Cage>? =
        orbit(cage, { it.cells.toSet() }) { current ->
            val cells = current.cells.map { symmetry.apply(it) }
            if (cells.distinct().size != cells.size) return@orbit null
            if (cells.map { solution[it] }.distinct().size != cells.size) return@orbit null
            Clue.Cage(sortedCells(cells), cells.sumOf { solution[it] })
        }

    private fun dotOrbit(dot: Clue.Dot, solution: IntArray, symmetry: Symmetry): List<Clue.Dot>? =
        orbit(dot, { orderedEdge(it.a, it.b) to it.black }) { current ->
            val a = symmetry.apply(current.a)
            val b = symmetry.apply(current.b)
            val next = dotBetween(solution, a, b) ?: return@orbit null
            next
        }

    private fun xvOrbit(mark: Clue.Xv, solution: IntArray, symmetry: Symmetry): List<Clue.Xv>? =
        orbit(mark, { orderedEdge(it.a, it.b) to it.x }) { current ->
            val a = symmetry.apply(current.a)
            val b = symmetry.apply(current.b)
            xvBetween(solution, a, b)
        }

    private fun <T : Clue> orbit(seed: T, identity: (T) -> Any, image: (T) -> T?): List<T>? {
        val members = mutableListOf(seed)
        val seen = HashSet<Any>()
        seen += identity(seed)
        var current = seed
        repeat(3) {
            val next = image(current) ?: return null
            if (!seen.add(identity(next))) return members
            if (members.any { it.cells.toSet().intersect(next.cells.toSet()).isNotEmpty() }) return null
            members += next
            current = next
        }
        return members
    }

    private class Pool(val solution: IntArray, recipe: Recipe) {
        val thermos: List<Clue.Thermo> = findThermos(solution, recipe.thermoCells, recipe.thermoMaxTurns)
        val arrows: List<Clue.Arrow> = findArrows(solution)
        val cages: List<Clue.Cage> = findCages(solution)
        val dots: List<Clue.Dot> = findDots(solution)
        val xvs: List<Clue.Xv> = findXvs(solution)
    }

    /**
     * Cells and diagonal crossings already taken by lines. Cages and edge marks
     * use their own space, so a dot may sit on a thermometer.
     */
    private class LineSpace {
        private val used = HashSet<Int>()
        private val edges = HashSet<Pair<Int, Int>>()
        private val diagonals = HashSet<Int>()
        private val centroids = ArrayList<Pair<Int, Int>>()
        private val kept = ArrayList<Clue>()

        fun clues(): List<Clue> = kept

        fun fits(group: List<Clue>): Boolean {
            val cells = HashSet<Int>()
            val groupEdges = HashSet<Pair<Int, Int>>()
            val blocks = HashSet<Int>()
            for (clue in group) {
                if (clue.claimsCells()) {
                    for (cell in clue.cells) if (!cells.add(cell) || cell in used) return false
                }
                val edge = clue.edge()
                if (edge != null && (!groupEdges.add(edge) || edge in edges)) return false
                val path = clue.line() ?: continue
                val more = diagonalBlocks(path) ?: return false
                for (block in more) if (!blocks.add(block) || block in diagonals) return false
            }
            return true
        }

        fun tooClose(group: List<Clue>): Boolean {
            val centers = group.map { centroid(it.cells) }
            return centers.any { center -> centroids.any { !separated(center, it) } } ||
                centers.zipWithNext().any { (left, right) -> !separated(left, right) }
        }

        fun take(group: List<Clue>) {
            for (clue in group) {
                if (clue.claimsCells()) used += clue.cells
                clue.edge()?.let { edges += it }
                centroids += centroid(clue.cells)
                kept += clue
                val path = clue.line() ?: continue
                diagonals += diagonalBlocks(path).orEmpty()
            }
        }
    }

    private fun IntRange.draw(): Int = if (last <= 0) 0 else random.nextInt(first, last + 1)
}

private fun Recipe.wantsClues(): Boolean =
    thermos.last > 0 || arrows.last > 0 || cages.last > 0 || dots.last > 0 || xv.last > 0

private fun IntRange.least(): Int = if (last <= 0) 0 else first

private fun increasing(solution: IntArray, path: List<Int>): Boolean =
    path.zipWithNext().all { (from, to) -> solution[to] > solution[from] }

private fun validArrow(solution: IntArray, arrow: Clue.Arrow): Boolean {
    if (arrow.shaft.size !in 2..3 || arrow.bulb in arrow.shaft) return false
    val path = listOf(arrow.bulb) + arrow.shaft
    if (path.distinct().size != path.size) return false
    if (countTurns(path) > 1 || reverses(path)) return false
    if (path.zipWithNext().any { (from, to) -> to !in Board.neighbours(from, diagonal = true) }) return false
    return arrow.shaft.sumOf { solution[it] } == solution[arrow.bulb]
}

private fun sortedCells(cells: List<Int>): List<Int> =
    cells.sortedWith(compareBy({ Board.row(it) }, { Board.col(it) }))

private fun orderedEdge(a: Int, b: Int): Pair<Int, Int> = if (a < b) a to b else b to a

private fun Clue.claimsCells(): Boolean = this is Clue.Thermo || this is Clue.Arrow || this is Clue.Cage

private fun Clue.line(): List<Int>? = when (this) {
    is Clue.Thermo -> path
    is Clue.Arrow -> listOf(bulb) + shaft
    else -> null
}

private fun Clue.edge(): Pair<Int, Int>? = when (this) {
    is Clue.Dot -> orderedEdge(a, b)
    is Clue.Xv -> orderedEdge(a, b)
    else -> null
}

private fun dotBetween(solution: IntArray, a: Int, b: Int): Clue.Dot? {
    if (b !in Board.neighbours(a, diagonal = false)) return null
    val left = solution[a]
    val right = solution[b]
    val white = kotlin.math.abs(left - right) == 1
    val black = left == 2 * right || right == 2 * left
    return when {
        black -> Clue.Dot(a, b, black = true)
        white -> Clue.Dot(a, b, black = false)
        else -> null
    }
}

private fun xvBetween(solution: IntArray, a: Int, b: Int): Clue.Xv? {
    if (b !in Board.neighbours(a, diagonal = false)) return null
    return when (solution[a] + solution[b]) {
        10 -> Clue.Xv(a, b, x = true)
        5 -> Clue.Xv(a, b, x = false)
        else -> null
    }
}

private fun findThermos(solution: IntArray, lengths: IntRange = 3..6, maxTurns: Int = 1): List<Clue.Thermo> {
    val found = LinkedHashSet<List<Int>>()
    val minLen = lengths.first.coerceAtLeast(2)
    val maxLen = lengths.last.coerceAtLeast(minLen)
    for (start in 0 until Board.CELLS) {
        val path = mutableListOf(start)
        fun walk() {
            if (path.size >= minLen) found += path.toList()
            if (path.size >= maxLen) return
            for (next in Board.neighbours(path.last(), diagonal = true)) {
                if (next in path || solution[next] <= solution[path.last()]) continue
                path += next
                if (countTurns(path) <= maxTurns && !reverses(path)) walk()
                path.removeAt(path.lastIndex)
            }
        }
        walk()
    }
    return found.map { Clue.Thermo(it) }
}

private fun findArrows(solution: IntArray): List<Clue.Arrow> {
    val found = LinkedHashSet<Clue.Arrow>()
    for (bulb in 0 until Board.CELLS) {
        val target = solution[bulb]
        if (target < 3) continue
        val path = mutableListOf(bulb)
        fun walk(sum: Int) {
            val shaft = path.size - 1
            if (shaft in 2..3 && sum == target) found += Clue.Arrow(bulb, path.drop(1).toList())
            if (shaft == 3) return
            for (next in Board.neighbours(path.last(), diagonal = true)) {
                if (next in path) continue
                val digit = solution[next]
                if (sum + digit > target) continue
                path += next
                if (countTurns(path) <= 1 && !reverses(path)) walk(sum + digit)
                path.removeAt(path.lastIndex)
            }
        }
        walk(0)
    }
    return found.toList()
}

private val CAGE_SHAPES: List<List<Pair<Int, Int>>> = listOf(
    listOf(0 to 0, 0 to 1),
    listOf(0 to 0, 1 to 0),
    listOf(0 to 0, 0 to 1, 0 to 2),
    listOf(0 to 0, 1 to 0, 2 to 0),
    listOf(0 to 0, 0 to 1, 1 to 0),
    listOf(0 to 0, 0 to 1, 1 to 1),
    listOf(0 to 0, 1 to 0, 1 to 1),
    listOf(0 to 1, 1 to 0, 1 to 1),
    listOf(0 to 0, 0 to 1, 1 to 0, 1 to 1),
    listOf(0 to 0, 0 to 1, 0 to 2, 0 to 3),
    listOf(0 to 0, 1 to 0, 2 to 0, 3 to 0),
    listOf(0 to 0, 1 to 0, 2 to 0, 2 to 1),
    listOf(0 to 0, 0 to 1, 0 to 2, 1 to 2),
    listOf(0 to 1, 1 to 1, 2 to 0, 2 to 1),
    listOf(0 to 0, 1 to 0, 1 to 1, 1 to 2),
)

private fun findCages(solution: IntArray): List<Clue.Cage> {
    val found = LinkedHashMap<Set<Int>, Clue.Cage>()
    for (shape in CAGE_SHAPES) {
        for (row in 0 until Board.SIZE) {
            for (col in 0 until Board.SIZE) {
                val cells = shape.map { (dr, dc) ->
                    val nextRow = row + dr
                    val nextCol = col + dc
                    if (nextRow !in 0 until Board.SIZE || nextCol !in 0 until Board.SIZE) -1
                    else nextRow * Board.SIZE + nextCol
                }
                if (cells.any { it < 0 } || cells.distinct().size != cells.size) continue
                if (cells.map { solution[it] }.distinct().size != cells.size) continue
                val key = cells.toSet()
                if (key in found) continue
                found[key] = Clue.Cage(sortedCells(cells), cells.sumOf { solution[it] })
            }
        }
    }
    return found.values.toList()
}

private fun findDots(solution: IntArray): List<Clue.Dot> =
    Board.orthogonalEdges().mapNotNull { (a, b) -> dotBetween(solution, a, b) }

private fun findXvs(solution: IntArray): List<Clue.Xv> =
    Board.orthogonalEdges().mapNotNull { (a, b) -> xvBetween(solution, a, b) }

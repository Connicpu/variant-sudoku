package dev.connie.sudoku.generator

import dev.connie.sudoku.model.AntiKingSpec
import dev.connie.sudoku.model.NegativeSumSpec
import dev.connie.sudoku.model.AntiKnightSpec
import dev.connie.sudoku.model.AntiQueenSpec
import dev.connie.sudoku.model.ArrowFeature
import dev.connie.sudoku.model.ArrowSpec
import dev.connie.sudoku.model.ArrowsSpec
import dev.connie.sudoku.model.CageFeature
import dev.connie.sudoku.model.CageSpec
import dev.connie.sudoku.model.ConstraintSpec
import dev.connie.sudoku.model.DigitEdge
import dev.connie.sudoku.model.EdgeFeature
import dev.connie.sudoku.model.Feature
import dev.connie.sudoku.model.Fog
import dev.connie.sudoku.model.GeneratorInfo
import dev.connie.sudoku.model.KillerSpec
import dev.connie.sudoku.model.KropkiSpec
import dev.connie.sudoku.model.LineFeature
import dev.connie.sudoku.model.NonconsecutiveSpec
import dev.connie.sudoku.model.Puzzle
import dev.connie.sudoku.model.ThermometerSpec
import dev.connie.sudoku.model.XvSpec

/** 9×9 geometry shared by the generator. Cells are row-major indexes 0..80. */
internal object Board {
    const val SIZE = 9
    const val CELLS = 81

    fun row(cell: Int) = cell / SIZE
    fun col(cell: Int) = cell % SIZE
    fun box(cell: Int) = (row(cell) / 3) * 3 + col(cell) / 3
    fun address(cell: Int) = "r${row(cell) + 1}c${col(cell) + 1}"

    fun neighbours(cell: Int, diagonal: Boolean): List<Int> {
        val out = ArrayList<Int>(8)
        for (dr in -1..1) for (dc in -1..1) {
            if (dr == 0 && dc == 0) continue
            if (!diagonal && dr != 0 && dc != 0) continue
            val r = row(cell) + dr
            val c = col(cell) + dc
            if (r in 0 until SIZE && c in 0 until SIZE) out += r * SIZE + c
        }
        return out
    }

    fun orthogonalEdges(): List<Pair<Int, Int>> = buildList {
        for (cell in 0 until CELLS) {
            if (col(cell) < SIZE - 1) add(cell to cell + 1)
            if (row(cell) < SIZE - 1) add(cell to cell + SIZE)
        }
    }

    /** The 2×2 block a diagonal step crosses, so two diagonals never cross in one block. */
    fun diagonalBlock(a: Int, b: Int): Int? {
        if (row(a) == row(b) || col(a) == col(b)) return null
        return minOf(row(a), row(b)) * SIZE + minOf(col(a), col(b))
    }
}

/** Rules that apply to the whole grid and draw nothing. */
enum class GlobalRule(val wire: String) {
    AntiKnight("anti-knight"),
    AntiKing("anti-king"),
    Queen9("anti-queen"),
    Adjacent9("negative-sum"),
    Nonconsecutive("nonconsecutive"),
}

/** One drawn clue, read off the solved grid. */
sealed interface Clue {
    val cells: List<Int>

    data class Thermo(val path: List<Int>) : Clue {
        override val cells get() = path
    }

    data class Arrow(val bulb: Int, val shaft: List<Int>) : Clue {
        override val cells get() = listOf(bulb) + shaft
    }

    data class Cage(override val cells: List<Int>, val sum: Int) : Clue

    /** A kropki dot: white joins consecutive digits, black a 1:2 ratio. */
    data class Dot(val a: Int, val b: Int, val black: Boolean) : Clue {
        override val cells get() = listOf(a, b)
    }

    /** X joins digits summing to 10, V digits summing to 5. */
    data class Xv(val a: Int, val b: Int, val x: Boolean) : Clue {
        override val cells get() = listOf(a, b)
    }
}

/** A solved grid with the rules and clues chosen for it. */
data class Design(
    val solution: IntArray,
    val globals: Set<GlobalRule>,
    val clues: List<Clue>,
    val fog: Boolean,
) {
    fun withClues(next: List<Clue>) = copy(clues = next)

    fun constraints(): List<ConstraintSpec> = buildList {
        addAll(Puzzle.classicHouses())
        if (GlobalRule.AntiKnight in globals) add(AntiKnightSpec())
        if (GlobalRule.AntiKing in globals) add(AntiKingSpec())
        if (GlobalRule.Queen9 in globals) add(AntiQueenSpec(digits = listOf(9)))
        if (GlobalRule.Adjacent9 in globals) add(NegativeSumSpec(sums = listOf(9)))
        if (GlobalRule.Nonconsecutive in globals) add(NonconsecutiveSpec())
        val thermos = clues.filterIsInstance<Clue.Thermo>()
        if (thermos.isNotEmpty()) add(ThermometerSpec(lines = thermos.map { t -> t.path.map(Board::address) }))
        val arrows = clues.filterIsInstance<Clue.Arrow>()
        if (arrows.isNotEmpty()) {
            add(ArrowsSpec(arrows = arrows.map { ArrowSpec(listOf(Board.address(it.bulb)), listOf(it.shaft.map(Board::address))) }))
        }
        val cages = clues.filterIsInstance<Clue.Cage>()
        if (cages.isNotEmpty()) add(KillerSpec(cages = cages.map { CageSpec(it.cells.map(Board::address), it.sum) }))
        val dots = clues.filterIsInstance<Clue.Dot>()
        if (dots.isNotEmpty()) {
            add(
                KropkiSpec(
                    white = dots.filter { !it.black }.map { DigitEdge(listOf(Board.address(it.a), Board.address(it.b))) },
                    black = dots.filter { it.black }.map { DigitEdge(listOf(Board.address(it.a), Board.address(it.b))) },
                ),
            )
        }
        val xvs = clues.filterIsInstance<Clue.Xv>()
        if (xvs.isNotEmpty()) {
            add(
                XvSpec(
                    x = xvs.filter { it.x }.map { listOf(Board.address(it.a), Board.address(it.b)) },
                    v = xvs.filter { !it.x }.map { listOf(Board.address(it.a), Board.address(it.b)) },
                ),
            )
        }
    }

    fun features(): List<Feature> = clues.mapIndexed { index, clue ->
        when (clue) {
            is Clue.Thermo -> LineFeature("thermo-$index", clue.path.map(Board::address), style = "thermometer", color = LINE_GREY)
            is Clue.Arrow -> ArrowFeature("arrow-$index", listOf(Board.address(clue.bulb)), listOf(clue.shaft.map(Board::address)), color = LINE_GREY)
            is Clue.Cage -> CageFeature("cage-$index", clue.cells.map(Board::address), clue.sum)
            is Clue.Dot -> EdgeFeature(
                "dot-$index",
                listOf(Board.address(clue.a), Board.address(clue.b)),
                if (clue.black) "kropki-black" else "kropki-white",
                color = if (clue.black) "#000000" else "#FFFFFF",
            )
            is Clue.Xv -> EdgeFeature("xv-$index", listOf(Board.address(clue.a), Board.address(clue.b)), if (clue.x) "xv-x" else "xv-v")
        }
    }

    /** The puzzle the player sees. [givens] are cell indexes whose solution digit is printed. */
    fun puzzle(
        id: String,
        title: String,
        givens: Collection<Int>,
        info: GeneratorInfo? = null,
        withSolution: Boolean = true,
    ): Puzzle = Puzzle(
        id = id,
        title = title,
        author = AUTHOR,
        rules = rulesText(),
        rows = 9,
        cols = 9,
        digits = (1..9).toList(),
        boxRows = 3,
        boxCols = 3,
        givens = givens.sorted().associate { Board.address(it) to solution[it] },
        solution = if (withSolution) solution.toList() else null,
        features = features(),
        constraints = constraints(),
        fog = if (fog) Fog(lights = emptyList()) else null,
        source = if (info != null) "generated" else null,
        generator = info,
    )

    /** Rules prose in the catalog's usual "Normal sudoku rules apply." style. */
    fun rulesText(): String = buildList {
        add("Normal sudoku rules apply.")
        if (GlobalRule.AntiKnight in globals) add("Cells a knight's move apart cannot contain the same digit.")
        if (GlobalRule.AntiKing in globals) add("Cells a king's move apart cannot contain the same digit.")
        if (GlobalRule.Queen9 in globals) add("The digit 9 cannot repeat along a diagonal.")
        if (GlobalRule.Adjacent9 in globals) add("No two orthogonally adjacent cells sum to 9.")
        if (GlobalRule.Nonconsecutive in globals) add("Orthogonally adjacent cells cannot contain consecutive digits.")
        if (clues.any { it is Clue.Thermo }) add("Along each thermometer, digits strictly increase from the bulb end.")
        if (clues.any { it is Clue.Arrow }) add("Digits along an arrow sum to the digit in its circle.")
        if (clues.any { it is Clue.Cage }) add("Digits in a cage sum to the small total and do not repeat within the cage.")
        val dots = clues.filterIsInstance<Clue.Dot>()
        if (dots.any { !it.black }) add("Digits joined by a white dot are consecutive.")
        if (dots.any { it.black }) add("Digits joined by a black dot are in a 1:2 ratio.")
        if (dots.isNotEmpty()) add("Not all dots are given.")
        val xvs = clues.filterIsInstance<Clue.Xv>()
        if (xvs.any { it.x }) add("Digits joined by an X sum to 10.")
        if (xvs.any { !it.x }) add("Digits joined by a V sum to 5.")
        if (xvs.isNotEmpty()) add("Not all Xs and Vs are given.")
        if (fog) add("The grid is covered in fog. Placing a correct digit clears the fog from that cell and the cells around it.")
    }.joinToString(" ")

    override fun equals(other: Any?): Boolean =
        other is Design && solution.contentEquals(other.solution) && globals == other.globals && clues == other.clues && fog == other.fog

    override fun hashCode(): Int = solution.contentHashCode() * 31 + clues.hashCode()

    companion object {
        const val AUTHOR = "Philline (generated)"
        const val LINE_GREY = "#CFCFCF"
    }
}

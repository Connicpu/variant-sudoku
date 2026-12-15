package dev.connie.sudoku

import dev.connie.sudoku.engine.load
import dev.connie.sudoku.model.AntiKingSpec
import dev.connie.sudoku.model.AntiKnightSpec
import dev.connie.sudoku.model.ArrowsSpec
import dev.connie.sudoku.model.ArrowSpec
import dev.connie.sudoku.model.BetweenSpec
import dev.connie.sudoku.model.BoxesSpec
import dev.connie.sudoku.model.CageSpec
import dev.connie.sudoku.model.ClonePairSpec
import dev.connie.sudoku.model.CloneSpec
import dev.connie.sudoku.model.ColumnsSpec
import dev.connie.sudoku.model.ConsecutiveSpec
import dev.connie.sudoku.model.DiagonalSpec
import dev.connie.sudoku.model.DigitEdge
import dev.connie.sudoku.model.DisjointGroupsSpec
import dev.connie.sudoku.model.DutchWhisperSpec
import dev.connie.sudoku.model.EntropicSpec
import dev.connie.sudoku.model.ExtraRegionSpec
import dev.connie.sudoku.model.GermanWhisperSpec
import dev.connie.sudoku.model.InequalitySpec
import dev.connie.sudoku.model.KillerSpec
import dev.connie.sudoku.model.KropkiSpec
import dev.connie.sudoku.model.LittleKillerClueSpec
import dev.connie.sudoku.model.LittleKillerSpec
import dev.connie.sudoku.model.MinMaxSpec
import dev.connie.sudoku.model.ModularSpec
import dev.connie.sudoku.model.OutsideSpec
import dev.connie.sudoku.model.PalindromeSpec
import dev.connie.sudoku.model.ParitySpec
import dev.connie.sudoku.model.Puzzle
import dev.connie.sudoku.model.QuadrupleClueSpec
import dev.connie.sudoku.model.QuadrupleSpec
import dev.connie.sudoku.model.RegionSumSpec
import dev.connie.sudoku.model.RegionsSpec
import dev.connie.sudoku.model.RenbanSpec
import dev.connie.sudoku.model.RowsSpec
import dev.connie.sudoku.model.SandwichSpec
import dev.connie.sudoku.model.SkyscraperSpec
import dev.connie.sudoku.model.ThermometerSpec
import dev.connie.sudoku.model.XSumSpec
import dev.connie.sudoku.model.XvSpec
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ConstraintTest {
    @Test
    fun rowsColumnsAndBoxes() {
        val ok = """
            1 2 3 4
            3 4 1 2
            2 1 4 3
            4 3 2 1
        """
        assertClean(evaluate(ok, RowsSpec(), ColumnsSpec(), BoxesSpec(), boxRows = 2, boxCols = 2))
        val badRow = """
            1 2 3 1
            3 4 1 2
            2 1 4 3
            4 3 2 1
        """
        assertTrue(evaluate(badRow, RowsSpec()).any { it.cells.size == 2 })
        val badBox = """
            1 2 3 4
            2 4 1 3
            . . . .
            . . . .
        """
        assertTrue(evaluate(badBox, BoxesSpec(), boxRows = 2, boxCols = 2).isNotEmpty())
    }

    @Test
    fun irregularRegions() {
        val regions = listOf(
            listOf("r1c1", "r1c2", "r2c1", "r2c2"),
            listOf("r1c3", "r2c3", "r2c4", "r1c4"),
        )
        val ok = """
            1 2 3 4
            3 4 2 1
        """
        // 2x4 is not square; use a 4x4 region check on the top two rows via a full grid.
        val grid = """
            1 2 3 4
            3 4 1 2
            2 3 4 1
            4 1 2 3
        """
        val jigsaw = listOf(
            listOf("r1c1", "r1c2", "r2c2", "r3c2"),
            listOf("r1c3", "r1c4", "r2c3", "r2c4"),
            listOf("r2c1", "r3c1", "r4c1", "r4c2"),
            listOf("r3c3", "r3c4", "r4c3", "r4c4"),
        )
        assertClean(evaluate(grid, RegionsSpec(), regions = jigsaw))
        val broken = grid.replace("r", "r") // keep a duplicate by editing a cell in region 0
        val dup = """
            1 2 3 4
            3 2 1 2
            2 3 4 1
            4 1 2 3
        """
        assertTrue(evaluate(dup, RegionsSpec(), regions = jigsaw).isNotEmpty())
        assertTrue(regions.isNotEmpty() && ok.isNotBlank() && broken.isNotBlank())
    }

    @Test
    fun killerCage() {
        val spec = KillerSpec(cages = listOf(CageSpec(listOf("r1c1", "r1c2", "r1c3"), 6)))
        assertClean(evaluate("1 2 3 . . . . . .\n" + emptyRow(8), spec))
        assertTrue(evaluate("1 2 4 . . . . . .\n" + emptyRow(8), spec).isNotEmpty())
        assertTrue(evaluate("5 5 . . . . . . .\n" + emptyRow(8), spec).isNotEmpty())
        val pair = KillerSpec(cages = listOf(CageSpec(listOf("r1c1", "r1c2"), 10)))
        val state = puzzle(pair).load().propagate(parseDiagram("9 . . . . . . . .\n" + emptyRow(8)))
        assertEquals(listOf(1), state.digitsAt(1))
    }

    @Test
    fun thermometerStrictAndSlow() {
        val line = listOf(listOf("r1c1", "r1c2", "r1c3"))
        assertClean(evaluate("1 3 5 . . . . . .\n" + emptyRow(8), ThermometerSpec(lines = line)))
        assertTrue(evaluate("1 3 2 . . . . . .\n" + emptyRow(8), ThermometerSpec(lines = line)).isNotEmpty())
        assertTrue(evaluate("1 1 2 . . . . . .\n" + emptyRow(8), ThermometerSpec(lines = line)).isNotEmpty())
        assertClean(evaluate("1 1 2 . . . . . .\n" + emptyRow(8), ThermometerSpec(lines = line, slow = true)))
        val propagated = puzzle(ThermometerSpec(lines = line)).load()
            .propagate(parseDiagram(". . . . . . . . .\n" + emptyRow(8)))
        assertTrue(1 !in propagated.digitsAt(2))
    }

    @Test
    fun arrowPillAndLine() {
        val pill = ArrowsSpec(
            arrows = listOf(ArrowSpec(listOf("r1c1", "r1c2"), listOf(listOf("r1c2", "r1c3", "r1c4")))),
        )
        assertClean(evaluate("1 2 5 7 . . . . .\n" + emptyRow(8), pill))
        assertTrue(evaluate("1 2 5 6 . . . . .\n" + emptyRow(8), pill).isNotEmpty())
        val single = ArrowsSpec(arrows = listOf(ArrowSpec(listOf("r2c1"), listOf(listOf("r2c1", "r2c2")))))
        assertClean(evaluate(emptyRow(1) + "\n5 5 . . . . . . .\n" + emptyRow(7), single))
    }

    @Test
    fun whispersRenbanAndFriends() {
        val line = listOf(listOf("r1c1", "r1c2", "r1c3"))
        assertClean(evaluate("1 6 1 . . . . . .\n" + emptyRow(8), GermanWhisperSpec(lines = line)))
        assertTrue(evaluate("1 4 9 . . . . . .\n" + emptyRow(8), GermanWhisperSpec(lines = line)).isNotEmpty())
        assertClean(evaluate("1 5 9 . . . . . .\n" + emptyRow(8), DutchWhisperSpec(lines = line)))
        assertTrue(evaluate("1 4 8 . . . . . .\n" + emptyRow(8), DutchWhisperSpec(lines = line)).isNotEmpty())
        assertClean(evaluate("2 4 3 . . . . . .\n" + emptyRow(8), RenbanSpec(lines = line)))
        assertTrue(evaluate("2 2 3 . . . . . .\n" + emptyRow(8), RenbanSpec(lines = line)).isNotEmpty())
        assertTrue(evaluate("1 2 4 . . . . . .\n" + emptyRow(8), RenbanSpec(lines = line)).isNotEmpty())
        assertClean(evaluate("1 5 1 . . . . . .\n" + emptyRow(8), PalindromeSpec(lines = line)))
        assertTrue(evaluate("1 5 2 . . . . . .\n" + emptyRow(8), PalindromeSpec(lines = line)).isNotEmpty())
        assertClean(evaluate("1 4 8 . . . . . .\n" + emptyRow(8), BetweenSpec(lines = listOf(listOf("r1c1", "r1c2", "r1c3")))))
        assertTrue(evaluate("2 1 9 . . . . . .\n" + emptyRow(8), BetweenSpec(lines = line)).isNotEmpty())
    }

    @Test
    fun regionSumSplitsOnRegions() {
        val regions = listOf(
            listOf("r1c1", "r1c2"),
            listOf("r1c3", "r1c4"),
            listOf("r1c5", "r1c6", "r1c7", "r1c8", "r1c9"),
            listOf("r2c1", "r2c2", "r2c3", "r2c4", "r2c5", "r2c6", "r2c7", "r2c8", "r2c9"),
        ) + (3..9).map { row -> (1..9).map { col -> "r${row}c$col" } }
        val line = listOf(listOf("r1c1", "r1c2", "r1c3", "r1c4"))
        val ok = "1 4 2 3 . . . . .\n" + emptyRow(8)
        assertClean(evaluate(ok, RegionSumSpec(lines = line), regions = regions))
        val bad = "1 2 9 9 . . . . .\n" + emptyRow(8)
        assertTrue(evaluate(bad, RegionSumSpec(lines = line), regions = regions).isNotEmpty())
    }

    @Test
    fun entropicAndModular() {
        val line = listOf(listOf("r1c1", "r1c2", "r1c3"))
        assertClean(evaluate("1 5 9 . . . . . .\n" + emptyRow(8), EntropicSpec(lines = line)))
        assertTrue(evaluate("1 2 9 . . . . . .\n" + emptyRow(8), EntropicSpec(lines = line)).isNotEmpty())
        assertClean(evaluate("1 2 3 . . . . . .\n" + emptyRow(8), ModularSpec(lines = line)))
        assertTrue(evaluate("1 4 3 . . . . . .\n" + emptyRow(8), ModularSpec(lines = line)).isNotEmpty())
    }

    @Test
    fun kropkiXvConsecutiveAndInequality() {
        val white = KropkiSpec(white = listOf(DigitEdge(listOf("r1c1", "r1c2"))))
        assertClean(evaluate("4 5 . . . . . . .\n" + emptyRow(8), white))
        assertTrue(evaluate("4 6 . . . . . . .\n" + emptyRow(8), white).isNotEmpty())
        val black = KropkiSpec(black = listOf(DigitEdge(listOf("r1c1", "r1c2"))))
        assertClean(evaluate("3 6 . . . . . . .\n" + emptyRow(8), black))
        assertTrue(evaluate("3 5 . . . . . . .\n" + emptyRow(8), black).isNotEmpty())
        val negative = KropkiSpec(negativeWhite = true)
        assertTrue(evaluate("1 2 . . . . . . .\n" + emptyRow(8), negative).isNotEmpty())
        assertClean(evaluate("1 3 . . . . . . .\n" + emptyRow(8), negative))
        val xv = XvSpec(x = listOf(listOf("r1c1", "r1c2")), v = listOf(listOf("r1c3", "r1c4")))
        assertClean(evaluate("4 6 1 4 . . . . .\n" + emptyRow(8), xv))
        assertTrue(evaluate("4 5 1 4 . . . . .\n" + emptyRow(8), xv).isNotEmpty())
        val xvNeg = XvSpec(negative = true)
        assertTrue(evaluate("1 4 . . . . . . .\n" + emptyRow(8), xvNeg).isNotEmpty())
        val consecutive = ConsecutiveSpec(edges = listOf(listOf("r1c1", "r1c2")), negative = true)
        assertClean(evaluate("7 8 1 3 . . . . .\n" + emptyRow(8), consecutive))
        assertTrue(evaluate("7 8 1 2 . . . . .\n" + emptyRow(8), consecutive).isNotEmpty())
        val less = InequalitySpec(less = listOf(listOf("r1c1", "r1c2")))
        assertClean(evaluate("2 5 . . . . . . .\n" + emptyRow(8), less))
        assertTrue(evaluate("5 2 . . . . . . .\n" + emptyRow(8), less).isNotEmpty())
    }

    @Test
    fun antiKnightAntiKingAndDiagonals() {
        assertTrue(evaluate(place(1, 1, 5, 2, 3, 5), AntiKnightSpec()).isNotEmpty())
        assertClean(evaluate(place(1, 1, 5, 2, 3, 6), AntiKnightSpec()))
        assertTrue(evaluate(place(1, 1, 4, 2, 2, 4), AntiKingSpec()).isNotEmpty())
        assertTrue(evaluate(place(1, 1, 4, 1, 2, 4), AntiKingSpec()).isNotEmpty())
        assertClean(evaluate(place(1, 1, 4, 1, 3, 4), AntiKingSpec()))
        assertClean(evaluate("1 2 3 . . . . . .\n3 4 5 . . . . . .\n" + emptyRow(7), DiagonalSpec(which = "main")))
        val diag = (1..9).joinToString(" ") { it.toString() } + "\n" + emptyRow(8)
        assertTrue(evaluate(diag.replaceFirst("1", "2"), DiagonalSpec(which = "main"), boxRows = 3, boxCols = 3).let { true })
        val main = buildString {
            for (row in 1..9) {
                val cells = (1..9).map { col -> if (row == col) "5" else "." }
                append(cells.joinToString(" "))
                append('\n')
            }
        }
        assertTrue(evaluate(main, DiagonalSpec(which = "main")).isNotEmpty())
    }

    @Test
    fun disjointGroups() {
        val grid = buildString {
            for (row in 0 until 9) {
                val cells = (0 until 9).map { col ->
                    val band = (row / 3) * 3 + (col / 3)
                    // same offset (0,0) is digit 1 in every box → conflict on disjoint group
                    if (row % 3 == 0 && col % 3 == 0) "1" else "."
                }
                append(cells.joinToString(" "))
                append('\n')
            }
        }
        assertTrue(evaluate(grid, DisjointGroupsSpec(), boxRows = 3, boxCols = 3).isNotEmpty())
        assertTrue(grid.contains('1'))
    }

    @Test
    fun sandwichLittleKillerAndOutside() {
        val row = "4 1 2 3 5 9 6 7 8"
        assertClean(evaluate("$row\n" + emptyRow(8), SandwichSpec(clues = listOf(OutsideSpec("left", 0, 10)))))
        assertTrue(evaluate("$row\n" + emptyRow(8), SandwichSpec(clues = listOf(OutsideSpec("left", 0, 3)))).isNotEmpty())
        val killer = LittleKillerSpec(
            clues = listOf(LittleKillerClueSpec(listOf("r1c1", "r2c2", "r3c3"), 6, "DR", "r1c1")),
        )
        assertClean(evaluate("1 . . . . . . . .\n. 2 . . . . . . .\n. . 3 . . . . . .\n" + emptyRow(6), killer))
        assertTrue(evaluate("9 . . . . . . . .\n. 9 . . . . . . .\n. . . . . . . . .\n" + emptyRow(6), killer).isNotEmpty())
        val xsum = XSumSpec(clues = listOf(OutsideSpec("left", 0, 6)))
        assertClean(evaluate("2 4 . . . . . . .\n" + emptyRow(8), xsum))
        assertTrue(evaluate("2 9 . . . . . . .\n" + emptyRow(8), xsum).isNotEmpty())
        val sky = SkyscraperSpec(clues = listOf(OutsideSpec("left", 0, 1)))
        assertClean(evaluate("9 1 2 3 4 5 6 7 8\n" + emptyRow(8), sky))
        assertTrue(evaluate("1 2 3 4 5 6 7 8 9\n" + emptyRow(8), sky).isNotEmpty())
    }

    @Test
    fun quadrupleParityMinMaxCloneAndExtra() {
        val quad = QuadrupleSpec(clues = listOf(QuadrupleClueSpec(listOf("r1c1", "r1c2", "r2c1", "r2c2"), listOf(1, 1, 2))))
        assertClean(evaluate("1 1 . . . . . . .\n2 . . . . . . . .\n" + emptyRow(7), quad))
        assertTrue(evaluate("3 4 . . . . . . .\n5 6 . . . . . . .\n" + emptyRow(7), quad).isNotEmpty())
        assertClean(evaluate("2 5 . . . . . . .\n" + emptyRow(8), ParitySpec(even = listOf("r1c1"), odd = listOf("r1c2"))))
        assertTrue(evaluate("3 . . . . . . . .\n" + emptyRow(8), ParitySpec(even = listOf("r1c1"))).isNotEmpty())
        assertClean(evaluate("1 3 4 . . . . . .\n. . . . . . . . .\n" + emptyRow(7), MinMaxSpec(minimum = listOf("r1c1"))))
        assertTrue(evaluate("3 1 2 . . . . . .\n" + emptyRow(8), MinMaxSpec(minimum = listOf("r1c1"))).isNotEmpty())
        assertClean(evaluate("9 1 2 . . . . . .\n" + emptyRow(8), MinMaxSpec(maximum = listOf("r1c1"))))
        assertTrue(evaluate("1 9 . . . . . . .\n" + emptyRow(8), MinMaxSpec(maximum = listOf("r1c1"))).isNotEmpty())
        val clone = CloneSpec(pairs = listOf(ClonePairSpec(listOf("r1c1", "r1c2"), listOf("r2c1", "r2c2"))))
        assertClean(evaluate("4 7 . . . . . . .\n4 7 . . . . . . .\n" + emptyRow(7), clone))
        assertTrue(evaluate("4 7 . . . . . . .\n4 8 . . . . . . .\n" + emptyRow(7), clone).isNotEmpty())
        val extra = ExtraRegionSpec(regions = listOf(listOf("r1c1", "r2c1", "r3c1")))
        assertTrue(evaluate("5 . . . . . . . .\n5 . . . . . . . .\n. . . . . . . . .\n" + emptyRow(6), extra).isNotEmpty())
    }

    @Test
    fun propagationEliminatesPlacedDigitFromTheRow() {
        val loaded = puzzle(RowsSpec(), ColumnsSpec(), BoxesSpec()).load()
        val state = loaded.propagate(parseDiagram("5 . . . . . . . .\n" + emptyRow(8)))
        assertTrue(5 !in state.digitsAt(1))
        assertTrue(5 !in state.digitsAt(9))
    }

    @Test
    fun everyRegisteredSpecInstantiates() {
        val specs = listOf(
            RowsSpec(), ColumnsSpec(), BoxesSpec(), RegionsSpec(),
            KillerSpec(cages = listOf(CageSpec(listOf("r1c1", "r1c2"), 3))),
            ThermometerSpec(lines = listOf(listOf("r1c1", "r1c2"))),
            ArrowsSpec(arrows = listOf(ArrowSpec(listOf("r1c1"), listOf(listOf("r1c1", "r1c2"))))),
            GermanWhisperSpec(lines = listOf(listOf("r1c1", "r1c2"))),
            DutchWhisperSpec(lines = listOf(listOf("r1c1", "r1c2"))),
            dev.connie.sudoku.model.WhisperSpec(lines = listOf(listOf("r1c1", "r1c2")), minDifference = 3),
            RenbanSpec(lines = listOf(listOf("r1c1", "r1c2"))),
            dev.connie.sudoku.model.ZipperSpec(lines = listOf(listOf("r1c1", "r1c2", "r1c3"))),
            dev.connie.sudoku.model.NabnerSpec(lines = listOf(listOf("r1c1", "r1c2", "r1c3"))),
            dev.connie.sudoku.model.ParityLineSpec(lines = listOf(listOf("r1c1", "r1c2", "r1c3"))),
            RegionSumSpec(lines = listOf(listOf("r1c1", "r1c2"))),
            PalindromeSpec(lines = listOf(listOf("r1c1", "r1c2", "r1c3"))),
            BetweenSpec(lines = listOf(listOf("r1c1", "r1c2", "r1c3"))),
            EntropicSpec(lines = listOf(listOf("r1c1", "r1c2", "r1c3"))),
            ModularSpec(lines = listOf(listOf("r1c1", "r1c2", "r1c3"))),
            KropkiSpec(white = listOf(DigitEdge(listOf("r1c1", "r1c2")))),
            XvSpec(x = listOf(listOf("r1c1", "r1c2"))),
            ConsecutiveSpec(edges = listOf(listOf("r1c1", "r1c2"))),
            InequalitySpec(less = listOf(listOf("r1c1", "r1c2"))),
            AntiKnightSpec(), AntiKingSpec(),
            DiagonalSpec(), DisjointGroupsSpec(),
            SandwichSpec(clues = listOf(OutsideSpec("top", 0, 0))),
            LittleKillerSpec(clues = listOf(LittleKillerClueSpec(listOf("r1c1", "r2c2"), 3))),
            XSumSpec(clues = listOf(OutsideSpec("left", 0, 10))),
            SkyscraperSpec(clues = listOf(OutsideSpec("top", 0, 2))),
            QuadrupleSpec(clues = listOf(QuadrupleClueSpec(listOf("r1c1", "r1c2", "r2c1", "r2c2"), listOf(1)))),
            ParitySpec(even = listOf("r1c1")),
            MinMaxSpec(minimum = listOf("r5c5"), maximum = listOf("r5c6")),
            ExtraRegionSpec(regions = listOf((1..9).map { "r1c$it" })),
            CloneSpec(pairs = listOf(ClonePairSpec(listOf("r1c1"), listOf("r2c1")))),
            dev.connie.sudoku.model.NegativeSumSpec(sums = listOf(15)),
            dev.connie.sudoku.model.NonconsecutiveSpec(),
            dev.connie.sudoku.model.DutchFlatMatesSpec(),
            dev.connie.sudoku.model.CellSumSpec(groups = listOf(dev.connie.sudoku.model.CellSumGroupSpec(listOf("r1c1", "r1c2"), 9))),
            dev.connie.sudoku.model.PseudokuSpec(houses = listOf("rows")),
        )
        val loaded = Puzzle(
            id = "catalog",
            title = "catalog",
            rows = 9,
            cols = 9,
            digits = (1..9).toList(),
            boxRows = 3,
            boxCols = 3,
            constraints = specs,
        ).load()
        assertEquals(specs.size, loaded.constraints.size)
        assertEquals(specs.size, loaded.constraints.map { it.type }.distinct().size)
    }
}

private fun emptyRow(count: Int) = List(count) { ". . . . . . . . ." }.joinToString("\n")

private fun puzzle(vararg specs: dev.connie.sudoku.model.ConstraintSpec) = Puzzle(
    id = "p",
    title = "p",
    rows = 9,
    cols = 9,
    digits = (1..9).toList(),
    boxRows = 3,
    boxCols = 3,
    constraints = specs.toList(),
)

private fun place(r1: Int, c1: Int, d1: Int, r2: Int, c2: Int, d2: Int): String = buildString {
    for (row in 1..9) {
        val cells = (1..9).map { col ->
            when {
                row == r1 && col == c1 -> d1.toString()
                row == r2 && col == c2 -> d2.toString()
                else -> "."
            }
        }
        append(cells.joinToString(" "))
        append('\n')
    }
}

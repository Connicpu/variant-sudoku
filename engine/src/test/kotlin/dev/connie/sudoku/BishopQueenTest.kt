package dev.connie.sudoku

import dev.connie.sudoku.engine.load
import dev.connie.sudoku.io.PuzzleImporter
import dev.connie.sudoku.io.diagonalAttackSpecs
import dev.connie.sudoku.io.mergeBishopQueen
import dev.connie.sudoku.io.sudokuXMentioned
import dev.connie.sudoku.model.AntiBishopSpec
import dev.connie.sudoku.model.AntiQueenSpec
import dev.connie.sudoku.model.DiagonalSpec
import dev.connie.sudoku.model.EMPTY
import dev.connie.sudoku.model.Puzzle
import dev.connie.sudoku.samples.SamplePuzzles
import org.junit.jupiter.api.Test
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BishopQueenTest {
    @Test
    fun aBishopRepeatOnAnyDiagonalConflictsAndAnOrthogonalRepeatDoesNot() {
        assertTrue(evaluate(mark(1, 1, 5, 4, 4, 5), AntiBishopSpec()).isNotEmpty())
        assertTrue(evaluate(mark(1, 1, 5, 2, 2, 5), AntiBishopSpec()).isNotEmpty())
        assertTrue(evaluate(mark(1, 1, 5, 1, 2, 5), AntiBishopSpec()).isEmpty())
        assertTrue(evaluate(mark(1, 1, 5, 4, 4, 6), AntiBishopSpec()).isEmpty())
        assertTrue(evaluate(mark(1, 1, 5, 4, 4, 5), AntiQueenSpec()).isNotEmpty())
    }

    @Test
    fun antiQueenCanBeLimitedToOneDigit() {
        val nines = mark(1, 1, 9, 5, 5, 9)
        val fives = mark(1, 1, 5, 5, 5, 5)
        val queen9 = AntiQueenSpec(digits = listOf(9))
        assertTrue(evaluate(nines, queen9).isNotEmpty())
        assertTrue(evaluate(fives, queen9).isEmpty())
        assertTrue(evaluate(nines, AntiBishopSpec(digits = listOf(7, 8, 9))).isNotEmpty())
        assertTrue(evaluate(fives, AntiBishopSpec(digits = listOf(7, 8, 9))).isEmpty())
    }

    @Test
    fun theSolverClearsOnlyTheRestrictedDigitAlongTheDiagonal() {
        val classic = SamplePuzzles.byId("classic-9")
        val queen = classic.copy(constraints = Puzzle.classicHouses() + AntiQueenSpec(digits = listOf(9)))
        val loaded = queen.load()
        val values = IntArray(81) { EMPTY }
        values[0] = 9
        val state = loaded.propagate(values)
        val far = loaded.grid.index(4, 4)
        assertFalse(state.allows(far, 9))
        assertTrue(state.allows(far, 4))
        assertFalse(far in loaded.seenCells(0))
        assertTrue(far in loaded.seenCells(0, 9))
        assertFalse(far in loaded.seenCells(0, 4))

        val bishop = classic.copy(constraints = Puzzle.classicHouses() + AntiBishopSpec()).load()
        assertTrue(far in bishop.seenCells(0))
        val bishopState = bishop.propagate(values)
        assertFalse(bishopState.allows(far, 9))
        values[0] = 4
        assertFalse(bishop.propagate(values).allows(far, 4))
    }

    @Test
    fun rulesTextAndFlagsRecognizeBishopAndQueenWithoutSwallowingSudokuX() {
        val nine = diagonalAttackSpecs("9s can't repeat along a diagonal.")
        assertEquals(listOf(9), nine.filterIsInstance<AntiQueenSpec>().single().digits)
        assertTrue(nine.none { it is AntiBishopSpec })
        assertFalse(sudokuXMentioned("9s can't repeat along a diagonal."))

        val five = diagonalAttackSpecs("Antiqueen: Cells separated by a (chess) queen's move cannot both contain 5.")
        assertEquals(listOf(5), five.filterIsInstance<AntiQueenSpec>().single().digits)

        val band = diagonalAttackSpecs("Anti-bishop: The digits 7-9 can't be a bishops move away from another identical digit.")
        assertEquals(listOf(7, 8, 9), band.filterIsInstance<AntiBishopSpec>().single().digits)

        val all = diagonalAttackSpecs("Cells a bishop's move apart cannot contain the same digit.")
        assertTrue(all.filterIsInstance<AntiBishopSpec>().single().digits.isEmpty())

        val main = "Each main diagonal (marked in blue) cannot contain a repeated digit."
        assertTrue(diagonalAttackSpecs(main).isEmpty())
        assertTrue(sudokuXMentioned(main))

        val flagged = PuzzleImporter.import(
            """{"size":9,"grid":${emptyGrid()},"antiqueen":[9],"ruleset":"Normal sudoku rules apply."}""",
        ).puzzle
        assertEquals(listOf(9), flagged.constraints.filterIsInstance<AntiQueenSpec>().single().digits)
        assertTrue(flagged.constraints.none { it is DiagonalSpec })

        val bishopFlag = PuzzleImporter.import(
            """{"size":9,"grid":${emptyGrid()},"antibishop":true}""",
        ).puzzle
        assertTrue(bishopFlag.constraints.filterIsInstance<AntiBishopSpec>().single().digits.isEmpty())

        val sudokuX = PuzzleImporter.import(
            """{"size":9,"grid":${emptyGrid()},"diagonal+":true,"diagonal-":true,"ruleset":"Each main diagonal contains 1 to 9 once."}""",
        ).puzzle
        assertTrue(sudokuX.constraints.any { it is DiagonalSpec })
        assertTrue(sudokuX.constraints.none { it is AntiQueenSpec || it is AntiBishopSpec })

        val merged = mergeBishopQueen(
            "The digit 9 obeys anti-queen.",
            queenFlag = emptyList(),
        )
        assertEquals(listOf(9), merged.filterIsInstance<AntiQueenSpec>().single().digits)
    }

    @Test
    fun markedAndGenericDiagonalsStaySudokuX() {
        val knightsArchers = "On the diagonal (marked in blue) digits cannot repeat."
        val xClone = "Digits along the diagonals must not repeat."
        for (rules in listOf(knightsArchers, xClone)) {
            assertTrue(diagonalAttackSpecs(rules).isEmpty(), rules)
            assertTrue(sudokuXMentioned(rules), rules)
            val imported = PuzzleImporter.import(
                """{"size":9,"grid":${emptyGrid()},"diagonal+":true,"diagonal-":true,"ruleset":${jsonString(rules)}}""",
            ).puzzle
            assertTrue(imported.constraints.any { it is DiagonalSpec }, rules)
            assertTrue(imported.constraints.none { it is AntiQueenSpec || it is AntiBishopSpec }, rules)
        }
    }

    @Test
    fun lineLengthAndALocalDiagonalAreNotGlobalAntiQueen() {
        for (rules in listOf(
            "The thermo can be any length.",
            "Lines can be any length.",
            "Arrows can be of any length.",
            "Green cells are Sujiken (no digit is repeated in any diagonal in any direction in this area).",
            "Within the shaded region, no digit repeats on any diagonal.",
        )) {
            assertTrue(diagonalAttackSpecs(rules).isEmpty(), rules)
            val imported = PuzzleImporter.import(
                """{"size":9,"grid":${emptyGrid()},"ruleset":${jsonString(rules)}}""",
            ).puzzle
            assertTrue(imported.constraints.none { it is AntiQueenSpec || it is AntiBishopSpec }, rules)
        }
        val global = diagonalAttackSpecs("No digit repeats on a diagonal of any length.")
        assertTrue(global.filterIsInstance<AntiQueenSpec>().single().digits.isEmpty())
    }

    @Test
    fun queenWordingCanNameASingleDigit() {
        val chess = diagonalAttackSpecs("Queens rules apply to the digit 9.")
        assertEquals(listOf(9), chess.filterIsInstance<AntiQueenSpec>().single().digits)
        assertFalse(sudokuXMentioned("Queens rules apply to the digit 9."))

        val picnic = diagonalAttackSpecs("You cannot repeat the number 9 within a queen's move.")
        assertEquals(listOf(9), picnic.filterIsInstance<AntiQueenSpec>().single().digits)

        val range = diagonalAttackSpecs("Anti-bishop rules apply to digits 7-9.")
        assertEquals(listOf(7, 8, 9), range.filterIsInstance<AntiBishopSpec>().single().digits)
    }

    @Test
    fun bundledSudokuPadPuzzlesDoNotGainABishopOrQueenRule() {
        val directory = File(javaClass.classLoader.getResource("sudokupad")!!.toURI())
        val files = directory.listFiles { file -> file.extension == "scl" }.orEmpty()
        assertTrue(files.isNotEmpty())
        for (file in files) {
            val puzzle = PuzzleImporter.import(file.readText()).puzzle
            assertTrue(
                puzzle.constraints.none { it is AntiQueenSpec || it is AntiBishopSpec },
                file.name,
            )
        }
    }

    private fun jsonString(text: String): String = "\"" + text.replace("\"", "\\\"") + "\""

    private fun emptyGrid(n: Int = 9): String =
        (1..n).joinToString(",", prefix = "[", postfix = "]") {
            (1..n).joinToString(",", prefix = "[", postfix = "]") { "{}" }
        }

    private fun mark(r1: Int, c1: Int, d1: Int, r2: Int, c2: Int, d2: Int): String = buildString {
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
}

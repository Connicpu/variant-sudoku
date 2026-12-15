package dev.connie.sudoku.samples

import dev.connie.sudoku.model.ArrowFeature
import dev.connie.sudoku.model.ArrowsSpec
import dev.connie.sudoku.model.ArrowSpec
import dev.connie.sudoku.model.CageFeature
import dev.connie.sudoku.model.CageSpec
import dev.connie.sudoku.model.CellMarkFeature
import dev.connie.sudoku.model.DigitEdge
import dev.connie.sudoku.model.EdgeFeature
import dev.connie.sudoku.model.EMPTY
import dev.connie.sudoku.model.KillerSpec
import dev.connie.sudoku.model.KropkiSpec
import dev.connie.sudoku.model.LineFeature
import dev.connie.sudoku.model.ParitySpec
import dev.connie.sudoku.model.Puzzle
import dev.connie.sudoku.model.ThermometerSpec

/**
 * Bundled puzzles. Each one has a known solution used by the tests.
 * Givens are a playable subset; the solution is what the tests check.
 */
object SamplePuzzles {
    val all: List<Puzzle> = listOf(
        classic4(),
        classic9(),
        irregular4(),
        killer4(),
        thermo4(),
        sampler6(),
    )

    fun byId(id: String): Puzzle = all.first { it.id == id }

    private fun classic4(): Puzzle {
        val solution = grid(
            "1 2 3 4",
            "3 4 1 2",
            "2 1 4 3",
            "4 3 2 1",
        )
        return square(
            id = "classic-4",
            title = "Four by four",
            author = "Variant Sudoku",
            rules = "Standard 4×4 sudoku. Each row, column, and 2×2 box contains 1 to 4 once.",
            solution = solution,
            givens = mapOf(
                "r1c1" to 1, "r1c2" to 2, "r1c4" to 4,
                "r2c2" to 4,
                "r3c1" to 2, "r3c3" to 4,
                "r4c1" to 4, "r4c4" to 1,
            ),
            constraints = Puzzle.classicHouses(),
        )
    }

    private fun classic9(): Puzzle = square(
        id = "classic-9",
        title = "A quiet nine",
        author = "Variant Sudoku",
        rules = "Standard sudoku. Each row, column, and 3×3 box contains 1 to 9 once.",
        givens = givens(
            "530070000",
            "600195000",
            "098000060",
            "800060003",
            "400803001",
            "700020006",
            "060000280",
            "000419005",
            "000080079",
        ),
        constraints = Puzzle.classicHouses(),
    )

    private fun irregular4(): Puzzle {
        val solution = grid(
            "1 2 3 4",
            "3 4 1 2",
            "2 3 4 1",
            "4 1 2 3",
        )
        val regions = listOf(
            listOf("r1c1", "r1c2", "r2c2", "r3c2"),
            listOf("r1c3", "r1c4", "r2c3", "r2c4"),
            listOf("r2c1", "r3c1", "r4c1", "r4c2"),
            listOf("r3c3", "r3c4", "r4c3", "r4c4"),
        )
        return square(
            id = "irregular-4",
            title = "Bent boxes",
            author = "Variant Sudoku",
            rules = "Rows and columns contain 1 to 4 once. The outlined regions do too, instead of 2×2 boxes.",
            solution = solution,
            givens = mapOf("r1c1" to 1, "r1c4" to 4, "r4c1" to 4, "r4c4" to 3, "r2c2" to 4, "r3c3" to 4),
            regions = regions,
            constraints = Puzzle.irregularHouses(),
        )
    }

    private fun killer4(): Puzzle {
        val solution = grid(
            "1 2 3 4",
            "3 4 1 2",
            "2 1 4 3",
            "4 3 2 1",
        )
        val cages = listOf(
            CageSpec(listOf("r1c1", "r1c2"), 3),
            CageSpec(listOf("r1c3", "r1c4", "r2c4"), 9),
            CageSpec(listOf("r2c1", "r2c2", "r2c3"), 8),
            CageSpec(listOf("r3c1", "r4c1", "r4c2"), 9),
            CageSpec(listOf("r3c2", "r3c3", "r3c4"), 8),
            CageSpec(listOf("r4c3", "r4c4"), 3),
        )
        return square(
            id = "killer-4",
            title = "Small killer",
            author = "Variant Sudoku",
            rules = "Standard 4×4 sudoku. Digits in a cage sum to its total and do not repeat.",
            solution = solution,
            givens = mapOf("r1c1" to 1),
            constraints = Puzzle.classicHouses() + KillerSpec(cages = cages),
            features = cages.mapIndexed { index, cage ->
                CageFeature("cage-$index", cage.cells, cage.sum)
            },
        )
    }

    private fun thermo4(): Puzzle {
        val solution = grid(
            "1 2 3 4",
            "3 4 1 2",
            "2 1 4 3",
            "4 3 2 1",
        )
        val lines = listOf(
            listOf("r1c1", "r1c2", "r1c3", "r1c4"),
            listOf("r3c2", "r4c2"),
            listOf("r2c3", "r2c4"),
        )
        return square(
            id = "thermo-4",
            title = "Short thermos",
            author = "Variant Sudoku",
            rules = "Standard 4×4 sudoku. Digits on a thermometer increase from the bulb.",
            solution = solution,
            givens = mapOf("r2c1" to 3, "r4c1" to 4, "r3c4" to 3),
            constraints = Puzzle.classicHouses() + ThermometerSpec(lines = lines),
            features = lines.mapIndexed { index, line ->
                LineFeature("thermo-$index", line, style = "thermometer", color = "#b0b7c3")
            },
        )
    }

    private fun sampler6(): Puzzle {
        val solution = grid(
            "1 2 3 4 5 6",
            "4 5 6 1 2 3",
            "2 3 1 5 6 4",
            "5 6 4 2 3 1",
            "3 1 5 6 4 2",
            "6 4 2 3 1 5",
        )
        val arrow = ArrowSpec(
            bulb = listOf("r6c1"),
            lines = listOf(listOf("r6c1", "r6c2", "r6c3")),
        )
        val cage = CageSpec(listOf("r5c5", "r5c6", "r6c6"), 11)
        return Puzzle(
            id = "sampler-6",
            title = "Several rules at once",
            author = "Variant Sudoku",
            rules = "Standard 6×6 sudoku, boxes of 2×3. Digits increase along the thermometer from the bulb. " +
                "The arrow's digits sum to the bulb. A white dot marks consecutive digits and a black dot a 1:2 ratio. " +
                "Circled cells are even, squared cells are odd. The cage sums to 11 with no repeats.",
            rows = 6,
            cols = 6,
            digits = (1..6).toList(),
            boxRows = 2,
            boxCols = 3,
            solution = solution,
            givens = mapOf(
                "r1c1" to 1,
                "r2c2" to 5,
                "r3c3" to 1,
                "r4c4" to 2,
                "r5c5" to 4,
                "r6c6" to 5,
            ),
            constraints = Puzzle.classicHouses() + listOf(
                ThermometerSpec(lines = listOf(listOf("r1c1", "r1c2", "r1c3", "r1c4", "r1c5", "r1c6"))),
                ArrowsSpec(arrows = listOf(arrow)),
                KropkiSpec(
                    white = listOf(DigitEdge(listOf("r1c1", "r1c2"))),
                    black = listOf(DigitEdge(listOf("r1c3", "r2c3"))),
                ),
                ParitySpec(
                    even = listOf("r1c2", "r1c4", "r1c6"),
                    odd = listOf("r1c1", "r1c3", "r1c5"),
                ),
                KillerSpec(cages = listOf(cage)),
            ),
            features = listOf(
                LineFeature("thermo", listOf("r1c1", "r1c2", "r1c3", "r1c4", "r1c5", "r1c6"), "thermometer", "#b0b7c3"),
                ArrowFeature("arrow", arrow.bulb, arrow.lines),
                EdgeFeature("white", listOf("r1c1", "r1c2"), "kropki-white"),
                EdgeFeature("black", listOf("r1c3", "r2c3"), "kropki-black"),
                CellMarkFeature("e1", "r1c2", "circle"),
                CellMarkFeature("e2", "r1c4", "circle"),
                CellMarkFeature("e3", "r1c6", "circle"),
                CellMarkFeature("o1", "r1c1", "square"),
                CellMarkFeature("o2", "r1c3", "square"),
                CellMarkFeature("o3", "r1c5", "square"),
                CageFeature("cage", cage.cells, cage.sum),
            ),
        )
    }

    private fun square(
        id: String,
        title: String,
        author: String,
        rules: String,
        solution: List<Int>? = null,
        givens: Map<String, Int> = emptyMap(),
        regions: List<List<String>>? = null,
        constraints: List<dev.connie.sudoku.model.ConstraintSpec>,
        features: List<dev.connie.sudoku.model.Feature> = emptyList(),
    ): Puzzle {
        val size = if (solution != null) kotlin.math.sqrt(solution.size.toDouble()).toInt() else 9
        val box = if (regions == null) GridBox.forSize(size) else null
        return Puzzle(
            id = id,
            title = title,
            author = author,
            rules = rules,
            rows = size,
            cols = size,
            digits = (1..size).toList(),
            boxRows = box?.first,
            boxCols = box?.second,
            regions = regions,
            givens = givens,
            solution = solution,
            features = features,
            constraints = constraints,
        )
    }

    private fun grid(vararg rows: String): List<Int> =
        rows.flatMap { row ->
            row.trim().split(Regex("\\s+")).map { token ->
                if (token == "." || token == "0") EMPTY else token.toInt()
            }
        }

    private fun givens(vararg rows: String): Map<String, Int> {
        val out = linkedMapOf<String, Int>()
        rows.forEachIndexed { row, line ->
            line.forEachIndexed { col, char ->
                if (char in '1'..'9') out["r${row + 1}c${col + 1}"] = char.digitToInt()
            }
        }
        return out
    }

    private object GridBox {
        fun forSize(size: Int): Pair<Int, Int>? = when (size) {
            4 -> 2 to 2
            6 -> 2 to 3
            8 -> 2 to 4
            9 -> 3 to 3
            else -> null
        }
    }
}

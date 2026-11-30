package dev.connie.sudoku

import dev.connie.sudoku.engine.load
import dev.connie.sudoku.model.ConstraintSpec
import dev.connie.sudoku.model.EMPTY
import dev.connie.sudoku.model.Puzzle
import dev.connie.sudoku.rules.Conflict

fun parseDiagram(text: String): IntArray {
    val tokens = text.trim().lineSequence()
        .flatMap { it.trim().split(Regex("\\s+")) }
        .filter { it.isNotEmpty() }
        .toList()
    return IntArray(tokens.size) { index ->
        val token = tokens[index]
        if (token == "." || token == "0") EMPTY else token.toInt()
    }
}

fun evaluate(
    diagram: String,
    vararg specs: ConstraintSpec,
    boxRows: Int? = null,
    boxCols: Int? = null,
    regions: List<List<String>>? = null,
    digits: List<Int>? = null,
): List<Conflict> {
    val values = parseDiagram(diagram)
    val side = kotlin.math.sqrt(values.size.toDouble()).toInt()
    require(side * side == values.size) { "Diagram has ${values.size} cells." }
    val puzzle = Puzzle(
        id = "test",
        title = "test",
        rows = side,
        cols = side,
        digits = digits ?: (1..side).toList(),
        boxRows = boxRows,
        boxCols = boxCols,
        regions = regions,
        constraints = specs.toList(),
    )
    return puzzle.load().validate(values)
}

fun assertClean(conflicts: List<Conflict>) {
    kotlin.test.assertTrue(conflicts.isEmpty(), conflicts.joinToString { it.message })
}

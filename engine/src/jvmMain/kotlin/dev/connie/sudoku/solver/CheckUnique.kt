package dev.connie.sudoku.solver

import dev.connie.sudoku.engine.load
import dev.connie.sudoku.io.PuzzleJson
import dev.connie.sudoku.model.Puzzle
import java.io.File
import kotlin.system.exitProcess

/**
 * Loads one catalog puzzle JSON file and counts solutions, stopping at 2.
 *
 * ```
 * ./gradlew :engine:checkUnique --args="catalog/puzzles/classic-9.json"
 * ```
 */
fun main(args: Array<String>) {
    exitProcess(CheckUnique.run(args))
}

object CheckUnique {
    const val NODE_LIMIT: Int = 250_000

    data class Report(
        val solutions: Int,
        val nodes: Int,
        val complete: Boolean,
    ) {
        val text: String = buildString {
            appendLine("solutions: $solutions")
            appendLine("nodes: $nodes")
            appendLine(if (complete) "complete: true" else "complete: false")
        }
    }

    fun run(args: Array<String>): Int {
        if (args.isEmpty() || args.any { it == "--help" || it == "-h" }) {
            println(HELP)
            return if (args.isEmpty()) 1 else 0
        }
        val path = args.firstOrNull { !it.startsWith("-") }
        if (path == null) {
            System.err.println("Pass a puzzle JSON file.\n\n$HELP")
            return 1
        }
        val file = File(path)
        if (!file.isFile) {
            System.err.println("No puzzle file at ${file.path}")
            return 2
        }
        val puzzle = try {
            PuzzleJson.decode(file.readText())
        } catch (error: Exception) {
            System.err.println("Could not read puzzle: ${error.message ?: error}")
            return 2
        }
        val report = try {
            report(puzzle)
        } catch (error: Exception) {
            System.err.println("Rules did not load: ${error.message ?: error}")
            return 3
        }
        print(report.text)
        return 0
    }

    fun report(puzzle: Puzzle, nodeLimit: Int = NODE_LIMIT): Report {
        val result = Solver(puzzle.load(), limit = 2, nodeLimit = nodeLimit).solve()
        return Report(
            solutions = result.solutions.size,
            nodes = result.nodes,
            complete = result.complete || result.solutions.size >= 2,
        )
    }

    private val HELP = """
        Count how many solutions a catalog puzzle JSON file has. Stops at 2.

          ./gradlew :engine:checkUnique --args="path/to/puzzle.json"

        Prints solutions, nodes, and whether the search finished.
    """.trimIndent()
}

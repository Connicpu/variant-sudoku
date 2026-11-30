package dev.connie.sudoku.catalog

import dev.connie.sudoku.io.PuzzleImporter
import dev.connie.sudoku.model.Puzzle
import dev.connie.sudoku.samples.SamplePuzzles
import java.io.File
import java.time.Instant
import kotlin.system.exitProcess

/**
 * Writes a static catalog directory: `index.json` plus `puzzles/<id>.json`.
 *
 * ```
 * ./gradlew :engine:exportSampleCatalog
 * ./gradlew :engine:importCatalog --args="--out catalog --input puzzle.txt --difficulty gentle --source-url https://sudokupad.app/example"
 * ```
 *
 * `--input` may be internal JSON, f-puzzles JSON, a SudokuPad cells object, or the
 * compressed text from an f-puzzles / SudokuPad link. The file is read as text and
 * passed to [PuzzleImporter].
 */
object CatalogTool {
    const val SAMPLE_UPDATED_AT: String = "2026-11-30T00:00:00Z"

    fun run(args: Array<String>): Int {
        var out = File("catalog")
        var samples = false
        val inputs = mutableListOf<File>()
        var difficulty: String? = null
        var sourceUrl: String? = null
        val extraTags = mutableListOf<String>()
        var idOverride: String? = null
        var titleOverride: String? = null
        var authorOverride: String? = null
        var updatedAt: String? = null
        var index = 0
        while (index < args.size) {
            val arg = args[index]
            fun need(): String {
                if (index + 1 >= args.size) error("Missing value after $arg")
                index += 1
                return args[index]
            }
            when (arg) {
                "--samples" -> samples = true
                "--out" -> out = File(need())
                "--input" -> inputs += File(need())
                "--difficulty" -> difficulty = need()
                "--source-url" -> sourceUrl = need()
                "--tag" -> extraTags += need()
                "--id" -> idOverride = need()
                "--title" -> titleOverride = need()
                "--author" -> authorOverride = need()
                "--updated-at" -> updatedAt = need()
                "--help", "-h" -> {
                    println(HELP)
                    return 0
                }
                else -> error("Unknown argument '$arg'. $HELP")
            }
            index += 1
        }
        if (!samples && inputs.isEmpty()) error("Pass --samples or at least one --input. $HELP")
        if (inputs.size > 1 && (idOverride != null || titleOverride != null)) {
            error("--id and --title apply to a single --input.")
        }
        if (samples) {
            SamplePuzzles.all.forEach { puzzle ->
                publish(
                    directory = out,
                    puzzle = puzzle,
                    difficulty = difficulty ?: sampleDifficulty[puzzle.id] ?: "unrated",
                    sourceUrl = sourceUrl,
                    extraTags = extraTags,
                    updatedAt = updatedAt ?: SAMPLE_UPDATED_AT,
                )
            }
        }
        inputs.forEach { file ->
            require(file.isFile) { "Input file not found: ${file.path}" }
            val imported = PuzzleImporter.import(file.readText())
            val puzzle = imported.puzzle.copy(
                id = idOverride ?: imported.puzzle.id,
                title = titleOverride ?: imported.puzzle.title,
                author = authorOverride ?: imported.puzzle.author,
            )
            publish(
                directory = out,
                puzzle = puzzle,
                difficulty = difficulty ?: "unrated",
                sourceUrl = sourceUrl,
                extraTags = extraTags,
                updatedAt = updatedAt ?: Instant.now().toString(),
            )
            if (imported.warnings.isNotEmpty()) {
                println("Warnings for ${puzzle.id}:")
                imported.warnings.forEach { println("  $it") }
            }
        }
        val written = CatalogFiles.read(out)
        println("Catalog ${out.path} has ${written.puzzles.size} puzzle(s).")
        return 0
    }

    private fun publish(
        directory: File,
        puzzle: Puzzle,
        difficulty: String,
        sourceUrl: String?,
        extraTags: List<String>,
        updatedAt: String,
    ) {
        val tags = (variantTags(puzzle) + extraTags).distinct()
        val entry = CatalogEntry(
            id = puzzle.id,
            title = puzzle.title,
            author = puzzle.author,
            tags = tags,
            difficulty = difficulty,
            sourceUrl = sourceUrl,
            updatedAt = updatedAt,
        )
        CatalogFiles.writePuzzle(directory, puzzle, entry)
        println("Wrote puzzles/${puzzle.id}.json (${entry.tags.joinToString()})")
    }

    private val sampleDifficulty = mapOf(
        "classic-4" to "gentle",
        "classic-9" to "gentle",
        "irregular-4" to "gentle",
        "killer-4" to "moderate",
        "thermo-4" to "moderate",
        "sampler-6" to "tricky",
    )

    private val HELP = """
        Usage: importCatalog --out <dir> (--samples | --input <file>) [options]
          --difficulty <text>   gentle, moderate, tricky, or any label you prefer
          --source-url <url>    where the puzzle was shared
          --tag <tag>           extra variant tag, repeatable
          --id --title --author overrides for a single --input
          --updated-at <iso>    default is the current UTC time, or a fixed time for --samples
    """.trimIndent()
}

fun main(args: Array<String>) {
    try {
        val code = CatalogTool.run(args)
        if (code != 0) exitProcess(code)
    } catch (error: Exception) {
        System.err.println(error.message ?: error.toString())
        exitProcess(1)
    }
}

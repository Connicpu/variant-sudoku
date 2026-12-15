package dev.connie.sudoku.catalog

import dev.connie.sudoku.engine.load
import dev.connie.sudoku.io.ImportException
import dev.connie.sudoku.io.PuzzleImporter
import dev.connie.sudoku.model.Puzzle
import dev.connie.sudoku.samples.SamplePuzzles
import dev.connie.sudoku.solver.Solver
import java.io.File
import java.time.Instant
import kotlin.system.exitProcess

/**
 * One non-interactive command that adds a puzzle to a static catalog.
 *
 * Exit codes:
 * - 0 puzzle written
 * - 1 usage error
 * - 2 the puzzle data could not be read or converted
 * - 3 the puzzle is not playable (rules failed to load, or a supplied solution is illegal)
 * - 4 the solver finished and the puzzle is not unique, or it has no solution
 * - 5 uniqueness was required and the solver hit its node limit
 */
object CatalogTool {
    const val OK: Int = 0
    const val USAGE: Int = 1
    const val IMPORT: Int = 2
    const val INVALID: Int = 3
    const val NOT_UNIQUE: Int = 4
    const val UNIQUENESS_UNKNOWN: Int = 5

    const val SAMPLE_UPDATED_AT: String = "2026-11-30T00:00:00Z"
    const val DEFAULT_NODE_LIMIT: Int = 200_000

    fun run(args: Array<String>): Int {
        val options = try {
            parse(args)
        } catch (error: UsageException) {
            System.err.println(error.message)
            return USAGE
        }
        if (options.help) {
            println(HELP)
            return OK
        }
        if (!options.samples && options.puzzle == null) {
            System.err.println("Pass a puzzle source, or --samples.\n\n$HELP")
            return USAGE
        }
        if (options.samples) {
            SamplePuzzles.all.forEach { puzzle ->
                publish(
                    directory = options.out,
                    puzzle = puzzle,
                    difficulty = options.difficulty ?: sampleDifficulty[puzzle.id],
                    rating = options.rating,
                    sourceUrl = options.sourceUrl,
                    videoUrl = options.videoUrl,
                    extraTags = options.tags,
                    updatedAt = options.updatedAt ?: SAMPLE_UPDATED_AT,
                )
            }
        }
        val source = options.puzzle ?: run {
            println("Catalog ${options.out.path} has ${CatalogFiles.read(options.out).puzzles.size} puzzle(s).")
            return OK
        }
        val raw = try {
            PuzzleSource.resolve(source)
        } catch (error: Exception) {
            System.err.println("Could not read puzzle source: ${error.message ?: error}")
            return IMPORT
        }
        val imported = try {
            PuzzleImporter.import(raw, tags = options.tags, titleHint = options.title)
        } catch (error: ImportException) {
            System.err.println(error.message)
            return IMPORT
        } catch (error: Exception) {
            System.err.println("Could not convert puzzle: ${error.message ?: error}")
            return IMPORT
        }
        val puzzle = imported.puzzle.copy(
            id = options.id ?: imported.puzzle.id,
            title = options.title ?: imported.puzzle.title,
            author = options.author ?: imported.puzzle.author,
        )
        if (!isCatalogId(puzzle.id)) {
            System.err.println("Puzzle id '${puzzle.id}' cannot be a file name. Pass --id with letters, digits, '.', '_' or '-'.")
            return IMPORT
        }
        imported.warnings.forEach { System.err.println("Warning: $it") }
        val check = try {
            if (options.skipSolver) null else examine(puzzle, options.nodeLimit)
        } catch (error: Exception) {
            System.err.println("Puzzle is not playable: ${error.message ?: error}")
            return INVALID
        }
        if (check != null && check.solutionConflicts.isNotEmpty()) {
            System.err.println("Supplied solution breaks the rules:")
            check.solutionConflicts.forEach { System.err.println("  ${it.message}") }
            return INVALID
        }
        val uniqueness = check?.uniqueness
        if (uniqueness != null) println(uniqueness.summary)
        val blocked = when (uniqueness) {
            is Uniqueness.None, is Uniqueness.Several -> !options.allowNonUnique
            is Uniqueness.Unknown -> options.requireUnique
            else -> false
        }
        if (blocked) {
            System.err.println("Not added to ${options.out.path}.")
            return when (uniqueness) {
                is Uniqueness.Unknown -> UNIQUENESS_UNKNOWN
                else -> NOT_UNIQUE
            }
        }
        val recordedSource = options.sourceUrl ?: source.takeIf { it.startsWith("http://") || it.startsWith("https://") }
        publish(
            directory = options.out,
            puzzle = puzzle,
            difficulty = options.difficulty,
            rating = options.rating,
            sourceUrl = recordedSource,
            videoUrl = options.videoUrl,
            extraTags = options.tags,
            updatedAt = options.updatedAt ?: Instant.now().toString(),
        )
        println("Catalog ${options.out.path} has ${CatalogFiles.read(options.out).puzzles.size} puzzle(s).")
        return OK
    }

    private fun examine(puzzle: Puzzle, nodeLimit: Int): Examination {
        val loaded = try {
            puzzle.load()
        } catch (error: Exception) {
            throw IllegalArgumentException(error.message ?: "Rules failed to load.", error)
        }
        val conflicts = puzzle.solution?.let { loaded.validate(it.toIntArray()) }.orEmpty()
        val solved = Solver(loaded, limit = 2, nodeLimit = nodeLimit).solve()
        val uniqueness = when {
            solved.solutions.size >= 2 -> Uniqueness.Several(solved.solutions.size, solved.nodes)
            solved.solutions.size == 1 && solved.complete -> Uniqueness.One(solved.nodes)
            solved.solutions.isEmpty() && solved.complete -> Uniqueness.None(solved.nodes)
            else -> Uniqueness.Unknown(solved.nodes, nodeLimit)
        }
        return Examination(conflicts, uniqueness)
    }

    private fun publish(
        directory: File,
        puzzle: Puzzle,
        difficulty: Int?,
        rating: String?,
        sourceUrl: String?,
        videoUrl: String?,
        extraTags: List<String>,
        updatedAt: String,
    ) {
        val tags = (variantTags(puzzle) + extraTags).map { catalogTag(it) }.filter { it.isNotEmpty() }.distinct()
        val entry = CatalogEntry(
            id = puzzle.id,
            title = puzzle.title,
            author = puzzle.author,
            tags = tags,
            difficulty = difficulty,
            rating = rating,
            sourceUrl = sourceUrl,
            videoUrl = videoUrl,
            updatedAt = updatedAt,
            source = puzzle.source,
        )
        CatalogFiles.writePuzzle(directory, puzzle, entry)
        println("Wrote ${directory.path}/puzzles/${puzzle.id}.json (${entry.tags.joinToString()})")
    }

    private fun parse(args: Array<String>): Options {
        var out = File("catalog")
        var samples = false
        var puzzle: String? = null
        var difficulty: Int? = null
        var rating: String? = null
        var sourceUrl: String? = null
        var videoUrl: String? = null
        val tags = mutableListOf<String>()
        var id: String? = null
        var title: String? = null
        var author: String? = null
        var updatedAt: String? = null
        var skipSolver = false
        var allowNonUnique = false
        var requireUnique = false
        var nodeLimit = DEFAULT_NODE_LIMIT
        var help = false
        var index = 0
        fun need(flag: String): String {
            if (index + 1 >= args.size) throw UsageException("Missing value after $flag")
            index += 1
            return args[index]
        }
        while (index < args.size) {
            when (val arg = args[index]) {
                "--help", "-h" -> help = true
                "--samples" -> samples = true
                "--skip-solver" -> skipSolver = true
                "--allow-non-unique" -> allowNonUnique = true
                "--require-unique" -> requireUnique = true
                "--out" -> out = File(need(arg))
                "--puzzle", "--input" -> puzzle = need(arg)
                "--difficulty" -> difficulty = try {
                    parseDifficulty(need(arg))
                } catch (error: IllegalArgumentException) {
                    throw UsageException(error.message ?: "Bad difficulty")
                }
                "--rating" -> rating = need(arg)
                "--source-url" -> sourceUrl = need(arg)
                "--video-url" -> videoUrl = need(arg)
                "--tag" -> tags += need(arg).split(',').map { it.trim() }.filter { it.isNotEmpty() }
                "--id" -> id = need(arg)
                "--title" -> title = need(arg)
                "--author" -> author = need(arg)
                "--updated-at" -> updatedAt = need(arg)
                "--node-limit" -> {
                    val raw = need(arg)
                    nodeLimit = raw.toIntOrNull()?.takeIf { it > 0 }
                        ?: throw UsageException("--node-limit needs a positive integer, got '$raw'.")
                }
                else -> if (arg.startsWith("-")) {
                    throw UsageException("Unknown argument '$arg'.\n\n$HELP")
                } else if (puzzle == null) {
                    puzzle = arg
                } else {
                    throw UsageException("Unexpected extra argument '$arg'.")
                }
            }
            index += 1
        }
        return Options(
            out, samples, puzzle, difficulty, rating, sourceUrl, videoUrl, tags, id, title, author,
            updatedAt, skipSolver, allowNonUnique, requireUnique, nodeLimit, help,
        )
    }

    private data class Options(
        val out: File,
        val samples: Boolean,
        val puzzle: String?,
        val difficulty: Int?,
        val rating: String?,
        val sourceUrl: String?,
        val videoUrl: String?,
        val tags: List<String>,
        val id: String?,
        val title: String?,
        val author: String?,
        val updatedAt: String?,
        val skipSolver: Boolean,
        val allowNonUnique: Boolean,
        val requireUnique: Boolean,
        val nodeLimit: Int,
        val help: Boolean,
    )

    private data class Examination(
        val solutionConflicts: List<dev.connie.sudoku.rules.Conflict>,
        val uniqueness: Uniqueness,
    )

    private sealed interface Uniqueness {
        val summary: String

        data class One(val nodes: Int) : Uniqueness {
            override val summary = "Uniqueness: one solution ($nodes nodes)."
        }

        data class None(val nodes: Int) : Uniqueness {
            override val summary = "Uniqueness: no solution ($nodes nodes)."
        }

        data class Several(val count: Int, val nodes: Int) : Uniqueness {
            override val summary = "Uniqueness: at least $count solutions ($nodes nodes)."
        }

        data class Unknown(val nodes: Int, val limit: Int) : Uniqueness {
            override val summary = "Uniqueness: not confirmed after $nodes nodes (limit $limit)."
        }
    }

    private class UsageException(message: String) : IllegalArgumentException(message)

    private val sampleDifficulty = mapOf(
        "classic-4" to 1,
        "classic-9" to 2,
        "irregular-4" to 2,
        "killer-4" to 3,
        "thermo-4" to 3,
        "sampler-6" to 4,
    )

    private val HELP = """
        Add one puzzle to a static catalog. The catalog's index.json is rewritten.

        ./gradlew :engine:importCatalog --args="--out catalog --puzzle <source> [options]"

        <source> is a SudokuPad URL, an f-puzzles URL, a file, or the puzzle text itself.
        Use --puzzle - to read the puzzle text from stdin.

          --out <dir>            catalog directory (default: catalog)
          --title --author --id  override the imported metadata
          --difficulty <1-5>     catalog scale, 1 easiest and 5 hardest
          --rating <text>       optional source wording, such as "3/5" or "tough"
          --tag <tags>           lowercase tags, comma-separated or repeated
          --source-url <url>     puzzle link, if it is not already the source
          --video-url <url>      Cracking the Cryptic (or other) video
          --skip-solver          do not run the uniqueness search
          --allow-non-unique     write the puzzle even if it is not unique
          --require-unique       fail when the solver cannot finish
          --node-limit <n>       uniqueness search budget (default $DEFAULT_NODE_LIMIT)
          --samples              rewrite the bundled samples into --out

        Exit codes: 0 written, 1 usage, 2 unreadable, 3 illegal, 4 not unique, 5 uniqueness not confirmed.
    """.trimIndent()
}

fun main(args: Array<String>) {
    val code = try {
        CatalogTool.run(args)
    } catch (error: Exception) {
        System.err.println(error.message ?: error.toString())
        CatalogTool.USAGE
    }
    if (code != 0) exitProcess(code)
}

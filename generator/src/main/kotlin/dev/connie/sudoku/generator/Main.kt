package dev.connie.sudoku.generator

import dev.connie.sudoku.catalog.CatalogEntry
import dev.connie.sudoku.catalog.CatalogFiles
import dev.connie.sudoku.catalog.catalogTag
import dev.connie.sudoku.catalog.variantTags
import dev.connie.sudoku.io.PuzzleJson
import dev.connie.sudoku.catalog.CatalogIndex
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.random.Random
import kotlin.system.exitProcess

fun main(args: Array<String>) {
    exitProcess(GeneratorCli.run(args))
}

object GeneratorCli {
    private val HELP = """
        Generate easy 9×9 variant sudoku puzzles into a catalog folder
        (index.json plus puzzles/<id>.json, the same layout as the live catalog).

          ./gradlew :generator:generate --args="--out /path/to/staging --count 6"

        Options:
          --out DIR          catalog folder to write (created if missing; existing rows are kept)
          --count N          puzzles to make (default 1)
          --recipe A,B,...   recipes to rotate through (default: all, in order)
          --seed N           first seed (default: random); puzzle k uses the next seeds that work
          --date YYYYMMDD    date used in ids (default: today)
          --avoid FILE       an index.json whose titles and ids must not be reused (repeatable)
          --attempts N       seeds to try per puzzle before giving up (default 40)
          --list             print the recipes and exit
    """.trimIndent()

    fun run(args: Array<String>): Int {
        if (args.any { it == "--help" || it == "-h" }) {
            println(HELP)
            return 0
        }
        if ("--list" in args) {
            Recipes.all.forEach { println("${it.name.padEnd(16)} ${it.description}") }
            return 0
        }
        val options = try {
            parse(args)
        } catch (error: IllegalArgumentException) {
            System.err.println("${error.message}\n\n$HELP")
            return 1
        }
        val avoidTitles = mutableSetOf<String>()
        val avoidIds = mutableSetOf<String>()
        for (file in options.avoid + File(options.out, "index.json")) {
            if (!file.isFile) continue
            val index = PuzzleJson.json.decodeFromString(CatalogIndex.serializer(), file.readText())
            index.puzzles.forEach { avoidTitles += it.title.lowercase(); avoidIds += it.id }
        }
        var seed = options.seed
        var made = 0
        for (k in 0 until options.count) {
            val recipe = options.recipes[k % options.recipes.size]
            var result: Generated? = null
            var tries = 0
            while (result == null && tries < options.attempts) {
                val current = seed++
                tries++
                val title = title(recipe, current, avoidTitles)
                val id = "gen-${options.date}-${recipe.name}-${java.lang.Long.toHexString(current).takeLast(8)}"
                if (id in avoidIds) continue
                result = Generator(recipe, current).generate(id, title)
            }
            if (result == null) {
                System.err.println("No ${recipe.name} puzzle after ${options.attempts} seeds.")
                continue
            }
            write(options.out, result)
            avoidTitles += result.puzzle.title.lowercase()
            avoidIds += result.puzzle.id
            made++
            println(
                listOf(
                    result.puzzle.id,
                    result.puzzle.title,
                    recipe.name,
                    "givens=${result.givens}",
                    "clues=${result.clues}",
                    "rounds=${result.grade.rounds}",
                    "difficulty=${result.grade.difficulty}",
                    "seed=${result.seed}",
                ).joinToString("\t"),
            )
        }
        return if (made == options.count) 0 else 4
    }

    fun entryFor(result: Generated, updatedAt: String = Instant.now().truncatedTo(java.time.temporal.ChronoUnit.SECONDS).toString()): CatalogEntry {
        val puzzle = result.puzzle
        val tags = buildList {
            addAll(variantTags(puzzle))
            if ("anti-knight" in this) add("knight-move")
            if ("anti-king" in this) add("king-move")
            if ("anti-bishop" in this) add("bishop-move")
            if ("anti-queen" in this) add("queen-move")
            add("easy")
        }.map { catalogTag(it) }.distinct()
        return CatalogEntry(
            id = puzzle.id,
            title = puzzle.title,
            author = puzzle.author,
            tags = tags,
            difficulty = result.grade.difficulty,
            rating = "Generated: ${result.grade.label}",
            updatedAt = updatedAt,
            source = "generated",
        )
    }

    fun write(out: File, result: Generated) {
        CatalogFiles.writePuzzle(out, result.puzzle, entryFor(result))
    }

    private fun title(recipe: Recipe, seed: Long, avoid: Set<String>): String {
        val random = Random(seed xor 0x5EEDL)
        repeat(50) {
            val candidate = "${Recipes.adjectives.random(random)} ${recipe.nouns.random(random)}"
            if (candidate.lowercase() !in avoid) return candidate
        }
        return "${recipe.nouns.first()} ${java.lang.Long.toHexString(seed).takeLast(4).uppercase()}"
    }

    private data class Options(
        val out: File,
        val count: Int,
        val recipes: List<Recipe>,
        val seed: Long,
        val date: String,
        val avoid: List<File>,
        val attempts: Int,
    )

    private fun parse(args: Array<String>): Options {
        var out: File? = null
        var count = 1
        var recipes = Recipes.all
        var seed = Random.nextLong(1, 1L shl 40)
        var date = LocalDate.now().format(DateTimeFormatter.BASIC_ISO_DATE)
        val avoid = mutableListOf<File>()
        var attempts = 40
        var i = 0
        fun value(flag: String): String {
            i++
            return args.getOrNull(i) ?: throw IllegalArgumentException("$flag needs a value.")
        }
        while (i < args.size) {
            when (val flag = args[i]) {
                "--out" -> out = File(value(flag))
                "--count" -> count = value(flag).toIntOrNull()?.takeIf { it > 0 } ?: throw IllegalArgumentException("--count must be a positive number.")
                "--recipe" -> recipes = value(flag).split(',').map { Recipes.byName(it.trim()) }
                "--seed" -> seed = value(flag).toLongOrNull() ?: throw IllegalArgumentException("--seed must be a number.")
                "--date" -> date = value(flag).also { require(Regex("""\d{8}""").matches(it)) { "--date must be YYYYMMDD." } }
                "--avoid" -> avoid += File(value(flag))
                "--attempts" -> attempts = value(flag).toIntOrNull()?.takeIf { it > 0 } ?: throw IllegalArgumentException("--attempts must be a positive number.")
                else -> throw IllegalArgumentException("Unknown option $flag.")
            }
            i++
        }
        return Options(out ?: throw IllegalArgumentException("Pass --out."), count, recipes, seed, date, avoid, attempts)
    }
}

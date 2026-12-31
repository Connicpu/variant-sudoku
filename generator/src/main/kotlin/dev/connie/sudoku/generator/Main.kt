package dev.connie.sudoku.generator

import dev.connie.sudoku.engine.load
import dev.connie.sudoku.catalog.CatalogEntry
import dev.connie.sudoku.catalog.CatalogFiles
import dev.connie.sudoku.catalog.catalogTag
import dev.connie.sudoku.catalog.variantTags
import dev.connie.sudoku.io.PuzzleJson
import dev.connie.sudoku.catalog.CatalogIndex
import dev.connie.sudoku.model.Puzzle
import dev.connie.sudoku.progress.contentHash
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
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
          --calibrate INDEX --report DIR [--puzzle-seconds N] [--fog-only]
          --designed N --out DIR [--recipe A,B] [--seed S] [--date D] [--avoid INDEX] [--attempts A] [--tier T]
                             build N designed catalog puzzles (designed-thermo, designed-knight-long-thermo,
                             designed-knight-arrow, designed-fog-thermo)
          --design RECIPE[,RECIPE] --out DIR [--count N] [--seed S] [--attempts A] [--no-fog-reach]   (dev only)
                             score the hand-made puzzles of INDEX (read-only) into DIR
          --backfill-traces DIR
                             write a build trace into designed puzzle JSON files under DIR
                             without changing grids or contentHash()
    """.trimIndent()

    fun run(args: Array<String>): Int {
        if (args.any { it == "--help" || it == "-h" }) {
            println(HELP)
            return 0
        }
        if ("--calibrate" in args) return calibrate(args)
        if ("--designed" in args) return designed(args)
        if ("--design" in args) return design(args)
        if ("--backfill-traces" in args) return backfill(args)
        if ("--classify" in args) return classify(args)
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

    /**
     * --design RECIPE[,RECIPE] --out DIR [--count N] [--seed S] [--attempts A]: dev-only designed
     * build (phase 3). Writes <id>.json, <id>.design.json and summary.md to DIR, never a catalog.
     */
    private fun design(args: Array<String>): Int {
        fun value(flag: String): String? = args.indexOf(flag).takeIf { it >= 0 }?.let { args.getOrNull(it + 1) }
        val names = value("--design")?.split(',')?.map { it.trim() } ?: return usage()
        val out = File(value("--out") ?: return usage())
        require(!insideCatalog(out)) { "--out must not be inside the catalog." }
        val count = value("--count")?.toIntOrNull() ?: 3
        var seed = value("--seed")?.toLongOrNull() ?: 1L
        val attempts = value("--attempts")?.toIntOrNull() ?: 40
        // Dev comparison: --no-fog-reach builds with DesignedEasy minus fog clue reach.
        val profile = if ("--no-fog-reach" in args) Difficulty.DesignedEasy.copy(fogClueReach = false) else Difficulty.DesignedEasy
        out.mkdirs()
        val summary = StringBuilder("# Designed puzzles\n\n| Recipe | Puzzle | Seed | Attempts | Seconds | Givens | Clues | Rounds | Budget | Checks |\n|---|---|---|---|---|---|---|---|---|---|\n")
        val failures = StringBuffer()
        for (name in names) {
            val recipe = Recipes.byName(name)
            var made = 0
            var tries = 0
            val titles = DesignedTitles.Pool()
            var spent = 0L
            val pool = java.util.concurrent.Executors.newFixedThreadPool(Runtime.getRuntime().availableProcessors())
            while (made < count && tries < attempts * count) {
                // A batch of seeds in parallel; results are taken in seed order, so output is reproducible.
                val batch = (0 until minOf(Runtime.getRuntime().availableProcessors(), attempts * count - tries)).map { seed + it }
                seed += batch.size
                val futures = batch.map { current -> pool.submit<Triple<Long, Builder, Pair<Designed?, Long>>> {
                    val began = System.currentTimeMillis()
                    val builder = Builder(recipe, current, profile)
                    val id = "design-" + recipe.name + "-" + current
                    val result = runCatching { builder.build(id, id) }.getOrElse { e -> null.also { failures.append("- " + recipe.name + " seed " + current + ": " + e + "\n") } }
                    Triple(current, builder, result to System.currentTimeMillis() - began)
                } }
                for (f in futures) {
                    val (current, builder, pair) = f.get()
                    val (result, ms) = pair
                    tries++
                    spent += ms
                    val id = "design-" + recipe.name + "-" + current
                    if (result == null) {
                        if (builder.failure.isNotEmpty()) failures.append("- " + recipe.name + " seed " + current + ": " + builder.failure + " (" + ms / 1000 + " s)\n")
                        System.err.println(recipe.name + " seed " + current + " failed in " + ms + " ms: " + builder.failure)
                        continue
                    }
                    if (made >= count) continue
                    made++
                    val puzzle = result.puzzle.copy(title = titles.next(current))
                    File(out, id + ".json").writeText(PuzzleJson.encode(puzzle))
                    File(out, id + ".design.json").writeText(DesignReport.write(id, puzzle.load().grid, result.report))
                    val checks = result.report.checks.joinToString(" ") { c -> c.number.toString() + (if (c.passed) "✓" else "✗") }
                    summary.append("| " + recipe.name + " | " + id + " | " + current + " | " + tries + " | " + "%.1f".format(ms / 1000.0) + " | " + result.puzzle.givens.size + " | " + result.puzzle.features.size + " | " + result.report.log.rounds + " | " + "%.1f".format(result.report.budgetUsed) + " | " + checks + " |\n")
                    println(recipe.name + " seed " + current + " built in " + ms + " ms")
                }
            }
            pool.shutdown()
            summary.append("\n" + recipe.name + ": " + made + " built from " + tries + " seeds, " + "%.1f".format(spent / 1000.0 / maxOf(1, tries)) + " s per seed.\n\n| Recipe | Puzzle | Seed | Attempts | Seconds | Givens | Clues | Rounds | Budget | Checks |\n|---|---|---|---|---|---|---|---|---|---|\n")
        }
        File(out, "summary.md").writeText(summary.toString() + "\n## Failed seeds\n\n" + failures)
        return 0
    }

    /**
     * --designed N --out DIR [--recipe A,B] [--seed S] [--date YYYYMMDD] [--avoid INDEX] [--attempts A]
     * [--tier breezy|moderate|tricky|chewy]:
     * builds N designed catalog puzzles, rotating through the designed recipes, into a staging
     * catalog folder (index.json, puzzles/<id>.json) plus reports/<id>.design.json and summary.md.
     * Ids are dsn-DATE-RECIPE-SEED and titles are drawn from [DesignedTitles]. Exits 4 when it builds fewer than N.
     * With --tier, only puzzles whose classified tier matches are kept; other seeds are logged as
     * failed seeds and the search continues within the --attempts budget.
     */
    private fun designed(args: Array<String>): Int {
        fun value(flag: String): String? = args.indexOf(flag).takeIf { it >= 0 }?.let { args.getOrNull(it + 1) }
        val count = value("--designed")?.toIntOrNull()?.takeIf { it > 0 } ?: return designedUsage()
        val out = File(value("--out") ?: return designedUsage())
        require(!insideCatalog(out)) { "--out must not be inside the catalog." }
        val recipes = value("--recipe")?.split(',')?.map { DesignedRecipes.byName(it.trim()) } ?: DesignedRecipes.all
        val firstSeed = value("--seed")?.toLongOrNull() ?: Random.nextLong(1, 1L shl 40)
        val date = value("--date")?.also { require(Regex("""\d{8}""").matches(it)) { "--date must be YYYYMMDD." } } ?: LocalDate.now().format(DateTimeFormatter.BASIC_ISO_DATE)
        val attempts = value("--attempts")?.toIntOrNull()?.takeIf { it > 0 } ?: 15
        val tier = if ("--tier" in args) {
            val raw = value("--tier")
            parseDesignedTier(raw) ?: run {
                System.err.println("--tier must be one of breezy, moderate, tricky, chewy (got ${raw ?: "nothing"}).")
                return designedUsage()
            }
        } else null
        val avoidTitles = mutableSetOf<String>()
        val avoidIds = mutableSetOf<String>()
        for (i in args.indices) if (args[i] == "--avoid") args.getOrNull(i + 1)?.let { File(it) }?.takeIf { it.isFile }?.let { f ->
            PuzzleJson.json.decodeFromString(CatalogIndex.serializer(), f.readText()).puzzles.forEach { avoidTitles += it.title.lowercase(); avoidIds += it.id }
        }
        out.mkdirs()
        val titles = DesignedTitles.Pool(avoidTitles)
        val reports = File(out, "reports").apply { mkdirs() }
        val summary = StringBuilder("# Designed catalog build\n\nFirst seed " + firstSeed + ", date " + date + ".\n\n| Recipe | Id | Title | Seed | Seconds | Givens | Clues | Rounds | Budget | Aha | Break-in | Difficulty |\n|---|---|---|---|---|---|---|---|---|---|---|---|\n")
        val stats = StringBuilder()
        val failures = StringBuffer()
        val threads = Runtime.getRuntime().availableProcessors()
        val pool = java.util.concurrent.Executors.newFixedThreadPool(threads)
        var made = 0
        var seed = firstSeed
        for ((r, recipe) in recipes.withIndex()) {
            val needed = (0 until count).count { it % recipes.size == r }
            var built = 0
            var tries = 0
            var spent = 0L
            while (built < needed && tries < attempts * needed) {
                val batch = (0 until minOf(threads, attempts * needed - tries)).map { seed + it }
                seed += batch.size
                val futures = batch.map { current -> pool.submit<Triple<Long, Builder, Pair<Designed?, Long>>> {
                    val began = System.currentTimeMillis()
                    val builder = Builder(recipe.baseFor(tier), current, recipe.profile, maxClues = designedMaxClues(recipe.maxClues, tier))
                    val id = "dsn-" + date + "-" + recipe.base.name + "-" + java.lang.Long.toHexString(current).takeLast(8)
                    val result = runCatching { builder.build(id, id) }.getOrElse { e -> null.also { failures.append("- " + recipe.name + " seed " + current + ": " + e + "\n") } }
                    Triple(current, builder, result to System.currentTimeMillis() - began)
                } }
                for (f in futures) {
                    val (current, builder, pair) = f.get()
                    val (result, ms) = pair
                    tries++
                    spent += ms
                    if (result == null) {
                        if (builder.failure.isNotEmpty()) failures.append("- " + recipe.name + " seed " + current + ": " + builder.failure + " (" + ms / 1000 + " s)\n")
                        System.err.println(recipe.name + " seed " + current + " failed in " + ms + " ms: " + builder.failure)
                        continue
                    }
                    if (built >= needed || result.puzzle.id in avoidIds) continue
                    val classification = DesignedDifficultyClassifier.classify(result.puzzle, result.report.log)
                    val mismatch = designedTierMismatch(tier, classification)
                    if (mismatch != null) {
                        failures.append("- " + recipe.name + " seed " + current + ": " + mismatch + " (" + ms / 1000 + " s)\n")
                        System.err.println(recipe.name + " seed " + current + " rejected in " + ms + " ms: " + mismatch)
                        continue
                    }
                    val title = titles.next(current)
                    val puzzle = result.puzzle.copy(title = title)
                    built++
                    made++
                    avoidIds += puzzle.id
                    avoidTitles += title.lowercase()
                    CatalogFiles.writePuzzle(out, puzzle, designedEntry(puzzle, classification = classification))
                    File(reports, puzzle.id + ".design.json").writeText(DesignReport.write(puzzle.id, puzzle.load().grid, result.report))
                    val breakIn = result.report.checks.single { it.number == 3 }.detail?.removePrefix("via ") ?: ""
                    summary.append("| " + recipe.name + " | " + puzzle.id + " | " + puzzle.title + " | " + current + " | " + "%.1f".format(ms / 1000.0) + " | " + puzzle.givens.size + " | " + puzzle.features.size + " | " + result.report.log.rounds + " | " + "%.1f".format(result.report.budgetUsed) + " | " + result.report.log.aha.size + " | " + breakIn + " | " + classification.tier.label + " (" + "%.1f".format(classification.score) + "m) |\n")
                    println(puzzle.id + "\t" + puzzle.title + "\t" + recipe.name + "\t" + classification.tier.label + "\tscore=" + "%.1f".format(classification.score) + "\tseed=" + current + "\t" + ms + " ms")
                }
            }
            stats.append("- " + recipe.name + ": " + built + " of " + needed + " built from " + tries + " seeds, " + "%.1f".format(spent / 1000.0 / maxOf(1, tries)) + " s per seed\n")
            if (built < needed) System.err.println("Only " + built + " of " + needed + " " + recipe.name + " puzzles after " + tries + " seeds.")
        }
        pool.shutdown()
        File(out, "summary.md").writeText(summary.toString() + "\n" + stats + "\n## Failed seeds\n\n" + failures)
        println("built " + made + " of " + count)
        return if (made == count) 0 else 4
    }

    private fun designedUsage(): Int { System.err.println("Usage: --designed N --out DIR [--recipe A,B] [--seed S] [--date YYYYMMDD] [--avoid INDEX] [--attempts A] [--tier breezy|moderate|tricky|chewy]"); return 2 }

    /** The catalog row of a designed puzzle with its calibrated post-generation difficulty tier and tag. */
    fun designedEntry(
        puzzle: Puzzle,
        updatedAt: String = Instant.now().truncatedTo(java.time.temporal.ChronoUnit.SECONDS).toString(),
        classification: DesignedDifficulty = DesignedDifficultyClassifier.classify(puzzle),
    ): CatalogEntry {
        val tags = buildList {
            addAll(variantTags(puzzle))
            if ("anti-knight" in this) add("knight-move")
            add(classification.tag)
            add("designed")
        }.map { catalogTag(it) }.distinct()
        return CatalogEntry(
            id = puzzle.id,
            title = puzzle.title,
            author = puzzle.author,
            tags = tags,
            difficulty = classification.difficulty,
            rating = classification.rating,
            updatedAt = updatedAt,
            source = "generated",
        )
    }

    /**
     * --classify PATH [--json]: classifies a designed puzzle JSON file or every designed puzzle
     * under a directory (or catalog folder containing puzzles/). Output is deterministic, sorted by id.
     */
    private fun classify(args: Array<String>): Int {
        val target = args.getOrNull(args.indexOf("--classify") + 1)?.let { File(it) }
        if (target == null || !target.exists()) {
            System.err.println("Usage: --classify FILE_OR_DIR [--json]")
            return 2
        }
        val asJson = "--json" in args
        val singleFile = target.isFile
        val files = if (singleFile) listOf(target) else buildList {
            val puzzles = File(target, "puzzles")
            if (puzzles.isDirectory) addAll(puzzles.listFiles { f -> f.extension == "json" }?.toList().orEmpty())
            addAll(target.listFiles { f -> f.isFile && f.extension == "json" && f.name != "index.json" }?.toList().orEmpty())
        }.distinct().sortedBy { it.name }
        val pool = java.util.concurrent.Executors.newFixedThreadPool(Runtime.getRuntime().availableProcessors())
        val rows = try {
            files.map { file ->
                pool.submit<Pair<String, DesignedDifficulty>?> {
                    val puzzle = PuzzleJson.decode(file.readText())
                    val isDesigned = singleFile || puzzle.generator?.grade?.startsWith("designed") == true || puzzle.id.startsWith("dsn-") || puzzle.id.startsWith("design-")
                    if (!isDesigned) return@submit null
                    puzzle.id to DesignedDifficultyClassifier.classify(puzzle)
                }
            }.mapNotNull { it.get() }.sortedBy { it.first }
        } finally {
            pool.shutdown()
        }
        if (asJson) {
            val jsonRows = rows.map { (id, c) ->
                JsonObject(mapOf(
                    "id" to JsonPrimitive(id),
                    "score" to JsonPrimitive("%.2f".format(java.util.Locale.US, c.score).toDouble()),
                    "difficulty" to JsonPrimitive(c.difficulty),
                    "tier" to JsonPrimitive(c.tier.label),
                    "rating" to JsonPrimitive(c.rating),
                    "tag" to JsonPrimitive(c.tag),
                    "clueCells" to JsonPrimitive(c.clueCells),
                    "oneStepContradictions" to JsonPrimitive(c.oneStepContradictions),
                    "twoStepContradictions" to JsonPrimitive(c.twoStepContradictions),
                    "contradictionBeats" to JsonPrimitive(c.contradictionBeats),
                    "breakInContradiction" to JsonPrimitive(c.breakInContradiction),
                    "breakInTechnique" to JsonPrimitive(c.breakInTechnique),
                ))
            }
            println(Json { prettyPrint = true }.encodeToString(jsonRows))
        } else {
            println("id\tscore\tdifficulty\ttier\trating\ttag\tclueCells\toneStepContra\ttwoStepContra\tbreakInContra\tbreakInTech")
            for ((id, c) in rows) {
                println(
                    listOf(
                        id,
                        "%.2f".format(java.util.Locale.US, c.score),
                        c.difficulty.toString(),
                        c.tier.label,
                        c.rating,
                        c.tag,
                        c.clueCells.toString(),
                        c.oneStepContradictions.toString(),
                        c.twoStepContradictions.toString(),
                        c.breakInContradiction.toString(),
                        c.breakInTechnique,
                    ).joinToString("\t")
                )
            }
        }
        return 0
    }

    private fun usage(): Int { System.err.println("Usage: --design RECIPE[,RECIPE] --out DIR [--count N] [--seed S] [--attempts A]"); return 2 }

    /**
     * --backfill-traces DIR: writes a build trace into each designed puzzle JSON under DIR
     * (a catalog folder with puzzles/, or a folder of puzzle files). Grids, givens and
     * contentHash() stay the same. Catalog rows are left as they are; bump updatedAt
     * when republishing so phones fetch the new bodies.
     */
    private fun backfill(args: Array<String>): Int {
        val dir = args.getOrNull(args.indexOf("--backfill-traces") + 1)?.let { File(it) }
        if (dir == null || !dir.exists()) {
            System.err.println("Usage: --backfill-traces DIR")
            return 2
        }
        val files = buildList {
            val puzzles = File(dir, "puzzles")
            if (puzzles.isDirectory) addAll(puzzles.listFiles { f -> f.extension == "json" }?.toList().orEmpty())
            addAll(dir.listFiles { f -> f.isFile && f.extension == "json" && f.name != "index.json" }?.toList().orEmpty())
        }.distinct()
        var wrote = 0
        for (file in files) {
            val puzzle = PuzzleJson.decode(file.readText())
            val designed = puzzle.generator?.grade?.startsWith("designed") == true || puzzle.id.startsWith("dsn-") || puzzle.id.startsWith("design-")
            if (!designed) continue
            val hash = puzzle.contentHash()
            val traced = BuildTraceGen.attach(puzzle.copy(buildTrace = null))
            check(traced.contentHash() == hash) { file.name + " contentHash changed" }
            check(traced.givens == puzzle.givens && traced.solution == puzzle.solution && traced.features == puzzle.features && traced.constraints == puzzle.constraints)
            file.writeText(PuzzleJson.encode(traced) + "\n")
            wrote++
            println(puzzle.id + "\ttrace beats=" + (traced.buildTrace?.beats?.size ?: 0))
        }
        println("backfilled " + wrote + " puzzles")
        return 0
    }

    /** --calibrate INDEX --report DIR: scores the hand-made puzzles of a catalog index (read-only). */
    private fun calibrate(args: Array<String>): Int {
        val index = args.getOrNull(args.indexOf("--calibrate") + 1)
        val report = args.indexOf("--report").takeIf { it >= 0 }?.let { args.getOrNull(it + 1) }
        if ("--fog-only" in args) Calibration.fogOnly = true
        args.indexOf("--puzzle-seconds").takeIf { it >= 0 }?.let { args.getOrNull(it + 1)?.toLongOrNull() }?.let { Calibration.budgetMs = it * 1000 }
        if (index == null || report == null) {
            System.err.println("Usage: --calibrate /path/to/index.json --report /path/to/report-dir")
            return 1
        }
        val rows = Calibration.run(java.io.File(index), java.io.File(report)) { System.err.println(it) }
        println("Scored " + rows.count { it.report != null } + " of " + rows.size + " hand-made puzzles; report in " + report)
        return 0
    }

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


/**
 * Parses a `--tier` value (breezy, moderate, tricky, or chewy, case-insensitive) into its
 * [DesignedTier], or null when [raw] is missing or names no tier.
 */
internal fun parseDesignedTier(raw: String?): DesignedTier? =
    raw?.trim()?.lowercase()?.let { name -> DesignedTier.entries.firstOrNull { it.name.lowercase() == name } }


/**
 * Clue cap passed to [Builder] for a designed build.
 * Chewy requests lift the recipe cap so a board can keep enough clue cells to reach Chewy;
 * every other request, including no `--tier`, keeps [recipeMaxClues] unchanged.
 */
internal fun designedMaxClues(recipeMaxClues: Int?, tier: DesignedTier?): Int? =
    if (tier == DesignedTier.Chewy) null else recipeMaxClues

/**
 * The failed-seed reason when [tier] is requested and [classification] landed in another tier,
 * such as "tier mismatch: got Tricky (18.9m), want Chewy"; null when no tier is requested or it matches.
 */
internal fun designedTierMismatch(tier: DesignedTier?, classification: DesignedDifficulty): String? {
    if (tier == null || classification.tier == tier) return null
    return "tier mismatch: got ${classification.tier.label} (${"%.1f".format(classification.score)}m), want ${tier.label}"
}

/** The live catalog's staging tree, which designed output must never touch. */
internal const val CATALOG_DIR = "/workspace/sudoku-catalog"

/**
 * True when [out] is [catalog] or inside it, after resolving symlinks in the part of either path
 * that exists, so a link that points into the catalog does not get past the guard.
 */
internal fun insideCatalog(out: File, catalog: File = File(CATALOG_DIR)): Boolean {
    val plain = out.absoluteFile.normalize().toPath().startsWith(catalog.absoluteFile.normalize().toPath())
    return plain || out.canonicalFile.toPath().startsWith(catalog.canonicalFile.toPath())
}

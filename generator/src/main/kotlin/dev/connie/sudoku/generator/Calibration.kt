package dev.connie.sudoku.generator

import dev.connie.sudoku.catalog.CatalogIndex
import dev.connie.sudoku.engine.load
import dev.connie.sudoku.io.PuzzleJson
import dev.connie.sudoku.model.EMPTY
import kotlinx.serialization.json.*
import java.io.File

/**
 * Runs the scorer over the hand-made (non-generated) puzzles of a catalog index and
 * writes report.md, report.json and one <id>.design.json per puzzle into a report
 * folder. Reads the catalog only.
 */
object Calibration {
    /** Time budget per puzzle; a puzzle that needs longer is reported as not scored. */
    const val BUDGET_MS = 20_000L
    /** Per-puzzle time limit; --puzzle-seconds overrides [BUDGET_MS]. */
    /** Score only puzzles tagged fog-of-war (dev: --fog-only). */
    var fogOnly = false

    var budgetMs = BUDGET_MS


    data class Row(val id: String, val title: String, val difficulty: Int?, val size: String, val fog: Boolean, val report: ScoreReport?, val error: String?, val splitMatches: Boolean?, val millis: Long, val probes: List<String> = emptyList())

    fun run(indexPath: File, outDir: File, profile: DifficultyProfile = Difficulty.Easy, log: (String) -> Unit = {}): List<Row> {
        val index = PuzzleJson.json.decodeFromString(CatalogIndex.serializer(), indexPath.readText())
        val puzzlesDir = File(indexPath.parentFile, "puzzles")
        File(outDir, "design").mkdirs()
        val pool = java.util.concurrent.Executors.newFixedThreadPool(Runtime.getRuntime().availableProcessors())
        val futures = index.puzzles.filter { it.source != "generated" && (!fogOnly || "fog-of-war" in it.tags) }.map { entry -> pool.submit<Row> {
            val began = System.currentTimeMillis()
            val deadline = System.nanoTime() + budgetMs * 1_000_000
            val row = try {
                var puzzle = PuzzleJson.decode(File(puzzlesDir, entry.id + ".json").readText())
                val size = "${puzzle.rows}x${puzzle.cols}"
                if (puzzle.solution == null) {
                    // Logic first: a grid the full solver completes (fog off) is the unique
                    // solution. If logic stalls even with every cell visible, the puzzle is
                    // unsolved for the scorer whatever its solution, so no search is needed.
                    val bare = puzzle.copy(fog = null, solution = List(puzzle.rows * puzzle.cols) { 0 })
                    val loadedBare = bare.load()
                    val logic = TracedSolver.solve(loadedBare, profile.solverOptions(deadline).copy(aha = false))
                    if (logic.board.any { it == EMPTY } || loadedBare.validate(logic.board.toIntArray()).isNotEmpty()) {
                        val report = Scorer.unsolved(logic, "no stored solution; logic stalls even with fog off")
                        val probes = logic.stall?.let { stall -> probes(bare, loadedBare.grid, stall, profile, deadline) } ?: emptyList()
                        return@submit Row(entry.id, entry.title, entry.difficulty, size, puzzle.fog != null, report, null, null, System.currentTimeMillis() - began, probes)
                    }
                    puzzle = puzzle.copy(solution = logic.board)
                }
                val loaded = puzzle.load()
                val report = Scorer.score(loaded, profile, deadline)
                val combined = TracedSolver.solve(loaded, profile.solverOptions(deadline).copy(split = false, aha = false))
                val matches = combined.solved == report.log.solved && combined.rounds == report.log.rounds && combined.board == report.log.board
                File(outDir, "design/${entry.id}.design.json").writeText(DesignReport.write(entry.id, loaded.grid, report))
                val probes = report.log.stall?.let { stall -> probes(puzzle, loaded.grid, stall, profile, deadline) } ?: emptyList()
                Row(entry.id, entry.title, entry.difficulty, size, puzzle.fog != null, report, null, matches, System.currentTimeMillis() - began, probes)
            } catch (e: TracedSolver.OutOfTime) {
                Row(entry.id, entry.title, entry.difficulty, "?", false, null, "over the " + budgetMs / 1000 + " s budget", null, System.currentTimeMillis() - began)
            } catch (e: Exception) {
                Row(entry.id, entry.title, entry.difficulty, "?", false, null, e.message ?: e.toString(), null, System.currentTimeMillis() - began)
            }
            log("${row.id} ${row.millis}ms " + (row.error ?: if (row.report!!.passed) "pass" else "fail"))
            row
        } }
        val rows = futures.map { it.get() }
        pool.shutdown()
        val groups = linkedMapOf(
            "easy 9x9 (difficulty <= 2)" to rows.filter { (it.difficulty ?: 99) <= 2 && it.size == "9x9" },
            "all hand-made" to rows,
            "hand-made fog" to rows.filter { it.fog },
        )
        File(outDir, "report.md").writeText(markdown(indexPath, groups, rows, profile))
        File(outDir, "report.json").writeText(Json { prettyPrint = true }.encodeToString(JsonObject.serializer(), json(groups)))
        return rows
    }

    private fun probes(puzzle: dev.connie.sudoku.model.Puzzle, grid: dev.connie.sudoku.grid.Grid, stall: Stall, profile: DifficultyProfile, deadline: Long): List<String> {
        val rows = (0 until grid.rows).map { grid.row(it) }
        val cols = (0 until grid.cols).map { grid.column(it) }
        val found = StallProbe.probe(grid, rows to cols, grid.boxes ?: grid.regions, stall).toMutableList()
        val options = profile.solverOptions(deadline)
        val parts = SpecSplitter.split(puzzle.constraints)
        val trial = runCatching { StallProbe.contradiction(puzzle, parts, stall, options) }.getOrNull()
        if (trial != null) found += StallProbe.CONTRADICTION + " (r" + (trial.cell / grid.cols + 1) + "c" + (trial.cell % grid.cols + 1) + "≠" + trial.digit + ", " + trial.rounds + " rounds)"
        if (puzzle.fog != null) {
            // Separates fog inference from clue logic: does the same solver finish once every clue is visible?
            val clear = runCatching { TracedSolver.solve(puzzle.copy(fog = null).load(), options.copy(aha = false)).solved }.getOrDefault(false)
            found += if (clear) "solves with fog off" else "stalls with fog off too"
        }
        return found.ifEmpty { listOf("none of these") }
    }

    private fun rate(pass: Int, total: Int) = if (total == 0) "-" else "%d/%d (%.0f%%)".format(pass, total, 100.0 * pass / total)

    private fun stats(rows: List<Row>): JsonObject = buildJsonObject {
        val scored = rows.filter { it.report != null }
        val solved = scored.filter { it.report!!.log.solved }
        put("puzzles", rows.size); put("errors", rows.count { it.error != null }); put("scored", scored.size); put("solved", solved.size)
        put("allChecksPass", scored.count { it.report!!.passed })
        putJsonObject("checks") {
            for (i in 1..Scorer.NAMES.size) putJsonObject(Scorer.NAMES[i - 1]) {
                val pool = if (i == 1) scored else solved
                put("pass", pool.count { r -> r.report!!.checks[i - 1].passed }); put("of", pool.size)
            }
        }
        putJsonObject("reasons") {
            for ((reason, list) in reasons(scored)) putJsonObject(reason) { put("count", list.size); putJsonArray("examples") { list.take(4).forEach { add(it.title) } } }
        }
        put("splitMismatches", scored.count { it.splitMatches == false })
    }

    private fun reasons(rows: List<Row>): List<Pair<String, List<Row>>> =
        rows.flatMap { r -> r.report!!.checks.mapNotNull { c -> c.reason?.let { it to r } } }
            .groupBy({ it.first }, { it.second }).toList().sortedByDescending { it.second.size }

    private fun json(groups: Map<String, List<Row>>) = buildJsonObject {
        for ((name, rows) in groups) put(name, stats(rows))
        putJsonArray("errors") { groups.values.flatten().filter { it.error != null }.distinctBy { it.id }.forEach { r -> addJsonObject { put("id", r.id); put("title", r.title); put("error", r.error) } } }
    }

    private fun markdown(indexPath: File, groups: Map<String, List<Row>>, rows: List<Row>, profile: DifficultyProfile): String = buildString {
        appendLine("# Solve-path scorer calibration")
        appendLine()
        appendLine("Index: ${indexPath}. Profile: ${profile.name} (thresholds untuned). Hand-made puzzles: ${rows.size}. Scored without pruning.")
        appendLine("Check 1 is over every scored puzzle; checks 2-9 are over puzzles the traced solver finishes.")
        appendLine()
        for ((name, group) in groups) {
            val scored = group.filter { it.report != null }
            val solved = scored.filter { it.report!!.log.solved }
            appendLine("## ${name}")
            appendLine()
            appendLine("Puzzles: ${group.size}, scored: ${scored.size}, errors: ${group.size - scored.size}, solved: ${solved.size}, all checks pass: ${rate(scored.count { it.report!!.passed }, scored.size)}, split/combined mismatches: ${scored.count { it.splitMatches == false }}")
            appendLine()
            appendLine("| # | Check | Pass rate |")
            appendLine("|---|---|---|")
            for (i in 1..Scorer.NAMES.size) {
                val pool = if (i == 1) scored else solved
                appendLine("| $i | ${Scorer.NAMES[i - 1]} | ${rate(pool.count { it.report!!.checks[i - 1].passed }, pool.size)} |")
            }
            appendLine()
            appendLine("| Failure reason | Count | Examples |")
            appendLine("|---|---|---|")
            for ((reason, list) in reasons(scored)) appendLine("| $reason | ${list.size} | ${list.take(4).joinToString("; ") { it.title }} |")
            appendLine()
        }
        val fog = rows.filter { it.fog && it.report != null && it.report.log.solved }
        if (fog.isNotEmpty()) {
            val discounted = profile.copy(fogCostFloor = Difficulty.DesignedEasy.fogCostFloor)
            fun line(p: DifficultyProfile, label: String): String {
                val used = fog.map { Scorer.budgetUsed(it.report!!.log, p) }.sorted()
                return "| " + label + " | " + rate(used.count { it <= p.budget }, used.size) + " | " + "%.1f".format(used[used.size / 2]) + " | " + "%.1f".format(used[(used.size * 3) / 4]) + " |"
            }
            appendLine("## Fog cost discount")
            appendLine()
            appendLine("Technique cost of the solved hand-made fog puzzles, as scored and with the designed fog discount (floor " + discounted.fogCostFloor + "), against a budget of " + profile.budget + ".")
            appendLine()
            appendLine("| Costs | Budget pass | Median | Upper quartile |")
            appendLine("|---|---|---|---|")
            appendLine(line(profile, "profile (floor " + profile.fogCostFloor + ")"))
            appendLine(line(discounted, "fog discount (floor " + discounted.fogCostFloor + ")"))
            appendLine()
        }
        appendLine("## Stall probes")
        appendLine()
        appendLine("At the stall of each unsolved puzzle, techniques beyond the Easy set that would make progress (a refuted guess is tried with fog off: place one candidate and run the Easy techniques to a contradiction; the quickest is shown).")
        appendLine()
        for ((name, group) in groups) {
            val stalled = group.filter { it.report != null && !it.report.log.solved && it.report.log.stall != null }
            appendLine("**${name}** (${stalled.size} stalled): " + stalled.flatMap { r -> r.probes.map { it.substringBefore(" (") } }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.joinToString(", ") { "${it.key} ${it.value}" })
            appendLine()
        }
        for ((name, group) in groups.entries.filter { it.key != "all hand-made" }) {
            val stalled = group.filter { it.report != null && !it.report.log.solved && it.report.log.stall != null }
            appendLine("### Stalled: ${name}")
            appendLine()
            appendLine("| Puzzle | Filled at stall | Beats | Probes |")
            appendLine("|---|---|---|---|")
            for (row in stalled.sortedByDescending { r -> r.report!!.log.stall!!.values.count { it != EMPTY } }) {
                val log = row.report!!.log
                appendLine("| ${row.title} (${row.id}) | ${log.stall!!.values.count { it != EMPTY }} | ${log.beats.size} | ${row.probes.joinToString(", ")} |")
            }
            appendLine()
        }
        val errors = rows.filter { it.error != null }
        if (errors.isNotEmpty()) {
            appendLine("## Not scored")
            appendLine()
            errors.forEach { appendLine("- ${it.title} (${it.id}): ${it.error}") }
            appendLine()
        }
        val slow = rows.sortedByDescending { it.millis }.take(5)
        appendLine("Slowest: " + slow.joinToString(", ") { "${it.title} ${it.millis} ms" })
    }
}

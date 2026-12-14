package dev.connie.sudoku.generator

import dev.connie.sudoku.grid.Grid
import kotlinx.serialization.json.*

/** The <id>.design.json record: check results, a short beat log, aha steps and given lateness. */
object DesignReport {
    private val pretty = Json { prettyPrint = true }

    fun json(id: String, grid: Grid, report: ScoreReport): JsonObject = buildJsonObject {
        val addr = { cell: Int -> grid.cellOf(cell).toAddress() }
        put("id", id)
        put("passed", report.passed)
        put("solved", report.log.solved)
        put("fog", report.log.fog)
        put("rounds", report.log.rounds)
        put("beats", report.log.beats.size)
        putJsonArray("checks") {
            for (c in report.checks) addJsonObject {
                put("number", c.number); put("name", c.name); put("passed", c.passed); put("evaluated", c.evaluated)
                c.reason?.let { put("reason", it) }; c.detail?.let { put("detail", it) }
            }
        }
        putJsonArray("log") {
            for (b in report.log.beats) addJsonObject {
                put("beat", b.index)
                put("rounds", "${b.rounds.first}-${b.rounds.last}")
                putJsonArray("placements") {
                    for (p in b.placements) add("${addr(p.cell)}=${p.digits.single()} by " + p.sources.filter { it != Source.House }.joinToString("+").ifEmpty { "house" } + " via " + p.via.sorted().joinToString("+"))
                }
                put("eliminations", b.steps.count { it.kind == StepKind.Elimination })
                val refuted = b.steps.filter { it.depth > 0 }
                if (refuted.isNotEmpty()) putJsonArray("contradictions") {
                    for (st in refuted) add(addr(st.cell) + "≠" + st.digits.single() + " by " + st.sources.joinToString("+") + " (depth " + st.depth + ")")
                }
            }
        }
        putJsonArray("aha") {
            for (a in report.log.aha) addJsonObject { put("beat", a.beat); put("kind", a.kind.name.lowercase()); put("cell", addr(a.cell)); putJsonArray("sources") { a.sources.forEach { add(it.toString()) } } }
        }
        putJsonArray("givens") {
            for (g in report.givens) addJsonObject {
                put("cell", g.address); put("visibleBeat", g.visibleBeat); put("firstUseBeat", g.firstUseBeat); put("lateness", g.lateness)
            }
        }
        putJsonObject("techniques") {
            val counts = report.log.beats.flatMap { it.steps }.filter { it.kind == StepKind.Elimination }.groupingBy { it.technique }.eachCount()
            for ((t, c) in counts.toSortedMap()) put(t, c)
        }
        put("totalGivenLateness", report.totalLateness)
        put("ahaBonus", report.ahaBonus)
        put("budgetUsed", report.budgetUsed)
        putJsonArray("unused") { report.unused.forEach { add(it) } }
    }

    fun write(id: String, grid: Grid, report: ScoreReport): String = pretty.encodeToString(JsonObject.serializer(), json(id, grid, report))
}

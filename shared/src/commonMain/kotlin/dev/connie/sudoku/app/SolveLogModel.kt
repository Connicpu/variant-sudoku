package dev.connie.sudoku.app

import dev.connie.sudoku.draw.Readable
import dev.connie.sudoku.engine.LoadedPuzzle
import dev.connie.sudoku.model.EMPTY
import dev.connie.sudoku.state.PlayState
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

internal const val SOLVE_LOG_SCHEMA_VERSION = 1
internal const val SOLVE_LOG_MAX_EVENTS = 10_000
internal const val SOLVE_LOG_RESTART_MIN_EVENTS = 5
internal const val WEB_SOLVE_LOG_APP_VERSION = "0.12.3"
internal const val WEB_SOLVE_LOG_START_PATH = "/api/solve-logs/start"
internal const val WEB_SOLVE_LOG_UPLOAD_PATH = "/api/solve-logs"

internal val SolveLogJson: Json = Json {
    prettyPrint = false
    encodeDefaults = false
    explicitNulls = false
    ignoreUnknownKeys = true
}

@Serializable
internal data class SolveLogEvent(
    val t: Long,
    val op: String,
    val cells: List<String>? = null,
    val v: Int? = null,
    val s: String? = null,
)

@Serializable
internal data class SolveLog(
    val schemaVersion: Int,
    val logId: String,
    val puzzleId: String,
    val puzzleTitle: String,
    val contentHash: String,
    val appVersion: String,
    val platform: String,
    val outcome: String? = null,
    val startedAt: String,
    val finishedAt: String? = null,
    val activeMs: Long,
    val events: List<SolveLogEvent>,
)

@Serializable
internal data class ActiveSolveLog(
    val logId: String,
    val puzzleId: String,
    val puzzleTitle: String,
    val contentHash: String,
    val appVersion: String,
    val startedAt: String,
    val startedAtEpochMillis: Long,
    val accumulatedActiveMs: Long = 0,
    val running: Boolean = false,
    val anchorEpochMillis: Long? = null,
    val events: List<SolveLogEvent> = emptyList(),
    val recordedSolve: Boolean = false,
)

@Serializable
internal data class WebSolveStartRequest(
    val puzzleId: String,
)

@Serializable
internal data class WebSolveStartResponse(
    val token: String,
    val logId: String,
    val minElapsedSec: Int = 60,
    val expiresAt: Long,
)

@Serializable
internal data class ActiveWebSolveLog(
    val active: ActiveSolveLog,
    val token: String? = null,
    val issuedAtEpochSec: Long? = null,
    val minElapsedSec: Int = 60,
    val expiresAt: Long? = null,
)

internal fun isoUtc(epochMillis: Long): String {
    val millis = epochMillis.coerceAtLeast(0)
    val totalSeconds = millis / 1000
    val days = totalSeconds / 86_400
    val rem = (totalSeconds % 86_400).toInt()
    val hour = rem / 3600
    val minute = (rem % 3600) / 60
    val second = rem % 60
    val civil = civilFromDays(days)
    fun pad(value: Int, width: Int) = value.toString().padStart(width, '0')
    return "${pad(civil.year, 4)}-${pad(civil.month, 2)}-${pad(civil.day, 2)}T${pad(hour, 2)}:${pad(minute, 2)}:${pad(second, 2)}Z"
}

private data class CivilDate(val year: Int, val month: Int, val day: Int)

/** Howard Hinnant's civil-from-days, with day 0 at 1970-01-01. */
private fun civilFromDays(daysSinceEpoch: Long): CivilDate {
    var z = daysSinceEpoch + 719_468
    val era = (if (z >= 0) z else z - 146_096) / 146_097
    val doe = (z - era * 146_097).toInt()
    val yoe = (doe - doe / 1460 + doe / 36524 - doe / 146_096) / 365
    val y = yoe + era.toInt() * 400
    val doy = doe - (365 * yoe + yoe / 4 - yoe / 100)
    val mp = (5 * doy + 2) / 153
    val d = doy - (153 * mp + 2) / 5 + 1
    val m = mp + if (mp < 10) 3 else -9
    return CivilDate(year = y + if (m <= 2) 1 else 0, month = m, day = d)
}

internal fun letterSymbol(letter: Int): String = ('A' + letter - 1).toString()

internal fun colorIndex(hex: String?): Int? {
    if (hex == null) return null
    val index = Readable.playerColors.indexOfFirst { it.equals(hex, ignoreCase = true) }
    return index.takeIf { it >= 0 }
}

internal fun addressOf(loaded: LoadedPuzzle, index: Int): String =
    loaded.grid.cellOf(index).toAddress()

internal fun boardChanged(before: PlayState, after: PlayState): Boolean =
    before.values != after.values ||
        before.cornerMarks != after.cornerMarks ||
        before.centerMarks != after.centerMarks ||
        before.colors != after.colors ||
        before.revealed != after.revealed ||
        before.letters != after.letters ||
        before.letterCorners != after.letterCorners ||
        before.letterCenters != after.letterCenters ||
        before.undo.size != after.undo.size ||
        before.redo.size != after.redo.size

/**
 * Turn one board change into the compact solve-log events for that move.
 * Timer-only updates produce nothing. Fog lifts are a separate event after the
 * digit that caused them. Undo and redo are recorded as themselves.
 */
internal fun solveLogEvents(
    loaded: LoadedPuzzle,
    before: PlayState,
    after: PlayState,
    t: Long,
): List<SolveLogEvent> {
    if (!boardChanged(before, after)) return emptyList()
    if (after.undo.size < before.undo.size && after.redo.size > before.redo.size) {
        return listOf(SolveLogEvent(t = t, op = "undo"))
    }
    if (after.redo.size < before.redo.size && after.undo.size > before.undo.size) {
        return listOf(SolveLogEvent(t = t, op = "redo"))
    }

    val events = ArrayList<SolveLogEvent>(2)
    val count = loaded.grid.cellCount

    val valueChanges = (0 until count).filter { before.values.getOrNull(it) != after.values.getOrNull(it) }
    if (valueChanges.isNotEmpty()) {
        val placed = valueChanges.filter { after.values[it] != EMPTY }
        val cleared = valueChanges.filter { after.values[it] == EMPTY }
        if (placed.isNotEmpty()) {
            val digit = after.values[placed.first()]
            val same = placed.all { after.values[it] == digit }
            if (same) {
                events += SolveLogEvent(
                    t = t,
                    op = "digit",
                    cells = placed.map { addressOf(loaded, it) },
                    v = digit,
                )
            } else {
                for (index in placed) {
                    events += SolveLogEvent(
                        t = t,
                        op = "digit",
                        cells = listOf(addressOf(loaded, index)),
                        v = after.values[index],
                    )
                }
            }
        }
        if (cleared.isNotEmpty()) {
            events += SolveLogEvent(
                t = t,
                op = "clear",
                cells = cleared.map { addressOf(loaded, it) },
            )
        }
    } else {
        val corner = markEvent(loaded, before.cornerMarks, after.cornerMarks, t, "corner")
        val center = markEvent(loaded, before.centerMarks, after.centerMarks, t, "center")
        val color = colorEvent(loaded, before.colors, after.colors, t)
        val letter = letterEvent(loaded, before.letters, after.letters, t)
        val letterCorner = markEvent(loaded, before.letterCorners, after.letterCorners, t, "corner")
        val letterCenter = markEvent(loaded, before.letterCenters, after.letterCenters, t, "center")
        listOfNotNull(corner, center, color, letter, letterCorner, letterCenter).forEach { events += it }
        if (events.isEmpty()) {
            val clearedMarks = clearedMarkCells(before, after)
            if (clearedMarks.isNotEmpty()) {
                events += SolveLogEvent(
                    t = t,
                    op = "clear",
                    cells = clearedMarks.map { addressOf(loaded, it) },
                )
            }
        }
    }

    val lifted = newlyLiftedFog(before.revealed, after.revealed)
    if (lifted.isNotEmpty()) {
        events += SolveLogEvent(
            t = t,
            op = "fog",
            cells = lifted.map { addressOf(loaded, it) },
        )
    }
    return events
}

private fun markEvent(
    loaded: LoadedPuzzle,
    before: List<List<Int>>,
    after: List<List<Int>>,
    t: Long,
    op: String,
): SolveLogEvent? {
    val count = loaded.grid.cellCount
    val changed = (0 until count).filter { index ->
        before.getOrElse(index) { emptyList() } != after.getOrElse(index) { emptyList() }
    }
    if (changed.isEmpty()) return null
    val added = LinkedHashSet<Int>()
    val removed = LinkedHashSet<Int>()
    for (index in changed) {
        val prev = before.getOrElse(index) { emptyList() }.toSet()
        val next = after.getOrElse(index) { emptyList() }.toSet()
        added += next - prev
        removed += prev - next
    }
    val digit = added.singleOrNull() ?: removed.singleOrNull()
    return SolveLogEvent(
        t = t,
        op = op,
        cells = changed.map { addressOf(loaded, it) },
        v = digit,
    )
}

private fun colorEvent(
    loaded: LoadedPuzzle,
    before: List<String?>,
    after: List<String?>,
    t: Long,
): SolveLogEvent? {
    val count = loaded.grid.cellCount
    val changed = (0 until count).filter { before.getOrNull(it) != after.getOrNull(it) }
    if (changed.isEmpty()) return null
    val painted = changed.mapNotNull { after.getOrNull(it) }.distinct()
    val value = painted.singleOrNull()?.let { colorIndex(it) }
    return SolveLogEvent(
        t = t,
        op = "color",
        cells = changed.map { addressOf(loaded, it) },
        v = value,
    )
}

private fun letterEvent(
    loaded: LoadedPuzzle,
    before: List<Int>,
    after: List<Int>,
    t: Long,
): SolveLogEvent? {
    val count = loaded.grid.cellCount
    val changed = (0 until count).filter { index ->
        (before.getOrNull(index) ?: EMPTY) != (after.getOrNull(index) ?: EMPTY)
    }
    if (changed.isEmpty()) return null
    val placed = changed.filter { (after.getOrNull(it) ?: EMPTY) != EMPTY }
    val cleared = changed.filter { (after.getOrNull(it) ?: EMPTY) == EMPTY }
    if (placed.isNotEmpty() && cleared.isEmpty()) {
        val letter = after[placed.first()]
        val same = placed.all { after[it] == letter }
        return if (same) {
            SolveLogEvent(
                t = t,
                op = "letter",
                cells = placed.map { addressOf(loaded, it) },
                s = letterSymbol(letter),
            )
        } else {
            SolveLogEvent(
                t = t,
                op = "letter",
                cells = placed.map { addressOf(loaded, it) },
            )
        }
    }
    return SolveLogEvent(
        t = t,
        op = "clear",
        cells = changed.map { addressOf(loaded, it) },
    )
}

private fun clearedMarkCells(before: PlayState, after: PlayState): List<Int> {
    val count = before.values.size
    return (0 until count).filter { index ->
        val marksCleared =
            (before.cornerMarks.getOrElse(index) { emptyList() }.isNotEmpty() &&
                after.cornerMarks.getOrElse(index) { emptyList() }.isEmpty()) ||
                (before.centerMarks.getOrElse(index) { emptyList() }.isNotEmpty() &&
                    after.centerMarks.getOrElse(index) { emptyList() }.isEmpty()) ||
                (before.letterCorners.getOrElse(index) { emptyList() }.isNotEmpty() &&
                    after.letterCorners.getOrElse(index) { emptyList() }.isEmpty()) ||
                (before.letterCenters.getOrElse(index) { emptyList() }.isNotEmpty() &&
                    after.letterCenters.getOrElse(index) { emptyList() }.isEmpty()) ||
                (before.colors.getOrNull(index) != null && after.colors.getOrNull(index) == null)
        marksCleared && before.values.getOrNull(index) == after.values.getOrNull(index)
    }
}

private fun newlyLiftedFog(before: List<Boolean>, after: List<Boolean>): List<Int> {
    if (after.isEmpty()) return emptyList()
    return after.indices.filter { index ->
        after[index] && before.getOrNull(index) != true
    }
}

internal fun parseWebSolveStart(body: String): WebSolveStartResponse? = runCatching {
    SolveLogJson.decodeFromString(WebSolveStartResponse.serializer(), body)
}.getOrNull()?.takeIf { it.token.isNotBlank() && it.logId.isNotBlank() }

internal fun webSolveLogReadyToUpload(
    session: ActiveWebSolveLog,
    puzzleId: String,
    nowEpochMillis: Long,
): Boolean {
    val token = session.token ?: return false
    val issuedAt = session.issuedAtEpochSec ?: return false
    val expiresAt = session.expiresAt ?: return false
    if (token.isBlank() || session.active.puzzleId != puzzleId) return false
    val nowSec = nowEpochMillis / 1000
    if (nowSec >= expiresAt) return false
    return nowSec - issuedAt >= session.minElapsedSec
}

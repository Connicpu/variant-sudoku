package dev.connie.sudoku.app

import dev.connie.sudoku.draw.Readable
import dev.connie.sudoku.engine.LoadedPuzzle
import dev.connie.sudoku.model.EMPTY
import dev.connie.sudoku.model.Puzzle
import dev.connie.sudoku.progress.contentHash
import dev.connie.sudoku.state.PlayState
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

internal const val SOLVE_LOG_SCHEMA_VERSION = 1
internal const val SOLVE_LOG_MAX_EVENTS = 10_000
internal const val SOLVE_LOG_MAX_QUEUE = 200
internal const val SOLVE_LOG_RESTART_MIN_EVENTS = 5
internal const val SOLVE_LOG_CONNECT_TIMEOUT_MS = 10_000
internal const val SOLVE_LOG_READ_TIMEOUT_MS = 10_000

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

internal fun interface SolveLogPoster {
    fun post(url: String, token: String, body: String): Int
}

internal object HttpSolveLogPoster : SolveLogPoster {
    override fun post(url: String, token: String, body: String): Int {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = SOLVE_LOG_CONNECT_TIMEOUT_MS
            readTimeout = SOLVE_LOG_READ_TIMEOUT_MS
            doOutput = true
            instanceFollowRedirects = true
            setRequestProperty("Authorization", "Bearer $token")
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Accept", "application/json")
        }
        try {
            connection.outputStream.use { stream ->
                stream.write(body.encodeToByteArray())
            }
            return connection.responseCode
        } finally {
            connection.disconnect()
        }
    }
}

internal fun isoUtc(epochMillis: Long): String = Instant.ofEpochMilli(epochMillis).toString()

internal fun newSolveLogId(): String = UUID.randomUUID().toString()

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

internal class SolveLogFiles(private val root: File) {
    private val activeDir = File(root, "solve-log-active")
    private val queueDir = File(root, "solve-log-queue")

    fun readActive(puzzleId: String): ActiveSolveLog? {
        val file = activeFile(puzzleId)
        if (!file.isFile) return null
        return runCatching {
            SolveLogJson.decodeFromString(ActiveSolveLog.serializer(), file.readText())
        }.getOrNull()?.takeIf { it.puzzleId == puzzleId }
    }

    fun writeActive(active: ActiveSolveLog) {
        writeAtomically(activeFile(active.puzzleId), SolveLogJson.encodeToString(ActiveSolveLog.serializer(), active))
    }

    fun clearActive(puzzleId: String) {
        activeFile(puzzleId).delete()
    }

    fun enqueue(log: SolveLog) {
        queueDir.mkdirs()
        val capped = if (log.events.size > SOLVE_LOG_MAX_EVENTS) {
            log.copy(events = log.events.take(SOLVE_LOG_MAX_EVENTS))
        } else {
            log
        }
        writeAtomically(File(queueDir, "${capped.logId}.json"), SolveLogJson.encodeToString(SolveLog.serializer(), capped))
        trimQueue()
    }

    fun queued(): List<File> {
        if (!queueDir.isDirectory) return emptyList()
        return queueDir.listFiles().orEmpty()
            .filter { it.isFile && it.name.endsWith(".json") }
            .sortedBy { it.lastModified() }
    }

    fun readQueued(file: File): SolveLog? = runCatching {
        SolveLogJson.decodeFromString(SolveLog.serializer(), file.readText())
    }.getOrNull()

    fun deleteQueued(file: File) {
        file.delete()
    }

    private fun trimQueue() {
        val files = queued()
        val extra = files.size - SOLVE_LOG_MAX_QUEUE
        if (extra <= 0) return
        files.take(extra).forEach { it.delete() }
    }

    private fun activeFile(puzzleId: String): File {
        val safeId = puzzleId.replace(Regex("[^A-Za-z0-9._-]"), "_")
        return File(activeDir, "$safeId.json")
    }

    private fun writeAtomically(target: File, text: String) {
        target.parentFile?.mkdirs()
        val tmp = File(target.parentFile, "${target.name}.tmp")
        tmp.writeText(text)
        if (!tmp.renameTo(target)) {
            target.writeText(text)
            tmp.delete()
        }
    }
}

internal class SolveLogUploader(
    private val files: SolveLogFiles,
    private val token: String,
    private val url: String,
    private val poster: SolveLogPoster = HttpSolveLogPoster,
) {
    fun flush() {
        if (token.isBlank() || url.isBlank()) return
        for (file in files.queued()) {
            val log = files.readQueued(file) ?: continue
            val body = SolveLogJson.encodeToString(SolveLog.serializer(), log)
            val code = try {
                poster.post(url, token, body)
            } catch (_: Exception) {
                return
            }
            if (code == 200 || code == 201) {
                files.deleteQueued(file)
            }
        }
    }
}

/**
 * Records one in-progress attempt per puzzle, writes finished logs to a local
 * queue, and flushes that queue off the main thread.
 */
class AndroidSolveLogs(
    root: File,
    private val token: String,
    private val url: String,
    private val appVersion: String,
    poster: (url: String, token: String, body: String) -> Int = { url, token, body ->
        HttpSolveLogPoster.post(url, token, body)
    },
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val clock: () -> Long = { System.currentTimeMillis() },
) : SolveLogSink {
    private val files = SolveLogFiles(root)
    private val uploader = SolveLogUploader(files, token, url, SolveLogPoster(poster))
    private val lock = Any()
    private var current: ActiveSolveLog? = null
    private var recording = false

    override fun openPuzzle(puzzle: Puzzle, play: PlayState, alreadySolved: Boolean, nowEpochMillis: Long) {
        synchronized(lock) {
            persistLocked(nowEpochMillis)
            recording = false
            current = null
            if (alreadySolved) {
                recoverSolvedLocked(puzzle, nowEpochMillis)
                return
            }
            val saved = files.readActive(puzzle.id)
            current = if (saved != null && saved.contentHash == puzzle.contentHash() && !saved.recordedSolve) {
                saved.copy(running = false, anchorEpochMillis = null)
            } else {
                freshLocked(puzzle, nowEpochMillis)
            }
            recording = true
            resumeLocked(nowEpochMillis)
            persistLocked(nowEpochMillis)
        }
    }

    override fun notePlay(
        puzzle: Puzzle,
        loaded: LoadedPuzzle,
        before: PlayState,
        after: PlayState,
        nowEpochMillis: Long,
    ) {
        synchronized(lock) {
            val active = current ?: return
            if (!recording || active.puzzleId != puzzle.id) return
            val t = activeMsLocked(active, nowEpochMillis)
            val added = solveLogEvents(loaded, before, after, t)
            if (added.isEmpty()) return
            val events = (active.events + added).let { list ->
                if (list.size > SOLVE_LOG_MAX_EVENTS) list.take(SOLVE_LOG_MAX_EVENTS) else list
            }
            current = active.copy(events = events)
        }
    }

    override fun markSolved(puzzle: Puzzle, nowEpochMillis: Long) {
        synchronized(lock) {
            val active = current ?: return
            if (!recording || active.puzzleId != puzzle.id || active.recordedSolve) return
            finishLocked(puzzle, active, "solved", nowEpochMillis)
        }
    }

    override fun markRestart(puzzle: Puzzle, nowEpochMillis: Long) {
        synchronized(lock) {
            val active = current
            if (active != null && recording && active.puzzleId == puzzle.id) {
                if (active.events.size >= SOLVE_LOG_RESTART_MIN_EVENTS) {
                    finishLocked(puzzle, active, "restarted", nowEpochMillis)
                } else {
                    files.clearActive(puzzle.id)
                    current = null
                    recording = false
                }
            }
            current = freshLocked(puzzle, nowEpochMillis)
            recording = true
            resumeLocked(nowEpochMillis)
            persistLocked(nowEpochMillis)
        }
    }

    override fun pause(nowEpochMillis: Long) {
        synchronized(lock) {
            pauseLocked(nowEpochMillis)
            persistLocked(nowEpochMillis)
        }
    }

    override fun resume(nowEpochMillis: Long) {
        synchronized(lock) {
            if (!recording) return
            resumeLocked(nowEpochMillis)
        }
    }

    override fun persistActive() {
        synchronized(lock) {
            persistLocked(clock())
        }
    }

    override fun leavePuzzle(nowEpochMillis: Long) {
        synchronized(lock) {
            pauseLocked(nowEpochMillis)
            persistLocked(nowEpochMillis)
            current = null
            recording = false
        }
    }

    override fun flush() {
        scope.launch {
            try {
                uploader.flush()
            } catch (_: Exception) {
                // Stay silent: a failed flush is retried on the next startup or catalog visit.
            }
        }
    }

    fun flushBlocking() {
        uploader.flush()
    }

    private fun recoverSolvedLocked(puzzle: Puzzle, nowEpochMillis: Long) {
        val saved = files.readActive(puzzle.id) ?: return
        if (saved.contentHash != puzzle.contentHash() || saved.recordedSolve) {
            files.clearActive(puzzle.id)
            return
        }
        finishLocked(puzzle, saved.copy(running = false, anchorEpochMillis = null), "solved", nowEpochMillis)
    }

    private fun finishLocked(puzzle: Puzzle, active: ActiveSolveLog, outcome: String, nowEpochMillis: Long) {
        val finished = active.copy(
            accumulatedActiveMs = activeMsLocked(active, nowEpochMillis),
            running = false,
            anchorEpochMillis = null,
            recordedSolve = outcome == "solved",
        )
        val log = SolveLog(
            schemaVersion = SOLVE_LOG_SCHEMA_VERSION,
            logId = finished.logId,
            puzzleId = finished.puzzleId,
            puzzleTitle = finished.puzzleTitle,
            contentHash = finished.contentHash,
            appVersion = finished.appVersion,
            platform = "android",
            outcome = outcome,
            startedAt = finished.startedAt,
            finishedAt = isoUtc(nowEpochMillis),
            activeMs = finished.accumulatedActiveMs,
            events = finished.events.take(SOLVE_LOG_MAX_EVENTS),
        )
        files.enqueue(log)
        files.clearActive(puzzle.id)
        current = null
        recording = false
        flush()
    }

    private fun freshLocked(puzzle: Puzzle, nowEpochMillis: Long): ActiveSolveLog = ActiveSolveLog(
        logId = newSolveLogId(),
        puzzleId = puzzle.id,
        puzzleTitle = puzzle.title,
        contentHash = puzzle.contentHash(),
        appVersion = appVersion,
        startedAt = isoUtc(nowEpochMillis),
        startedAtEpochMillis = nowEpochMillis,
    )

    private fun pauseLocked(nowEpochMillis: Long) {
        val active = current ?: return
        if (!active.running) return
        current = active.copy(
            accumulatedActiveMs = activeMsLocked(active, nowEpochMillis),
            running = false,
            anchorEpochMillis = null,
        )
    }

    private fun resumeLocked(nowEpochMillis: Long) {
        val active = current ?: return
        if (active.running) return
        current = active.copy(running = true, anchorEpochMillis = nowEpochMillis)
    }

    private fun persistLocked(nowEpochMillis: Long) {
        val active = current ?: return
        if (!recording) return
        val stored = if (active.running) {
            active.copy(
                accumulatedActiveMs = activeMsLocked(active, nowEpochMillis),
                running = false,
                anchorEpochMillis = null,
            )
        } else {
            active
        }
        files.writeActive(stored)
    }

    private fun activeMsLocked(active: ActiveSolveLog, nowEpochMillis: Long): Long {
        val running = if (active.running && active.anchorEpochMillis != null) {
            (nowEpochMillis - active.anchorEpochMillis).coerceAtLeast(0)
        } else {
            0
        }
        return active.accumulatedActiveMs + running
    }
}

package dev.connie.sudoku.app

import dev.connie.sudoku.engine.LoadedPuzzle
import dev.connie.sudoku.model.Puzzle
import dev.connie.sudoku.progress.contentHash
import dev.connie.sudoku.state.PlayState
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

internal const val SOLVE_LOG_MAX_QUEUE = 200
internal const val SOLVE_LOG_CONNECT_TIMEOUT_MS = 10_000
internal const val SOLVE_LOG_READ_TIMEOUT_MS = 10_000

fun interface SolveLogPoster {
    fun post(url: String, token: String, body: String, ownerKey: String?): Int
}

internal object HttpSolveLogPoster : SolveLogPoster {
    override fun post(url: String, token: String, body: String, ownerKey: String?): Int {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = SOLVE_LOG_CONNECT_TIMEOUT_MS
            readTimeout = SOLVE_LOG_READ_TIMEOUT_MS
            doOutput = true
            instanceFollowRedirects = true
            setRequestProperty("Authorization", "Bearer $token")
            val trimmedOwnerKey = ownerKey?.trim().orEmpty()
            if (trimmedOwnerKey.isNotEmpty()) {
                setRequestProperty("X-Owner-Key", trimmedOwnerKey)
            }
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

internal fun newSolveLogId(): String = UUID.randomUUID().toString()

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

    fun clearAll() {
        activeDir.deleteRecursively()
        queueDir.deleteRecursively()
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
    private val ownerKeyProvider: () -> String? = { null },
) {
    private val flushLock = Any()

    fun flush() {
        if (token.isBlank() || url.isBlank()) return
        synchronized(flushLock) {
            val ownerKey = ownerKeyProvider()?.trim()?.takeIf { it.isNotEmpty() }
            for (file in files.queued()) {
                val log = files.readQueued(file) ?: continue
                val body = SolveLogJson.encodeToString(SolveLog.serializer(), log)
                val code = try {
                    poster.post(url, token, body, ownerKey)
                } catch (_: Exception) {
                    return
                }
                if (code == 200 || code == 201) {
                    files.deleteQueued(file)
                }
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
        HttpSolveLogPoster.post(url, token, body, null)
    },
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val clock: () -> Long = { System.currentTimeMillis() },
    ownerKeyProvider: () -> String? = { null },
    private val posterWithOwner: SolveLogPoster? = null,
) : SolveLogSink {
    private val files = SolveLogFiles(root)
    private val uploader = SolveLogUploader(
        files = files,
        token = token,
        url = url,
        poster = posterWithOwner ?: SolveLogPoster { u, t, b, _ -> poster(u, t, b) },
        ownerKeyProvider = ownerKeyProvider,
    )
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

    override fun discardPending() {
        synchronized(lock) {
            current = null
            recording = false
            files.clearAll()
        }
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

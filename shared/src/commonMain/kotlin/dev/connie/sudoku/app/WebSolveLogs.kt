package dev.connie.sudoku.app

import dev.connie.sudoku.engine.LoadedPuzzle
import dev.connie.sudoku.model.Puzzle
import dev.connie.sudoku.progress.contentHash
import dev.connie.sudoku.state.PlayState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

data class WebSolveLogHttpResult(val code: Int, val body: String)

fun interface WebSolveLogHttp {
    fun post(path: String, token: String?, body: String): WebSolveLogHttpResult
}

interface WebSolveLogStore {
    fun read(puzzleId: String): String?
    fun write(puzzleId: String, text: String)
    fun clear(puzzleId: String)
}

/**
 * Browser solve logging. A start token is requested in the background; a missing,
 * early, or expired token skips upload without touching the puzzle screen.
 */
class WebSolveLogs(
    private val store: WebSolveLogStore,
    private val http: WebSolveLogHttp,
    private val appVersion: String = WEB_SOLVE_LOG_APP_VERSION,
    private val scope: CoroutineScope,
    private val clock: () -> Long,
    private val networkInline: Boolean = false,
) : SolveLogSink {
    private var current: ActiveWebSolveLog? = null
    private var recording = false
    private var startGeneration = 0

    override fun openPuzzle(puzzle: Puzzle, play: PlayState, alreadySolved: Boolean, nowEpochMillis: Long) {
        persistLocked(nowEpochMillis)
        recording = false
        current = null
        startGeneration += 1
        if (alreadySolved) {
            store.clear(puzzle.id)
            return
        }
        val saved = readSaved(puzzle)
        val nowSec = nowEpochMillis / 1000
        current = if (saved != null && saved.token != null && (saved.expiresAt ?: 0) > nowSec) {
            saved.copy(active = saved.active.copy(running = false, anchorEpochMillis = null))
        } else {
            ActiveWebSolveLog(active = freshActive(puzzle, nowEpochMillis, logId = "pending"))
        }
        recording = true
        resumeLocked(nowEpochMillis)
        persistLocked(nowEpochMillis)
        if (current?.token == null) requestStartLocked(puzzle.id)
    }

    override fun notePlay(
        puzzle: Puzzle,
        loaded: LoadedPuzzle,
        before: PlayState,
        after: PlayState,
        nowEpochMillis: Long,
    ) {
        val session = current ?: return
        if (!recording || session.active.puzzleId != puzzle.id) return
        val t = activeMsLocked(session.active, nowEpochMillis)
        val added = solveLogEvents(loaded, before, after, t)
        if (added.isEmpty()) return
        val events = (session.active.events + added).let { list ->
            if (list.size > SOLVE_LOG_MAX_EVENTS) list.take(SOLVE_LOG_MAX_EVENTS) else list
        }
        current = session.copy(active = session.active.copy(events = events))
    }

    override fun markSolved(puzzle: Puzzle, nowEpochMillis: Long) {
        val session = current ?: return
        if (!recording || session.active.puzzleId != puzzle.id || session.active.recordedSolve) return
        finishLocked(puzzle, session, "solved", nowEpochMillis)
    }

    override fun markRestart(puzzle: Puzzle, nowEpochMillis: Long) {
        val session = current
        if (session != null && recording && session.active.puzzleId == puzzle.id) {
            if (session.active.events.size >= SOLVE_LOG_RESTART_MIN_EVENTS) {
                finishLocked(puzzle, session, "restarted", nowEpochMillis)
            } else {
                store.clear(puzzle.id)
                current = null
                recording = false
                startGeneration += 1
            }
        }
        current = ActiveWebSolveLog(active = freshActive(puzzle, nowEpochMillis, logId = "pending"))
        recording = true
        resumeLocked(nowEpochMillis)
        persistLocked(nowEpochMillis)
        requestStartLocked(puzzle.id)
    }

    override fun pause(nowEpochMillis: Long) {
        pauseLocked(nowEpochMillis)
        persistLocked(nowEpochMillis)
    }

    override fun resume(nowEpochMillis: Long) {
        if (!recording) return
        resumeLocked(nowEpochMillis)
    }

    override fun persistActive() {
        persistLocked(clock())
    }

    override fun leavePuzzle(nowEpochMillis: Long) {
        pauseLocked(nowEpochMillis)
        persistLocked(nowEpochMillis)
        current = null
        recording = false
        startGeneration += 1
    }

    private fun requestStartLocked(puzzleId: String) {
        val generation = ++startGeneration
        val body = SolveLogJson.encodeToString(WebSolveStartRequest.serializer(), WebSolveStartRequest(puzzleId))
        runNetwork {
            val result = try {
                http.post(WEB_SOLVE_LOG_START_PATH, null, body)
            } catch (_: Exception) {
                return@runNetwork
            }
            if (result.code != 200) return@runNetwork
            val started = parseWebSolveStart(result.body) ?: return@runNetwork
            val session = current ?: return@runNetwork
            if (!recording || generation != startGeneration || session.active.puzzleId != puzzleId) return@runNetwork
            current = session.copy(
                active = session.active.copy(logId = started.logId),
                token = started.token,
                issuedAtEpochSec = clock() / 1000,
                minElapsedSec = started.minElapsedSec,
                expiresAt = started.expiresAt,
            )
            persistLocked(clock())
        }
    }

    private fun finishLocked(puzzle: Puzzle, session: ActiveWebSolveLog, outcome: String, nowEpochMillis: Long) {
        val finished = session.copy(
            active = session.active.copy(
                accumulatedActiveMs = activeMsLocked(session.active, nowEpochMillis),
                running = false,
                anchorEpochMillis = null,
                recordedSolve = outcome == "solved",
            ),
        )
        store.clear(puzzle.id)
        current = null
        recording = false
        startGeneration += 1
        if (!webSolveLogReadyToUpload(finished, puzzle.id, nowEpochMillis)) return
        val token = finished.token ?: return
        val log = SolveLog(
            schemaVersion = SOLVE_LOG_SCHEMA_VERSION,
            logId = finished.active.logId,
            puzzleId = finished.active.puzzleId,
            puzzleTitle = finished.active.puzzleTitle,
            contentHash = finished.active.contentHash,
            appVersion = finished.active.appVersion,
            platform = "web",
            outcome = outcome,
            startedAt = finished.active.startedAt,
            finishedAt = isoUtc(nowEpochMillis),
            activeMs = finished.active.accumulatedActiveMs,
            events = finished.active.events.take(SOLVE_LOG_MAX_EVENTS),
        )
        val body = SolveLogJson.encodeToString(SolveLog.serializer(), log)
        runNetwork {
            try {
                http.post(WEB_SOLVE_LOG_UPLOAD_PATH, token, body)
            } catch (_: Exception) {
                // Stay silent: a failed web upload is not retried and never shown.
            }
        }
    }

    private fun runNetwork(block: () -> Unit) {
        if (networkInline) {
            try {
                block()
            } catch (_: Exception) {
            }
        } else {
            scope.launch {
                try {
                    block()
                } catch (_: Exception) {
                }
            }
        }
    }

    private fun readSaved(puzzle: Puzzle): ActiveWebSolveLog? {
        val text = store.read(puzzle.id) ?: return null
        val saved = runCatching {
            SolveLogJson.decodeFromString(ActiveWebSolveLog.serializer(), text)
        }.getOrNull() ?: return null
        if (saved.active.puzzleId != puzzle.id || saved.active.contentHash != puzzle.contentHash()) return null
        if (saved.active.recordedSolve) return null
        return saved
    }

    private fun freshActive(puzzle: Puzzle, nowEpochMillis: Long, logId: String): ActiveSolveLog = ActiveSolveLog(
        logId = logId,
        puzzleId = puzzle.id,
        puzzleTitle = puzzle.title,
        contentHash = puzzle.contentHash(),
        appVersion = appVersion,
        startedAt = isoUtc(nowEpochMillis),
        startedAtEpochMillis = nowEpochMillis,
    )

    private fun pauseLocked(nowEpochMillis: Long) {
        val session = current ?: return
        val active = session.active
        if (!active.running) return
        current = session.copy(
            active = active.copy(
                accumulatedActiveMs = activeMsLocked(active, nowEpochMillis),
                running = false,
                anchorEpochMillis = null,
            ),
        )
    }

    private fun resumeLocked(nowEpochMillis: Long) {
        val session = current ?: return
        val active = session.active
        if (active.running) return
        current = session.copy(active = active.copy(running = true, anchorEpochMillis = nowEpochMillis))
    }

    private fun persistLocked(nowEpochMillis: Long) {
        val session = current ?: return
        if (!recording) return
        val storedActive = if (session.active.running) {
            session.active.copy(
                accumulatedActiveMs = activeMsLocked(session.active, nowEpochMillis),
                running = false,
                anchorEpochMillis = null,
            )
        } else {
            session.active
        }
        store.write(
            session.active.puzzleId,
            SolveLogJson.encodeToString(ActiveWebSolveLog.serializer(), session.copy(active = storedActive)),
        )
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

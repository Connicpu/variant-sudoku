package dev.connie.sudoku.app

import dev.connie.sudoku.engine.load
import dev.connie.sudoku.samples.SamplePuzzles
import dev.connie.sudoku.state.PlayState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WebSolveLogTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun adoptsTheServerLogIdAndUploadsAWebPayload() {
        val puzzle = SamplePuzzles.byId("classic-4")
        val loaded = puzzle.load()
        val store = MemoryStore()
        val http = RecordingHttp(
            startBody = """{"token":"web1.payload.sig","logId":"server-log-1","minElapsedSec":60,"expiresAt":2000000000}""",
        )
        var now = 1_000_000L
        val logs = webLogs(store, http, clock = { now })
        var play = PlayState.start(puzzle, now)
        logs.openPuzzle(puzzle, play, alreadySolved = false, now)
        play = play.enterDigit(loaded, 2, 3)
        logs.notePlay(puzzle, loaded, PlayState.start(puzzle, now), play, now + 500)

        now += 60_000L
        logs.markSolved(puzzle, now)

        assertEquals(listOf("/api/solve-logs/start", "/api/solve-logs"), http.paths)
        assertEquals("web1.payload.sig", http.tokens.last())
        val uploaded = json.parseToJsonElement(http.bodies.last()).jsonObject
        assertEquals("server-log-1", uploaded.getValue("logId").jsonPrimitive.content)
        assertEquals(puzzle.id, uploaded.getValue("puzzleId").jsonPrimitive.content)
        assertEquals("web", uploaded.getValue("platform").jsonPrimitive.content)
        assertEquals("solved", uploaded.getValue("outcome").jsonPrimitive.content)
        assertNull(store.read(puzzle.id))
    }

    @Test
    fun skipsUploadWhenTheTokenIsMissingTooSoonOrExpired() {
        val puzzle = SamplePuzzles.byId("classic-4")
        val loaded = puzzle.load()

        val missingStore = MemoryStore()
        val missingHttp = RecordingHttp(startCode = 429, startBody = """{"error":"rate"}""")
        val missing = webLogs(missingStore, missingHttp, clock = { 1_000_000L })
        missing.openPuzzle(puzzle, PlayState.start(puzzle), alreadySolved = false, 1_000_000L)
        missing.notePlay(puzzle, loaded, PlayState.start(puzzle), PlayState.start(puzzle).enterDigit(loaded, 2, 3), 1_000_500L)
        missing.markSolved(puzzle, 1_100_000L)
        assertEquals(listOf("/api/solve-logs/start"), missingHttp.paths)
        assertNull(missingStore.read(puzzle.id))

        var now = 2_000_000L
        val earlyHttp = RecordingHttp(
            startBody = """{"token":"web1.payload.sig","logId":"server-log-2","minElapsedSec":60,"expiresAt":2000000000}""",
        )
        val early = webLogs(MemoryStore(), earlyHttp, clock = { now })
        early.openPuzzle(puzzle, PlayState.start(puzzle), alreadySolved = false, now)
        early.markSolved(puzzle, now + 10_000L)
        assertEquals(listOf("/api/solve-logs/start"), earlyHttp.paths)

        now = 3_000_000L
        val expiredHttp = RecordingHttp(
            startBody = """{"token":"web1.payload.sig","logId":"server-log-3","minElapsedSec":60,"expiresAt":3000}""",
        )
        val expired = webLogs(MemoryStore(), expiredHttp, clock = { now })
        expired.openPuzzle(puzzle, PlayState.start(puzzle), alreadySolved = false, now)
        expired.markSolved(puzzle, now + 60_000L)
        assertEquals(listOf("/api/solve-logs/start"), expiredHttp.paths)
    }

    @Test
    fun ignoresAStoredAttemptForADifferentPuzzleId() {
        val puzzle = SamplePuzzles.byId("classic-4")
        val store = MemoryStore()
        store.write(
            puzzle.id,
            """{"active":{"logId":"stolen","puzzleId":"other-puzzle","puzzleTitle":"Other","contentHash":"abc","appVersion":"0.12.3","startedAt":"2026-12-25T02:10:00Z","startedAtEpochMillis":1000},"token":"web1.payload.sig","issuedAtEpochSec":1000,"minElapsedSec":60,"expiresAt":2000000000}""",
        )
        val http = RecordingHttp(
            startBody = """{"token":"web1.payload.sig","logId":"server-log-4","minElapsedSec":60,"expiresAt":2000000000}""",
        )
        val logs = webLogs(store, http, clock = { 5_000_000L })
        logs.openPuzzle(puzzle, PlayState.start(puzzle), alreadySolved = false, 5_000_000L)
        logs.markSolved(puzzle, 5_060_000L)
        val uploaded = json.parseToJsonElement(http.bodies.last()).jsonObject
        assertEquals(puzzle.id, uploaded.getValue("puzzleId").jsonPrimitive.content)
        assertEquals("server-log-4", uploaded.getValue("logId").jsonPrimitive.content)
        assertEquals("web", uploaded.getValue("platform").jsonPrimitive.content)
    }

    @Test
    fun reloadsTheSameLogIdAndTokenFromStorage() {
        val puzzle = SamplePuzzles.byId("classic-4")
        val store = MemoryStore()
        val http = RecordingHttp(
            startBody = """{"token":"web1.payload.sig","logId":"server-log-5","minElapsedSec":60,"expiresAt":2000000000}""",
        )
        var now = 4_000_000L
        val first = webLogs(store, http, clock = { now })
        first.openPuzzle(puzzle, PlayState.start(puzzle), alreadySolved = false, now)
        first.leavePuzzle(now + 1_000L)
        val saved = json.parseToJsonElement(store.read(puzzle.id)!!).jsonObject
        assertEquals("server-log-5", saved.getValue("active").jsonObject.getValue("logId").jsonPrimitive.content)
        assertEquals("web1.payload.sig", saved.getValue("token").jsonPrimitive.content)

        val secondHttp = RecordingHttp(startBody = """{"token":"other","logId":"other","minElapsedSec":60,"expiresAt":2000000000}""")
        val second = webLogs(store, secondHttp, clock = { now })
        second.openPuzzle(puzzle, PlayState.start(puzzle), alreadySolved = false, now + 2_000L)
        assertTrue(secondHttp.paths.isEmpty())
        now += 62_000L
        second.markSolved(puzzle, now)
        val uploaded = json.parseToJsonElement(secondHttp.bodies.single()).jsonObject
        assertEquals("server-log-5", uploaded.getValue("logId").jsonPrimitive.content)
        assertEquals("web", uploaded.getValue("platform").jsonPrimitive.content)
    }

    private fun webLogs(store: MemoryStore, http: RecordingHttp, clock: () -> Long) = WebSolveLogs(
        store = store,
        http = http,
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
        clock = clock,
        networkInline = true,
    )

    private class MemoryStore : WebSolveLogStore {
        private val values = HashMap<String, String>()
        override fun read(puzzleId: String): String? = values[puzzleId]
        override fun write(puzzleId: String, text: String) {
            values[puzzleId] = text
        }
        override fun clear(puzzleId: String) {
            values.remove(puzzleId)
        }
    }

    private class RecordingHttp(
        private val startCode: Int = 200,
        private val startBody: String,
    ) : WebSolveLogHttp {
        val paths = ArrayList<String>()
        val tokens = ArrayList<String?>()
        val bodies = ArrayList<String>()

        override fun post(path: String, token: String?, body: String): WebSolveLogHttpResult {
            paths += path
            tokens += token
            bodies += body
            return if (path.endsWith("/start")) {
                WebSolveLogHttpResult(startCode, startBody)
            } else {
                WebSolveLogHttpResult(200, """{"ok":true}""")
            }
        }
    }
}

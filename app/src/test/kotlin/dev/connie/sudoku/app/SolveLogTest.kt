package dev.connie.sudoku.app

import dev.connie.sudoku.engine.load
import dev.connie.sudoku.model.Fog
import dev.connie.sudoku.progress.contentHash
import dev.connie.sudoku.progress.isSolved
import dev.connie.sudoku.samples.SamplePuzzles
import dev.connie.sudoku.state.PlayState
import java.io.File
import java.nio.file.Files
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SolveLogTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun recordsDigitsMarksColorsClearsUndoRedoFogAndActiveTime() {
        val puzzle = SamplePuzzles.byId("classic-4").copy(
            id = "fog-log",
            givens = emptyMap(),
            fog = Fog(lights = listOf("r1c1")),
        )
        val loaded = puzzle.load()
        val dir = Files.createTempDirectory("solve-log-record").toFile()
        var now = 1_000L
        val logs = logger(dir, clock = { now })
        var play = PlayState.start(puzzle, now)
        logs.openPuzzle(puzzle, play, alreadySolved = false, now)

        now = 1_200L
        play = apply(logs, puzzle, loaded, play, now) { it.toggleCorner(loaded, 2, 3) }
        play = apply(logs, puzzle, loaded, play, now) { it.toggleCenter(loaded, 2, 1) }
        play = apply(logs, puzzle, loaded, play, now) { it.setColor(loaded, 2, "#F4D35E") }
        play = apply(logs, puzzle, loaded, play, now) { it.enterDigit(loaded, 2, 3) }
        play = apply(logs, puzzle, loaded, play, now) { it.clearCell(loaded, 2) }
        play = apply(logs, puzzle, loaded, play, now) { it.undo() }
        play = apply(logs, puzzle, loaded, play, now) { it.redo() }

        now = 2_000L
        logs.pause(now)
        now = 5_000L
        logs.resume(now)
        now = 5_400L
        play = apply(logs, puzzle, loaded, play, now) { it.enterSelectionLetter(loaded, listOf(4), 1) }

        logs.persistActive()
        val active = readJson(File(dir, "solve-log-active/fog-log.json"))
        val events = active.getValue("events").jsonArray.map { it.jsonObject }
        assertEquals(
            listOf("corner", "center", "color", "digit", "fog", "clear", "undo", "redo", "letter"),
            events.map { it.getValue("op").jsonPrimitive.content },
        )
        assertEquals(listOf("r1c3"), events[0].getValue("cells").jsonArray.map { it.jsonPrimitive.content })
        assertEquals(3, events[0].getValue("v").jsonPrimitive.int)
        assertEquals(0, events[2].getValue("v").jsonPrimitive.int)
        assertEquals("A", events.last().getValue("s").jsonPrimitive.content)
        assertTrue(events.any { it.getValue("op").jsonPrimitive.content == "fog" })
        assertEquals(1_400L, events.last().getValue("t").jsonPrimitive.long)
        assertEquals(puzzle.contentHash(), active.getValue("contentHash").jsonPrimitive.content)
    }

    @Test
    fun openingAnAlreadySolvedPuzzleDoesNotRecord() {
        val puzzle = SamplePuzzles.byId("classic-4")
        val loaded = puzzle.load()
        val solved = PlayState.start(puzzle).copy(values = puzzle.solution!!)
        assertTrue(solved.isSolved(loaded))
        val dir = Files.createTempDirectory("solve-log-solved").toFile()
        val logs = logger(dir)
        logs.openPuzzle(puzzle, solved, alreadySolved = true, 1_000L)
        logs.notePlay(puzzle, loaded, solved, solved.enterDigit(loaded, 2, 4), 1_200L)
        logs.markSolved(puzzle, 1_300L)
        logs.leavePuzzle(1_400L)
        assertFalse(File(dir, "solve-log-active/${puzzle.id}.json").exists())
        assertTrue(queueFiles(dir).isEmpty())
    }

    @Test
    fun restartAfterFiveEventsQueuesRestartedLogAndStartsAFreshId() {
        val puzzle = SamplePuzzles.byId("classic-4")
        val loaded = puzzle.load()
        val dir = Files.createTempDirectory("solve-log-restart").toFile()
        val logs = logger(dir)
        var play = PlayState.start(puzzle, 1_000L)
        logs.openPuzzle(puzzle, play, alreadySolved = false, 1_000L)
        play = apply(logs, puzzle, loaded, play, 1_100L) { it.toggleCorner(loaded, 2, 1) }
        play = apply(logs, puzzle, loaded, play, 1_200L) { it.toggleCorner(loaded, 2, 2) }
        play = apply(logs, puzzle, loaded, play, 1_300L) { it.toggleCenter(loaded, 2, 3) }
        play = apply(logs, puzzle, loaded, play, 1_400L) { it.setColor(loaded, 2, "#EE964B") }
        play = apply(logs, puzzle, loaded, play, 1_500L) { it.enterDigit(loaded, 2, 3) }
        logs.persistActive()
        val firstId = readJson(File(dir, "solve-log-active/${puzzle.id}.json")).getValue("logId").jsonPrimitive.content

        logs.markRestart(puzzle, 2_000L)
        val queued = queueFiles(dir)
        assertEquals(1, queued.size)
        val finished = readJson(queued.single())
        assertEquals("restarted", finished.getValue("outcome").jsonPrimitive.content)
        assertEquals(firstId, finished.getValue("logId").jsonPrimitive.content)
        assertEquals(5, finished.getValue("events").jsonArray.size)

        logs.persistActive()
        val next = readJson(File(dir, "solve-log-active/${puzzle.id}.json"))
        assertNotEquals(firstId, next.getValue("logId").jsonPrimitive.content)
        assertEquals(0, next["events"]?.jsonArray?.size ?: 0)
    }

    @Test
    fun restartWithFewerThanFiveEventsDoesNotQueue() {
        val puzzle = SamplePuzzles.byId("classic-4")
        val loaded = puzzle.load()
        val dir = Files.createTempDirectory("solve-log-short-restart").toFile()
        val logs = logger(dir)
        var play = PlayState.start(puzzle, 1_000L)
        logs.openPuzzle(puzzle, play, alreadySolved = false, 1_000L)
        play = apply(logs, puzzle, loaded, play, 1_100L) { it.toggleCorner(loaded, 2, 1) }
        play = apply(logs, puzzle, loaded, play, 1_200L) { it.enterDigit(loaded, 2, 3) }
        logs.markRestart(puzzle, 2_000L)
        assertTrue(queueFiles(dir).isEmpty())
        logs.persistActive()
        val next = readJson(File(dir, "solve-log-active/${puzzle.id}.json"))
        assertEquals(0, next["events"]?.jsonArray?.size ?: 0)
    }

    @Test
    fun solvedAttemptIsQueuedOnceAndUploaderDeletesOnSuccess() {
        val puzzle = SamplePuzzles.byId("classic-4")
        val loaded = puzzle.load()
        val dir = Files.createTempDirectory("solve-log-upload").toFile()
        val posts = ArrayList<String>()
        val logs = AndroidSolveLogs(
            root = dir,
            token = "test-token",
            url = "https://sudoku.cczhome.net/api/solve-logs",
            appVersion = "0.12.3",
            poster = { _, token, body ->
                posts += token
                assertTrue(body.contains("\"schemaVersion\":1") || body.contains("\"schemaVersion\": 1"))
                201
            },
        )
        var play = PlayState.start(puzzle, 1_000L)
        logs.openPuzzle(puzzle, play, alreadySolved = false, 1_000L)
        play = apply(logs, puzzle, loaded, play, 1_100L) { it.enterDigit(loaded, 2, 3) }
        logs.markSolved(puzzle, 2_000L)
        logs.markSolved(puzzle, 2_100L)
        logs.flushBlocking()
        assertEquals(listOf("test-token"), posts)
        assertTrue(queueFiles(dir).isEmpty())

        val onceDir = Files.createTempDirectory("solve-log-once").toFile()
        val once = logger(onceDir)
        once.openPuzzle(puzzle, PlayState.start(puzzle, 1_000L), alreadySolved = false, 1_000L)
        once.markSolved(puzzle, 2_000L)
        once.markSolved(puzzle, 2_100L)
        assertEquals(1, queueFiles(onceDir).size)
        val queued = readJson(queueFiles(onceDir).single())
        assertEquals("solved", queued.getValue("outcome").jsonPrimitive.content)
        assertEquals("android", queued.getValue("platform").jsonPrimitive.content)
        assertEquals("0.12.3", queued.getValue("appVersion").jsonPrimitive.content)
    }

    @Test
    fun uploaderKeepsTheQueueOnFailureAndDoesNothingWhenTheTokenIsBlank() {
        val dir = Files.createTempDirectory("solve-log-offline").toFile()
        val queue = File(dir, "solve-log-queue").apply { mkdirs() }
        File(queue, "keep-me.json").writeText(
            """{"schemaVersion":1,"logId":"keep-me","puzzleId":"classic-4","puzzleTitle":"Four by four","contentHash":"abc","appVersion":"0.12.3","platform":"android","outcome":"solved","startedAt":"2026-12-25T02:10:00Z","finishedAt":"2026-12-25T02:14:32Z","activeMs":10,"events":[]}""",
        )
        var calls = 0
        val failing = AndroidSolveLogs(
            root = dir,
            token = "test-token",
            url = "https://sudoku.cczhome.net/api/solve-logs",
            appVersion = "0.12.3",
            poster = { _, _, _ ->
                calls += 1
                503
            },
        )
        failing.flushBlocking()
        assertEquals(1, calls)
        assertEquals(1, queueFiles(dir).size)

        val offline = AndroidSolveLogs(
            root = dir,
            token = "test-token",
            url = "https://sudoku.cczhome.net/api/solve-logs",
            appVersion = "0.12.3",
            poster = { _, _, _ -> error("offline") },
        )
        offline.flushBlocking()
        assertEquals(1, queueFiles(dir).size)

        val blank = AndroidSolveLogs(
            root = dir,
            token = "",
            url = "https://sudoku.cczhome.net/api/solve-logs",
            appVersion = "0.12.3",
            poster = { _, _, _ ->
                calls += 1
                200
            },
        )
        blank.flushBlocking()
        assertEquals(1, calls)
        assertEquals(1, queueFiles(dir).size)
    }

    private fun logger(dir: File, clock: () -> Long = { 1_000L }) = AndroidSolveLogs(
        root = dir,
        token = "",
        url = "https://sudoku.cczhome.net/api/solve-logs",
        appVersion = "0.12.3",
        poster = { _, _, _ -> error("blank token must not upload") },
        clock = clock,
    )

    private fun apply(
        logs: AndroidSolveLogs,
        puzzle: dev.connie.sudoku.model.Puzzle,
        loaded: dev.connie.sudoku.engine.LoadedPuzzle,
        before: PlayState,
        now: Long,
        edit: (PlayState) -> PlayState,
    ): PlayState {
        val after = edit(before)
        logs.notePlay(puzzle, loaded, before, after, now)
        return after
    }

    private fun queueFiles(dir: File): List<File> =
        File(dir, "solve-log-queue").listFiles().orEmpty().filter { it.isFile && it.name.endsWith(".json") }

    private fun readJson(file: File): JsonObject = json.parseToJsonElement(file.readText()).jsonObject
}

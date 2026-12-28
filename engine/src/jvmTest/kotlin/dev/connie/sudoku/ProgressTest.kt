package dev.connie.sudoku

import dev.connie.sudoku.engine.load
import dev.connie.sudoku.io.PuzzleJson
import dev.connie.sudoku.model.Fog
import dev.connie.sudoku.progress.ProgressFiles
import dev.connie.sudoku.progress.SavedProgress
import dev.connie.sudoku.progress.formatElapsed
import dev.connie.sudoku.progress.ProgressStatus
import dev.connie.sudoku.progress.contentHash
import dev.connie.sudoku.progress.frozenForStorage
import dev.connie.sudoku.progress.isSolved
import dev.connie.sudoku.progress.openedPlay
import dev.connie.sudoku.progress.resumeClock
import dev.connie.sudoku.progress.storedSession
import dev.connie.sudoku.samples.SamplePuzzles
import dev.connie.sudoku.state.PlayState
import org.junit.jupiter.api.Test
import java.io.File
import java.nio.file.Files
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ProgressTest {
    @Test
    fun contentHashChangesWhenTheGridChanges() {
        val puzzle = SamplePuzzles.byId("classic-4")
        assertEquals(puzzle.contentHash(), puzzle.contentHash())
        val changed = puzzle.copy(givens = puzzle.givens + ("r1c3" to 3))
        assertNotEquals(puzzle.contentHash(), changed.contentHash())
    }

    @Test
    fun saveRestoresMarksFogUndoAndTimerAndIgnoresADifferentPuzzleBody() {
        val puzzle = SamplePuzzles.byId("classic-4").copy(fog = Fog(lights = listOf("r1c1")))
        val dir = Files.createTempDirectory("progress").toFile()
        val started = PlayState.start(puzzle, nowEpochMillis = 1_000)
        val edited = started.enterDigit(puzzle.load(), 2, 3)
            .toggleCorner(puzzle.load(), 7, 1)
            .setColor(puzzle.load(), 6, "#F4D35E")
        val stored = edited.frozenForStorage(4_000)
        ProgressFiles.write(dir, puzzle, stored, solvedNow = false)
        val loaded = ProgressFiles.read(dir, puzzle)
        assertEquals(stored.values, loaded?.state?.values)
        assertEquals(listOf(1), loaded?.state?.cornerMarks?.get(7))
        assertEquals("#F4D35E", loaded?.state?.colors?.get(6))
        assertEquals(stored.revealed, loaded?.state?.revealed)
        assertEquals(stored.undo.size, loaded?.state?.undo?.size)
        assertEquals(3_000, loaded?.state?.elapsedMillis)
        assertTrue(loaded?.state?.timerRunning == true)
        assertNull(loaded?.state?.timerAnchorEpochMillis)
        val resumed = loaded!!.state.resumeClock(10_000)
        assertEquals(3_000, resumed.displayedElapsed(10_000))
        assertEquals(4_000, resumed.displayedElapsed(11_000))

        val republished = puzzle.copy(givens = puzzle.givens + ("r2c1" to 9))
        assertNull(ProgressFiles.read(dir, republished))
        assertEquals(ProgressStatus.NotStarted, ProgressFiles.status(dir, republished))
        assertEquals(ProgressStatus.InProgress, ProgressFiles.status(dir, puzzle))
        val glance = ProgressFiles.glance(dir, puzzle, nowEpochMillis = 10_000)
        assertEquals(ProgressStatus.InProgress, glance.status)
        assertEquals(3_000, glance.elapsedMillis)
    }

    @Test
    fun aFinishedGridIsCompletedAndRestartKeepsThatMark() {
        val puzzle = SamplePuzzles.byId("classic-4")
        val solvedValues = puzzle.solution!!.map { it }
        val finished = PlayState.start(puzzle).copy(values = solvedValues)
        assertTrue(finished.isSolved(puzzle.load()))
        val dir = Files.createTempDirectory("done").toFile()
        ProgressFiles.write(dir, puzzle, finished, solvedNow = true)
        assertEquals(ProgressStatus.Completed, ProgressFiles.status(dir, puzzle))
        val fresh = PlayState.start(puzzle, nowEpochMillis = 50)
        ProgressFiles.restart(dir, puzzle, fresh)
        assertEquals(ProgressStatus.Completed, ProgressFiles.status(dir, puzzle))
        assertEquals(fresh.values, ProgressFiles.read(dir, puzzle)?.state?.values)
        assertFalse(fresh.isSolved(puzzle.load()))
    }

    @Test
    fun openingStartsTheClockAndKeepsAPauseOrAFinishedBoardStopped() {
        val puzzle = SamplePuzzles.byId("classic-4")
        val loaded = puzzle.load()
        val opened = openedPlay(puzzle, saved = null, nowEpochMillis = 5_000)
        assertTrue(opened.timerRunning)
        assertEquals(0, opened.displayedElapsed(5_000))
        assertEquals(1_000, opened.displayedElapsed(6_000))

        val running = PlayState.start(puzzle, nowEpochMillis = 1_000).enterDigit(loaded, 2, 3)
        val stored = running.storedSession(4_000)
        val resumed = openedPlay(puzzle, stored, nowEpochMillis = 9_000)
        assertTrue(resumed.timerRunning)
        assertEquals(3, resumed.values[2])
        assertEquals(3_000, resumed.displayedElapsed(9_000))
        assertEquals(4_000, resumed.displayedElapsed(10_000))

        val paused = running.pauseTimer(4_000).storedSession(4_000)
        val stayed = openedPlay(puzzle, paused, nowEpochMillis = 9_000)
        assertFalse(stayed.timerRunning)
        assertEquals(3_000, stayed.displayedElapsed(12_000))

        val solved = PlayState.start(puzzle).copy(values = puzzle.solution!!.toList())
        assertTrue(solved.isSolved(loaded))
        val finished = openedPlay(puzzle, solved, nowEpochMillis = 9_000)
        assertFalse(finished.timerRunning)
        assertTrue(finished.isSolved(loaded))
    }

    @Test
    fun backgroundingBakesTheClockAndResumeSkipsTheGap() {
        val started = PlayState.start(SamplePuzzles.byId("classic-4"), nowEpochMillis = 1_000)
        val parked = started.storedSession(4_000, resumeWhenForeground = true)
        assertEquals(3_000, parked.elapsedMillis)
        assertTrue(parked.timerRunning)
        assertNull(parked.timerAnchorEpochMillis)
        val pausedOnScreen = started.pauseTimer(4_000)
        assertFalse(pausedOnScreen.timerRunning)
        assertEquals(parked, pausedOnScreen.storedSession(9_000, resumeWhenForeground = true))
        val resumed = parked.resumeClock(20_000)
        assertEquals(3_000, resumed.displayedElapsed(20_000))
        assertEquals(4_000, resumed.displayedElapsed(21_000))
        val leftPaused = pausedOnScreen.storedSession(9_000)
        assertFalse(leftPaused.timerRunning)
        assertEquals(3_000, leftPaused.elapsedMillis)
    }

    @Test
    fun anEmptyBoardIsNotInProgress() {
        val puzzle = SamplePuzzles.byId("classic-4")
        val loaded = puzzle.load()
        val dir = Files.createTempDirectory("empty-board").toFile()
        val started = PlayState.start(puzzle, nowEpochMillis = 1_000)
        val peeked = started.storedSession(8_000, resumeWhenForeground = true)
        ProgressFiles.write(dir, puzzle, peeked, solvedNow = false)
        assertEquals(ProgressStatus.NotStarted, ProgressFiles.status(dir, puzzle))
        assertNull(ProgressFiles.read(dir, puzzle))

        val withDigit = started.enterDigit(loaded, 2, 3).storedSession(9_000)
        ProgressFiles.write(dir, puzzle, withDigit, solvedNow = false)
        assertEquals(ProgressStatus.InProgress, ProgressFiles.status(dir, puzzle))
        val undone = withDigit.undo().storedSession(10_000)
        ProgressFiles.write(dir, puzzle, undone, solvedNow = false)
        assertEquals(ProgressStatus.NotStarted, ProgressFiles.status(dir, puzzle))

        val marked = started.toggleCorner(loaded, 6, 2)
        ProgressFiles.write(dir, puzzle, marked, solvedNow = false)
        assertEquals(ProgressStatus.InProgress, ProgressFiles.status(dir, puzzle))
        ProgressFiles.write(dir, puzzle, marked.clearCornerMarks(loaded, listOf(6)), solvedNow = false)
        assertEquals(ProgressStatus.NotStarted, ProgressFiles.status(dir, puzzle))

        val centered = started.toggleCenter(loaded, 6, 2)
        ProgressFiles.write(dir, puzzle, centered, solvedNow = false)
        assertEquals(ProgressStatus.InProgress, ProgressFiles.status(dir, puzzle))
        val coloured = started.setColor(loaded, 6, "#F4D35E")
        ProgressFiles.write(dir, puzzle, coloured, solvedNow = false)
        assertEquals(ProgressStatus.InProgress, ProgressFiles.status(dir, puzzle))
        ProgressFiles.write(dir, puzzle, coloured.clearColors(loaded, listOf(6)), solvedNow = false)
        assertEquals(ProgressStatus.NotStarted, ProgressFiles.status(dir, puzzle))

        val filled = started.enterDigit(loaded, 2, 3)
        ProgressFiles.write(dir, puzzle, filled, solvedNow = false)
        ProgressFiles.restart(dir, puzzle, PlayState.start(puzzle, nowEpochMillis = 50))
        assertEquals(ProgressStatus.NotStarted, ProgressFiles.status(dir, puzzle))
        assertNull(ProgressFiles.read(dir, puzzle))
    }

    @Test
    fun lettersStartThePuzzleAndDoNotSolveIt() {
        val puzzle = SamplePuzzles.byId("classic-4")
        val loaded = puzzle.load()
        val dir = Files.createTempDirectory("letter-progress").toFile()
        val started = PlayState.start(puzzle, nowEpochMillis = 1_000)
        assertFalse(started.isSolved(loaded))

        val placed = started.enterSelectionLetter(loaded, listOf(2), 1).storedSession(2_000)
        ProgressFiles.write(dir, puzzle, placed, solvedNow = false)
        assertEquals(ProgressStatus.InProgress, ProgressFiles.status(dir, puzzle))
        assertEquals(ProgressStatus.InProgress, ProgressFiles.readIndex(dir, 2_000)[puzzle.id]?.status)
        assertFalse(placed.isSolved(loaded))

        val corners = started.toggleLetterCorner(loaded, listOf(6), 2)
        ProgressFiles.write(dir, puzzle, corners, solvedNow = false)
        assertEquals(ProgressStatus.InProgress, ProgressFiles.status(dir, puzzle))
        val centers = started.toggleLetterCenter(loaded, listOf(6), 3)
        ProgressFiles.write(dir, puzzle, centers, solvedNow = false)
        assertEquals(ProgressStatus.InProgress, ProgressFiles.status(dir, puzzle))

        ProgressFiles.write(dir, puzzle, corners.clearLetterCorners(loaded, listOf(6)), solvedNow = false)
        assertEquals(ProgressStatus.NotStarted, ProgressFiles.status(dir, puzzle))
        assertNull(ProgressFiles.read(dir, puzzle))
        assertNull(ProgressFiles.readIndex(dir, 3_000)[puzzle.id])

        val stale = SavedProgress(
            puzzleId = puzzle.id,
            contentHash = puzzle.contentHash(),
            completed = false,
            inProgress = false,
            state = placed,
        )
        val safeId = puzzle.id.replace(Regex("[^A-Za-z0-9._-]"), "_")
        File(dir, "${safeId}__${puzzle.contentHash()}.json").writeText(
            PuzzleJson.json.encodeToString(SavedProgress.serializer(), stale) + "\n",
        )
        assertEquals(ProgressStatus.InProgress, ProgressFiles.glance(dir, puzzle).status)
        assertEquals(ProgressStatus.InProgress, ProgressFiles.readIndex(dir, 4_000)[puzzle.id]?.status)
        assertFalse(placed.isSolved(loaded))
    }

    @Test
    fun aSavedEmptyBoardReadsAsNotStarted() {
        val puzzle = SamplePuzzles.byId("classic-4")
        val dir = Files.createTempDirectory("stale-progress").toFile()
        val idle = PlayState.start(puzzle).copy(elapsedMillis = 12_000, timerRunning = true)
        val saved = SavedProgress(
            puzzleId = puzzle.id,
            contentHash = puzzle.contentHash(),
            completed = false,
            inProgress = true,
            state = idle,
        )
        val safeId = puzzle.id.replace(Regex("[^A-Za-z0-9._-]"), "_")
        File(dir, "${safeId}__${puzzle.contentHash()}.json").writeText(
            PuzzleJson.json.encodeToString(SavedProgress.serializer(), saved) + "\n",
        )
        val glance = ProgressFiles.glance(dir, puzzle, nowEpochMillis = 20_000)
        assertEquals(ProgressStatus.NotStarted, glance.status)
        assertEquals(ProgressStatus.NotStarted, ProgressFiles.status(dir, puzzle))
    }

    @Test
    fun theClockStaysOneWidthUntilAnHourAndThenShowsHours() {
        assertEquals("00:00", formatElapsed(0))
        assertEquals("00:59", formatElapsed(59_000))
        assertEquals("09:59", formatElapsed(9 * 60_000 + 59_000))
        assertEquals("10:00", formatElapsed(10 * 60_000))
        assertEquals("59:59", formatElapsed(59 * 60_000 + 59_000))
        assertEquals(5, formatElapsed(0).length)
        assertEquals(5, formatElapsed(10 * 60_000).length)
        assertEquals("1:00:00", formatElapsed(3_600_000))
        assertEquals("1:01:01", formatElapsed(3_600_000 + 61_000))
        assertEquals("100:00:00", formatElapsed(100L * 3_600_000))
        assertEquals(7, formatElapsed(3_600_000).length)
        assertEquals(7, formatElapsed(9 * 3_600_000 + 59_000).length)
    }

    @Test
    fun solvedDateIsRecordedOnceAndPreservedAcrossSavesAndRestarts() {
        val puzzle = SamplePuzzles.byId("classic-4")
        val dir = Files.createTempDirectory("sudoku-solved-date").toFile()
        val solved = PlayState.start(puzzle, nowEpochMillis = 1_000L).copy(
            values = puzzle.solution?.toList() ?: PlayState.start(puzzle).values,
        )

        // First solve records solvedDate.
        ProgressFiles.write(dir, puzzle, solved, solvedNow = true, solvedDate = "2026-12-28")
        assertEquals("2026-12-28", ProgressFiles.read(dir, puzzle)?.solvedDate)
        assertEquals("2026-12-28", ProgressFiles.glance(dir, puzzle).solvedDate)
        assertEquals("2026-12-28", ProgressFiles.readIndex(dir, 2_000L)[puzzle.id]?.solvedDate)

        // Re-saving on a later date or restarting keeps the original solvedDate.
        ProgressFiles.write(dir, puzzle, solved, solvedNow = true, solvedDate = "2026-12-29")
        assertEquals("2026-12-28", ProgressFiles.read(dir, puzzle)?.solvedDate)

        ProgressFiles.restart(dir, puzzle, PlayState.start(puzzle, nowEpochMillis = 3_000L))
        assertEquals("2026-12-28", ProgressFiles.read(dir, puzzle)?.solvedDate)

        // Legacy solve (solvedDate = null) stays null if re-saved later.
        val legacyDir = Files.createTempDirectory("sudoku-legacy-date").toFile()
        ProgressFiles.write(legacyDir, puzzle, solved, solvedNow = true, solvedDate = null)
        assertNull(ProgressFiles.read(legacyDir, puzzle)?.solvedDate)
        ProgressFiles.write(legacyDir, puzzle, solved, solvedNow = true, solvedDate = "2026-12-29")
        assertNull(ProgressFiles.read(legacyDir, puzzle)?.solvedDate)
    }
}

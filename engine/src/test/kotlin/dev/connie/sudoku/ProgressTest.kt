package dev.connie.sudoku

import dev.connie.sudoku.engine.load
import dev.connie.sudoku.model.Fog
import dev.connie.sudoku.progress.ProgressFiles
import dev.connie.sudoku.progress.formatElapsed
import dev.connie.sudoku.progress.ProgressStatus
import dev.connie.sudoku.progress.contentHash
import dev.connie.sudoku.progress.frozenForStorage
import dev.connie.sudoku.progress.isSolved
import dev.connie.sudoku.progress.resumeClock
import dev.connie.sudoku.progress.storedSession
import dev.connie.sudoku.samples.SamplePuzzles
import dev.connie.sudoku.state.PlayState
import org.junit.jupiter.api.Test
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
}

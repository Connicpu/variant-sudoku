package dev.connie.sudoku

import dev.connie.sudoku.engine.load
import dev.connie.sudoku.progress.ProgressFiles
import dev.connie.sudoku.progress.ProgressGlance
import dev.connie.sudoku.progress.ProgressStatus
import dev.connie.sudoku.progress.contentHash
import dev.connie.sudoku.progress.noteForBody
import dev.connie.sudoku.progress.progressNote
import dev.connie.sudoku.progress.shownProgress
import dev.connie.sudoku.progress.withProgress
import dev.connie.sudoku.samples.SamplePuzzles
import dev.connie.sudoku.state.PlayState
import org.junit.jupiter.api.Test
import java.nio.file.Files
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ProgressIndexTest {
    @Test
    fun aSavedSessionIsIndexedWithoutThePuzzleFile() {
        val puzzle = SamplePuzzles.byId("classic-4")
        val other = SamplePuzzles.byId("classic-9")
        val dir = Files.createTempDirectory("progress-index").toFile()
        val played = PlayState.start(puzzle, nowEpochMillis = 1_000)
            .enterDigit(puzzle.load(), 2, 3)
            .freezeForTest(4_000)
        ProgressFiles.write(dir, puzzle, played, solvedNow = false)
        val index = ProgressFiles.readIndex(dir, nowEpochMillis = 4_000)
        val note = index.getValue(puzzle.id)
        assertEquals(ProgressStatus.InProgress, note.status)
        assertEquals(puzzle.contentHash(), note.contentHash)
        assertEquals(3_000, note.elapsedMillis)
        assertNull(index[other.id])
    }

    @Test
    fun updatingOnePuzzleLeavesTheRestOfTheIndex() {
        val puzzle = SamplePuzzles.byId("classic-4")
        val other = SamplePuzzles.byId("thermo-4")
        val kept = progressNote(
            other,
            PlayState.start(other).enterDigit(other.load(), 2, 1),
            solvedNow = false,
            alreadyCompleted = false,
            nowEpochMillis = 0,
        )!!
        val index = mapOf(other.id to kept)
        val played = progressNote(
            puzzle,
            PlayState.start(puzzle).enterDigit(puzzle.load(), 2, 3),
            solvedNow = false,
            alreadyCompleted = false,
            nowEpochMillis = 1_000,
        )
        val updated = index.withProgress(puzzle.id, played)
        assertEquals(kept, updated[other.id])
        assertEquals(ProgressStatus.InProgress, updated[puzzle.id]?.status)
        val cleared = updated.withProgress(puzzle.id, null)
        assertEquals(kept, cleared[other.id])
        assertNull(cleared[puzzle.id])
    }

    @Test
    fun anEmptyBoardDropsOutAndACompletedPuzzleStaysCompleted() {
        val puzzle = SamplePuzzles.byId("classic-4")
        val fresh = PlayState.start(puzzle)
        assertNull(progressNote(puzzle, fresh, solvedNow = false, alreadyCompleted = false, nowEpochMillis = 0))
        val kept = progressNote(puzzle, fresh, solvedNow = false, alreadyCompleted = true, nowEpochMillis = 0)
        assertEquals(ProgressStatus.Completed, kept?.status)
        assertEquals(puzzle.contentHash(), kept?.contentHash)
    }

    @Test
    fun aNoteForADifferentBodyIsNotShownAndADownloadDropsIt() {
        val puzzle = SamplePuzzles.byId("classic-4")
        val played = progressNote(
            puzzle,
            PlayState.start(puzzle).enterDigit(puzzle.load(), 2, 3),
            solvedNow = false,
            alreadyCompleted = false,
            nowEpochMillis = 0,
        )!!
        assertEquals(played.glance, shownProgress(played, played.contentHash))
        assertEquals(played.glance, shownProgress(played, null))
        assertEquals(ProgressGlance(ProgressStatus.NotStarted), shownProgress(played, "other-body"))
        val replaced = puzzle.copy(givens = puzzle.givens + ("r1c3" to 3))
        assertNull(noteForBody(played, replaced.contentHash()))
        assertEquals(played, noteForBody(played, puzzle.contentHash()))
    }

    private fun PlayState.freezeForTest(now: Long) = copy(
        elapsedMillis = displayedElapsed(now),
        timerAnchorEpochMillis = null,
    )
}

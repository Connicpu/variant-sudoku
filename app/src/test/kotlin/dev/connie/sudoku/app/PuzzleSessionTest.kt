package dev.connie.sudoku.app

import dev.connie.sudoku.engine.load
import dev.connie.sudoku.progress.ProgressFiles
import dev.connie.sudoku.samples.SamplePuzzles
import dev.connie.sudoku.state.PlayState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

class PuzzleSessionTest {
    @Test
    fun anEditIsSavedBeforeTheScreenRedraws() {
        val puzzle = SamplePuzzles.byId("classic-4")
        val loaded = puzzle.load()
        val session = PuzzleSession(PlayState.start(puzzle), loaded = true)
        var play by session.playValue
        val edited = play.enterDigit(loaded, 2, 3)
        play = edited
        val dir = Files.createTempDirectory("dispose-save").toFile()
        session.save(FileProgressStore(dir), puzzle, at = 5_000, resumeLater = false)
        val saved = ProgressFiles.read(dir, puzzle)
        assertEquals(3, saved?.state?.values?.get(2))
    }

    @Test
    fun aStopSaveKeepsTheDigitAndTheStrikeTogether() {
        val puzzle = SamplePuzzles.byId("classic-4")
        val loaded = puzzle.load()
        val session = PuzzleSession(PlayState.start(puzzle), loaded = true)
        var play by session.playValue
        var strikes by session.strikesValue
        play = play.enterDigit(loaded, 2, 3)
        strikes = mapOf("r1c1,r1c2" to setOf("1+2"))
        val dir = Files.createTempDirectory("stop-save").toFile()
        session.save(FileProgressStore(dir), puzzle, at = 5_000, resumeLater = true)
        val saved = ProgressFiles.read(dir, puzzle)
        assertEquals(3, saved?.state?.values?.get(2))
        assertEquals(listOf("1+2"), saved?.cageStrikes?.get("r1c1,r1c2"))
        assertTrue(saved?.state?.timerRunning == true)
    }
}

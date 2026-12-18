package dev.connie.sudoku

import dev.connie.sudoku.engine.load
import dev.connie.sudoku.io.PuzzleJson
import dev.connie.sudoku.model.Fog
import dev.connie.sudoku.model.FogTrigger
import dev.connie.sudoku.progress.ProgressFiles
import dev.connie.sudoku.progress.ProgressGlance
import dev.connie.sudoku.progress.ProgressStatus
import dev.connie.sudoku.progress.SavedProgress
import dev.connie.sudoku.progress.contentHash
import dev.connie.sudoku.progress.noteForBody
import dev.connie.sudoku.progress.progressNote
import dev.connie.sudoku.progress.repairCachedBodyHashes
import dev.connie.sudoku.progress.shownProgress
import dev.connie.sudoku.progress.withProgress
import dev.connie.sudoku.samples.SamplePuzzles
import dev.connie.sudoku.state.PlayState
import org.junit.jupiter.api.Test
import java.io.File
import java.nio.file.Files
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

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

    @Test
    fun aStaleCachedHashHidesASolvedPuzzleWhoseGridIsStillSaved() {
        val puzzle = fogThermo()
        val solved = PlayState.start(puzzle).copy(values = puzzle.solution!!)
        val dir = Files.createTempDirectory("stale-hash").toFile()
        ProgressFiles.write(dir, puzzle, solved, solvedNow = true)
        val legacy = "legacy-hash-before-requires-reveal"
        plantSession(dir, puzzle, legacy, solved, completed = true).setLastModified(1_000)
        File(dir, sessionName(puzzle, puzzle.contentHash())).setLastModified(2_000)

        val notes = ProgressFiles.readIndex(dir, nowEpochMillis = 0)
        val note = notes.getValue(puzzle.id)
        assertEquals(ProgressStatus.Completed, note.status)
        assertEquals(puzzle.contentHash(), note.contentHash)
        assertEquals(ProgressGlance(ProgressStatus.NotStarted), shownProgress(note, legacy))

        var reads = 0
        val repair = repairCachedBodyHashes(
            notes,
            mapOf(puzzle.id to legacy),
            migrate = false,
        ) { id ->
            reads++
            if (id == puzzle.id) puzzle.contentHash() else null
        }
        assertEquals(1, reads)
        assertEquals(puzzle.contentHash(), repair.hashes[puzzle.id])
        assertEquals(ProgressStatus.Completed, repair.notes.getValue(puzzle.id).status)
        assertEquals(
            ProgressGlance(ProgressStatus.Completed, note.elapsedMillis),
            shownProgress(repair.notes[puzzle.id], repair.hashes[puzzle.id]),
        )
        assertTrue(repair.retarget.isEmpty())
        assertEquals(solved.values, ProgressFiles.read(dir, puzzle)?.state?.values)
        assertTrue(ProgressFiles.read(dir, puzzle)?.completed == true)
    }

    @Test
    fun aMatchingCacheIsNotRereadUntilAMigrationAsks() {
        val puzzle = fogThermo()
        val note = progressNote(
            puzzle,
            PlayState.start(puzzle).copy(values = puzzle.solution!!),
            solvedNow = true,
            alreadyCompleted = false,
            nowEpochMillis = 0,
        )!!
        val notes = mapOf(puzzle.id to note)
        var reads = 0
        val cached = mapOf(puzzle.id to puzzle.contentHash())
        repairCachedBodyHashes(notes, cached, migrate = false) {
            reads++
            puzzle.contentHash()
        }
        assertEquals(0, reads)

        val moved = repairCachedBodyHashes(notes, cached, migrate = true) {
            reads++
            "hash-of-the-same-file-under-the-new-canonical-form"
        }
        assertEquals(1, reads)
        assertEquals(mapOf(puzzle.id to note.contentHash), moved.retarget)
        assertEquals(note, moved.notes[puzzle.id])
        assertEquals(cached, moved.hashes)
    }

    @Test
    fun aRepublishedBodyDropsTheOldSessionAndDoesNotRetargetIt() {
        val puzzle = fogThermo()
        val note = progressNote(
            puzzle,
            PlayState.start(puzzle).enterDigit(puzzle.load(), 2, 3),
            solvedNow = false,
            alreadyCompleted = false,
            nowEpochMillis = 0,
        )!!
        val republished = puzzle.copy(givens = puzzle.givens + ("r1c3" to 3))
        val repair = repairCachedBodyHashes(
            mapOf(puzzle.id to note, "other" to note.copy(puzzleId = "other")),
            mapOf(puzzle.id to republished.contentHash()),
            migrate = true,
        ) { id -> if (id == puzzle.id) republished.contentHash() else null }
        assertNull(repair.notes[puzzle.id])
        assertEquals(note.copy(puzzleId = "other"), repair.notes["other"])
        assertTrue(repair.retarget.isEmpty())
        assertEquals(republished.contentHash(), repair.hashes[puzzle.id])
    }

    @Test
    fun retargetKeepsASolvedGridThatWasSavedUnderAnOlderHash() {
        val puzzle = fogThermo()
        val solved = PlayState.start(puzzle).copy(values = puzzle.solution!!)
        val dir = Files.createTempDirectory("retarget").toFile()
        val legacy = "legacy-hash-before-requires-reveal"
        plantSession(dir, puzzle, legacy, solved, completed = true)
        assertNull(ProgressFiles.read(dir, puzzle))

        val note = ProgressFiles.retarget(dir, puzzle, legacy, nowEpochMillis = 0)
        assertEquals(ProgressStatus.Completed, note?.status)
        assertEquals(puzzle.contentHash(), note?.contentHash)
        val loaded = ProgressFiles.read(dir, puzzle)
        assertEquals(solved.values, loaded?.state?.values)
        assertTrue(loaded?.completed == true)
        assertFalse(File(dir, sessionName(puzzle, legacy)).exists())
        assertEquals(ProgressStatus.Completed, ProgressFiles.readIndex(dir, 0)[puzzle.id]?.status)

        plantSession(dir, puzzle, legacy, solved, completed = false)
        assertNull(ProgressFiles.retarget(dir, puzzle, legacy, 0))
        assertEquals(solved.values, ProgressFiles.read(dir, puzzle)?.state?.values)
        ProgressFiles.discardStaleSessions(dir, puzzle)
        assertFalse(File(dir, sessionName(puzzle, legacy)).exists())
        assertEquals(solved.values, ProgressFiles.read(dir, puzzle)?.state?.values)
    }

    private fun fogThermo() = SamplePuzzles.byId("classic-4").copy(
        id = "dsn-fog-thermo",
        fog = Fog(
            lights = listOf("r1c1"),
            triggers = listOf(FogTrigger(listOf("r1c1"), listOf("r1c2"), requiresReveal = true)),
        ),
    )

    private fun sessionName(puzzle: dev.connie.sudoku.model.Puzzle, hash: String): String {
        val safeId = puzzle.id.replace(Regex("[^A-Za-z0-9._-]"), "_")
        return "${safeId}__$hash.json"
    }

    private fun plantSession(
        dir: File,
        puzzle: dev.connie.sudoku.model.Puzzle,
        hash: String,
        state: PlayState,
        completed: Boolean,
    ): File {
        val saved = SavedProgress(
            puzzleId = puzzle.id,
            contentHash = hash,
            completed = completed,
            inProgress = false,
            state = state.copy(puzzleId = puzzle.id),
        )
        val file = File(dir, sessionName(puzzle, hash))
        file.writeText(PuzzleJson.json.encodeToString(SavedProgress.serializer(), saved) + "\n")
        return file
    }

    private fun PlayState.freezeForTest(now: Long) = copy(
        elapsedMillis = displayedElapsed(now),
        timerAnchorEpochMillis = null,
    )
}

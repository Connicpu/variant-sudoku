package dev.connie.sudoku.app

import dev.connie.sudoku.engine.load
import dev.connie.sudoku.model.EMPTY
import dev.connie.sudoku.model.Puzzle
import dev.connie.sudoku.progress.ProgressFiles
import dev.connie.sudoku.progress.ProgressStatus
import dev.connie.sudoku.progress.frozenForStorage
import dev.connie.sudoku.samples.SamplePuzzles
import dev.connie.sudoku.state.PlayState
import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProgressBackupTest {
    private fun tempDir(): File = Files.createTempDirectory("progress-backup-test").toFile()

    private fun solvedState(puzzle: Puzzle): PlayState {
        val started = PlayState.start(puzzle, nowEpochMillis = 1_000L)
        val solvedValues = puzzle.solution?.toList() ?: started.values
        return started.copy(values = solvedValues).frozenForStorage(5_000L)
    }

    private fun inProgressState(puzzle: Puzzle): PlayState {
        val loaded = puzzle.load()
        val started = PlayState.start(puzzle, nowEpochMillis = 2_000L)
        val emptyCell = started.values.indexOfFirst { it == EMPTY }
        return started.enterDigit(loaded, emptyCell, 1).frozenForStorage(4_000L)
    }

    @Test
    fun roundTripExportAndImportIntoEmptyStore() {
        val srcDir = tempDir()
        val dstDir = tempDir()
        val srcStore = FileProgressStore(srcDir)
        val dstStore = FileProgressStore(dstDir)
        val p1 = SamplePuzzles.all[0]
        val p2 = SamplePuzzles.all[1]

        srcStore.write(p1, solvedState(p1), solvedNow = true)
        srcStore.write(p2, inProgressState(p2), solvedNow = false)

        val exported = ProgressBackup.export(
            store = srcStore,
            theme = AppTheme.NEWSPAPER,
            exportedAt = "2026-12-28T15:00:00Z",
        )
        assertEquals(2, exported.fileCount)
        assertTrue(exported.json.contains("\"version\": 1"))
        assertTrue(exported.json.contains("\"theme\": \"newspaper\""))
        assertFalse(exported.json.contains("owner_trace_key"))
        assertFalse(exported.json.contains("SOLVE_LOG_TOKEN"))

        val result = ProgressBackup.import(exported.json, dstStore)
        assertTrue(result is ProgressImportResult.Success)
        val summary = (result as ProgressImportResult.Success).summary
        assertEquals(2, summary.importedCount)
        assertEquals(1, summary.solvedCount)
        assertEquals(1, summary.inProgressCount)
        assertEquals(0, summary.skippedCount)
        assertEquals(AppTheme.NEWSPAPER, summary.restoredTheme)

        val index = dstStore.readIndex(10_000L)
        assertEquals(ProgressStatus.Completed, index[p1.id]?.status)
        assertEquals(ProgressStatus.InProgress, index[p2.id]?.status)
        assertNotNull(dstStore.read(p1))
        assertNotNull(dstStore.read(p2))
    }

    @Test
    fun mergePreservesExistingSolvedOverImportedInProgress() {
        val srcDir = tempDir()
        val dstDir = tempDir()
        val srcStore = FileProgressStore(srcDir)
        val dstStore = FileProgressStore(dstDir)
        val p1 = SamplePuzzles.all[0]
        val p2 = SamplePuzzles.all[1]

        dstStore.write(p1, solvedState(p1), solvedNow = true)
        dstStore.write(p2, inProgressState(p2), solvedNow = false)

        srcStore.write(p1, inProgressState(p1), solvedNow = false)
        srcStore.write(p2, solvedState(p2), solvedNow = true)

        val exported = ProgressBackup.export(srcStore, theme = null, exportedAt = "2026-12-28T15:00:00Z")
        val result = ProgressBackup.import(exported.json, dstStore)
        assertTrue(result is ProgressImportResult.Success)
        val summary = (result as ProgressImportResult.Success).summary
        assertEquals(1, summary.importedCount)
        assertEquals(1, summary.solvedCount)
        assertEquals(0, summary.inProgressCount)
        assertEquals(1, summary.skippedCount)
        assertNull(summary.restoredTheme)

        val index = dstStore.readIndex(10_000L)
        assertEquals(ProgressStatus.Completed, index[p1.id]?.status)
        assertEquals(ProgressStatus.Completed, index[p2.id]?.status)
        assertTrue(dstStore.read(p1)!!.completed)
        assertTrue(dstStore.read(p2)!!.completed)
    }

    @Test
    fun rejectsPathTraversalAndInvalidFilenames() {
        val dstDir = tempDir()
        val dstStore = FileProgressStore(dstDir)
        val p1 = SamplePuzzles.all[0]
        val srcDir = tempDir()
        val srcStore = FileProgressStore(srcDir)
        srcStore.write(p1, solvedState(p1), solvedNow = true)
        val validRaw = srcStore.snapshotFiles().values.first()

        val badNames = listOf(
            "../escape.json",
            "sub/file.json",
            "sub\\file.json",
            "..",
            ".",
            "",
            "   ",
            " leading.json",
            "foo..bar.json",
        )
        for (bad in badNames) {
            assertFalse("Expected invalid filename: $bad", ProgressBackup.isValidFilename(bad))
            val escapedBad = bad.replace("\\", "\\\\")
            val escapedRaw = validRaw
                .replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\n", "\\n")
            val payload = """{"version":1,"files":{"$escapedBad":"$escapedRaw"}}"""
            val result = ProgressBackup.import(payload, dstStore)
            assertTrue("Expected failure for $bad", result is ProgressImportResult.Failure)
            assertEquals(0, dstDir.listFiles().orEmpty().size)
        }
    }

    @Test
    fun rejectsInvalidJsonAndCorruptedEntriesAtomically() {
        val dstDir = tempDir()
        val dstStore = FileProgressStore(dstDir)

        assertTrue(ProgressBackup.import("not json", dstStore) is ProgressImportResult.Failure)
        assertTrue(ProgressBackup.import("""{"version":99,"files":{}}""", dstStore) is ProgressImportResult.Failure)

        val srcDir = tempDir()
        val srcStore = FileProgressStore(srcDir)
        val p1 = SamplePuzzles.all[0]
        srcStore.write(p1, solvedState(p1), solvedNow = true)
        val (goodName, goodRaw) = srcStore.snapshotFiles().entries.first()
        val escapedGood = goodRaw
            .replace("\\", "\\\\")
            .replace("\"", "\\\"")
            .replace("\n", "\\n")
        val mixed = """{"version":1,"files":{"$goodName":"$escapedGood","broken.json":"{not valid saved progress"}}"""
        assertTrue(ProgressBackup.import(mixed, dstStore) is ProgressImportResult.Failure)
        assertEquals(0, dstDir.listFiles().orEmpty().size)
    }

    @Test
    fun progressFilesWriteRawRejectsEscape() {
        val dir = tempDir()
        var threw = false
        try {
            ProgressFiles.writeRawFile(dir, "../escape.json", "{}")
        } catch (_: IllegalArgumentException) {
            threw = true
        }
        assertTrue(threw)
    }
}

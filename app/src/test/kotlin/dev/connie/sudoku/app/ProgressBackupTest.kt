package dev.connie.sudoku.app

import dev.connie.sudoku.engine.load
import dev.connie.sudoku.model.EMPTY
import dev.connie.sudoku.model.Puzzle
import dev.connie.sudoku.progress.ProgressFiles
import dev.connie.sudoku.io.PuzzleJson
import dev.connie.sudoku.progress.ProgressStatus
import dev.connie.sudoku.progress.SavedProgress
import dev.connie.sudoku.progress.contentHash
import dev.connie.sudoku.progress.listNote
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
        assertTrue(exported.json.contains("\"version\":2"))
        assertTrue(exported.json.contains("\"theme\":\"newspaper\""))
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

    /** A state with [moves] undo steps, optionally solved, plus one redo step. */
    private fun historyState(puzzle: Puzzle, moves: Int, solved: Boolean): PlayState {
        val loaded = puzzle.load()
        var state = PlayState.start(puzzle, nowEpochMillis = 1_000L)
        val open = state.values.indices.filter { state.values[it] == EMPTY }
        for (i in 0 until moves) {
            val cell = open[i % open.size]
            state = state.enterDigit(loaded, cell, (i % 9) + 1)
        }
        state = state.enterDigit(loaded, open[0], 2).undo()
        if (solved) {
            state = state.copy(values = puzzle.solution!!.toList())
        }
        return state.frozenForStorage(5_000L)
    }

    private fun legacyV1Backup(store: FileProgressStore, theme: String?): String {
        val files = store.snapshotFiles().entries.joinToString(",") { (name, raw) ->
            val escaped = raw.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n")
            "\"$name\":\"$escaped\""
        }
        val themePart = if (theme != null) "," + "\"theme\":\"" + theme + "\"" else ""
        return """{"version":1,"exportedAt":"2026-12-28T15:00:00Z","files":{$files}$themePart}"""
    }

    @Test
    fun completedPuzzlesAreSavedWithoutUndoHistory() {
        val dir = tempDir()
        val store = FileProgressStore(dir)
        val p1 = SamplePuzzles.all[0]
        val p2 = SamplePuzzles.all[1]
        val solved = historyState(p1, moves = 30, solved = true)
        assertTrue(solved.undo.isNotEmpty())
        assertTrue(solved.redo.isNotEmpty())
        store.write(p1, solved, solvedNow = true)
        val savedSolved = store.read(p1)!!
        assertTrue(savedSolved.completed)
        assertTrue(savedSolved.state.undo.isEmpty())
        assertTrue(savedSolved.state.redo.isEmpty())
        assertEquals(solved.values, savedSolved.state.values)

        // A later save of an already completed puzzle also stays without history.
        store.write(p1, solved, solvedNow = false)
        assertTrue(store.read(p1)!!.state.undo.isEmpty())

        // In-progress puzzles keep their undo history.
        val partial = historyState(p2, moves = 10, solved = false)
        store.write(p2, partial, solvedNow = false)
        assertEquals(partial.undo.size, store.read(p2)!!.state.undo.size)
        assertTrue(store.read(p2)!!.state.undo.isNotEmpty())
    }

    @Test
    fun v2ExportStripsHistoryAndStaysCompact() {
        val srcDir = tempDir()
        val srcStore = FileProgressStore(srcDir)
        val puzzles = SamplePuzzles.all.take(6)
        // Simulate 0.12.5 files on disk: completed sessions that still carry undo/redo.
        for ((i, puzzle) in puzzles.withIndex()) {
            val state = historyState(puzzle, moves = 60, solved = i % 2 == 0)
            val legacy = SavedProgress(
                puzzleId = puzzle.id,
                contentHash = puzzle.contentHash(),
                completed = i % 2 == 0,
                inProgress = i % 2 != 0,
                state = state.copy(puzzleId = puzzle.id),
            )
            val before = srcStore.snapshotFiles().keys
            srcStore.write(puzzle, state.copy(undo = emptyList(), redo = emptyList()), solvedNow = i % 2 == 0)
            val name = srcStore.snapshotFiles().keys.first { it !in before }
            ProgressFiles.writeRawFile(srcDir, name, PuzzleJson.json.encodeToString(SavedProgress.serializer(), legacy))
        }
        val legacyBytes = srcStore.snapshotFiles().values.sumOf { it.length }
        assertTrue(srcStore.snapshotFiles().values.all { it.contains("\"undo\"") })

        val exported = ProgressBackup.export(srcStore, theme = AppTheme.NEWSPAPER, exportedAt = "2026-12-28T15:00:00Z")
        assertEquals(puzzles.size, exported.fileCount)
        assertTrue(exported.json.contains("\"version\":2"))
        assertTrue(exported.json.contains("\"entries\""))
        assertFalse(exported.json.contains("\"undo\""))
        assertFalse(exported.json.contains("\"redo\""))
        assertFalse(exported.json.contains("\\n"))
        assertFalse(exported.json.contains("\n "))
        // Legacy escaped-string encoding of the same data is many times larger.
        val legacyBackup = legacyV1Backup(srcStore, "newspaper")
        assertTrue(
            "v2 ${exported.json.length} vs v1 ${legacyBackup.length} (disk $legacyBytes)",
            exported.json.length * 5 < legacyBackup.length,
        )
    }

    @Test
    fun v2RoundTripRestoresBoardsAndTheme() {
        val srcStore = FileProgressStore(tempDir())
        val dstStore = FileProgressStore(tempDir())
        val p1 = SamplePuzzles.all[0]
        val p2 = SamplePuzzles.all[1]
        val solved = historyState(p1, moves = 20, solved = true)
        val partial = historyState(p2, moves = 12, solved = false)
        srcStore.write(p1, solved, solvedNow = true)
        srcStore.write(p2, partial, solvedNow = false)

        val exported = ProgressBackup.export(srcStore, theme = AppTheme.NEWSPAPER, exportedAt = "2026-12-28T15:00:00Z")
        val result = ProgressBackup.import(exported.json, dstStore)
        assertTrue(result is ProgressImportResult.Success)
        val summary = (result as ProgressImportResult.Success).summary
        assertEquals(2, summary.importedCount)
        assertEquals(1, summary.solvedCount)
        assertEquals(1, summary.inProgressCount)
        assertEquals(AppTheme.NEWSPAPER, summary.restoredTheme)

        val restoredSolved = dstStore.read(p1)!!
        assertTrue(restoredSolved.completed)
        assertEquals(solved.values, restoredSolved.state.values)
        assertEquals(solved.elapsedMillis, restoredSolved.state.elapsedMillis)
        val restoredPartial = dstStore.read(p2)!!
        assertFalse(restoredPartial.completed)
        assertTrue(restoredPartial.inProgress)
        assertEquals(partial.values, restoredPartial.state.values)
        assertEquals(partial.cornerMarks, restoredPartial.state.cornerMarks)
        // Export drops history, so restored in-progress boards simply have nothing to undo.
        assertTrue(restoredPartial.state.undo.isEmpty())
    }

    @Test
    fun importsLegacyV1BackupAndStripsHistoryOfCompletedEntries() {
        val srcDir = tempDir()
        val srcStore = FileProgressStore(srcDir)
        val dstStore = FileProgressStore(tempDir())
        val p1 = SamplePuzzles.all[0]
        val p2 = SamplePuzzles.all[1]
        val solved = historyState(p1, moves = 40, solved = true)
        val partial = historyState(p2, moves = 15, solved = false)
        // Write 0.12.5-style files directly, with full undo/redo history.
        srcStore.write(p1, solved.copy(undo = emptyList(), redo = emptyList()), solvedNow = true)
        srcStore.write(p2, partial, solvedNow = false)
        val names = srcStore.snapshotFiles().keys.toList()
        for (name in names) {
            val current = PuzzleJson.json.decodeFromString(SavedProgress.serializer(), srcStore.snapshotFiles()[name]!!)
            val state = if (current.puzzleId == p1.id) solved else partial
            val legacy = current.copy(state = state.copy(puzzleId = current.puzzleId))
            ProgressFiles.writeRawFile(srcDir, name, PuzzleJson.json.encodeToString(SavedProgress.serializer(), legacy))
        }
        val backup = legacyV1Backup(srcStore, "newspaper")
        assertTrue(backup.contains("\"version\":1"))
        assertTrue(backup.contains("undo"))

        val result = ProgressBackup.import(backup, dstStore)
        assertTrue(result is ProgressImportResult.Success)
        val summary = (result as ProgressImportResult.Success).summary
        assertEquals(2, summary.importedCount)
        assertEquals(1, summary.solvedCount)
        assertEquals(1, summary.inProgressCount)
        assertEquals(AppTheme.NEWSPAPER, summary.restoredTheme)

        val restoredSolved = dstStore.read(p1)!!
        assertTrue(restoredSolved.completed)
        assertEquals(solved.values, restoredSolved.state.values)
        assertTrue(restoredSolved.state.undo.isEmpty())
        assertTrue(restoredSolved.state.redo.isEmpty())

        val restoredPartial = dstStore.read(p2)!!
        assertEquals(partial.values, restoredPartial.state.values)
        assertEquals(partial.undo.size, restoredPartial.state.undo.size)
        assertEquals(partial.redo.size, restoredPartial.state.redo.size)
        assertTrue(restoredPartial.state.undo.isNotEmpty())
    }

    @Test
    fun backupRoundTripPreservesSolvedDateAndHandlesLegacyEntries() {
        val srcDir = tempDir()
        val dstDir = tempDir()
        val srcStore = FileProgressStore(srcDir)
        val dstStore = FileProgressStore(dstDir)
        val p1 = SamplePuzzles.all[0]
        val p2 = SamplePuzzles.all[1]

        // p1 has a recorded solvedDate; p2 is a legacy solve with no solvedDate.
        srcStore.write(p1, solvedState(p1), solvedNow = true, solvedDate = "2026-12-28")
        srcStore.write(p2, solvedState(p2), solvedNow = true, solvedDate = null)

        val exported = ProgressBackup.export(srcStore, theme = null, exportedAt = "2026-12-28T20:00:00Z")
        assertTrue(exported.json.contains("\"solvedDate\":\"2026-12-28\""))

        val imported = ProgressBackup.import(exported.json, dstStore)
        assertTrue(imported is ProgressImportResult.Success)
        assertEquals("2026-12-28", dstStore.read(p1)?.solvedDate)
        assertEquals(null, dstStore.read(p2)?.solvedDate)

        // Legacy v1 backup without solvedDate restores cleanly with solvedDate = null.
        val legacySrcStore = FileProgressStore(tempDir())
        legacySrcStore.write(p1, solvedState(p1), solvedNow = true, solvedDate = null)
        legacySrcStore.write(p2, solvedState(p2), solvedNow = true, solvedDate = null)
        val legacyJson = legacyV1Backup(legacySrcStore, theme = null)
        assertFalse(legacyJson.contains("solvedDate"))
        val v1Store = FileProgressStore(tempDir())
        val v1Result = ProgressBackup.import(legacyJson, v1Store)
        assertTrue(v1Result is ProgressImportResult.Success)
        assertEquals(null, v1Store.read(p1)?.solvedDate)
        assertEquals(null, v1Store.read(p2)?.solvedDate)
    }

    @Test
    fun backupRestoreMigratesCompatibleSessionWhenCachedBodyHashChanged() {
        val srcStore = FileProgressStore(tempDir())
        val dstStore = FileProgressStore(tempDir())
        val original = SamplePuzzles.byId("classic-4").copy(
            id = "dsn-20261229-fog-thermo-3816e239",
            fog = dev.connie.sudoku.model.Fog(
                lights = listOf("r1c1"),
                triggers = listOf(dev.connie.sudoku.model.FogTrigger(listOf("r1c1"), listOf("r2c1"))),
            ),
        )
        val patched = original.copy(
            fog = dev.connie.sudoku.model.Fog(
                lights = listOf("r1c1"),
                triggers = listOf(dev.connie.sudoku.model.FogTrigger(listOf("r1c1"), listOf("r2c1", "r1c2"))),
            ),
        )

        srcStore.write(original, solvedState(original), solvedNow = true, solvedDate = "2026-12-29")
        val exported = ProgressBackup.export(srcStore, theme = null, exportedAt = "2026-12-29T08:00:00Z")

        val imported = ProgressBackup.import(exported.json, dstStore)
        assertTrue(imported is ProgressImportResult.Success)

        // Simulate destination device already having the patched puzzle cached.
        val files = object : TextFiles {
            private val map = HashMap<String, String>()
            override fun read(path: String): String? = map[path]
            override fun write(path: String, text: String) { map[path] = text }
            override fun list(directory: String): List<String> =
                map.keys.filter { it.startsWith("$directory/") }.map { it.removePrefix("$directory/") }
            override fun deleteRecursively(path: String) {
                map.keys.removeAll { it == path || it.startsWith("$path/") }
            }
        }
        val prefs = object : PrefStore {
            private val map = HashMap<String, Any>()
            override fun contains(key: String): Boolean = key in map
            override fun getBoolean(key: String, default: Boolean): Boolean = map[key] as? Boolean ?: default
            override fun putBoolean(key: String, value: Boolean) { map[key] = value }
            override fun getString(key: String): String? = map[key] as? String
            override fun putString(key: String, value: String) { map[key] = value }
            override fun remove(key: String) { map.remove(key) }
        }
        files.write(
            "puzzles/${patched.id}.json",
            PuzzleJson.json.encodeToString(Puzzle.serializer(), patched),
        )
        files.write(
            "mirror.json",
            """{"hashes":{"${patched.id}":"${patched.contentHash()}"},"hashVersion":1}""",
        )
        val library = PuzzleLibrary(files, prefs, object : HttpGet { override fun get(url: String): String = error("offline") })
        library.loadCachedIds()

        val notes = library.reconcileProgress(
            dstStore.readIndex(10_000L),
            dstStore::retarget,
            dstStore::discardStaleSessions,
            migrate = { puzzle, fromHash -> dstStore.migrate(puzzle, fromHash)?.listNote(10_000L) },
        )
        val note = notes[patched.id]
        assertNotNull(note)
        assertEquals(ProgressStatus.Completed, note!!.status)
        assertEquals(patched.contentHash(), note.contentHash)
        assertEquals("2026-12-29", note.solvedDate)
        val restored = dstStore.read(patched)
        assertNotNull(restored)
        assertTrue(restored!!.completed)
        assertEquals("2026-12-29", restored.solvedDate)
        val r1c2 = patched.load().grid.indexOf("r1c2")
        assertTrue(restored.state.revealed[r1c2])
    }
}

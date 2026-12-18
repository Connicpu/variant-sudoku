package dev.connie.sudoku.app

import dev.connie.sudoku.io.PuzzleJson
import dev.connie.sudoku.model.Fog
import dev.connie.sudoku.model.FogTrigger
import dev.connie.sudoku.model.Puzzle
import dev.connie.sudoku.progress.CONTENT_HASH_VERSION
import dev.connie.sudoku.progress.ProgressFiles
import dev.connie.sudoku.progress.ProgressStatus
import dev.connie.sudoku.progress.SavedProgress
import dev.connie.sudoku.progress.contentHash
import dev.connie.sudoku.progress.shownProgress
import dev.connie.sudoku.samples.SamplePuzzles
import dev.connie.sudoku.state.PlayState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/**
 * The list badge comes from a cached body hash. The grid comes from the progress
 * file. After contentHash() gained fog's requiresReveal flag, a puzzle downloaded
 * earlier keeps the old hash in the catalog mirror while a solve saved by the new
 * build uses the new hash. The list then says not started until the cache is repaired.
 */
class SolvedProgressCatalogTest {
    @Test
    fun aSolvedFogPuzzleComesBackAsNotStartedUntilTheCachedHashIsRepaired() {
        val puzzle = fogThermo()
        val solved = PlayState.start(puzzle).copy(values = puzzle.solution!!)
        val progress = Files.createTempDirectory("catalog-progress").toFile()
        ProgressFiles.write(progress, puzzle, solved, solvedNow = true)
        val legacy = "legacy-hash-before-requires-reveal"
        val stale = plantSession(progress, puzzle, legacy, solved, completed = true)
        stale.setLastModified(1_000)
        val current = File(progress, sessionName(puzzle, puzzle.contentHash()))
        current.setLastModified(2_000)

        val files = MemoryFiles()
        files.write("puzzles/${puzzle.id}.json", PuzzleJson.encode(puzzle) + "\n")
        files.write("mirror.json", mirror(mapOf(puzzle.id to legacy), version = 0))
        val library = library(files)

        library.loadCachedIds()
        val indexed = ProgressFiles.readIndex(progress, 0)
        assertEquals(puzzle.contentHash(), indexed.getValue(puzzle.id).contentHash)
        assertEquals(ProgressStatus.NotStarted, shownProgress(indexed[puzzle.id], library.bodyHash(puzzle.id)).status)

        val readsBefore = files.puzzleReads
        val kept = library.reconcileProgress(
            indexed,
            retarget = { body, from -> ProgressFiles.retarget(progress, body, from, 0) },
            discardStale = { body -> ProgressFiles.discardStaleSessions(progress, body) },
        )
        assertTrue(files.puzzleReads > readsBefore)
        assertEquals(ProgressStatus.Completed, kept.getValue(puzzle.id).status)
        assertEquals(puzzle.contentHash(), kept.getValue(puzzle.id).contentHash)
        assertEquals(puzzle.contentHash(), library.bodyHash(puzzle.id))
        assertEquals(ProgressStatus.Completed, shownProgress(kept[puzzle.id], library.bodyHash(puzzle.id)).status)
        assertEquals(solved.values, ProgressFiles.read(progress, puzzle)?.state?.values)
        assertTrue(ProgressFiles.read(progress, puzzle)?.completed == true)
        assertFalse(stale.exists())
        assertEquals(CONTENT_HASH_VERSION, readMirror(files).hashVersion)

        files.puzzleReads = 0
        val again = library.reconcileProgress(kept, retarget = { _, _ -> error("no second move") })
        assertEquals(0, files.puzzleReads)
        assertEquals(ProgressStatus.Completed, again.getValue(puzzle.id).status)
        assertEquals(solved.values, ProgressFiles.read(progress, puzzle)?.state?.values)
    }

    @Test
    fun aSolveSavedBeforeTheHashChangeIsReattachedAndStillOpensFilled() {
        val puzzle = fogThermo()
        val solved = PlayState.start(puzzle).copy(values = puzzle.solution!!)
        val progress = Files.createTempDirectory("legacy-progress").toFile()
        val legacy = "legacy-hash-before-requires-reveal"
        plantSession(progress, puzzle, legacy, solved, completed = true)
        assertNull(ProgressFiles.read(progress, puzzle))

        val files = MemoryFiles()
        files.write("puzzles/${puzzle.id}.json", PuzzleJson.encode(puzzle) + "\n")
        files.write("mirror.json", mirror(mapOf(puzzle.id to legacy), version = 0))
        val library = library(files)
        library.loadCachedIds()
        val indexed = ProgressFiles.readIndex(progress, 0)
        assertEquals(ProgressStatus.Completed, shownProgress(indexed[puzzle.id], library.bodyHash(puzzle.id)).status)

        val kept = library.reconcileProgress(
            indexed,
            retarget = { body, from -> ProgressFiles.retarget(progress, body, from, 0) },
            discardStale = { body -> ProgressFiles.discardStaleSessions(progress, body) },
        )
        assertEquals(puzzle.contentHash(), kept.getValue(puzzle.id).contentHash)
        assertEquals(ProgressStatus.Completed, kept.getValue(puzzle.id).status)
        assertEquals(solved.values, ProgressFiles.read(progress, puzzle)?.state?.values)
        assertEquals(puzzle.contentHash(), library.bodyHash(puzzle.id))
        assertEquals(ProgressStatus.Completed, shownProgress(kept[puzzle.id], library.bodyHash(puzzle.id)).status)
    }

    @Test
    fun aBodyThatWasActuallyReplacedDoesNotInheritTheOldSession() {
        val puzzle = fogThermo()
        val replaced = puzzle.copy(givens = puzzle.givens + ("r1c3" to 3))
        val solved = PlayState.start(puzzle).copy(values = puzzle.solution!!)
        val progress = Files.createTempDirectory("replaced-body").toFile()
        val old = plantSession(progress, puzzle, puzzle.contentHash(), solved, completed = true)

        val files = MemoryFiles()
        files.write("puzzles/${puzzle.id}.json", PuzzleJson.encode(replaced) + "\n")
        files.write("mirror.json", mirror(mapOf(puzzle.id to replaced.contentHash()), version = 0))
        val library = library(files)
        library.loadCachedIds()
        var moved = false
        val kept = library.reconcileProgress(
            ProgressFiles.readIndex(progress, 0),
            retarget = { _, _ ->
                moved = true
                null
            },
        )
        assertFalse(moved)
        assertNull(kept[puzzle.id])
        assertTrue(old.exists())
        assertEquals(replaced.contentHash(), library.bodyHash(puzzle.id))
    }

    @Test
    fun openingACachedPuzzleRefreshesAStaleHashAndAnOldMirrorOmitsTheVersion() {
        val puzzle = fogThermo()
        val files = MemoryFiles()
        files.write("puzzles/${puzzle.id}.json", PuzzleJson.encode(puzzle) + "\n")
        files.write("mirror.json", """{"hashes":{"${puzzle.id}":"legacy"}}""" + "\n")
        val library = library(files)
        library.loadCachedIds()
        assertEquals("legacy", library.bodyHash(puzzle.id))
        assertEquals(0, readMirror(files).hashVersion)

        val opened = library.loadPuzzle(puzzle.id)
        assertEquals(puzzle.id, opened.puzzle.id)
        assertEquals(puzzle.contentHash(), library.bodyHash(puzzle.id))
        assertEquals(puzzle.contentHash(), readMirror(files).hashes[puzzle.id])
    }

    private fun library(files: MemoryFiles) = PuzzleLibrary(
        files = files,
        prefs = MemoryPrefs(),
        http = object : HttpGet {
            override fun get(url: String): String = error(url)
        },
    )

    private fun fogThermo(): Puzzle = SamplePuzzles.byId("classic-4").copy(
        id = "dsn-fog-thermo",
        fog = Fog(
            lights = listOf("r1c1"),
            triggers = listOf(FogTrigger(listOf("r1c1"), listOf("r1c2"), requiresReveal = true)),
        ),
    )

    private fun mirror(hashes: Map<String, String>, version: Int): String {
        val body = CatalogMirror(hashes = hashes, hashVersion = version)
        return PuzzleJson.json.encodeToString(CatalogMirror.serializer(), body) + "\n"
    }

    private fun readMirror(files: MemoryFiles): CatalogMirror =
        PuzzleJson.json.decodeFromString(CatalogMirror.serializer(), files.read("mirror.json")!!)

    private fun sessionName(puzzle: Puzzle, hash: String): String {
        val safeId = puzzle.id.replace(Regex("[^A-Za-z0-9._-]"), "_")
        return "${safeId}__$hash.json"
    }

    private fun plantSession(dir: File, puzzle: Puzzle, hash: String, state: PlayState, completed: Boolean): File {
        val saved = SavedProgress(
            puzzleId = puzzle.id,
            contentHash = hash,
            completed = completed,
            inProgress = false,
            state = state.copy(puzzleId = puzzle.id),
        )
        val file = File(dir, sessionName(puzzle, hash))
        file.parentFile?.mkdirs()
        file.writeText(PuzzleJson.json.encodeToString(SavedProgress.serializer(), saved) + "\n")
        return file
    }

    private class MemoryFiles : TextFiles {
        private val stored = HashMap<String, String>()
        var puzzleReads = 0

        override fun read(path: String): String? {
            if (path.startsWith("puzzles/")) puzzleReads++
            return stored[path]
        }

        override fun write(path: String, text: String) {
            stored[path] = text
        }

        override fun list(directory: String): List<String> {
            val prefix = directory.trimEnd('/') + "/"
            return stored.keys.mapNotNull { key ->
                if (!key.startsWith(prefix)) return@mapNotNull null
                val name = key.removePrefix(prefix)
                name.takeIf { it.isNotEmpty() && '/' !in it }
            }
        }

        override fun deleteRecursively(path: String) {
            val root = path.trimEnd('/')
            stored.keys.filter { it == root || it.startsWith("$root/") }.toList().forEach { stored.remove(it) }
        }
    }

    private class MemoryPrefs : PrefStore {
        private val values = HashMap<String, Boolean>()
        override fun contains(key: String) = key in values
        override fun getBoolean(key: String, default: Boolean) = values[key] ?: default
        override fun putBoolean(key: String, value: Boolean) { values[key] = value }
        override fun remove(key: String) { values.remove(key) }
    }
}

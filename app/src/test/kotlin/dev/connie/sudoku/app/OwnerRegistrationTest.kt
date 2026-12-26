package dev.connie.sudoku.app

import dev.connie.sudoku.samples.SamplePuzzles
import dev.connie.sudoku.state.PlayState
import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OwnerRegistrationTest {
    private class InMemoryPrefs : PrefStore {
        private val booleans = mutableMapOf<String, Boolean>()
        private val strings = mutableMapOf<String, String>()
        override fun contains(key: String): Boolean = key in booleans || key in strings
        override fun getBoolean(key: String, default: Boolean): Boolean = booleans[key] ?: default
        override fun putBoolean(key: String, value: Boolean) { booleans[key] = value }
        override fun getString(key: String): String? = strings[key]
        override fun putString(key: String, value: String) { strings[key] = value }
        override fun remove(key: String) { booleans.remove(key); strings.remove(key) }
    }

    private class EmptyFiles : TextFiles {
        override fun read(path: String): String? = null
        override fun write(path: String, text: String) {}
        override fun list(directory: String): List<String> = emptyList()
        override fun deleteRecursively(path: String) {}
    }

    private val sampleValidKey = "v1." + "a".repeat(32) + "." + "b".repeat(64)

    @Test
    fun rapidTapUnlockRequiresSevenTapsWithinWindowAndResets() {
        val unlock = RapidTapUnlock(requiredTaps = 7, windowMs = 3_000L)
        for (i in 0 until 6) {
            assertFalse(unlock.recordTap(10_000L + i * 200L))
        }
        assertTrue(unlock.recordTap(11_200L))

        // Immediately after unlock, counter is reset (requires 7 more taps)
        assertFalse(unlock.recordTap(11_300L))

        // Slow tap beyond window resets counter back to 1
        val slow = RapidTapUnlock(requiredTaps = 7, windowMs = 3_000L)
        for (i in 0 until 6) {
            assertFalse(slow.recordTap(1_000L + i * 200L))
        }
        // 7th tap arrives after 3s window expires -> resets instead of unlocking
        assertFalse(slow.recordTap(4_500L))
        // 6 more rapid taps from 4_500L now complete the new 7-tap window
        for (i in 1 until 6) {
            assertFalse(slow.recordTap(4_500L + i * 150L))
        }
        assertTrue(slow.recordTap(5_500L))
    }

    @Test
    fun parseOwnerRegistrationResponseValidatesV1Format() {
        assertEquals(sampleValidKey, parseOwnerRegistrationResponse("""{"ownerKey":"$sampleValidKey"}"""))
        assertEquals(sampleValidKey, parseOwnerRegistrationResponse("""{"ownerKey":"  $sampleValidKey  "}"""))
        assertNull(parseOwnerRegistrationResponse("""{"ownerKey":""}"""))
        assertNull(parseOwnerRegistrationResponse("""{"ownerKey":"v2.bad.key"}"""))
        assertNull(parseOwnerRegistrationResponse("""{"ok":true}"""))
        assertNull(parseOwnerRegistrationResponse("not json"))
    }

    @Test
    fun puzzleLibraryPersistsAndClearsOwnerTraceKey() {
        val prefs = InMemoryPrefs()
        val library = PuzzleLibrary(
            files = EmptyFiles(),
            prefs = prefs,
            http = object : HttpGet { override fun get(url: String): String = "" },
        )
        assertNull(library.ownerTraceKey())

        library.setOwnerTraceKey("  $sampleValidKey  ")
        assertEquals(sampleValidKey, library.ownerTraceKey())

        library.setOwnerTraceKey("   ")
        assertNull(library.ownerTraceKey())

        library.setOwnerTraceKey(sampleValidKey)
        assertEquals(sampleValidKey, library.ownerTraceKey())
        library.setOwnerTraceKey(null)
        assertNull(library.ownerTraceKey())
    }

    @Test
    fun solveLogUploadAttachesOwnerKeyOnlyWhenRegistered() {
        val root = Files.createTempDirectory("owner-key-upload-test").toFile()
        try {
            val captured = mutableListOf<String?>()
            var activeKey: String? = null
            val sink = AndroidSolveLogs(
                root = root,
                token = "test-bearer-token",
                url = "https://example.test/api/solve-logs",
                appVersion = "0.12.4",
                ownerKeyProvider = { activeKey },
                posterWithOwner = SolveLogPoster { _, _, _, ownerKey ->
                    captured += ownerKey
                    201
                },
            )
            val puzzle = SamplePuzzles.all.first()
            val play = PlayState.start(puzzle)

            // 1. Unregistered -> ownerKey omitted (null)
            sink.openPuzzle(puzzle, play, alreadySolved = false, nowEpochMillis = 1_000L)
            sink.markSolved(puzzle, nowEpochMillis = 2_000L)
            sink.flushBlocking()
            assertEquals(listOf<String?>(null), captured)

            // 2. Registered -> ownerKey attached
            activeKey = sampleValidKey
            val puzzle2 = SamplePuzzles.all[1]
            sink.openPuzzle(puzzle2, PlayState.start(puzzle2), alreadySolved = false, nowEpochMillis = 3_000L)
            sink.markSolved(puzzle2, nowEpochMillis = 4_000L)
            sink.flushBlocking()
            assertEquals(listOf<String?>(null, sampleValidKey), captured)
        } finally {
            root.deleteRecursively()
        }
    }
}

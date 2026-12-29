package dev.connie.sudoku.app

import dev.connie.sudoku.engine.load
import dev.connie.sudoku.io.PuzzleJson
import dev.connie.sudoku.model.Fog
import dev.connie.sudoku.model.FogTrigger
import dev.connie.sudoku.progress.ProgressFiles
import dev.connie.sudoku.progress.contentHash
import dev.connie.sudoku.samples.SamplePuzzles
import dev.connie.sudoku.state.PlayState
import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DailyStaleCacheRefreshTest {
    private class MemoryFiles : TextFiles {
        val store = LinkedHashMap<String, String>()
        override fun read(path: String): String? = store[path]
        override fun write(path: String, text: String) { store[path] = text }
        override fun deleteRecursively(path: String) { store.keys.removeAll { it == path || it.startsWith("$path/") } }
        override fun list(dir: String): List<String> =
            store.keys.filter { it.startsWith("$dir/") }.map { it.removePrefix("$dir/") }.filter { '/' !in it }
    }

    private class MemoryPrefs : PrefStore {
        private val values = HashMap<String, Boolean>()
        override fun contains(key: String) = key in values
        override fun getBoolean(key: String, default: Boolean) = values[key] ?: default
        override fun putBoolean(key: String, value: Boolean) { values[key] = value }
        override fun remove(key: String) { values.remove(key) }
    }

    /** Serves [responses]; a URL with a query string is looked up as-is first, then without it. */
    private class FakeHttp(val responses: MutableMap<String, String> = LinkedHashMap()) : HttpGet {
        val requested = mutableListOf<String>()
        var offline = false
        override fun get(url: String): String {
            requested += url
            if (offline) error("offline")
            return responses[url] ?: responses[url.substringBefore('?')] ?: error("404: $url")
        }
    }

    private val base = "https://sudoku.connieh.com"
    private val files = MemoryFiles()
    private val http = FakeHttp()
    private val library = PuzzleLibrary(files, MemoryPrefs(), http, base)
    private val store = library.dailyOfflineStore()
    private val client = library.dailyIndexClient()

    private val oldStamp = "2026-12-27T10:00:00Z"
    private val newStamp = "2026-12-29T15:13:31Z"
    private val day = "2026-12-29"
    private val kettle = "dsn-20261229-fog-thermo-3816e239"
    private val other = "dsn-20261229-thermo-c0b3e239"

    private val original = SamplePuzzles.byId("classic-4").copy(
        id = kettle,
        fog = Fog(
            lights = listOf("r1c1", "r2c2"),
            triggers = listOf(FogTrigger(listOf("r2c2"), listOf("r2c1"), requiresReveal = true)),
        ),
    )
    private val patched = original.copy(
        fog = Fog(
            lights = listOf("r1c1", "r2c2"),
            triggers = listOf(FogTrigger(listOf("r2c2"), listOf("r2c1", "r1c2"), requiresReveal = true)),
        ),
    )

    private fun dayJson(kettleStamp: String, dayStamp: String = kettleStamp) = """
        { "version": 1, "date": "$day", "updatedAt": "$dayStamp", "puzzles": [
          { "id": "$kettle", "title": "Secret Kettle", "tags": ["thermo", "fog", "designed"], "difficulty": 3, "updatedAt": "$kettleStamp", "source": "generated" },
          { "id": "$other", "title": "Other", "tags": ["thermo", "designed"], "difficulty": 2, "updatedAt": "$oldStamp", "source": "generated" }
        ] }
    """.trimIndent()

    private fun manifest(dayStamp: String) = DailyManifest(
        updatedAt = dayStamp,
        days = listOf(DailyManifestEntry(day, 2, dayStamp)),
    )

    /** Phone state before the patch: both bodies stored with the old stamp, old day index cached. */
    private fun seedOldCache() {
        http.responses["$base/puzzles/$kettle.json"] = PuzzleJson.encode(original)
        http.responses["$base/puzzles/$other.json"] = PuzzleJson.encode(SamplePuzzles.all.first().copy(id = other))
        library.downloadEntry(
            dev.connie.sudoku.catalog.CatalogEntry(id = kettle, title = "Secret Kettle", updatedAt = oldStamp),
        )
        files.store["puzzles/$kettle.json"] = PuzzleJson.encode(original)
        library.downloadEntry(
            dev.connie.sudoku.catalog.CatalogEntry(id = other, title = "Other", updatedAt = oldStamp),
        )
        files.store["daily/$day.json"] = dayJson(oldStamp)
        http.requested.clear()
    }

    private fun storedKettle() = PuzzleJson.decode(files.store["puzzles/$kettle.json"]!!)

    @Test
    fun staleDetectionComparesStoredStampWithIndexStamp() {
        assertTrue(bodyIsStale(oldStamp, newStamp))
        assertFalse(bodyIsStale(newStamp, newStamp))
        assertFalse(bodyIsStale(null, newStamp))
        assertFalse(bodyIsStale("", newStamp))
        assertFalse(bodyIsStale(oldStamp, ""))
    }

    @Test
    fun defaultWindowRedownloadsStoredBodyWhoseIndexStampChanged() {
        seedOldCache()
        http.responses["$base/daily/$day.json"] = dayJson(newStamp)
        http.responses["$base/puzzles/$kettle.json"] = PuzzleJson.encode(patched)
        http.responses["$base/puzzles/$other.json"] = files.store["puzzles/$other.json"]!!

        store.downloadDefaultWindow(manifest(newStamp), ReleaseDay.parse("", day)!!)

        assertEquals(patched.contentHash(), storedKettle().contentHash())
        assertEquals(newStamp, library.bodyStamps()[kettle])
        assertEquals(oldStamp, library.bodyStamps()[other])
        assertTrue(http.requested.contains("$base/puzzles/$kettle.json?v=20261229T151331Z"))
        assertFalse(http.requested.any { it.startsWith("$base/puzzles/$other.json") })
    }

    @Test
    fun staleDayIndexFromCdnIsRetriedWithCacheBustingQuery() {
        seedOldCache()
        // Plain URL still serves the pre-patch index; the versioned URL serves the patched one.
        http.responses["$base/daily/$day.json"] = dayJson(oldStamp)
        http.responses["$base/daily/$day.json?v=20261229T151331Z"] = dayJson(newStamp)
        http.responses["$base/puzzles/$kettle.json"] = PuzzleJson.encode(original)
        http.responses["$base/puzzles/$kettle.json?v=20261229T151331Z"] = PuzzleJson.encode(patched)

        store.downloadDefaultWindow(manifest(newStamp), ReleaseDay.parse("", day)!!)

        assertEquals(newStamp, client.cachedDay(day)!!.updatedAt)
        assertEquals(patched.contentHash(), storedKettle().contentHash())
    }

    @Test
    fun olderDownloadedMonthGetsStaleBodiesRefreshedWithoutFetchingMissingOnes() {
        seedOldCache()
        files.store["daily/$day.json"] = dayJson(newStamp)
        files.store.remove("puzzles/$other.json")
        http.responses["$base/puzzles/$kettle.json?v=20261229T151331Z"] = PuzzleJson.encode(patched)

        val refreshed = store.refreshStaleBodies(listOf(day))

        assertEquals(setOf(kettle), refreshed)
        assertEquals(patched.contentHash(), storedKettle().contentHash())
        assertFalse(files.store.containsKey("puzzles/$other.json"))
    }

    @Test
    fun openingStalePuzzleRefetchesItAndKeepsSavedProgressThroughMigration() {
        seedOldCache()
        files.store["daily/$day.json"] = dayJson(newStamp)
        // CDN plain URL still has the old body; only the versioned URL has the patch.
        http.responses["$base/puzzles/$kettle.json"] = PuzzleJson.encode(original)
        http.responses["$base/puzzles/$kettle.json?v=20261229T151331Z"] = PuzzleJson.encode(patched)

        val loadedOrig = original.load()
        val r2c1 = loadedOrig.grid.indexOf("r2c1")
        val r1c2 = loadedOrig.grid.indexOf("r1c2")
        val r1c3 = loadedOrig.grid.indexOf("r1c3")
        // r2c2 is a given, so its trigger already applies; r2c1 is the player's own entry.
        val partial = PlayState.start(original, nowEpochMillis = 2_000)
            .enterDigit(loadedOrig, r2c1, original.solution!![r2c1])
            .toggleCorner(loadedOrig, r1c3, 1)
            
        assertFalse(partial.revealed[r1c2])
        val progressDir: File = Files.createTempDirectory("stale-open").toFile()
        ProgressFiles.write(progressDir, original, partial, solvedNow = false)

        assertTrue(library.refreshStaleDailyPuzzle(kettle))
        val opened = library.loadPuzzle(kettle).puzzle
        assertEquals(patched.contentHash(), opened.contentHash())

        val migrated = ProgressFiles.migrate(progressDir, opened)
        assertNotNull(migrated)
        assertEquals(partial.values, migrated!!.state.values)
        assertTrue("r1c2 should light up once the patched trigger is loaded", migrated.state.revealed[r1c2])

        // Second open: body is current, no further request.
        http.requested.clear()
        assertFalse(library.refreshStaleDailyPuzzle(kettle))
        assertTrue(http.requested.isEmpty())
    }

    @Test
    fun openingStalePuzzleOfflineKeepsStoredCopy() {
        seedOldCache()
        files.store["daily/$day.json"] = dayJson(newStamp)
        http.offline = true
        assertFalse(library.refreshStaleDailyPuzzle(kettle))
        assertEquals(original.contentHash(), storedKettle().contentHash())
        assertEquals(oldStamp, library.bodyStamps()[kettle])
    }

    @Test
    fun openingReloadsOutdatedDayIndexBeforeCheckingTheBody() {
        seedOldCache()
        // Neither the cached day index nor the plain day URL knows about the patch yet.
        files.store["daily/manifest.json"] = PuzzleJson.json.encodeToString(DailyManifest.serializer(), manifest(newStamp))
        http.responses["$base/daily/$day.json"] = dayJson(oldStamp)
        http.responses["$base/daily/$day.json?v=20261229T151331Z"] = dayJson(newStamp)
        http.responses["$base/puzzles/$kettle.json?v=20261229T151331Z"] = PuzzleJson.encode(patched)

        assertTrue(library.refreshStaleDailyPuzzle(kettle))
        assertEquals(patched.contentHash(), storedKettle().contentHash())
        assertEquals(newStamp, client.cachedDay(day)!!.updatedAt)
    }
}

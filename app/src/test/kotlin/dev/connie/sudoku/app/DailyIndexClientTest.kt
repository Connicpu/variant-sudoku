package dev.connie.sudoku.app

import dev.connie.sudoku.progress.ProgressNote
import dev.connie.sudoku.progress.ProgressStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DailyIndexClientTest {
    private class MemoryFiles : TextFiles {
        val store = LinkedHashMap<String, String>()
        override fun read(path: String): String? = store[path]
        override fun write(path: String, text: String) { store[path] = text }
        override fun deleteRecursively(path: String) { store.keys.removeAll { it == path || it.startsWith("$path/") } }
        override fun list(dir: String): List<String> =
            store.keys.filter { it.startsWith("$dir/") }.map { it.removePrefix("$dir/") }
    }

    private class FakeHttp(val responses: MutableMap<String, String> = LinkedHashMap()) : HttpGet {
        val requested = mutableListOf<String>()
        var failAll: Boolean = false
        override fun get(url: String): String {
            requested += url
            if (failAll) error("offline")
            return responses[url] ?: error("404: $url")
        }
    }

    private val base = "https://sudoku.cczhome.net"

    private val sampleManifestJson = """
        {
            "version": 1,
            "updatedAt": "2026-12-26T10:52:00Z",
            "days": [
                { "date": "2026-12-26", "count": 3, "updatedAt": "2026-12-26T10:52:00Z" },
                { "date": "2026-12-25", "count": 3, "updatedAt": "2026-12-25T10:30:00Z" }
            ]
        }
    """.trimIndent()

    private fun dayJson(date: String, updatedAt: String, suffix: String = "v1") = """
        {
            "version": 1,
            "date": "$date",
            "updatedAt": "$updatedAt",
            "puzzles": [
                {
                    "id": "dsn-${date.replace("-", "")}-knight-long-thermo-1",
                    "title": "Starlit Stream $suffix",
                    "tags": ["knight-move", "thermo", "easy", "designed"],
                    "updatedAt": "$updatedAt",
                    "source": "generated"
                },
                {
                    "id": "dsn-${date.replace("-", "")}-knight-arrow-1",
                    "title": "Copper Arch $suffix",
                    "tags": ["knight-move", "arrow", "easy", "designed"],
                    "updatedAt": "$updatedAt",
                    "source": "generated"
                },
                {
                    "id": "dsn-${date.replace("-", "")}-thermo-1",
                    "title": "Amber Mill $suffix",
                    "tags": ["thermo", "easy", "designed"],
                    "updatedAt": "$updatedAt",
                    "source": "generated"
                }
            ]
        }
    """.trimIndent()

    @Test
    fun parsesManifestCachesPerDayAndInvalidatesWhenUpdatedAtChanges() {
        val files = MemoryFiles()
        val http = FakeHttp(
            mutableMapOf(
                "$base/daily/manifest.json" to sampleManifestJson,
                "$base/daily/2026-12-26.json" to dayJson("2026-12-26", "2026-12-26T10:52:00Z", "v1"),
            ),
        )
        val client = DailyIndexClient(files, http, base)

        val manifest = client.refreshManifest()
        assertEquals(2, manifest.days.size)
        assertEquals("2026-12-26", manifest.days[0].date)
        assertEquals(3, manifest.days[0].count)
        assertNotNull(client.cachedManifest())

        // First load fetches over HTTP and caches on disk
        val first = client.loadDay("2026-12-26", expectedUpdatedAt = "2026-12-26T10:52:00Z")
        assertEquals("Starlit Stream v1", first.puzzles[0].title)
        assertEquals(2, http.requested.size)

        // Second load with identical updatedAt hits disk cache (ZERO network requests!)
        val cachedHit = client.loadDay("2026-12-26", expectedUpdatedAt = "2026-12-26T10:52:00Z")
        assertEquals("Starlit Stream v1", cachedHit.puzzles[0].title)
        assertEquals(2, http.requested.size)

        // When manifest updatedAt changes, cache is invalidated and refetched
        http.responses["$base/daily/2026-12-26.json"] = dayJson("2026-12-26", "2026-12-26T12:00:00Z", "v2")
        val refreshed = client.loadDay("2026-12-26", expectedUpdatedAt = "2026-12-26T12:00:00Z")
        assertEquals("Starlit Stream v2", refreshed.puzzles[0].title)
        assertEquals(3, http.requested.size)
    }

    @Test
    fun offlineFallbackServesCachedDayAndSyncsDaysForProgress() {
        val files = MemoryFiles()
        val http = FakeHttp(
            mutableMapOf(
                "$base/daily/manifest.json" to sampleManifestJson,
                "$base/daily/2026-12-25.json" to dayJson("2026-12-25", "2026-12-25T10:30:00Z"),
            ),
        )
        val client = DailyIndexClient(files, http, base)
        val manifest = client.refreshManifest()

        // Progress references a puzzle from 2026-12-25 -> syncDaysForProgress fetches only 2026-12-25
        val synced = client.syncDaysForProgress(
            manifest,
            setOf("dsn-20261225-knight-long-thermo-1", "dsn-20261225-knight-arrow-1", "dsn-20261225-thermo-1"),
        )
        assertEquals(setOf("2026-12-25"), synced.keys)

        // Now go offline: even if manifest has a newer updatedAt, loadDay falls back to cached copy!
        http.failAll = true
        val offlineDay = client.loadDay("2026-12-25", expectedUpdatedAt = "2026-12-25T15:00:00Z")
        assertEquals(3, offlineDay.puzzles.size)

        // Manifest summary includes both days (Dec 26 unloaded with count=3, Dec 25 loaded with GOLD medal & 1-day active streak!)
        val notes = synced.getValue("2026-12-25").puzzles.associate { p ->
            p.id to ProgressNote(p.id, "h", ProgressStatus.Completed, 200_000L)
        }
        val summary = buildDailyCatalogSummaryFromManifest(
            manifest = manifest,
            loadedDays = synced,
            progressNotes = notes,
        )
        assertEquals(2, summary.days.size)
        assertFalse(summary.days[0].loaded) // Dec 26 not loaded yet
        assertEquals(3, summary.days[0].totalCount)
        assertTrue(summary.days[1].loaded) // Dec 25 loaded
        assertEquals(DailyMedal.GOLD, summary.days[1].medal)
        assertEquals(1, summary.streaks.currentStreak)
        assertEquals(1, summary.streaks.goldDays)
    }

    @Test
    fun toggleableSolveLogSinkSuppressesUploadsWhenOptedOut() {
        var opened = 0
        var solved = 0
        var flushed = 0
        var discarded = 0
        val delegate = object : SolveLogSink {
            override fun openPuzzle(
                puzzle: dev.connie.sudoku.model.Puzzle,
                play: dev.connie.sudoku.state.PlayState,
                alreadySolved: Boolean,
                nowEpochMillis: Long,
            ) { opened++ }
            override fun markSolved(puzzle: dev.connie.sudoku.model.Puzzle, nowEpochMillis: Long) { solved++ }
            override fun flush() { flushed++ }
            override fun discardPending() { discarded++ }
        }
        var share = false
        val sink = ToggleableSolveLogSink(delegate) { share }
        val sample = dev.connie.sudoku.samples.SamplePuzzles.all.first()
        val play = dev.connie.sudoku.state.PlayState.start(sample)

        // Opted out: no recording or flushing happens
        sink.openPuzzle(sample, play, alreadySolved = false, nowEpochMillis = 1000L)
        sink.markSolved(sample, nowEpochMillis = 2000L)
        sink.flush()
        assertEquals(0, opened)
        assertEquals(0, solved)
        assertEquals(0, flushed)

        // Discarding pending logs works even while opted out
        sink.discardPending()
        assertEquals(1, discarded)

        // Opted back in: calls flow through normally
        share = true
        sink.openPuzzle(sample, play, alreadySolved = false, nowEpochMillis = 3000L)
        sink.markSolved(sample, nowEpochMillis = 4000L)
        sink.flush()
        assertEquals(1, opened)
        assertEquals(1, solved)
        assertEquals(1, flushed)
    }

    @Test
    fun localDateFilterHidesPreStagedFutureDaysAcrossStripArchiveStreaksAndSync() {
        val futureManifestJson = """
            {
                "version": 1,
                "updatedAt": "2026-12-26T10:52:00Z",
                "days": [
                    { "date": "2027-01-01", "count": 3, "updatedAt": "2026-12-26T10:52:00Z" },
                    { "date": "2026-12-28", "count": 3, "updatedAt": "2026-12-26T10:52:00Z" },
                    { "date": "2026-12-27", "count": 3, "updatedAt": "2026-12-26T10:52:00Z" },
                    { "date": "2026-12-26", "count": 3, "updatedAt": "2026-12-26T10:52:00Z" },
                    { "date": "2026-12-25", "count": 3, "updatedAt": "2026-12-25T10:30:00Z" }
                ]
            }
        """.trimIndent()

        val files = MemoryFiles()
        val http = FakeHttp(
            mutableMapOf(
                "$base/daily/manifest.json" to futureManifestJson,
                "$base/daily/2026-12-25.json" to dayJson("2026-12-25", "2026-12-25T10:30:00Z"),
                "$base/daily/2026-12-26.json" to dayJson("2026-12-26", "2026-12-26T10:52:00Z"),
                "$base/daily/2026-12-27.json" to dayJson("2026-12-27", "2026-12-26T10:52:00Z"),
                "$base/daily/2026-12-28.json" to dayJson("2026-12-28", "2026-12-26T10:52:00Z"),
            ),
        )
        val client = DailyIndexClient(files, http, base)
        val rawManifest = client.refreshManifest()
        val localToday = ReleaseDay(2026, 12, 26)

        // Manifest filtering hides today+1, today+2, and next-month pre-staged dates
        val visibleManifest = rawManifest.releasedThrough(localToday)
        assertEquals(listOf("2026-12-26", "2026-12-25"), visibleManifest.days.map { it.date })

        // syncDaysForProgress never fetches future day JSONs even if referenced
        val synced = client.syncDaysForProgress(
            manifest = rawManifest,
            progressIds = setOf(
                "dsn-20261225-thermo-1",
                "dsn-20261227-thermo-1",
                "dsn-20261228-thermo-1",
            ),
            maxDate = localToday,
        )
        assertEquals(setOf("2026-12-25"), synced.keys)
        assertFalse(http.requested.any { it.contains("2026-12-27") || it.contains("2026-12-28") })

        // Even if future days were already in loadedDays with solved notes, maxDate excludes them
        val day25 = client.loadDay("2026-12-25", expectedUpdatedAt = "2026-12-25T10:30:00Z")
        val day26 = client.loadDay("2026-12-26", expectedUpdatedAt = "2026-12-26T10:52:00Z")
        val day27 = client.loadDay("2026-12-27", expectedUpdatedAt = "2026-12-26T10:52:00Z")
        val notes = mapOf(
            "dsn-20261225-thermo-1" to ProgressNote("dsn-20261225-thermo-1", "", ProgressStatus.Completed, 10_000L),
            "dsn-20261227-knight-long-thermo-1" to ProgressNote("dsn-20261227-knight-long-thermo-1", "", ProgressStatus.Completed, 10_000L),
            "dsn-20261227-knight-arrow-1" to ProgressNote("dsn-20261227-knight-arrow-1", "", ProgressStatus.Completed, 10_000L),
            "dsn-20261227-thermo-1" to ProgressNote("dsn-20261227-thermo-1", "", ProgressStatus.Completed, 10_000L),
        )
        val summary = buildDailyCatalogSummaryFromManifest(
            manifest = rawManifest,
            loadedDays = mapOf("2026-12-25" to day25, "2026-12-26" to day26, "2026-12-27" to day27),
            progressNotes = notes,
            maxDate = localToday,
        )

        // Date strip & default selected day: newest <= today (Dec 26), no future days
        assertEquals(listOf("2026-12-26", "2026-12-25"), summary.days.map { it.day.iso() })
        assertEquals(localToday, summary.days.first().day)

        // Streaks & medals ignore solved puzzles on future pre-staged dates
        assertEquals(1, summary.streaks.totalSolved)
        assertEquals(0, summary.streaks.medalDays)
        assertEquals(1, summary.streaks.currentStreak)
        assertEquals(localToday, summary.streaks.latestDay)

        // Archive calendar clamps latest month to Dec 2026 (not Jan 2027) and marks Dec 27/28 unavailable
        val bounds = calendarMonthBounds(summary.days)
        assertEquals(CalendarMonth(2026, 12), bounds?.latest)
        val decCells = buildMonthCalendarCells(
            CalendarMonth(2026, 12),
            summary.days.associateBy { it.day },
        )
        assertTrue(decCells.first { it.day == ReleaseDay(2026, 12, 26) }.isAvailable)
        assertFalse(decCells.first { it.day == ReleaseDay(2026, 12, 27) }.isAvailable)
        assertFalse(decCells.first { it.day == ReleaseDay(2026, 12, 28) }.isAvailable)

        // When today isn't in the manifest yet, falls back to latest available <= today
        val beforeDec26 = buildDailyCatalogSummaryFromManifest(
            manifest = rawManifest,
            loadedDays = mapOf("2026-12-25" to day25),
            progressNotes = notes,
            maxDate = ReleaseDay(2026, 12, 25),
        )
        assertEquals(listOf("2026-12-25"), beforeDec26.days.map { it.day.iso() })
        assertEquals(ReleaseDay(2026, 12, 25), beforeDec26.days.first().day)
    }
}

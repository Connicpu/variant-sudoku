package dev.connie.sudoku.app

import dev.connie.sudoku.io.PuzzleJson
import dev.connie.sudoku.progress.ProgressNote
import dev.connie.sudoku.progress.ProgressStatus
import dev.connie.sudoku.samples.SamplePuzzles
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DailyOfflineDownloadsTest {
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

    private class FakeHttp(val responses: MutableMap<String, String> = LinkedHashMap()) : HttpGet {
        val requested = mutableListOf<String>()
        var offline = false
        override fun get(url: String): String {
            requested += url
            if (offline) error("offline")
            return responses[url] ?: error("404: ${url}")
        }
    }

    private val base = "https://sudoku.connieh.com"
    private lateinit var files: MemoryFiles
    private lateinit var http: FakeHttp
    private lateinit var library: PuzzleLibrary
    private lateinit var store: DailyOfflineStore

    private fun day(iso: String) = ReleaseDay.parse("", iso)!!

    private fun puzzleId(iso: String, n: Int) = "dsn-${iso.replace("-", "")}-thermo-${n}"

    private fun body(id: String): String = PuzzleJson.encode(SamplePuzzles.all.first().copy(id = id))

    private fun dayJson(iso: String) = """
        { "version": 1, "date": "${iso}", "updatedAt": "u-${iso}", "puzzles": [
          { "id": "${puzzleId(iso, 1)}", "title": "A", "tags": ["thermo", "designed"], "difficulty": 2, "updatedAt": "u-${iso}", "source": "generated" },
          { "id": "${puzzleId(iso, 2)}", "title": "B", "tags": ["thermo", "designed"], "difficulty": 3, "updatedAt": "u-${iso}", "source": "generated" },
          { "id": "${puzzleId(iso, 3)}", "title": "C", "tags": ["thermo", "designed"], "difficulty": 4, "updatedAt": "u-${iso}", "source": "generated" }
        ] }
    """.trimIndent()

    private fun manifest(dates: List<String>): DailyManifest {
        val entries = dates.map { DailyManifestEntry(it, 3, "u-${it}") }
        val m = DailyManifest(days = entries)
        files.store["daily/manifest.json"] = PuzzleJson.json.encodeToString(DailyManifest.serializer(), m)
        for (d in dates) {
            http.responses["${base}/daily/${d}.json"] = dayJson(d)
            for (n in 1..3) http.responses["${base}/puzzles/${puzzleId(d, n)}.json"] = body(puzzleId(d, n))
        }
        return m
    }

    private fun setup() {
        files = MemoryFiles()
        http = FakeHttp()
        library = PuzzleLibrary(files, MemoryPrefs(), http, base)
        store = library.dailyOfflineStore()
    }

    private fun cacheDay(iso: String, bodies: Boolean = true) {
        files.store["daily/${iso}.json"] = dayJson(iso)
        if (bodies) for (n in 1..3) files.store["puzzles/${puzzleId(iso, n)}.json"] = body(puzzleId(iso, n))
    }

    private val catalogDates = listOf(
        "2025-11-03", "2025-11-04",
        "2025-12-20", "2025-12-27", "2025-12-28", "2025-12-31",
        "2026-01-01", "2026-01-02", "2026-01-03",
    )

    @Test
    fun epochDayRoundTripsAcrossMonthAndYearBoundaries() {
        for (iso in listOf("1970-01-01", "2024-02-29", "2025-12-31", "2026-01-01", "2026-03-01", "2026-12-28")) {
            val d = day(iso)
            assertEquals(d, releaseDayFromEpochDay(d.toEpochDay()))
        }
        assertEquals(day("2025-12-27"), day("2026-01-02").plusDays(-6))
        assertEquals(day("2026-03-01"), day("2026-02-28").plusDays(1))
    }

    @Test
    fun defaultWindowKeepsCurrentWeekAndUpcomingDaysAndSkipsOlderDates() {
        setup()
        val m = manifest(catalogDates)
        val today = day("2026-01-02")
        assertEquals(
            listOf("2025-12-27", "2025-12-28", "2025-12-31", "2026-01-01", "2026-01-02", "2026-01-03"),
            defaultOfflineWindowDates(m, today),
        )
        val dec = manifest(listOf("2026-12-21", "2026-12-22", "2026-12-28", "2026-12-30"))
        assertEquals(listOf("2026-12-22", "2026-12-28", "2026-12-30"), defaultOfflineWindowDates(dec, day("2026-12-28")))
    }

    @Test
    fun defaultDownloadFetchesOnlyWindowDaysAndTheirPuzzles() {
        setup()
        val m = manifest(catalogDates)
        library.loadCachedIds()
        val done = store.downloadDefaultWindow(m, day("2026-01-02"))
        assertEquals(setOf("2025-12-27", "2025-12-28", "2025-12-31", "2026-01-01", "2026-01-02", "2026-01-03"), done)
        for (old in listOf("2025-11-03", "2025-11-04", "2025-12-20")) {
            assertNull(files.store["daily/${old}.json"])
            assertNull(files.store["puzzles/${puzzleId(old, 1)}.json"])
        }
        assertNotNull(files.store["daily/2026-01-03.json"])
        assertNotNull(files.store["puzzles/${puzzleId("2026-01-03", 3)}.json"])
        assertNotNull(files.store["puzzles/${puzzleId("2025-12-27", 1)}.json"])
        assertTrue(http.requested.none { "20251103" in it || "2025-11-03" in it || "2025-12-20" in it || "20251220" in it })
    }

    @Test
    fun monthsIntersectingCurrentWeekOrHoldingUpcomingDaysAreProtected() {
        val jan2 = day("2026-01-02")
        val dates = catalogDates.map { day(it) }
        assertTrue(monthIsProtected(OfflineMonth(2025, 12), jan2, dates))
        assertTrue(monthIsProtected(OfflineMonth(2026, 1), jan2, dates))
        assertFalse(monthIsProtected(OfflineMonth(2025, 11), jan2, dates))

        val oct3 = day("2026-10-03")
        assertTrue(monthIsProtected(OfflineMonth(2026, 9), oct3))
        assertTrue(monthIsProtected(OfflineMonth(2026, 10), oct3))
        assertFalse(monthIsProtected(OfflineMonth(2026, 8), oct3))

        val dec28 = day("2026-12-28")
        assertTrue(monthIsProtected(OfflineMonth(2026, 12), dec28))
        assertFalse(monthIsProtected(OfflineMonth(2026, 11), dec28))

        val dec30 = day("2026-12-30")
        assertFalse(monthIsProtected(OfflineMonth(2027, 1), dec30))
        assertTrue(monthIsProtected(OfflineMonth(2027, 1), dec30, listOf(day("2027-01-01"))))
    }

    @Test
    fun monthStatusAndStorageBytesReflectReleasedDaysOnly() {
        setup()
        val m = manifest(catalogDates)
        val today = day("2026-01-02")
        cacheDay("2025-11-03")
        cacheDay("2025-11-04", bodies = false)
        cacheDay("2025-12-20")
        cacheDay("2025-12-27")
        cacheDay("2026-01-03")
        library.loadCachedIds()

        val overview = store.overview(m, today, emptyMap())
        fun status(y: Int, mo: Int) = overview.months.first { it.month == OfflineMonth(y, mo) }

        val nov = status(2025, 11)
        assertEquals(2, nov.releasedDays)
        assertEquals(1, nov.downloadedDays)
        assertEquals(OfflineMonthState.PARTIAL, nov.state)
        assertTrue(nov.clearable)

        val dec = status(2025, 12)
        assertEquals(4, dec.releasedDays)
        assertEquals(2, dec.downloadedDays)
        assertEquals(OfflineMonthState.PARTIAL, dec.state)
        assertTrue(dec.protectedMonth)
        assertFalse(dec.clearable)

        val jan = status(2026, 1)
        assertEquals(2, jan.releasedDays)
        assertEquals(0, jan.downloadedDays)
        assertEquals(OfflineMonthState.NONE, jan.state)
        assertTrue(jan.protectedMonth)

        val expectedNov = listOf("daily/2025-11-03.json", "daily/2025-11-04.json").sumOf { files.store[it]!!.encodeToByteArray().size } +
            (1..3).sumOf { files.store["puzzles/${puzzleId("2025-11-03", it)}.json"]!!.encodeToByteArray().size }
        assertEquals(expectedNov.toLong(), nov.bytes)
        val expectedTotal = files.store.filterKeys { it.startsWith("puzzles/") || it.startsWith("daily/") }
            .values.sumOf { it.encodeToByteArray().size }
        assertEquals(expectedTotal.toLong(), overview.totalBytes)
        assertEquals(listOf(2025, 2026), overview.years)
        assertEquals(listOf(nov), overview.clearableMonths)

        val empty = overview.monthsInYear(2026).first { it.month.month == 5 }
        assertEquals(OfflineMonthState.EMPTY, empty.state)

        cacheDay("2025-11-04")
        val full = store.overview(m, today, emptyMap()).months.first { it.month == OfflineMonth(2025, 11) }
        assertEquals(OfflineMonthState.FULL, full.state)
    }

    @Test
    fun monthTilesCountGoldAndFullClearDays() {
        setup()
        val m = manifest(catalogDates)
        val today = day("2026-01-02")
        cacheDay("2025-11-03")
        cacheDay("2025-11-04")
        cacheDay("2025-12-20")
        fun solved(iso: String, n: Int) = puzzleId(iso, n) to ProgressNote(puzzleId(iso, n), "", ProgressStatus.Completed, 0L)
        val notes = mapOf(
            solved("2025-11-03", 1), solved("2025-11-03", 2), solved("2025-11-03", 3),
            solved("2025-11-04", 1), solved("2025-11-04", 2),
            solved("2025-12-20", 1), solved("2025-12-20", 2), solved("2025-12-20", 3),
        )
        val overview = store.overview(m, today, notes)
        val nov = overview.months.first { it.month == OfflineMonth(2025, 11) }
        assertEquals(1, nov.goldDays)
        assertEquals(1, nov.fullClearDays)
        val dec = overview.months.first { it.month == OfflineMonth(2025, 12) }
        assertEquals(1, dec.goldDays)
        assertEquals(1, dec.fullClearDays)
    }

    @Test
    fun clearingOldMonthsKeepsCurrentWeekUpcomingDaysProgressAndTrophies() {
        setup()
        val m = manifest(catalogDates)
        val today = day("2026-01-02")
        for (d in catalogDates) cacheDay(d)
        files.store["progress/sentinel.json"] = "progress"
        library.loadCachedIds()
        fun solved(iso: String, n: Int) = puzzleId(iso, n) to ProgressNote(puzzleId(iso, n), "", ProgressStatus.Completed, 0L)
        val notes = catalogDates.flatMap { d -> (1..3).map { solved(d, it) } }.toMap()

        fun summary() = buildDailyCatalogSummaryFromManifest(
            manifest = m,
            loadedDays = library.dailyIndexClient().cachedDays(catalogDates),
            progressNotes = notes,
            cachedIds = library.cachedIds(),
            maxDate = today,
        )
        val before = summary()
        assertEquals(8, before.streaks.goldDays)
        assertTrue(before.streaks.bestStreak >= 1)

        assertEquals(0, store.clearMonth(m, OfflineMonth(2025, 12), today))
        assertEquals(0, store.clearMonth(m, OfflineMonth(2026, 1), today))
        assertNotNull(files.store["puzzles/${puzzleId("2025-12-20", 1)}.json"])

        assertEquals(6, store.clearMonth(m, OfflineMonth(2025, 11), today))
        for (n in 1..3) {
            assertNull(files.store["puzzles/${puzzleId("2025-11-03", n)}.json"])
            assertNull(files.store["puzzles/${puzzleId("2025-11-04", n)}.json"])
            assertNotNull(files.store["puzzles/${puzzleId("2025-12-20", n)}.json"])
        }
        assertNotNull(files.store["daily/2025-11-03.json"])

        files.store["puzzles/${puzzleId("2025-11-03", 1)}.json"] = body(puzzleId("2025-11-03", 1))
        assertEquals(1, store.clearOldMonths(m, today))

        for (kept in listOf("2025-12-27", "2025-12-28", "2025-12-31", "2026-01-01", "2026-01-02", "2026-01-03")) {
            for (n in 1..3) assertNotNull("${kept} #${n}", files.store["puzzles/${puzzleId(kept, n)}.json"])
        }
        // December intersects the current week (Dec 27 .. Jan 2), so Dec 20 stays.
        assertNotNull(files.store["puzzles/${puzzleId("2025-12-20", 1)}.json"])
        assertNotNull(files.store["daily/2025-12-20.json"])
        assertEquals("progress", files.store["progress/sentinel.json"])

        library.loadCachedIds()
        assertFalse(puzzleId("2025-11-03", 1) in library.cachedIds())
        assertTrue(puzzleId("2026-01-02", 1) in library.cachedIds())
        val after = summary()
        assertEquals(before.streaks.goldDays, after.streaks.goldDays)
        assertEquals(before.streaks.silverDays, after.streaks.silverDays)
        assertEquals(before.streaks.bronzeDays, after.streaks.bronzeDays)
        assertEquals(before.streaks.currentStreak, after.streaks.currentStreak)
        assertEquals(before.streaks.bestStreak, after.streaks.bestStreak)
        assertEquals(before.streaks.fullClearDays, after.streaks.fullClearDays)
        assertEquals(before.streaks.totalSolved, after.streaks.totalSolved)
        assertEquals(before.trophies.map { it.unlocked }, after.trophies.map { it.unlocked })

        val nov = store.overview(m, today, notes).months.first { it.month == OfflineMonth(2025, 11) }
        assertEquals(OfflineMonthState.NONE, nov.state)
        assertEquals(2, nov.goldDays)
        assertEquals(2, nov.fullClearDays)
        assertFalse(nov.clearable)
    }

    @Test
    fun monthDownloadFetchesReleasedDaysAndReportsProgress() {
        setup()
        val m = manifest(catalogDates)
        library.loadCachedIds()
        val progress = mutableListOf<Pair<Int, Int>>()
        store.downloadMonth(m, OfflineMonth(2025, 11), day("2026-01-02")) { d, t -> progress += d to t }
        assertEquals(listOf(0 to 2, 1 to 2, 2 to 2), progress)
        for (d in listOf("2025-11-03", "2025-11-04")) {
            assertNotNull(files.store["daily/${d}.json"])
            for (n in 1..3) assertNotNull(files.store["puzzles/${puzzleId(d, n)}.json"])
        }
        assertNull(files.store["daily/2025-12-20.json"])
    }

    @Test
    fun monthDownloadOfflineFailsWithoutLosingCachedDays() {
        setup()
        val m = manifest(catalogDates)
        cacheDay("2025-11-03")
        http.offline = true
        var failed = false
        try {
            store.downloadMonth(m, OfflineMonth(2025, 11), day("2026-01-02"))
        } catch (_: Exception) {
            failed = true
        }
        assertTrue(failed)
        assertNotNull(files.store["puzzles/${puzzleId("2025-11-03", 1)}.json"])
    }

    @Test
    fun byteFormattingIsHumanReadable() {
        assertEquals("512 B", formatOfflineBytes(512))
        assertEquals("340 KB", formatOfflineBytes(340 * 1024))
        assertEquals("1.2 MB", formatOfflineBytes((1.2 * 1024 * 1024).toLong()))
    }
}

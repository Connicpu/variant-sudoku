package dev.connie.sudoku.app

import dev.connie.sudoku.progress.ProgressNote

/** Days in the default offline window before today: the home screen's 7-day strip is [today - 6 .. today]. */
const val OFFLINE_WEEK_DAYS_BACK = 6

private const val DAY_INDEX_DIR = "daily"
private const val PUZZLE_DIR = "puzzles"

/** Civil date [days] days after this one (negative moves back). */
fun ReleaseDay.plusDays(days: Int): ReleaseDay = releaseDayFromEpochDay(toEpochDay() + days)

/** Inverse of [ReleaseDay.toEpochDay] (Howard Hinnant's days-to-civil algorithm). */
fun releaseDayFromEpochDay(epochDay: Long): ReleaseDay {
    val z = epochDay + 719468L
    val era = (if (z >= 0) z else z - 146096L) / 146097L
    val doe = z - era * 146097L
    val yoe = (doe - doe / 1460L + doe / 36524L - doe / 146096L) / 365L
    val y = yoe + era * 400L
    val doy = doe - (365L * yoe + yoe / 4L - yoe / 100L)
    val mp = (5L * doy + 2L) / 153L
    val d = doy - (153L * mp + 2L) / 5L + 1L
    val m = mp + if (mp < 10L) 3L else -9L
    val year = y + if (m <= 2L) 1L else 0L
    return ReleaseDay(year.toInt(), m.toInt(), d.toInt())
}

/** First day of the default offline window, [today] - 6 days. */
fun offlineWindowStart(today: ReleaseDay): ReleaseDay = today.plusDays(-OFFLINE_WEEK_DAYS_BACK)

/**
 * Days the app keeps offline by default: every manifest day dated on or after [today] - 6,
 * including upcoming published days after [today] (pre-cached silently for tomorrow).
 */
fun defaultOfflineWindowDates(manifest: DailyManifest, today: ReleaseDay): List<String> {
    val start = offlineWindowStart(today)
    return manifest.days.mapNotNull { entry ->
        val day = ReleaseDay.parse("", entry.date) ?: return@mapNotNull null
        if (day >= start) day.iso() else null
    }.distinct().sorted()
}

/** Year and month of a published day. */
data class OfflineMonth(val year: Int, val month: Int) : Comparable<OfflineMonth> {
    override fun compareTo(other: OfflineMonth): Int =
        if (year != other.year) year.compareTo(other.year) else month.compareTo(other.month)

    fun contains(day: ReleaseDay): Boolean = day.year == year && day.month == month

    fun shortName(): String = SHORT_MONTHS[month - 1]

    fun longName(): String = "${LONG_MONTHS[month - 1]} $year"

    companion object {
        val SHORT_MONTHS = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
        private val LONG_MONTHS = listOf(
            "January", "February", "March", "April", "May", "June",
            "July", "August", "September", "October", "November", "December",
        )
    }
}

/**
 * True when [month] holds any day of the current week [today - 6 .. today], or any upcoming
 * published day after [today]. Such months are never cleared. On Jan 2 the week is
 * Dec 27 .. Jan 2, so both December and January are protected.
 */
fun monthIsProtected(
    month: OfflineMonth,
    today: ReleaseDay,
    manifestDates: Collection<ReleaseDay> = emptyList(),
): Boolean {
    val start = offlineWindowStart(today).toEpochDay()
    val end = today.toEpochDay()
    for (epoch in start..end) {
        if (month.contains(releaseDayFromEpochDay(epoch))) return true
    }
    return manifestDates.any { it > today && month.contains(it) }
}

enum class OfflineMonthState {
    /** No released published days in this month. */
    EMPTY,
    NONE,
    PARTIAL,
    FULL,
}

/** One tile in the Offline Downloads year grid. Counts only released days (<= today). */
data class OfflineMonthStatus(
    val month: OfflineMonth,
    val releasedDays: Int,
    val downloadedDays: Int,
    val bytes: Long,
    val goldDays: Int,
    val fullClearDays: Int,
    val protectedMonth: Boolean,
    /** Bytes of cached puzzle bodies for this month (day indexes excluded). */
    val puzzleBytes: Long = bytes,
) {
    val state: OfflineMonthState get() = when {
        releasedDays == 0 -> OfflineMonthState.EMPTY
        downloadedDays == 0 -> OfflineMonthState.NONE
        downloadedDays >= releasedDays -> OfflineMonthState.FULL
        else -> OfflineMonthState.PARTIAL
    }

    /** Something from this month is stored and the month may be cleared. */
    val clearable: Boolean get() = !protectedMonth && puzzleBytes > 0
    val canDownload: Boolean get() = releasedDays > 0 && downloadedDays < releasedDays
}

data class OfflineDownloadsOverview(
    val today: ReleaseDay,
    val months: List<OfflineMonthStatus>,
    val totalBytes: Long,
    val years: List<Int>,
) {
    val clearableMonths: List<OfflineMonthStatus> get() = months.filter { it.clearable }

    fun monthsInYear(year: Int): List<OfflineMonthStatus> = (1..12).map { m ->
        months.firstOrNull { it.month == OfflineMonth(year, m) }
            ?: OfflineMonthStatus(OfflineMonth(year, m), 0, 0, 0, 0, 0, monthIsProtected(OfflineMonth(year, m), today))
    }
}

fun formatOfflineBytes(bytes: Long): String = when {
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> "${(bytes + 512) / 1024} KB"
    else -> {
        val tenths = (bytes * 10 + 512 * 1024) / (1024 * 1024)
        "${tenths / 10}.${tenths % 10} MB"
    }
}

/**
 * Reads and manages the Daily offline cache: day indexes (`daily/YYYY-MM-DD.json`) and puzzle
 * bodies (`puzzles/<id>.json`). Clearing only removes puzzle bodies of old months; day indexes
 * stay so Trophy Shelf medals and streaks (which need each solved puzzle's difficulty) are intact,
 * and solve progress lives in separate progress files that are never touched here.
 */
class DailyOfflineStore(
    private val files: TextFiles,
    private val library: PuzzleLibrary,
    private val client: DailyIndexClient,
) {
    private fun manifestDates(manifest: DailyManifest): List<Pair<ReleaseDay, DailyManifestEntry>> =
        manifest.days.mapNotNull { entry -> ReleaseDay.parse("", entry.date)?.let { it to entry } }

    private fun puzzleIdsOnDisk(): Set<String> =
        files.list(PUZZLE_DIR).mapNotNull { name ->
            if (name.endsWith(".json")) name.removeSuffix(".json") else null
        }.toSet()

    private fun dayOfPuzzle(id: String): ReleaseDay? = ReleaseDay.parse(id, "")

    private fun bytesOf(path: String): Long = files.read(path)?.encodeToByteArray()?.size?.toLong() ?: 0L

    private fun dayIsDownloaded(date: String, onDisk: Set<String>): Boolean {
        val index = client.cachedDay(date) ?: return false
        val puzzles = filterDesignedCatalog(index.puzzles)
        return puzzles.all { it.id in onDisk }
    }

    fun overview(
        manifest: DailyManifest?,
        today: ReleaseDay,
        progressNotes: Map<String, ProgressNote>,
        bodyHashes: Map<String, String> = emptyMap(),
    ): OfflineDownloadsOverview {
        val onDisk = puzzleIdsOnDisk()
        val dates = manifest?.let { manifestDates(it) }.orEmpty()
        val allDates = dates.map { it.first }
        val byMonth = dates.groupBy { OfflineMonth(it.first.year, it.first.month) }

        // Puzzle bytes per month, from files on disk (works even without a manifest).
        val puzzleBytesByMonth = HashMap<OfflineMonth, Long>()
        for (id in onDisk) {
            val day = dayOfPuzzle(id) ?: continue
            val key = OfflineMonth(day.year, day.month)
            puzzleBytesByMonth[key] = (puzzleBytesByMonth[key] ?: 0L) + bytesOf("$PUZZLE_DIR/$id.json")
        }
        val dayIndexBytesByMonth = HashMap<OfflineMonth, Long>()
        for (name in files.list(DAY_INDEX_DIR)) {
            if (name == "manifest.json" || !name.endsWith(".json")) continue
            val day = ReleaseDay.parse("", name.removeSuffix(".json")) ?: continue
            if (day.iso() != name.removeSuffix(".json")) continue
            val key = OfflineMonth(day.year, day.month)
            dayIndexBytesByMonth[key] = (dayIndexBytesByMonth[key] ?: 0L) + bytesOf("$DAY_INDEX_DIR/$name")
        }
        val manifestBytes = bytesOf("$DAY_INDEX_DIR/manifest.json")

        val monthKeys = (byMonth.keys + puzzleBytesByMonth.keys).sorted()
        val months = monthKeys.map { key ->
            val entries = byMonth[key].orEmpty()
            val released = entries.filter { it.first <= today }
            val downloaded = released.count { dayIsDownloaded(it.first.iso(), onDisk) }
            val loaded = LinkedHashMap<String, DailyDayIndex>()
            for ((day, _) in released) client.cachedDay(day.iso())?.let { loaded[day.iso()] = it }
            var gold = 0
            var full = 0
            if (loaded.isNotEmpty()) {
                val summary = buildDailyCatalogSummaryFromManifest(
                    manifest = null,
                    loadedDays = loaded,
                    progressNotes = progressNotes,
                    bodyHashes = bodyHashes,
                    maxDate = today,
                )
                gold = summary.days.count { it.loaded && it.medal == DailyMedal.GOLD }
                full = summary.days.count { it.loaded && it.fullClear }
            }
            OfflineMonthStatus(
                month = key,
                releasedDays = released.size,
                downloadedDays = downloaded,
                bytes = (puzzleBytesByMonth[key] ?: 0L) + (dayIndexBytesByMonth[key] ?: 0L),
                goldDays = gold,
                fullClearDays = full,
                protectedMonth = monthIsProtected(key, today, allDates),
                puzzleBytes = puzzleBytesByMonth[key] ?: 0L,
            )
        }
        val total = manifestBytes + puzzleBytesByMonth.values.sum() + dayIndexBytesByMonth.values.sum()
        val years = (dates.filter { it.first <= today }.map { it.first.year } + today.year)
            .distinct().sorted()
            .let { ys -> (ys.first()..minOf(ys.last(), today.year)).toList() }
        return OfflineDownloadsOverview(today = today, months = months, totalBytes = total, years = years)
    }

    /**
     * Re-downloads stored puzzle bodies of cached days that the day index lists with a newer
     * `updatedAt`. Days outside the default window are included, but only bodies already on
     * disk are replaced; missing puzzles of older months are not downloaded here.
     * Returns the ids that were replaced.
     */
    fun refreshStaleBodies(dates: Collection<String>): Set<String> {
        val onDisk = puzzleIdsOnDisk()
        val refreshed = LinkedHashSet<String>()
        for (date in dates) {
            val index = client.cachedDay(date) ?: continue
            val stamps = library.bodyStamps()
            for (puzzle in filterDesignedCatalog(index.puzzles)) {
                if (puzzle.id !in onDisk) continue
                if (!bodyIsStale(stamps[puzzle.id], puzzle.updatedAt)) continue
                if (runCatching { library.downloadEntry(puzzle, cacheBust = true) }.isSuccess) refreshed += puzzle.id
            }
        }
        return refreshed
    }

    /** Loads a day's index (fetching when stale or missing) and downloads its missing or outdated puzzle bodies. */
    private fun downloadDay(entry: DailyManifestEntry, onDisk: MutableSet<String>, force: Boolean = false) {
        val index = client.loadDay(entry.date, expectedUpdatedAt = entry.updatedAt, force = force)
        val stamps = library.bodyStamps()
        for (puzzle in filterDesignedCatalog(index.puzzles)) {
            if (puzzle.id in onDisk) {
                // Already stored: fetch it again only when the day index says it changed.
                if (!bodyIsStale(stamps[puzzle.id], puzzle.updatedAt)) continue
                library.downloadEntry(puzzle, cacheBust = true)
                continue
            }
            library.downloadEntry(puzzle)
            onDisk += puzzle.id
        }
    }

    /**
     * Default automatic offline download: day indexes and puzzle bodies for manifest days dated
     * >= [today] - 6 (current week plus upcoming published days). Older days are never fetched here.
     * Returns the dates whose day index is now cached.
     */
    fun downloadDefaultWindow(manifest: DailyManifest, today: ReleaseDay): Set<String> {
        val window = defaultOfflineWindowDates(manifest, today).toSet()
        val onDisk = puzzleIdsOnDisk().toMutableSet()
        val done = LinkedHashSet<String>()
        var failure: Exception? = null
        for (entry in manifest.days) {
            if (entry.date !in window) continue
            try {
                downloadDay(entry, onDisk)
                done += entry.date
            } catch (error: Exception) {
                failure = error
            }
        }
        if (done.isEmpty() && failure != null) throw failure
        return done
    }

    /**
     * Downloads every released day of [month] (plus upcoming published days in that month, silently).
     * [onProgress] receives (finished days, total days) counted over released days only.
     */
    fun downloadMonth(
        manifest: DailyManifest,
        month: OfflineMonth,
        today: ReleaseDay,
        onProgress: (Int, Int) -> Unit = { _, _ -> },
    ) {
        val entries = manifestDates(manifest).filter { month.contains(it.first) }.sortedBy { it.first }
        val released = entries.filter { it.first <= today }
        val onDisk = puzzleIdsOnDisk().toMutableSet()
        var done = 0
        onProgress(0, released.size)
        var failure: Exception? = null
        for ((day, entry) in entries) {
            try {
                downloadDay(entry, onDisk)
            } catch (error: Exception) {
                if (failure == null) failure = error
            }
            if (day <= today) {
                done += 1
                onProgress(done, released.size)
            }
        }
        failure?.let { throw it }
    }

    /** Puzzle ids stored for days in [month]. */
    private fun puzzleIdsInMonth(month: OfflineMonth): List<String> =
        puzzleIdsOnDisk().filter { id -> dayOfPuzzle(id)?.let { month.contains(it) } == true }

    /**
     * Deletes cached puzzle bodies for [month] when it is clearable (does not intersect the current
     * week and holds no upcoming published day). Day indexes and progress are kept.
     * Returns the number of puzzle files deleted.
     */
    fun clearMonth(manifest: DailyManifest?, month: OfflineMonth, today: ReleaseDay): Int {
        val dates = manifest?.let { manifestDates(it).map { pair -> pair.first } }.orEmpty()
        if (monthIsProtected(month, today, dates)) return 0
        val ids = puzzleIdsInMonth(month)
        if (ids.isEmpty()) return 0
        library.deleteCachedPuzzleBodies(ids)
        return ids.size
    }

    /** Clears every clearable old month. Returns the number of puzzle files deleted. */
    fun clearOldMonths(manifest: DailyManifest?, today: ReleaseDay): Int {
        val dates = manifest?.let { manifestDates(it).map { pair -> pair.first } }.orEmpty()
        val months = puzzleIdsOnDisk().mapNotNull { id -> dayOfPuzzle(id)?.let { OfflineMonth(it.year, it.month) } }.toSet()
        var deleted = 0
        for (month in months) {
            if (monthIsProtected(month, today, dates)) continue
            val ids = puzzleIdsInMonth(month)
            if (ids.isEmpty()) continue
            library.deleteCachedPuzzleBodies(ids)
            deleted += ids.size
        }
        return deleted
    }
}

/**
 * True when a stored body saved with [storedStamp] is older than the index's [updatedAt].
 * A body saved without a stamp cannot be compared and is left alone.
 */
fun bodyIsStale(storedStamp: String?, updatedAt: String): Boolean {
    if (storedStamp.isNullOrEmpty() || updatedAt.isEmpty()) return false
    return storedStamp != updatedAt
}

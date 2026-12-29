package dev.connie.sudoku.app

import dev.connie.sudoku.catalog.CatalogEntry
import dev.connie.sudoku.catalog.DEFAULT_CATALOG_BASE_URL
import dev.connie.sudoku.io.PuzzleJson
import kotlinx.serialization.Serializable

@Serializable
data class DailyManifestEntry(
    val date: String,
    val count: Int,
    val updatedAt: String = "",
)

@Serializable
data class DailyManifest(
    val version: Int = 1,
    val updatedAt: String = "",
    val days: List<DailyManifestEntry> = emptyList(),
) {
    /**
     * Returns a copy of this manifest retaining only release days on or before [maxDate]
     * (the device's local civil date), hiding any pre-staged future releases.
     */
    fun releasedThrough(maxDate: ReleaseDay): DailyManifest = copy(
        days = days.filter { entry ->
            val day = ReleaseDay.parse("", entry.date)
            day != null && day <= maxDate
        },
    )
}

@Serializable
data class DailyDayIndex(
    val version: Int = 1,
    val date: String,
    val updatedAt: String = "",
    val puzzles: List<CatalogEntry> = emptyList(),
)

fun dailyManifestUrl(baseUrl: String): String =
    "${baseUrl.trimEnd('/')}/daily/manifest.json"

fun dailyDayUrl(baseUrl: String, date: String): String =
    "${baseUrl.trimEnd('/')}/daily/$date.json"

/**
 * Day index URL that skips CDN copies cached before the day changed to [updatedAt].
 * Older day files are CDN-cached for up to a day, so the plain URL can still serve
 * the previous index after a republish. The query string is a separate cache key.
 */
fun dailyDayUrl(baseUrl: String, date: String, updatedAt: String?): String {
    val plain = dailyDayUrl(baseUrl, date)
    if (updatedAt.isNullOrBlank()) return plain
    return plain + "?v=" + updatedAt.filter { it.isLetterOrDigit() }
}

/**
 * Client for the day-partitioned static index (`daily/manifest.json` + `daily/YYYY-MM-DD.json`)
 * used by the Daily edition. Past days whose `updatedAt` matches the manifest are served from
 * local disk cache with zero network requests.
 */
class DailyIndexClient(
    private val files: TextFiles,
    private val http: HttpGet,
    private val baseUrl: String = DEFAULT_CATALOG_BASE_URL,
) {
    fun cachedManifest(): DailyManifest? {
        val body = files.read(MANIFEST_PATH) ?: return null
        return runCatching { PuzzleJson.json.decodeFromString(DailyManifest.serializer(), body) }.getOrNull()
    }

    fun cachedDay(date: String): DailyDayIndex? {
        val body = files.read(dayPath(date)) ?: return null
        return runCatching { PuzzleJson.json.decodeFromString(DailyDayIndex.serializer(), body) }.getOrNull()
    }

    fun cachedDays(dates: Collection<String>): Map<String, DailyDayIndex> {
        val out = LinkedHashMap<String, DailyDayIndex>()
        for (date in dates) {
            cachedDay(date)?.let { out[date] = it }
        }
        return out
    }

    fun refreshManifest(): DailyManifest {
        val body = http.get(dailyManifestUrl(baseUrl))
        val manifest = PuzzleJson.json.decodeFromString(DailyManifest.serializer(), body)
        files.write(MANIFEST_PATH, body)
        return manifest
    }

    /**
     * Loads a single day's puzzle index. Returns the local cached copy immediately when its
     * `updatedAt` matches [expectedUpdatedAt] (unless [force] is true). Falls back to a cached
     * copy if the network is unreachable.
     */
    fun loadDay(
        date: String,
        expectedUpdatedAt: String? = null,
        force: Boolean = false,
    ): DailyDayIndex {
        val cached = cachedDay(date)
        if (!force && cached != null && isCacheFresh(cached.updatedAt, expectedUpdatedAt)) {
            return cached
        }
        return try {
            val fresh = fetchDay(date, expectedUpdatedAt)
            fresh
        } catch (error: Exception) {
            cached ?: throw error
        }
    }

    /**
     * Ensures every release day referenced by [progressIds] (that exists in [manifest]) is cached
     * locally so streaks, Bronze/Silver/Gold medals, and Trophy Shelf progress stay accurate.
     */
    fun syncDaysForProgress(
        manifest: DailyManifest,
        progressIds: Set<String>,
        maxDate: ReleaseDay? = null,
    ): Map<String, DailyDayIndex> {
        val visibleManifest = maxDate?.let { manifest.releasedThrough(it) } ?: manifest
        val byDate = visibleManifest.days.associateBy { it.date }
        val neededDates = progressIds.mapNotNull { id ->
            ReleaseDay.parse(id, "")?.iso()?.takeIf { it in byDate }
        }.toSet()

        val loaded = LinkedHashMap<String, DailyDayIndex>()
        for (date in neededDates) {
            val entry = byDate[date] ?: continue
            runCatching { loadDay(date, expectedUpdatedAt = entry.updatedAt) }
                .getOrNull()
                ?.let { loaded[date] = it }
        }
        return loaded
    }

    /**
     * Fetches a day index and caches it. When [expectedUpdatedAt] is known and the plain URL
     * still returns an older CDN copy, retries once with a cache-busting query string.
     */
    private fun fetchDay(date: String, expectedUpdatedAt: String?): DailyDayIndex {
        val body = http.get(dailyDayUrl(baseUrl, date))
        var fresh = PuzzleJson.json.decodeFromString(DailyDayIndex.serializer(), body)
        var stored = body
        if (!expectedUpdatedAt.isNullOrBlank() && fresh.updatedAt != expectedUpdatedAt) {
            val retry = runCatching {
                val retryBody = http.get(dailyDayUrl(baseUrl, date, expectedUpdatedAt))
                retryBody to PuzzleJson.json.decodeFromString(DailyDayIndex.serializer(), retryBody)
            }.getOrNull()
            if (retry != null && retry.second.updatedAt == expectedUpdatedAt) {
                stored = retry.first
                fresh = retry.second
            }
        }
        files.write(dayPath(date), stored)
        return fresh
    }

    private fun isCacheFresh(cachedUpdatedAt: String, expectedUpdatedAt: String?): Boolean {
        if (expectedUpdatedAt.isNullOrBlank()) return true
        return cachedUpdatedAt == expectedUpdatedAt
    }

    companion object {
        private const val MANIFEST_PATH = "daily/manifest.json"
        private fun dayPath(date: String): String = "daily/$date.json"
    }
}

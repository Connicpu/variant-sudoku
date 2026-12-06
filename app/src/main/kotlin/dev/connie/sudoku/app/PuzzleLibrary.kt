package dev.connie.sudoku.app

import dev.connie.sudoku.catalog.PuzzleOrigin
import android.content.Context
import android.content.SharedPreferences
import dev.connie.sudoku.catalog.CatalogEntry
import dev.connie.sudoku.catalog.CatalogIndex
import dev.connie.sudoku.catalog.CatalogSyncPlan
import dev.connie.sudoku.catalog.DEFAULT_CATALOG_BASE_URL
import dev.connie.sudoku.catalog.catalogIndexUrl
import dev.connie.sudoku.catalog.catalogPuzzleUrl
import dev.connie.sudoku.catalog.isCatalogId
import dev.connie.sudoku.catalog.PuzzleMemory
import dev.connie.sudoku.catalog.planCatalogSync
import dev.connie.sudoku.progress.ProgressFiles
import dev.connie.sudoku.io.PuzzleJson
import dev.connie.sudoku.model.Puzzle
import dev.connie.sudoku.samples.SamplePuzzles
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

data class LoadedPuzzleFile(
    val puzzle: Puzzle,
    val warning: String? = null,
)

/**
 * Read-only client for the home catalog, plus the on-device copy used when that
 * server is unreachable. Bundled samples are the last fallback.
 *
 * The host is fixed. An older build stored a user override under [PREFS]; that
 * value is removed so it cannot keep pointing at a different server.
 */
class PuzzleLibrary(context: Context) {
    private val root = File(context.filesDir, "catalog")
    private val prefs: SharedPreferences = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val memory = PuzzleMemory()

    init {
        prefs.edit().remove(KEY_BASE).apply()
    }

    /** The description row. Missing means collapsed. The same choice applies to every puzzle. */
    fun descriptionExpanded(): Boolean =
        dev.connie.sudoku.draw.descriptionExpanded(
            if (prefs.contains(KEY_DESCRIPTION)) prefs.getBoolean(KEY_DESCRIPTION, false) else null,
        )

    fun setDescriptionExpanded(expanded: Boolean) {
        prefs.edit().putBoolean(KEY_DESCRIPTION, expanded).apply()
    }

    /** Quiet catalog updates on an unmetered network. Missing means on. */
    fun autoUpdateEnabled(): Boolean = prefs.getBoolean(KEY_AUTO_UPDATE, true)

    fun setAutoUpdateEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_UPDATE, enabled).apply()
    }

    /** A filter section on the puzzle list. Missing means collapsed. */
    fun filterSectionExpanded(name: String): Boolean = prefs.getBoolean(filterKey(name), false)

    fun setFilterSectionExpanded(name: String, expanded: Boolean) {
        prefs.edit().putBoolean(filterKey(name), expanded).apply()
    }

    fun baseUrl(): String = DEFAULT_CATALOG_BASE_URL

    fun cachedIndex(): CatalogIndex? {
        val file = File(root, "index.json")
        if (!file.isFile) return null
        return runCatching { PuzzleJson.json.decodeFromString(CatalogIndex.serializer(), file.readText()) }.getOrNull()
    }

    /** Ids known to be on disk. Never lists the directory; call [loadCachedIds] from a background thread first. */
    fun cachedIds(): Set<String> = memory.cachedIds()

    fun bodyHash(id: String): String? = memory.bodyHash(id)

    fun hashes(): Map<String, String> = memory.hashes()

    /** A puzzle already decoded. Does not read a file. */
    fun peekPuzzle(id: String): Puzzle? = memory.peek(id)

    /**
     * Remembers [puzzle]. [onDisk] is true when the body was read from or written
     * to the catalog cache. Returns the body's hash.
     */
    fun rememberPuzzle(puzzle: Puzzle, onDisk: Boolean = false): String = memory.remember(puzzle, onDisk)

    /** Lists puzzle files and restores saved body hashes. Call from a background thread. */
    fun loadCachedIds(): Set<String> {
        memory.restoreHashes(readMirror().hashes)
        memory.publishIds(presentPuzzleIds())
        return memory.cachedIds()
    }

    fun refreshIndex(): CatalogIndex {
        val body = httpGet(catalogIndexUrl(baseUrl()))
        val index = PuzzleJson.json.decodeFromString(CatalogIndex.serializer(), body)
        root.mkdirs()
        File(root, "index.json").writeText(body)
        return index
    }

    /**
     * A puzzle already stored on the phone is opened from that file, with no
     * network request. Otherwise try the server, then a bundled sample.
     */
    fun loadPuzzle(id: String): LoadedPuzzleFile {
        if (isCatalogId(id)) {
            memory.peek(id)?.let { return LoadedPuzzleFile(it) }
            cachedPuzzle(id)?.let { puzzle ->
                rememberPuzzle(puzzle, onDisk = true)
                return LoadedPuzzleFile(puzzle)
            }
            try {
                val body = httpGet(catalogPuzzleUrl(baseUrl(), id))
                val puzzle = PuzzleJson.decode(body)
                if (puzzle.id != id) error("Server puzzle id is '${puzzle.id}', expected '$id'.")
                val stamp = cachedIndex()?.puzzles?.find { it.id == id }?.updatedAt.orEmpty()
                val hash = rememberPuzzle(puzzle, onDisk = true)
                storeBody(id, body, stamp, hash)
                return LoadedPuzzleFile(puzzle)
            } catch (error: Exception) {
                bundled(id)?.let {
                    return LoadedPuzzleFile(it, "Server unreachable. Playing the copy bundled with the app.")
                }
                throw error
            }
        }
        cachedPuzzle(id)?.let { return LoadedPuzzleFile(it, "Playing the saved copy.") }
        bundled(id)?.let { return LoadedPuzzleFile(it) }
        error("Puzzle '$id' is not on this phone.")
    }

    /** Which listed puzzles are already on the phone, and which still need a file. */
    fun syncPlan(index: CatalogIndex, progressDir: File): CatalogSyncPlan {
        val present = presentPuzzleIds()
        val mirror = readMirror()
        val listed = index.puzzles.map { it.id }.toSet()
        val extra = ProgressFiles.ids(progressDir).filter { isCatalogId(it) && it !in listed }.toSet()
        val bundled = SamplePuzzles.all.map { it.id }.toSet()
        val plan = planCatalogSync(
            index.puzzles,
            mirror.syncedIds.toSet(),
            present,
            mirror.bodies,
            extra,
            bundledIds = bundled,
            unavailableIds = mirror.unavailable.toSet(),
        )
        if (plan.bodies != mirror.bodies) writeMirror(mirror.copy(bodies = plan.bodies))
        return plan
    }

    /** Downloads one listed puzzle and returns the hash of the body now cached. */
    fun downloadEntry(entry: CatalogEntry): String {
        val body = httpGet(catalogPuzzleUrl(baseUrl(), entry.id))
        val puzzle = PuzzleJson.decode(body)
        if (puzzle.id != entry.id) error("Server puzzle id is '${puzzle.id}', expected '${entry.id}'.")
        val hash = rememberPuzzle(puzzle, onDisk = true)
        storeBody(entry.id, body, entry.updatedAt, hash)
        return hash
    }

    /**
     * Fetches a saved session that the index does not list. A 404 means the
     * server has no such puzzle, which is remembered so later syncs skip it.
     */
    /** Downloads an unlisted session. Returns the body hash, or null when the server has no such puzzle. */
    fun downloadExtra(id: String): String? {
        if (!isCatalogId(id)) return null
        if (SamplePuzzles.all.any { it.id == id }) return null
        val body = try {
            httpGet(catalogPuzzleUrl(baseUrl(), id))
        } catch (error: HttpStatus) {
            if (error.code == 404) {
                rememberUnavailable(id)
                return null
            }
            throw error
        }
        val puzzle = PuzzleJson.decode(body)
        if (puzzle.id != id) error("Server puzzle id is '${puzzle.id}', expected '$id'.")
        val hash = rememberPuzzle(puzzle, onDisk = true)
        storeBody(id, body, "", hash)
        return hash
    }

    fun noteSyncComplete(index: CatalogIndex) {
        val mirror = readMirror()
        writeMirror(mirror.copy(syncedIds = index.puzzles.map { it.id }.distinct()))
    }

    /** Deletes puzzle files. The saved index and solve progress stay. */
    fun clearOfflinePuzzles() {
        File(root, "puzzles").deleteRecursively()
        writeMirror(CatalogMirror())
        val bundled = SamplePuzzles.all.map { it.id }.toSet()
        memory.dropDownloaded(bundled)
    }

    fun storedPuzzle(id: String): Puzzle? = cachedPuzzle(id)

    private fun cachedPuzzle(id: String): Puzzle? {
        if (!isCatalogId(id)) return null
        val file = File(root, "puzzles/$id.json")
        if (!file.isFile) return null
        return runCatching { PuzzleJson.decode(file.readText()) }.getOrNull()
    }

    private fun bundled(id: String): Puzzle? = SamplePuzzles.all.firstOrNull { it.id == id }

    private fun presentPuzzleIds(): Set<String> {
        val directory = File(root, "puzzles")
        if (!directory.isDirectory) return emptySet()
        return directory.listFiles().orEmpty().mapNotNull { file ->
            if (!file.isFile || !file.name.endsWith(".json")) return@mapNotNull null
            file.name.removeSuffix(".json").takeIf { isCatalogId(it) }
        }.toSet()
    }

    private fun storeBody(id: String, body: String, updatedAt: String, contentHash: String) {
        val puzzles = File(root, "puzzles")
        puzzles.mkdirs()
        File(puzzles, "$id.json").writeText(body)
        val mirror = readMirror()
        writeMirror(
            mirror.copy(
                bodies = mirror.bodies + (id to updatedAt),
                hashes = mirror.hashes + (id to contentHash),
                unavailable = mirror.unavailable.filter { it != id },
            ),
        )
    }

    private fun rememberUnavailable(id: String) {
        val mirror = readMirror()
        if (id in mirror.unavailable) return
        writeMirror(mirror.copy(unavailable = mirror.unavailable + id))
    }

    private fun readMirror(): CatalogMirror {
        val file = File(root, "mirror.json")
        if (!file.isFile) return CatalogMirror()
        return runCatching { PuzzleJson.json.decodeFromString(CatalogMirror.serializer(), file.readText()) }
            .getOrNull() ?: CatalogMirror()
    }

    private fun writeMirror(mirror: CatalogMirror) {
        root.mkdirs()
        File(root, "mirror.json").writeText(PuzzleJson.json.encodeToString(CatalogMirror.serializer(), mirror) + "\n")
    }

    private fun httpGet(url: String): String {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 15_000
            readTimeout = 20_000
            instanceFollowRedirects = true
            setRequestProperty("Accept", "application/json")
        }
        try {
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) throw HttpStatus(code, url)
            return body
        } finally {
            connection.disconnect()
        }
    }

    companion object {
        private const val PREFS = "catalog"
        private const val KEY_BASE = "base_url"
        private const val KEY_DESCRIPTION = "description_expanded"
        private const val KEY_AUTO_UPDATE = "offline_auto_update"

        private fun filterKey(name: String) = "filter_open_$name"
    }
}

private class HttpStatus(val code: Int, url: String) : Exception("HTTP $code from $url")

/** Stamps for puzzle files already stored, and the index ids last fully downloaded. */
@kotlinx.serialization.Serializable
data class CatalogMirror(
    val bodies: Map<String, String> = emptyMap(),
    val syncedIds: List<String> = emptyList(),
    /** Unlisted session ids the server answered 404 for. */
    val unavailable: List<String> = emptyList(),
    /** Content hash of each puzzle file, computed when that file was written. */
    val hashes: Map<String, String> = emptyMap(),
)

fun libraryRows(index: CatalogIndex?, cachedIds: Set<String>): List<LibraryRow> {
    val remote = index?.puzzles.orEmpty().associateBy { it.id }
    val bundled = SamplePuzzles.all.map { puzzle ->
        val entry = remote[puzzle.id]
        LibraryRow(
            id = puzzle.id,
            title = entry?.title ?: puzzle.title,
            author = entry?.author ?: puzzle.author,
            detail = when {
                entry != null && puzzle.id in cachedIds -> "On this phone · saved server copy"
                entry != null -> "On this phone · also on the server"
                else -> "On this phone"
            },
            tags = entry?.tags ?: dev.connie.sudoku.catalog.variantTags(puzzle),
            difficulty = entry?.difficulty ?: bundledDifficulty[puzzle.id],
            rating = entry?.rating,
            videoUrl = entry?.videoUrl,
            sourceUrl = entry?.sourceUrl,
            onServer = entry != null,
            origin = entry?.origin ?: PuzzleOrigin.parse(puzzle.source),
        )
    }
    val extra = remote.values.filter { entry -> SamplePuzzles.all.none { it.id == entry.id } }.map { entry ->
        LibraryRow(
            id = entry.id,
            title = entry.title,
            author = entry.author,
            detail = if (entry.id in cachedIds) "Saved for offline" else "On the server",
            tags = entry.tags,
            difficulty = entry.difficulty,
            rating = entry.rating,
            videoUrl = entry.videoUrl,
            sourceUrl = entry.sourceUrl,
            onServer = true,
            origin = entry.origin,
        )
    }
    return bundled + extra.sortedBy { it.title.lowercase() }
}

data class LibraryRow(
    val id: String,
    val title: String,
    val author: String?,
    val detail: String,
    val tags: List<String>,
    val difficulty: Int?,
    val rating: String?,
    val videoUrl: String? = null,
    val sourceUrl: String? = null,
    val onServer: Boolean,
    /** Hand-set or generated, from the index row's `source`. */
    val origin: PuzzleOrigin = PuzzleOrigin.Human,
)

private val bundledDifficulty = mapOf(
    "classic-4" to 1,
    "classic-9" to 2,
    "irregular-4" to 2,
    "killer-4" to 3,
    "thermo-4" to 3,
    "sampler-6" to 4,
)

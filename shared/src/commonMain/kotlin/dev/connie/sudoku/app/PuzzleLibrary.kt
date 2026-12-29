package dev.connie.sudoku.app

import dev.connie.sudoku.catalog.CatalogEntry
import dev.connie.sudoku.catalog.CatalogIndex
import dev.connie.sudoku.catalog.CatalogSyncPlan
import dev.connie.sudoku.catalog.DEFAULT_CATALOG_BASE_URL
import dev.connie.sudoku.catalog.PuzzleMemory
import dev.connie.sudoku.catalog.PuzzleOrigin
import dev.connie.sudoku.catalog.catalogIndexUrl
import dev.connie.sudoku.catalog.catalogPuzzleUrl
import dev.connie.sudoku.catalog.isCatalogId
import dev.connie.sudoku.catalog.planCatalogSync
import dev.connie.sudoku.io.PuzzleJson
import dev.connie.sudoku.model.Puzzle
import dev.connie.sudoku.progress.CONTENT_HASH_VERSION
import dev.connie.sudoku.progress.ProgressNote
import dev.connie.sudoku.progress.contentHash
import dev.connie.sudoku.progress.repairCachedBodyHashes
import dev.connie.sudoku.samples.SamplePuzzles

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
class PuzzleLibrary(
    private val files: TextFiles,
    private val prefs: PrefStore,
    private val http: HttpGet,
    private val catalogBaseUrl: String = DEFAULT_CATALOG_BASE_URL,
) {
    private val memory = PuzzleMemory()

    init {
        prefs.remove(KEY_BASE)
    }

    /** The description row. Missing means collapsed. The same choice applies to every puzzle. */
    fun descriptionExpanded(): Boolean =
        dev.connie.sudoku.draw.descriptionExpanded(
            if (prefs.contains(KEY_DESCRIPTION)) prefs.getBoolean(KEY_DESCRIPTION, false) else null,
        )

    fun setDescriptionExpanded(expanded: Boolean) {
        prefs.putBoolean(KEY_DESCRIPTION, expanded)
    }

    /** Quiet catalog updates on an unmetered network. Missing means on. */
    fun autoUpdateEnabled(): Boolean = prefs.getBoolean(KEY_AUTO_UPDATE, true)

    fun setAutoUpdateEnabled(enabled: Boolean) {
        prefs.putBoolean(KEY_AUTO_UPDATE, enabled)
    }

    /** Anonymous solve trace sharing to improve puzzle difficulty. Missing means on. */
    fun shareSolveTracesEnabled(): Boolean = prefs.getBoolean(KEY_SHARE_SOLVE_TRACES, true)

    fun setShareSolveTracesEnabled(enabled: Boolean) {
        prefs.putBoolean(KEY_SHARE_SOLVE_TRACES, enabled)
    }

    /** Selected visual theme. Missing defaults to Solarized Light. */
    fun appTheme(): AppTheme = AppTheme.fromKey(prefs.getString(KEY_APP_THEME))

    fun setAppTheme(theme: AppTheme) {
        prefs.putString(KEY_APP_THEME, theme.key)
    }

    /** Minted owner trace key (blank/null for standard anonymous traces). */
    fun ownerTraceKey(): String? = prefs.getString(KEY_OWNER_TRACE_KEY)?.trim()?.takeIf { it.isNotEmpty() }

    fun setOwnerTraceKey(key: String?) {
        val trimmed = key?.trim().orEmpty()
        if (trimmed.isEmpty()) {
            prefs.remove(KEY_OWNER_TRACE_KEY)
        } else {
            prefs.putString(KEY_OWNER_TRACE_KEY, trimmed)
        }
    }

    /** A filter section on the puzzle list. Missing means collapsed. */
    fun filterSectionExpanded(name: String): Boolean = prefs.getBoolean(filterKey(name), false)

    fun setFilterSectionExpanded(name: String, expanded: Boolean) {
        prefs.putBoolean(filterKey(name), expanded)
    }

    fun baseUrl(): String = catalogBaseUrl

    fun dailyIndexClient(): DailyIndexClient = DailyIndexClient(files, http, catalogBaseUrl)

    fun dailyOfflineStore(): DailyOfflineStore = DailyOfflineStore(files, this, dailyIndexClient())

    fun cachedIndex(): CatalogIndex? {
        val body = files.read("index.json") ?: return null
        return runCatching { PuzzleJson.json.decodeFromString(CatalogIndex.serializer(), body) }.getOrNull()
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

    /**
     * Rewrites cached body hashes that no longer match the puzzle files, and the
     * sessions saved against those hashes. Call from a background thread after
     * [loadCachedIds], before the list treats a hash mismatch as not started.
     *
     * [retarget] moves a session file onto the hash of the puzzle now on disk.
     * It is used when the cache and the session still agree with each other but
     * the file's hash has changed, which is what an update of [contentHash] looks
     * like. A download that replaced the body updates the cache in the same write
     * as the file, so that session is left where it is.
     */
    fun reconcileProgress(
        notes: Map<String, ProgressNote>,
        retarget: (Puzzle, String) -> ProgressNote?,
        discardStale: (Puzzle) -> Unit = {},
        migrate: (Puzzle, String) -> ProgressNote? = { _, _ -> null },
    ): Map<String, ProgressNote> {
        val mirror = readMirror()
        val migrate = mirror.hashVersion < CONTENT_HASH_VERSION
        val repair = repairCachedBodyHashes(notes, mirror.hashes, migrate) { id ->
            cachedPuzzle(id)?.contentHash()
        }
        val hashes = repair.hashes.toMutableMap()
        val kept = repair.notes.toMutableMap()
        val refreshed = LinkedHashSet<String>()
        for ((id, hash) in hashes) {
            if (mirror.hashes[id] != hash && kept[id]?.contentHash == hash) refreshed += id
        }
        for ((id, fromHash) in repair.retarget) {
            val puzzle = cachedPuzzle(id) ?: continue
            val moved = retarget(puzzle, fromHash) ?: continue
            kept[id] = moved
            val fresh = puzzle.contentHash()
            if (hashes[id] != fresh) hashes[id] = fresh
            refreshed += id
        }
        for ((id, fromHash) in repair.migrate) {
            val puzzle = cachedPuzzle(id) ?: continue
            val moved = migrate(puzzle, fromHash) ?: continue
            kept[id] = moved
            val fresh = puzzle.contentHash()
            if (hashes[id] != fresh) hashes[id] = fresh
            refreshed += id
        }
        val edited = hashes.filter { (id, hash) -> mirror.hashes[id] != hash }
        if (migrate || edited.isNotEmpty()) {
            writeMirror(
                mirror.copy(
                    hashes = mirror.hashes + edited,
                    hashVersion = maxOf(mirror.hashVersion, CONTENT_HASH_VERSION),
                ),
            )
            memory.correctHashes(edited)
        }
        for (id in refreshed) {
            val puzzle = cachedPuzzle(id) ?: continue
            if (kept[id]?.contentHash == puzzle.contentHash()) discardStale(puzzle)
        }
        return kept
    }

    fun refreshIndex(): CatalogIndex {
        val body = http.get(catalogIndexUrl(baseUrl()))
        val index = PuzzleJson.json.decodeFromString(CatalogIndex.serializer(), body)
        files.write("index.json", body)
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
                val hash = rememberPuzzle(puzzle, onDisk = true)
                rememberHash(id, hash)
                return LoadedPuzzleFile(puzzle)
            }
            try {
                val body = http.get(catalogPuzzleUrl(baseUrl(), id))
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
    fun syncPlan(index: CatalogIndex, progressIds: Set<String>): CatalogSyncPlan {
        val present = presentPuzzleIds()
        val mirror = readMirror()
        val listed = index.puzzles.map { it.id }.toSet()
        val extra = progressIds.filter { isCatalogId(it) && it !in listed }.toSet()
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

    /**
     * Downloads one listed puzzle and returns the hash of the body now cached.
     * [cacheBust] adds the entry's `updatedAt` as a query string, so a CDN that still
     * holds the previous body (puzzle files are CDN-cached for up to a week) is bypassed.
     */
    fun downloadEntry(entry: CatalogEntry, cacheBust: Boolean = false): String {
        val plain = catalogPuzzleUrl(baseUrl(), entry.id)
        val url = if (cacheBust && entry.updatedAt.isNotBlank()) {
            plain + "?v=" + entry.updatedAt.filter { it.isLetterOrDigit() }
        } else {
            plain
        }
        val body = http.get(url)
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
            http.get(catalogPuzzleUrl(baseUrl(), id))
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
        files.deleteRecursively("puzzles")
        writeMirror(CatalogMirror())
        val bundled = SamplePuzzles.all.map { it.id }.toSet()
        memory.dropDownloaded(bundled)
    }

    /**
     * Deletes the cached bodies of [ids]. Day indexes, the saved hashes, and solve progress stay,
     * so solved badges, medals, and streaks are unchanged. Call from a background thread.
     */
    fun deleteCachedPuzzleBodies(ids: Collection<String>) {
        val targets = ids.filter { isCatalogId(it) }.toSet()
        if (targets.isEmpty()) return
        for (id in targets) files.deleteRecursively("puzzles/$id.json")
        val mirror = readMirror()
        writeMirror(
            mirror.copy(
                bodies = mirror.bodies.filterKeys { it !in targets },
                syncedIds = mirror.syncedIds.filter { it !in targets },
            ),
        )
        val bundled = SamplePuzzles.all.map { it.id }.toSet()
        memory.dropDownloaded(bundled)
        memory.restoreHashes(readMirror().hashes)
        memory.publishIds(presentPuzzleIds())
    }

    fun storedPuzzle(id: String): Puzzle? = cachedPuzzle(id)

    /**
     * Daily edition: if [id] is stored and the cached Daily day index lists it with a newer
     * `updatedAt` than the stored body, downloads the body again. Returns true when the stored
     * body was replaced. Offline or on failure the stored copy is kept. Call from a background thread.
     */
    fun refreshStaleDailyPuzzle(id: String): Boolean {
        if (!isCatalogId(id)) return false
        if (files.read("puzzles/$id.json") == null) return false
        val date = ReleaseDay.parse(id, "")?.iso() ?: return false
        val client = dailyIndexClient()
        // The cached day index can itself be outdated; reload it when the manifest says the day changed.
        val manifestStamp = client.cachedManifest()?.days?.firstOrNull { it.date == date }?.updatedAt
        val cachedStamp = client.cachedDay(date)?.updatedAt
        if (!manifestStamp.isNullOrBlank() && cachedStamp != manifestStamp) {
            runCatching { client.loadDay(date, expectedUpdatedAt = manifestStamp) }
        }
        val day = client.cachedDay(date) ?: return false
        val entry = day.puzzles.find { it.id == id } ?: return false
        if (entry.updatedAt.isBlank()) return false
        val mirror = readMirror()
        val stamp = mirror.bodies[id]
        // A body saved without a stamp cannot be compared; leave it alone.
        if (stamp.isNullOrEmpty() || stamp == entry.updatedAt) return false
        return runCatching { downloadEntry(entry, cacheBust = true) }.isSuccess
    }

    /** `updatedAt` each stored puzzle body was saved with. */
    fun bodyStamps(): Map<String, String> = readMirror().bodies

    private fun cachedPuzzle(id: String): Puzzle? {
        if (!isCatalogId(id)) return null
        val body = files.read("puzzles/$id.json") ?: return null
        return runCatching { PuzzleJson.decode(body) }.getOrNull()
    }

    private fun bundled(id: String): Puzzle? = SamplePuzzles.all.firstOrNull { it.id == id }

    private fun presentPuzzleIds(): Set<String> =
        files.list("puzzles").mapNotNull { name ->
            if (!name.endsWith(".json")) return@mapNotNull null
            name.removeSuffix(".json").takeIf { isCatalogId(it) }
        }.toSet()

    private fun rememberHash(id: String, contentHash: String) {
        val mirror = readMirror()
        if (mirror.hashes[id] == contentHash) return
        writeMirror(mirror.copy(hashes = mirror.hashes + (id to contentHash)))
    }

    private fun storeBody(id: String, body: String, updatedAt: String, contentHash: String) {
        files.write("puzzles/$id.json", body)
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
        val body = files.read("mirror.json") ?: return CatalogMirror()
        return runCatching { PuzzleJson.json.decodeFromString(CatalogMirror.serializer(), body) }
            .getOrNull() ?: CatalogMirror()
    }

    private fun writeMirror(mirror: CatalogMirror) {
        files.write("mirror.json", PuzzleJson.json.encodeToString(CatalogMirror.serializer(), mirror) + "\n")
    }

    companion object {
        const val PREFS = "catalog"
        private const val KEY_BASE = "base_url"
        private const val KEY_DESCRIPTION = "description_expanded"
        private const val KEY_AUTO_UPDATE = "offline_auto_update"
        private const val KEY_SHARE_SOLVE_TRACES = "share_solve_traces"
        private const val KEY_APP_THEME = "app_theme"
        private const val KEY_OWNER_TRACE_KEY = "owner_trace_key"

        private fun filterKey(name: String) = "filter_open_$name"
    }
}

/** Stamps for puzzle files already stored, and the index ids last fully downloaded. */
@kotlinx.serialization.Serializable
data class CatalogMirror(
    val bodies: Map<String, String> = emptyMap(),
    val syncedIds: List<String> = emptyList(),
    /** Unlisted session ids the server answered 404 for. */
    val unavailable: List<String> = emptyList(),
    /** Content hash of each puzzle file, computed when that file was written. */
    val hashes: Map<String, String> = emptyMap(),
    /**
     * [dev.connie.sudoku.progress.CONTENT_HASH_VERSION] last used to check [hashes].
     * Older mirrors omit it and read as 0, so the next launch rechecks saved sessions.
     */
    val hashVersion: Int = 0,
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

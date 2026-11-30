package dev.connie.sudoku.app

import android.content.Context
import dev.connie.sudoku.catalog.CatalogIndex
import dev.connie.sudoku.catalog.DEFAULT_CATALOG_BASE_URL
import dev.connie.sudoku.catalog.catalogIndexUrl
import dev.connie.sudoku.catalog.catalogPuzzleUrl
import dev.connie.sudoku.catalog.isCatalogId
import dev.connie.sudoku.catalog.normalizeCatalogBase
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
 * Read-only client for a static catalog, plus the on-device copy used when the
 * home server is unreachable. Bundled samples are the last fallback.
 */
class PuzzleLibrary(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val root = File(context.filesDir, "catalog")

    fun baseUrl(): String = prefs.getString(KEY_BASE, DEFAULT_CATALOG_BASE_URL) ?: DEFAULT_CATALOG_BASE_URL

    fun setBaseUrl(raw: String) {
        prefs.edit().putString(KEY_BASE, normalizeCatalogBase(raw)).apply()
    }

    fun cachedIndex(): CatalogIndex? {
        val file = File(root, "index.json")
        if (!file.isFile) return null
        return runCatching { PuzzleJson.json.decodeFromString(CatalogIndex.serializer(), file.readText()) }.getOrNull()
    }

    fun isCached(id: String): Boolean = isCatalogId(id) && File(root, "puzzles/$id.json").isFile

    fun refreshIndex(): CatalogIndex {
        val base = baseUrl()
        if (base.isBlank()) error("Set a puzzle server address first.")
        val body = httpGet(catalogIndexUrl(base))
        val index = PuzzleJson.json.decodeFromString(CatalogIndex.serializer(), body)
        root.mkdirs()
        File(root, "index.json").writeText(body)
        return index
    }

    /**
     * Prefer a fresh download, then the saved copy, then a bundled sample with the same id.
     */
    fun loadPuzzle(id: String): LoadedPuzzleFile {
        val base = baseUrl()
        if (base.isNotBlank() && isCatalogId(id)) {
            try {
                val body = httpGet(catalogPuzzleUrl(base, id))
                val puzzle = PuzzleJson.decode(body)
                if (puzzle.id != id) error("Server puzzle id is '${puzzle.id}', expected '$id'.")
                val puzzles = File(root, "puzzles")
                puzzles.mkdirs()
                File(puzzles, "$id.json").writeText(body)
                return LoadedPuzzleFile(puzzle)
            } catch (error: Exception) {
                cachedPuzzle(id)?.let {
                    return LoadedPuzzleFile(it, "Server unreachable. Playing the saved copy. ${error.message.orEmpty()}".trim())
                }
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

    fun storedPuzzle(id: String): Puzzle? = cachedPuzzle(id)

    private fun cachedPuzzle(id: String): Puzzle? {
        if (!isCatalogId(id)) return null
        val file = File(root, "puzzles/$id.json")
        if (!file.isFile) return null
        return runCatching { PuzzleJson.decode(file.readText()) }.getOrNull()
    }

    private fun bundled(id: String): Puzzle? = SamplePuzzles.all.firstOrNull { it.id == id }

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
            if (code !in 200..299) error("HTTP $code from $url")
            return body
        } finally {
            connection.disconnect()
        }
    }

    companion object {
        private const val PREFS = "catalog"
        private const val KEY_BASE = "base_url"
    }
}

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
)

private val bundledDifficulty = mapOf(
    "classic-4" to 1,
    "classic-9" to 2,
    "irregular-4" to 2,
    "killer-4" to 3,
    "thermo-4" to 3,
    "sampler-6" to 4,
)

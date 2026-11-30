package dev.connie.sudoku.catalog

import dev.connie.sudoku.io.PuzzleJson
import dev.connie.sudoku.model.Puzzle
import dev.connie.sudoku.rules.ConstraintRegistry
import kotlinx.serialization.Serializable
import java.io.File

/**
 * One row of `index.json`. The puzzle body lives at `puzzles/<id>.json`
 * in the same catalog, in the internal puzzle format.
 */
@Serializable
data class CatalogEntry(
    val id: String,
    val title: String,
    val author: String? = null,
    val tags: List<String> = emptyList(),
    val difficulty: String? = null,
    val sourceUrl: String? = null,
    val videoUrl: String? = null,
    val updatedAt: String = "",
)

/**
 * `GET /index.json`. The file is an object whose `puzzles` array is the catalog.
 * `version` and [updatedAt] may be omitted; the live server starts as `{"puzzles": []}`.
 */
@Serializable
data class CatalogIndex(
    val version: Int = CATALOG_VERSION,
    val updatedAt: String = "",
    val puzzles: List<CatalogEntry> = emptyList(),
)

const val CATALOG_VERSION = 1

/** Home catalog. The in-app field can still be changed or cleared. */
const val DEFAULT_CATALOG_BASE_URL = "https://sudoku.cczhome.net"

private val HOUSE_TAGS = setOf("rows", "columns", "boxes")
private val ID_PATTERN = Regex("""[A-Za-z0-9][A-Za-z0-9._-]{0,80}""")

fun isCatalogId(id: String): Boolean = ID_PATTERN.matches(id)

/** Variant tags for a catalog row. Classic houses collapse to `classic`. */
fun variantTags(puzzle: Puzzle): List<String> {
    val types = puzzle.constraints.map { ConstraintRegistry.typeName(it) }.distinct()
    val extras = types.filter { it !in HOUSE_TAGS }.sorted()
    return extras.ifEmpty { listOf("classic") }
}

fun catalogIndexUrl(baseUrl: String): String = normalizeCatalogBase(baseUrl) + "/index.json"

fun catalogPuzzleUrl(baseUrl: String, id: String): String {
    require(isCatalogId(id)) { "Unsafe catalog id '$id'." }
    return normalizeCatalogBase(baseUrl) + "/puzzles/$id.json"
}

fun normalizeCatalogBase(raw: String): String {
    var base = raw.trim().trimEnd('/')
    if (base.endsWith("/index.json")) base = base.removeSuffix("/index.json")
    return base
}

object CatalogFiles {
    fun read(directory: File): CatalogIndex {
        val index = File(directory, "index.json")
        if (!index.exists()) {
            return CatalogIndex(updatedAt = "", puzzles = emptyList())
        }
        return PuzzleJson.json.decodeFromString(CatalogIndex.serializer(), index.readText())
    }

    fun writePuzzle(directory: File, puzzle: Puzzle, entry: CatalogEntry) {
        require(isCatalogId(puzzle.id)) { "Puzzle id '${puzzle.id}' cannot be a file name." }
        require(puzzle.id == entry.id) { "Catalog id ${entry.id} does not match puzzle id ${puzzle.id}." }
        val puzzles = File(directory, "puzzles")
        puzzles.mkdirs()
        File(puzzles, "${puzzle.id}.json").writeText(PuzzleJson.encode(puzzle) + "\n")
        val existing = read(directory).puzzles.filter { it.id != entry.id }
        val merged = (existing + entry).sortedBy { it.title.lowercase() }
        val newest = merged.maxOfOrNull { it.updatedAt }.orEmpty()
        val index = CatalogIndex(version = CATALOG_VERSION, updatedAt = newest, puzzles = merged)
        File(directory, "index.json").writeText(
            PuzzleJson.json.encodeToString(CatalogIndex.serializer(), index) + "\n",
        )
    }

    fun readPuzzle(directory: File, id: String): Puzzle {
        require(isCatalogId(id)) { "Unsafe catalog id '$id'." }
        val file = File(directory, "puzzles/$id.json")
        require(file.isFile) { "Catalog is missing puzzles/$id.json." }
        val puzzle = PuzzleJson.decode(file.readText())
        require(puzzle.id == id) { "puzzles/$id.json declares id '${puzzle.id}'." }
        return puzzle
    }
}

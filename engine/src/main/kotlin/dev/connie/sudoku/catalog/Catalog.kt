package dev.connie.sudoku.catalog

import dev.connie.sudoku.io.PuzzleJson
import dev.connie.sudoku.model.Puzzle
import dev.connie.sudoku.rules.ConstraintRegistry
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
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
    /** 1 easiest through 5 hardest. Null when the catalog row has not been rated. */
    @Serializable(with = DifficultySerializer::class)
    val difficulty: Int? = null,
    /** Source wording for the rating, such as a setter's "3/5" or "tough", kept beside [difficulty]. */
    val rating: String? = null,
    val sourceUrl: String? = null,
    val videoUrl: String? = null,
    val updatedAt: String = "",
    /**
     * Who made the puzzle: `generated` for puzzles made by the generator, `human` for
     * hand-set puzzles. Absent means hand-set, so older catalogs read as human-set.
     */
    val source: String? = null,
) {
    val origin: PuzzleOrigin get() = PuzzleOrigin.parse(source)
}

/**
 * Whether a person or the generator made a puzzle. Read from the `source` field of an
 * index row or a puzzle file. Anything other than `generated`, including a missing
 * field, is [Human].
 */
enum class PuzzleOrigin(val wire: String, val label: String) {
    Human("human", "Human-set"),
    Generated("generated", "Generated"),
    ;

    companion object {
        fun parse(raw: String?): PuzzleOrigin =
            if (raw?.trim()?.lowercase() == Generated.wire) Generated else Human
    }
}

/** The puzzle list's "Made by" filter. */
enum class OriginFilter(val label: String) {
    All("All"),
    Human("Human-set"),
    Generated("Generated"),
    ;

    fun matches(origin: PuzzleOrigin): Boolean = when (this) {
        All -> true
        Human -> origin == PuzzleOrigin.Human
        Generated -> origin == PuzzleOrigin.Generated
    }
}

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

/** Reads a 1–5 integer. Older catalogs used words such as "gentle"; those become unset. */
@OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
object DifficultySerializer : KSerializer<Int?> {
    override val descriptor: SerialDescriptor = JsonPrimitive.serializer().descriptor

    override fun serialize(encoder: Encoder, value: Int?) {
        if (value == null) encoder.encodeNull() else encoder.encodeInt(value)
    }

    override fun deserialize(decoder: Decoder): Int? {
        val element = (decoder as JsonDecoder).decodeJsonElement()
        val primitive = element as? JsonPrimitive ?: return null
        if (primitive is JsonNull || primitive.content == "null") return null
        return primitive.intOrNull ?: primitive.content.toIntOrNull()
    }
}

/** Home catalog. The app always uses this host. */
const val DEFAULT_CATALOG_BASE_URL = "https://sudoku.cczhome.net"

private val HOUSE_TAGS = setOf("rows", "columns", "boxes")
private val ID_PATTERN = Regex("""[A-Za-z0-9][A-Za-z0-9._-]{0,80}""")

fun isCatalogId(id: String): Boolean = ID_PATTERN.matches(id)

private val TAG_NAMES = mapOf(
    "thermometer" to "thermo",
    "german-whisper" to "german-whispers",
    "dutch-whisper" to "dutch-whispers",
    "regions" to "irregular",
    "parity" to "odd-even",
    "between" to "between-line",
    "fog" to "fog-of-war",
    "fogofwar" to "fog-of-war",
    "fog-of-war" to "fog-of-war",
    "knight" to "knight-move",
    "knight-move" to "knight-move",
    "king" to "king-move",
    "king-move" to "king-move",
    "bishop" to "bishop-move",
    "bishop-move" to "bishop-move",
    "queen" to "queen-move",
    "queen-move" to "queen-move",
)

/** Catalog tag vocabulary: lowercase words with hyphens, stable across imports. */
fun catalogTag(raw: String): String {
    val key = raw.trim().lowercase().replace('_', '-').replace(Regex("\\s+"), "-")
    return TAG_NAMES[key] ?: key
}

/**
 * Variant tags for a catalog row. `classic` is only used when nothing beyond the
 * house rules is present: no fog, no extra constraint, and no cage, line, arrow,
 * edge, mark, or shape. A drawn line that is not enforced is still a variant.
 */
fun variantTags(puzzle: Puzzle): List<String> {
    val tags = puzzle.constraints.map { catalogTag(ConstraintRegistry.typeName(it)) }
        .filter { it !in HOUSE_TAGS }
        .toMutableList()
    if (puzzle.fog != null) tags += "fog-of-war"
    for (feature in puzzle.features) {
        when (feature) {
            is dev.connie.sudoku.model.LineFeature -> when (feature.style) {
                "thermometer" -> tags += "thermo"
                "renban" -> tags += "renban"
                "region-sum" -> tags += "region-sum"
                "palindrome" -> tags += "palindrome"
                "between" -> tags += "between-line"
                "entropic" -> tags += "entropic"
                "modular" -> tags += "modular"
                "zipper" -> tags += "zipper"
                "nabner" -> tags += "nabner"
                "parity-line" -> tags += "parity-line"
            }
            is dev.connie.sudoku.model.ArrowFeature -> tags += "arrow"
            is dev.connie.sudoku.model.CageFeature -> if (feature.total != null || feature.label != null) tags += "killer"
            is dev.connie.sudoku.model.EdgeFeature -> when (feature.kind) {
                "kropki-white", "kropki-black" -> tags += "kropki"
                "xv-x", "xv-v" -> tags += "xv"
                "consecutive" -> tags += "consecutive"
            }
            else -> Unit
        }
    }
    val named = tags.map { catalogTag(it) }.filter { it.isNotEmpty() }.distinct().sorted()
    if (named.isNotEmpty()) return named
    val variantDrawing = puzzle.features.any {
        it !is dev.connie.sudoku.model.LabelFeature &&
            it !is dev.connie.sudoku.model.HighlightFeature &&
            it !is dev.connie.sudoku.model.CellShadeFeature
    }
    return if (variantDrawing || puzzle.fog != null) emptyList() else listOf("classic")
}

/** Accepts only the catalog's 1–5 scale. Words belong in [CatalogEntry.rating]. */
fun parseDifficulty(raw: String): Int {
    val value = raw.trim().toIntOrNull()
    require(value != null && value in 1..5) {
        "Difficulty must be an integer from 1 to 5, got '$raw'."
    }
    return value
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

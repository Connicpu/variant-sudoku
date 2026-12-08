package dev.connie.sudoku.io

import dev.connie.sudoku.grid.Grid
import dev.connie.sudoku.model.ArrowFeature
import dev.connie.sudoku.model.ArrowsSpec
import dev.connie.sudoku.model.ArrowSpec
import dev.connie.sudoku.model.BetweenSpec
import dev.connie.sudoku.model.BoxesSpec
import dev.connie.sudoku.model.CageFeature
import dev.connie.sudoku.model.CageSpec
import dev.connie.sudoku.model.CellMarkFeature
import dev.connie.sudoku.model.CellRef
import dev.connie.sudoku.model.ClonePairSpec
import dev.connie.sudoku.model.CloneSpec
import dev.connie.sudoku.model.ColumnsSpec
import dev.connie.sudoku.model.ConsecutiveSpec
import dev.connie.sudoku.model.ConstraintSpec
import dev.connie.sudoku.model.CornerFeature
import dev.connie.sudoku.model.DiagonalSpec
import dev.connie.sudoku.model.DigitEdge
import dev.connie.sudoku.model.DisjointGroupsSpec
import dev.connie.sudoku.model.DutchWhisperSpec
import dev.connie.sudoku.model.EdgeFeature
import dev.connie.sudoku.model.EMPTY
import dev.connie.sudoku.model.EntropicSpec
import dev.connie.sudoku.model.ExtraRegionSpec
import dev.connie.sudoku.model.Feature
import dev.connie.sudoku.model.Fog
import dev.connie.sudoku.model.GermanWhisperSpec
import dev.connie.sudoku.model.CellShadeFeature
import dev.connie.sudoku.model.KillerSpec
import dev.connie.sudoku.model.KropkiSpec
import dev.connie.sudoku.model.LabelFeature
import dev.connie.sudoku.model.LineFeature
import dev.connie.sudoku.model.LittleKillerClueSpec
import dev.connie.sudoku.model.LittleKillerSpec
import dev.connie.sudoku.model.MinMaxSpec
import dev.connie.sudoku.model.ModularSpec
import dev.connie.sudoku.model.OutsideFeature
import dev.connie.sudoku.model.OutsideSpec
import dev.connie.sudoku.model.PalindromeSpec
import dev.connie.sudoku.model.ParitySpec
import dev.connie.sudoku.model.Puzzle
import dev.connie.sudoku.model.QuadrupleClueSpec
import dev.connie.sudoku.model.QuadrupleSpec
import dev.connie.sudoku.model.RawFeature
import dev.connie.sudoku.model.RegionSumSpec
import dev.connie.sudoku.model.RegionsSpec
import dev.connie.sudoku.model.RenbanSpec
import dev.connie.sudoku.model.RowsSpec
import dev.connie.sudoku.model.SandwichSpec
import dev.connie.sudoku.model.ShapeFeature
import dev.connie.sudoku.model.SkyscraperSpec
import dev.connie.sudoku.model.ThermometerSpec
import dev.connie.sudoku.model.WhisperSpec
import dev.connie.sudoku.model.XSumSpec
import dev.connie.sudoku.model.XvSpec
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.ByteArrayOutputStream
import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.util.Base64
import java.util.zip.DataFormatException
import java.util.zip.Inflater

class ImportException(message: String) : IllegalArgumentException(message)

data class ImportResult(
    val puzzle: Puzzle,
    val warnings: List<String>,
)

/**
 * Accepts our JSON, an f-puzzles JSON document, a SudokuPad share string, or a link.
 *
 * SudokuPad short ids (`https://sudokupad.app/abc123`) only name a puzzle on their
 * server. Those need a network fetch this importer deliberately does not do.
 * Links that carry the puzzle (`?load=`, `?puzzleid=fpuzzles…`, `/puzzle/…`) are decoded
 * locally with lz-string, which is how f-puzzles and SudokuPad compress the payload.
 */
object PuzzleImporter {
    fun import(source: String, tags: List<String> = emptyList(), titleHint: String? = null): ImportResult {
        val extracted = extractPayload(source.trim())
        val jsonText = toJsonText(extracted)
        val element = try {
            PuzzleJson.json.parseToJsonElement(jsonText)
        } catch (error: Exception) {
            throw ImportException("Puzzle data is not JSON after decoding: ${error.message}")
        }
        val objectRoot = element as? JsonObject
            ?: throw ImportException("Puzzle JSON must be an object.")
        return dispatch(objectRoot, tags.toSet(), titleHint)
    }

    internal fun dispatch(root: JsonObject, tags: Set<String> = emptySet(), titleHint: String? = null): ImportResult {
        val constraints = root["constraints"]
        val digits = root["digits"]
        if (constraints is JsonArray && digits is JsonArray) {
            val puzzle = try {
                PuzzleJson.json.decodeFromJsonElement(Puzzle.serializer(), root)
            } catch (error: Exception) {
                throw ImportException("Could not read internal puzzle JSON: ${error.message}")
            }
            return ImportResult(puzzle, emptyList())
        }
        if (root["grid"] != null && (root["size"] != null || root["grid"] is JsonArray)) {
            return FPuzzlesImporter.importObject(root)
        }
        if (root["cells"] is JsonArray) {
            val cells = root["cells"] as JsonArray
            if (cells.firstOrNull() is JsonArray) return SudokuPadScl.import(root, tags, titleHint)
            return SudokuPadNative.import(root)
        }
        throw ImportException(
            "Unrecognised puzzle object. Keys: ${root.keys.sorted().joinToString()}. " +
                "Expected internal JSON, f-puzzles, or a SudokuPad cells object.",
        )
    }

    private fun extractPayload(source: String): String {
        if (!source.contains("://")) return source
        val uri = try {
            URI(source)
        } catch (_: Exception) {
            return source
        }
        val query = uri.rawQuery
        if (!query.isNullOrEmpty()) {
            for (part in query.split("&")) {
                val key = part.substringBefore("=")
                val value = part.substringAfter("=", "")
                if (key == "load" || key == "puzzle") return decode(value)
                if (key == "puzzleid") {
                    val id = decode(value)
                    return id.removePrefix("fpuzzles")
                }
            }
        }
        val path = uri.path.orEmpty()
        for (marker in listOf("/fpuzzles/", "/puzzle/", "/scl/")) {
            val at = path.indexOf(marker)
            if (at >= 0) return decode(path.substring(at + marker.length))
        }
        if (path.trim('/').isNotEmpty() && !path.contains(".")) {
            throw ImportException(
                "This SudokuPad link is a short id with no embedded puzzle. " +
                    "Paste the f-puzzles JSON or a link that contains ?load= or ?puzzleid=fpuzzles.",
            )
        }
        return source
    }

    private fun decode(value: String): String {
        // f-puzzles puts raw '+' in the query. URLDecoder would turn those into spaces.
        val preserved = value.replace("+", "%2B")
        return URLDecoder.decode(preserved, StandardCharsets.UTF_8).removePrefix("fpuzzles")
    }

    private fun toJsonText(payload: String): String {
        var trimmed = payload.trim().removePrefix("\uFEFF")
        trimmed = when {
            trimmed.startsWith("fpuzzles") -> trimmed.removePrefix("fpuzzles")
            trimmed.startsWith("fpuz") -> trimmed.removePrefix("fpuz")
            trimmed.startsWith("scl") -> trimmed.removePrefix("scl")
            trimmed.startsWith("ctc") && !trimmed.removePrefix("ctc").trimStart().startsWith("{") -> trimmed.removePrefix("ctc")
            else -> trimmed
        }
        if (trimmed.trimStart().startsWith("{")) {
            jsonObject(trimmed)?.let { return trimmed }
            SclUnzip.tryUnzip(trimmed)?.let { return it }
        }
        val lz = LzString.decompress(trimmed)
        if (lz != null) {
            val body = lz.trim()
            jsonObject(body)?.let { return body }
            if (body.startsWith("{")) SclUnzip.tryUnzip(body)?.let { return it }
        }
        val inflated = inflateBase64(trimmed)
        if (inflated != null) return inflated
        throw ImportException("Could not decode the puzzle. It is neither JSON, f-puzzles, nor SudokuPad SCL.")
    }

    private fun inflateBase64(data: String): String? {
        val bytes = decodeBase64(data) ?: return null
        return inflate(bytes, nowrap = true) ?: inflate(bytes, nowrap = false)
    }

    private fun decodeBase64(data: String): ByteArray? {
        val cleaned = data.replace("\\s".toRegex(), "")
        return try {
            Base64.getDecoder().decode(cleaned)
        } catch (_: IllegalArgumentException) {
            try {
                Base64.getUrlDecoder().decode(cleaned)
            } catch (_: IllegalArgumentException) {
                null
            }
        }
    }

    private fun jsonObject(text: String): JsonObject? {
        if (!text.trimStart().startsWith("{")) return null
        return runCatching { PuzzleJson.json.parseToJsonElement(text) as? JsonObject }.getOrNull()
    }

    private fun inflate(bytes: ByteArray, nowrap: Boolean): String? {
        val inflater = Inflater(nowrap)
        inflater.setInput(bytes)
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(4096)
        try {
            var guard = 0
            while (!inflater.finished() && guard++ < 10_000) {
                val read = inflater.inflate(buffer)
                if (read == 0) break
                out.write(buffer, 0, read)
            }
        } catch (_: DataFormatException) {
            return null
        } finally {
            inflater.end()
        }
        val text = out.toString(StandardCharsets.UTF_8)
        return text.takeIf { it.trimStart().startsWith("{") }
    }
}

/**
 * f-puzzles JSON, as exported by f-puzzles and embedded in most SudokuPad links.
 * Recognised rules become constraints. Drawings become features. Anything else is
 * kept as a [RawFeature] plus a note, including the rules text, so a custom CTC
 * ruleset is not thrown away.
 */
object FPuzzlesImporter {
    private val handledKeys = setOf(
        "size", "grid", "title", "author", "ruleset", "info", "metadata",
        "diagonal+", "diagonal-", "antiknight", "antiking", "antibishop", "anti-bishop",
        "antiqueen", "anti-queen", "queen", "queendigits", "disjointgroups", "nonconsecutive", "negative",
        "littlekillersum", "arrow", "killercage", "cage", "ratio", "difference", "xv",
        "thermometer", "slowthermometer", "palindrome", "sandwichsum", "even", "odd",
        "extraregion", "clone", "quadruple", "betweenline", "minimum", "maximum",
        "line", "rectangle", "circle", "text", "renban", "whispers", "regionsumline",
        "entropicline", "modularline", "zipperline", "nabner", "parityline", "oddevenline",
        "xsum", "skyscraper", "solution", "successmessage",
        "disabledlogic", "truecandidatesoptions", "foglight", "fogofwar", "triggereffect",
    )

    fun importObject(root: JsonObject): ImportResult {
        val warnings = mutableListOf<String>()
        val gridElement = root["grid"] as? JsonArray
            ?: throw ImportException("f-puzzles puzzle is missing grid.")
        val parsed = parseGrid(gridElement)
        val size = root.int("size") ?: parsed.rows
        if (parsed.rows != parsed.cols) {
            throw ImportException("f-puzzles grids are square; got ${parsed.rows}×${parsed.cols}.")
        }
        if (root.int("size") != null && root.int("size") != parsed.rows) {
            warnings += "size ${root.int("size")} does not match the grid (${parsed.rows}). Using the grid."
        }
        val n = parsed.rows
        val digits = (1..n).toList()
        val disabled = stringSet(root["disabledlogic"])
        val negative = stringSet(root["negative"])
        val features = mutableListOf<Feature>()
        val constraints = mutableListOf<ConstraintSpec>()
        var ids = 0
        fun next(prefix: String) = "$prefix-${ids++}"

        val tiling = inferTiling(parsed.regions, n, n)
        val classic = tiling != null
        val box = tiling ?: Grid.classicBox(n)
        val regionAddresses = if (classic) {
            null
        } else {
            parsed.regions.map { group -> group.sorted().map { address(it, n) } }
        }
        if (classic) {
            constraints += RowsSpec()
            constraints += ColumnsSpec()
            constraints += BoxesSpec()
        } else {
            constraints += RowsSpec()
            constraints += ColumnsSpec()
            constraints += RegionsSpec()
            warnings += "Irregular regions replace the regular boxes."
        }

        fun enabled(name: String) = name.lowercase() !in disabled

        if (root.flag("diagonal+") && enabled("diagonal+")) {
            constraints += DiagonalSpec(which = "main")
            features += LineFeature(next("line"), List(n) { address(it * n + it, n) }, style = "diagonal", color = "#888888")
        }
        if (root.flag("diagonal-") && enabled("diagonal-")) {
            constraints += DiagonalSpec(which = "anti")
            features += LineFeature(next("line"), List(n) { address(it * n + (n - 1 - it), n) }, style = "diagonal", color = "#888888")
        }
        if (root.flag("antiknight") && enabled("antiknight")) constraints += dev.connie.sudoku.model.AntiKnightSpec()
        if (root.flag("antiking") && enabled("antiking")) constraints += dev.connie.sudoku.model.AntiKingSpec()
        val ruleset = cleanRules(root.string("ruleset"))
        constraints += textGlobalSpecs(ruleset)
        constraints += mergeBishopQueen(
            ruleset,
            bishopFlag = root.digitRestriction("antibishop", "anti-bishop")?.takeIf { enabled("antibishop") && enabled("anti-bishop") },
            queenFlag = (
                root.digitRestriction("antiqueen", "anti-queen")
                    ?: root.digitRestriction("queen", "queendigits")
                )?.takeIf { enabled("antiqueen") && enabled("anti-queen") && enabled("queen") },
        )
        if (root.flag("disjointgroups") && enabled("disjointgroups")) {
            if (box != null && classic) {
                constraints += DisjointGroupsSpec()
            } else if (box != null) {
                constraints += DisjointGroupsSpec()
            } else {
                warnings += "Disjoint groups were skipped because the grid has no regular boxes."
            }
        }

        addLines(root, "thermometer", features, constraints, ::next, warnings, enabled("thermometer")) { lines, _ ->
            features += lines.map { LineFeature(next("thermo"), it.map { cell -> canonical(cell) }, "thermometer", "#b0b7c3") }
            constraints += ThermometerSpec(lines = lines.map { line -> line.map { canonical(it) } })
        }
        addLines(root, "slowthermometer", features, constraints, ::next, warnings, enabled("slowthermometer")) { lines, _ ->
            features += lines.map { LineFeature(next("thermo"), it.map { canonical(it) }, "thermometer", "#b0b7c3", slow = true) }
            constraints += ThermometerSpec(lines = lines.map { line -> line.map { canonical(it) } }, slow = true)
        }
        if (enabled("arrow")) importArrows(root["arrow"], features, constraints, ::next)
        importCages(root, features, constraints, ::next, warnings, enabled("killercage") || enabled("cage"))
        importKropki(root, negative, features, constraints, ::next, warnings)
        importXv(root, negative, features, constraints, ::next)
        importWhispers(root, features, constraints, ::next, enabled("whispers"))
        importSimpleLines(root, "renban", "renban", "#f067f0", features, constraints, ::next, enabled("renban")) { RenbanSpec(lines = it) }
        importSimpleLines(root, "regionsumline", "region-sum", "#3c78d8", features, constraints, ::next, enabled("regionsumline")) { RegionSumSpec(lines = it) }
        importSimpleLines(root, "palindrome", "palindrome", "#777777", features, constraints, ::next, enabled("palindrome")) { PalindromeSpec(lines = it) }
        importSimpleLines(root, "betweenline", "between", "#cc3333", features, constraints, ::next, enabled("betweenline")) { BetweenSpec(lines = it) }
        importSimpleLines(root, "entropicline", "entropic", "#e69138", features, constraints, ::next, enabled("entropicline")) { EntropicSpec(lines = it) }
        importSimpleLines(root, "modularline", "modular", "#674ea7", features, constraints, ::next, enabled("modularline")) { ModularSpec(lines = it) }
        importSimpleLines(root, "zipperline", "zipper", "#4A5560", features, constraints, ::next, enabled("zipperline")) { dev.connie.sudoku.model.ZipperSpec(lines = it) }
        importSimpleLines(root, "nabner", "nabner", "#B5683A", features, constraints, ::next, enabled("nabner")) { dev.connie.sudoku.model.NabnerSpec(lines = it) }
        if (enabled("parityline") || enabled("oddevenline")) {
            val parityLines = (readLines(root["parityline"]) + readLines(root["oddevenline"]))
                .map { line -> line.map { canonical(it) } }
            if (parityLines.isNotEmpty()) {
                for (line in parityLines) features += LineFeature(next("line"), line, "parity-line", "#C45B8A")
                constraints += dev.connie.sudoku.model.ParityLineSpec(lines = parityLines)
            }
        }
        importOutside(root, "sandwichsum", "sandwich", n, features, constraints, ::next, enabled("sandwichsum")) { SandwichSpec(clues = it) }
        importOutside(root, "xsum", "x-sum", n, features, constraints, ::next, enabled("xsum")) { XSumSpec(clues = it) }
        importOutside(root, "skyscraper", "skyscraper", n, features, constraints, ::next, enabled("skyscraper")) { SkyscraperSpec(clues = it) }
        importLittleKillers(root, n, features, constraints, ::next, enabled("littlekillersum"))
        importQuadruples(root, features, constraints, ::next, enabled("quadruple"))
        importParity(root, features, constraints, ::next)
        importMinMax(root, features, constraints, ::next)
        importExtraRegions(root, features, constraints, ::next, enabled("extraregion"))
        importClones(root, features, constraints, ::next, enabled("clone"))
        importCosmetic(root, features, ::next)
        if (root.flag("nonconsecutive") && enabled("nonconsecutive") && constraints.none { it is KropkiSpec && (it as KropkiSpec).negativeWhite }) {
            constraints += ConsecutiveSpec(negative = true)
        }

        val givens = linkedMapOf<String, Int>()
        val entered = linkedMapOf<String, Int>()
        val corners = linkedMapOf<String, List<Int>>()
        val centers = linkedMapOf<String, List<Int>>()
        val colors = linkedMapOf<String, String>()
        val shades = linkedMapOf<String, MutableList<String>>()
        parsed.cells.forEachIndexed { index, cell ->
            val at = address(index, n)
            if (cell.value != null && cell.value != 0) {
                if (cell.given == false) entered[at] = cell.value else givens[at] = cell.value
            }
            val corner = cell.cornerMarks.ifEmpty { cell.givenMarks }
            if (corner.isNotEmpty()) corners[at] = corner
            if (cell.centerMarks.isNotEmpty()) centers[at] = cell.centerMarks
            cell.color?.let { shades.getOrPut(it) { mutableListOf() } += at }
            cell.playerColor?.let { colors[at] = it }
        }
        for ((fill, cells) in shades) {
            features += CellShadeFeature(next("shade"), cells, fill)
        }

        for (key in root.keys) {
            if (key.lowercase() in handledKeys) continue
            warnings += "Unrecognised f-puzzles field '$key' was preserved but not enforced."
            val value = root[key]
            if (value is JsonArray) {
                value.forEach { element ->
                    if (element is JsonObject) features += RawFeature(next("raw"), key, element)
                }
            } else if (value is JsonObject) {
                features += RawFeature(next("raw"), key, value)
            }
        }
        root.string("successMessage")?.let { warnings += "Success message: $it" }

        val info = root["info"] as? JsonObject
        val metadata = root["metadata"] as? JsonObject
        val title = root.string("title") ?: info?.string("title") ?: metadata?.string("title") ?: "Imported puzzle"
        val author = root.string("author") ?: info?.string("author") ?: metadata?.string("author")
        val rules = cleanRules(root.string("ruleset") ?: metadata?.string("rules") ?: info?.string("rules"))
        val solution = (root["solution"] as? JsonArray)?.map { (it as? JsonPrimitive)?.intOrNull ?: EMPTY }

        val puzzle = Puzzle(
            id = "import-${title.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-')}",
            title = title,
            author = author,
            rules = rules,
            rows = n,
            cols = n,
            digits = digits,
            boxRows = box?.first,
            boxCols = box?.second,
            regions = regionAddresses,
            givens = givens,
            entered = entered,
            solution = solution?.takeIf { it.size == n * n },
            features = features,
            constraints = constraints,
            startingCornerMarks = corners,
            startingCenterMarks = centers,
            startingColors = colors,
            notes = warnings.distinct(),
            fog = fogFrom(root, n),
        )
        return ImportResult(puzzle, puzzle.notes)
    }

    private fun fogFrom(root: JsonObject, size: Int): Fog? {
        val triggers = readFogTriggers(root["triggereffect"])
        val hasFog = "foglight" in root || "fogofwar" in root || triggers.isNotEmpty()
        if (!hasFog) return null
        val lights = root.strings("foglight").map { canonical(it) }
        if (lights.isNotEmpty() || "foglight" in root) return Fog(lights.distinct(), triggers)
        val covered = root.strings("fogofwar").map { canonical(it) }
        val inside = covered.filter { cell ->
            val at = CellRef.parse(cell)
            at.row in 0 until size && at.col in 0 until size
        }.toSet()
        val outside = covered.filter { it !in inside }
        if (inside.isEmpty() && outside.isEmpty()) return Fog(emptyList(), triggers, outside)
        val visible = (0 until size * size).map { address(it, size) }.filter { it !in inside }
        return Fog(visible, triggers, outside)
    }

    private data class CellData(
        val value: Int?,
        val given: Boolean?,
        val region: Int?,
        val color: String?,
        val playerColor: String?,
        val cornerMarks: List<Int>,
        val centerMarks: List<Int>,
        val givenMarks: List<Int>,
    )

    private data class ParsedGrid(val rows: Int, val cols: Int, val cells: List<CellData>, val regions: List<Set<Int>>)

    private fun parseGrid(grid: JsonArray): ParsedGrid {
        val rows = mutableListOf<List<CellData>>()
        if (grid.isNotEmpty() && grid.first() is JsonArray) {
            for (row in grid) {
                rows += row.jsonArray.map { parseCell(it) }
            }
        } else {
            throw ImportException("f-puzzles grid must be a square array of cells.")
        }
        val width = rows.firstOrNull()?.size ?: throw ImportException("f-puzzles grid is empty.")
        require(rows.all { it.size == width }) { "f-puzzles grid is not rectangular." }
        val cells = rows.flatten()
        val explicit = cells.mapIndexedNotNull { index, cell -> cell.region?.let { it to index } }
        val regions = if (explicit.isEmpty()) {
            emptyList()
        } else {
            explicit.groupBy({ it.first }, { it.second }).values.map { it.toSet() }
        }
        return ParsedGrid(rows.size, width, cells, regions)
    }

    private fun parseCell(element: JsonElement): CellData {
        if (element !is JsonObject) return CellData(null, null, null, null, null, emptyList(), emptyList(), emptyList())
        return CellData(
            value = element.int("value"),
            given = (element["given"] as? JsonPrimitive)?.booleanOrNull,
            region = element.int("region"),
            color = element.string("c") ?: element.strings("cArray").firstOrNull(),
            playerColor = element.string("highlight") ?: element.strings("highlightArray").firstOrNull(),
            cornerMarks = element.ints("cornerPencilMarks"),
            centerMarks = element.ints("centerPencilMarks"),
            givenMarks = element.ints("givenPencilMarks"),
        )
    }

    private fun inferTiling(regions: List<Set<Int>>, rows: Int, cols: Int): Pair<Int, Int>? {
        if (regions.isEmpty()) return Grid.classicBox(rows)
        val sample = regions.first()
        val sampleRows = sample.map { it / cols }
        val sampleCols = sample.map { it % cols }
        val h = sampleRows.max() - sampleRows.min() + 1
        val w = sampleCols.max() - sampleCols.min() + 1
        if (h * w != sample.size || rows % h != 0 || cols % w != 0) return null
        val expected = rectangleGroups(rows, cols, h, w)
        return if (regions.toSet() == expected) h to w else null
    }

    private fun rectangleGroups(rows: Int, cols: Int, boxRows: Int, boxCols: Int): Set<Set<Int>> {
        val across = cols / boxCols
        val down = rows / boxRows
        return buildSet {
            for (br in 0 until down) {
                for (bc in 0 until across) {
                    val cells = mutableSetOf<Int>()
                    for (r in 0 until boxRows) {
                        for (c in 0 until boxCols) {
                            cells += (br * boxRows + r) * cols + (bc * boxCols + c)
                        }
                    }
                    add(cells)
                }
            }
        }
    }

    private fun addLines(
        root: JsonObject,
        key: String,
        features: MutableList<Feature>,
        constraints: MutableList<ConstraintSpec>,
        next: (String) -> String,
        warnings: MutableList<String>,
        enabled: Boolean,
        consume: (List<List<String>>, MutableList<Feature>) -> Unit,
    ) {
        if (!enabled) return
        val lines = readLines(root[key])
        if (lines.isEmpty()) return
        consume(lines, features)
        constraints.let { }
        warnings.let { }
        next.let { }
    }

    private fun importArrows(
        element: JsonElement?,
        features: MutableList<Feature>,
        constraints: MutableList<ConstraintSpec>,
        next: (String) -> String,
    ) {
        val arrows = element.objects().mapNotNull { arrow ->
            val bulb = arrow.strings("cells").map { canonical(it) }
            val lines = readLines(arrow["lines"]).map { line -> line.map { canonical(it) } }
            if (bulb.isEmpty()) null else ArrowSpec(bulb, lines)
        }
        if (arrows.isEmpty()) return
        for (arrow in arrows) {
            features += ArrowFeature(next("arrow"), arrow.bulb, arrow.lines, "#444444")
        }
        constraints += ArrowsSpec(arrows = arrows)
    }

    private fun importCages(
        root: JsonObject,
        features: MutableList<Feature>,
        constraints: MutableList<ConstraintSpec>,
        next: (String) -> String,
        warnings: MutableList<String>,
        enabled: Boolean,
    ) {
        val logic = if (root["killercage"] != null) root["killercage"].objects() else emptyList()
        val cosmetic = root["cage"].objects()
        val cages = mutableListOf<CageSpec>()
        val source = if (logic.isNotEmpty()) logic else cosmetic
        if (enabled) {
            for (cage in source) {
                if (cage.string("fromConstraint") != null) continue
                val cells = cage.strings("cells").map { canonical(it) }
                if (cells.isEmpty()) continue
                val sum = cage.intFlexible("value")
                val text = cage.string("value")
                features += CageFeature(next("cage"), cells, sum, cage.string("outlineC"))
                if (sum != null && cells.size >= 2) cages += CageSpec(cells, sum)
                else if (sum == null && text.isNullOrBlank() && cells.size >= 2) cages += CageSpec(cells, null)
                else if (text != null && sum == null) {
                    features += LabelFeature(next("label"), text, cells.first())
                }
            }
        }
        if (logic.isNotEmpty()) {
            for (cage in cosmetic) {
                if (cage.string("fromConstraint") != null) {
                    val cells = cage.strings("cells").map { canonical(it) }
                    if (cells.isNotEmpty()) features += CageFeature(next("cage"), cells, cage.intFlexible("value"), cage.string("outlineC"))
                }
            }
        }
        if (cages.isNotEmpty()) constraints += KillerSpec(cages = cages)
        if (!enabled && (logic.isNotEmpty() || cosmetic.isNotEmpty())) warnings += "Killer cages were disabled."
    }

    private fun importKropki(
        root: JsonObject,
        negative: Set<String>,
        features: MutableList<Feature>,
        constraints: MutableList<ConstraintSpec>,
        next: (String) -> String,
        warnings: MutableList<String>,
    ) {
        val white = root["difference"].objects().mapNotNull { dot ->
            val cells = dot.strings("cells").map { canonical(it) }
            if (cells.size != 2) return@mapNotNull null
            DigitEdge(cells, dot.intFlexible("value"))
        }
        val black = root["ratio"].objects().mapNotNull { dot ->
            val cells = dot.strings("cells").map { canonical(it) }
            if (cells.size != 2) return@mapNotNull null
            DigitEdge(cells, dot.intFlexible("value"))
        }
        for (edge in white) features += EdgeFeature(next("edge"), edge.cells, "kropki-white", edge.value)
        for (edge in black) features += EdgeFeature(next("edge"), edge.cells, "kropki-black", edge.value)
        val negativeWhite = "difference" in negative || root.flag("nonconsecutive")
        val negativeBlack = "ratio" in negative
        if (white.isNotEmpty() || black.isNotEmpty() || negativeWhite || negativeBlack) {
            constraints += KropkiSpec(
                white = white,
                black = black,
                negativeWhite = negativeWhite,
                negativeBlack = negativeBlack,
            )
        }
        if (negativeWhite && white.isEmpty() && !root.flag("nonconsecutive")) {
            warnings += "Negative white kropki with no dots forbids every consecutive pair."
        }
    }

    private fun importXv(
        root: JsonObject,
        negative: Set<String>,
        features: MutableList<Feature>,
        constraints: MutableList<ConstraintSpec>,
        next: (String) -> String,
    ) {
        val x = mutableListOf<List<String>>()
        val v = mutableListOf<List<String>>()
        for (mark in root["xv"].objects()) {
            val cells = mark.strings("cells").map { canonical(it) }
            if (cells.size != 2) continue
            when (mark.string("value")?.uppercase()) {
                "V", "5" -> {
                    v += cells
                    features += EdgeFeature(next("edge"), cells, "xv-v")
                }
                else -> {
                    x += cells
                    features += EdgeFeature(next("edge"), cells, "xv-x")
                }
            }
        }
        if (x.isNotEmpty() || v.isNotEmpty() || "xv" in negative) {
            constraints += XvSpec(x = x, v = v, negative = "xv" in negative)
        }
    }

    private fun importWhispers(
        root: JsonObject,
        features: MutableList<Feature>,
        constraints: MutableList<ConstraintSpec>,
        next: (String) -> String,
        enabled: Boolean,
    ) {
        if (!enabled) return
        for (entry in root["whispers"].objects()) {
            val lines = readLines(entry["lines"]).map { line -> line.map { canonical(it) } }
            if (lines.isEmpty()) continue
            val difference = entry.int("value") ?: 5
            val (style, color) = when (difference) {
                4 -> "whisper" to "#e0a100"
                else -> "whisper" to "#3a7d34"
            }
            for (line in lines) features += LineFeature(next("line"), line, style, color)
            constraints += when (difference) {
                4 -> DutchWhisperSpec(lines = lines, minDifference = difference)
                5 -> GermanWhisperSpec(lines = lines, minDifference = difference)
                else -> WhisperSpec(lines = lines, minDifference = difference)
            }
        }
    }

    private fun importSimpleLines(
        root: JsonObject,
        key: String,
        style: String,
        color: String,
        features: MutableList<Feature>,
        constraints: MutableList<ConstraintSpec>,
        next: (String) -> String,
        enabled: Boolean,
        spec: (List<List<String>>) -> ConstraintSpec,
    ) {
        if (!enabled) return
        val lines = readLines(root[key]).map { line -> line.map { canonical(it) } }
        if (lines.isEmpty()) return
        for (line in lines) features += LineFeature(next("line"), line, style, color)
        constraints += spec(lines)
    }

    private fun importOutside(
        root: JsonObject,
        key: String,
        kind: String,
        size: Int,
        features: MutableList<Feature>,
        constraints: MutableList<ConstraintSpec>,
        next: (String) -> String,
        enabled: Boolean,
        spec: (List<OutsideSpec>) -> ConstraintSpec,
    ) {
        if (!enabled) return
        val clues = mutableListOf<OutsideSpec>()
        for (entry in root[key].objects()) {
            val cell = entry.string("cell") ?: continue
            val value = entry.intFlexible("value") ?: continue
            val placed = outsideOf(cell, size) ?: continue
            clues += OutsideSpec(placed.first, placed.second, value)
            features += OutsideFeature(next("outside"), placed.first, placed.second, value.toString(), kind)
        }
        if (clues.isNotEmpty()) constraints += spec(clues)
    }

    private fun importLittleKillers(
        root: JsonObject,
        size: Int,
        features: MutableList<Feature>,
        constraints: MutableList<ConstraintSpec>,
        next: (String) -> String,
        enabled: Boolean,
    ) {
        if (!enabled) return
        val clues = mutableListOf<LittleKillerClueSpec>()
        for (entry in root["littlekillersum"].objects()) {
            val direction = entry.string("direction")?.uppercase() ?: continue
            val anchor = entry.string("cell") ?: continue
            val sum = entry.intFlexible("value") ?: continue
            val listed = entry.strings("cells").map { canonical(it) }
            val cells = listed.ifEmpty { diagonalFrom(anchor, direction, size) }
            if (cells.isEmpty()) continue
            clues += LittleKillerClueSpec(cells, sum, direction, canonical(anchor))
            val placed = outsideOf(anchor, size)
            val (side, index) = placed ?: outsideFromDiagonal(cells.first(), direction, size)
            features += OutsideFeature(next("outside"), side, index, sum.toString(), "little-killer", direction, cells.first())
        }
        if (clues.isNotEmpty()) constraints += LittleKillerSpec(clues = clues)
    }

    private fun importQuadruples(
        root: JsonObject,
        features: MutableList<Feature>,
        constraints: MutableList<ConstraintSpec>,
        next: (String) -> String,
        enabled: Boolean,
    ) {
        if (!enabled) return
        val clues = root["quadruple"].objects().mapNotNull { entry ->
            val cells = entry.strings("cells").map { canonical(it) }
            val values = entry.ints("values")
            if (cells.isEmpty() || values.isEmpty()) null else QuadrupleClueSpec(cells, values)
        }
        for (clue in clues) features += CornerFeature(next("corner"), clue.cells, clue.values, "quadruple")
        if (clues.isNotEmpty()) constraints += QuadrupleSpec(clues = clues)
    }

    private fun importParity(
        root: JsonObject,
        features: MutableList<Feature>,
        constraints: MutableList<ConstraintSpec>,
        next: (String) -> String,
    ) {
        val even = root["even"].objects().mapNotNull { it.string("cell")?.let { cell -> canonical(cell) } }
        val odd = root["odd"].objects().mapNotNull { it.string("cell")?.let { cell -> canonical(cell) } }
        for (cell in even) features += CellMarkFeature(next("mark"), cell, "circle")
        for (cell in odd) features += CellMarkFeature(next("mark"), cell, "square")
        if (even.isNotEmpty() || odd.isNotEmpty()) constraints += ParitySpec(even = even, odd = odd)
    }

    private fun importMinMax(
        root: JsonObject,
        features: MutableList<Feature>,
        constraints: MutableList<ConstraintSpec>,
        next: (String) -> String,
    ) {
        val minimum = root["minimum"].objects().mapNotNull { it.string("cell")?.let { cell -> canonical(cell) } }
        val maximum = root["maximum"].objects().mapNotNull { it.string("cell")?.let { cell -> canonical(cell) } }
        for (cell in minimum) features += CellMarkFeature(next("mark"), cell, "min", text = "min")
        for (cell in maximum) features += CellMarkFeature(next("mark"), cell, "max", text = "max")
        if (minimum.isNotEmpty() || maximum.isNotEmpty()) {
            constraints += MinMaxSpec(minimum = minimum, maximum = maximum)
        }
    }

    private fun importExtraRegions(
        root: JsonObject,
        features: MutableList<Feature>,
        constraints: MutableList<ConstraintSpec>,
        next: (String) -> String,
        enabled: Boolean,
    ) {
        if (!enabled) return
        val regions = root["extraregion"].objects().map { it.strings("cells").map { cell -> canonical(cell) } }
            .filter { it.isNotEmpty() }
        for (region in regions) features += CageFeature(next("extra"), region, color = "#888888")
        if (regions.isNotEmpty()) constraints += ExtraRegionSpec(regions = regions)
    }

    private fun importClones(
        root: JsonObject,
        features: MutableList<Feature>,
        constraints: MutableList<ConstraintSpec>,
        next: (String) -> String,
        enabled: Boolean,
    ) {
        if (!enabled) return
        val pairs = root["clone"].objects().mapNotNull { entry ->
            val cells = entry.strings("cells").map { canonical(it) }
            val clones = entry.strings("cloneCells").map { canonical(it) }
            if (cells.isEmpty() || cells.size != clones.size) null else ClonePairSpec(cells, clones)
        }
        for (pair in pairs) {
            features += CageFeature(next("clone"), pair.cells, color = "#6aa84f")
            features += CageFeature(next("clone"), pair.clones, color = "#6aa84f")
        }
        if (pairs.isNotEmpty()) constraints += CloneSpec(pairs = pairs)
    }

    private fun importCosmetic(root: JsonObject, features: MutableList<Feature>, next: (String) -> String) {
        for (line in root["line"].objects()) {
            if (line.flag("isNewConstraint")) continue
            val strokes = readLines(line["lines"]).map { it.map { cell -> canonical(cell) } }
            val color = line.string("outlineC")
            for (stroke in strokes) features += LineFeature(next("line"), stroke, "plain", color)
        }
        for (shape in root["circle"].objects()) {
            features += ShapeFeature(
                next("shape"),
                "circle",
                shape.strings("cells").map { canonical(it) },
                shape.string("value"),
                shape.string("baseC"),
                shape.string("outlineC"),
            )
        }
        val rectangleShades = linkedMapOf<String, MutableList<String>>()
        for (shape in root["rectangle"].objects()) {
            val cells = shape.strings("cells").map { canonical(it) }
            val text = shape.string("value")
            val fill = shape.string("baseC")
            if (text.isNullOrBlank() && !fill.isNullOrBlank() && cells.isNotEmpty()) {
                rectangleShades.getOrPut(fill) { mutableListOf() } += cells
            } else {
                features += ShapeFeature(
                    next("shape"),
                    "rectangle",
                    cells,
                    text,
                    fill,
                    shape.string("outlineC"),
                )
            }
        }
        for ((fill, cells) in rectangleShades) {
            features += CellShadeFeature(next("shade"), cells.distinct(), fill)
        }
        for (text in root["text"].objects()) {
            val value = text.string("value") ?: continue
            val cell = text.strings("cells").firstOrNull()?.let { canonical(it) }
            features += LabelFeature(next("label"), value, cell, text.string("fontC"))
        }
    }
}

private object SudokuPadNative {
    fun import(root: JsonObject): ImportResult {
        val warnings = mutableListOf("Imported from a SudokuPad cells object. Only cells, regions, cages, lines, and arrows are mapped.")
        val cellElements = root["cells"]?.jsonArray ?: throw ImportException("SudokuPad puzzle is missing cells.")
        val metadata = root["metadata"] as? JsonObject
        val size = root.int("size") ?: kotlin.math.sqrt(cellElements.size.toDouble()).toInt()
        if (size * size != cellElements.size) {
            throw ImportException("SudokuPad cells length ${cellElements.size} is not a square grid.")
        }
        val givens = linkedMapOf<String, Int>()
        val entered = linkedMapOf<String, Int>()
        val regionOf = IntArray(cellElements.size) { -1 }
        cellElements.forEachIndexed { index, element ->
            val at = address(index, size)
            when (element) {
                is JsonPrimitive -> {
                    val digit = element.content.toIntOrNull()
                    if (digit != null && digit != 0) givens[at] = digit
                }
                is JsonObject -> {
                    val digit = element.int("value")
                    val given = (element["given"] as? JsonPrimitive)?.booleanOrNull
                    if (digit != null && digit != 0) {
                        if (given == false) entered[at] = digit else givens[at] = digit
                    }
                    element.int("region")?.let { regionOf[index] = it }
                }
                else -> Unit
            }
        }
        val features = mutableListOf<Feature>()
        val constraints = mutableListOf<ConstraintSpec>(RowsSpec(), ColumnsSpec())
        val groups = regionOf.withIndex().filter { it.value >= 0 }.groupBy({ it.value }, { it.index })
        val box = if (groups.isEmpty()) {
            constraints += BoxesSpec()
            Grid.classicBox(size)
        } else {
            constraints += RegionsSpec()
            null
        }
        val regions = if (groups.isEmpty()) {
            null
        } else {
            groups.toSortedMap().values.map { cells -> cells.map { address(it, size) } }
        }
        var ids = 0
        fun next(prefix: String) = "sp-$prefix-${ids++}"
        val cages = (root["cages"] ?: root["killercage"]).objects().mapNotNull { cage ->
            val cells = (cage.strings("cells").ifEmpty { cage.strings("way") }).map { canonical(it) }
            if (cells.size < 2) return@mapNotNull null
            val sum = cage.intFlexible("value")
            features += CageFeature(next("cage"), cells, sum, cage.string("color") ?: cage.string("outlineC"))
            CageSpec(cells, sum)
        }
        if (cages.isNotEmpty()) constraints += KillerSpec(cages = cages)
        val lines = (root["lines"] as? JsonArray)?.mapNotNull { element ->
            val objectLine = element as? JsonObject ?: return@mapNotNull null
            val cells = objectLine.strings("cells").ifEmpty { objectLine.strings("way") }.map { canonical(it) }
            if (cells.size < 2) null else cells to (objectLine.string("color") ?: "#888888")
        }.orEmpty()
        for ((cells, color) in lines) features += LineFeature(next("line"), cells, "plain", color)
        val arrows = root["arrows"].objects().mapNotNull { arrow ->
            val bulb = arrow.strings("cells").map { canonical(it) }
            val shafts = readLines(arrow["lines"]).ifEmpty { listOf(arrow.strings("way")) }
                .map { it.map { cell -> canonical(cell) } }
                .filter { it.isNotEmpty() }
            if (bulb.isEmpty()) null else ArrowSpec(bulb, shafts)
        }
        for (arrow in arrows) features += ArrowFeature(next("arrow"), arrow.bulb, arrow.lines)
        if (arrows.isNotEmpty()) constraints += ArrowsSpec(arrows = arrows)
        if (lines.isNotEmpty()) {
            warnings += "SudokuPad lines were drawn but not given a rule. Add a constraint if they are thermos, whispers, or similar."
        }
        val title = metadata?.string("title") ?: root.string("title") ?: "SudokuPad puzzle"
        val puzzle = Puzzle(
            id = "sudokupad-${title.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-')}",
            title = title,
            author = metadata?.string("author") ?: root.string("author"),
            rules = cleanRules(metadata?.string("rules") ?: root.string("rules")),
            rows = size,
            cols = size,
            digits = (1..size).toList(),
            boxRows = box?.first,
            boxCols = box?.second,
            regions = regions,
            givens = givens,
            entered = entered,
            features = features,
            constraints = constraints,
            notes = warnings,
        )
        return ImportResult(puzzle, warnings)
    }
}

private fun readLines(element: JsonElement?): List<List<String>> {
    val array = element as? JsonArray ?: return emptyList()
    if (array.isEmpty()) return emptyList()
    if (array.first() is JsonArray) {
        return array.mapNotNull { row ->
            val cells = (row as? JsonArray)?.mapNotNull { it.jsonPrimitive.contentOrNull } ?: return@mapNotNull null
            cells.takeIf { it.isNotEmpty() }
        }
    }
    if (array.first() is JsonObject && (array.first() as JsonObject)["lines"] != null) {
        return array.flatMap { readLines((it as? JsonObject)?.get("lines")) }
    }
    if (array.first() is JsonObject && ((array.first() as JsonObject)["cells"] != null || (array.first() as JsonObject)["way"] != null)) {
        return array.mapNotNull { element ->
            val objectLine = element as? JsonObject ?: return@mapNotNull null
            val cells = objectLine.strings("cells").ifEmpty { objectLine.strings("way") }
            cells.takeIf { it.isNotEmpty() }
        }
    }
    if (array.first() is JsonPrimitive) {
        val cells = array.mapNotNull { it.jsonPrimitive.contentOrNull }
        return if (cells.isEmpty()) emptyList() else listOf(cells)
    }
    return emptyList()
}

private fun outsideOf(cell: String, size: Int): Pair<String, Int>? {
    val parsed = CellRef.parse(cell)
    return when {
        parsed.row == -1 && parsed.col in 0 until size -> "top" to parsed.col
        parsed.row == size && parsed.col in 0 until size -> "bottom" to parsed.col
        parsed.col == -1 && parsed.row in 0 until size -> "left" to parsed.row
        parsed.col == size && parsed.row in 0 until size -> "right" to parsed.row
        else -> null
    }
}

private fun diagonalFrom(anchor: String, direction: String, size: Int): List<String> {
    val start = CellRef.parse(anchor)
    val (dr, dc) = step(direction)
    var row = start.row
    var col = start.col
    if (row !in 0 until size || col !in 0 until size) {
        row += dr
        col += dc
    }
    val cells = mutableListOf<String>()
    while (row in 0 until size && col in 0 until size) {
        cells += CellRef(row, col).toAddress()
        row += dr
        col += dc
    }
    return cells
}

private fun outsideFromDiagonal(first: String, direction: String, size: Int): Pair<String, Int> {
    val cell = CellRef.parse(first)
    return when (direction) {
        "DR" -> if (cell.row == 0) "top" to cell.col else "left" to cell.row
        "DL" -> if (cell.row == 0) "top" to cell.col else "right" to cell.row
        "UR" -> if (cell.row == size - 1) "bottom" to cell.col else "left" to cell.row
        else -> if (cell.row == size - 1) "bottom" to cell.col else "right" to cell.row
    }
}

private fun step(direction: String): Pair<Int, Int> = when (direction) {
    "DR" -> 1 to 1
    "DL" -> 1 to -1
    "UR" -> -1 to 1
    "UL" -> -1 to -1
    else -> 1 to 1
}

private fun address(index: Int, cols: Int): String = CellRef(index / cols, index % cols).toAddress()

private fun canonical(cell: String): String = CellRef.parse(cell).toAddress()

internal fun cleanRules(text: String?): String? {
    if (text.isNullOrBlank()) return null
    return text
        .replace(Regex("(?i)<br\\s*/?>"), "\n")
        .replace(Regex("<[^>]+>"), "")
        .replace("&nbsp;", " ")
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .trim()
}

private fun stringSet(element: JsonElement?): Set<String> =
    (element as? JsonArray)?.mapNotNull { it.jsonPrimitive.contentOrNull?.lowercase() }?.toSet().orEmpty()

internal fun JsonElement?.objects(): List<JsonObject> =
    (this as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty()

internal fun JsonObject.string(key: String): String? =
    (this[key] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }

private fun JsonObject.int(key: String): Int? = (this[key] as? JsonPrimitive)?.intOrNull

internal fun JsonObject.intFlexible(key: String): Int? {
    val primitive = this[key] as? JsonPrimitive ?: return null
    primitive.intOrNull?.let { return it }
    return primitive.content.trim().toIntOrNull()
}

/** True means every digit. A number or a list of numbers restricts the rule to those digits. Missing key is null. */
internal fun JsonObject.digitRestriction(vararg keys: String): List<Int>? {
    val key = keys.firstOrNull { this[it] != null } ?: return null
    return when (val value = this[key]) {
        is JsonPrimitive -> when {
            value.booleanOrNull == true || value.content == "true" -> emptyList()
            value.intOrNull != null -> listOf(value.intOrNull!!)
            else -> null
        }
        is JsonArray -> value.mapNotNull { (it as? JsonPrimitive)?.intOrNull }
        else -> null
    }
}

private fun JsonObject.flag(key: String): Boolean =
    when (val value = this[key]) {
        is JsonPrimitive -> value.booleanOrNull == true || value.content == "true"
        is JsonArray -> value.isNotEmpty()
        else -> false
    }

private fun JsonObject.strings(key: String): List<String> =
    (this[key] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.orEmpty()

internal fun JsonObject.ints(key: String): List<Int> =
    (this[key] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.intOrNull }.orEmpty()

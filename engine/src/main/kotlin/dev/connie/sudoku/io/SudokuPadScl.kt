package dev.connie.sudoku.io

import dev.connie.sudoku.engine.load
import dev.connie.sudoku.grid.Grid
import dev.connie.sudoku.model.AntiKingSpec
import dev.connie.sudoku.model.AntiKnightSpec
import dev.connie.sudoku.model.ArrowFeature
import dev.connie.sudoku.model.ArrowSpec
import dev.connie.sudoku.model.ArrowsSpec
import dev.connie.sudoku.model.BetweenSpec
import dev.connie.sudoku.model.BoxesSpec
import dev.connie.sudoku.model.CageFeature
import dev.connie.sudoku.model.CageSpec
import dev.connie.sudoku.model.CellRef
import dev.connie.sudoku.model.ColumnsSpec
import dev.connie.sudoku.model.ConstraintSpec
import dev.connie.sudoku.model.DutchWhisperSpec
import dev.connie.sudoku.model.EMPTY
import dev.connie.sudoku.model.EdgeFeature
import dev.connie.sudoku.model.EntropicSpec
import dev.connie.sudoku.model.Feature
import dev.connie.sudoku.model.Fog
import dev.connie.sudoku.model.FogTrigger
import dev.connie.sudoku.model.GermanWhisperSpec
import dev.connie.sudoku.model.KillerSpec
import dev.connie.sudoku.model.KropkiSpec
import dev.connie.sudoku.model.LabelFeature
import dev.connie.sudoku.model.LineFeature
import dev.connie.sudoku.model.ModularSpec
import dev.connie.sudoku.model.OutsideFeature
import dev.connie.sudoku.model.PalindromeSpec
import dev.connie.sudoku.model.Puzzle
import dev.connie.sudoku.model.RegionSumSpec
import dev.connie.sudoku.model.RegionsSpec
import dev.connie.sudoku.model.RenbanSpec
import dev.connie.sudoku.model.RowsSpec
import dev.connie.sudoku.model.ShapeFeature
import dev.connie.sudoku.model.ThermometerSpec
import dev.connie.sudoku.model.XvSpec
import dev.connie.sudoku.model.DigitEdge
import dev.connie.sudoku.rules.ConstraintRegistry
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * SudokuPad's native puzzle, after [SclUnzip]. Drawings are always kept.
 * A rule is added only when the rules text names it and the geometry matches,
 * and it is removed again when the embedded solution would break it.
 */
object SudokuPadScl {
    fun import(root: JsonObject): ImportResult {
        val warnings = mutableListOf<String>()
        val cellRows = root["cells"] as? JsonArray
            ?: throw ImportException("SudokuPad puzzle is missing cells.")
        if (cellRows.isEmpty() || cellRows.first() !is JsonArray) {
            throw ImportException("SudokuPad cells are not a grid.")
        }
        val rows = cellRows.size
        val cols = cellRows.maxOf { (it as JsonArray).size }
        val regions = readRegions(root["regions"])
        val meta = root["metadata"] as? JsonObject
        val cageNotes = readCageNotes(root["cages"])
        val title = firstText(meta?.string("title"), cageNotes.title, root.string("title")) ?: "SudokuPad puzzle"
        val author = firstText(meta?.string("author"), cageNotes.author, root.string("author"))
        val rules = cleanRules(firstText(meta?.string("rules"), cageNotes.rules, root.string("rules")))
        val hints = RuleHints(rules.orEmpty())
        val digits = inferDigits(rows, cols, regions)
        val solution = parseSolution(
            meta?.string("solution") ?: cageNotes.solution ?: root.string("solution"),
            rows * cols,
            digits.toSet(),
        )
        val address = { row: Int, col: Int -> CellRef(row, col).toAddress() }
        val features = mutableListOf<Feature>()
        val constraints = mutableListOf<ConstraintSpec>()
        var ids = 0
        fun next(prefix: String) = "$prefix-${ids++}"

        val covered = regions.flatten().map { it.first * cols + it.second }.toSet()
        val full = regions.isNotEmpty() && covered.size == rows * cols && covered.size == regions.sumOf { it.size }
        val classic = full && regularBoxes(regions, rows, cols)
        val standardBox = if (rows == cols) Grid.classicBox(rows) else null
        val regionAddresses = if (!classic && regions.isNotEmpty()) {
            regions.map { group -> group.map { (row, col) -> address(row, col) } }
        } else {
            null
        }
        if (root.bool("norowcol") != true) {
            when {
                classic || (regions.isEmpty() && standardBox != null) -> {
                    constraints += RowsSpec()
                    constraints += ColumnsSpec()
                    constraints += BoxesSpec()
                }
                full -> {
                    constraints += RowsSpec()
                    constraints += ColumnsSpec()
                    constraints += RegionsSpec()
                }
                regions.isNotEmpty() -> {
                    constraints += RegionsSpec()
                    warnings += "Regions cover ${covered.size} of ${rows * cols} cells, so rows and columns were not added."
                }
                else -> {
                    constraints += RowsSpec()
                    constraints += ColumnsSpec()
                }
            }
        }

        val givens = linkedMapOf<String, Int>()
        val centers = linkedMapOf<String, List<Int>>()
        cellRows.forEachIndexed { row, element ->
            val line = element as? JsonArray ?: return@forEachIndexed
            line.forEachIndexed { col, cellElement ->
                val cell = cellElement as? JsonObject ?: return@forEachIndexed
                val at = address(row, col)
                val value = cell.intFlexible("value")
                if (value != null && value in digits) givens[at] = value
                val marks = cell.ints("pencilMarks").ifEmpty { cell.ints("centerPencilMarks") }
                if (marks.isNotEmpty()) centers[at] = marks.filter { it in digits }
            }
        }

        val shapes = readShapes(root["underlays"]) + readShapes(root["overlays"])
        val underlays = readShapes(root["underlays"])
        val overlays = readShapes(root["overlays"])
        val kropkiWhite = mutableListOf<DigitEdge>()
        val kropkiBlack = mutableListOf<DigitEdge>()
        val xvX = mutableListOf<List<String>>()
        val xvV = mutableListOf<List<String>>()
        for (shape in underlays + overlays) {
            val drawn = drawShape(shape, rows, cols, ::next, kropkiWhite, kropkiBlack, xvX, xvV)
            if (drawn != null) features += drawn
        }
        if ((kropkiWhite.isNotEmpty() || kropkiBlack.isNotEmpty()) && hints.kropki) {
            constraints += KropkiSpec(
                white = kropkiWhite,
                black = kropkiBlack,
                negativeWhite = hints.kropkiNegative,
                negativeBlack = hints.kropkiNegative,
            )
        }
        if ((xvV.isNotEmpty() && hints.vSum) || (xvX.isNotEmpty() && hints.xSum)) {
            constraints += XvSpec(
                x = if (hints.xSum) xvX else emptyList(),
                v = if (hints.vSum) xvV else emptyList(),
            )
        }

        val lines = readLines(root["lines"], rows, cols)
        val thermoLines = mutableListOf<List<String>>()
        val germanLines = mutableListOf<List<String>>()
        val dutchLines = mutableListOf<List<String>>()
        val renbanLines = mutableListOf<List<String>>()
        val regionSumLines = mutableListOf<List<String>>()
        val palindromeLines = mutableListOf<List<String>>()
        val betweenLines = mutableListOf<List<String>>()
        val entropicLines = mutableListOf<List<String>>()
        val modularLines = mutableListOf<List<String>>()
        val bulbs = (underlays + overlays).filter { it.rounded && it.size in 0.35..1.2 }
        for (line in lines) {
            val kind = hints.lineKind(line.color)
            val ordered = if (kind == "thermo") orderFromBulb(line.cells, bulbs) else line.cells
            val style = when (kind) {
                "thermo" -> "thermometer"
                "german", "dutch" -> "whisper"
                "renban" -> "renban"
                "region-sum" -> "region-sum"
                "palindrome" -> "palindrome"
                "between" -> "between"
                "entropic" -> "entropic"
                "modular" -> "modular"
                else -> "plain"
            }
            features += LineFeature(next("line"), ordered, style, line.color, slow = kind == "thermo" && hints.slow)
            when (kind) {
                "thermo" -> thermoLines += ordered
                "german" -> germanLines += ordered
                "dutch" -> dutchLines += ordered
                "renban" -> renbanLines += ordered
                "region-sum" -> regionSumLines += ordered
                "palindrome" -> palindromeLines += ordered
                "between" -> betweenLines += ordered
                "entropic" -> entropicLines += ordered
                "modular" -> modularLines += ordered
            }
        }
        if (thermoLines.isNotEmpty()) constraints += ThermometerSpec(lines = thermoLines, slow = hints.slow)
        if (germanLines.isNotEmpty()) constraints += GermanWhisperSpec(lines = germanLines)
        if (dutchLines.isNotEmpty()) constraints += DutchWhisperSpec(lines = dutchLines)
        if (renbanLines.isNotEmpty()) constraints += RenbanSpec(lines = renbanLines)
        if (regionSumLines.isNotEmpty()) constraints += RegionSumSpec(lines = regionSumLines)
        if (palindromeLines.isNotEmpty()) constraints += PalindromeSpec(lines = palindromeLines)
        if (betweenLines.isNotEmpty()) constraints += BetweenSpec(lines = betweenLines)
        if (entropicLines.isNotEmpty()) constraints += EntropicSpec(lines = entropicLines)
        if (modularLines.isNotEmpty()) constraints += ModularSpec(lines = modularLines)

        val arrows = readArrows(root["arrows"], rows, cols, overlays.filter { it.rounded })
        if (arrows.isNotEmpty()) {
            val specs = arrows.map { ArrowSpec(it.bulb, listOf(it.shaft)) }
            for (arrow in arrows) features += ArrowFeature(next("arrow"), arrow.bulb, listOf(arrow.shaft), arrow.color)
            if (hints.arrow) constraints += ArrowsSpec(arrows = specs)
            else warnings += "Arrows were drawn but not enforced; the rules do not describe an arrow."
        }

        val cages = mutableListOf<CageSpec>()
        for (cage in root["cages"].objects()) {
            val cells = cage.pairs("cells").map { (row, col) -> address(row, col) }
            val valueText = cage.string("value")
            val sum = cage.intFlexible("value")
            if (valueText != null && valueText.startsWith("foglight", ignoreCase = true)) continue
            if (cells.isEmpty()) continue
            if (valueText != null && sum == null && !valueText.startsWith("title:") && !valueText.startsWith("author:") && !valueText.startsWith("rules:") && !valueText.startsWith("solution:")) {
                features += LabelFeature(next("label"), valueText, cells.first())
            }
            features += CageFeature(next("cage"), cells, sum)
            if (sum != null && cells.size >= 2) cages += CageSpec(cells, sum)
        }
        if (cages.isNotEmpty()) {
            constraints += KillerSpec(cages = cages, unique = !hints.killerRepeats)
        }

        if (hints.antiKnight) constraints += AntiKnightSpec()
        if (hints.antiKing) constraints += AntiKingSpec()

        val lights = linkedSetOf<String>()
        for (pair in (root["foglight"] as? JsonArray).pairs()) lights += address(pair.first, pair.second)
        for (cage in root["cages"].objects()) {
            val value = cage.string("value") ?: continue
            if (!value.equals("foglight", ignoreCase = true) && !value.startsWith("foglight:", ignoreCase = true)) continue
            for (pair in cage.pairs("cells")) lights += address(pair.first, pair.second)
        }
        val triggers = readTriggers(root["triggereffect"])
        val fog = if (root.containsKey("foglight") || lights.isNotEmpty() || triggers.isNotEmpty()) {
            Fog(lights.toList(), triggers)
        } else {
            null
        }

        val puzzle = Puzzle(
            id = slug(root.string("id") ?: title),
            title = title,
            author = author,
            rules = rules,
            rows = rows,
            cols = cols,
            digits = digits,
            boxRows = if (classic || regions.isEmpty()) standardBox?.first else null,
            boxCols = if (classic || regions.isEmpty()) standardBox?.second else null,
            regions = regionAddresses,
            givens = givens,
            solution = solution,
            features = features,
            constraints = constraints,
            startingCenterMarks = centers,
            fog = fog,
            notes = warnings,
        ).withoutRulesTheSolutionBreaks()
        return ImportResult(puzzle, puzzle.notes)
    }
}

private data class CageNotes(val title: String?, val author: String?, val rules: String?, val solution: String?)

private fun readCageNotes(element: JsonElement?): CageNotes {
    var title: String? = null
    var author: String? = null
    var rules: String? = null
    var solution: String? = null
    for (cage in element.objects()) {
        val value = cage.string("value") ?: continue
        when {
            value.startsWith("title:", ignoreCase = true) -> title = value.substringAfter(":").trim()
            value.startsWith("author:", ignoreCase = true) -> author = value.substringAfter(":").trim()
            value.startsWith("rules:", ignoreCase = true) -> rules = value.substringAfter(":").trim()
            value.startsWith("solution:", ignoreCase = true) -> solution = value.substringAfter(":").trim()
        }
    }
    return CageNotes(title, author, rules, solution)
}

private class RuleHints(text: String) {
    private val rules = text.lowercase()
    val thermo = "thermo" in rules
    val slow = "slow thermo" in rules || "non-decreasing" in rules || "nondecreasing" in rules
    val german = "german whisper" in rules
    val dutch = "dutch whisper" in rules
    val renban = "renban" in rules
    val regionSum = "region sum" in rules
    val palindrome = "palindrome" in rules
    val between = "between line" in rules
    val entropic = "entropic" in rules
    val modular = "modular line" in rules
    val arrow = Regex("""\barrows?\b""").containsMatchIn(rules)
    val killerRepeats = Regex("""(repeat|repeats|repeated).{0,40}cage|cage.{0,40}(repeat|repeats)""").containsMatchIn(rules)
    val antiKnight = Regex("""anti-?knight|knight'?s move|knights move|knight move""").containsMatchIn(rules) &&
        "not a knight" !in rules && "no anti-knight" !in rules
    val antiKing = Regex("""anti-?king|king'?s move|kings move""").containsMatchIn(rules)
    val kropki = "kropki" in rules || "white dot" in rules || "black dot" in rules
    val kropkiNegative = "all possible dots" in rules || "all dots are given" in rules
    val vSum = Regex("""\bv\b""").containsMatchIn(rules) && ("sum to 5" in rules || "sum to five" in rules || "joined by a v" in rules)
    val xSum = "sum to 10" in rules || "sum to ten" in rules || "joined by an x" in rules || "joined by a x" in rules

    private val kinds = listOfNotNull(
        "thermo".takeIf { thermo },
        "german".takeIf { german },
        "dutch".takeIf { dutch },
        "renban".takeIf { renban },
        "region-sum".takeIf { regionSum },
        "palindrome".takeIf { palindrome },
        "between".takeIf { between },
        "entropic".takeIf { entropic },
        "modular".takeIf { modular },
    )

    fun lineKind(color: String?): String? {
        val family = colorFamily(color)
        val byColor = when (family) {
            "green" -> "german".takeIf { german }
            "grey" -> "thermo".takeIf { thermo }
            "purple" -> when {
                renban -> "renban"
                modular -> "modular"
                else -> null
            }
            "blue" -> "region-sum".takeIf { regionSum } ?: "dutch".takeIf { dutch }
            "red" -> "between".takeIf { between }
            "orange" -> "entropic".takeIf { entropic } ?: "dutch".takeIf { dutch }
            else -> null
        }
        if (byColor != null) return byColor
        if (kinds.size == 1 && (family == "grey" || family == "other")) return kinds.single()
        return null
    }
}

private data class SclShape(
    val centerRow: Double,
    val centerCol: Double,
    val width: Double,
    val height: Double,
    val rounded: Boolean,
    val fill: String?,
    val stroke: String?,
    val text: String?,
) {
    val size: Double get() = maxOf(width, height)
}

private data class SclLine(val cells: List<String>, val color: String?)

private data class SclArrow(val bulb: List<String>, val shaft: List<String>, val color: String?)

private fun readShapes(element: JsonElement?): List<SclShape> =
    element.objects().mapNotNull { shape ->
        val center = shape.doubles("center")
        if (center.size < 2) return@mapNotNull null
        SclShape(
            centerRow = center[0],
            centerCol = center[1],
            width = shape.double("width") ?: 1.0,
            height = shape.double("height") ?: 1.0,
            rounded = shape.bool("rounded") == true,
            fill = normalizeColor(shape.string("backgroundColor")),
            stroke = normalizeColor(shape.string("borderColor") ?: shape.string("stroke")),
            text = shape.string("text") ?: shape.intFlexible("text")?.toString(),
        )
    }

private fun drawShape(
    shape: SclShape,
    rows: Int,
    cols: Int,
    next: (String) -> String,
    white: MutableList<DigitEdge>,
    black: MutableList<DigitEdge>,
    xvX: MutableList<List<String>>,
    xvV: MutableList<List<String>>,
): Feature? {
    val edge = edgeBetween(shape.centerRow, shape.centerCol, rows, cols)
    val letter = shape.text?.trim()?.uppercase()
    if (edge != null && (letter == "X" || letter == "V")) {
        val kind = if (letter == "X") "xv-x" else "xv-v"
        if (letter == "X") xvX += edge else xvV += edge
        return EdgeFeature(next("edge"), edge, kind, color = shape.stroke ?: shape.fill)
    }
    if (edge != null && shape.text.isNullOrBlank() && shape.size < 0.5) {
        val blackDot = luminance(shape.fill) < 110
        val kind = if (blackDot) "kropki-black" else "kropki-white"
        val spec = DigitEdge(edge, null)
        if (blackDot) black += spec else white += spec
        return EdgeFeature(next("edge"), edge, kind, color = shape.fill)
    }
    val outside = outsideClue(shape.centerRow, shape.centerCol, rows, cols)
    if (outside != null && !shape.text.isNullOrBlank()) {
        return OutsideFeature(next("outside"), outside.first, outside.second, shape.text, "clue")
    }
    val cells = cellsInside(shape, rows, cols)
    if (cells.isEmpty()) return null
    val kind = if (shape.rounded || abs(shape.width - shape.height) < 0.15 && shape.size <= 1.3) "circle" else "rectangle"
    val feature = ShapeFeature(next("shape"), kind, cells, shape.text, shape.fill, shape.stroke)
    return feature
}

private fun readLines(element: JsonElement?, rows: Int, cols: Int): List<SclLine> =
    element.objects().mapNotNull { line ->
        val cells = cellsAlong(line.doublesList("wayPoints"), rows, cols)
        if (cells.size < 2) return@mapNotNull null
        SclLine(cells, normalizeColor(line.string("color")))
    }

private fun readArrows(element: JsonElement?, rows: Int, cols: Int, bulbs: List<SclShape>): List<SclArrow> =
    element.objects().mapNotNull { arrow ->
        val points = arrow.doublesList("wayPoints")
        if (points.size < 2) return@mapNotNull null
        val start = points.first()
        val bulb = bulbs.minByOrNull { shape ->
            val dr = shape.centerRow - start[0]
            val dc = shape.centerCol - start[1]
            dr * dr + dc * dc
        }
        val bulbCells = if (bulb != null) {
            val dr = bulb.centerRow - start[0]
            val dc = bulb.centerCol - start[1]
            if (dr * dr + dc * dc <= 1.44) cellsInside(bulb, rows, cols) else emptyList()
        } else {
            emptyList()
        }
        if (bulbCells.isEmpty()) return@mapNotNull null
        val bulbSet = bulbCells.toSet()
        val shaft = cellsAlong(points, rows, cols).filter { it !in bulbSet }
        if (shaft.isEmpty()) return@mapNotNull null
        SclArrow(bulbCells, shaft, normalizeColor(arrow.string("color")))
    }

private fun orderFromBulb(cells: List<String>, bulbs: List<SclShape>): List<String> {
    if (cells.size < 2 || bulbs.isEmpty()) return cells
    fun near(address: String): Double {
        val cell = CellRef.parse(address)
        return bulbs.minOf { shape ->
            val dr = shape.centerRow - (cell.row + 0.5)
            val dc = shape.centerCol - (cell.col + 0.5)
            dr * dr + dc * dc
        }
    }
    return if (near(cells.last()) + 0.05 < near(cells.first())) cells.asReversed() else cells
}

private fun readTriggers(element: JsonElement?): List<FogTrigger> =
    element.objects().mapNotNull { effect ->
        if (effect["effect"]?.jsonObject?.string("type") != "foglight") return@mapNotNull null
        val cells = rcList(effect["trigger"]?.jsonObject?.string("cell"))
        val reveal = rcList(effect["effect"]?.jsonObject?.string("cells"))
        if (cells.isEmpty() || reveal.isEmpty()) null else FogTrigger(cells, reveal)
    }

private fun rcList(text: String?): List<String> {
    if (text.isNullOrBlank()) return emptyList()
    return Regex("(?i)r(\\d+)c(\\d+)").findAll(text).map { match ->
        CellRef(match.groupValues[1].toInt() - 1, match.groupValues[2].toInt() - 1).toAddress()
    }.toList()
}

private fun cellsInside(shape: SclShape, rows: Int, cols: Int): List<String> {
    val found = mutableListOf<String>()
    for (row in 0 until rows) {
        for (col in 0 until cols) {
            val cr = row + 0.5
            val cc = col + 0.5
            if (abs(cr - shape.centerRow) <= shape.height / 2.0 + 0.05 &&
                abs(cc - shape.centerCol) <= shape.width / 2.0 + 0.05
            ) {
                found += CellRef(row, col).toAddress()
            }
        }
    }
    return found
}

/** Waypoints are bends. Every cell the segment crosses is part of the line. */
private fun cellsAlong(points: List<List<Double>>, rows: Int, cols: Int): List<String> {
    if (points.size < 2) return emptyList()
    val ordered = linkedSetOf<Pair<Int, Int>>()
    for (index in 0 until points.lastIndex) {
        val start = points[index]
        val end = points[index + 1]
        val span = kotlin.math.hypot(end[0] - start[0], end[1] - start[1])
        val steps = kotlin.math.max(1, (span * 12).roundToInt())
        for (step in 0..steps) {
            val t = step / steps.toDouble()
            val row = start[0] + (end[0] - start[0]) * t
            val col = start[1] + (end[1] - start[1]) * t
            if (row < 0 || col < 0 || row >= rows || col >= cols) continue
            ordered += row.toInt().coerceIn(0, rows - 1) to col.toInt().coerceIn(0, cols - 1)
        }
    }
    return ordered.map { (row, col) -> CellRef(row, col).toAddress() }
}

private fun edgeBetween(row: Double, col: Double, rows: Int, cols: Int): List<String>? {
    val rowCenter = abs(row * 2 - (row * 2).roundToInt()) < 0.25 && abs(row - row.roundToInt()) > 0.3
    val colCenter = abs(col * 2 - (col * 2).roundToInt()) < 0.25 && abs(col - col.roundToInt()) > 0.3
    val rowEdge = abs(row - row.roundToInt()) < 0.2
    val colEdge = abs(col - col.roundToInt()) < 0.2
    if (rowCenter && colEdge) {
        val r = (row - 0.5).roundToInt()
        val right = col.roundToInt()
        val left = right - 1
        if (r in 0 until rows && left in 0 until cols && right in 0 until cols) {
            return listOf(CellRef(r, left).toAddress(), CellRef(r, right).toAddress())
        }
    }
    if (colCenter && rowEdge) {
        val c = (col - 0.5).roundToInt()
        val below = row.roundToInt()
        val above = below - 1
        if (c in 0 until cols && above in 0 until rows && below in 0 until rows) {
            return listOf(CellRef(above, c).toAddress(), CellRef(below, c).toAddress())
        }
    }
    return null
}

private fun outsideClue(row: Double, col: Double, rows: Int, cols: Int): Pair<String, Int>? {
    if (row < -0.05 && col >= -0.2 && col < cols) return "top" to col.toInt().coerceIn(0, cols - 1)
    if (row > rows - 0.05 && col >= -0.2 && col < cols) return "bottom" to col.toInt().coerceIn(0, cols - 1)
    if (col < -0.05 && row >= -0.2 && row < rows) return "left" to row.toInt().coerceIn(0, rows - 1)
    if (col > cols - 0.05 && row >= -0.2 && row < rows) return "right" to row.toInt().coerceIn(0, rows - 1)
    return null
}

private fun readRegions(element: JsonElement?): List<List<Pair<Int, Int>>> =
    (element as? JsonArray)?.map { it.pairs() }.orEmpty()

private fun regularBoxes(regions: List<List<Pair<Int, Int>>>, rows: Int, cols: Int): Boolean {
    if (regions.isEmpty() || rows != cols) return regions.isEmpty()
    val box = Grid.classicBox(rows) ?: return false
    val expected = mutableSetOf<Set<Pair<Int, Int>>>()
    val boxRows = box.first
    val boxCols = box.second
    for (br in 0 until rows / boxRows) {
        for (bc in 0 until cols / boxCols) {
            val cells = mutableSetOf<Pair<Int, Int>>()
            for (r in 0 until boxRows) for (c in 0 until boxCols) cells += (br * boxRows + r) to (bc * boxCols + c)
            expected += cells
        }
    }
    return regions.map { it.toSet() }.toSet() == expected
}

private fun inferDigits(rows: Int, cols: Int, regions: List<List<Pair<Int, Int>>>): List<Int> {
    val size = regions.firstOrNull()?.size
    val n = when {
        size != null && regions.all { it.size == size } && size in 1..9 -> size
        rows == cols && rows in 1..9 -> rows
        else -> 9
    }
    return (1..n).toList()
}

private fun parseSolution(text: String?, count: Int, digits: Set<Int>): List<Int>? {
    if (text.isNullOrBlank()) return null
    val compact = text.trim()
    if (compact.length != count) return null
    return compact.map { ch ->
        when {
            ch == '.' || ch == ' ' -> EMPTY
            ch == '0' && 0 !in digits -> EMPTY
            ch.isDigit() && ch.digitToInt() in digits -> ch.digitToInt()
            else -> return null
        }
    }
}

private fun Puzzle.withoutRulesTheSolutionBreaks(): Puzzle {
    val solution = solution ?: return this
    if (solution.size != cellCount) return this
    val kept = mutableListOf<ConstraintSpec>()
    val notes = notes.toMutableList()
    for (spec in constraints) {
        if (spec is RowsSpec || spec is ColumnsSpec || spec is BoxesSpec || spec is RegionsSpec) {
            kept += spec
            continue
        }
        val conflicts = runCatching {
            copy(constraints = listOf(spec), features = emptyList(), fog = null).load().validate(solution.toIntArray())
        }
        if (conflicts.isFailure) {
            notes += "Did not enforce ${ConstraintRegistry.typeName(spec)}: ${conflicts.exceptionOrNull()?.message}"
        } else if (conflicts.getOrThrow().isEmpty()) {
            kept += spec
        } else {
            notes += "Did not enforce ${ConstraintRegistry.typeName(spec)}: the embedded solution does not satisfy it."
        }
    }
    return copy(constraints = kept, notes = notes.distinct())
}

private fun colorFamily(color: String?): String {
    val rgb = rgbOf(color) ?: return "other"
    val (red, green, blue) = rgb
    val max = maxOf(red, green, blue)
    val min = minOf(red, green, blue)
    if (max - min < 28) return "grey"
    if (green > red + 25 && green > blue + 10) return "green"
    if (blue > red + 15 && blue >= green && red < 140) return "blue"
    if (red > 160 && green < 120 && blue < 120) return "red"
    if (red > 170 && green > 90 && blue < 90) return "orange"
    if (red > 70 && blue > 70 && green < minOf(red, blue) - 10) return "purple"
    return "other"
}

private fun luminance(color: String?): Int {
    val (red, green, blue) = rgbOf(color) ?: return 255
    return (red * 3 + green * 6 + blue) / 10
}

private fun rgbOf(color: String?): Triple<Int, Int, Int>? {
    val normalized = normalizeColor(color) ?: return null
    val hex = normalized.removePrefix("#")
    if (hex.length < 6) return null
    val body = if (hex.length >= 8) hex.substring(2, 8) else hex.substring(0, 6)
    val red = body.substring(0, 2).toIntOrNull(16) ?: return null
    val green = body.substring(2, 4).toIntOrNull(16) ?: return null
    val blue = body.substring(4, 6).toIntOrNull(16) ?: return null
    return Triple(red, green, blue)
}

internal fun normalizeColor(raw: String?): String? {
    if (raw.isNullOrBlank() || raw == "none") return null
    var hex = raw.trim().removePrefix("#")
    hex = when (hex.length) {
        3 -> hex.flatMap { listOf(it, it) }.joinToString("")
        6 -> hex
        8 -> hex.substring(6, 8) + hex.substring(0, 6)
        else -> return raw
    }
    return "#$hex"
}

private fun slug(raw: String): String {
    val cleaned = raw.lowercase().replace(Regex("[^a-z0-9._-]+"), "-").trim('-')
    return cleaned.ifBlank { "sudokupad" }.take(80)
}

private fun firstText(vararg values: String?): String? = values.firstOrNull { !it.isNullOrBlank() }

private fun JsonElement?.pairs(): List<Pair<Int, Int>> =
    (this as? JsonArray)?.mapNotNull { item ->
        val pair = item as? JsonArray ?: return@mapNotNull null
        val row = pair.getOrNull(0)?.intLike() ?: return@mapNotNull null
        val col = pair.getOrNull(1)?.intLike() ?: return@mapNotNull null
        row to col
    }.orEmpty()

private fun JsonObject.pairs(key: String): List<Pair<Int, Int>> = this[key].pairs()

private fun JsonObject.doubles(key: String): List<Double> =
    (this[key] as? JsonArray)?.mapNotNull { it.doubleLike() }.orEmpty()

private fun JsonObject.doublesList(key: String): List<List<Double>> =
    (this[key] as? JsonArray)?.mapNotNull { row ->
        val values = (row as? JsonArray)?.mapNotNull { it.doubleLike() } ?: return@mapNotNull null
        values.takeIf { it.size >= 2 }
    }.orEmpty()

private fun JsonElement.intLike(): Int? = (this as? JsonPrimitive)?.intOrNull
    ?: (this as? JsonPrimitive)?.doubleOrNull?.roundToInt()

private fun JsonElement.doubleLike(): Double? = (this as? JsonPrimitive)?.doubleOrNull
    ?: (this as? JsonPrimitive)?.intOrNull?.toDouble()

private fun JsonObject.double(key: String): Double? = this[key]?.doubleLike()

private fun JsonObject.bool(key: String): Boolean? = (this[key] as? JsonPrimitive)?.booleanOrNull

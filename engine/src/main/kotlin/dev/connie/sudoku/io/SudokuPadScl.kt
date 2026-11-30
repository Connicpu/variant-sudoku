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
import dev.connie.sudoku.model.ConsecutiveSpec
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
import dev.connie.sudoku.model.ParitySpec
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
    fun import(
        root: JsonObject,
        extraTags: Set<String> = emptySet(),
        titleHint: String? = null,
    ): ImportResult {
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
        val hints = RuleHints(
            listOfNotNull(titleHint, title, rules).joinToString("\n"),
            extraTags,
        )
        val solution = parseSolution(meta?.string("solution") ?: cageNotes.solution ?: root.string("solution"), rows * cols)
        val digits = inferDigits(rows, cols, regions, solution)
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
            constraints += RowsSpec()
            constraints += ColumnsSpec()
        } else {
            warnings += "Rows and columns are not houses in this puzzle."
        }
        when {
            classic || (regions.isEmpty() && standardBox != null) -> constraints += BoxesSpec()
            regionAddresses != null -> constraints += RegionsSpec()
        }
        if (regions.isNotEmpty() && !full) {
            warnings += "Regions cover ${covered.size} of ${rows * cols} cells. Rows and columns still apply to the whole grid."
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
        val evenCells = mutableListOf<String>()
        val oddCells = mutableListOf<String>()
        for (shape in underlays + overlays) {
            val drawn = drawShape(shape, rows, cols, ::next, kropkiWhite, kropkiBlack, xvX, xvV, evenCells, oddCells)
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
        if (xvX.isNotEmpty() || xvV.isNotEmpty()) {
            if (hints.xv) {
                constraints += XvSpec(x = xvX, v = xvV, negative = hints.xvNegative)
            }
        } else if (hints.xvNegative) {
            constraints += XvSpec(negative = true)
        }
        if (hints.parity && (evenCells.isNotEmpty() || oddCells.isNotEmpty())) {
            val even = mutableListOf<String>()
            val odd = mutableListOf<String>()
            if (hints.circleEven) even += evenCells
            if (hints.circleOdd) odd += evenCells
            if (hints.squareEven) even += oddCells
            if (hints.squareOdd) odd += oddCells
            if (even.isNotEmpty() || odd.isNotEmpty()) constraints += ParitySpec(even = even, odd = odd)
        }

        val bulbs = (underlays + overlays).filter { it.rounded && it.size in 0.35..1.15 && it.text.isNullOrBlank() }
        val centerLines = readCenterLines(root["lines"], rows, cols, bulbs)
        for ((cells, color) in cosmeticLines(root["lines"], rows, cols)) {
            features += LineFeature(next("line"), cells, "plain", color)
        }
        val assignments = assignLines(centerLines, hints)
        val grouped = mutableMapOf<String, MutableList<List<String>>>()
        for (line in centerLines) {
            val kind = assignments[line]
            val style = when (kind) {
                "thermometer" -> "thermometer"
                "german-whisper", "dutch-whisper" -> "whisper"
                "renban" -> "renban"
                "region-sum" -> "region-sum"
                "palindrome" -> "palindrome"
                "between" -> "between"
                "entropic" -> "entropic"
                "modular" -> "modular"
                else -> "plain"
            }
            features += LineFeature(next("line"), line.cells, style, line.color, slow = kind == "thermometer" && hints.slow)
            if (kind != null) grouped.getOrPut(kind) { mutableListOf() } += line.cells
        }
        grouped["thermometer"]?.let { constraints += ThermometerSpec(lines = it, slow = hints.slow) }
        grouped["german-whisper"]?.let { constraints += GermanWhisperSpec(lines = it) }
        grouped["dutch-whisper"]?.let { constraints += DutchWhisperSpec(lines = it) }
        grouped["renban"]?.let { constraints += RenbanSpec(lines = it) }
        grouped["region-sum"]?.let { constraints += RegionSumSpec(lines = it) }
        grouped["palindrome"]?.let { constraints += PalindromeSpec(lines = it) }
        grouped["between"]?.let { constraints += BetweenSpec(lines = it) }
        grouped["entropic"]?.let { constraints += EntropicSpec(lines = it) }
        grouped["modular"]?.let { constraints += ModularSpec(lines = it) }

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
        if (cages.isNotEmpty() && (hints.killer || cages.any { it.sum != null })) {
            constraints += KillerSpec(cages = cages, unique = !hints.killerRepeats)
        } else if (cages.isNotEmpty()) {
            warnings += "Cages are drawn but not enforced."
        }

        if (hints.antiKnight) constraints += AntiKnightSpec()
        if (hints.antiKing) constraints += AntiKingSpec()
        if (hints.nonconsecutive) constraints += ConsecutiveSpec(negative = true)

        val lights = linkedSetOf<String>()
        var hasFog = false
        fun addLight(row: Int, col: Int) {
            if (row in 0 until rows && col in 0 until cols) lights += address(row, col)
        }
        val fogArray = root["foglight"] as? JsonArray
        if (fogArray != null || root.containsKey("foglight")) hasFog = true
        for (pair in fogArray.pairs()) addLight(pair.first, pair.second)
        fogArray?.forEach { element ->
            val text = (element as? JsonPrimitive)?.contentOrNull ?: return@forEach
            for (pair in parseCellList(text)) addLight(pair.first, pair.second)
        }
        meta?.string("foglight")?.let { text ->
            hasFog = true
            for (pair in parseCellList(text)) addLight(pair.first, pair.second)
        }
        for (cage in root["cages"].objects()) {
            val value = cage.string("value") ?: continue
            if (!value.equals("foglight", ignoreCase = true) && !value.startsWith("foglight:", ignoreCase = true)) continue
            hasFog = true
            for (pair in cage.pairs("cells")) addLight(pair.first, pair.second)
            for (pair in parseCellList(value.substringAfter(":"))) addLight(pair.first, pair.second)
        }
        val triggers = readFogTriggers(root["triggereffect"])
        if (triggers.isNotEmpty()) hasFog = true
        val fog = if (hasFog) Fog(lights.toList(), triggers) else null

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

private class RuleHints(text: String, rawTags: Set<String> = emptySet()) {
    private val rules = text.lowercase()
    private val tags = rawTags.map { it.lowercase() }.toSet()

    private fun tagged(vararg names: String) = names.any { it in tags }

    val thermo = "thermo" in rules || tagged("thermo", "thermometer")
    val slow = "slow thermo" in rules || "non-decreasing" in rules || "nondecreasing" in rules
    val german = "german whisper" in rules || "difference of at least 5" in rules || "differ by at least 5" in rules || tagged("german-whispers", "german-whisper")
    val dutch = "dutch whisper" in rules || "difference of at least 4" in rules || "differ by at least 4" in rules || tagged("dutch-whispers", "dutch-whisper")
    val renban = "renban" in rules || tagged("renban")
    val regionSum = "region sum" in rules || tagged("region-sum")
    val palindrome = "palindrome" in rules || tagged("palindrome")
    val between = Regex("""between line|between the (two )?circles|between its (two )?circles|strictly between""").containsMatchIn(rules) || tagged("between-line", "between-lines")
    val entropic = "entropic" in rules || tagged("entropic")
    val modular = "modular line" in rules || tagged("modular")
    val arrow = Regex("""\barrows?\b""").containsMatchIn(rules) || tagged("arrow")
    val killer = Regex("""\bcages?\b|\bkiller\b""").containsMatchIn(rules) || tagged("killer")
    val killerRepeats = Regex("""digits (can|may) repeat (with)?in (a |the )?cage|digits can repeat within""").containsMatchIn(rules)
    val antiKnight = (
        tagged("anti-knight") || tagged("miracle") ||
            Regex("""anti-?knight|knight'?s move""").containsMatchIn(rules)
        ) && "not a knight" !in rules && "no anti-knight" !in rules
    val antiKing = tagged("anti-king") || tagged("miracle") || Regex("""anti-?king|king'?s move""").containsMatchIn(rules)
    val kropki = tagged("kropki") || "kropki" in rules || "white dot" in rules || "black dot" in rules || Regex("""\bdots?\b""").containsMatchIn(rules)
    val kropkiNegative = ("all possible dots" in rules || "all dots are given" in rules || "every dot is given" in rules) && "not all" !in rules
    val xv = tagged("xv") || Regex("""\bx\b|\bv\b""").containsMatchIn(rules)
    val xvNegative = Regex("""no (domino|two orthogonally adjacent cells)[^.]*sum(ming)? to (5 or 10|10 or 5)|all (possible )?(x|v|xv)[^.]*(shown|given)""").containsMatchIn(rules) && "not all" !in rules
    val nonconsecutive = tagged("nonconsecutive", "miracle") || Regex("""orthogonally adjacent cells (cannot|may not|must not) contain consecutive""").containsMatchIn(rules)
    val circleEven = Regex("""circle[^.]*\beven|\beven[^.]*circle""").containsMatchIn(rules)
    val circleOdd = Regex("""circle[^.]*\bodd|\bodd[^.]*circle""").containsMatchIn(rules)
    val squareEven = Regex("""square[^.]*\beven|\beven[^.]*square""").containsMatchIn(rules)
    val squareOdd = Regex("""square[^.]*\bodd|\bodd[^.]*square""").containsMatchIn(rules)
    val parity = (circleEven && !circleOdd) || (circleOdd && !circleEven) || (squareEven && !squareOdd) || (squareOdd && !squareEven) || tagged("odd-even", "parity")

    val lineTypes: List<String> = listOfNotNull(
        "german-whispers".takeIf { german },
        "dutch-whispers".takeIf { dutch },
        "renban".takeIf { renban },
        "region-sum".takeIf { regionSum },
        "palindrome".takeIf { palindrome },
        "between-lines".takeIf { between },
        "entropic".takeIf { entropic },
        "modular".takeIf { modular },
    )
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
    evenCells: MutableList<String>,
    oddCells: MutableList<String>,
): Feature? {
    val edge = edgeBetween(shape.centerRow, shape.centerCol, rows, cols)
    val letter = shape.text?.trim()?.uppercase()
    if (edge != null && (letter == "X" || letter == "V")) {
        val kind = if (letter == "X") "xv-x" else "xv-v"
        if (letter == "X") xvX += edge else xvV += edge
        return EdgeFeature(next("edge"), edge, kind, color = shape.stroke ?: shape.fill)
    }
    if (!shape.text.isNullOrBlank() && edge == null) {
        val row = kotlin.math.floor(shape.centerRow).toInt()
        val col = kotlin.math.floor(shape.centerCol).toInt()
        if (row in 0 until rows && col in 0 until cols) {
            return LabelFeature(next("label"), shape.text.trim(), CellRef(row, col).toAddress(), shape.stroke ?: shape.fill)
        }
    }
    if (edge != null && shape.text.isNullOrBlank() && shape.size < 0.5 && shape.rounded && colorFamily(shape.fill) == "grey") {
        val light = luminance(shape.fill) / 255.0
        val spec = DigitEdge(edge, null)
        return if (light > 0.85) {
            white += spec
            EdgeFeature(next("edge"), edge, "kropki-white", color = shape.fill)
        } else if (light < 0.3) {
            black += spec
            EdgeFeature(next("edge"), edge, "kropki-black", color = shape.fill)
        } else {
            null
        }
    }
    val outside = outsideClue(shape.centerRow, shape.centerCol, rows, cols)
    if (outside != null && !shape.text.isNullOrBlank()) {
        return OutsideFeature(next("outside"), outside.first, outside.second, shape.text, "clue")
    }
    val half = isHalf(shape.centerRow) && isHalf(shape.centerCol)
    if (shape.text.isNullOrBlank() && half && shape.size in 0.4..0.95) {
        val row = kotlin.math.floor(shape.centerRow).toInt()
        val col = kotlin.math.floor(shape.centerCol).toInt()
        if (row in 0 until rows && col in 0 until cols) {
            val at = CellRef(row, col).toAddress()
            if (shape.rounded) evenCells += at else oddCells += at
        }
    }
    val cells = cellsInside(shape, rows, cols)
    if (cells.isEmpty()) return null
    val kind = if (shape.rounded || abs(shape.width - shape.height) < 0.15 && shape.size <= 1.3) "circle" else "rectangle"
    return ShapeFeature(next("shape"), kind, cells, shape.text, shape.fill, shape.stroke)
}

private data class CenterLine(
    val cells: List<String>,
    val color: String?,
    val family: String,
    val startBulb: Boolean,
    val endBulb: Boolean,
)

private fun readCenterLines(element: JsonElement?, rows: Int, cols: Int, bulbs: List<SclShape>): List<CenterLine> =
    element.objects().mapNotNull { line ->
        val points = line.doublesList("wayPoints")
        if (points.size < 2) return@mapNotNull null
        val centred = points.all { isHalf(it[0]) && isHalf(it[1]) }
        val inside = points.all { point ->
            val row = kotlin.math.floor(point[0]).toInt()
            val col = kotlin.math.floor(point[1]).toInt()
            row in 0 until rows && col in 0 until cols
        }
        if (!centred || !inside) return@mapNotNull null
        var cells = cellsAlong(points, rows, cols)
        if (cells.size < 2) return@mapNotNull null
        val start = bulbNear(points.first(), bulbs)
        val end = bulbNear(points.last(), bulbs)
        if (end && !start) cells = cells.asReversed()
        val color = normalizeColor(line.string("color"))
        CenterLine(cells, color, colorFamily(color), startBulb = start || end, endBulb = start && end)
    }

private fun cosmeticLines(element: JsonElement?, rows: Int, cols: Int): List<Pair<List<String>, String?>> =
    element.objects().mapNotNull { line ->
        val points = line.doublesList("wayPoints")
        if (points.size < 2) return@mapNotNull null
        val centred = points.all { isHalf(it[0]) && isHalf(it[1]) }
        val inside = points.all { point ->
            val row = kotlin.math.floor(point[0]).toInt()
            val col = kotlin.math.floor(point[1]).toInt()
            row in 0 until rows && col in 0 until cols
        }
        if (centred && inside) return@mapNotNull null
        val cells = cellsAlong(points, rows, cols)
        if (cells.size < 2) null else cells to normalizeColor(line.string("color"))
    }

private fun assignLines(lines: List<CenterLine>, hints: RuleHints): Map<CenterLine, String> {
    val assigned = mutableMapOf<CenterLine, String>()
    for (line in lines) {
        if (hints.between && line.startBulb && line.endBulb) {
            assigned[line] = "between"
            continue
        }
        if ((hints.thermo || line.family == "grey") && line.startBulb && !line.endBulb) {
            assigned[line] = "thermometer"
        }
    }
    val rest = lines.filter { it !in assigned }
    val restTypes = hints.lineTypes.filter { it != "between-lines" }
    val groups = rest.groupBy { it.color ?: "" }
    val preference = mapOf(
        "green" to listOf("german-whispers", "dutch-whispers"),
        "purple" to listOf("renban", "modular"),
        "red" to listOf("renban"),
        "blue" to listOf("region-sum", "modular", "dutch-whispers"),
        "grey" to listOf("palindrome"),
        "orange" to listOf("dutch-whispers", "entropic", "modular"),
        "yellow" to listOf("dutch-whispers", "entropic"),
    )
    val names = mapOf(
        "german-whispers" to "german-whisper",
        "dutch-whispers" to "dutch-whisper",
        "renban" to "renban",
        "region-sum" to "region-sum",
        "palindrome" to "palindrome",
        "entropic" to "entropic",
        "modular" to "modular",
    )
    for ((color, group) in groups) {
        val family = colorFamily(color)
        val preferred = preference[family].orEmpty()
        val type = when {
            restTypes.size == 1 && (groups.size == 1 || restTypes[0] in preferred) -> restTypes[0]
            else -> preferred.filter { it in restTypes }.singleOrNull()
        } ?: continue
        val kind = names[type] ?: continue
        for (line in group) assigned[line] = kind
    }
    return assigned
}

private fun bulbNear(point: List<Double>, bulbs: List<SclShape>): Boolean {
    val row = kotlin.math.floor(point[0]) + 0.5
    val col = kotlin.math.floor(point[1]) + 0.5
    return bulbs.any { shape ->
        abs(shape.centerRow - row) < 0.26 && abs(shape.centerCol - col) < 0.26 && shape.size >= 0.45
    }
}

private fun isHalf(value: Double) = abs(value - kotlin.math.floor(value) - 0.5) < 1e-4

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

internal fun readFogTriggers(element: JsonElement?): List<FogTrigger> =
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

/** Waypoints are bends. Orthogonal and diagonal gaps are filled in. */
private fun cellsAlong(points: List<List<Double>>, rows: Int, cols: Int): List<String> {
    if (points.isEmpty()) return emptyList()
    val ordered = mutableListOf<Pair<Int, Int>>()
    fun push(row: Int, col: Int) {
        if (row !in 0 until rows || col !in 0 until cols) return
        val cell = row to col
        if (ordered.lastOrNull() != cell) ordered += cell
    }
    points.forEachIndexed { index, point ->
        val row = kotlin.math.floor(point[0]).toInt()
        val col = kotlin.math.floor(point[1]).toInt()
        if (index > 0) {
            val previous = points[index - 1]
            val previousRow = kotlin.math.floor(previous[0]).toInt()
            val previousCol = kotlin.math.floor(previous[1]).toInt()
            val rowStep = (row - previousRow).coerceIn(-1, 1)
            val colStep = (col - previousCol).coerceIn(-1, 1)
            val span = maxOf(abs(row - previousRow), abs(col - previousCol))
            val straight = abs(row - previousRow) == abs(col - previousCol) || row == previousRow || col == previousCol
            if (straight) {
                for (step in 1 until span) push(previousRow + rowStep * step, previousCol + colStep * step)
            }
        }
        push(row, col)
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

private fun inferDigits(
    rows: Int,
    cols: Int,
    regions: List<List<Pair<Int, Int>>>,
    solution: List<Int>?,
): List<Int> {
    val used = solution?.filter { it != EMPTY }?.distinct()?.sorted().orEmpty()
    if (used.isNotEmpty()) return used
    val size = regions.firstOrNull()?.size
    val n = when {
        size != null && regions.all { it.size == size } && size in 1..9 -> size
        rows == cols && rows in 1..12 -> rows
        else -> 9
    }
    return (1..n).toList()
}

private fun parseSolution(text: String?, count: Int): List<Int>? {
    if (text.isNullOrBlank()) return null
    val compact = text.trim()
    if (compact.length != count) return null
    return compact.map { ch ->
        when {
            ch.isDigit() -> ch.digitToInt()
            ch == '.' || ch == ' ' -> EMPTY
            else -> return null
        }
    }
}

private fun Puzzle.withoutRulesTheSolutionBreaks(): Puzzle {
    val solution = solution ?: return this
    if (solution.size != cellCount) return this
    val kept = mutableListOf<ConstraintSpec>()
    val notes = notes.toMutableList()
    fun holds(spec: ConstraintSpec): Boolean {
        val conflicts = runCatching {
            copy(constraints = listOf(spec), features = emptyList(), fog = null).load().validate(solution.toIntArray())
        }
        return conflicts.getOrNull()?.isEmpty() == true
    }
    fun drop(spec: ConstraintSpec) {
        notes += "Did not enforce ${ConstraintRegistry.typeName(spec)}: the embedded solution does not satisfy it."
    }
    for (spec in constraints) {
        when (spec) {
            is ThermometerSpec -> {
                val ok = spec.lines.filter { holds(spec.copy(lines = listOf(it))) }
                if (ok.size < spec.lines.size) drop(spec)
                if (ok.isNotEmpty()) kept += spec.copy(lines = ok)
            }
            is GermanWhisperSpec -> {
                val ok = spec.lines.filter { holds(spec.copy(lines = listOf(it))) }
                if (ok.size < spec.lines.size) drop(spec)
                if (ok.isNotEmpty()) kept += spec.copy(lines = ok)
            }
            is DutchWhisperSpec -> {
                val ok = spec.lines.filter { holds(spec.copy(lines = listOf(it))) }
                if (ok.size < spec.lines.size) drop(spec)
                if (ok.isNotEmpty()) kept += spec.copy(lines = ok)
            }
            is RenbanSpec -> {
                val ok = spec.lines.filter { holds(spec.copy(lines = listOf(it))) }
                if (ok.size < spec.lines.size) drop(spec)
                if (ok.isNotEmpty()) kept += spec.copy(lines = ok)
            }
            is RegionSumSpec -> {
                val ok = spec.lines.filter { holds(spec.copy(lines = listOf(it))) }
                if (ok.size < spec.lines.size) drop(spec)
                if (ok.isNotEmpty()) kept += spec.copy(lines = ok)
            }
            is PalindromeSpec -> {
                val ok = spec.lines.filter { holds(spec.copy(lines = listOf(it))) }
                if (ok.size < spec.lines.size) drop(spec)
                if (ok.isNotEmpty()) kept += spec.copy(lines = ok)
            }
            is BetweenSpec -> {
                val ok = spec.lines.filter { holds(spec.copy(lines = listOf(it))) }
                if (ok.size < spec.lines.size) drop(spec)
                if (ok.isNotEmpty()) kept += spec.copy(lines = ok)
            }
            is EntropicSpec -> {
                val ok = spec.lines.filter { holds(spec.copy(lines = listOf(it))) }
                if (ok.size < spec.lines.size) drop(spec)
                if (ok.isNotEmpty()) kept += spec.copy(lines = ok)
            }
            is ModularSpec -> {
                val ok = spec.lines.filter { holds(spec.copy(lines = listOf(it))) }
                if (ok.size < spec.lines.size) drop(spec)
                if (ok.isNotEmpty()) kept += spec.copy(lines = ok)
            }
            is ArrowsSpec -> {
                val ok = spec.arrows.filter { holds(ArrowsSpec(arrows = listOf(it))) }
                if (ok.size < spec.arrows.size) drop(spec)
                if (ok.isNotEmpty()) kept += spec.copy(arrows = ok)
            }
            is KillerSpec -> {
                val ok = spec.cages.filter { holds(KillerSpec(cages = listOf(it), unique = spec.unique)) }
                if (ok.size < spec.cages.size) drop(spec)
                if (ok.isNotEmpty()) kept += spec.copy(cages = ok)
            }
            else -> if (holds(spec)) kept += spec else drop(spec)
        }
    }
    return copy(constraints = kept, notes = notes.distinct())
}

private fun parseCellList(text: String): List<Pair<Int, Int>> =
    Regex("(?i)r(-?\\d+)c(-?\\d+)").findAll(text).map { match ->
        match.groupValues[1].toInt() - 1 to match.groupValues[2].toInt() - 1
    }.toList()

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

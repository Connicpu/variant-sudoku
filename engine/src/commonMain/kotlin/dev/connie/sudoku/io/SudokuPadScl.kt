package dev.connie.sudoku.io

import dev.connie.sudoku.engine.load
import dev.connie.sudoku.grid.Grid
import dev.connie.sudoku.model.AntiBishopSpec
import dev.connie.sudoku.model.NegativeSumSpec
import dev.connie.sudoku.model.AntiKingSpec
import dev.connie.sudoku.model.AntiKnightSpec
import dev.connie.sudoku.model.AntiQueenSpec
import dev.connie.sudoku.model.ArrowFeature
import dev.connie.sudoku.model.ArrowSpec
import dev.connie.sudoku.model.ArrowsSpec
import dev.connie.sudoku.model.BetweenSpec
import dev.connie.sudoku.model.BoxesSpec
import dev.connie.sudoku.model.CageFeature
import dev.connie.sudoku.model.CageSpec
import dev.connie.sudoku.model.CellRef
import dev.connie.sudoku.model.CellShadeFeature
import dev.connie.sudoku.model.ColumnsSpec
import dev.connie.sudoku.model.ConsecutiveSpec
import dev.connie.sudoku.model.ConstraintSpec
import dev.connie.sudoku.model.DiagonalSpec
import dev.connie.sudoku.model.DutchWhisperSpec
import dev.connie.sudoku.model.EMPTY
import dev.connie.sudoku.model.EdgeFeature
import dev.connie.sudoku.model.ExtraRegionSpec
import dev.connie.sudoku.model.EntropicSpec
import dev.connie.sudoku.model.Feature
import dev.connie.sudoku.model.Fog
import dev.connie.sudoku.model.FogTrigger
import dev.connie.sudoku.model.GermanWhisperSpec
import dev.connie.sudoku.model.KillerSpec
import dev.connie.sudoku.model.KropkiSpec
import dev.connie.sudoku.model.LabelFeature
import dev.connie.sudoku.model.LittleKillerClueSpec
import dev.connie.sudoku.model.LittleKillerSpec
import dev.connie.sudoku.model.LineFeature
import dev.connie.sudoku.model.ModularSpec
import dev.connie.sudoku.model.NabnerSpec
import dev.connie.sudoku.model.OutsideFeature
import dev.connie.sudoku.model.OutsideSpec
import dev.connie.sudoku.model.ParityLineSpec
import dev.connie.sudoku.model.ParitySpec
import dev.connie.sudoku.model.PalindromeSpec
import dev.connie.sudoku.model.Puzzle
import dev.connie.sudoku.model.RegionSumSpec
import dev.connie.sudoku.model.ZipperSpec
import dev.connie.sudoku.model.RegionsSpec
import dev.connie.sudoku.model.RenbanSpec
import dev.connie.sudoku.model.RowsSpec
import dev.connie.sudoku.model.SandwichSpec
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
        if (root.bool("norowcol") == true) {
            warnings += "Rows and columns are not houses in this puzzle."
        } else if (regions.isNotEmpty() && !full) {
            val rowHouses = coveredStrips(covered, rows, cols, horizontal = true, address = address)
            val columnHouses = coveredStrips(covered, rows, cols, horizontal = false, address = address)
            if (rowHouses.isNotEmpty() || columnHouses.isNotEmpty()) {
                constraints += ExtraRegionSpec(regions = rowHouses + columnHouses)
            }
            warnings += "Regions cover ${covered.size} of ${rows * cols} cells. Row and column houses use only the cells that belong to a region."
        } else {
            constraints += RowsSpec()
            constraints += ColumnsSpec()
        }
        when {
            classic || (regions.isEmpty() && standardBox != null) -> constraints += BoxesSpec()
            regionAddresses != null -> constraints += RegionsSpec()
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
        val blueSquares = mutableListOf<String>()
        val shadeByColor = linkedMapOf<String, MutableList<String>>()
        val fullCellShades = mutableSetOf<SclShape>()
        for (shape in underlays) {
            val fill = shape.fill
            if (fill == null || !fullCellShade(shape)) continue
            val cells = cellsInside(shape, rows, cols)
            if (cells.isEmpty()) continue
            shadeByColor.getOrPut(fill) { mutableListOf() } += cells
            fullCellShades += shape
        }
        for ((fill, cells) in shadeByColor) {
            features += CellShadeFeature(next("shade"), cells.distinct(), fill)
        }
        for (shape in underlays + overlays) {
            if (shape in fullCellShades) continue
            val drawn = drawShape(shape, rows, cols, ::next, kropkiWhite, kropkiBlack, xvX, xvV, evenCells, oddCells, blueSquares)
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
            if (hints.blueSquareEven) even += blueSquares
            if (even.isNotEmpty() || odd.isNotEmpty()) constraints += ParitySpec(even = even.distinct(), odd = odd.distinct())
        }

        val bulbs = (underlays + overlays).filter { it.rounded && it.size in 0.35..1.15 && it.text.isNullOrBlank() }
        val centerLines = readCenterLines(root["lines"], rows, cols, bulbs)
        features += cosmeticMarks(root["lines"], rows, cols, ::next)
        val diagonals = diagonalLines(root["lines"], rows, cols)
        if (diagonals.isNotEmpty()) {
            for (which in diagonals) {
                val cells = if (which == "main") {
                    List(rows) { index -> CellRef(index, index).toAddress() }
                } else {
                    List(rows) { index -> CellRef(index, cols - 1 - index).toAddress() }
                }
                features += LineFeature(next("line"), cells, "plain", "#34BBE6")
            }
            val which = if (diagonals.size == 2) "both" else diagonals.first()
            if (hints.diagonal) constraints += DiagonalSpec(which = which)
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
                "zipper" -> "zipper"
                "nabner" -> "nabner"
                "parity-line" -> "parity-line"
                else -> "plain"
            }
            features += LineFeature(next("line"), line.cells, style, line.color, slow = kind == "thermometer" && hints.slow)
            if (kind != null) grouped.getOrPut(kind) { mutableListOf() } += line.cells
            for (extra in hints.universalLineKinds()) {
                if (extra != kind) grouped.getOrPut(extra) { mutableListOf() } += line.cells
            }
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
        grouped["zipper"]?.let { constraints += ZipperSpec(lines = it) }
        grouped["nabner"]?.let { constraints += NabnerSpec(lines = it) }
        grouped["parity-line"]?.let { constraints += ParityLineSpec(lines = it) }

        val arrowBulbs = (underlays + overlays).filter { it.rounded && it.text.isNullOrBlank() && it.size >= 0.45 }
        val (arrows, littleKillers) = readArrows(root["arrows"], rows, cols, arrowBulbs, underlays + overlays)
        if (arrows.isNotEmpty()) {
            val specs = arrows.map { ArrowSpec(it.bulb, listOf(it.shaft)) }
            for (arrow in arrows) features += ArrowFeature(next("arrow"), arrow.bulb, listOf(arrow.shaft), arrow.color)
            if (hints.arrow || rules.isNullOrBlank()) constraints += ArrowsSpec(arrows = specs)
            else warnings += "Arrows were drawn but not enforced; the rules do not describe an arrow."
        }
        if (littleKillers.isNotEmpty()) {
            for (clue in littleKillers) {
                features += LineFeature(next("line"), clue.cells, "plain", "#000000")
            }
            if (hints.littleKiller) constraints += LittleKillerSpec(clues = littleKillers)
        }
        if (hints.sandwich) {
            val clues = features.filterIsInstance<OutsideFeature>().mapNotNull { feature ->
                val value = feature.text.trim().toIntOrNull() ?: return@mapNotNull null
                OutsideSpec(feature.side, feature.index, value)
            }
            if (clues.isNotEmpty()) constraints += SandwichSpec(clues = clues)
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
            if (sum != null || (hints.killer && cells.size >= 2)) cages += CageSpec(cells, sum)
        }
        if (cages.isNotEmpty() && (hints.killer || cages.any { it.sum != null })) {
            constraints += KillerSpec(cages = cages, unique = !hints.killerRepeats)
        } else if (cages.isNotEmpty()) {
            warnings += "Cages are drawn but not enforced."
        }

        if (hints.antiKnight) constraints += AntiKnightSpec()
        if (hints.antiKing) constraints += AntiKingSpec()
        val spoken = listOfNotNull(titleHint, title, rules).joinToString("\n")
        constraints += mergeBishopQueen(spoken, extraTags)
        constraints += textGlobalSpecs(spoken)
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

internal fun sudokuXMentioned(rules: String, tags: Set<String> = emptySet()): Boolean {
    val names = tags.map { it.lowercase() }
    if ("diagonal" in names || "sudoku-x" in names) return true
    return rules.lowercase().split(Regex("[.\\n;]")).any { sudokuXSentence(it.trim()) }
}

/**
 * A marked or generic diagonal, such as "the diagonals" or "along the diagonals",
 * is Sudoku X. "Along a diagonal" with a named digit, "any diagonal", and a bishop
 * or queen move are not.
 */
private fun sudokuXSentence(text: String): Boolean {
    if (text.isEmpty() || !Regex("""\bdiagonals?\b|sudoku[- ]x""").containsMatchIn(text)) return false
    if (Regex("""sudoku[- ]x""").containsMatchIn(text)) return true
    if (Regex("""\b(main|positive|negative|major|minor|both|the two|two)\s+diagonals?\b""").containsMatchIn(text)) return true
    if (bishopCue(text) || queenCue(text)) return false
    if (anyDiagonalAttack(text)) return false
    return true
}

/**
 * Anti-bishop and anti-queen read from rules text and catalog tags.
 * A boolean flag is passed separately by the f-puzzles importer: empty means every digit.
 * Text that names digits wins over a boolean flag, so "cannot both contain 5" stays restricted.
 */
internal fun mergeBishopQueen(
    rules: String?,
    tags: Set<String> = emptySet(),
    bishopFlag: List<Int>? = null,
    queenFlag: List<Int>? = null,
): List<ConstraintSpec> {
    val fromText = diagonalAttackSpecs(rules.orEmpty(), tags)
    return listOfNotNull(
        mergeAttack(bishopFlag, fromText.filterIsInstance<AntiBishopSpec>().firstOrNull()) { AntiBishopSpec(digits = it) },
        mergeAttack(queenFlag, fromText.filterIsInstance<AntiQueenSpec>().firstOrNull()) { AntiQueenSpec(digits = it) },
    )
}

private fun mergeAttack(
    flag: List<Int>?,
    text: ConstraintSpec?,
    make: (List<Int>) -> ConstraintSpec,
): ConstraintSpec? {
    val textDigits = when (text) {
        is AntiBishopSpec -> text.digits
        is AntiQueenSpec -> text.digits
        else -> null
    }
    if (flag == null && text == null) return null
    val digits = when {
        textDigits != null && textDigits.isNotEmpty() -> textDigits
        flag != null && flag.isNotEmpty() -> flag
        else -> emptyList()
    }
    return make(digits)
}

internal fun diagonalAttackSpecs(text: String, tags: Set<String> = emptySet()): List<ConstraintSpec> {
    val bishop = DigitRule()
    val queen = DigitRule()
    val names = tags.map { it.lowercase() }
    if ("anti-bishop" in names) bishop.note(emptySet())
    if ("anti-queen" in names || "antiqueen" in names) queen.note(emptySet())
    for (sentence in text.lowercase().split(Regex("[.\\n;]"))) {
        val trimmed = sentence.trim()
        if (trimmed.isEmpty()) continue
        // "On the diagonal (marked in blue)" and "along the diagonals" are Sudoku X.
        // A Sujiken or coloured-cell rule stays local and is not a global diagonal ban.
        if (sudokuXSentence(trimmed) || locallyScoped(trimmed)) continue
        val digits = restrictedDigits(trimmed)
        val bishopHere = bishopCue(trimmed)
        val queenHere = queenCue(trimmed) || (anyDiagonalAttack(trimmed) && !bishopHere)
        if (bishopHere) bishop.note(digits)
        if (queenHere) queen.note(digits)
    }
    return listOfNotNull(bishop.toSpec { AntiBishopSpec(digits = it) }, queen.toSpec { AntiQueenSpec(digits = it) })
}

private class DigitRule {
    private var present = false
    private var every = false
    private val digits = mutableSetOf<Int>()

    fun note(found: Set<Int>) {
        present = true
        if (found.isEmpty() || found.containsAll((1..9).toSet())) {
            if (digits.isEmpty()) every = true
        } else {
            every = false
            digits += found
        }
    }

    fun toSpec(make: (List<Int>) -> ConstraintSpec): ConstraintSpec? {
        if (!present) return null
        return make(if (every || digits.isEmpty()) emptyList() else digits.sorted())
    }
}

private fun bishopCue(text: String): Boolean =
    Regex("""anti-?bishop|bishop'?s?\s+moves?|\bbishops?\s+move\b""").containsMatchIn(text)

private fun queenCue(text: String): Boolean =
    Regex("""anti-?queen|antiqueen|queen'?s?\s+moves?|\bqueens?\s+moves?\b|\bqueens?\s+rules?\b""").containsMatchIn(text)

/**
 * "Any diagonal", "a diagonal of any length", or "along a diagonal" that names
 * digits such as 9s. "Any length" by itself is about a line, not a diagonal.
 */
private fun anyDiagonalAttack(text: String): Boolean {
    if (Regex("""any\s+diagonals?|diagonals?\s+of\s+any\s+length|any\s+length\s+diagonals?""").containsMatchIn(text)) {
        return true
    }
    return Regex("""\b(?:along|on) an? diagonals?\b""").containsMatchIn(text) && restrictedDigits(text).isNotEmpty()
}

/** A diagonal ban that applies only inside a marked area, not to the whole grid. */
private fun locallyScoped(text: String): Boolean =
    Regex(
        """\bsujiken\b|in this area|in the area|in this region|within the (shaded|marked|coloured|colored)|""" +
            """shaded region|\b(green|blue|red|grey|gray|orange|purple|yellow|pink|shaded|coloured|colored|marked)\s+cells\b""",
    ).containsMatchIn(text)

/**
 * Global rules named in prose: a forbidden orthogonal sum, and a digit that
 * cannot touch diagonally (anti-king for those digits, not anti-queen).
 */
internal fun textGlobalSpecs(text: String?): List<ConstraintSpec> {
    val sums = mutableSetOf<Int>()
    val kingDigits = mutableSetOf<Int>()
    var kingAll = false
    var king = false
    for (sentence in text.orEmpty().lowercase().split(Regex("[.\\n;,]"))) {
        val trimmed = sentence.trim()
        if (trimmed.isEmpty() || locallyScoped(trimmed)) continue
        sums += adjacentSums(trimmed)
        val touch = diagonalKingTouch(trimmed) ?: continue
        king = true
        if (touch.isEmpty()) kingAll = true else kingDigits += touch
    }
    return buildList {
        if (sums.isNotEmpty()) add(NegativeSumSpec(sums = sums.sorted()))
        if (king) add(AntiKingSpec(digits = if (kingAll) emptyList() else kingDigits.sorted()))
    }
}

/**
 * A global ban on an orthogonal pair summing to N. The negation has to govern
 * the sum itself. A required total, including one that merely sits beside
 * "no repeats", is not a ban, and neither is a total along a line or region.
 * A total above 17 is not a two-digit sum.
 */
private fun adjacentSums(sentence: String): Set<Int> {
    if (Regex("""\balong\b""").containsMatchIn(sentence)) return emptySet()
    if (!Regex("""(orthogonally\s+)?adjacen""").containsMatchIn(sentence)) return emptySet()
    if (Regex("""or more|or greater|at least|minimum|more than""").containsMatchIn(sentence)) return emptySet()
    if (Regex("""\b(line|lines|ring|rings|dot|dots|group|groups|snake|loop|path|region|cage|arrow|thermo|shaded|grey|gray)\b""").containsMatchIn(sentence)) {
        return emptySet()
    }
    if (Regex("""diagonally|contains digits|digits summing|\bxv\b|kropki|\b[xv]\b""").containsMatchIn(sentence)) return emptySet()
    if (!forbiddenPairSum(sentence)) return emptySet()
    val found = mutableSetOf<Int>()
    Regex("""sums?\s+to\s+((?:\d+\s*(?:,|or|and)\s*)*\d+)""").findAll(sentence).forEach { match ->
        Regex("""\d+""").findAll(match.groupValues[1]).forEach { number ->
            val total = number.value.toIntOrNull() ?: return@forEach
            if (total in 1..17) found += total
        }
    }
    return found
}

/** "may not sum to", or "no <pair> sums to" with only the pair between them. */
private fun forbiddenPairSum(sentence: String): Boolean {
    if (Regex("""(?:cannot|can't|may not|must not|do not|does not|never)\s+sums?\s+to\b""").containsMatchIn(sentence)) {
        return true
    }
    val match = Regex("""\bno\b([\s\w]*?)\bsums?\s+to\b""").find(sentence) ?: return false
    val gap = match.groupValues[1].trim()
    if (gap.isEmpty()) return false
    val subject = setOf(
        "two", "orthogonally", "orthogonal", "adjacent", "cells", "cell", "digits", "digit",
        "pair", "pairs", "of", "a", "an", "any", "the", "each", "other",
        "neighbours", "neighbors", "neighbour", "neighbor",
    )
    return gap.split(Regex("""\s+""")).all { it in subject }
}

/**
 * Diagonal touching of the same digit is anti-king, not anti-queen.
 * "9s cannot touch each other diagonally" names the digits. A snake, a sum,
 * or "touches two of the same digit" is a different rule.
 */
private fun diagonalKingTouch(sentence: String): Set<Int>? {
    if (bishopCue(sentence) || queenCue(sentence) || anyDiagonalAttack(sentence) || sudokuXSentence(sentence)) {
        return null
    }
    if (Regex("""\b(line|lines|snake|snakes|loop|loops|path|paths|shaded|sum|sums|summing)\b""").containsMatchIn(sentence)) {
        return null
    }
    if (Regex("""two of the same|touches two|touch two""").containsMatchIn(sentence)) return null
    if (!Regex("""diagonally|diagonal\s+adjacen""").containsMatchIn(sentence)) return null
    if (!Regex("""touch|adjacen""").containsMatchIn(sentence)) return null
    val named = restrictedDigits(sentence)
    val sameDigit = Regex("""same digit|identical digits?|anti-?king|king'?s move""").containsMatchIn(sentence)
    val forbiddenTouch = Regex(
        """cannot touch|can't touch|may not touch|must not touch|do not touch|never touch each other|not touch each other|are not allowed|not allowed""",
    ).containsMatchIn(sentence)
    if (named.isNotEmpty() && forbiddenTouch) return named
    if (sameDigit) return named
    return null
}

private fun restrictedDigits(sentence: String): Set<Int> {
    val found = mutableSetOf<Int>()
    Regex("""digits?\s+(\d)\s*(?:-|–|to)\s*(\d)""").findAll(sentence).forEach { match ->
        val start = match.groupValues[1].toInt()
        val end = match.groupValues[2].toInt()
        for (digit in minOf(start, end)..maxOf(start, end)) if (digit in 1..9) found += digit
    }
    Regex("""\b(\d)'?s\b""").findAll(sentence).forEach { match ->
        match.groupValues[1].toIntOrNull()?.takeIf { it in 1..9 }?.let { found += it }
    }
    Regex("""(?:digit|number|contain|contains|containing|one)\s+(?:the\s+)?(?:digit\s+|number\s+)?(\d)\b""").findAll(sentence).forEach { match ->
        match.groupValues[1].toIntOrNull()?.takeIf { it in 1..9 }?.let { found += it }
    }
    return found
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
    val zipper = "zipper" in rules || tagged("zipper")
    val nabner = "nabner" in rules || tagged("nabner")
    val parityLine = "parity line" in rules || tagged("parity-line")
    val arrow = Regex("""\barrows?\b""").containsMatchIn(rules) || tagged("arrow")
    val killer = Regex("""\bcages?\b|\bkiller\b""").containsMatchIn(rules) || tagged("killer")
    val killerRepeats = Regex("""digits\s+(can|may)\s+repeat""").containsMatchIn(rules)
    val littleKiller = tagged("little-killer") || Regex("""little killer|indicated diagonal|along (its|the indicated) diagonal""").containsMatchIn(rules)
    val diagonal = sudokuXMentioned(rules, tags)
    val sandwich = tagged("sandwich") || "sandwich" in rules
    val blueSquareEven = Regex("""blue square[^.]*even|square[^.]*even|even[^.]*blue square""").containsMatchIn(rules) || tagged("odd-even")
    val antiKnight = (
        tagged("anti-knight") || tagged("miracle") ||
            Regex("""anti-?knight|knight'?s move""").containsMatchIn(rules)
        ) && "not a knight" !in rules && "no anti-knight" !in rules
    val antiKing = tagged("anti-king") || tagged("miracle") || Regex("""anti-?king|king'?s move""").containsMatchIn(rules)
    val kropki = tagged("kropki") || "kropki" in rules || "white dot" in rules || "black dot" in rules || Regex("""\bdots?\b""").containsMatchIn(rules)
    val kropkiNegative = (
        "all possible dots" in rules || "all dots are given" in rules || "every dot is given" in rules ||
            Regex("""difference[^.]*\b1\b[^.]*white dot|must be separated by a white dot""").containsMatchIn(rules)
        ) && "not all" !in rules
    val xv = tagged("xv") || Regex("""\bx\b|\bv\b""").containsMatchIn(rules)
    val xvNegative = Regex("""no (domino|two orthogonally adjacent cells)[^.]*sum(ming)? to (5 or 10|10 or 5)|all (possible )?(x|v|xv)[^.]*(shown|given)""").containsMatchIn(rules) && "not all" !in rules
    val nonconsecutive = tagged("nonconsecutive", "miracle") || Regex("""orthogonally adjacent cells (cannot|may not|must not) contain consecutive""").containsMatchIn(rules)
    val circleEven = Regex("""circle[^.]*\beven|\beven[^.]*circle""").containsMatchIn(rules)
    val circleOdd = Regex("""circle[^.]*\bodd|\bodd[^.]*circle""").containsMatchIn(rules)
    val squareEven = Regex("""square[^.]*\beven|\beven[^.]*square""").containsMatchIn(rules)
    val squareOdd = Regex("""square[^.]*\bodd|\bodd[^.]*square""").containsMatchIn(rules)
    val parity = (circleEven && !circleOdd) || (circleOdd && !circleEven) || (squareEven && !squareOdd) || (squareOdd && !squareEven) || tagged("odd-even", "parity")

    fun universalLineKinds(): Set<String> {
        val found = mutableSetOf<String>()
        val phrases = listOf(
            "renban" to "renban",
            "region-sum" to "region sum",
            "german-whisper" to "german whisper",
            "dutch-whisper" to "dutch whisper",
            "palindrome" to "palindrome",
            "modular" to "modular",
            "entropic" to "entropic",
            "zipper" to "zipper",
            "nabner" to "nabner",
            "parity-line" to "parity line",
        )
        for ((kind, phrase) in phrases) {
            if (Regex("""all (the )?(\w+ )?lines (are|must be|act as)[^.]*$phrase""").containsMatchIn(rules)) found += kind
        }
        return found
    }

    fun kindForColor(family: String): String? {
        val word = when (family) {
            "red" -> "red"
            "blue" -> "blue"
            "green" -> "green"
            "grey" -> "grey|gray"
            "orange" -> "orange"
            "purple" -> "purple|pink|lavender"
            else -> return null
        }
        val pairs = listOf(
            "thermometer" to "thermo",
            "modular" to "modular",
            "renban" to "renban",
            "german-whisper" to "german whisper",
            "dutch-whisper" to "dutch whisper",
            "region-sum" to "region sum",
            "between" to "between",
            "palindrome" to "palindrome",
            "zipper" to "zipper",
            "nabner" to "nabner",
            "parity-line" to "parity line",
        )
        for ((kind, phrase) in pairs) {
            if (Regex("""(?:$word)[^.]*$phrase|$phrase[^.]*(?:$word)""").containsMatchIn(rules)) return kind
        }
        return null
    }

    val lineTypes: List<String> = listOfNotNull(
        "german-whispers".takeIf { german },
        "dutch-whispers".takeIf { dutch },
        "renban".takeIf { renban },
        "region-sum".takeIf { regionSum },
        "palindrome".takeIf { palindrome },
        "between-lines".takeIf { between },
        "entropic".takeIf { entropic },
        "modular".takeIf { modular },
        "zipper".takeIf { zipper },
        "nabner".takeIf { nabner },
        "parity-line".takeIf { parityLine },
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
            rounded = shape.roundedFlag(),
            fill = normalizeColor(shape.string("backgroundColor")),
            stroke = normalizeColor(shape.string("borderColor") ?: shape.string("stroke")),
            text = shape.string("text") ?: shape.intFlexible("text")?.toString(),
        )
    }

private fun fullCellShade(shape: SclShape): Boolean {
    if (shape.rounded || !shape.text.isNullOrBlank() || shape.fill.isNullOrBlank()) return false
    return shape.width >= 0.9 && shape.height >= 0.9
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
    blueSquares: MutableList<String>,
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
        if (shape.text.isNullOrBlank() && half && shape.size in 0.4..1.05) {
            val row = kotlin.math.floor(shape.centerRow).toInt()
            val col = kotlin.math.floor(shape.centerCol).toInt()
            if (row in 0 until rows && col in 0 until cols) {
                val at = CellRef(row, col).toAddress()
                val blueSquare = !shape.rounded && colorFamily(shape.fill) == "blue"
                if (shape.rounded) evenCells += at else oddCells += at
                if (blueSquare) blueSquares += at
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
        if (points.size < 2 || diagonalWhich(points, rows, cols) != null) return@mapNotNull null
        if (!points.all { insideCell(it[0], it[1], rows, cols) }) return@mapNotNull null
        var cells = cellsAlong(points, rows, cols)
        if (cells.size < 2) return@mapNotNull null
        val start = bulbNear(points.first(), bulbs)
        val end = bulbNear(points.last(), bulbs)
        if (end && !start) cells = cells.asReversed()
        val color = normalizeColor(line.string("color"))
        CenterLine(cells, color, colorFamily(color), startBulb = start || end, endBulb = start && end)
    }

private fun cosmeticMarks(
    element: JsonElement?,
    rows: Int,
    cols: Int,
    next: (String) -> String,
): List<Feature> = element.objects().mapNotNull { line ->
    val points = line.doublesList("wayPoints")
    if (points.size < 2 || diagonalWhich(points, rows, cols) != null) return@mapNotNull null
    val color = normalizeColor(line.string("color"))
    val cells = cellsAlong(points, rows, cols)
    val throughCells = points.all { insideCell(it[0], it[1], rows, cols) }
    if (throughCells && cells.size >= 2) return@mapNotNull null
    if (cells.size >= 2) return@mapNotNull LineFeature(next("line"), cells, "plain", color)
    if (cells.size == 1 && throughCells) {
        return@mapNotNull ShapeFeature(next("shape"), "circle", cells, null, color, color)
    }
    val midRow = points.map { it[0] }.average()
    val midCol = points.map { it[1] }.average()
    val edge = edgeBetween(midRow, midCol, rows, cols)
    if (edge != null) EdgeFeature(next("edge"), edge, "tick", color = color) else null
}

private fun assignLines(lines: List<CenterLine>, hints: RuleHints): Map<CenterLine, String> {
    val assigned = mutableMapOf<CenterLine, String>()
    for (line in lines) {
        if (hints.between && line.startBulb && line.endBulb) {
            assigned[line] = "between"
            continue
        }
        val colored = hints.kindForColor(line.family)
        if (colored == "thermometer" || ((hints.thermo || line.family == "grey") && line.startBulb && !line.endBulb)) {
            assigned[line] = "thermometer"
            continue
        }
        if (colored != null && colored != "thermometer") {
            assigned[line] = colored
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
        "zipper" to "zipper",
        "nabner" to "nabner",
        "parity-line" to "parity-line",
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

private fun onGridLine(value: Double) = abs(value - value.roundToInt()) < 0.08

private fun insideCell(row: Double, col: Double, rows: Int, cols: Int): Boolean {
    if (onGridLine(row) || onGridLine(col)) return false
    val cellRow = kotlin.math.floor(row).toInt()
    val cellCol = kotlin.math.floor(col).toInt()
    return cellRow in 0 until rows && cellCol in 0 until cols
}

private fun inGridPoint(row: Double, col: Double, rows: Int, cols: Int): Boolean =
    row >= -0.05 && col >= -0.05 && row < rows - 0.05 && col < cols - 0.05

private fun diagonalWhich(points: List<List<Double>>, rows: Int, cols: Int): String? {
    if (points.size != 2 || rows != cols) return null
    fun near(point: List<Double>, row: Double, col: Double) =
        abs(point[0] - row) < 0.8 && abs(point[1] - col) < 0.8
    val start = points.first()
    val end = points.last()
    val main = (near(start, 0.0, 0.0) && near(end, rows.toDouble(), cols.toDouble())) ||
        (near(end, 0.0, 0.0) && near(start, rows.toDouble(), cols.toDouble()))
    val anti = (near(start, 0.0, cols.toDouble()) && near(end, rows.toDouble(), 0.0)) ||
        (near(end, 0.0, cols.toDouble()) && near(start, rows.toDouble(), 0.0))
    return when {
        main -> "main"
        anti -> "anti"
        else -> null
    }
}

private fun diagonalLines(element: JsonElement?, rows: Int, cols: Int): List<String> =
    element.objects().mapNotNull { line ->
        diagonalWhich(line.doublesList("wayPoints"), rows, cols)
    }.distinct()

private fun coveredStrips(
    covered: Set<Int>,
    rows: Int,
    cols: Int,
    horizontal: Boolean,
    address: (Int, Int) -> String,
): List<List<String>> {
    val count = if (horizontal) rows else cols
    return (0 until count).mapNotNull { index ->
        val cells = if (horizontal) {
            (0 until cols).filter { col -> index * cols + col in covered }.map { col -> address(index, col) }
        } else {
            (0 until rows).filter { row -> row * cols + index in covered }.map { row -> address(row, index) }
        }
        cells.takeIf { it.size >= 2 }
    }
}

private fun JsonObject.roundedFlag(): Boolean {
    val value = this["rounded"] ?: return false
    val primitive = value as? JsonPrimitive ?: return false
    return primitive.booleanOrNull == true || primitive.intOrNull == 1 || primitive.content == "1"
}

private fun readArrows(
    element: JsonElement?,
    rows: Int,
    cols: Int,
    bulbs: List<SclShape>,
    shapes: List<SclShape>,
): Pair<List<SclArrow>, List<LittleKillerClueSpec>> {
    val arrows = mutableListOf<SclArrow>()
    val littles = mutableListOf<LittleKillerClueSpec>()
    for (arrow in element.objects()) {
        val points = arrow.doublesList("wayPoints")
        if (points.size < 2) continue
        val start = points.first()
        if (!inGridPoint(start[0], start[1], rows, cols)) {
            littleKillerClue(points, rows, cols, shapes)?.let { littles += it }
            continue
        }
        val ranked = bulbs.map { shape ->
            val dr = shape.centerRow - start[0]
            val dc = shape.centerCol - start[1]
            shape to (dr * dr + dc * dc)
        }.filter { (shape, distance) ->
            val reach = (shape.size / 2.0 + 0.45)
            distance <= reach * reach
        }
        val bulb = ranked.filter { (shape, _) -> luminance(shape.fill) > 200 }.minByOrNull { it.second }?.first
            ?: ranked.minByOrNull { it.second }?.first
        val bulbCells = when {
            bulb != null -> cellsInside(bulb, rows, cols)
            else -> {
                val row = kotlin.math.floor(start[0]).toInt()
                val col = kotlin.math.floor(start[1]).toInt()
                if (row in 0 until rows && col in 0 until cols) listOf(CellRef(row, col).toAddress()) else emptyList()
            }
        }
        if (bulbCells.isEmpty()) continue
        val shaft = cellsAlong(points, rows, cols).filter { it !in bulbCells }
        if (shaft.isEmpty()) continue
        arrows += SclArrow(bulbCells, shaft, normalizeColor(arrow.string("color")))
    }
    return arrows to littles
}

private fun littleKillerClue(
    points: List<List<Double>>,
    rows: Int,
    cols: Int,
    shapes: List<SclShape>,
): LittleKillerClueSpec? {
    if (points.size < 2) return null
    val start = points.first()
    val next = points[1]
    val rowStep = kotlin.math.sign(next[0] - start[0]).toInt()
    val colStep = kotlin.math.sign(next[1] - start[1]).toInt()
    if (rowStep == 0 || colStep == 0) return null
    var row = kotlin.math.floor(next[0]).toInt()
    var col = kotlin.math.floor(next[1]).toInt()
    while (row - rowStep in 0 until rows && col - colStep in 0 until cols) {
        row -= rowStep
        col -= colStep
    }
    val cells = mutableListOf<String>()
    while (row in 0 until rows && col in 0 until cols) {
        cells += CellRef(row, col).toAddress()
        row += rowStep
        col += colStep
    }
    if (cells.isEmpty()) return null
    val label = shapes.minByOrNull { shape ->
        val dr = shape.centerRow - start[0]
        val dc = shape.centerCol - start[1]
        dr * dr + dc * dc
    }?.takeIf { shape ->
        val dr = shape.centerRow - start[0]
        val dc = shape.centerCol - start[1]
        shape.text?.toIntOrNull() != null && dr * dr + dc * dc < 1.0
    }
    val sum = label?.text?.trim()?.toIntOrNull() ?: return null
    val direction = (if (rowStep > 0) "D" else "U") + if (colStep > 0) "R" else "L"
    return LittleKillerClueSpec(cells, sum, direction, cells.first())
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
                val ok = spec.lines.mapNotNull { line ->
                    when {
                        holds(spec.copy(lines = listOf(line))) -> line
                        holds(spec.copy(lines = listOf(line.asReversed()))) -> line.asReversed()
                        else -> null
                    }
                }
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
            is ZipperSpec -> {
                val ok = spec.lines.filter { holds(spec.copy(lines = listOf(it))) }
                if (ok.size < spec.lines.size) drop(spec)
                if (ok.isNotEmpty()) kept += spec.copy(lines = ok)
            }
            is NabnerSpec -> {
                val ok = spec.lines.filter { holds(spec.copy(lines = listOf(it))) }
                if (ok.size < spec.lines.size) drop(spec)
                if (ok.isNotEmpty()) kept += spec.copy(lines = ok)
            }
            is ParityLineSpec -> {
                val ok = spec.lines.filter { holds(spec.copy(lines = listOf(it))) }
                if (ok.size < spec.lines.size) drop(spec)
                if (ok.isNotEmpty()) kept += spec.copy(lines = ok)
            }
            is ArrowsSpec -> {
                val ok = spec.arrows.filter { holds(ArrowsSpec(arrows = listOf(it))) }
                if (ok.size < spec.arrows.size) drop(spec)
                if (ok.isNotEmpty()) kept += spec.copy(arrows = ok)
            }
            is ExtraRegionSpec -> {
                val ok = spec.regions.filter { holds(ExtraRegionSpec(regions = listOf(it))) }
                if (ok.size < spec.regions.size) drop(spec)
                if (ok.isNotEmpty()) kept += spec.copy(regions = ok)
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

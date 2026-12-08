package dev.connie.sudoku.rules

import dev.connie.sudoku.model.Feature
import dev.connie.sudoku.model.LineFeature
import dev.connie.sudoku.model.AdjacentSumSpec
import dev.connie.sudoku.model.AntiBishopSpec
import dev.connie.sudoku.model.AntiKingSpec
import dev.connie.sudoku.model.AntiKnightSpec
import dev.connie.sudoku.model.AntiQueenSpec
import dev.connie.sudoku.model.ArrowsSpec
import dev.connie.sudoku.model.BetweenSpec
import dev.connie.sudoku.model.BoxesSpec
import dev.connie.sudoku.model.CellSumSpec
import dev.connie.sudoku.model.CloneSpec
import dev.connie.sudoku.model.ColumnsSpec
import dev.connie.sudoku.model.ConsecutiveSpec
import dev.connie.sudoku.model.ConstraintSpec
import dev.connie.sudoku.model.DiagonalSpec
import dev.connie.sudoku.model.DisjointGroupsSpec
import dev.connie.sudoku.model.DutchFlatMatesSpec
import dev.connie.sudoku.model.DutchWhisperSpec
import dev.connie.sudoku.model.EntropicSpec
import dev.connie.sudoku.model.ExtraRegionSpec
import dev.connie.sudoku.model.GermanWhisperSpec
import dev.connie.sudoku.model.InequalitySpec
import dev.connie.sudoku.model.KillerSpec
import dev.connie.sudoku.model.KropkiSpec
import dev.connie.sudoku.model.LittleKillerSpec
import dev.connie.sudoku.model.MinMaxSpec
import dev.connie.sudoku.model.ModularSpec
import dev.connie.sudoku.model.NabnerSpec
import dev.connie.sudoku.model.NegativeSumSpec
import dev.connie.sudoku.model.NonconsecutiveSpec
import dev.connie.sudoku.model.PalindromeSpec
import dev.connie.sudoku.model.ParityLineSpec
import dev.connie.sudoku.model.ParitySpec
import dev.connie.sudoku.model.PseudokuSpec
import dev.connie.sudoku.model.Puzzle
import dev.connie.sudoku.model.QuadrupleSpec
import dev.connie.sudoku.model.RegionSumSpec
import dev.connie.sudoku.model.RegionsSpec
import dev.connie.sudoku.model.RenbanSpec
import dev.connie.sudoku.model.RowsSpec
import dev.connie.sudoku.model.SandwichSpec
import dev.connie.sudoku.model.SkyscraperSpec
import dev.connie.sudoku.model.ThermometerSpec
import dev.connie.sudoku.model.WhisperSpec
import dev.connie.sudoku.model.XSumSpec
import dev.connie.sudoku.model.XvSpec
import dev.connie.sudoku.model.ZipperSpec

/** A rule as shown under the puzzle description. */
data class RuleBlurb(val name: String, val definition: String)

/**
 * One short name and one sentence for every constraint type, plus fog.
 * The `when` is exhaustive, so a new constraint does not compile until it has a line.
 * Wording follows the flags on [spec] and does not mention a variant those flags leave off.
 */
fun ruleBlurb(spec: ConstraintSpec): RuleBlurb = describe(listOf(spec), emptyList(), (1..9).toList())

private fun describe(specs: List<ConstraintSpec>, features: List<Feature>, digits: List<Int>): RuleBlurb {
    val spec = specs.first()
    return when (spec) {
        is RowsSpec -> RuleBlurb("Rows", "Each row contains each digit once.")
        is ColumnsSpec -> RuleBlurb("Columns", "Each column contains each digit once.")
        is BoxesSpec -> RuleBlurb("Boxes", "Each box contains each digit once.")
        is RegionsSpec -> RuleBlurb("Regions", "Each outlined region contains each digit once.")
        is KillerSpec -> killerBlurb(specs.filterIsInstance<KillerSpec>())
        is ThermometerSpec -> thermoBlurb(specs.filterIsInstance<ThermometerSpec>(), features)
        is ArrowsSpec -> arrowBlurb(specs.filterIsInstance<ArrowsSpec>())
        is GermanWhisperSpec -> gapBlurb("German whisper", specs.filterIsInstance<GermanWhisperSpec>().map { it.minDifference })
        is DutchWhisperSpec -> gapBlurb("Dutch whisper", specs.filterIsInstance<DutchWhisperSpec>().map { it.minDifference })
        is WhisperSpec -> gapBlurb("Whisper", specs.filterIsInstance<WhisperSpec>().map { it.minDifference })
        is RenbanSpec -> RuleBlurb("Renban", "The line is a set of consecutive digits, in any order, with no repeats.")
        is ZipperSpec -> zipperBlurb(specs.filterIsInstance<ZipperSpec>())
        is NabnerSpec -> RuleBlurb("Nabner", "No two cells on the line differ by 1. Digits may repeat.")
        is ParityLineSpec -> RuleBlurb("Parity line", "Adjacent cells on the line alternate odd and even.")
        is RegionSumSpec -> RuleBlurb("Region sum", "Each stretch of the line inside one region has the same sum.")
        is PalindromeSpec -> palindromeBlurb(specs.filterIsInstance<PalindromeSpec>())
        is BetweenSpec -> RuleBlurb("Between", "Cells between the two ends lie strictly between those two digits.")
        is EntropicSpec -> entropicBlurb(specs.filterIsInstance<EntropicSpec>())
        is ModularSpec -> RuleBlurb("Modular", "Every three adjacent cells on the line have three different residues.")
        is KropkiSpec -> kropkiBlurb(specs.filterIsInstance<KropkiSpec>())
        is XvSpec -> xvBlurb(specs.filterIsInstance<XvSpec>())
        is ConsecutiveSpec -> consecutiveBlurb(specs.filterIsInstance<ConsecutiveSpec>())
        is InequalitySpec -> RuleBlurb("Inequality", "The chevron on the border points toward the smaller digit.")
        is AntiKnightSpec -> RuleBlurb("Anti-knight", "Cells a knight's move apart cannot hold the same digit.")
        is AntiKingSpec -> diagonalAttackBlurb(
            "Anti-king",
            "king's move",
            specs.filterIsInstance<AntiKingSpec>().map { it.digits },
        )
        is AdjacentSumSpec -> adjacentSumBlurb(specs.filterIsInstance<AdjacentSumSpec>())
        is AntiBishopSpec -> diagonalAttackBlurb(
            "Anti-bishop",
            "bishop's move",
            specs.filterIsInstance<AntiBishopSpec>().map { it.digits },
        )
        is AntiQueenSpec -> diagonalAttackBlurb(
            "Anti-queen",
            "queen's move",
            specs.filterIsInstance<AntiQueenSpec>().map { it.digits },
        )
        is DiagonalSpec -> diagonalBlurb(specs.filterIsInstance<DiagonalSpec>())
        is DisjointGroupsSpec -> RuleBlurb("Disjoint groups", "Cells in the same position of each box contain each digit once.")
        is SandwichSpec -> RuleBlurb("Sandwich", "Digits strictly between the lowest and highest digit sum to the outside clue.")
        is LittleKillerSpec -> RuleBlurb("Little killer", "Digits along the marked diagonal sum to the clue.")
        is XSumSpec -> RuleBlurb("X-sum", "If the first digit is X, the first X cells from the clue sum to it.")
        is SkyscraperSpec -> RuleBlurb("Skyscraper", "The clue is how many digits are visible from that side.")
        is QuadrupleSpec -> RuleBlurb("Quadruple", "The listed digits appear at least that often in the marked cells.")
        is ParitySpec -> parityBlurb(specs.filterIsInstance<ParitySpec>())
        is MinMaxSpec -> minMaxBlurb(specs.filterIsInstance<MinMaxSpec>())
        is ExtraRegionSpec -> RuleBlurb("Extra region", "Each extra region contains each digit once.")
        is CloneSpec -> RuleBlurb("Clone", "Corresponding cells of the paired regions are equal.")
        is NegativeSumSpec -> negativeSumBlurb(specs.filterIsInstance<NegativeSumSpec>())
        is NonconsecutiveSpec -> nonconsecutiveBlurb(specs.filterIsInstance<NonconsecutiveSpec>())
        is DutchFlatMatesSpec -> dutchBlurb(specs.filterIsInstance<DutchFlatMatesSpec>(), digits)
        is CellSumSpec -> RuleBlurb("Cell sum", "The named cells sum to the clue.")
        is PseudokuSpec -> pseudokuBlurb(specs.filterIsInstance<PseudokuSpec>())
    }
}

private fun adjacentSumBlurb(specs: List<AdjacentSumSpec>): RuleBlurb {
    val sums = specs.flatMap { it.sums }.distinct().sorted()
    val detail = when (sums.size) {
        0 -> "Orthogonally adjacent cells cannot make a forbidden sum."
        1 -> "Orthogonally adjacent cells cannot sum to ${sums.single()}."
        else -> "Orthogonally adjacent cells cannot sum to ${sums.joinToString(" or ")}."
    }
    return RuleBlurb("Adjacent sum", detail)
}

private fun diagonalAttackBlurb(name: String, move: String, digitLists: List<List<Int>>): RuleBlurb {
    val everyDigit = digitLists.any { it.isEmpty() }
    val digits = if (everyDigit) emptyList() else digitLists.flatten().distinct().sorted()
    val detail = when {
        digits.isEmpty() -> "Cells a $move apart cannot hold the same digit."
        digits.size == 1 -> "The digit ${digits.single()} cannot repeat a $move apart."
        else -> "The digits ${digits.joinToString(", ")} cannot repeat a $move apart."
    }
    return RuleBlurb(name, detail)
}

private fun thermoBlurb(specs: List<ThermometerSpec>, features: List<Feature>): RuleBlurb {
    val lines = features.filterIsInstance<LineFeature>().filter { it.style == "thermometer" }
    val slow = specs.any { it.slow } || lines.any { it.slow }
    // A slow constraint covers its lines even when the drawn line omits the flag.
    // A non-slow line counts as strict only when a non-slow constraint is present,
    // or when the lines themselves mix slow and strict.
    val strict = specs.any { !it.slow } && (lines.isEmpty() || lines.any { !it.slow }) &&
        !(lines.isNotEmpty() && lines.all { it.slow })
    val text = when {
        slow && strict -> "Digits strictly increase from the bulb. Digits on a slow thermo do not decrease."
        slow -> "Digits on a slow thermo do not decrease from the bulb."
        else -> "Digits strictly increase from the bulb."
    }
    return RuleBlurb("Thermo", text)
}

private fun killerBlurb(specs: List<KillerSpec>): RuleBlurb {
    val cages = specs.flatMap { it.cages }
    val ops = cages.map { it.op.ifBlank { "=" } }.toSet()
    val sum = when {
        ops.isEmpty() || ops == setOf("=") -> "A cage sums to its total."
        ops.size == 1 -> "A cage total is ${comparePhrase(ops.first())} its clue."
        else -> "Each cage compares its total to its clue in the way that cage is marked."
    }
    val repeats = when {
        specs.all { it.unique } -> "Digits in a cage do not repeat."
        specs.all { !it.unique } -> "Digits in a cage may repeat."
        else -> "Some cages repeat no digit, and others may."
    }
    val contains = if (cages.any { it.contains.isNotEmpty() }) " Each listed digit appears in its cage." else ""
    return RuleBlurb("Killer", "$sum $repeats$contains")
}

private fun comparePhrase(op: String): String = when (op) {
    ">" -> "greater than"
    ">=" -> "at least"
    "<" -> "less than"
    "<=" -> "at most"
    "!=" -> "different from"
    else -> "equal to"
}

private fun arrowBlurb(specs: List<ArrowsSpec>): RuleBlurb {
    val bulbs = specs.flatMap { it.arrows }.map { it.bulb }
    val multi = bulbs.any { it.size > 1 }
    val single = bulbs.isEmpty() || bulbs.any { it.size <= 1 }
    val text = when {
        multi && single -> "Digits along an arrow sum to the digit in a one-cell bulb. A bulb of several cells is read in order as one number."
        multi -> "Digits along an arrow sum to the number formed by its bulb, read in order."
        else -> "Digits along an arrow sum to the digit in its bulb."
    }
    return RuleBlurb("Arrow", text)
}

private fun gapBlurb(name: String, gaps: List<Int>): RuleBlurb {
    val used = gaps.toSet()
    val text = when {
        used.size == 1 -> "Adjacent cells on a line differ by at least ${used.first()}."
        used.isEmpty() -> "Adjacent cells on a line differ by at least the gap for that line."
        else -> "Adjacent cells on a line differ by at least ${used.sorted().joinToString(" or ")}."
    }
    return RuleBlurb(name, text)
}

private fun zipperBlurb(specs: List<ZipperSpec>): RuleBlurb {
    val lines = specs.flatMap { it.lines }.filter { it.isNotEmpty() }
    val odd = lines.any { it.size % 2 == 1 }
    val even = lines.any { it.size % 2 == 0 }
    val text = when {
        odd && even -> "On an odd line, pairs the same distance from the centre sum to the centre. On an even line, every such pair sums to one common total."
        even -> "Pairs of cells the same distance from the centre, including the two middle cells, sum to one common total."
        else -> "Pairs of cells the same distance from the centre sum to the centre cell."
    }
    return RuleBlurb("Zipper", text)
}

private fun palindromeBlurb(specs: List<PalindromeSpec>): RuleBlurb {
    val counting = specs.any { it.counting }
    val plain = specs.any { !it.counting }
    val text = when {
        counting && plain -> "Lines read the same forwards and backwards. A counting line also contains each of its digits that many times."
        counting -> "The line reads the same forwards and backwards, and each digit on it appears that many times."
        else -> "The line reads the same forwards and backwards."
    }
    return RuleBlurb("Palindrome", text)
}

private fun entropicBlurb(specs: List<EntropicSpec>): RuleBlurb {
    val bands = specs.any { it.groups == null }
    val custom = specs.any { it.groups != null }
    val text = when {
        bands && custom -> "Every three adjacent cells on the line use three different bands, or three different given groups."
        custom -> "Every three adjacent cells on the line use three different groups."
        else -> "Every three adjacent cells on the line use three different bands."
    }
    return RuleBlurb("Entropic", text)
}

private fun kropkiBlurb(specs: List<KropkiSpec>): RuleBlurb {
    val sentences = mutableListOf<String>()
    val whites = specs.flatMap { it.white }
    val blacks = specs.flatMap { it.black }
    if (whites.isNotEmpty()) {
        val diffs = whites.map { it.value ?: 1 }.toSet()
        sentences += if (diffs.size == 1) {
            "A white dot joins digits that differ by ${diffs.first()}."
        } else {
            "A white dot joins digits that differ by the amount on that dot."
        }
    }
    if (blacks.isNotEmpty()) {
        val ratios = blacks.map { it.value ?: 2 }.toSet()
        sentences += if (ratios.size == 1) {
            "A black dot joins digits in the ratio ${ratios.first()}."
        } else {
            "A black dot joins digits in the ratio marked on that dot."
        }
    }
    if (specs.any { it.negativeWhite }) {
        sentences += "Neighbouring cells without a white dot cannot differ by 1."
    }
    if (specs.any { it.negativeBlack }) {
        sentences += "Neighbouring cells without a black dot cannot be in a 1:2 ratio."
    }
    if (sentences.isEmpty()) sentences += "A dot constrains the two cells it joins."
    val negative = specs.any { it.negativeWhite || it.negativeBlack }
    return RuleBlurb(if (negative) "Kropki (negative)" else "Kropki", sentences.joinToString(" "))
}

private fun xvBlurb(specs: List<XvSpec>): RuleBlurb {
    val sentences = mutableListOf<String>()
    if (specs.any { it.x.isNotEmpty() }) {
        val sums = specs.filter { it.x.isNotEmpty() }.map { it.xSum }.toSet()
        sentences += if (sums.size == 1) "An X sums to ${sums.first()}." else "An X sums to the total given for that clue."
    }
    if (specs.any { it.v.isNotEmpty() }) {
        val sums = specs.filter { it.v.isNotEmpty() }.map { it.vSum }.toSet()
        sentences += if (sums.size == 1) "A V sums to ${sums.first()}." else "A V sums to the total given for that clue."
    }
    if (specs.any { it.negative }) {
        val totals = specs.filter { it.negative }.flatMap { listOf(it.xSum, it.vSum) }.distinct().sorted()
        sentences += "Neighbouring cells without an X or a V cannot sum to ${totals.joinToString(" or ")}."
    }
    val extra = specs.flatMap { it.forbiddenSums }.distinct().sorted()
    if (extra.isNotEmpty()) {
        sentences += "Unmarked orthogonal neighbours cannot sum to ${extra.joinToString(" or ")}."
    }
    if (sentences.isEmpty()) sentences += "The marked pair of digits sums to its clue."
    val negative = specs.any { it.negative }
    return RuleBlurb(if (negative) "XV (negative)" else "XV", sentences.joinToString(" "))
}

private fun consecutiveBlurb(specs: List<ConsecutiveSpec>): RuleBlurb {
    val marked = specs.any { it.edges.isNotEmpty() }
    val negative = specs.any { it.negative }
    val text = when {
        marked && negative ->
            "A marked bar joins consecutive digits. Neighbouring cells without a marker cannot hold consecutive digits."
        negative -> "Neighbouring cells without a marker cannot hold consecutive digits."
        else -> "Marked neighbours are consecutive digits."
    }
    return RuleBlurb(if (negative) "Consecutive (negative)" else "Consecutive", text)
}

private fun diagonalBlurb(specs: List<DiagonalSpec>): RuleBlurb {
    val which = specs.map { it.which.lowercase() }.toSet()
    val main = which.any { it == "main" || it == "both" || it == "+" }
    val anti = which.any { it == "anti" || it == "both" || it == "-" }
    val text = when {
        main && anti -> "Each of the two main diagonals contains each digit once."
        main -> "The main diagonal contains each digit once."
        anti -> "The anti-diagonal contains each digit once."
        else -> "Each marked diagonal contains each digit once."
    }
    return RuleBlurb("Diagonal", text)
}

private fun parityBlurb(specs: List<ParitySpec>): RuleBlurb {
    val even = specs.any { it.even.isNotEmpty() }
    val odd = specs.any { it.odd.isNotEmpty() }
    val text = when {
        even && odd -> "Some marked cells are even and some are odd."
        odd -> "Marked cells are odd."
        else -> "Marked cells are even."
    }
    return RuleBlurb("Odd and even", text)
}

private fun minMaxBlurb(specs: List<MinMaxSpec>): RuleBlurb {
    val minimum = specs.any { it.minimum.isNotEmpty() }
    val maximum = specs.any { it.maximum.isNotEmpty() }
    val text = when {
        minimum && maximum -> "A minimum is smaller than each orthogonal neighbour. A maximum is larger."
        maximum -> "A maximum is larger than each orthogonal neighbour."
        else -> "A minimum is smaller than each orthogonal neighbour."
    }
    return RuleBlurb("Min/max", text)
}

private fun negativeSumBlurb(specs: List<NegativeSumSpec>): RuleBlurb {
    val sums = specs.flatMap { it.sums }.distinct()
    val except = specs.any { it.except.isNotEmpty() }
    val totals = if (sums.isEmpty()) "a forbidden total" else sums.joinToString(" or ")
    val text = if (except) {
        "Orthogonal neighbours cannot sum to $totals, except on a marked edge."
    } else {
        "Orthogonal neighbours cannot sum to $totals."
    }
    return RuleBlurb("Negative sum", text)
}

private fun nonconsecutiveBlurb(specs: List<NonconsecutiveSpec>): RuleBlurb {
    val partial = specs.all { it.cells.isNotEmpty() } && specs.isNotEmpty()
    val text = if (partial) {
        "Orthogonal neighbours among the listed cells cannot be consecutive digits."
    } else {
        "Orthogonal neighbours cannot be consecutive digits."
    }
    return RuleBlurb("Nonconsecutive", text)
}

private fun dutchBlurb(specs: List<DutchFlatMatesSpec>, digits: List<Int>): RuleBlurb {
    val set = digits.sorted().ifEmpty { (1..9).toList() }
    val phrases = specs.map { spec ->
        val digit = spec.digit ?: set[set.size / 2]
        val above = spec.above ?: set.first()
        val below = spec.below ?: set.last()
        "Every $digit has a $above directly above it or a $below directly below it."
    }.distinct()
    return RuleBlurb("Dutch flat mates", phrases.joinToString(" "))
}

private fun pseudokuBlurb(specs: List<PseudokuSpec>): RuleBlurb {
    val houses = specs.flatMap { it.houses }.map { it.lowercase() }.toSet()
    val names = listOf("rows", "columns", "boxes").filter { it in houses }.ifEmpty { houses.toList() }
    val label = when (names.size) {
        0 -> "house"
        1 -> names.first().removeSuffix("s")
        else -> names.joinToString(" and ")
    }
    val each = if (names.size <= 1) "Each $label" else "Each of the $label"
    return RuleBlurb("Pseudoku", "$each repeats exactly one digit, and no digit appears three times.")
}

private val fogBlurb = RuleBlurb("Fog of war", "Covered cells hide their contents until a correct digit reveals them.")

/**
 * The rules actually attached to [puzzle], one line per type, in constraint order.
 * Fog is included when the puzzle has it. The description text is not consulted.
 */
fun activeRules(puzzle: Puzzle): List<RuleBlurb> {
    val seen = LinkedHashSet<String>()
    val lines = mutableListOf<RuleBlurb>()
    for (spec in puzzle.constraints) {
        val type = ConstraintRegistry.typeName(spec)
        if (!seen.add(type)) continue
        val group = puzzle.constraints.filter { ConstraintRegistry.typeName(it) == type }
        lines += describe(group, puzzle.features, puzzle.digits)
    }
    if (puzzle.fog != null && seen.add("fog-of-war")) lines += fogBlurb
    return lines
}

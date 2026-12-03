package dev.connie.sudoku.rules

import dev.connie.sudoku.model.AntiKingSpec
import dev.connie.sudoku.model.AntiKnightSpec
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
 */
fun ruleBlurb(spec: ConstraintSpec): RuleBlurb = when (spec) {
    is RowsSpec -> RuleBlurb("Rows", "Each row contains each digit once.")
    is ColumnsSpec -> RuleBlurb("Columns", "Each column contains each digit once.")
    is BoxesSpec -> RuleBlurb("Boxes", "Each box contains each digit once.")
    is RegionsSpec -> RuleBlurb("Regions", "Each outlined region contains each digit once.")
    is KillerSpec -> RuleBlurb("Killer", "Digits in a cage meet its clue and do not repeat, unless the cage says otherwise.")
    is ThermometerSpec -> RuleBlurb("Thermo", "Digits strictly increase from the bulb. A slow thermo does not decrease.")
    is ArrowsSpec -> RuleBlurb("Arrow", "Digits along an arrow sum to the number in its bulb.")
    is GermanWhisperSpec -> RuleBlurb("German whisper", "Adjacent cells on a line differ by at least 5.")
    is DutchWhisperSpec -> RuleBlurb("Dutch whisper", "Adjacent cells on a line differ by at least 4.")
    is WhisperSpec -> RuleBlurb("Whisper", "Adjacent cells on a line differ by at least the stated gap.")
    is RenbanSpec -> RuleBlurb("Renban", "The line is a set of consecutive digits, in any order, with no repeats.")
    is ZipperSpec -> RuleBlurb(
        "Zipper",
        "On an odd line, pairs equidistant from the centre sum to the centre. On an even line, every equidistant pair sums to the same total.",
    )
    is NabnerSpec -> RuleBlurb("Nabner", "No two cells on the line differ by 1. Digits may repeat.")
    is ParityLineSpec -> RuleBlurb("Parity line", "Adjacent cells on the line alternate odd and even.")
    is RegionSumSpec -> RuleBlurb("Region sum", "Each stretch of the line inside one region has the same sum.")
    is PalindromeSpec -> RuleBlurb("Palindrome", "The line reads the same forwards and backwards.")
    is BetweenSpec -> RuleBlurb("Between", "Cells between the two ends lie strictly between those two digits.")
    is EntropicSpec -> RuleBlurb("Entropic", "Every three adjacent cells on the line use three different bands.")
    is ModularSpec -> RuleBlurb("Modular", "Every three adjacent cells on the line have three different residues.")
    is KropkiSpec -> RuleBlurb("Kropki", "A white dot is a difference of 1. A black dot is a ratio of 2.")
    is XvSpec -> RuleBlurb("XV", "An X sums to 10. A V sums to 5.")
    is ConsecutiveSpec -> RuleBlurb("Consecutive", "Marked neighbours are consecutive digits.")
    is InequalitySpec -> RuleBlurb("Inequality", "The chevron on the border points toward the smaller digit.")
    is AntiKnightSpec -> RuleBlurb("Anti-knight", "Cells a knight's move apart cannot hold the same digit.")
    is AntiKingSpec -> RuleBlurb("Anti-king", "Cells a king's move apart cannot hold the same digit.")
    is DiagonalSpec -> RuleBlurb("Diagonal", "Each marked diagonal contains each digit once.")
    is DisjointGroupsSpec -> RuleBlurb("Disjoint groups", "Cells in the same position of each box contain each digit once.")
    is SandwichSpec -> RuleBlurb("Sandwich", "Digits strictly between the lowest and highest digit sum to the outside clue.")
    is LittleKillerSpec -> RuleBlurb("Little killer", "Digits along the marked diagonal sum to the clue.")
    is XSumSpec -> RuleBlurb("X-sum", "If the first digit is X, the first X cells from the clue sum to it.")
    is SkyscraperSpec -> RuleBlurb("Skyscraper", "The clue is how many digits are visible from that side.")
    is QuadrupleSpec -> RuleBlurb("Quadruple", "The listed digits appear at least that often in the marked cells.")
    is ParitySpec -> RuleBlurb("Odd and even", "Marked cells are even or odd, as shown.")
    is MinMaxSpec -> RuleBlurb("Min/max", "A minimum is smaller than each orthogonal neighbour. A maximum is larger.")
    is ExtraRegionSpec -> RuleBlurb("Extra region", "Each extra region contains each digit once.")
    is CloneSpec -> RuleBlurb("Clone", "Corresponding cells of the paired regions are equal.")
    is NegativeSumSpec -> RuleBlurb("Negative sum", "Orthogonal neighbours cannot make a forbidden sum, except on a marked edge.")
    is NonconsecutiveSpec -> RuleBlurb("Nonconsecutive", "Orthogonal neighbours cannot be consecutive digits.")
    is DutchFlatMatesSpec -> RuleBlurb("Dutch flat mates", "Every 5 has a 1 directly above it or a 9 directly below it.")
    is CellSumSpec -> RuleBlurb("Cell sum", "The named cells sum to the clue.")
    is PseudokuSpec -> RuleBlurb("Pseudoku", "Each named house repeats exactly one digit, and no digit appears three times.")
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
        lines += ruleBlurb(spec)
    }
    if (puzzle.fog != null && seen.add("fog-of-war")) lines += fogBlurb
    return lines
}

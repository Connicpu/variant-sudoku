package dev.connie.sudoku.model

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonEncoder
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/**
 * A rule attached to a puzzle. The [kotlinx.serialization.SerialName] is the JSON `type`
 * and the key the registry instantiates. Adding a variant means a new subtype plus a
 * branch in `ConstraintRegistry` — the compiler flags a missing branch.
 *
 * Specs describe semantics only. They may repeat coordinates that a [Feature] also draws.
 */
@Serializable
sealed interface ConstraintSpec {
    val id: String?
}

@Serializable
@SerialName("rows")
data class RowsSpec(override val id: String? = null) : ConstraintSpec

@Serializable
@SerialName("columns")
data class ColumnsSpec(override val id: String? = null) : ConstraintSpec

@Serializable
@SerialName("boxes")
data class BoxesSpec(override val id: String? = null) : ConstraintSpec

@Serializable
@SerialName("regions")
data class RegionsSpec(override val id: String? = null) : ConstraintSpec

@Serializable
data class CageSpec(
    val cells: List<String>,
    val sum: Int? = null,
    /**
     * How [sum] compares to the cage. `=` is an exact total. `>`, `>=`, `<`, `<=`, and `!=`
     * are inequalities. A cage with no [sum] ignores this.
     */
    val op: String = "=",
    /** Digits that must each appear at least once in the cage. */
    val contains: List<Int> = emptyList(),
)

@Serializable
@SerialName("killer")
data class KillerSpec(
    override val id: String? = null,
    val cages: List<CageSpec> = emptyList(),
    /** Killer cages do not repeat digits. Set false for a plain sum cage. */
    val unique: Boolean = true,
) : ConstraintSpec

@Serializable
@SerialName("thermometer")
data class ThermometerSpec(
    override val id: String? = null,
    val lines: List<List<String>> = emptyList(),
    /** Slow thermos are non-decreasing and may repeat. Strict thermos increase. */
    val slow: Boolean = false,
) : ConstraintSpec

@Serializable
data class ArrowSpec(val bulb: List<String>, val lines: List<List<String>> = emptyList())

@Serializable
@SerialName("arrow")
data class ArrowsSpec(
    override val id: String? = null,
    val arrows: List<ArrowSpec> = emptyList(),
) : ConstraintSpec

@Serializable
@SerialName("german-whisper")
data class GermanWhisperSpec(
    override val id: String? = null,
    val lines: List<List<String>> = emptyList(),
    val minDifference: Int = 5,
) : ConstraintSpec

@Serializable
@SerialName("dutch-whisper")
data class DutchWhisperSpec(
    override val id: String? = null,
    val lines: List<List<String>> = emptyList(),
    val minDifference: Int = 4,
) : ConstraintSpec

@Serializable
@SerialName("whisper")
data class WhisperSpec(
    override val id: String? = null,
    val lines: List<List<String>> = emptyList(),
    val minDifference: Int = 5,
) : ConstraintSpec

@Serializable
@SerialName("renban")
data class RenbanSpec(
    override val id: String? = null,
    val lines: List<List<String>> = emptyList(),
) : ConstraintSpec

/**
 * Odd-length lines: each pair of cells the same distance from the centre sums to the
 * centre digit. Even-length lines: every such pair, including the two middle cells,
 * sums to one common total.
 */
@Serializable
@SerialName("zipper")
data class ZipperSpec(
    override val id: String? = null,
    val lines: List<List<String>> = emptyList(),
) : ConstraintSpec

/**
 * No two cells on the line differ by 1. The cells do not see each other, so a digit
 * may repeat when the rest of the puzzle allows it.
 */
@Serializable
@SerialName("nabner")
data class NabnerSpec(
    override val id: String? = null,
    val lines: List<List<String>> = emptyList(),
) : ConstraintSpec

/**
 * Adjacent cells on the line alternate odd and even. This is the line, not the
 * circled even and odd cells of [ParitySpec].
 */
@Serializable
@SerialName("parity-line")
data class ParityLineSpec(
    override val id: String? = null,
    val lines: List<List<String>> = emptyList(),
) : ConstraintSpec

@Serializable
@SerialName("region-sum")
data class RegionSumSpec(
    override val id: String? = null,
    val lines: List<List<String>> = emptyList(),
) : ConstraintSpec

@Serializable
@SerialName("palindrome")
data class PalindromeSpec(
    override val id: String? = null,
    val lines: List<List<String>> = emptyList(),
    /**
     * A counting palindrome is still a palindrome. Each digit on the line also
     * appears that many times on the line, so a 2 on the line occurs twice.
     */
    val counting: Boolean = false,
) : ConstraintSpec

@Serializable
@SerialName("between")
data class BetweenSpec(
    override val id: String? = null,
    val lines: List<List<String>> = emptyList(),
) : ConstraintSpec

@Serializable
@SerialName("entropic")
data class EntropicSpec(
    override val id: String? = null,
    val lines: List<List<String>> = emptyList(),
    /** Three bands. Null splits the digit set into three contiguous numeric groups. */
    val groups: List<List<Int>>? = null,
) : ConstraintSpec

@Serializable
@SerialName("modular")
data class ModularSpec(
    override val id: String? = null,
    val lines: List<List<String>> = emptyList(),
) : ConstraintSpec

/**
 * An edge between two cells, with an optional numeric parameter
 * (exact difference for a white dot, exact ratio for a black dot).
 * JSON accepts either `["r1c1","r1c2"]` or `{"cells":["r1c1","r1c2"],"value":2}`.
 */
@Serializable(with = DigitEdgeSerializer::class)
data class DigitEdge(val cells: List<String>, val value: Int? = null)

@Serializable
@SerialName("kropki")
data class KropkiSpec(
    override val id: String? = null,
    val white: List<DigitEdge> = emptyList(),
    val black: List<DigitEdge> = emptyList(),
    val negativeWhite: Boolean = false,
    val negativeBlack: Boolean = false,
) : ConstraintSpec

@Serializable
@SerialName("xv")
data class XvSpec(
    override val id: String? = null,
    val x: List<List<String>> = emptyList(),
    val v: List<List<String>> = emptyList(),
    val xSum: Int = 10,
    val vSum: Int = 5,
    /** Unmarked orthogonal edges cannot sum to [xSum] or [vSum]. */
    val negative: Boolean = false,
    /** Extra totals forbidden on unmarked orthogonal edges, such as 15. */
    val forbiddenSums: List<Int> = emptyList(),
) : ConstraintSpec

@Serializable
@SerialName("consecutive")
data class ConsecutiveSpec(
    override val id: String? = null,
    val edges: List<List<String>> = emptyList(),
    val negative: Boolean = false,
) : ConstraintSpec

/** Each pair is `[smaller, larger]`. */
@Serializable
@SerialName("inequality")
data class InequalitySpec(
    override val id: String? = null,
    val less: List<List<String>> = emptyList(),
) : ConstraintSpec

@Serializable
@SerialName("anti-knight")
data class AntiKnightSpec(override val id: String? = null) : ConstraintSpec

/**
 * Cells a king's move apart cannot hold the same digit. An empty [digits] list
 * means every digit. A non-empty list, as in "9s cannot touch diagonally",
 * applies the rule only to those digits. Existing puzzles omit [digits].
 */
@Serializable
@SerialName("anti-king")
data class AntiKingSpec(
    override val id: String? = null,
    val digits: List<Int> = emptyList(),
) : ConstraintSpec

/**
 * Orthogonally adjacent cells cannot sum to any total in [sums]. This is not
 * negative XV: it does not depend on X or V marks, and the totals are whatever
 * the rule names, such as 9.
 */
@Serializable
@SerialName("adjacent-sum")
data class AdjacentSumSpec(
    override val id: String? = null,
    val sums: List<Int> = emptyList(),
) : ConstraintSpec

/**
 * No digit repeats on a diagonal of any length. An empty [digits] list means every
 * digit. A non-empty list applies the rule only to those digits.
 */
@Serializable
@SerialName("anti-bishop")
data class AntiBishopSpec(
    override val id: String? = null,
    val digits: List<Int> = emptyList(),
) : ConstraintSpec

/**
 * No digit repeats a queen's move apart. The orthogonal part is already forbidden
 * by the rows and columns, so this is the bishop rule. An empty [digits] list means
 * every digit; Nein-style puzzles list just the digits that obey it, often only 9.
 */
@Serializable
@SerialName("anti-queen")
data class AntiQueenSpec(
    override val id: String? = null,
    val digits: List<Int> = emptyList(),
) : ConstraintSpec

/**
 * Sudoku X. [which] is `main` (top-left to bottom-right, f-puzzles `diagonal+`),
 * `anti` (the other diagonal, f-puzzles `diagonal-`), or `both`.
 */
@Serializable
@SerialName("diagonal")
data class DiagonalSpec(
    override val id: String? = null,
    val which: String = "both",
) : ConstraintSpec

@Serializable
@SerialName("disjoint-groups")
data class DisjointGroupsSpec(override val id: String? = null) : ConstraintSpec

@Serializable
data class OutsideSpec(val side: String, val index: Int, val value: Int)

@Serializable
@SerialName("sandwich")
data class SandwichSpec(
    override val id: String? = null,
    val clues: List<OutsideSpec> = emptyList(),
) : ConstraintSpec

@Serializable
data class LittleKillerClueSpec(
    val cells: List<String>,
    val sum: Int,
    val direction: String? = null,
    val start: String? = null,
)

@Serializable
@SerialName("little-killer")
data class LittleKillerSpec(
    override val id: String? = null,
    val clues: List<LittleKillerClueSpec> = emptyList(),
) : ConstraintSpec

@Serializable
@SerialName("x-sum")
data class XSumSpec(
    override val id: String? = null,
    val clues: List<OutsideSpec> = emptyList(),
) : ConstraintSpec

@Serializable
@SerialName("skyscraper")
data class SkyscraperSpec(
    override val id: String? = null,
    val clues: List<OutsideSpec> = emptyList(),
) : ConstraintSpec

@Serializable
data class QuadrupleClueSpec(val cells: List<String>, val values: List<Int>)

/**
 * The listed digits must appear at least as many times as they are listed
 * among the (usually four) cells. Other digits may also appear.
 */
@Serializable
@SerialName("quadruple")
data class QuadrupleSpec(
    override val id: String? = null,
    val clues: List<QuadrupleClueSpec> = emptyList(),
) : ConstraintSpec

@Serializable
@SerialName("parity")
data class ParitySpec(
    override val id: String? = null,
    val even: List<String> = emptyList(),
    val odd: List<String> = emptyList(),
) : ConstraintSpec

@Serializable
@SerialName("min-max")
data class MinMaxSpec(
    override val id: String? = null,
    val minimum: List<String> = emptyList(),
    val maximum: List<String> = emptyList(),
) : ConstraintSpec

@Serializable
@SerialName("extra-region")
data class ExtraRegionSpec(
    override val id: String? = null,
    val regions: List<List<String>> = emptyList(),
) : ConstraintSpec

@Serializable
data class ClonePairSpec(val cells: List<String>, val clones: List<String>)

/** Corresponding cells of [ClonePairSpec.cells] and [ClonePairSpec.clones] are equal. */
@Serializable
@SerialName("clone")
data class CloneSpec(
    override val id: String? = null,
    val pairs: List<ClonePairSpec> = emptyList(),
) : ConstraintSpec

/**
 * Orthogonal neighbours cannot sum to any of [sums], except pairs listed in [except].
 * An empty [except] list covers every orthogonal edge. This is the general form of
 * negative XV, which forbids 5 and 10 on unmarked edges.
 */
@Serializable
@SerialName("negative-sum")
data class NegativeSumSpec(
    override val id: String? = null,
    val sums: List<Int> = emptyList(),
    val except: List<List<String>> = emptyList(),
) : ConstraintSpec

/**
 * No two orthogonally adjacent cells differ by 1.
 * An empty [cells] list covers the whole grid. Otherwise only pairs whose both
 * cells are in the list are constrained.
 */
@Serializable
@SerialName("nonconsecutive")
data class NonconsecutiveSpec(
    override val id: String? = null,
    val cells: List<String> = emptyList(),
) : ConstraintSpec

/**
 * Every [digit] has [above] in the cell directly above it, or [below] in the cell
 * directly below it, or both. Omitted values follow the digit set: [digit] is the
 * upper median, [above] the minimum, and [below] the maximum. On 1–9 that is 5, 1, and 9.
 */
@Serializable
@SerialName("dutch-flat-mates")
data class DutchFlatMatesSpec(
    override val id: String? = null,
    val digit: Int? = null,
    val above: Int? = null,
    val below: Int? = null,
) : ConstraintSpec

@Serializable
data class CellSumGroupSpec(val cells: List<String>, val sum: Int)

/**
 * Each listed set of cells sums to [CellSumGroupSpec.sum]. Repeats are allowed.
 * A region's perimeter, or any other clue that names cells and a total, uses this.
 */
@Serializable
@SerialName("cell-sum")
data class CellSumSpec(
    override val id: String? = null,
    val groups: List<CellSumGroupSpec> = emptyList(),
) : ConstraintSpec

/**
 * Each listed house contains exactly one repeated digit: one value appears twice,
 * no value appears more than twice, and a full house is not all-different.
 * [houses] entries are `rows`, `columns`, and `boxes`.
 */
@Serializable
@SerialName("pseudoku")
data class PseudokuSpec(
    override val id: String? = null,
    val houses: List<String> = listOf("rows", "columns", "boxes"),
) : ConstraintSpec

object DigitEdgeSerializer : KSerializer<DigitEdge> {
    override val descriptor: SerialDescriptor = JsonObject.serializer().descriptor

    override fun serialize(encoder: Encoder, value: DigitEdge) {
        val json = encoder as JsonEncoder
        if (value.value == null) {
            json.encodeJsonElement(buildJsonArray {
                value.cells.forEach { add(JsonPrimitive(it)) }
            })
        } else {
            json.encodeJsonElement(buildJsonObject {
                put("cells", buildJsonArray { value.cells.forEach { add(JsonPrimitive(it)) } })
                put("value", value.value)
            })
        }
    }

    override fun deserialize(decoder: Decoder): DigitEdge {
        val element = (decoder as JsonDecoder).decodeJsonElement()
        return when (element) {
            is JsonArray -> DigitEdge(element.map { it.jsonPrimitive.content })
            is JsonObject -> {
                val cells = element["cells"]?.jsonArray?.map { it.jsonPrimitive.content }
                    ?: error("Digit edge is missing cells.")
                val amount = (element["value"] as? JsonPrimitive)?.intOrNull
                    ?: element["value"]?.jsonPrimitive?.content?.toIntOrNull()
                DigitEdge(cells, amount)
            }
            else -> error("Digit edge must be a pair or an object.")
        }
    }
}

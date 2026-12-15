package dev.connie.sudoku.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive

/**
 * Something drawn on the puzzle. Features carry geometry and ink only.
 * Whether a cage is a killer, or a line is a thermometer, is a [ConstraintSpec].
 * A puzzle may draw a feature with no rule, or declare a rule with no feature.
 */
@Serializable
sealed interface Feature {
    val id: String
}

@Serializable
@SerialName("cage")
data class CageFeature(
    override val id: String,
    val cells: List<String>,
    val total: Int? = null,
    val color: String? = null,
    /** Drawn instead of [total] when the clue is not a plain number, such as `>3` or `7`. */
    val label: String? = null,
) : Feature

/**
 * A polyline through cell centres.
 *
 * [style] is a drawing hint (`plain`, `thermometer`, `whisper`, `renban`,
 * `region-sum`, `palindrome`, `between`, `entropic`, `modular`, `zipper`,
 * `nabner`, `parity-line`). It does not by itself enforce a rule.
 */
@Serializable
@SerialName("line")
data class LineFeature(
    override val id: String,
    val cells: List<String>,
    val style: String = "plain",
    val color: String? = null,
    val slow: Boolean = false,
) : Feature

@Serializable
@SerialName("arrow")
data class ArrowFeature(
    override val id: String,
    val bulb: List<String>,
    val lines: List<List<String>>,
    val color: String? = null,
) : Feature

/**
 * A mark on the border between two cells: kropki dot, XV, consecutive bar, inequality.
 *
 * [kind] is one of `kropki-white`, `kropki-black`, `xv-x`, `xv-v`, `consecutive`, `inequality`.
 * For `inequality`, [pointsTo] is the address of the smaller cell. The grid draws a
 * chevron on the shared border, point toward that cell and open side toward the other.
 */
@Serializable
@SerialName("edge")
data class EdgeFeature(
    override val id: String,
    val cells: List<String>,
    val kind: String,
    val value: Int? = null,
    val color: String? = null,
    val pointsTo: String? = null,
) : Feature

/** A clue sitting on the corner where up to four cells meet, usually a quadruple. */
@Serializable
@SerialName("corner")
data class CornerFeature(
    override val id: String,
    val cells: List<String>,
    val values: List<Int> = emptyList(),
    val kind: String = "quadruple",
) : Feature

/**
 * A clue outside the grid. [side] is `top`, `bottom`, `left`, or `right` and
 * [index] is the 0-based row or column. Little killers also set [direction]
 * (`DR`, `DL`, `UR`, `UL`) and [start].
 */
@Serializable
@SerialName("outside")
data class OutsideFeature(
    override val id: String,
    val side: String,
    val index: Int,
    val text: String,
    val kind: String,
    val direction: String? = null,
    val start: String? = null,
) : Feature

/**
 * A mark drawn on a cell. [kind] is `circle`, `square`, `dot`, `min`, or `max`.
 * A square is a filled grey shape. A circle with no colour, or a pure white
 * colour, is an open ring, unless the cell is an odd or even mark or a
 * thermometer bulb. A light grey circle is an open ring only at the end of a
 * between line. Even cells are usually circles and odd cells squares; that
 * mapping lives in the importer.
 */
@Serializable
@SerialName("cell-mark")
data class CellMarkFeature(
    override val id: String,
    val cell: String,
    val kind: String,
    val color: String? = null,
    val text: String? = null,
) : Feature

/**
 * A full-cell background, one feature per colour. Painted under the grid, the
 * lines, and the digits. Player colouring lives on the play state, not here.
 */
@Serializable
@SerialName("cell-shade")
data class CellShadeFeature(
    override val id: String,
    val cells: List<String> = emptyList(),
    val fill: String,
) : Feature

/** Author colouring of a cell. Player colouring lives on the play state, not here. */
@Serializable
@SerialName("highlight")
data class HighlightFeature(
    override val id: String,
    val cell: String,
    val color: String,
) : Feature

@Serializable
@SerialName("label")
data class LabelFeature(
    override val id: String,
    val text: String,
    val cell: String? = null,
    val color: String? = null,
) : Feature

/** A cosmetic circle or rectangle overlay, often from f-puzzles `circle` / `rectangle`. */
@Serializable
@SerialName("shape")
data class ShapeFeature(
    override val id: String,
    val kind: String,
    val cells: List<String> = emptyList(),
    val text: String? = null,
    val fill: String? = null,
    val stroke: String? = null,
) : Feature

/**
 * Geometry the importer recognised as a drawing but does not yet enforce.
 * [source] is the original field name (`zipperline`, `fogofwar`, …) and [payload]
 * is the original JSON object, so a later renderer or rule can pick it up.
 */
@Serializable
@SerialName("raw")
data class RawFeature(
    override val id: String,
    val source: String,
    val payload: JsonObject,
) : Feature {
    /** Polylines found under the usual f-puzzles `lines` key, if any. */
    fun polylines(): List<List<String>> {
        val lines = payload["lines"] as? JsonArray ?: return emptyList()
        return lines.mapNotNull { element ->
            val array = element as? JsonArray ?: return@mapNotNull null
            array.mapNotNull { it.jsonPrimitive.contentOrNull }
        }
    }

    fun cellList(): List<String> {
        val cells = payload["cells"] as? JsonArray ?: return emptyList()
        return cells.mapNotNull { it.jsonPrimitive.contentOrNull }
    }
}

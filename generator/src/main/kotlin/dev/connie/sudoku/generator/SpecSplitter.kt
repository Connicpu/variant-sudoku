package dev.connie.sudoku.generator

import dev.connie.sudoku.io.PuzzleJson
import dev.connie.sudoku.model.*
import dev.connie.sudoku.rules.ConstraintRegistry

/** One constraint item the traced solver runs on its own, with the source it is logged under. */
/** [together] items run merged with their spec's other visible items and share its source. */
data class SplitSpec(val spec: ConstraintSpec, val source: Source, val cells: Set<String>, val parent: Int = -1, val together: Boolean = false)

/**
 * Splits a puzzle's constraint list into one item per clue (each thermometer line, arrow,
 * cage, dot, line, little-killer clue) so the traced solver can say which clue made a
 * step. Houses and whole-grid rules stay whole. Kropki dots and XV marks are split only
 * for fog visibility: the visible marks of one spec run merged under one source, because
 * the engine reasons across neighbouring marks. Negative Kropki/XV and XV with forbidden
 * sums stay whole, since their rule covers every unmarked edge. Splitting does not change
 * what the solver deduces per round; tests check split and combined give the same result.
 */
object SpecSplitter {
    val HOUSES = setOf("rows", "columns", "boxes", "regions")
    val GLOBALS = setOf(
        "anti-knight", "anti-king", "anti-bishop", "anti-queen", "negative-sum", "nonconsecutive",
        "diagonal", "disjoint-groups", "extra-region", "dutch-flat-mates", "pseudoku",
    )
    private val ADDRESS = Regex("""r\d+c\d+""", RegexOption.IGNORE_CASE)

    fun split(specs: List<ConstraintSpec>, split: Boolean = true): List<SplitSpec> {
        val out = mutableListOf<SplitSpec>()
        specs.forEachIndexed { index, spec ->
            val type = ConstraintRegistry.typeName(spec)
            val base = spec.id ?: "$type-$index"
            when {
                type in HOUSES -> out += SplitSpec(spec, Source.House, emptySet())
                type in GLOBALS -> out += SplitSpec(spec, Source.Global(type), emptySet())
                else -> {
                    val parts = parts(spec)
                    val mark = (spec is KropkiSpec && !spec.negativeWhite && !spec.negativeBlack) || (spec is XvSpec && !spec.negative && spec.forbiddenSums.isEmpty())
                    if (parts == null || parts.size <= 1) out += SplitSpec(spec, Source.Clue(base), cellsOf(spec), index, together = mark)
                    else {
                        val together = spec is KropkiSpec || spec is XvSpec
                        parts.forEachIndexed { k, part ->
                            out += SplitSpec(part, Source.Clue(if (split && !together) "$base#$k" else base), cellsOf(part), index, together)
                        }
                    }
                }
            }
        }
        return out
    }

    /**
     * Joins items of one spec back into a single spec (the combined form). Used when
     * solving unsplit: each clue item still has its own visibility under fog.
     */
    fun merge(items: List<ConstraintSpec>): ConstraintSpec {
        val f = items.first()
        if (items.size == 1) return f
        return when (f) {
            is ThermometerSpec -> f.copy(lines = items.flatMap { (it as ThermometerSpec).lines })
            is ArrowsSpec -> f.copy(arrows = items.flatMap { (it as ArrowsSpec).arrows })
            is KillerSpec -> f.copy(cages = items.flatMap { (it as KillerSpec).cages })
            is GermanWhisperSpec -> f.copy(lines = items.flatMap { (it as GermanWhisperSpec).lines })
            is DutchWhisperSpec -> f.copy(lines = items.flatMap { (it as DutchWhisperSpec).lines })
            is WhisperSpec -> f.copy(lines = items.flatMap { (it as WhisperSpec).lines })
            is RenbanSpec -> f.copy(lines = items.flatMap { (it as RenbanSpec).lines })
            is ZipperSpec -> f.copy(lines = items.flatMap { (it as ZipperSpec).lines })
            is NabnerSpec -> f.copy(lines = items.flatMap { (it as NabnerSpec).lines })
            is ParityLineSpec -> f.copy(lines = items.flatMap { (it as ParityLineSpec).lines })
            is RegionSumSpec -> f.copy(lines = items.flatMap { (it as RegionSumSpec).lines })
            is PalindromeSpec -> f.copy(lines = items.flatMap { (it as PalindromeSpec).lines })
            is BetweenSpec -> f.copy(lines = items.flatMap { (it as BetweenSpec).lines })
            is LittleKillerSpec -> f.copy(clues = items.flatMap { (it as LittleKillerSpec).clues })
            is KropkiSpec -> KropkiSpec(white = items.flatMap { (it as KropkiSpec).white }, black = items.flatMap { (it as KropkiSpec).black })
            is XvSpec -> f.copy(x = items.flatMap { (it as XvSpec).x }, v = items.flatMap { (it as XvSpec).v })
            else -> error("cannot merge " + f)
        }
    }

    fun cellsOf(spec: ConstraintSpec): Set<String> =
        ADDRESS.findAll(PuzzleJson.json.encodeToString(ConstraintSpec.serializer(), spec)).map { it.value.lowercase() }.toSet()

    private fun parts(spec: ConstraintSpec): List<ConstraintSpec>? = when (spec) {
        is ThermometerSpec -> spec.lines.map { spec.copy(id = null, lines = listOf(it)) }
        is ArrowsSpec -> spec.arrows.map { spec.copy(id = null, arrows = listOf(it)) }
        is KillerSpec -> spec.cages.map { spec.copy(id = null, cages = listOf(it)) }
        is GermanWhisperSpec -> spec.lines.map { spec.copy(id = null, lines = listOf(it)) }
        is DutchWhisperSpec -> spec.lines.map { spec.copy(id = null, lines = listOf(it)) }
        is WhisperSpec -> spec.lines.map { spec.copy(id = null, lines = listOf(it)) }
        is RenbanSpec -> spec.lines.map { spec.copy(id = null, lines = listOf(it)) }
        is ZipperSpec -> spec.lines.map { spec.copy(id = null, lines = listOf(it)) }
        is NabnerSpec -> spec.lines.map { spec.copy(id = null, lines = listOf(it)) }
        is ParityLineSpec -> spec.lines.map { spec.copy(id = null, lines = listOf(it)) }
        is RegionSumSpec -> spec.lines.map { spec.copy(id = null, lines = listOf(it)) }
        is PalindromeSpec -> spec.lines.map { spec.copy(id = null, lines = listOf(it)) }
        is BetweenSpec -> spec.lines.map { spec.copy(id = null, lines = listOf(it)) }
        is LittleKillerSpec -> spec.clues.map { spec.copy(id = null, clues = listOf(it)) }
        is KropkiSpec -> if (spec.negativeWhite || spec.negativeBlack) null
            else spec.white.map { KropkiSpec(white = listOf(it)) } + spec.black.map { KropkiSpec(black = listOf(it)) }
        is XvSpec -> if (spec.negative || spec.forbiddenSums.isNotEmpty()) null
            else spec.x.map { spec.copy(id = null, x = listOf(it), v = emptyList()) } + spec.v.map { spec.copy(id = null, x = emptyList(), v = listOf(it)) }
        else -> null
    }
}

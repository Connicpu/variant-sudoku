package dev.connie.sudoku.rules

import dev.connie.sudoku.grid.Grid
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
import dev.connie.sudoku.model.DutchFlatMatesSpec
import dev.connie.sudoku.model.ConsecutiveSpec
import dev.connie.sudoku.model.ConstraintSpec
import dev.connie.sudoku.model.DiagonalSpec
import dev.connie.sudoku.model.DisjointGroupsSpec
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
import dev.connie.sudoku.model.PseudokuSpec
import dev.connie.sudoku.model.ParitySpec
import dev.connie.sudoku.model.QuadrupleSpec
import dev.connie.sudoku.model.RegionSumSpec
import dev.connie.sudoku.model.RegionsSpec
import dev.connie.sudoku.model.RenbanSpec
import dev.connie.sudoku.model.RowsSpec
import dev.connie.sudoku.model.SandwichSpec
import dev.connie.sudoku.model.SkyscraperSpec
import dev.connie.sudoku.model.ThermometerSpec
import dev.connie.sudoku.model.WhisperSpec
import dev.connie.sudoku.model.ZipperSpec
import dev.connie.sudoku.model.XSumSpec
import dev.connie.sudoku.model.XvSpec

/**
 * Turns a [ConstraintSpec] into a live [Constraint].
 *
 * To add a variant: create a [ConstraintSpec] subtype and a [Constraint] class, then add
 * one branch here. The `when` is exhaustive, so a new spec does not compile until it is registered.
 */
object ConstraintRegistry {
    fun create(spec: ConstraintSpec, grid: Grid, index: Int): Constraint {
        val id = spec.id ?: "${typeName(spec)}-$index"
        return when (spec) {
            is RowsSpec -> RowsConstraint(id, grid)
            is ColumnsSpec -> ColumnsConstraint(id, grid)
            is BoxesSpec -> BoxesConstraint(id, grid)
            is RegionsSpec -> RegionsConstraint(id, grid)
            is KillerSpec -> KillerConstraint(id, grid, spec.cages, spec.unique)
            is ThermometerSpec -> ThermometerConstraint(id, grid, spec.lines, spec.slow)
            is ArrowsSpec -> ArrowConstraint(id, grid, spec.arrows.map { it.bulb to it.lines })
            is GermanWhisperSpec -> WhisperConstraint(id, grid, spec.lines, spec.minDifference, "german-whisper")
            is DutchWhisperSpec -> WhisperConstraint(id, grid, spec.lines, spec.minDifference, "dutch-whisper")
            is WhisperSpec -> WhisperConstraint(id, grid, spec.lines, spec.minDifference, "whisper")
            is RenbanSpec -> RenbanConstraint(id, grid, spec.lines)
            is ZipperSpec -> ZipperConstraint(id, grid, spec.lines)
            is NabnerSpec -> NabnerConstraint(id, grid, spec.lines)
            is ParityLineSpec -> ParityLineConstraint(id, grid, spec.lines)
            is RegionSumSpec -> RegionSumConstraint(id, grid, spec.lines)
            is PalindromeSpec -> PalindromeConstraint(id, grid, spec.lines, spec.counting)
            is BetweenSpec -> BetweenConstraint(id, grid, spec.lines)
            is EntropicSpec -> EntropicConstraint(id, grid, spec.lines, spec.groups)
            is ModularSpec -> ModularConstraint(id, grid, spec.lines)
            is KropkiSpec -> KropkiConstraint(
                id, grid, spec.white, spec.black, spec.negativeWhite, spec.negativeBlack,
            )
            is XvSpec -> XvConstraint(id, grid, spec.x, spec.v, spec.xSum, spec.vSum, spec.negative, spec.forbiddenSums)
            is ConsecutiveSpec -> ConsecutiveConstraint(id, grid, spec.edges, spec.negative)
            is InequalitySpec -> InequalityConstraint(id, grid, spec.less)
            is AntiKnightSpec -> AntiKnightConstraint(id, grid)
            is AntiKingSpec -> AntiKingConstraint(id, grid, spec.digits)
            is AdjacentSumSpec -> AdjacentSumConstraint(id, grid, spec.sums)
            is AntiBishopSpec -> DiagonalAttackConstraint(id, "anti-bishop", grid, spec.digits, "diagonal")
            is AntiQueenSpec -> DiagonalAttackConstraint(id, "anti-queen", grid, spec.digits, "queen's move")
            is DiagonalSpec -> DiagonalConstraint(id, grid, spec.which)
            is DisjointGroupsSpec -> DisjointGroupsConstraint(id, grid)
            is SandwichSpec -> SandwichConstraint(id, grid, spec.clues)
            is LittleKillerSpec -> LittleKillerConstraint(id, grid, spec.clues)
            is XSumSpec -> XSumConstraint(id, grid, spec.clues)
            is SkyscraperSpec -> SkyscraperConstraint(id, grid, spec.clues)
            is QuadrupleSpec -> QuadrupleConstraint(id, grid, spec.clues)
            is ParitySpec -> ParityConstraint(id, grid, spec.even, spec.odd)
            is MinMaxSpec -> MinMaxConstraint(id, grid, spec.minimum, spec.maximum)
            is ExtraRegionSpec -> ExtraRegionConstraint(id, grid, spec.regions)
            is CloneSpec -> CloneConstraint(id, grid, spec.pairs.map { it.cells to it.clones })
            is NegativeSumSpec -> NegativeSumConstraint(id, grid, spec.sums, spec.except)
            is NonconsecutiveSpec -> NonconsecutiveConstraint(id, grid, spec.cells)
            is DutchFlatMatesSpec -> DutchFlatMatesConstraint(id, grid, spec.digit, spec.above, spec.below)
            is CellSumSpec -> CellSumConstraint(id, grid, spec.groups)
            is PseudokuSpec -> PseudokuConstraint(id, grid, spec.houses)
        }
    }

    fun typeName(spec: ConstraintSpec): String = when (spec) {
        is RowsSpec -> "rows"
        is ColumnsSpec -> "columns"
        is BoxesSpec -> "boxes"
        is RegionsSpec -> "regions"
        is KillerSpec -> "killer"
        is ThermometerSpec -> "thermometer"
        is ArrowsSpec -> "arrow"
        is GermanWhisperSpec -> "german-whisper"
        is DutchWhisperSpec -> "dutch-whisper"
        is WhisperSpec -> "whisper"
        is RenbanSpec -> "renban"
        is ZipperSpec -> "zipper"
        is NabnerSpec -> "nabner"
        is ParityLineSpec -> "parity-line"
        is RegionSumSpec -> "region-sum"
        is PalindromeSpec -> "palindrome"
        is BetweenSpec -> "between"
        is EntropicSpec -> "entropic"
        is ModularSpec -> "modular"
        is KropkiSpec -> "kropki"
        is XvSpec -> "xv"
        is ConsecutiveSpec -> "consecutive"
        is InequalitySpec -> "inequality"
        is AntiKnightSpec -> "anti-knight"
        is AntiKingSpec -> "anti-king"
        is AdjacentSumSpec -> "adjacent-sum"
        is AntiBishopSpec -> "anti-bishop"
        is AntiQueenSpec -> "anti-queen"
        is DiagonalSpec -> "diagonal"
        is DisjointGroupsSpec -> "disjoint-groups"
        is SandwichSpec -> "sandwich"
        is LittleKillerSpec -> "little-killer"
        is XSumSpec -> "x-sum"
        is SkyscraperSpec -> "skyscraper"
        is QuadrupleSpec -> "quadruple"
        is ParitySpec -> "parity"
        is MinMaxSpec -> "min-max"
        is ExtraRegionSpec -> "extra-region"
        is CloneSpec -> "clone"
        is NegativeSumSpec -> "negative-sum"
        is NonconsecutiveSpec -> "nonconsecutive"
        is DutchFlatMatesSpec -> "dutch-flat-mates"
        is CellSumSpec -> "cell-sum"
        is PseudokuSpec -> "pseudoku"
    }
}

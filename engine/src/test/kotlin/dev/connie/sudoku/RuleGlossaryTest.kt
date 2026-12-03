package dev.connie.sudoku

import dev.connie.sudoku.model.AntiKingSpec
import dev.connie.sudoku.model.AntiKnightSpec
import dev.connie.sudoku.model.ArrowSpec
import dev.connie.sudoku.model.ArrowsSpec
import dev.connie.sudoku.model.BetweenSpec
import dev.connie.sudoku.model.BoxesSpec
import dev.connie.sudoku.model.CageSpec
import dev.connie.sudoku.model.CellSumGroupSpec
import dev.connie.sudoku.model.CellSumSpec
import dev.connie.sudoku.model.ClonePairSpec
import dev.connie.sudoku.model.CloneSpec
import dev.connie.sudoku.model.ColumnsSpec
import dev.connie.sudoku.model.ConsecutiveSpec
import dev.connie.sudoku.model.ConstraintSpec
import dev.connie.sudoku.model.DiagonalSpec
import dev.connie.sudoku.model.DigitEdge
import dev.connie.sudoku.model.DisjointGroupsSpec
import dev.connie.sudoku.model.DutchFlatMatesSpec
import dev.connie.sudoku.model.DutchWhisperSpec
import dev.connie.sudoku.model.EntropicSpec
import dev.connie.sudoku.model.ExtraRegionSpec
import dev.connie.sudoku.model.Fog
import dev.connie.sudoku.model.GermanWhisperSpec
import dev.connie.sudoku.model.InequalitySpec
import dev.connie.sudoku.model.KillerSpec
import dev.connie.sudoku.model.LineFeature
import dev.connie.sudoku.model.KropkiSpec
import dev.connie.sudoku.model.LittleKillerClueSpec
import dev.connie.sudoku.model.LittleKillerSpec
import dev.connie.sudoku.model.MinMaxSpec
import dev.connie.sudoku.model.ModularSpec
import dev.connie.sudoku.model.NabnerSpec
import dev.connie.sudoku.model.NegativeSumSpec
import dev.connie.sudoku.model.NonconsecutiveSpec
import dev.connie.sudoku.model.OutsideSpec
import dev.connie.sudoku.model.PalindromeSpec
import dev.connie.sudoku.model.ParityLineSpec
import dev.connie.sudoku.model.ParitySpec
import dev.connie.sudoku.model.PseudokuSpec
import dev.connie.sudoku.model.Puzzle
import dev.connie.sudoku.model.QuadrupleClueSpec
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
import dev.connie.sudoku.rules.ConstraintRegistry
import dev.connie.sudoku.rules.activeRules
import dev.connie.sudoku.rules.ruleBlurb
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RuleGlossaryTest {
    @Test
    fun everyRegisteredConstraintHasANameAndDefinition() {
        val types = LinkedHashSet<String>()
        for (spec in everySpec()) {
            val type = ConstraintRegistry.typeName(spec)
            assertTrue(types.add(type), "Duplicate type $type")
            val blurb = ruleBlurb(spec)
            assertTrue(blurb.name.isNotBlank(), type)
            assertTrue(blurb.definition.isNotBlank(), type)
            assertTrue(blurb.name.length <= 24, blurb.name)
        }
        val shown = activeRules(puzzle(everySpec(), fog = null)).map { it.name }
        assertEquals(types.size, shown.size)
        assertEquals("Fog of war", activeRules(puzzle(listOf(RowsSpec()), fog = Fog())).last().name)
    }

    @Test
    fun activeRulesFollowConstraintOrderAndSkipDuplicates() {
        val puzzle = puzzle(
            listOf(
                RowsSpec(),
                ColumnsSpec(),
                ThermometerSpec(lines = listOf(listOf("r1c1", "r1c2"))),
                RowsSpec(),
                AntiKnightSpec(),
            ),
            fog = Fog(lights = listOf("r1c1")),
        )
        assertEquals(
            listOf("Rows", "Columns", "Thermo", "Anti-knight", "Fog of war"),
            activeRules(puzzle).map { it.name },
        )
    }

    @Test
    fun aPlainThermoDoesNotMentionASlowThermo() {
        val plain = ruleBlurb(ThermometerSpec(lines = listOf(listOf("r1c1", "r1c2"))))
        assertFalse(plain.definition.contains("slow", ignoreCase = true))
        assertTrue(plain.definition.contains("increase"))
        val shown = activeRules(
            puzzle(listOf(ThermometerSpec(lines = listOf(listOf("r1c1", "r1c2")))), fog = null),
        ).single { it.name == "Thermo" }
        assertFalse(shown.definition.contains("slow", ignoreCase = true))
    }

    @Test
    fun aSlowThermoMentionsSlowAndNotTheStrictRule() {
        val slow = ruleBlurb(ThermometerSpec(lines = listOf(listOf("r1c1", "r1c2")), slow = true))
        assertTrue(slow.definition.contains("slow", ignoreCase = true))
        assertFalse(slow.definition.contains("increase"))
        val fromALine = puzzle(
            listOf(ThermometerSpec(lines = listOf(listOf("r1c1", "r1c2")))),
            fog = null,
        ).copy(features = listOf(LineFeature("t", listOf("r1c1", "r1c2"), "thermometer", slow = true)))
        val shown = activeRules(fromALine).single { it.name == "Thermo" }
        assertTrue(shown.definition.contains("slow", ignoreCase = true))
        assertFalse(shown.definition.contains("increase"))
    }

    @Test
    fun glossaryEntriesOmitSiblingVariantsThePuzzleDoesNotUse() {
        val white = ruleBlurb(KropkiSpec(white = listOf(DigitEdge(listOf("r1c1", "r1c2")))))
        assertFalse(white.definition.contains("black", ignoreCase = true))
        val killer = ruleBlurb(KillerSpec(cages = listOf(CageSpec(listOf("r1c1", "r1c2"), 3))))
        assertFalse(killer.definition.contains("otherwise"))
        assertFalse(killer.definition.contains("may repeat"))
        val xv = ruleBlurb(XvSpec(x = listOf(listOf("r1c1", "r1c2"))))
        assertFalse(xv.definition.contains("V "))
        val even = ruleBlurb(ParitySpec(even = listOf("r1c1")))
        assertFalse(even.definition.contains("odd", ignoreCase = true))
        val arrow = ruleBlurb(ArrowsSpec(arrows = listOf(ArrowSpec(listOf("r1c1"), listOf(listOf("r1c2"))))))
        assertFalse(arrow.definition.contains("several"))
        val negative = ruleBlurb(KropkiSpec(negativeWhite = true))
        assertTrue(negative.definition.contains("white"))
        assertFalse(negative.definition.contains("black", ignoreCase = true))
    }
}

private fun puzzle(specs: List<ConstraintSpec>, fog: Fog?) = Puzzle(
    id = "rules",
    title = "rules",
    rows = 9,
    cols = 9,
    digits = (1..9).toList(),
    boxRows = 3,
    boxCols = 3,
    constraints = specs,
    fog = fog,
)

private fun everySpec(): List<ConstraintSpec> = listOf(
    RowsSpec(), ColumnsSpec(), BoxesSpec(), RegionsSpec(),
    KillerSpec(cages = listOf(CageSpec(listOf("r1c1", "r1c2"), 3))),
    ThermometerSpec(lines = listOf(listOf("r1c1", "r1c2"))),
    ArrowsSpec(arrows = listOf(ArrowSpec(listOf("r1c1"), listOf(listOf("r1c1", "r1c2"))))),
    GermanWhisperSpec(lines = listOf(listOf("r1c1", "r1c2"))),
    DutchWhisperSpec(lines = listOf(listOf("r1c1", "r1c2"))),
    WhisperSpec(lines = listOf(listOf("r1c1", "r1c2")), minDifference = 3),
    RenbanSpec(lines = listOf(listOf("r1c1", "r1c2"))),
    ZipperSpec(lines = listOf(listOf("r1c1", "r1c2", "r1c3"))),
    NabnerSpec(lines = listOf(listOf("r1c1", "r1c2", "r1c3"))),
    ParityLineSpec(lines = listOf(listOf("r1c1", "r1c2", "r1c3"))),
    RegionSumSpec(lines = listOf(listOf("r1c1", "r1c2"))),
    PalindromeSpec(lines = listOf(listOf("r1c1", "r1c2", "r1c3"))),
    BetweenSpec(lines = listOf(listOf("r1c1", "r1c2", "r1c3"))),
    EntropicSpec(lines = listOf(listOf("r1c1", "r1c2", "r1c3"))),
    ModularSpec(lines = listOf(listOf("r1c1", "r1c2", "r1c3"))),
    KropkiSpec(white = listOf(DigitEdge(listOf("r1c1", "r1c2")))),
    XvSpec(x = listOf(listOf("r1c1", "r1c2"))),
    ConsecutiveSpec(edges = listOf(listOf("r1c1", "r1c2"))),
    InequalitySpec(less = listOf(listOf("r1c1", "r1c2"))),
    AntiKnightSpec(), AntiKingSpec(),
    DiagonalSpec(), DisjointGroupsSpec(),
    SandwichSpec(clues = listOf(OutsideSpec("top", 0, 0))),
    LittleKillerSpec(clues = listOf(LittleKillerClueSpec(listOf("r1c1", "r2c2"), 3))),
    XSumSpec(clues = listOf(OutsideSpec("left", 0, 10))),
    SkyscraperSpec(clues = listOf(OutsideSpec("top", 0, 2))),
    QuadrupleSpec(clues = listOf(QuadrupleClueSpec(listOf("r1c1", "r1c2", "r2c1", "r2c2"), listOf(1)))),
    ParitySpec(even = listOf("r1c1")),
    MinMaxSpec(minimum = listOf("r5c5"), maximum = listOf("r5c6")),
    ExtraRegionSpec(regions = listOf((1..9).map { "r1c$it" })),
    CloneSpec(pairs = listOf(ClonePairSpec(listOf("r1c1"), listOf("r2c1")))),
    NegativeSumSpec(sums = listOf(15)),
    NonconsecutiveSpec(),
    DutchFlatMatesSpec(),
    CellSumSpec(groups = listOf(CellSumGroupSpec(listOf("r1c1", "r1c2"), 9))),
    PseudokuSpec(houses = listOf("rows")),
)

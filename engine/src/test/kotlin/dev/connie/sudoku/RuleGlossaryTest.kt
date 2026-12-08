package dev.connie.sudoku

import dev.connie.sudoku.model.AdjacentSumSpec
import dev.connie.sudoku.model.AntiBishopSpec
import dev.connie.sudoku.model.AntiKingSpec
import dev.connie.sudoku.model.AntiKnightSpec
import dev.connie.sudoku.model.AntiQueenSpec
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
import dev.connie.sudoku.io.PuzzleJson
import dev.connie.sudoku.model.KillerSpec
import dev.connie.sudoku.model.LineFeature
import java.io.File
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
        assertEquals("Kropki (negative)", negative.name)
        assertTrue(negative.definition.contains("without a white dot"))
        assertFalse(negative.definition.contains("black", ignoreCase = true))
    }

    @Test
    fun negativeConsecutiveOnAntiKnightDoesNotClaimMarkedBars() {
        val blurb = ruleBlurb(ConsecutiveSpec(negative = true))
        assertEquals("Consecutive (negative)", blurb.name)
        assertTrue(blurb.name.length <= 24)
        assertTrue(blurb.definition.contains("without a marker"))
        assertTrue(blurb.definition.contains("cannot"))
        assertFalse(blurb.definition.contains("Marked neighbours are consecutive"))
        val shown = activeRules(
            puzzle(
                listOf(
                    RowsSpec(),
                    ColumnsSpec(),
                    BoxesSpec(),
                    AntiKnightSpec(),
                    ConsecutiveSpec(negative = true),
                ),
                fog = null,
            ),
        ).single { it.name.startsWith("Consecutive") }
        assertEquals(blurb, shown)
    }

    @Test
    fun negativeKropkiAndXvDescribeUnmarkedNeighbours() {
        val kropki = ruleBlurb(KropkiSpec(negativeWhite = true, negativeBlack = true))
        assertEquals("Kropki (negative)", kropki.name)
        assertTrue(kropki.definition.contains("without a white dot"))
        assertTrue(kropki.definition.contains("without a black dot"))
        assertFalse(kropki.definition.contains("joins"))
        val xv = ruleBlurb(XvSpec(negative = true, xSum = 3, vSum = 3))
        assertEquals("XV (negative)", xv.name)
        assertTrue(xv.definition.contains("cannot sum to 3"))
        assertFalse(xv.definition.contains("An X sums"))
        assertFalse(xv.definition.contains("A V sums"))
    }

    @Test
    fun catalogPuzzlesOnlyStateRulesTheirDataEnables() {
        val dir = listOf(
            File("/workspace/sudoku-catalog/site/puzzles"),
            File("/tmp/puzzles"),
            File("/workspace/catalog/puzzles"),
        ).firstOrNull { it.isDirectory && it.listFiles { f -> f.extension == "json" }.orEmpty().isNotEmpty() }
            ?: return
        val problems = mutableListOf<String>()
        for (file in dir.listFiles { f -> f.extension == "json" }.orEmpty()) {
            val puzzle = runCatching { PuzzleJson.decode(file.readText()) }.getOrNull() ?: continue
            val rules = activeRules(puzzle)
            fun line(prefix: String) = rules.singleOrNull { it.name.startsWith(prefix) }
            fun bad(message: String) { problems += "${file.name}: $message" }
            val consecutive = puzzle.constraints.filterIsInstance<ConsecutiveSpec>()
            if (consecutive.isNotEmpty()) {
                val shown = line("Consecutive")
                if (shown == null) bad("missing consecutive") else {
                    val negative = consecutive.any { it.negative }
                    val marked = consecutive.any { it.edges.isNotEmpty() }
                    if (negative && !shown.name.contains("negative")) bad("consecutive name ${shown.name}")
                    if (!negative && shown.name.contains("negative")) bad("consecutive name ${shown.name}")
                    if (negative && !marked && shown.definition.contains("Marked neighbours are consecutive")) {
                        bad(shown.definition)
                    }
                    if (!negative && shown.definition.contains("without a marker")) bad(shown.definition)
                }
            }
            val kropki = puzzle.constraints.filterIsInstance<KropkiSpec>()
            if (kropki.isNotEmpty()) {
                val shown = line("Kropki")
                if (shown == null) bad("missing kropki") else {
                    val negative = kropki.any { it.negativeWhite || it.negativeBlack }
                    if (negative != shown.name.contains("negative")) bad("kropki name ${shown.name}")
                    if (kropki.none { it.negativeWhite || it.white.isNotEmpty() } &&
                        shown.definition.contains("white", ignoreCase = true)
                    ) bad(shown.definition)
                    if (kropki.none { it.negativeBlack } && kropki.none { it.black.isNotEmpty() } &&
                        shown.definition.contains("black", ignoreCase = true)
                    ) bad(shown.definition)
                    if (kropki.none { it.white.isNotEmpty() } && shown.definition.contains("joins digits that differ")) {
                        bad(shown.definition)
                    }
                }
            }
            val xv = puzzle.constraints.filterIsInstance<XvSpec>()
            if (xv.isNotEmpty()) {
                val shown = line("XV")
                if (shown == null) bad("missing xv") else {
                    if (xv.any { it.negative } != shown.name.contains("negative")) bad("xv name ${shown.name}")
                    if (xv.none { it.x.isNotEmpty() } && shown.definition.contains("An X sums")) bad(shown.definition)
                    if (xv.none { it.v.isNotEmpty() } && shown.definition.contains("A V sums")) bad(shown.definition)
                }
            }
            val thermos = puzzle.constraints.filterIsInstance<ThermometerSpec>()
            if (thermos.isNotEmpty()) {
                val shown = line("Thermo")
                if (shown == null) bad("missing thermo") else {
                    val lines = puzzle.features.filterIsInstance<LineFeature>().filter { it.style == "thermometer" }
                    val slow = thermos.any { it.slow } || lines.any { it.slow }
                    if (slow && !shown.definition.contains("slow")) bad(shown.definition)
                    if (!slow && shown.definition.contains("slow", ignoreCase = true)) bad(shown.definition)
                    if (thermos.all { it.slow } && shown.definition.contains("strictly increase")) bad(shown.definition)
                }
            }
            val killers = puzzle.constraints.filterIsInstance<KillerSpec>()
            if (killers.isNotEmpty() && killers.all { !it.unique }) {
                val shown = line("Killer")
                if (shown == null) bad("missing killer") else if (shown.definition.contains("do not repeat")) {
                    bad(shown.definition)
                }
            }
        }
        assertTrue(problems.isEmpty(), problems.joinToString("\n"))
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
    AntiKnightSpec(), AntiKingSpec(digits = listOf(9)),
    AdjacentSumSpec(sums = listOf(9)),
    AntiBishopSpec(), AntiQueenSpec(digits = listOf(9)),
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

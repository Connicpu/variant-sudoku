package dev.connie.sudoku.generator

import dev.connie.sudoku.engine.load
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class BuilderTest {
    @Test
    fun symmetryIsDrawnWithTheSpecShares() {
        val r = Random(5)
        val counts = (0 until 20_000).groupingBy { Builder.drawSymmetry(r) }.eachCount()
        fun share(s: Symmetry?) = (counts[s] ?: 0) / 20_000.0
        assertEquals(0.30, share(Symmetry.Rot180), 0.02)
        assertEquals(0.15, share(Symmetry.MirrorH), 0.02)
        assertEquals(0.15, share(Symmetry.MirrorV), 0.02)
        assertEquals(0.10, share(Symmetry.Rot90), 0.02)
        assertEquals(0.30, share(null), 0.02)
    }

    @Test
    fun theFogWindowIsTopLeftHalfTheTime() {
        val r = Random(6)
        val counts = (0 until 20_000).groupingBy { Builder.drawWindow(r) }.eachCount()
        assertEquals(0.5, (counts[StartWindow.TopLeft] ?: 0) / 20_000.0, 0.02)
        for (w in StartWindow.entries - StartWindow.TopLeft) assertEquals(0.125, (counts[w] ?: 0) / 20_000.0, 0.02)
    }

    @Test
    fun theGridSearchHonoursAWishedThermometerAndGivens() {
        val wish = Clue.Thermo(listOf(9, 10, 11, 12, 13, 14, 15, 16, 17))
        val grid = assertNotNull(GridSearch(emptySet(), Random(3)).find(listOf(wish), mapOf(80 to 5)))
        assertEquals(5, grid[80])
        assertEquals((1..9).toList(), wish.path.map { grid[it] }, "a 9-cell thermometer must read 1 to 9")
        val design = Design(grid, emptySet(), listOf(wish), fog = false)
        val puzzle = design.puzzle("t", "t", emptyList())
        assertTrue(puzzle.load().validate(grid).isEmpty())
    }

    @Test
    fun walksAvoidPlacedCellsAndCrossings() {
        val placed = listOf(listOf(0, 10, 20))
        val space = ClueShapes.Space(placed)
        val walks = ClueShapes.thermoWalks(3..4, 1, space, null) { true }
        assertTrue(walks.isNotEmpty())
        assertTrue(walks.none { w -> w.any { it in placed[0] } })
        // 1-9 and 9-1 would cross the 0-10 diagonal in the same 2x2 block.
        assertTrue(walks.none { w -> w.zipWithNext().any { (a, b) -> setOf(a, b) == setOf(1, 9) } })
    }

    @Test
    fun catalogGuardResolvesSymlinks() {
        val root = java.nio.file.Files.createTempDirectory("guard")
        val catalog = root.resolve("catalog").toFile().apply { mkdirs() }
        val link = root.resolve("link")
        java.nio.file.Files.createSymbolicLink(link, catalog.toPath())
        assertTrue(insideCatalog(link.resolve("new/out").toFile(), catalog))
        assertTrue(insideCatalog(java.io.File(catalog, "x/../y"), catalog))
        assertFalse(insideCatalog(root.resolve("elsewhere").toFile(), catalog))
        assertFalse(insideCatalog(root.resolve("catalog-samples").toFile(), catalog))
    }

    @Test
    fun designedRecipesAndCatalogRows() {
        assertEquals(listOf("designed-thermo", "designed-knight-long-thermo", "designed-knight-arrow", "designed-fog-thermo"), DesignedRecipes.all.map { it.name })
        assertTrue(DesignedRecipes.all.all { it.profile == Difficulty.DesignedEasy })
        val thermo = DesignedRecipes.byName("designed-thermo")
        assertEquals(4..7, thermo.base.thermoCells)
        assertTrue(thermo.base.preferLongThermos)
        assertEquals(11, thermo.maxClues)
        val klt = DesignedRecipes.byName("designed-knight-long-thermo")
        assertEquals("knight-long-thermo", klt.base.name)
        assertEquals(0, klt.base.maxGivens)
        val puzzle = dev.connie.sudoku.model.Puzzle(id = "dsn-20261213-thermo-1", title = "Designed Warm Thermos", rows = 9, cols = 9, digits = (1..9).toList(), boxRows = 3, boxCols = 3,
            constraints = listOf(dev.connie.sudoku.model.RowsSpec(), dev.connie.sudoku.model.ColumnsSpec(), dev.connie.sudoku.model.BoxesSpec(), dev.connie.sudoku.model.AntiKnightSpec()))
        val row = GeneratorCli.designedEntry(puzzle, "2026-12-13T00:00:00Z")
        assertEquals("generated", row.source)
        assertEquals(2, row.difficulty)
        assertEquals("Generated: easy", row.rating)
        assertTrue("knight-move" in row.tags && "easy" in row.tags && "designed" in row.tags, row.tags.toString())
    }
}

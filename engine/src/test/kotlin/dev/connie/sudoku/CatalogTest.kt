package dev.connie.sudoku

import dev.connie.sudoku.catalog.CatalogFiles
import dev.connie.sudoku.catalog.CatalogTool
import dev.connie.sudoku.catalog.catalogIndexUrl
import dev.connie.sudoku.catalog.catalogPuzzleUrl
import dev.connie.sudoku.catalog.normalizeCatalogBase
import dev.connie.sudoku.catalog.variantTags
import dev.connie.sudoku.samples.SamplePuzzles
import org.junit.jupiter.api.Test
import java.nio.file.Files
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class CatalogTest {
    @Test
    fun urlsDropATrailingSlashAndIndexSuffix() {
        assertEquals("http://sudoku.home/index.json", catalogIndexUrl("http://sudoku.home/"))
        assertEquals("http://sudoku.home/index.json", catalogIndexUrl("http://sudoku.home/index.json"))
        assertEquals("http://sudoku.home/puzzles/thermo-4.json", catalogPuzzleUrl("http://sudoku.home", "thermo-4"))
        assertEquals("http://sudoku.home", normalizeCatalogBase("  http://sudoku.home/index.json  "))
    }

    @Test
    fun classicSampleIsTaggedClassicAndSamplerKeepsItsVariants() {
        assertEquals(listOf("classic"), variantTags(SamplePuzzles.byId("classic-4")))
        val tags = variantTags(SamplePuzzles.byId("sampler-6"))
        assertTrue("thermometer" in tags)
        assertTrue("arrow" in tags)
        assertTrue("killer" in tags)
        assertTrue("rows" !in tags)
    }

    @Test
    fun importWritesIndexAndPuzzleBody() {
        val root = Files.createTempDirectory("catalog").toFile()
        val input = root.resolve("warm.json")
        input.writeText(
            """
            {
              "size": 4,
              "title": "Warm",
              "author": "Ada",
              "ruleset": "Normal 4x4.",
              "grid": [
                [{"value": 1, "given": true}, {}, {}, {}],
                [{}, {}, {}, {}],
                [{}, {}, {}, {}],
                [{}, {}, {}, {}]
              ]
            }
            """.trimIndent(),
        )
        val out = root.resolve("cat")
        assertEquals(
            0,
            CatalogTool.run(
                arrayOf(
                    "--out", out.path,
                    "--input", input.path,
                    "--difficulty", "gentle",
                    "--source-url", "https://sudokupad.app/example",
                    "--tag", "ctc",
                ),
            ),
        )
        val index = CatalogFiles.read(out)
        val entry = index.puzzles.single()
        assertEquals("import-warm", entry.id)
        assertEquals("Warm", entry.title)
        assertEquals("Ada", entry.author)
        assertEquals("gentle", entry.difficulty)
        assertEquals("https://sudokupad.app/example", entry.sourceUrl)
        assertTrue("classic" in entry.tags)
        assertTrue("ctc" in entry.tags)
        val puzzle = CatalogFiles.readPuzzle(out, entry.id)
        assertEquals(1, puzzle.givens["r1c1"])
        assertFailsWith<IllegalArgumentException> {
            catalogPuzzleUrl("http://sudoku.home", "../secret")
        }
    }

    @Test
    fun sampleExportRoundTripsEveryBundledPuzzle() {
        val out = Files.createTempDirectory("samples").toFile()
        assertEquals(0, CatalogTool.run(arrayOf("--samples", "--out", out.path)))
        val index = CatalogFiles.read(out)
        assertEquals(SamplePuzzles.all.map { it.id }.toSet(), index.puzzles.map { it.id }.toSet())
        SamplePuzzles.all.forEach { sample ->
            assertEquals(sample, CatalogFiles.readPuzzle(out, sample.id))
        }
    }
}

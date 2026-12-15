package dev.connie.sudoku

import dev.connie.sudoku.catalog.CatalogFiles
import dev.connie.sudoku.catalog.CatalogIndex
import dev.connie.sudoku.catalog.CatalogTool
import dev.connie.sudoku.catalog.PuzzleSource
import dev.connie.sudoku.catalog.catalogIndexUrl
import dev.connie.sudoku.catalog.catalogPuzzleUrl
import dev.connie.sudoku.catalog.normalizeCatalogBase
import dev.connie.sudoku.catalog.variantTags
import dev.connie.sudoku.engine.load
import dev.connie.sudoku.io.PuzzleImporter
import dev.connie.sudoku.io.PuzzleJson
import dev.connie.sudoku.samples.SamplePuzzles
import org.junit.jupiter.api.Test
import java.nio.file.Files
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CatalogTest {
    @Test
    fun emptyServerIndexIsAnObjectWithAPuzzlesArray() {
        val index = PuzzleJson.json.decodeFromString(CatalogIndex.serializer(), """{"puzzles": []}""")
        assertEquals(0, index.puzzles.size)
        assertEquals("", index.updatedAt)
    }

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
        assertTrue("thermo" in tags)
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
                    "--difficulty", "2",
                    "--rating", "setter 4/5",
                    "--source-url", "https://sudokupad.app/example",
                    "--tag", "ctc",
                    "--video-url", "https://www.youtube.com/watch?v=example",
                    "--allow-non-unique",
                ),
            ),
        )
        val index = CatalogFiles.read(out)
        val entry = index.puzzles.single()
        assertEquals("import-warm", entry.id)
        assertEquals("Warm", entry.title)
        assertEquals("Ada", entry.author)
        assertEquals(2, entry.difficulty)
        assertEquals("setter 4/5", entry.rating)
        assertEquals("https://sudokupad.app/example", entry.sourceUrl)
        assertTrue("classic" in entry.tags)
        assertTrue("ctc" in entry.tags)
        assertEquals("https://www.youtube.com/watch?v=example", entry.videoUrl)
        val puzzle = CatalogFiles.readPuzzle(out, entry.id)
        assertEquals(1, puzzle.givens["r1c1"])
        assertFailsWith<IllegalArgumentException> {
            catalogPuzzleUrl("http://sudoku.home", "../secret")
        }
    }

    @Test
    fun nonUniquePuzzleIsRefusedUnlessAllowed() {
        val root = Files.createTempDirectory("nonunique").toFile()
        val input = root.resolve("open.json")
        input.writeText(PuzzleJson.encode(SamplePuzzles.byId("classic-4").copy(givens = mapOf("r1c1" to 1), solution = null)))
        val out = root.resolve("cat")
        assertEquals(CatalogTool.NOT_UNIQUE, CatalogTool.run(arrayOf("--out", out.path, "--puzzle", input.path)))
        assertFalse(out.resolve("index.json").exists())
        assertEquals(CatalogTool.OK, CatalogTool.run(arrayOf("--out", out.path, "--puzzle", input.path, "--allow-non-unique")))
        assertEquals(1, CatalogFiles.read(out).puzzles.size)
    }

    @Test
    fun uniquePuzzleIsAcceptedFromAFile() {
        val root = Files.createTempDirectory("unique").toFile()
        val input = root.resolve("classic.json")
        input.writeText(PuzzleJson.encode(SamplePuzzles.byId("classic-4")))
        val out = root.resolve("cat")
        assertEquals(0, CatalogTool.run(arrayOf("--out", out.path, "--puzzle", input.path, "--node-limit", "50000")))
        assertEquals("classic-4", CatalogFiles.read(out).puzzles.single().id)
    }

    @Test
    fun sudokuPadShortLinkUsesThePublicApiAndFpuzPrefix() {
        val payload = "N4IgzglgXgpiBcBOANCA5gJwgEwQbT1ADcBDAGwFc54BGVNCImAOwQBcMqBfZYHv3vyGCRfALrJCwgTOlyJU0XKVKFsles1c1yrRu2S9R+Yd1nVp/Vdk7r58WK5A"
        assertEquals("2ceny7avjt", PuzzleSource.sudokuPadShortId("https://sudokupad.app/2ceny7avjt"))
        assertNull(PuzzleSource.sudokuPadShortId("https://f-puzzles.com/?load=$payload"))
        val fetched = mutableListOf<String>()
        val text = PuzzleSource.resolve("https://sudokupad.app/2ceny7avjt") { url ->
            fetched += url
            "fpuz$payload"
        }
        assertEquals("https://sudokupad.app/api/puzzle/2ceny7avjt", fetched.single())
        assertEquals(9, PuzzleImporter.import(text).puzzle.rows)
        assertEquals(1, PuzzleImporter.import("fpuz$payload").puzzle.givens["r1c1"])
    }

    @Test
    fun difficultyMustBeOneToFive() {
        assertEquals(CatalogTool.USAGE, CatalogTool.run(arrayOf("--puzzle", "x", "--difficulty", "gentle")))
        assertEquals(CatalogTool.USAGE, CatalogTool.run(arrayOf("--puzzle", "x", "--difficulty", "6")))
    }

    @Test
    fun fogLightImportsAndACorrectDigitLiftsOrthogonalFog() {
        val imported = PuzzleImporter.import(
            """
            {"size":4,"title":"Mist","author":"Ada","ruleset":"Fog of war.",
             "solution":[1,2,3,4,3,4,1,2,2,1,4,3,4,3,2,1],
             "grid":[[{},{},{},{}],[{},{},{},{}],[{},{},{},{}],[{},{},{},{}]],
             "foglight":["R1C1"]}
            """.trimIndent(),
        )
        assertEquals(listOf("r1c1"), imported.puzzle.fog?.lights)
        assertTrue("fog-of-war" in variantTags(imported.puzzle))
        val started = dev.connie.sudoku.state.PlayState.start(imported.puzzle)
        assertTrue(started.showsCell(imported.puzzle, 0))
        assertFalse(started.showsCell(imported.puzzle, 1))
        val correct = started.enterDigit(imported.puzzle.load(), 1, 2)
        assertTrue(correct.showsCell(imported.puzzle, 1))
        assertTrue(correct.showsCell(imported.puzzle, 2))
        assertTrue(correct.showsCell(imported.puzzle, 4))
        assertTrue(correct.showsCell(imported.puzzle, 5))
        assertTrue(correct.showsCell(imported.puzzle, 6))
        val wrong = started.enterDigit(imported.puzzle.load(), 1, 3)
        assertFalse(wrong.showsCell(imported.puzzle, 1))
        assertFalse(correct.undo().showsCell(imported.puzzle, 1))
    }

    @Test
    fun badPuzzleTextExitsWithImportCode() {
        val out = Files.createTempDirectory("bad").toFile()
        assertEquals(CatalogTool.IMPORT, CatalogTool.run(arrayOf("--out", out.path, "--puzzle", "{not json")))
        assertEquals(CatalogTool.USAGE, CatalogTool.run(arrayOf("--nope")))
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

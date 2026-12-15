package dev.connie.sudoku

import dev.connie.sudoku.catalog.CatalogEntry
import dev.connie.sudoku.catalog.CatalogFiles
import dev.connie.sudoku.catalog.CatalogIndex
import dev.connie.sudoku.catalog.OriginFilter
import dev.connie.sudoku.catalog.PuzzleOrigin
import dev.connie.sudoku.io.PuzzleJson
import dev.connie.sudoku.model.GeneratorInfo
import dev.connie.sudoku.samples.SamplePuzzles
import org.junit.jupiter.api.Test
import java.nio.file.Files
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PuzzleOriginTest {
    @Test
    fun indexRowsWithoutSourceAreHumanSet() {
        val index = PuzzleJson.json.decodeFromString(
            CatalogIndex.serializer(),
            """
            {"puzzles": [
              {"id": "old", "title": "Old row", "tags": ["thermo"]},
              {"id": "gen", "title": "New row", "source": "generated"},
              {"id": "hand", "title": "Hand row", "source": "human"},
              {"id": "odd", "title": "Odd row", "source": "Generated "}
            ]}
            """.trimIndent(),
        )
        val origins = index.puzzles.associate { it.id to it.origin }
        assertEquals(PuzzleOrigin.Human, origins["old"])
        assertEquals(PuzzleOrigin.Generated, origins["gen"])
        assertEquals(PuzzleOrigin.Human, origins["hand"])
        assertEquals(PuzzleOrigin.Generated, origins["odd"])
    }

    @Test
    fun humanRowsDoNotWriteASourceField() {
        val text = PuzzleJson.json.encodeToString(CatalogEntry.serializer(), CatalogEntry(id = "a", title = "A"))
        assertFalse("source" in text)
        val generated = PuzzleJson.json.encodeToString(
            CatalogEntry.serializer(),
            CatalogEntry(id = "b", title = "B", source = "generated"),
        )
        assertTrue("\"source\": \"generated\"" in generated)
    }

    @Test
    fun originFilterSplitsTheList() {
        assertTrue(OriginFilter.All.matches(PuzzleOrigin.Human))
        assertTrue(OriginFilter.All.matches(PuzzleOrigin.Generated))
        assertTrue(OriginFilter.Human.matches(PuzzleOrigin.Human))
        assertFalse(OriginFilter.Human.matches(PuzzleOrigin.Generated))
        assertTrue(OriginFilter.Generated.matches(PuzzleOrigin.Generated))
        assertFalse(OriginFilter.Generated.matches(PuzzleOrigin.Human))
    }

    @Test
    fun puzzleFileKeepsSourceAndGeneratorInfo() {
        val info = GeneratorInfo(tool = "test", recipe = "thermo", seed = 7, grade = "easy", rounds = 8)
        val puzzle = SamplePuzzles.byId("thermo-4").copy(source = "generated", generator = info)
        val back = PuzzleJson.decode(PuzzleJson.encode(puzzle))
        assertEquals("generated", back.source)
        assertEquals(info, back.generator)
        assertEquals(PuzzleOrigin.Generated, PuzzleOrigin.parse(back.source))

        val plain = PuzzleJson.decode(PuzzleJson.encode(SamplePuzzles.byId("thermo-4")))
        assertNull(plain.source)
        assertNull(plain.generator)
        assertEquals(PuzzleOrigin.Human, PuzzleOrigin.parse(plain.source))
    }

    @Test
    fun catalogFilesKeepTheSourceOnTheIndexRow() {
        val dir = Files.createTempDirectory("origin").toFile()
        try {
            val puzzle = SamplePuzzles.byId("classic-4").copy(source = "generated")
            CatalogFiles.writePuzzle(dir, puzzle, CatalogEntry(id = puzzle.id, title = puzzle.title, source = "generated"))
            val row = CatalogFiles.read(dir).puzzles.single()
            assertEquals(PuzzleOrigin.Generated, row.origin)
            assertEquals("generated", CatalogFiles.readPuzzle(dir, puzzle.id).source)
        } finally {
            dir.deleteRecursively()
        }
    }
}

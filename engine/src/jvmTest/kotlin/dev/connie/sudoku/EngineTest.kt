package dev.connie.sudoku

import dev.connie.sudoku.engine.load
import dev.connie.sudoku.io.ImportException
import dev.connie.sudoku.io.LzString
import dev.connie.sudoku.io.PuzzleImporter
import dev.connie.sudoku.io.PuzzleJson
import dev.connie.sudoku.model.EMPTY
import dev.connie.sudoku.samples.SamplePuzzles
import dev.connie.sudoku.solver.Solver
import dev.connie.sudoku.state.PlayState
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class EngineTest {
    @Test
    fun lzStringMatchesFpuzzlesVectors() {
        assertEquals("Hello, Sudoku!", LzString.decompressFromBase64("BIUwNmD2A0AEDKBXAJpA1oghEA=="))
        assertEquals(
            "A".repeat(200),
            LzString.decompressFromBase64("II18ZXTt/DFOS1Mg"),
        )
        assertEquals(
            "digits 1-9 and symbols +/=:$",
            LzString.decompressFromBase64("CYSw5iAuDOAECMBaAnLAhgO2LaBPAtgEYD2ANnANQD0AvAFwAkQA"),
        )
        val uri = "II18ZXTt-DFOS1Mg"
        assertEquals("A".repeat(200), LzString.decompressFromEncodedURIComponent(uri))
        val fp = "N4IgzglgXgpiBcBOANCA5gJwgEwQbT1ADcBDAGwFc54BGVNCImAOwQBcMqBfZYHv3vyGCRfALrJCwgTOlyJU0XKVKFsles1c1yrRu2S9R+Yd1nVp/Vdk7r58WK5A"
        val json = LzString.decompressFromBase64(fp)
        assertNotNull(json)
        assertTrue(json.contains("\"size\":9"))
    }

    @Test
    fun importsFpuzzlesJsonAndCompressedLink() {
        val raw = """
            {
              "size": 4,
              "title": "Warm",
              "author": "Ada",
              "ruleset": "Standard 4x4.<br>Thermo increases.",
              "grid": [
                [{"value": 1, "given": true}, {}, {}, {"value": 4, "given": true}],
                [{}, {"value": 4, "given": true}, {}, {}],
                [{}, {}, {}, {}],
                [{}, {}, {}, {}]
              ],
              "thermometer": [{"lines": [["R1C1", "R1C2", "R1C3"]]}],
              "cage": [{"cells": ["R2C1", "R2C2"], "value": "7"}],
              "difference": [{"cells": ["R4C1", "R4C2"]}],
              "odd": [{"cell": "R3C1"}],
              "even": [{"cell": "R3C2"}],
              "negative": ["ratio"],
              "antiknight": true,
              "diagonal+": true,
              "text": [{"cells": ["R4C4"], "value": "note"}],
              "zipperline": [{"lines": [["R1C4", "R2C4"]]}]
            }
        """.trimIndent()
        val imported = PuzzleImporter.import(raw)
        assertEquals("Warm", imported.puzzle.title)
        assertEquals("Ada", imported.puzzle.author)
        assertTrue(imported.puzzle.rules!!.contains("Thermo increases."))
        assertEquals(1, imported.puzzle.givens["r1c1"])
        assertEquals(4, imported.puzzle.givens["r2c2"])
        assertTrue(imported.puzzle.constraints.any { it is dev.connie.sudoku.model.ThermometerSpec })
        assertTrue(imported.puzzle.constraints.any { it is dev.connie.sudoku.model.KillerSpec })
        assertTrue(imported.puzzle.constraints.any { it is dev.connie.sudoku.model.KropkiSpec })
        assertTrue(imported.puzzle.constraints.any { it is dev.connie.sudoku.model.ParitySpec })
        assertTrue(imported.puzzle.constraints.any { it is dev.connie.sudoku.model.AntiKnightSpec })
        assertTrue(imported.puzzle.constraints.any { it is dev.connie.sudoku.model.DiagonalSpec })
        assertTrue(imported.puzzle.constraints.any { it is dev.connie.sudoku.model.ZipperSpec })
        assertTrue(imported.puzzle.features.any { it is dev.connie.sudoku.model.LineFeature && it.style == "zipper" })

        val fromLink = PuzzleImporter.import(
            "https://f-puzzles.com/?load=N4IgzglgXgpiBcBOANCA5gJwgEwQbT1ADcBDAGwFc54BGVNCImAOwQBcMqBfZYHv3vyGCRfALrJCwgTOlyJU0XKVKFsles1c1yrRu2S9R+Yd1nVp/Vdk7r58WK5A",
        )
        assertEquals(9, fromLink.puzzle.rows)
        assertEquals(1, fromLink.puzzle.givens["r1c1"])

        val padLink = PuzzleImporter.import(
            "https://sudokupad.app/?puzzleid=fpuzzles" +
                "N4IgzglgXgpiBcBOANCA5gJwgEwQbT1ADcBDAGwFc54BGVNCImAOwQBcMqBfZYHv3vyGCRfALrJCwgTOlyJU0XKVKFsles1c1yrRu2S9R+Yd1nVp/Vdk7r58WK5A",
        )
        assertEquals(1, padLink.puzzle.givens["r1c1"])
    }

    @Test
    fun importsSudokuPadCellsObject() {
        val raw = """
            {
              "size": 4,
              "metadata": {"title": "Pad", "author": "Bo", "rules": "Rows and columns."},
              "cells": ["1", ".", ".", "4", ".", "4", ".", ".", ".", ".", ".", ".", "4", ".", ".", "1"],
              "cages": [{"cells": ["r1c1", "r1c2"], "value": "3"}]
            }
        """.trimIndent()
        val imported = PuzzleImporter.import(raw)
        assertEquals("Pad", imported.puzzle.title)
        assertEquals(1, imported.puzzle.givens["r1c1"])
        assertTrue(imported.puzzle.constraints.any { it is dev.connie.sudoku.model.KillerSpec })
    }

    @Test
    fun rejectsAShortIdWithNoPayload() {
        assertFailsWith<ImportException> {
            PuzzleImporter.import("https://sudokupad.app/abc123")
        }
    }

    @Test
    fun puzzleJsonRoundTripsSamples() {
        for (sample in SamplePuzzles.all) {
            val again = PuzzleJson.decode(PuzzleJson.encode(sample))
            assertEquals(sample, again)
        }
    }

    @Test
    fun playStatePencilUndoTimerAndSave() {
        val puzzle = SamplePuzzles.byId("classic-4")
        val started = PlayState.start(puzzle, nowEpochMillis = 1_000)
        assertEquals(1, started.values[0])
        assertTrue(started.timerRunning)
        assertEquals(0, started.displayedElapsed(1_000))
        assertEquals(1_500, started.displayedElapsed(2_500))
        val paused = started.pauseTimer(2_500)
        assertEquals(1_500, paused.displayedElapsed(9_000))
        assertFalse(paused.timerRunning)

        val edited = started.enterDigit(puzzle.load(), index = 2, digit = 3)
        assertEquals(3, edited.values[2])
        assertEquals(started.values, edited.undo.last().values)
        val marked = edited.clearCell(puzzle.load(), 2).toggleCorner(puzzle.load(), 2, 3).toggleCenter(puzzle.load(), 2, 4)
        assertEquals(listOf(3), marked.cornerMarks[2])
        assertEquals(listOf(4), marked.centerMarks[2])
        val undone = marked.undo()
        assertTrue(undone.centerMarks[2].isEmpty())
        val redone = undone.redo()
        assertEquals(listOf(4), redone.centerMarks[2])
        val givenLocked = started.enterDigit(puzzle.load(), index = 0, digit = 2)
        assertEquals(started.values, givenLocked.values)

        val restored = PuzzleJson.decodeState(PuzzleJson.encode(marked))
        assertEquals(marked, restored)
    }

    @Test
    fun sampleSolutionsAreAcceptedAndBrokenGridsAreNot() {
        for (sample in SamplePuzzles.all) {
            val solution = sample.solution ?: continue
            val loaded = sample.load()
            assertTrue(
                loaded.validate(solution.toIntArray()).isEmpty(),
                "${sample.id}: ${loaded.validate(solution.toIntArray()).joinToString { it.message }}",
            )
            val broken = solution.toIntArray()
            val target = broken.indexOfFirst { it != EMPTY }
            broken[target] = sample.digits.first { it != broken[target] }
            assertTrue(loaded.validate(broken).isNotEmpty(), sample.id)
        }
    }

    @Test
    fun classicPuzzlesHaveAUniqueSolution() {
        val four = SamplePuzzles.byId("classic-4").load()
        val solved4 = Solver(four, limit = 2, nodeLimit = 50_000).solve()
        assertEquals(1, solved4.solutions.size, "nodes=${solved4.nodes}")
        assertEquals(four.puzzle.solution, solved4.solutions.single())

        val nine = SamplePuzzles.byId("classic-9").load()
        val solved9 = Solver(nine, limit = 2, nodeLimit = 200_000).solve()
        assertEquals(1, solved9.solutions.size, "nodes=${solved9.nodes} complete=${solved9.complete}")
        assertTrue(nine.validate(solved9.solutions.single().toIntArray()).isEmpty())
    }
}

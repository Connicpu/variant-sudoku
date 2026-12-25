package dev.connie.sudoku

import dev.connie.sudoku.engine.load
import dev.connie.sudoku.io.PuzzleJson
import dev.connie.sudoku.model.BuildTrace
import dev.connie.sudoku.model.TraceArrow
import dev.connie.sudoku.model.TraceBeat
import dev.connie.sudoku.model.TraceClue
import dev.connie.sudoku.model.TraceStep
import dev.connie.sudoku.progress.contentHash
import dev.connie.sudoku.replay.BuildReplay
import dev.connie.sudoku.samples.SamplePuzzles
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BuildTraceTest {
    private fun sampleTrace(): BuildTrace = BuildTrace(
        clues = listOf(
            TraceClue("thermo-0", "thermometer", listOf("r1c1", "r1c2", "r1c3", "r1c4")),
            TraceClue("given:r2c1", "given", listOf("r2c1"), 3),
        ),
        beats = listOf(
            TraceBeat(
                index = 1,
                caption = "A thermometer is drawn.",
                added = listOf("thermo-0"),
                steps = listOf(
                    TraceStep(
                        kind = "place",
                        cell = "r1c1",
                        digit = 1,
                        technique = "naked-single",
                        sources = listOf("thermometer-3#0"),
                        considered = listOf("r1c1", "r1c2", "r1c3", "r1c4"),
                        arrows = listOf(TraceArrow("r1c2", "r1c1")),
                        caption = "The thermometer places 1 in r1c1.",
                        marks = listOf(dev.connie.sudoku.model.TraceMarks("r1c1", listOf(1))),
                    ),
                    TraceStep(
                        kind = "eliminate",
                        cell = "r1c2",
                        digits = listOf(1),
                        technique = "sees",
                        caption = "Seeing a placed digit from the houses removes 1 from r1c2, leaving 2, 3, 4.",
                        marks = listOf(dev.connie.sudoku.model.TraceMarks("r1c2", listOf(1, 2, 3, 4))),
                        struck = listOf(1),
                    ),
                ),
            ),
            TraceBeat(
                index = 2,
                caption = "A given 3 appears in r2c1.",
                added = listOf("given:r2c1"),
            ),
        ),
    )

    @Test
    fun contentHashIgnoresTheBuildTrace() {
        val puzzle = SamplePuzzles.byId("thermo-4")
        val traced = puzzle.copy(buildTrace = sampleTrace())
        assertEquals(puzzle.contentHash(), traced.contentHash())
        assertEquals(puzzle.contentHash(), traced.copy(title = "Other").contentHash())
    }

    @Test
    fun jsonOmitsAMissingTraceAndRoundTripsAPresentOne() {
        val puzzle = SamplePuzzles.byId("thermo-4")
        val plain = PuzzleJson.encode(puzzle)
        assertFalse("buildTrace" in plain)
        val traced = puzzle.copy(buildTrace = sampleTrace())
        val encoded = PuzzleJson.encode(traced)
        assertTrue("buildTrace" in encoded)
        val decoded = PuzzleJson.decode(encoded)
        assertEquals(traced.buildTrace, decoded.buildTrace)
        assertEquals(puzzle.contentHash(), decoded.contentHash())
        assertNull(PuzzleJson.decode(plain).buildTrace)
    }

    @Test
    fun replayStartsEmptyThenAddsCluesAndPlacesDigits() {
        val puzzle = SamplePuzzles.byId("thermo-4").copy(buildTrace = sampleTrace())
        val replay = assertNotNull(BuildReplay.of(puzzle))
        assertTrue(replay.frames.size >= 4)
        val open = replay.frame(0)
        assertTrue(open.puzzle.features.isEmpty())
        assertTrue(open.puzzle.givens.isEmpty())
        assertEquals(-1, open.play.values[0])
        val drawn = replay.frames.first { it.addedCells.isNotEmpty() }
        assertEquals("clue", drawn.kind)
        val afterClue = replay.frames.first { it.puzzle.features.isNotEmpty() }
        assertTrue(afterClue.puzzle.features.isNotEmpty())
        val narrowed = replay.frames.first { it.kind == "eliminate" }
        assertEquals(listOf(1), narrowed.struck)
        assertEquals(listOf(1, 2, 3, 4), narrowed.marks[1])
        val placed = replay.frames.first { it.placedCell == 0 }
        assertEquals(1, placed.placedDigit)
        assertEquals(1, placed.play.values[0])
        assertEquals(replay.lastIndex, replay.next(replay.lastIndex))
        assertEquals(0, replay.previous(0))
        assertEquals(1, replay.next(0))
        val end = replay.frame(replay.lastIndex)
        assertEquals(3, end.play.values[puzzle.loadIndex("r2c1")])
    }
}

private fun dev.connie.sudoku.model.Puzzle.loadIndex(address: String): Int =
    load().grid.indexOf(address)

package dev.connie.sudoku.generator

import dev.connie.sudoku.io.PuzzleJson
import dev.connie.sudoku.progress.contentHash
import dev.connie.sudoku.replay.BuildReplay
import dev.connie.sudoku.samples.SamplePuzzles
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class BuildTraceGenTest {
    @Test
    fun aThermoPuzzleGetsATraceThatReplaysWithoutChangingTheHash() {
        val puzzle = SamplePuzzles.byId("thermo-4")
        val hash = puzzle.contentHash()
        val traced = BuildTraceGen.attach(puzzle)
        assertEquals(hash, traced.contentHash())
        val trace = assertNotNull(traced.buildTrace)
        assertTrue(trace.beats.isNotEmpty())
        assertTrue(trace.clues.any { it.kind == "thermometer" })
        assertTrue(trace.beats.any { beat -> beat.steps.any { it.kind == "place" } })
        assertTrue(trace.beats.any { beat -> beat.added.isEmpty() && beat.steps.any { it.kind == "stuck" } })
        assertTrue(trace.beats.flatMap { it.steps }.any { it.marks.isNotEmpty() })
        assertTrue(trace.beats.flatMap { it.steps }.none { "#" in it.caption || "thermometer-" in it.caption })
        assertTrue(trace.beats.all { it.added.size <= 1 })
        val encoded = PuzzleJson.encode(traced)
        val decoded = PuzzleJson.decode(encoded)
        assertEquals(hash, decoded.contentHash())
        assertEquals(trace.beats.size, decoded.buildTrace?.beats?.size)
        val replay = assertNotNull(BuildReplay.of(decoded))
        assertTrue(replay.frames.size > trace.beats.size)
        val last = replay.frame(replay.lastIndex)
        val filled = last.play.values.count { it != -1 }
        assertTrue(filled >= puzzle.givens.size)
    }

    @Test
    fun randomRecipeOutputStaysFreeOfATrace() {
        val generated = generateOne()
        assertEquals(null, generated.puzzle.buildTrace)
        val encoded = PuzzleJson.encode(generated.puzzle)
        assertTrue("buildTrace" !in encoded)
    }

    private fun generateOne(): Generated {
        var seed = 100L
        while (true) {
            Generator(Recipes.byName("thermo"), seed).generate("pin-thermo", "Pin thermo")?.let { return it }
            seed++
        }
    }
}

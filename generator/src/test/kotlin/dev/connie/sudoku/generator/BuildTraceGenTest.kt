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
        assertTrue(trace.beats.flatMap { it.steps }.any { it.marks.any { mark -> mark.style != "corner" } })
        val boxSteps = trace.beats.flatMap { it.steps }.filter { it.technique in setOf("pointing", "claiming", "clue-pointing") }
        if (boxSteps.isNotEmpty()) {
            assertTrue(boxSteps.any { step -> step.marks.any { it.style == "corner" } })
        }
        assertTrue(trace.beats.flatMap { it.steps }.filter { it.technique == "thermometer" }.all { step ->
            step.marks.none { it.style == "corner" }
        })
        assertTrue(trace.beats.flatMap { it.steps }.none { "#" in it.caption || "thermometer-" in it.caption })
        assertTrue(trace.beats.all { it.added.size <= 1 })
        val thermos = trace.clues.filter { it.kind == "thermometer" }
        val clueSteps = trace.beats.flatMap { it.steps }.filter { it.technique == "thermometer" }
        assertTrue(clueSteps.isNotEmpty())
        for (step in clueSteps) {
            val owner = thermos.firstOrNull { step.cell in it.cells }
            assertNotNull(owner, step.caption)
            val foreign = step.considered.filter { it !in owner.cells }
            assertTrue(foreign.isEmpty(), "${step.caption} considered $foreign outside ${owner.cells}")
            assertTrue(step.arrows.all { it.from in owner.cells && it.to == step.cell }, "${step.caption} arrows ${step.arrows}")
        }
        val repeated = trace.beats.flatMap { it.steps }.map { it.caption }.filter { caption ->
            Regex("""(?i)thermometer from the thermometer|arrow from the arrow|cage from the cage""").containsMatchIn(caption)
        }
        assertTrue(repeated.isEmpty(), repeated.toString())
        assertTrue(trace.beats.flatMap { it.steps }.filter { it.kind == "place" }.none { step ->
            step.marks.any { it.cell == step.cell }
        })
        val firstStuck = trace.beats.first { it.steps.any { step -> step.kind == "stuck" } }
        val placedClueCells = trace.beats.takeWhile { it.index < firstStuck.index }
            .flatMap { it.added }
            .flatMap { id -> trace.clues.first { it.id == id }.cells }
            .toSet()
        val stuck = firstStuck.steps.single()
        assertTrue(stuck.considered.isNotEmpty())
        for (mark in stuck.marks) {
            val onClue = mark.cell in placedClueCells
            val narrowed = mark.digits.size < puzzle.digits.size
            assertTrue(onClue || narrowed, "stuck cell ${mark.cell} is off the placed clues and still has ${mark.digits}")
        }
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

package dev.connie.sudoku.generator

import dev.connie.sudoku.engine.load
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

    @Test
    fun eliminationsAndAhaNeverTargetAlreadyFilledCellsOrPostSolveBeats() {
        val base = SamplePuzzles.byId("thermo-4")
        val baseTrace = BuildTraceGen.generate(base)
        assertNoPostFillEliminations(baseTrace, base.cellCount)

        // Add an extra given after the clues that already solve all cells: its beat must
        // keep the added clue and caption, emit no elim/aha/place steps, and never emit stuck.
        val solved = base.solution ?: error("thermo-4 should have a solution")
        val loaded = base.load()
        val extraCell = (0 until base.cellCount).first { loaded.grid.cellOf(it).toAddress() !in base.givens }
        val extraAddress = loaded.grid.cellOf(extraCell).toAddress()
        val withExtra = base.copy(givens = base.givens + (extraAddress to solved[extraCell]))
        val extraId = "given:$extraAddress"
        val order = BuildTraceGen.items(base).map { it.id } + extraId
        val trace = BuildTraceGen.generate(withExtra, order)
        assertNoPostFillEliminations(trace, withExtra.cellCount)

        val lastBeat = trace.beats.last()
        assertEquals(listOf(extraId), lastBeat.added)
        assertTrue(lastBeat.caption.isNotBlank())
        assertTrue(
            lastBeat.steps.none { it.kind in setOf("eliminate", "aha", "place", "stuck") },
            "post-solve beat should emit no solver steps, got ${lastBeat.steps.map { it.kind }}",
        )
    }

    private fun assertNoPostFillEliminations(trace: dev.connie.sudoku.model.BuildTrace, cellCount: Int) {
        val clues = trace.clues.associateBy { it.id }
        val filled = HashSet<String>()
        for (beat in trace.beats) {
            if (filled.size >= cellCount) {
                assertTrue(
                    beat.steps.none { it.kind in setOf("eliminate", "aha", "place", "stuck") },
                    "beat ${beat.index} emitted solver steps after grid was full: ${beat.steps.map { it.kind }}",
                )
            }
            for (id in beat.added) {
                val clue = clues[id]
                if (clue?.kind == "given") filled.addAll(clue.cells)
            }
            for (step in beat.steps) {
                when (step.kind) {
                    "eliminate", "aha" -> assertTrue(
                        step.cell !in filled,
                        "beat ${beat.index} emitted ${step.kind} on already-filled cell ${step.cell}",
                    )
                    "place" -> step.cell?.let { filled.add(it) }
                    "stuck" -> assertTrue(
                        filled.size < cellCount,
                        "beat ${beat.index} emitted stuck when grid was already full",
                    )
                }
            }
        }
    }

    private fun generateOne(): Generated {
        var seed = 100L
        while (true) {
            Generator(Recipes.byName("thermo"), seed).generate("pin-thermo", "Pin thermo")?.let { return it }
            seed++
        }
    }
}

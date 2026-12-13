package dev.connie.sudoku

import dev.connie.sudoku.engine.load
import dev.connie.sudoku.io.PuzzleImporter
import dev.connie.sudoku.io.PuzzleJson
import dev.connie.sudoku.model.Fog
import dev.connie.sudoku.model.FogTrigger
import dev.connie.sudoku.progress.contentHash
import dev.connie.sudoku.samples.SamplePuzzles
import dev.connie.sudoku.state.PlayState
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class FogTriggerTest {
    private val base = SamplePuzzles.byId("classic-4")

    @Test
    fun flagDefaultsToOffAndIsNotWritten() {
        assertFalse(FogTrigger(listOf("r1c1"), listOf("r1c1")).requiresReveal)
        val puzzle = base.copy(fog = Fog(triggers = listOf(FogTrigger(listOf("r1c3"), listOf("r1c3")))))
        assertFalse(PuzzleJson.encode(puzzle).contains("requiresReveal"))
    }

    @Test
    fun flagRoundTripsThroughJson() {
        val puzzle = base.copy(
            fog = Fog(triggers = listOf(FogTrigger(listOf("r1c3"), listOf("r1c3"), requiresReveal = true))),
        )
        val text = PuzzleJson.encode(puzzle)
        assertTrue(text.contains("\"requiresReveal\": true"))
        assertEquals(puzzle.fog, PuzzleJson.decode(text).fog)
    }

    @Test
    fun contentHashIgnoresTheFlagWhenOffAndChangesWhenOn() {
        val plain = base.copy(fog = Fog(triggers = listOf(FogTrigger(listOf("r1c3"), listOf("r1c3")))))
        val explicitOff = base.copy(
            fog = Fog(triggers = listOf(FogTrigger(listOf("r1c3"), listOf("r1c3"), requiresReveal = false))),
        )
        val on = base.copy(
            fog = Fog(triggers = listOf(FogTrigger(listOf("r1c3"), listOf("r1c3"), requiresReveal = true))),
        )
        assertEquals(plain.contentHash(), explicitOff.contentHash())
        assertNotEquals(plain.contentHash(), on.contentHash())
    }

    @Test
    fun importsNeverSetTheFlag() {
        val imported = PuzzleImporter.import(
            """
            {"size":4,"title":"Mist","author":"Ada","ruleset":"Fog of war.",
             "solution":[1,2,3,4,3,4,1,2,2,1,4,3,4,3,2,1],
             "grid":[[{},{},{},{}],[{},{},{},{}],[{},{},{},{}],[{},{},{},{}]],
             "foglight":["R1C1"]}
            """.trimIndent(),
        )
        assertTrue(imported.puzzle.fog!!.triggers.none { it.requiresReveal })
    }
}

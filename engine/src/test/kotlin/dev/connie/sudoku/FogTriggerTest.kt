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

    private val blank = base.copy(givens = emptyMap())

    private fun shown(puzzle: dev.connie.sudoku.model.Puzzle, state: PlayState, address: String) =
        state.showsCell(puzzle, puzzle.load().grid.indexOf(address))

    @Test
    fun delayedTriggerWaitsUntilItsCellIsUncovered() {
        val puzzle = blank.copy(
            fog = Fog(
                lights = listOf("r1c1"),
                triggers = listOf(
                    FogTrigger(listOf("r4c4"), listOf("r4c4"), requiresReveal = true),
                    FogTrigger(listOf("r4c4"), listOf("r1c4"), requiresReveal = true),
                ),
            ),
        )
        val loaded = puzzle.load()
        val hidden = PlayState.start(puzzle).enterDigit(loaded, loaded.grid.indexOf("r4c4"), 1)
        assertFalse(shown(puzzle, hidden, "r4c4"))
        assertFalse(shown(puzzle, hidden, "r1c4"))
    }

    @Test
    fun delayedTriggerFiresOnceItsCellIsUncoveredAndCascades() {
        val puzzle = blank.copy(
            fog = Fog(
                lights = listOf("r1c1"),
                triggers = listOf(
                    // r1c1 correct and lit reveals r4c4.
                    FogTrigger(listOf("r1c1"), listOf("r4c4")),
                    // r4c4's reveal waits until r4c4 itself is uncovered.
                    FogTrigger(listOf("r4c4"), listOf("r3c3"), requiresReveal = true),
                    // r3c3 correct and uncovered reveals r1c4: the second step of the cascade.
                    FogTrigger(listOf("r3c3"), listOf("r1c4"), requiresReveal = true),
                ),
            ),
        )
        val loaded = puzzle.load()
        var state = PlayState.start(puzzle)
        state = state.enterDigit(loaded, loaded.grid.indexOf("r4c4"), 1)
        state = state.enterDigit(loaded, loaded.grid.indexOf("r3c3"), 4)
        assertFalse(shown(puzzle, state, "r4c4"))
        assertFalse(shown(puzzle, state, "r3c3"))
        assertFalse(shown(puzzle, state, "r1c4"))
        state = state.enterDigit(loaded, loaded.grid.indexOf("r1c1"), 1)
        assertTrue(shown(puzzle, state, "r4c4"))
        assertTrue(shown(puzzle, state, "r3c3"))
        assertTrue(shown(puzzle, state, "r1c4"))
    }

    @Test
    fun removingADigitTakesDelayedRevealsBack() {
        val puzzle = blank.copy(
            fog = Fog(
                lights = listOf("r1c1"),
                triggers = listOf(
                    FogTrigger(listOf("r1c1"), listOf("r4c4")),
                    FogTrigger(listOf("r4c4"), listOf("r3c3"), requiresReveal = true),
                ),
            ),
        )
        val loaded = puzzle.load()
        var state = PlayState.start(puzzle)
        state = state.enterDigit(loaded, loaded.grid.indexOf("r4c4"), 1)
        state = state.enterDigit(loaded, loaded.grid.indexOf("r1c1"), 1)
        assertTrue(shown(puzzle, state, "r3c3"))
        val undone = state.clearCell(loaded, loaded.grid.indexOf("r1c1"))
        assertFalse(shown(puzzle, undone, "r3c3"))
    }

    @Test
    fun plainTriggerStillFiresOnACoveredCorrectCell() {
        val puzzle = blank.copy(
            fog = Fog(triggers = listOf(FogTrigger(listOf("r4c4"), listOf("r1c1")))),
        )
        val loaded = puzzle.load()
        val state = PlayState.start(puzzle).enterDigit(loaded, loaded.grid.indexOf("r4c4"), 1)
        assertTrue(shown(puzzle, state, "r1c1"))
    }

    @Test
    fun coveredGivenIsNotShownAndDelayedGivenDoesNotOpenTheFog() {
        val puzzle = base.copy(
            givens = mapOf("r4c4" to 1),
            fog = Fog(
                lights = listOf("r1c1"),
                triggers = listOf(
                    FogTrigger(listOf("r1c2"), listOf("r1c2")),
                    FogTrigger(listOf("r4c4"), listOf("r4c3", "r3c4"), requiresReveal = true),
                ),
            ),
        )
        val state = PlayState.start(puzzle)
        assertFalse(shown(puzzle, state, "r4c4"))
        assertFalse(shown(puzzle, state, "r4c3"))
        assertFalse(shown(puzzle, state, "r3c4"))
    }

    @Test
    fun plainTriggerOnAGivenStillFiresAtTheStart() {
        val puzzle = base.copy(
            givens = mapOf("r4c4" to 1),
            fog = Fog(
                lights = listOf("r1c1"),
                triggers = listOf(FogTrigger(listOf("r4c4"), listOf("r4c3"))),
            ),
        )
        assertTrue(shown(puzzle, PlayState.start(puzzle), "r4c3"))
    }
}

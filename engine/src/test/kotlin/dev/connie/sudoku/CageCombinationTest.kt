package dev.connie.sudoku

import dev.connie.sudoku.engine.load
import dev.connie.sudoku.io.PuzzleJson
import dev.connie.sudoku.model.CageSpec
import dev.connie.sudoku.model.EMPTY
import dev.connie.sudoku.model.Fog
import dev.connie.sudoku.model.FogTrigger
import dev.connie.sudoku.model.KillerSpec
import dev.connie.sudoku.model.Puzzle
import dev.connie.sudoku.progress.ProgressFiles
import dev.connie.sudoku.progress.ProgressStatus
import dev.connie.sudoku.progress.SavedProgress
import dev.connie.sudoku.progress.contentHash
import dev.connie.sudoku.progress.hasWork
import dev.connie.sudoku.progress.isSolved
import dev.connie.sudoku.rules.cageComboLines
import dev.connie.sudoku.rules.cageTargetAt
import dev.connie.sudoku.rules.comboKey
import dev.connie.sudoku.rules.killerCombinations
import dev.connie.sudoku.samples.SamplePuzzles
import dev.connie.sudoku.state.PlayState
import org.junit.jupiter.api.Test
import java.nio.file.Files
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CageCombinationTest {
    @Test
    fun combinationsAreDistinctAscendingSetsThatSumToTheTotal() {
        val digits = (1..9).toList()
        assertEquals(listOf(listOf(1, 2, 4)), killerCombinations(digits, 3, 7))
        assertEquals(
            listOf(listOf(1, 9), listOf(2, 8), listOf(3, 7), listOf(4, 6)),
            killerCombinations(digits, 2, 10),
        )
        assertEquals(listOf(listOf(5)), killerCombinations(digits, 1, 5))
        assertTrue(killerCombinations(digits, 2, 1).isEmpty())
        assertTrue(killerCombinations(digits, 10, 45).isEmpty())
    }

    @Test
    fun aPlacedDigitAndAHouseConflictGreyACombination() {
        val puzzle = killerPuzzle()
        val grid = puzzle.load().grid
        val cage = cageTargetAt(grid, 0)!!
        assertEquals(listOf(0, 1), cage.cells)
        val values = MutableList(16) { EMPTY }
        values[0] = 1
        val open = cageComboLines(grid, cage, values).filter { !it.ruledOut }.map { it.digits }
        assertTrue(listOf(1, 2) in open)
        assertTrue(open.all { 1 in it })
        values[8] = 2
        values[9] = 2
        val blocked = cageComboLines(grid, cage, values).first { it.digits == listOf(1, 2) }
        assertTrue(blocked.ruledOut)
    }

    @Test
    fun aDigitOutsideTheCageHousesDoesNotGreyACombination() {
        val puzzle = killerPuzzle()
        val grid = puzzle.load().grid
        val cage = cageTargetAt(grid, 0)!!
        val values = MutableList(16) { EMPTY }
        values[0] = 1
        val before = cageComboLines(grid, cage, values).first { it.digits == listOf(1, 2) }
        assertFalse(before.ruledOut)
        values[14] = 2
        val after = cageComboLines(grid, cage, values).first { it.digits == listOf(1, 2) }
        assertFalse(after.ruledOut)
    }

    @Test
    fun repeatAndInequalityCagesAreNotListed() {
        val base = SamplePuzzles.byId("classic-4")
        val repeating = base.copy(
            id = "repeat-cage",
            constraints = Puzzle.classicHouses() + KillerSpec(
                cages = listOf(CageSpec(listOf("r1c1", "r1c2"), 5)),
                unique = false,
            ),
        )
        assertNull(cageTargetAt(repeating.load().grid, 0))
        val inequality = base.copy(
            id = "inequality-cage",
            constraints = Puzzle.classicHouses() + KillerSpec(
                cages = listOf(CageSpec(listOf("r1c1", "r1c2"), 5, op = ">=")),
            ),
        )
        assertNull(cageTargetAt(inequality.load().grid, 0))
        val noSum = base.copy(
            id = "nosum-cage",
            constraints = Puzzle.classicHouses() + KillerSpec(
                cages = listOf(CageSpec(listOf("r1c1", "r1c2"), null)),
            ),
        )
        assertNull(cageTargetAt(noSum.load().grid, 0))
    }

    @Test
    fun aFogHiddenGivenDoesNotGreyCombinations() {
        val puzzle = fogCage()
        val loaded = puzzle.load()
        val play = PlayState.start(puzzle)
        val hidden = loaded.grid.indexOf("r6c8")
        val cage = cageTargetAt(loaded.grid, loaded.grid.indexOf("r6c1"))!!
        assertEquals(2, play.values[hidden])
        assertFalse(play.showsCell(puzzle, hidden))
        val visible = cageComboLines(loaded.grid, cage, play.values) { play.showsCell(puzzle, it) }
        val revealed = cageComboLines(loaded.grid, cage, play.values)
        for (combo in listOf(listOf(1, 2, 8), listOf(2, 3, 6), listOf(2, 4, 5))) {
            assertFalse(visible.first { it.digits == combo }.ruledOut, combo.toString())
            assertTrue(revealed.first { it.digits == combo }.ruledOut, combo.toString())
        }
    }

    @Test
    fun restartClearsCageStrikes() {
        val puzzle = killerPuzzle()
        val dir = Files.createTempDirectory("cage-restart").toFile()
        val idle = PlayState.start(puzzle)
        val struck = mapOf(cageTargetAt(puzzle.load().grid, 0)!!.key to listOf(comboKey(listOf(1, 2))))
        ProgressFiles.write(dir, puzzle, idle, solvedNow = false, cageStrikes = struck)
        ProgressFiles.restart(dir, puzzle, PlayState.start(puzzle))
        assertTrue(ProgressFiles.read(dir, puzzle)?.cageStrikes.orEmpty().isEmpty())

        ProgressFiles.write(dir, puzzle, idle, solvedNow = true, cageStrikes = struck)
        ProgressFiles.restart(dir, puzzle, PlayState.start(puzzle))
        val kept = ProgressFiles.read(dir, puzzle)
        assertEquals(true, kept?.completed)
        assertTrue(kept?.cageStrikes.orEmpty().isEmpty())
    }

    @Test
    fun strikesAreSavedWithoutStartingOrSolvingThePuzzle() {
        val puzzle = killerPuzzle()
        val loaded = puzzle.load()
        val dir = Files.createTempDirectory("cage-strikes").toFile()
        val idle = PlayState.start(puzzle)
        val key = cageTargetAt(loaded.grid, 0)!!.key
        val struck = mapOf(key to listOf(comboKey(listOf(1, 2))))
        ProgressFiles.write(dir, puzzle, idle, solvedNow = false, cageStrikes = struck)
        assertFalse(idle.hasWork(puzzle))
        assertFalse(idle.isSolved(loaded))
        assertEquals(ProgressStatus.NotStarted, ProgressFiles.status(dir, puzzle))
        assertNull(ProgressFiles.readIndex(dir, 0)[puzzle.id])
        val saved = ProgressFiles.read(dir, puzzle)
        assertEquals(struck, saved?.cageStrikes)

        val played = idle.enterDigit(loaded, 2, 3)
        ProgressFiles.write(dir, puzzle, played, solvedNow = false)
        assertEquals(struck, ProgressFiles.read(dir, puzzle)?.cageStrikes)
        assertEquals(ProgressStatus.InProgress, ProgressFiles.status(dir, puzzle))

        ProgressFiles.write(dir, puzzle, idle, solvedNow = false, cageStrikes = emptyMap())
        assertNull(ProgressFiles.read(dir, puzzle))
        assertEquals(ProgressStatus.NotStarted, ProgressFiles.status(dir, puzzle))
    }

    @Test
    fun anOlderSaveWithoutStrikesStillDecodes() {
        val puzzle = killerPuzzle()
        val saved = SavedProgress(
            puzzleId = puzzle.id,
            contentHash = puzzle.contentHash(),
            state = PlayState.start(puzzle),
        )
        val text = PuzzleJson.json.encodeToString(SavedProgress.serializer(), saved)
        assertFalse("cageStrikes" in text)
        val decoded = PuzzleJson.json.decodeFromString(SavedProgress.serializer(), text)
        assertTrue(decoded.cageStrikes.isEmpty())
    }

    private fun fogCage(): Puzzle {
        val base = SamplePuzzles.byId("classic-9")
        return base.copy(
            id = "fog-cage",
            givens = mapOf("r6c8" to 2),
            solution = null,
            fog = Fog(
                lights = listOf("r6c1", "r6c2", "r6c3"),
                triggers = listOf(FogTrigger(cells = listOf("r9c9"), reveal = listOf("r9c9"))),
            ),
            constraints = Puzzle.classicHouses() + KillerSpec(
                cages = listOf(CageSpec(listOf("r6c1", "r6c2", "r6c3"), 11)),
            ),
        )
    }

    private fun killerPuzzle(): Puzzle {
        val base = SamplePuzzles.byId("classic-4")
        return base.copy(
            id = "killer-4",
            givens = emptyMap(),
            constraints = Puzzle.classicHouses() + KillerSpec(
                cages = listOf(CageSpec(listOf("r1c1", "r1c2"), 3, contains = listOf(1))),
            ),
        )
    }
}

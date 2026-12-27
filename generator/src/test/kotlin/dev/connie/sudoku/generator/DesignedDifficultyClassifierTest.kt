package dev.connie.sudoku.generator

import dev.connie.sudoku.engine.load
import dev.connie.sudoku.model.EMPTY
import dev.connie.sudoku.samples.SamplePuzzles
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class DesignedDifficultyClassifierTest {
    @Test
    fun scoreIsStrictlyMonotonicInFeatures() {
        val base = DesignedDifficultyClassifier.scoreFromFeatures(34, 0, 0, 0, false)
        val moreClues = DesignedDifficultyClassifier.scoreFromFeatures(44, 0, 0, 0, false)
        val withContra = DesignedDifficultyClassifier.scoreFromFeatures(34, 1, 0, 1, false)
        val withBreakInContra = DesignedDifficultyClassifier.scoreFromFeatures(34, 1, 0, 1, true)
        val withExtraContra = DesignedDifficultyClassifier.scoreFromFeatures(34, 2, 0, 2, true)
        val withTwoStep = DesignedDifficultyClassifier.scoreFromFeatures(34, 0, 2, 1, false)

        assertTrue(moreClues > base, "more clue cells should raise score")
        assertTrue(withContra > base, "contradiction should raise score")
        assertTrue(withBreakInContra > withContra, "break-in contradiction should raise score further")
        assertTrue(withExtraContra > withBreakInContra, "extra contradiction beat should raise score")
        assertTrue(withTwoStep > withContra, "two-step contradiction should raise score above single 1-step")
    }

    @Test
    fun tierCutoffsMapOntoCatalogDifficultyIntegers() {
        assertEquals(DesignedTier.Breezy, DesignedDifficultyClassifier.tierFor(10.99))
        assertEquals(2, DesignedDifficultyClassifier.tierFor(10.99).difficulty)
        assertEquals(DesignedTier.Moderate, DesignedDifficultyClassifier.tierFor(11.0))
        assertEquals(3, DesignedDifficultyClassifier.tierFor(11.0).difficulty)
        assertEquals(DesignedTier.Moderate, DesignedDifficultyClassifier.tierFor(15.99))
        assertEquals(DesignedTier.Tricky, DesignedDifficultyClassifier.tierFor(16.0))
        assertEquals(4, DesignedDifficultyClassifier.tierFor(16.0).difficulty)
        assertEquals(DesignedTier.Tricky, DesignedDifficultyClassifier.tierFor(22.99))
        assertEquals(DesignedTier.Chewy, DesignedDifficultyClassifier.tierFor(23.0))
        assertEquals(5, DesignedDifficultyClassifier.tierFor(23.0).difficulty)
        assertEquals("chewy", DesignedDifficultyClassifier.tierFor(23.0).tag)
        assertEquals("Chewy", DesignedDifficultyClassifier.tierFor(23.0).label)
        assertEquals("Breezy", DesignedDifficultyClassifier.tierFor(10.99).label)
    }

    @Test
    fun calibrationAnchorsMatchTraceRegimes() {
        val quickScore = DesignedDifficultyClassifier.scoreFromFeatures(34, 0, 0, 0, false)
        assertEquals(DesignedTier.Breezy, DesignedDifficultyClassifier.tierFor(quickScore))
        assertTrue(quickScore in 6.0..9.5, "expected ~7.7m, got $quickScore")

        val midScore = DesignedDifficultyClassifier.scoreFromFeatures(44, 0, 0, 0, false)
        assertEquals(DesignedTier.Moderate, DesignedDifficultyClassifier.tierFor(midScore))
        assertTrue(midScore in 11.0..15.0, "expected ~12.7m, got $midScore")

        val snowyScore = DesignedDifficultyClassifier.scoreFromFeatures(33, 1, 0, 1, true)
        assertEquals(DesignedTier.Tricky, DesignedDifficultyClassifier.tierFor(snowyScore))
        assertTrue(snowyScore >= 18.0, "expected >= 18.0m, got $snowyScore")

        val chaletScore = DesignedDifficultyClassifier.scoreFromFeatures(49, 0, 2, 1, false)
        assertEquals(DesignedTier.Chewy, DesignedDifficultyClassifier.tierFor(chaletScore))
        assertTrue(chaletScore >= 25.0, "expected >= 25.0m, got $chaletScore")
    }

    @Test
    fun endToEndClassificationIsDeterministicAndPopulatesDesignedEntry() {
        val puzzle = SamplePuzzles.byId("thermo-4")
        val loaded = puzzle.load()
        val parts = SpecSplitter.split(puzzle.constraints)
        val givens = IntArray(loaded.grid.cellCount) { EMPTY }.also { loaded.givenValues.copyInto(it) }
        val log = TracedSolver.solveParts(puzzle, parts, givens, Difficulty.DesignedEasy.solverOptions())

        val fromLog = DesignedDifficultyClassifier.classify(puzzle, log)
        val fromPuzzle = DesignedDifficultyClassifier.classify(puzzle)
        assertEquals(fromLog, fromPuzzle)

        val entry = GeneratorCli.designedEntry(puzzle, classification = fromLog)
        assertEquals(fromLog.difficulty, entry.difficulty)
        assertEquals(fromLog.rating, entry.rating)
        assertTrue(fromLog.tag in entry.tags)
        assertTrue("designed" in entry.tags)
    }
}

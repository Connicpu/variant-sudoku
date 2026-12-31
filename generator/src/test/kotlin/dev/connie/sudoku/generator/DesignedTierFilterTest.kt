package dev.connie.sudoku.generator

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.Locale

class DesignedTierFilterTest {
    private fun classified(score: Double) = DesignedDifficulty(
        score = score,
        tier = DesignedDifficultyClassifier.tierFor(score),
        clueCells = 0,
        oneStepContradictions = 0,
        twoStepContradictions = 0,
        contradictionBeats = 0,
        breakInContradiction = false,
        breakInTechnique = "none",
    )

    @Test
    fun parsesTierNamesCaseInsensitively() {
        assertEquals(DesignedTier.Breezy, parseDesignedTier("breezy"))
        assertEquals(DesignedTier.Moderate, parseDesignedTier("moderate"))
        assertEquals(DesignedTier.Tricky, parseDesignedTier("Tricky"))
        assertEquals(DesignedTier.Chewy, parseDesignedTier(" CHEWY "))
    }

    @Test
    fun rejectsUnknownOrMissingTierNames() {
        assertNull(parseDesignedTier(null))
        assertNull(parseDesignedTier(""))
        assertNull(parseDesignedTier("hard"))
        assertNull(parseDesignedTier("5"))
        assertNull(parseDesignedTier("--seed"))
    }

    @Test
    fun noRequestedTierKeepsEveryPuzzle() {
        for (score in listOf(4.0, 12.0, 18.9, 30.0)) {
            assertNull(designedTierMismatch(null, classified(score)))
        }
    }

    @Test
    fun matchingTierIsKept() {
        assertNull(designedTierMismatch(DesignedTier.Breezy, classified(4.0)))
        assertNull(designedTierMismatch(DesignedTier.Moderate, classified(12.0)))
        assertNull(designedTierMismatch(DesignedTier.Tricky, classified(18.9)))
        assertNull(designedTierMismatch(DesignedTier.Chewy, classified(23.0)))
    }

    @Test
    fun otherTierIsRejectedWithReason() {
        val previous = Locale.getDefault()
        Locale.setDefault(Locale.US)
        try {
            assertEquals("tier mismatch: got Tricky (18.9m), want Chewy", designedTierMismatch(DesignedTier.Chewy, classified(18.9)))
            assertEquals("tier mismatch: got Breezy (4.0m), want Moderate", designedTierMismatch(DesignedTier.Moderate, classified(4.0)))
            assertEquals("tier mismatch: got Chewy (30.0m), want Tricky", designedTierMismatch(DesignedTier.Tricky, classified(30.0)))
        } finally {
            Locale.setDefault(previous)
        }
    }

    @Test
    fun chewyRequestLiftsTheRecipeClueCap() {
        assertNull(designedMaxClues(11, DesignedTier.Chewy))
        assertNull(designedMaxClues(null, DesignedTier.Chewy))
    }

    @Test
    fun otherTiersAndDefaultKeepTheRecipeClueCap() {
        assertEquals(11, designedMaxClues(11, null))
        assertEquals(11, designedMaxClues(11, DesignedTier.Breezy))
        assertEquals(11, designedMaxClues(11, DesignedTier.Moderate))
        assertEquals(11, designedMaxClues(11, DesignedTier.Tricky))
        assertNull(designedMaxClues(null, null))
        assertNull(designedMaxClues(null, DesignedTier.Tricky))
    }

    @Test
    fun designedThermoLengthRangeDependsOnTargetTier() {
        val thermo = DesignedRecipes.byName("designed-thermo")
        assertEquals(4..7, thermo.baseFor(null).thermoCells)
        assertEquals(5..7, thermo.baseFor(DesignedTier.Breezy).thermoCells)
        assertEquals(5..7, thermo.baseFor(DesignedTier.Moderate).thermoCells)
        assertEquals(4..7, thermo.baseFor(DesignedTier.Tricky).thermoCells)
        assertEquals(3..7, thermo.baseFor(DesignedTier.Chewy).thermoCells)
        for (tier in listOf<DesignedTier?>(null) + DesignedTier.entries) {
            assertFalse(9 in thermo.baseFor(tier).thermoCells, "9-cell thermos must never be allowed")
        }
    }

    @Test
    fun otherDesignedRecipesKeepTheirBaseThermoCellsForEveryTier() {
        for (name in listOf("designed-knight-long-thermo", "designed-knight-arrow", "designed-fog-thermo")) {
            val recipe = DesignedRecipes.byName(name)
            for (tier in listOf<DesignedTier?>(null) + DesignedTier.entries) {
                assertEquals(recipe.base.thermoCells, recipe.baseFor(tier).thermoCells, name)
            }
        }
    }

    @Test
    fun threeCellThermometersOnlyAppearForChewyInDesignedThermo() {
        val thermo = DesignedRecipes.byName("designed-thermo")
        // A small 7-cell area (top row cells 0..6) lets walks of length 3..7 exist so every allowed
        // length in the range actually appears in ClueShapes.thermoWalks.
        val area = (0..6).toSet()
        val space = ClueShapes.Space(emptyList())
        for (tier in listOf<DesignedTier?>(null) + DesignedTier.entries) {
            val effective = thermo.baseFor(tier)
            val lengths = ClueShapes.thermoWalks(effective.thermoCells, effective.thermoMaxTurns, space, area) { true }
                .map { it.size }
                .toSet()
            if (tier == DesignedTier.Chewy) {
                assertTrue(3 in lengths, "Chewy should propose 3-cell thermometers (got $lengths)")
            } else {
                assertFalse(3 in lengths, "Tier $tier must not propose 3-cell thermometers (got $lengths)")
            }
            assertTrue(lengths.all { it in effective.thermoCells }, "Walk lengths $lengths must stay within ${effective.thermoCells}")
        }
    }

    @Test
    fun unknownTierFlagExitsWithUsage() {
        val out = java.nio.file.Files.createTempDirectory("tier-filter").toFile()
        try {
            assertEquals(2, GeneratorCli.run(arrayOf("--designed", "1", "--out", out.resolve("staging").path, "--tier", "hard")))
            assertEquals(2, GeneratorCli.run(arrayOf("--designed", "1", "--out", out.resolve("staging").path, "--tier")))
        } finally {
            out.deleteRecursively()
        }
    }
}

package dev.connie.sudoku.generator

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DesignedTitlesTest {
    @Test
    fun vocabularySizeUniquenessAndCleanliness() {
        val mods = DesignedTitles.MODIFIERS
        val nouns = DesignedTitles.NOUNS
        assertTrue(mods.size >= 130, "expected >= 130 modifiers, got ${mods.size}")
        assertTrue(nouns.size >= 130, "expected >= 130 nouns, got ${nouns.size}")
        assertTrue(mods.size * nouns.size >= 16_900)

        val modLower = mods.map { it.lowercase() }
        val nounLower = nouns.map { it.lowercase() }
        assertEquals(mods.size, modLower.toSet().size, "duplicate modifier found")
        assertEquals(nouns.size, nounLower.toSet().size, "duplicate noun found")
        assertTrue((modLower.toSet() intersect nounLower.toSet()).isEmpty(), "overlap between modifiers and nouns")

        val singleWord = Regex("^[A-Z][a-z]+$")
        for (w in mods + nouns) {
            assertTrue(singleWord.matches(w), "word '$w' should be a single title-cased alphabetic word")
        }
    }

    @Test
    fun generatesTwoThousandUniqueDeterministicTitlesWithoutDesignedPrefix() {
        val poolA = DesignedTitles.Pool()
        val poolB = DesignedTitles.Pool()
        val titlesA = (1L..2000L).map { poolA.next(it) }
        val titlesB = (1L..2000L).map { poolB.next(it) }

        assertEquals(titlesA, titlesB, "title generation must be deterministic")
        assertEquals(2000, titlesA.map { it.lowercase() }.toSet().size, "all 2000 titles must be unique")
        assertTrue(titlesA.none { it.startsWith("Designed ", ignoreCase = true) })
        assertTrue(titlesA.all { it.split(' ').size == 2 })
    }

    @Test
    fun prefersLeastUsedModifiersAndNounsAgainstAvoidList() {
        val mods = listOf("Copper", "Amber", "Velvet", "Mossy")
        val nouns = listOf("Lantern", "Harbor", "Cove", "Mill")
        val avoid = listOf(
            "Designed Copper Lantern",
            "Copper Harbor",
            "Copper Cove",
            "Amber Lantern",
        )
        // Word counts: copper=3, amber=1, velvet=0, mossy=0; lantern=2, harbor=1, cove=1, mill=0.
        // Next pick must use an unused modifier (Velvet or Mossy) and the unused noun (Mill).
        val first = DesignedTitles.pick(seed = 42L, avoidTitles = avoid, modifiers = mods, nouns = nouns)
        val parts = first.split(' ')
        assertEquals(2, parts.size)
        assertTrue(parts[0] in setOf("Velvet", "Mossy"), "expected unused modifier, got $first")
        assertEquals("Mill", parts[1], "expected unused noun Mill, got $first")

        // Across a pool, the second pick must use the remaining unused modifier and a count-1 noun (not Lantern).
        val pool = DesignedTitles.Pool(avoidTitles = avoid, modifiers = mods, nouns = nouns)
        val p1 = pool.next(100L)
        val p2 = pool.next(101L)
        val usedMods = setOf(p1.split(' ')[0], p2.split(' ')[0])
        assertEquals(setOf("Velvet", "Mossy"), usedMods, "both unused modifiers should be picked before any reused one")
        assertFalse(p2.endsWith(" Lantern"), "count-2 noun Lantern should not be picked before count-1 nouns: $p2")
    }

    @Test
    fun fallsBackCleanlyWhenTwoWordPoolIsExhausted() {
        val pool = DesignedTitles.Pool(
            modifiers = listOf("Amber", "Mossy"),
            nouns = listOf("Cove", "Mill"),
        )
        val picks = (1L..12L).map { pool.next(it) }
        assertEquals(12, picks.map { it.lowercase() }.toSet().size, "all fallback picks must be unique")
        // First 4 are 2-word pairs
        assertTrue(picks.take(4).all { it.split(' ').size == 2 })
        // Once 2-word pairs are exhausted, 3-word combinations are tried before numbered suffixes
        assertTrue(picks.subList(4, 6).all { it.split(' ').size == 3 && !it.contains('#') })
        // Once all 2-word (4) and ordered 3-word (4) combinations are exhausted, numbered suffixes kick in
        assertTrue(picks.drop(8).all { it.contains('#') })

        // Even a 1x1 pool never fails or loops
        val tiny = DesignedTitles.Pool(modifiers = listOf("Cozy"), nouns = listOf("Inn"))
        assertEquals(listOf("Cozy Inn", "Cozy Inn #2", "Cozy Inn #3"), (1L..3L).map { tiny.next(it) })
    }
}

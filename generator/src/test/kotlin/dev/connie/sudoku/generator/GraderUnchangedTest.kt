package dev.connie.sudoku.generator

import dev.connie.sudoku.io.PuzzleJson
import org.junit.jupiter.api.Test
import java.security.MessageDigest
import kotlin.test.assertEquals

/**
 * Random-recipe output and grades are pinned byte for byte (hashes taken on main before
 * the traced solver gained techniques), so solver work cannot change what the daily
 * routine generates.
 */
class GraderUnchangedTest {
    private fun sha(text: String) = MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }.take(16)

    @Test
    fun recipeOutputAndGradesAreUnchanged() {
        val actual = Recipes.all.associate { recipe ->
            var seed = 100L
            var made: Generated? = null
            while (made == null) { made = Generator(recipe, seed).generate("pin-" + recipe.name, "Pin " + recipe.name); seed++ }
            recipe.name to sha(PuzzleJson.encode(made.puzzle) + "|" + made.grade)
        }
        assertEquals(PINS, actual)
    }

    companion object {
        val PINS: Map<String, String> = mapOf(
            "thermo" to "09c935300c5ec15c",
            "knight-thermo" to "59e1f0e540e7db20",
            "knight-long-thermo" to "009450765517e716",
            "knight" to "871144064d7c3b2f",
            "knight-arrow" to "ad17004b6db729cd",
            "fog-thermo" to "6ad7ceec15f7339e",
            "fog-knight" to "ae95a5ee89cf67f7",
            "arrow" to "a4ee5facd5ad197e",
            "king" to "c810c911fd1e67cd",
            "king-thermo" to "772134fe96f9a936",
            "king-arrow" to "ba885dc75599ddd6",
            "killer" to "b3f887df6e1d6079",
            "kropki" to "19b7fc209505de27",
            "xv" to "b4a6e36100641322",
            "adjacent-9" to "9171db4553b360c9",
            "queen9" to "b853e8d214580619",
            "nonconsecutive" to "f3eede72e80e737c",
        )
    }
}

package dev.connie.sudoku.app

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppThemeTest {
    private class InMemoryPrefs : PrefStore {
        private val booleans = mutableMapOf<String, Boolean>()
        private val strings = mutableMapOf<String, String>()
        override fun contains(key: String): Boolean = key in booleans || key in strings
        override fun getBoolean(key: String, default: Boolean): Boolean = booleans[key] ?: default
        override fun putBoolean(key: String, value: Boolean) { booleans[key] = value }
        override fun getString(key: String): String? = strings[key]
        override fun putString(key: String, value: String) { strings[key] = value }
        override fun remove(key: String) { booleans.remove(key); strings.remove(key) }
    }

    private class EmptyFiles : TextFiles {
        override fun read(path: String): String? = null
        override fun write(path: String, text: String) {}
        override fun list(directory: String): List<String> = emptyList()
        override fun deleteRecursively(path: String) {}
    }

    @Test
    fun systemThemeIsDefaultAndResolvesBySystemDarkMode() {
        assertEquals(AppTheme.SYSTEM, AppTheme.fromKey(null))
        assertEquals(AppTheme.SYSTEM, AppTheme.fromKey("nonexistent"))
        assertEquals(AppTheme.SOLARIZED_LIGHT, AppTheme.SYSTEM.resolve(systemDark = false))
        assertEquals(AppTheme.DARK, AppTheme.SYSTEM.resolve(systemDark = true))

        // Explicit themes stay fixed regardless of system night mode
        for (explicit in listOf(AppTheme.SOLARIZED_LIGHT, AppTheme.DARK, AppTheme.PAPER_WHITE, AppTheme.NEWSPAPER)) {
            assertEquals(explicit, explicit.resolve(systemDark = false))
            assertEquals(explicit, explicit.resolve(systemDark = true))
        }
    }

    @Test
    fun puzzleLibraryPersistsSelectedTheme() {
        val prefs = InMemoryPrefs()
        val library = PuzzleLibrary(
            files = EmptyFiles(),
            prefs = prefs,
            http = object : HttpGet { override fun get(url: String): String = "" },
        )
        assertEquals(AppTheme.SYSTEM, library.appTheme())
        for (theme in AppTheme.entries) {
            library.setAppTheme(theme)
            assertEquals(theme, library.appTheme())
        }
    }

    @Test
    fun palettesMatchExpectedVisualCharacteristics() {
        val solarized = paletteFor(AppTheme.SYSTEM, systemDark = false)
        assertEquals(AppTheme.SOLARIZED_LIGHT, solarized.theme)
        assertEquals(Color(0xFFF6F1E7), solarized.paper)
        assertFalse(solarized.isMonochromeBoard)

        val dark = paletteFor(AppTheme.SYSTEM, systemDark = true)
        assertEquals(AppTheme.DARK, dark.theme)
        assertTrue(dark.theme.isDark)
        assertTrue(dark.paper.red < 0.2f && dark.paper.green < 0.2f && dark.paper.blue < 0.2f)

        val paperWhite = paletteFor(AppTheme.PAPER_WHITE)
        assertEquals(Color(0xFFFFFFFF), paperWhite.paper)

        val newspaper = paletteFor(AppTheme.NEWSPAPER)
        assertTrue(newspaper.isMonochromeBoard)
        // Board features (thermos, arrows, highlights) are converted to neutral grayscale
        val adapted = newspaper.adaptBoardColor(Color(0xFF1F6B4A), forLineOrArrow = true)
        assertEquals(adapted.red, adapted.green, 0.001f)
        assertEquals(adapted.green, adapted.blue, 0.001f)
        // Conflict/error marks stay distinctly red
        assertTrue(newspaper.conflictRing.red > newspaper.conflictRing.green + 0.3f)
        assertTrue(newspaper.conflictTint.red > newspaper.conflictTint.green + 0.3f)
        assertTrue(newspaper.errorText.red > newspaper.errorText.green + 0.3f)
    }
}

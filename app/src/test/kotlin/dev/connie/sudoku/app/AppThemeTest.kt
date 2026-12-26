package dev.connie.sudoku.app

import androidx.compose.ui.graphics.Color
import dev.connie.sudoku.draw.Readable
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

    @Test
    fun solarizedLightMatchesOriginalAppPixelForPixel() {
        val solarized = paletteFor(AppTheme.SOLARIZED_LIGHT)
        assertEquals(Color(0xFFF6F1E7), solarized.paper)
        assertEquals(Color(0xFF1F6B4A), solarized.ink)
        assertEquals(Color(0xFF24312C), solarized.gridInk)
        assertEquals(Color(0xFF24312C), solarized.gridThin)
        assertEquals(Color(0xFF24312C), solarized.gridThick)
        assertEquals(Readable.paper, solarized.boardGround)
        assertFalse(solarized.isMonochromeBoard)

        // Material color scheme matches original lightColorScheme(primary = Ink, secondary = Ink)
        assertTrue(solarized.matchesOriginalLightColorScheme())
        assertTrue(paletteFor(AppTheme.SYSTEM, systemDark = false).matchesOriginalLightColorScheme())
        assertFalse(paletteFor(AppTheme.DARK).matchesOriginalLightColorScheme())
        assertFalse(paletteFor(AppTheme.PAPER_WHITE).matchesOriginalLightColorScheme())
        assertFalse(paletteFor(AppTheme.NEWSPAPER).matchesOriginalLightColorScheme())

        // Exact pre-theme-picker DailyDifficulty tier colors
        assertEquals(ThemeTierColors(Color(0xFF1F6B4A), Color(0xFFE3F2EA), Color(0xFF1B5A40)), solarized.breezy)
        assertEquals(ThemeTierColors(Color(0xFF1A586B), Color(0xFFE1EFF4), Color(0xFF164A5B)), solarized.moderate)
        assertEquals(ThemeTierColors(Color(0xFF9A6610), Color(0xFFF9EED3), Color(0xFF734A08)), solarized.tricky)
        assertEquals(ThemeTierColors(Color(0xFF943A1F), Color(0xFFF8E5DC), Color(0xFF7A2D16)), solarized.chewy)

        // Board feature colors pass through unchanged
        val sample = Color(0xFF336699)
        assertEquals(sample, solarized.adaptBoardColor(sample, forLineOrArrow = false))
        assertEquals(sample, solarized.adaptBoardColor(sample, forLineOrArrow = true))
    }
}

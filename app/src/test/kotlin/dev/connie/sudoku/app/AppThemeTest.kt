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
        // Neutral newsprint gray: channels within a few steps of each other (slightly warm).
        assertEquals(adapted.red, adapted.green, 0.05f)
        assertEquals(adapted.green, adapted.blue, 0.05f)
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

    private fun hex(c: Color): String {
        fun ch(v: Float) = "%02X".format(Math.round(v * 255f))
        return "#" + ch(c.red) + ch(c.green) + ch(c.blue)
    }

    private fun luminance(c: Color) = 0.299f * c.red + 0.587f * c.green + 0.114f * c.blue

    @Test
    fun newspaperCluesAreSoftNewsprintGraysBehindTheDigits() {
        val newspaper = paletteFor(AppTheme.NEWSPAPER)
        val thermo = Color(0xFFCFCFCF)
        // Old Newspaper mapping clamped lines/arrows to #8F8F8F; now broad fills use the light clue token.
        assertEquals("#D4D2CA", hex(newspaper.adaptBoardClue(thermo, BoardClueRole.Fill)))
        assertEquals("#A6A49C", hex(newspaper.adaptBoardClue(thermo, BoardClueRole.Stroke)))
        // Colored clues become neutral newsprint grays too.
        val colored = newspaper.adaptBoardClue(Color(0xFFD23BE7), BoardClueRole.Fill)
        assertEquals(colored.red, colored.green, 0.05f)
        assertEquals(colored.green, colored.blue, 0.05f)
        // Clues stay clearly lighter than the old mid-gray and darker than the newsprint ground.
        val fill = newspaper.adaptBoardClue(thermo, BoardClueRole.Fill)
        assertTrue(luminance(fill) > 0.75f)
        assertTrue(luminance(fill) < 0xED / 255f)
        // Transparent shape fills stay transparent.
        assertEquals(0f, newspaper.adaptBoardClue(Color(0x00000000), BoardClueRole.Fill).alpha, 0.001f)
    }

    @Test
    fun darkCluesAreMutedSoLightDigitsStayReadable() {
        val dark = paletteFor(AppTheme.DARK)
        val thermo = Color(0xFFCFCFCF)
        // Old Dark mapping lifted #CFCFCF to #DCDCDC.
        assertEquals("#404643", hex(dark.adaptBoardClue(thermo, BoardClueRole.Fill)))
        assertEquals("#78827C", hex(dark.adaptBoardClue(thermo, BoardClueRole.Stroke)))
        assertEquals("#404643", hex(dark.adaptBoardClue(Color.White, BoardClueRole.Fill)))
        // Light clue fills and bright regions are darkened well below the entered-digit mint.
        assertTrue(luminance(dark.adaptBoardClue(thermo, BoardClueRole.Fill)) < 0.35f)
        assertTrue(luminance(dark.adaptBoardClue(Color(0xFFF7D038), BoardClueRole.Region)) < 0.40f)
        // Strokes stay visible against the charcoal board.
        assertTrue(luminance(dark.adaptBoardClue(thermo, BoardClueRole.Stroke)) > luminance(dark.adaptBoardClue(thermo, BoardClueRole.Fill)))
        // Colored clues keep their hue (renban purple stays purple-ish).
        val renban = dark.adaptBoardClue(Color(0xFFD23BE7), BoardClueRole.Fill)
        assertTrue(renban.blue > renban.green && renban.red > renban.green)
        assertTrue(luminance(renban) < 0.40f)
        assertEquals(Color(0xFF1D352B), dark.solvedCard)
    }

    @Test
    fun solarizedAndPaperWhiteKeepAuthoredClueColors() {
        val samples = listOf(Color(0xFFCFCFCF), Color(0xFFD23BE7), Color(0xFF34BBE6), Color.White)
        for (theme in listOf(AppTheme.SOLARIZED_LIGHT, AppTheme.PAPER_WHITE, AppTheme.SYSTEM)) {
            val palette = paletteFor(theme, systemDark = false)
            for (sample in samples) {
                for (role in BoardClueRole.entries) {
                    assertEquals("$theme $role", sample, palette.adaptBoardClue(sample, role))
                }
            }
        }
        assertEquals(Color(0xFFF3FAF6), paletteFor(AppTheme.SOLARIZED_LIGHT).solvedCard)
        assertEquals(Color(0xFFF3FAF6), paletteFor(AppTheme.SYSTEM, systemDark = false).solvedCard)
        assertEquals(Color(0xFF1D352B), paletteFor(AppTheme.SYSTEM, systemDark = true).solvedCard)
        assertEquals(BoardClueMode.DarkMuted, paletteFor(AppTheme.SYSTEM, systemDark = true).boardClueMode)
    }
}

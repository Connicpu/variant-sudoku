package dev.connie.sudoku.app

import dev.connie.sudoku.BuildConfig
import org.junit.Assert.assertEquals
import org.junit.Test

class BuildConfigFlavorTest {
    @Test
    fun flavorEndpointsMatchEdition() {
        if (BuildConfig.DAILY_EDITION) {
            assertEquals("com.connieh.sudoku.daily", BuildConfig.APPLICATION_ID)
            assertEquals("https://sudoku.connieh.com", BuildConfig.CATALOG_BASE_URL)
            assertEquals("https://sudoku.connieh.com/api/solve-logs", BuildConfig.SOLVE_LOG_URL)
            assertEquals(
                "https://sudoku.connieh.com/privacy.html",
                "${BuildConfig.CATALOG_BASE_URL.trimEnd('/')}/privacy.html",
            )
            assertEquals(
                "https://sudoku.connieh.com/daily/manifest.json",
                dailyManifestUrl(BuildConfig.CATALOG_BASE_URL),
            )
        } else {
            assertEquals("dev.connie.sudoku", BuildConfig.APPLICATION_ID)
            assertEquals("https://sudoku.cczhome.net", BuildConfig.CATALOG_BASE_URL)
            assertEquals("https://sudoku.cczhome.net/api/solve-logs", BuildConfig.SOLVE_LOG_URL)
        }
        assertEquals("http://sudoku.ts.connieh.com/api/solve-logs/register-owner", OWNER_REGISTER_URL)
    }
}

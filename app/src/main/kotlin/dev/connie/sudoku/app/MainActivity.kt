package dev.connie.sudoku.app

import android.content.res.Configuration
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import dev.connie.sudoku.BuildConfig

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val transparent = android.graphics.Color.TRANSPARENT
        fun applySystemBars(dark: Boolean) {
            val style = if (dark) {
                SystemBarStyle.dark(transparent)
            } else {
                SystemBarStyle.light(transparent, transparent)
            }
            enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
        }
        val host = AndroidHost(
            this,
            catalogBaseUrl = BuildConfig.CATALOG_BASE_URL,
            solveLogToken = BuildConfig.SOLVE_LOG_TOKEN,
            solveLogUrl = BuildConfig.SOLVE_LOG_URL,
            appVersion = BuildConfig.VERSION_NAME,
        )
        val systemDark = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        applySystemBars(host.library.appTheme().resolve(systemDark).isDark)
        setContent {
            SudokuApp(
                host,
                dailyEdition = BuildConfig.DAILY_EDITION,
                onThemeChanged = { resolved -> applySystemBars(resolved.isDark) },
            )
        }
    }
}

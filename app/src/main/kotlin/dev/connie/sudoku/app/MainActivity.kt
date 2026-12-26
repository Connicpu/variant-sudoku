package dev.connie.sudoku.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import dev.connie.sudoku.BuildConfig

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // The UI is always the cream light theme, including when the phone is in
        // night mode, so the bars stay light-style: dark icons on that ground.
        // There is no dark app theme to switch to light icons for.
        val transparent = android.graphics.Color.TRANSPARENT
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(transparent, transparent),
            navigationBarStyle = SystemBarStyle.light(transparent, transparent),
        )
        val host = AndroidHost(
            this,
            solveLogToken = BuildConfig.SOLVE_LOG_TOKEN,
            solveLogUrl = BuildConfig.SOLVE_LOG_URL,
            appVersion = BuildConfig.VERSION_NAME,
        )
        setContent {
            SudokuApp(host, dailyEdition = BuildConfig.DAILY_EDITION)
        }
    }
}

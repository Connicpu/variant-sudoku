package dev.connie.sudoku.app

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import dev.connie.sudoku.BuildConfig
import java.io.File
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The Daily day card shows a Share pill only once at least one puzzle that day is solved. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp")
class DailyShareButtonTest {
    @get:Rule
    val compose = createComposeRule()

    private val today = java.time.LocalDate.now()
    private val day = today.toString()
    private lateinit var puzzleId: String

    private fun dayLabel(): String {
        val date = java.time.LocalDate.parse(selectedDay)
        val month = date.month.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.US)
        return "$month ${date.dayOfMonth}, ${date.year}"
    }

    /** Picks a puzzle from the latest released day on or before today, matching the day the home screen selects. */
    private fun resolvePuzzle() {
        val manifest = org.json.JSONObject(java.net.URL("https://sudoku.cczhome.net/daily/manifest.json").readText())
        val days = manifest.getJSONArray("days")
        val dates = (0 until days.length()).map { days.getJSONObject(it).getString("date") }.filter { it <= day }.sorted()
        val latest = dates.last()
        val index = org.json.JSONObject(java.net.URL("https://sudoku.cczhome.net/daily/$latest.json").readText())
        puzzleId = index.getJSONArray("puzzles").getJSONObject(0).getString("id")
        selectedDay = latest
    }

    private lateinit var selectedDay: String

    private fun seedSolved() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val progress = File(context.filesDir, "progress").apply { mkdirs() }
        val zeros = List(81) { 0 }.joinToString(",")
        val emptyMarks = List(81) { "[]" }.joinToString(",")
        val colors = List(81) { "null" }.joinToString(",")
        File(progress, "${puzzleId}__testhash.json").writeText(
            """{"puzzleId":"$puzzleId","contentHash":"testhash","completed":true,"state":{"puzzleId":"$puzzleId","values":[$zeros],"cornerMarks":[$emptyMarks],"centerMarks":[$emptyMarks],"colors":[$colors],"elapsedMillis":125000},"solvedDate":"$selectedDay"}""",
        )
    }

    private fun launch() {
        val host = AndroidHost(ApplicationProvider.getApplicationContext())
        compose.setContent { SudokuApp(host, dailyEdition = true) }
        compose.waitForIdle()
    }

    @Test
    fun shareHiddenWhenNothingSolved() {
        assumeTrue(BuildConfig.DAILY_EDITION)
        resolvePuzzle()
        launch()
        compose.waitUntil(15_000) { compose.onAllNodesWithText(dayLabel()).fetchSemanticsNodes().isNotEmpty() }
        compose.onAllNodesWithText("Share").assertCountEquals(0)
    }

    @Test
    fun shareShownWhenAPuzzleIsSolved() {
        assumeTrue(BuildConfig.DAILY_EDITION)
        resolvePuzzle()
        seedSolved()
        launch()
        compose.waitUntil(15_000) { compose.onAllNodesWithText(dayLabel()).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Share").assertExists()
    }
}

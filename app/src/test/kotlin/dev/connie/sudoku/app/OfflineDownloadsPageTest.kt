package dev.connie.sudoku.app

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import dev.connie.sudoku.BuildConfig
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Daily Settings opens Offline Downloads as its own page, never drawn over Settings. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp")
class OfflineDownloadsPageTest {
    @get:Rule
    val compose = createComposeRule()

    private fun launch(daily: Boolean) {
        val host = AndroidHost(ApplicationProvider.getApplicationContext())
        compose.setContent { SudokuApp(host, dailyEdition = daily) }
        compose.waitForIdle()
    }

    @Test
    fun dailyOfflineDownloadsIsItsOwnPageAndBackReturnsToSettings() {
        assumeTrue(BuildConfig.DAILY_EDITION)
        launch(daily = true)
        compose.onNodeWithText("Settings").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Appearance").assertExists()
        compose.onAllNodesWithText("Offline storage used", substring = true).assertCountEquals(0)

        compose.onNodeWithText("Manage offline months", substring = true).performClick()
        compose.waitForIdle()
        // Only the Offline Downloads page is on screen: no Settings header or Appearance list.
        compose.onNodeWithText("Offline Downloads").assertExists()
        compose.onAllNodesWithText("Settings").assertCountEquals(0)
        compose.onAllNodesWithText("Appearance").assertCountEquals(0)
        compose.onAllNodesWithText("Manage offline months", substring = true).assertCountEquals(0)

        compose.onNodeWithText("Back").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Settings").assertExists()
        compose.onNodeWithText("Appearance").assertExists()
        // Settings keeps its "Offline Downloads" section heading, but not the page itself.
        compose.onAllNodesWithText("Offline storage used", substring = true).assertCountEquals(0)
        compose.onNodeWithText("Manage offline months", substring = true).assertExists()
    }

    @Test
    fun personalSettingsHasNoOfflineDownloadsPage() {
        assumeTrue(!BuildConfig.DAILY_EDITION)
        launch(daily = false)
        compose.onNode(hasContentDescription("Settings")).performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Appearance").assertExists()
        compose.onAllNodesWithText("Manage offline months", substring = true).assertCountEquals(0)
        compose.onAllNodesWithText("Offline Downloads").assertCountEquals(0)
    }
}

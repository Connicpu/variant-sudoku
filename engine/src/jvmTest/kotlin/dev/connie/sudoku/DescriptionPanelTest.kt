package dev.connie.sudoku

import dev.connie.sudoku.draw.boardFrame
import dev.connie.sudoku.draw.descriptionExpanded
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DescriptionPanelTest {
    @Test
    fun theDescriptionStartsCollapsedAndKeepsAStoredChoice() {
        assertFalse(descriptionExpanded(null))
        assertFalse(descriptionExpanded(false))
        assertTrue(descriptionExpanded(true))
    }

    @Test
    fun aShorterDescriptionGrowsAGridThatWasLimitedByHeight() {
        val width = 1080f
        val margin = 0.08f
        val withDescription = boardFrame(width, 640f, 9, 9, margin)
        val collapsed = boardFrame(width, 640f + 72f, 9, 9, margin)
        assertTrue(collapsed.cell > withDescription.cell)
        val widthLimited = width / (9f + margin * 2f)
        assertEquals(widthLimited, boardFrame(width, 4000f, 9, 9, margin).cell, 0.01f)
    }
}

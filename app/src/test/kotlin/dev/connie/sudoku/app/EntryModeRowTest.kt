package dev.connie.sudoku.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EntryModeRowTest {
    @Test
    fun fiveChipsFitANarrowPhoneOnOneRow() {
        val toggle = listOf(EntryModeRowSpec.digitsLabel, EntryModeRowSpec.lettersLabel).maxBy { it.length }
        val labels = EntryModeRowSpec.modeLabels + toggle
        assertEquals(listOf("Digit", "Corner", "Center", "Color"), EntryModeRowSpec.modeLabels)
        assertEquals(5, labels.size)
        // 0.7em is wider than these labels in a typical sans, so a passing budget still fits the real text.
        val widths = labels.map { label -> label.length * EntryModeRowSpec.fontSizeSp * 0.7f }
        val width = EntryModeRowSpec.widthDp(widths)
        assertTrue("row is ${width}dp", width <= 360f)
    }
}

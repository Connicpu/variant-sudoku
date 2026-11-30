package dev.connie.sudoku

import dev.connie.sudoku.draw.CENTER_MARK_RATIO
import dev.connie.sudoku.draw.CORNER_MARK_RATIO
import dev.connie.sudoku.draw.Readable
import dev.connie.sudoku.draw.Srgb
import dev.connie.sudoku.draw.arrowHeadVisible
import dev.connie.sudoku.draw.contrastRatio
import dev.connie.sudoku.draw.layoutCenterMarks
import dev.connie.sudoku.io.PuzzleImporter
import dev.connie.sudoku.model.ArrowFeature
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ContrastTest {
    @Test
    fun textAndMarksClearWcagOnEveryCellBackground() {
        val grounds = cellBackgrounds() + Readable.playerColors.map { Srgb.parse(it) }
        for (background in grounds) {
            val given = Readable.givenInk(background)
            val entered = Readable.enteredInk(background)
            val mark = Readable.markInk(background)
            assertAtLeast(Readable.LARGE_TEXT, given, background, "given")
            assertAtLeast(Readable.LARGE_TEXT, entered, background, "entered")
            assertAtLeast(Readable.SMALL_TEXT, mark, background, "mark")
            assertAtLeast(Readable.SMALL_TEXT, Readable.markInk(background), background, "cage")
        }
    }

    @Test
    fun ruledOutCenterMarksStayRedAndReadable() {
        assertEquals(Readable.conflictRed, Readable.conflictMarkInk(Readable.paper))
        assertEquals(Readable.conflictRedOnDark, Readable.conflictMarkInk(Readable.fog))
        for (background in cellBackgrounds()) {
            val ink = Readable.conflictMarkInk(background)
            assertAtLeast(Readable.SMALL_TEXT, ink, background, "ruled-out centre mark")
            assertTrue(ink == Readable.conflictRed || ink == Readable.conflictRedOnDark)
        }
    }

    @Test
    fun fogUsesLightInkAndCreamKeepsTheThemeColors() {
        val fogMark = Readable.markInk(Readable.fog)
        val paperMark = Readable.markInk(Readable.paper)
        assertEquals(Readable.light, fogMark)
        assertEquals(Readable.given, paperMark)
        assertEquals(Readable.enteredOnDark, Readable.enteredInk(Readable.fog))
        assertEquals(Readable.entered, Readable.enteredInk(Readable.paper))
        assertTrue(contrastRatio(Readable.light, Readable.fog) >= Readable.GRAPHIC)
    }

    @Test
    fun solvedBannerClearsNormalTextContrast() {
        assertAtLeast(Readable.SMALL_TEXT, Readable.paper, Readable.entered, "solved banner")
    }

    @Test
    fun heavyFogArrowHeadAppearsWhenItsTipIsRevealedAndTheInkIsVisible() {
        val raw = javaClass.classLoader.getResource("sudokupad/umo2rblj9k.scl")!!.readText()
        val puzzle = PuzzleImporter.import(raw, tags = listOf("arrow", "fog-of-war", "renban")).puzzle
        val lights = puzzle.fog!!.lights.toSet()
        val column = puzzle.features.filterIsInstance<ArrowFeature>().first { arrow ->
            arrow.lines.any { it.contains("r4c6") }
        }
        val shaft = column.lines.first()
        assertFalse(arrowHeadVisible(shaft) { it in lights })
        assertTrue(arrowHeadVisible(shaft) { it in lights || it == shaft.last() })
        val ink = Readable.graphic(Srgb.parse(column.color ?: "#6B7280"), Readable.paper)
        assertAtLeast(Readable.GRAPHIC, ink, Readable.paper, "arrow")
    }

    @Test
    fun centerMarksGrowAndStayOnTwoLines() {
        assertTrue(CENTER_MARK_RATIO / 0.18f in 1.25f..1.35f)
        assertTrue(CORNER_MARK_RATIO / 0.16f in 1.25f..1.35f)
        val cell = 100f
        val width = { text: String, size: Float -> text.length * size * 0.6f }
        val six = layoutCenterMarks("123456", cell, width)
        assertEquals(listOf("123456"), six.lines)
        assertEquals(cell * CENTER_MARK_RATIO, six.textSize)
        val nine = layoutCenterMarks("123456789", cell, width)
        assertEquals(listOf("12345", "6789"), nine.lines)
        assertEquals(cell * CENTER_MARK_RATIO, nine.textSize)
        val wide = { text: String, size: Float -> text.length * size }
        val squeezed = layoutCenterMarks("123456789", cell, wide)
        assertEquals(2, squeezed.lines.size)
        assertTrue(squeezed.textSize < cell * CENTER_MARK_RATIO)
    }

    private fun cellBackgrounds(): List<Srgb> {
        val flags = listOf(false, true)
        val grounds = mutableListOf<Srgb>()
        grounds += Readable.cellBackground(fogged = true)
        for (peer in flags) {
            for (same in flags) {
                for (conflict in flags) {
                    for (selected in flags) {
                        grounds += Readable.cellBackground(false, peer, same, conflict, selected)
                    }
                }
            }
        }
        return grounds
    }

    private fun assertAtLeast(minimum: Double, foreground: Srgb, background: Srgb, label: String) {
        val ratio = contrastRatio(foreground, background)
        assertTrue(ratio >= minimum, "$label $foreground on $background is ${"%.2f".format(ratio)}, needs $minimum")
    }
}

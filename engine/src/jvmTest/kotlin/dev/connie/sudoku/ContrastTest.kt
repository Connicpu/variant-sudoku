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
import kotlin.math.min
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
        val onPaper = Readable.conflictMarkInk(Readable.paper)
        assertEquals(Readable.conflictRed, onPaper)
        assertReadsAsRed(onPaper, minSaturation = 0.9, minLightness = 0.3)
        assertEquals(Readable.conflictRedOnDark, Readable.conflictMarkInk(Readable.fog))
        for (background in cellBackgrounds()) {
            val ink = Readable.conflictMarkInk(background)
            assertAtLeast(Readable.SMALL_TEXT, ink, background, "ruled-out centre mark")
            assertReadsAsRed(ink)
        }
    }

    @Test
    fun dimmedDigitKeyStaysReadable() {
        val label = Readable.dimmedKeyLabel()
        assertEquals(Readable.dimKeyLabel, label)
        assertAtLeast(Readable.LARGE_TEXT, label, Readable.dimKeyFill, "dimmed digit key")
    }

    @Test
    fun highlightWashesLeaveAGreyLineNearlyAsVisibleAsOnPaper() {
        val lines = listOf(Srgb.parse("#8D99AE"), Srgb.parse("#B0B7C3"))
        val grounds = listOf(
            Readable.cellBackground(fogged = false, peer = true),
            Readable.cellBackground(fogged = false, sameDigit = true),
            Readable.cellBackground(fogged = false, conflict = true),
            Readable.cellBackground(fogged = false, selected = true),
            Readable.cellBackground(fogged = false, centerMarks = true),
        )
        for (line in lines) {
            val onPaper = contrastRatio(line, Readable.paper)
            for (ground in grounds) {
                val onTint = contrastRatio(line, ground)
                assertTrue(
                    onTint >= onPaper * 0.75,
                    "line $line contrast $onTint on $ground, paper was $onPaper",
                )
            }
        }
    }

    @Test
    fun highlightColorsStayDistinctOnPaperAndReadableOnFog() {
        val selected = Readable.cellBackground(fogged = false, selected = true)
        val peer = Readable.cellBackground(fogged = false, peer = true)
        val same = Readable.cellBackground(fogged = false, sameDigit = true)
        val conflict = Readable.cellBackground(fogged = false, conflict = true)
        assertTrue(selected.blue > selected.red + 12, "selection should read as blue, was $selected")
        assertTrue(conflict.red > conflict.blue + 12, "conflict should stay warm, was $conflict")
        assertTrue(distance(selected, peer) >= 28.0, "selection and peer are too close")
        assertTrue(distance(selected, same) >= 16.0, "selection and same-digit are too close")
        assertTrue(distance(peer, same) >= 18.0, "peer and same-digit are too close")
        assertTrue(distance(selected, conflict) >= 40.0, "selection and conflict are too close")
        assertAtLeast(Readable.GRAPHIC, Readable.selectRing, selected, "selection outline")
        assertAtLeast(Readable.GRAPHIC, Readable.selectRing, Readable.paper, "selection outline on paper")
        assertAtLeast(Readable.GRAPHIC, Readable.selectRingOnDark, Readable.fog, "selection outline on fog")
        assertAtLeast(Readable.GRAPHIC, Readable.sameRingOnDark, Readable.fog, "same-digit outline on fog")
        assertAtLeast(Readable.GRAPHIC, Readable.conflictRingOnDark, Readable.fog, "conflict outline on fog")
        assertAtLeast(Readable.GRAPHIC, Readable.peerRingOnDark, Readable.fog, "peer outline on fog")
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

    private fun distance(a: Srgb, b: Srgb): Double {
        val red = (a.red - b.red).toDouble()
        val green = (a.green - b.green).toDouble()
        val blue = (a.blue - b.blue).toDouble()
        return kotlin.math.sqrt(red * red + green * green + blue * blue)
    }

    /** Hue near red, and not a near-black maroon. */
    private fun assertReadsAsRed(color: Srgb, minSaturation: Double = 0.5, minLightness: Double = 0.16) {
        val (hue, saturation, lightness) = hsl(color)
        val fromRed = min(hue, 360.0 - hue)
        assertTrue(fromRed <= 20.0, "hue $hue is not red")
        assertTrue(saturation >= minSaturation, "saturation $saturation is too grey")
        assertTrue(lightness >= minLightness, "lightness $lightness is too close to black")
    }

    private fun hsl(color: Srgb): Triple<Double, Double, Double> {
        val red = color.red / 255.0
        val green = color.green / 255.0
        val blue = color.blue / 255.0
        val max = maxOf(red, green, blue)
        val minChannel = minOf(red, green, blue)
        val lightness = (max + minChannel) / 2.0
        if (max == minChannel) return Triple(0.0, 0.0, lightness)
        val delta = max - minChannel
        val saturation = if (lightness > 0.5) delta / (2.0 - max - minChannel) else delta / (max + minChannel)
        val hue = when (max) {
            red -> ((green - blue) / delta).mod(6.0)
            green -> (blue - red) / delta + 2.0
            else -> (red - green) / delta + 4.0
        } / 6.0
        return Triple(hue * 360.0, saturation, lightness)
    }

    private fun assertAtLeast(minimum: Double, foreground: Srgb, background: Srgb, label: String) {
        val ratio = contrastRatio(foreground, background)
        assertTrue(ratio >= minimum, "$label $foreground on $background is ${"%.2f".format(ratio)}, needs $minimum")
    }
}

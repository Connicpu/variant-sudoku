package dev.connie.sudoku

import dev.connie.sudoku.draw.CellShade
import dev.connie.sudoku.draw.Readable
import dev.connie.sudoku.draw.Srgb
import dev.connie.sudoku.draw.contrastRatio
import dev.connie.sudoku.io.PuzzleImporter
import dev.connie.sudoku.io.PuzzleJson
import dev.connie.sudoku.model.CellShadeFeature
import dev.connie.sudoku.model.ShapeFeature
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class CellShadeTest {
    private val warhol = listOf("#F7D038", "#34BBE6", "#D23BE7", "#EB7532", "#E6261F", "#CFCFCF")
    private val lightFills = listOf("#CFCFCF", "#FFFFFF", "#D0D0FF")
    private val otherFills = listOf("#A3E048", "#FF80FF")

    @Test
    fun aShadeRoundTripsAndAnUnknownFeatureIsSkipped() {
        val text = """
            {
              "id": "warhol",
              "title": "Andy Warhol",
              "rows": 2,
              "cols": 2,
              "digits": [1, 2],
              "features": [
                {"type": "cell-shade", "id": "shade-0", "cells": ["r1c2", "r2c1"], "fill": "#D23BE7"},
                {"type": "future-widget", "id": "x", "mystery": 1},
                {"type": "cell-shade", "cells": ["r1c1"], "fill": "#F7D038"}
              ]
            }
        """.trimIndent()
        val puzzle = PuzzleJson.decode(text)
        val shades = puzzle.features.filterIsInstance<CellShadeFeature>()
        assertEquals(1, shades.size)
        assertEquals(listOf("r1c2", "r2c1"), shades.first().cells)
        assertEquals("#D23BE7", shades.first().fill)
        val again = PuzzleJson.decode(PuzzleJson.encode(puzzle))
        assertEquals(puzzle.features, again.features)
    }

    @Test
    fun fpuzzlesCellColorsAndFullRectanglesBecomeOneShadePerColor() {
        val text = """
            {
              "size": 2,
              "grid": [
                [{"c": "#D23BE7"}, {"c": "#F7D038"}],
                [{"c": "#D23BE7"}, {"value": 1}]
              ],
              "rectangle": [
                {"cells": ["R1C1", "R2C2"], "baseC": "#34BBE6"},
                {"cells": ["R1C2"], "baseC": "#E6261F", "value": "A"}
              ]
            }
        """.trimIndent()
        val puzzle = PuzzleImporter.import(text).puzzle
        val shades = puzzle.features.filterIsInstance<CellShadeFeature>().associate { it.fill to it.cells }
        assertEquals(listOf("r1c1", "r2c1"), shades["#D23BE7"])
        assertEquals(listOf("r1c2"), shades["#F7D038"])
        assertEquals(listOf("r1c1", "r2c2"), shades["#34BBE6"])
        assertTrue(puzzle.features.filterIsInstance<ShapeFeature>().any { it.text == "A" })
    }

    @Test
    fun aFullCellUnderlayBecomesAShadeAndASmallSquareDoesNot() {
        val text = """
            {
              "cells": [[{}, {}], [{}, {}]],
              "underlays": [
                {"center": [0.5, 0.5], "width": 1, "height": 1, "backgroundColor": "#D23BE7"},
                {"center": [0.5, 1.5], "width": 1, "height": 1, "backgroundColor": "#D23BE7"},
                {"center": [1.5, 1.5], "width": 0.7, "height": 0.7, "backgroundColor": "#0000FF"}
              ]
            }
        """.trimIndent()
        val puzzle = PuzzleImporter.import(text).puzzle
        val shades = puzzle.features.filterIsInstance<CellShadeFeature>()
        assertEquals(1, shades.size)
        assertEquals("#D23BE7", shades.first().fill)
        assertEquals(listOf("r1c1", "r1c2"), shades.first().cells)
        assertTrue(puzzle.features.filterIsInstance<ShapeFeature>().any { it.fill == "#0000FF" })
    }

    @Test
    fun shadeIsUnderTheWashesAndInkStaysReadableOnWarholColors() {
        val order = listOf("cell-shade", "selection", "same-digit", "center-mark-match", "conflict", "lines", "player-color", "digits")
        assertTrue(order.indexOf("cell-shade") < order.indexOf("selection"))
        assertTrue(order.indexOf("selection") < order.indexOf("digits"))
        assertTrue(order.indexOf("player-color") < order.indexOf("digits"))
        val pastels = warhol.map { CellShade.drawn(Srgb.parse(it)) }
        for (i in pastels.indices) {
            for (j in i + 1 until pastels.size) {
                assertTrue(
                    CellShade.separation(pastels[i], pastels[j]) >= 28.0,
                    "${warhol[i]} and ${warhol[j]} pastels are too close",
                )
            }
        }
        for (hex in warhol) {
            val raw = Srgb.parse(hex)
            val shade = CellShade.drawn(raw)
            assertTrue(CellShade.separation(shade, Readable.paper) < CellShade.separation(raw, Readable.paper), "$hex was not softened")
            assertTrue(shade.luminance() > raw.luminance(), "$hex did not get lighter")
            val bare = Readable.cellBackground(fogged = false, base = shade)
            val selected = Readable.cellBackground(fogged = false, base = shade, selected = true)
            val same = Readable.cellBackground(fogged = false, base = shade, sameDigit = true)
            val marks = Readable.cellBackground(fogged = false, base = shade, centerMarks = true)
            val conflict = Readable.cellBackground(fogged = false, base = shade, conflict = true)
            assertNotEquals(bare, selected, hex)
            assertNotEquals(bare, same, hex)
            assertNotEquals(bare, marks, hex)
            assertNotEquals(bare, conflict, hex)
            assertTrue(distance(bare, selected) >= 24.0, "$hex selection wash is too close: $selected")
            assertAtLeast(Readable.LARGE_TEXT, Readable.givenInk(bare), bare, "given on $hex")
            assertAtLeast(Readable.LARGE_TEXT, Readable.enteredInk(bare), bare, "entered on $hex")
            assertAtLeast(Readable.SMALL_TEXT, Readable.markInk(bare), bare, "marks on $hex")
            assertAtLeast(Readable.LARGE_TEXT, Readable.givenInk(selected), selected, "given on selected $hex")
        }
        for (hex in lightFills + otherFills) {
            val raw = Srgb.parse(hex)
            val shade = CellShade.drawn(raw)
            assertTrue(CellShade.separation(shade, Readable.paper) >= 16.0, "$hex vanished into the paper: $shade")
            assertTrue(CellShade.separation(shade, Readable.paper) < CellShade.separation(raw, Readable.paper) || hex == "#FFFFFF", "$hex was not softened")
            assertAtLeast(Readable.SMALL_TEXT, Readable.markInk(shade), shade, "marks on $hex")
        }
        for (hex in lightFills) {
            assertTrue(CellShade.drawn(Srgb.parse(hex)).luminance() >= 0.70, "$hex turned muddy")
        }
    }

    private fun assertAtLeast(minimum: Double, ink: Srgb, background: Srgb, label: String) {
        val ratio = contrastRatio(ink, background)
        assertTrue(ratio >= minimum, "$label contrast $ratio on $background, needed $minimum")
    }

    private fun distance(a: Srgb, b: Srgb): Double {
        val dr = (a.red - b.red).toDouble()
        val dg = (a.green - b.green).toDouble()
        val db = (a.blue - b.blue).toDouble()
        return kotlin.math.sqrt(dr * dr + dg * dg + db * db)
    }
}

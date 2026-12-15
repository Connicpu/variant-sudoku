package dev.connie.sudoku.draw

import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/** sRGB colour. Channels are 0–255. */
data class Srgb(val red: Int, val green: Int, val blue: Int) {
    init {
        require(red in 0..255 && green in 0..255 && blue in 0..255)
    }

    /** WCAG relative luminance. */
    fun luminance(): Double {
        fun channel(value: Int): Double {
            val s = value / 255.0
            return if (s <= 0.04045) s / 12.92 else ((s + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * channel(red) + 0.7152 * channel(green) + 0.0722 * channel(blue)
    }

    /** This colour painted over [base] with [alpha] in 0–1. */
    fun over(base: Srgb, alpha: Double): Srgb {
        fun mix(front: Int, back: Int) = (front * alpha + back * (1.0 - alpha)).roundToInt().coerceIn(0, 255)
        return Srgb(mix(red, base.red), mix(green, base.green), mix(blue, base.blue))
    }

    companion object {
        /**
         * Accepts `#RGB`, `#ARGB`, `#RRGGBB`, and `#AARRGGBB`.
         * A short or broken value becomes a mid gray rather than throwing.
         */
        fun parse(hex: String): Srgb {
            val body = hex.trim().removePrefix("#")
            val rgb = when (body.length) {
                3 -> body.flatMap { listOf(it, it) }.joinToString("")
                4 -> body.flatMap { listOf(it, it) }.joinToString("").substring(2)
                6 -> body
                8 -> body.substring(2)
                else -> "B0B7C3"
            }
            val red = rgb.substring(0, 2).toIntOrNull(16)
            val green = rgb.substring(2, 4).toIntOrNull(16)
            val blue = rgb.substring(4, 6).toIntOrNull(16)
            if (red == null || green == null || blue == null) return Srgb(0xB0, 0xB7, 0xC3)
            return Srgb(red, green, blue)
        }
    }
}

fun contrastRatio(foreground: Srgb, background: Srgb): Double {
    val lighter = max(foreground.luminance(), background.luminance())
    val darker = min(foreground.luminance(), background.luminance())
    return (lighter + 0.05) / (darker + 0.05)
}

/**
 * Ink chosen from the luminance of the cell it sits on.
 * Small text (pencil marks, cage sums) needs [SMALL_TEXT]. Large digits need [LARGE_TEXT].
 */
object Readable {
    const val SMALL_TEXT = 4.5
    const val LARGE_TEXT = 3.0
    const val GRAPHIC = 3.0

    val black = Srgb(0, 0, 0)
    val light = Srgb(0xF7, 0xF4, 0xEC)
    val paper = Srgb.parse("#F6F1E7")
    val fog = Srgb.parse("#4A5C70")
    val given = Srgb.parse("#24312C")
    val entered = Srgb.parse("#1F6B4A")
    val enteredOnDark = Srgb.parse("#D8F3E4")
    /** Saturated crimson, close to #B00020. #B00020 itself misses 4.5:1 on the selection tint. */
    val conflictRed = Srgb(0xB0, 0x00, 0x20)
    /** Light red on fog and other dark cells. */
    val conflictRedOnDark = Srgb(0xFF, 0xC8, 0xC8)
    /**
     * Deepest red used when a dark stacked tint is too close to [conflictRed].
     * Still a red, not a near-black.
     */
    private val conflictRedDeep = Srgb(0x48, 0x14, 0x14)

    /** Warm grey. Quieter than selection, and not blue. */
    val peer = Srgb.parse("#D9D2C4")
    /** Pale lilac, so a matching digit is not the same blue as the selection. */
    val sameDigit = Srgb.parse("#C8C0E0")
    /** Peach, kept warm so it is not another blue. */
    val conflict = Srgb.parse("#E8B0A0")
    /** Muted sky blue. Soft, and clearly blue on the cream paper. */
    val select = Srgb.parse("#B9D4EE")
    /** Soft sage for cells whose center marks contain a chosen set. */
    val centerMarks = Srgb.parse("#C5DDD0")
    /**
     * The pigments are already light, so these opacities read as a moderate tint.
     * A grey thermometer still sits on a ground close to the paper.
     */
    const val peerAlpha = 0x9E
    const val sameAlpha = 0x9E
    const val conflictAlpha = 0x8C
    const val selectAlpha = 0xB3
    const val centerMarksAlpha = 0x9E
    /** Outline on a revealed cell. Deeper than the wash, still muted. */
    val peerRing = Srgb.parse("#8A8174")
    val sameRing = Srgb.parse("#6A5890")
    val conflictRing = Srgb.parse("#A84E3C")
    val selectRing = Srgb.parse("#4E789C")
    val centerMarksRing = Srgb.parse("#5E8F78")
    /** Same hues, light enough to read on fog. */
    val peerRingOnDark = Srgb.parse("#E7E0D4")
    val sameRingOnDark = Srgb.parse("#E4DCF2")
    val conflictRingOnDark = Srgb.parse("#F6D5CC")
    val selectRingOnDark = Srgb.parse("#D7E8F6")
    val centerMarksRingOnDark = Srgb.parse("#D7EDE3")

    val playerColors = listOf("#F4D35E", "#EE964B", "#F95738", "#8AC926", "#1982C4", "#6A4C93")
    /** Grey fill for a digit key whose digit is already placed N times. */
    val dimKeyFill = Srgb.parse("#D9DDD8")
    /** Grey label on [dimKeyFill]. Clears 3:1 and stays readable. */
    val dimKeyLabel = Srgb.parse("#6A736C")

    /**
     * Prefer [preferred] when it already clears [minimum]. Otherwise black or [light],
     * whichever contrasts more, so a dark cell gets light ink and a light cell gets dark ink.
     */
    fun ink(background: Srgb, preferred: Srgb, minimum: Double): Srgb {
        if (contrastRatio(preferred, background) >= minimum) return preferred
        val darkRatio = contrastRatio(black, background)
        val lightRatio = contrastRatio(light, background)
        return when {
            darkRatio >= minimum && darkRatio >= lightRatio -> black
            lightRatio >= minimum -> light
            darkRatio >= lightRatio -> black
            else -> light
        }
    }

    /** User digits stay green on a light cell and a light green on a dark one. */
    fun enteredInk(background: Srgb): Srgb {
        val preferred = if (background.luminance() < 0.45) enteredOnDark else entered
        return ink(background, preferred, LARGE_TEXT)
    }

    fun givenInk(background: Srgb): Srgb = ink(background, given, LARGE_TEXT)

    fun markInk(background: Srgb): Srgb = ink(background, given, SMALL_TEXT)

    /** Label for a dimmed but still tappable digit key. Large-text contrast is enough. */
    fun dimmedKeyLabel(background: Srgb = dimKeyFill): Srgb = ink(background, dimKeyLabel, LARGE_TEXT)

    /**
     * Red for a centre mark a placed digit rules out.
     * [conflictRed] is used wherever it already clears 4.5:1. A darker tint gets a
     * red shifted just far enough toward [conflictRedDeep] to clear, not toward black.
     * Fog and other dark grounds keep [conflictRedOnDark].
     */
    fun conflictMarkInk(background: Srgb): Srgb {
        if (contrastRatio(conflictRed, background) >= SMALL_TEXT) return conflictRed
        val lightRatio = contrastRatio(conflictRedOnDark, background)
        if (lightRatio >= SMALL_TEXT && lightRatio > contrastRatio(conflictRed, background)) {
            return conflictRedOnDark
        }
        if (contrastRatio(conflictRedDeep, background) < SMALL_TEXT) return conflictRed
        var lo = 0.0
        var hi = 1.0
        var best = conflictRedDeep
        repeat(12) {
            val mid = (lo + hi) / 2.0
            val mixed = mix(conflictRed, conflictRedDeep, mid)
            if (contrastRatio(mixed, background) >= SMALL_TEXT) {
                best = mixed
                hi = mid
            } else {
                lo = mid
            }
        }
        return best
    }

    /**
     * What a revealed cell is after the highlight wash drawn under the lines.
     * Fog is not tinted. On fog the painter uses the light outline of the same hue.
     */
    fun cellBackground(
        fogged: Boolean,
        peer: Boolean = false,
        sameDigit: Boolean = false,
        conflict: Boolean = false,
        selected: Boolean = false,
        centerMarks: Boolean = false,
        base: Srgb? = null,
    ): Srgb {
        if (fogged) return fog
        var color = base ?: paper
        if (peer) color = this.peer.over(color, peerAlpha / 255.0)
        if (sameDigit) color = this.sameDigit.over(color, sameAlpha / 255.0)
        if (centerMarks) color = this.centerMarks.over(color, centerMarksAlpha / 255.0)
        if (conflict) color = this.conflict.over(color, conflictAlpha / 255.0)
        if (selected) color = this.select.over(color, selectAlpha / 255.0)
        return color
    }

    /**
     * Move [color] toward black or white until it clears [minimum] against [background].
     * Used for strokes such as arrows, which are not text but still have to be visible.
     */
    fun graphic(color: Srgb, background: Srgb, minimum: Double = GRAPHIC): Srgb {
        if (contrastRatio(color, background) >= minimum) return color
        val toward = if (contrastRatio(black, background) >= contrastRatio(light, background)) black else light
        var best = toward
        var lo = 0.0
        var hi = 1.0
        repeat(16) {
            val mid = (lo + hi) / 2.0
            val mixed = mix(color, toward, mid)
            if (contrastRatio(mixed, background) >= minimum) {
                best = mixed
                hi = mid
            } else {
                lo = mid
            }
        }
        return best
    }

    private fun mix(from: Srgb, to: Srgb, amount: Double): Srgb {
        fun channel(start: Int, end: Int) = (start + (end - start) * amount).roundToInt().coerceIn(0, 255)
        return Srgb(channel(from.red, to.red), channel(from.green, to.green), channel(from.blue, to.blue))
    }
}

/** The arrowhead is drawn on the last shaft cell, so it shows only when that cell is revealed. */
fun <T> arrowHeadVisible(shaft: List<T>, visible: (T) -> Boolean): Boolean =
    shaft.isNotEmpty() && visible(shaft.last())

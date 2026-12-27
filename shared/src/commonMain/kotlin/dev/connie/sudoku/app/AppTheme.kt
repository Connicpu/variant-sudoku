package dev.connie.sudoku.app

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import dev.connie.sudoku.draw.Readable
import dev.connie.sudoku.draw.Srgb

enum class AppTheme(
    val key: String,
    val label: String,
    val subtitle: String,
    val isDark: Boolean,
) {
    SYSTEM("system", "Follow device", "Solarized Light by day, Dark at night", isDark = false),
    SOLARIZED_LIGHT("solarized_light", "Solarized Light", "Warm cream paper & forest ink", isDark = false),
    DARK("dark", "Dark", "Low-glare charcoal & light digits", isDark = true),
    PAPER_WHITE("paper_white", "Paper White", "Clean bright white & crisp ink", isDark = false),
    NEWSPAPER("newspaper", "Newspaper", "Classic newsprint gray, red errors", isDark = false),
    ;

    fun resolve(systemDark: Boolean): AppTheme = when (this) {
        SYSTEM -> if (systemDark) DARK else SOLARIZED_LIGHT
        else -> this
    }

    companion object {
        fun fromKey(key: String?): AppTheme = entries.firstOrNull { it.key == key } ?: SYSTEM
    }
}

/** How a theme repaints puzzle clue colors (thermometers, arrows, cages, shapes, marks). */
enum class BoardClueMode {
    /** Puzzle colors are drawn exactly as authored (Solarized Light, Paper White). */
    Original,
    /** Neutral newsprint grays taken from the theme's clue tokens (Newspaper). */
    Newsprint,
    /** Muted dark clue tones from the theme's clue tokens, keeping a hint of hue for colored clues (Dark). */
    DarkMuted,
}

/** Which kind of clue a board color paints, so each theme can pick the right token. */
enum class BoardClueRole {
    /** Broad clue fills drawn behind digits: thermometer lines and bulbs, shape fills, filled marks. */
    Fill,
    /** Thin clue strokes, outlines, and clue text: arrows, cages, shape outlines, open circles, labels. */
    Stroke,
    /** Cell shading and highlights painted under everything else. */
    Region,
}

data class ThemeMedalColors(val wash: Color, val accent: Color, val ink: Color)
data class ThemeTierColors(val stripe: Color, val wash: Color, val ink: Color)

data class AppPalette(
    val theme: AppTheme,
    val paper: Color,
    val ink: Color,
    val onInk: Color,
    val gridInk: Color,
    val mutedInk: Color,
    val cardSurface: Color,
    val cardBorder: Color,
    val softWash: Color,
    val ruleChipWash: Color,
    val progressTrack: Color,
    val solvedWash: Color,
    val progressAmber: Color,
    val progressAmberWash: Color,
    val progressNeutral: Color,
    val progressNeutralWash: Color,
    val generatedInk: Color,
    val generatedWash: Color,
    val errorText: Color,
    val gold: ThemeMedalColors,
    val silver: ThemeMedalColors,
    val bronze: ThemeMedalColors,
    val breezy: ThemeTierColors,
    val moderate: ThemeTierColors,
    val tricky: ThemeTierColors,
    val chewy: ThemeTierColors,
    val boardGround: Srgb,
    val selectTint: Color,
    val peerTint: Color,
    val sameDigitTint: Color,
    val centerMarkTint: Color,
    val conflictTint: Color,
    val selectRing: Color,
    val selectRingOnFog: Color,
    val conflictRing: Color,
    val conflictRingOnFog: Color,
    val sameRing: Color,
    val sameRingOnFog: Color,
    val centerMarksRing: Color,
    val centerMarksRingOnFog: Color,
    val peerRingOnFog: Color,
    val fogShade: Color,
    val gridThin: Color,
    val gridThick: Color,
    val givenInk: Color?,
    val enteredInk: Color?,
    val markInk: Color?,
    val conflictMarkInk: Color?,
    val isMonochromeBoard: Boolean,
    val boardClueMode: BoardClueMode,
    /** Broad clue fills behind digits (thermometer lines and bulbs, shape fills, filled marks). */
    val clueFill: Color,
    /** Thin clue strokes, outlines, and clue text (arrows, cages, shape outlines, labels). */
    val clueStroke: Color,
    /** Background of a solved puzzle card on the Daily home screen. */
    val solvedCard: Color,
) {
    fun materialColorScheme(): ColorScheme = when {
        theme.isDark -> darkColorScheme(
            primary = ink,
            onPrimary = onInk,
            secondary = ink,
            onSecondary = onInk,
            background = paper,
            onBackground = gridInk,
            surface = cardSurface,
            onSurface = gridInk,
            surfaceVariant = softWash,
            onSurfaceVariant = mutedInk,
            outline = cardBorder,
        )
        theme == AppTheme.SOLARIZED_LIGHT -> lightColorScheme(
            primary = ink,
            secondary = ink,
        )
        else -> lightColorScheme(
            primary = ink,
            onPrimary = onInk,
            secondary = ink,
            onSecondary = onInk,
            background = paper,
            onBackground = gridInk,
            surface = cardSurface,
            onSurface = gridInk,
            surfaceVariant = softWash,
            onSurfaceVariant = mutedInk,
            outline = cardBorder,
        )
    }

    /** True when [materialColorScheme] matches the exact original `lightColorScheme(primary = ink, secondary = ink)`. */
    fun matchesOriginalLightColorScheme(): Boolean {
        val actual = materialColorScheme()
        val expected = lightColorScheme(primary = ink, secondary = ink)
        return actual.primary == expected.primary &&
            actual.onPrimary == expected.onPrimary &&
            actual.secondary == expected.secondary &&
            actual.onSecondary == expected.onSecondary &&
            actual.background == expected.background &&
            actual.onBackground == expected.onBackground &&
            actual.surface == expected.surface &&
            actual.onSurface == expected.onSurface &&
            actual.surfaceVariant == expected.surfaceVariant &&
            actual.onSurfaceVariant == expected.onSurfaceVariant &&
            actual.outline == expected.outline
    }

    /** Adapts a board feature color (thermo, line, arrow, highlight) for the active theme. */
    fun adaptBoardColor(raw: Color, forLineOrArrow: Boolean = false): Color =
        adaptBoardClue(raw, if (forLineOrArrow) BoardClueRole.Stroke else BoardClueRole.Region)

    /** Adapts a puzzle clue color for this theme, using the theme's clue tokens. */
    fun adaptBoardClue(raw: Color, role: BoardClueRole): Color = when (boardClueMode) {
        BoardClueMode.Original -> raw
        BoardClueMode.Newsprint -> when (role) {
            BoardClueRole.Fill -> clueFill.copy(alpha = raw.alpha)
            BoardClueRole.Stroke -> clueStroke.copy(alpha = raw.alpha)
            BoardClueRole.Region -> {
                val lum = luminance(raw)
                // Paper-white regions stay paper; other shades become soft newsprint grays.
                if (raw.red >= 0.97f && raw.green >= 0.97f && raw.blue >= 0.97f) raw
                else gray(lum.coerceIn(0.62f, 0.86f), raw.alpha)
            }
        }
        BoardClueMode.DarkMuted -> when (role) {
            BoardClueRole.Fill -> darkClue(raw, clueFill, keepHue = true)
            BoardClueRole.Stroke -> darkClue(raw, clueStroke, keepHue = true)
            BoardClueRole.Region -> {
                val lum = luminance(raw)
                if (lum <= 0.30f) raw else darkClue(raw, clueFill, keepHue = true)
            }
        }
    }

    private fun luminance(c: Color): Float = 0.299f * c.red + 0.587f * c.green + 0.114f * c.blue

    private fun gray(value: Float, alpha: Float): Color = Color(value, value, value, alpha)

    /**
     * Moves [raw] to the brightness of [token]. Neutral grays (like the usual `#CFCFCF` clue gray)
     * become [token] exactly; colored clues keep their hue, scaled to the token's brightness and
     * softened toward it so they stay muted on the dark board.
     */
    private fun darkClue(raw: Color, token: Color, keepHue: Boolean): Color {
        val maxC = maxOf(raw.red, raw.green, raw.blue)
        val minC = minOf(raw.red, raw.green, raw.blue)
        val saturation = if (maxC <= 0f) 0f else (maxC - minC) / maxC
        if (!keepHue || saturation < 0.18f || maxC <= 0.02f) return token.copy(alpha = raw.alpha)
        val target = luminance(token)
        val scale = target / luminance(raw).coerceAtLeast(0.001f)
        var r = raw.red * scale
        var g = raw.green * scale
        var b = raw.blue * scale
        val peak = maxOf(r, g, b)
        if (peak > 1f) {
            r /= peak; g /= peak; b /= peak
        }
        val soften = 0.35f
        return Color(
            red = (r + (token.red - r) * soften).coerceIn(0f, 1f),
            green = (g + (token.green - g) * soften).coerceIn(0f, 1f),
            blue = (b + (token.blue - b) * soften).coerceIn(0f, 1f),
            alpha = raw.alpha,
        )
    }

    fun givenArgb(background: Srgb, fogged: Boolean): Int {
        if (fogged) return Readable.givenInk(background).toArgbInt()
        return givenInk?.toArgb() ?: Readable.givenInk(background).toArgbInt()
    }

    fun enteredArgb(background: Srgb, fogged: Boolean): Int {
        if (fogged) return Readable.enteredInk(background).toArgbInt()
        return enteredInk?.toArgb() ?: Readable.enteredInk(background).toArgbInt()
    }

    fun markArgb(background: Srgb, fogged: Boolean): Int {
        if (fogged) return Readable.markInk(background).toArgbInt()
        return markInk?.toArgb() ?: Readable.markInk(background).toArgbInt()
    }

    fun conflictMarkArgb(background: Srgb, fogged: Boolean): Int {
        if (fogged) return Readable.conflictMarkInk(background).toArgbInt()
        return conflictMarkInk?.toArgb() ?: Readable.conflictMarkInk(background).toArgbInt()
    }
}

private fun Srgb.toComposeColor(alpha: Float = 1f): Color =
    Color(red / 255f, green / 255f, blue / 255f, alpha)

private fun Srgb.toComposeColor(alphaByte: Int): Color =
    Color(red / 255f, green / 255f, blue / 255f, alphaByte / 255f)

private fun Srgb.toArgbInt(): Int = packRgb(red, green, blue)

fun paletteFor(theme: AppTheme, systemDark: Boolean = false): AppPalette {
    val resolved = theme.resolve(systemDark)
    return when (resolved) {
    AppTheme.SYSTEM, AppTheme.SOLARIZED_LIGHT -> AppPalette(
        theme = resolved,
        paper = Color(0xFFF6F1E7),
        ink = Color(0xFF1F6B4A),
        onInk = Color.White,
        gridInk = Color(0xFF24312C),
        mutedInk = Color(0xFF5A655F),
        cardSurface = Color(0xFFFFFDF8),
        cardBorder = Color(0xFFE3DAC9),
        softWash = Color(0xFFF3EDE1),
        ruleChipWash = Color(0xFFEDE7DB),
        progressTrack = Color(0xFFE5DDD0),
        solvedWash = Color(0xFFE3F2EA),
        progressAmber = Color(0xFF8A5A12),
        progressAmberWash = Color(0xFFF6E7C8),
        progressNeutral = Color(0xFF3E4741),
        progressNeutralWash = Color(0xFFE7E4DC),
        generatedInk = Color(0xFF5B4B8A),
        generatedWash = Color(0xFFE9E4F5),
        errorText = Color(0xFF9C3B2E),
        gold = ThemeMedalColors(Color(0xFFFFF3CC), Color(0xFFC98F14), Color(0xFF8A5D00)),
        silver = ThemeMedalColors(Color(0xFFEAF0F5), Color(0xFF7B8E9F), Color(0xFF425260)),
        bronze = ThemeMedalColors(Color(0xFFF6E7DA), Color(0xFFB36B3B), Color(0xFF7D4826)),
        breezy = ThemeTierColors(Color(0xFF1F6B4A), Color(0xFFE3F2EA), Color(0xFF1B5A40)),
        moderate = ThemeTierColors(Color(0xFF1A586B), Color(0xFFE1EFF4), Color(0xFF164A5B)),
        tricky = ThemeTierColors(Color(0xFF9A6610), Color(0xFFF9EED3), Color(0xFF734A08)),
        chewy = ThemeTierColors(Color(0xFF943A1F), Color(0xFFF8E5DC), Color(0xFF7A2D16)),
        boardGround = Srgb(0xF6, 0xF1, 0xE7),
        selectTint = Readable.select.toComposeColor(Readable.selectAlpha),
        peerTint = Readable.peer.toComposeColor(Readable.peerAlpha),
        sameDigitTint = Readable.sameDigit.toComposeColor(Readable.sameAlpha),
        centerMarkTint = Readable.centerMarks.toComposeColor(Readable.centerMarksAlpha),
        conflictTint = Readable.conflict.toComposeColor(Readable.conflictAlpha),
        selectRing = Readable.selectRing.toComposeColor(),
        selectRingOnFog = Readable.selectRingOnDark.toComposeColor(),
        conflictRing = Readable.conflictRing.toComposeColor(),
        conflictRingOnFog = Readable.conflictRingOnDark.toComposeColor(),
        sameRing = Readable.sameRing.toComposeColor(),
        sameRingOnFog = Readable.sameRingOnDark.toComposeColor(),
        centerMarksRing = Readable.centerMarksRing.toComposeColor(),
        centerMarksRingOnFog = Readable.centerMarksRingOnDark.toComposeColor(),
        peerRingOnFog = Readable.peerRingOnDark.toComposeColor(),
        fogShade = Color(0xFF4A5C70),
        gridThin = Color(0xFF24312C),
        gridThick = Color(0xFF24312C),
        givenInk = null,
        enteredInk = null,
        markInk = null,
        conflictMarkInk = null,
        isMonochromeBoard = false,
        boardClueMode = BoardClueMode.Original,
        clueFill = Color(0xFFCFCFCF),
        clueStroke = Color(0xFF8D99AE),
        solvedCard = Color(0xFFF3FAF6),
    )

    AppTheme.DARK -> AppPalette(
        theme = resolved,
        paper = Color(0xFF131816),
        ink = Color(0xFF58B88C),
        onInk = Color(0xFF0C1812),
        gridInk = Color(0xFFE6ECE8),
        mutedInk = Color(0xFF9AA8A0),
        cardSurface = Color(0xFF1C2320),
        cardBorder = Color(0xFF2F3B36),
        softWash = Color(0xFF242D29),
        ruleChipWash = Color(0xFF28332E),
        progressTrack = Color(0xFF2E3A35),
        solvedWash = Color(0xFF1D352B),
        progressAmber = Color(0xFFE4B45E),
        progressAmberWash = Color(0xFF332917),
        progressNeutral = Color(0xFFC8D2CC),
        progressNeutralWash = Color(0xFF262E2B),
        generatedInk = Color(0xFFB5A4E8),
        generatedWash = Color(0xFF2A243B),
        errorText = Color(0xFFFF7A7A),
        gold = ThemeMedalColors(Color(0xFF332914), Color(0xFFE2AE3B), Color(0xFFF7D47A)),
        silver = ThemeMedalColors(Color(0xFF222B33), Color(0xFF98AEC2), Color(0xFFD2E0EC)),
        bronze = ThemeMedalColors(Color(0xFF32231B), Color(0xFFD18654), Color(0xFFF0B48C)),
        breezy = ThemeTierColors(Color(0xFF58B88C), Color(0xFF1B3328), Color(0xFF8BE0B7)),
        moderate = ThemeTierColors(Color(0xFF5BA9C7), Color(0xFF192D36), Color(0xFF8ED0EA)),
        tricky = ThemeTierColors(Color(0xFFD9A640), Color(0xFF332915), Color(0xFFF2CB74)),
        chewy = ThemeTierColors(Color(0xFFE07A5F), Color(0xFF38201B), Color(0xFFF5A38D)),
        boardGround = Srgb(0x18, 0x20, 0x1D),
        selectTint = Color(0xFF58B88C).copy(alpha = 0.28f),
        peerTint = Color(0xFF476357).copy(alpha = 0.22f),
        sameDigitTint = Color(0xFF5BA9C7).copy(alpha = 0.26f),
        centerMarkTint = Color(0xFFD9A640).copy(alpha = 0.22f),
        conflictTint = Color(0xFFE05252).copy(alpha = 0.32f),
        selectRing = Color(0xFF6CD4A5),
        selectRingOnFog = Color(0xFF8AE0BA),
        conflictRing = Color(0xFFF26D6D),
        conflictRingOnFog = Color(0xFFFF8A8A),
        sameRing = Color(0xFF6BC0E0),
        sameRingOnFog = Color(0xFF8FD4ED),
        centerMarksRing = Color(0xFFE8B955),
        centerMarksRingOnFog = Color(0xFFF5CE78),
        peerRingOnFog = Color(0xFF7B9489),
        fogShade = Color(0xFF2B3845),
        gridThin = Color(0xFF4C5C55),
        gridThick = Color(0xFFAAB8B0),
        givenInk = Color(0xFFF2F6F3),
        enteredInk = Color(0xFF76D9AA),
        markInk = Color(0xFFB4C4BC),
        conflictMarkInk = Color(0xFFFF7A7A),
        isMonochromeBoard = false,
        boardClueMode = BoardClueMode.DarkMuted,
        clueFill = Color(0xFF404643),
        clueStroke = Color(0xFF78827C),
        solvedCard = Color(0xFF1D352B),
    )

    AppTheme.PAPER_WHITE -> AppPalette(
        theme = resolved,
        paper = Color(0xFFFFFFFF),
        ink = Color(0xFF156544),
        onInk = Color.White,
        gridInk = Color(0xFF18201D),
        mutedInk = Color(0xFF5A656B),
        cardSurface = Color(0xFFF7F8FA),
        cardBorder = Color(0xFFDCE1E7),
        softWash = Color(0xFFF0F3F6),
        ruleChipWash = Color(0xFFEAEEF2),
        progressTrack = Color(0xFFE2E7EC),
        solvedWash = Color(0xFFE1F3EA),
        progressAmber = Color(0xFF8A5A12),
        progressAmberWash = Color(0xFFFEF3D6),
        progressNeutral = Color(0xFF3E4741),
        progressNeutralWash = Color(0xFFECEFF2),
        generatedInk = Color(0xFF5B4B8A),
        generatedWash = Color(0xFFEDE8F7),
        errorText = Color(0xFFB42318),
        gold = ThemeMedalColors(Color(0xFFFFF6D6), Color(0xFFC98F14), Color(0xFF8A5D00)),
        silver = ThemeMedalColors(Color(0xFFEEF3F8), Color(0xFF7B8E9F), Color(0xFF3F505E)),
        bronze = ThemeMedalColors(Color(0xFFFAECE1), Color(0xFFB36B3B), Color(0xFF7D4826)),
        breezy = ThemeTierColors(Color(0xFF156544), Color(0xFFE4F4EC), Color(0xFF156544)),
        moderate = ThemeTierColors(Color(0xFF155166), Color(0xFFE3F2F8), Color(0xFF155166)),
        tricky = ThemeTierColors(Color(0xFF75520A), Color(0xFFFCF2D6), Color(0xFF75520A)),
        chewy = ThemeTierColors(Color(0xFF882E14), Color(0xFFFCE8E0), Color(0xFF882E14)),
        boardGround = Srgb(0xFF, 0xFF, 0xFF),
        selectTint = Readable.select.toComposeColor(Readable.selectAlpha),
        peerTint = Readable.peer.toComposeColor(Readable.peerAlpha),
        sameDigitTint = Readable.sameDigit.toComposeColor(Readable.sameAlpha),
        centerMarkTint = Readable.centerMarks.toComposeColor(Readable.centerMarksAlpha),
        conflictTint = Readable.conflict.toComposeColor(Readable.conflictAlpha),
        selectRing = Readable.selectRing.toComposeColor(),
        selectRingOnFog = Readable.selectRingOnDark.toComposeColor(),
        conflictRing = Readable.conflictRing.toComposeColor(),
        conflictRingOnFog = Readable.conflictRingOnDark.toComposeColor(),
        sameRing = Readable.sameRing.toComposeColor(),
        sameRingOnFog = Readable.sameRingOnDark.toComposeColor(),
        centerMarksRing = Readable.centerMarksRing.toComposeColor(),
        centerMarksRingOnFog = Readable.centerMarksRingOnDark.toComposeColor(),
        peerRingOnFog = Readable.peerRingOnDark.toComposeColor(),
        fogShade = Color(0xFF4A5C70),
        gridThin = Color(0xFF18201D).copy(alpha = 0.25f),
        gridThick = Color(0xFF18201D),
        givenInk = null,
        enteredInk = null,
        markInk = null,
        conflictMarkInk = null,
        isMonochromeBoard = false,
        boardClueMode = BoardClueMode.Original,
        clueFill = Color(0xFFCFCFCF),
        clueStroke = Color(0xFF8D99AE),
        solvedCard = Color(0xFFE1F3EA),
    )

    AppTheme.NEWSPAPER -> AppPalette(
        theme = resolved,
        paper = Color(0xFFEDEDEA),
        ink = Color(0xFF1C1C1C),
        onInk = Color.White,
        gridInk = Color(0xFF141414),
        mutedInk = Color(0xFF555552),
        cardSurface = Color(0xFFF6F6F3),
        cardBorder = Color(0xFFC8C8C2),
        softWash = Color(0xFFE3E3DD),
        ruleChipWash = Color(0xFFE0E0DA),
        progressTrack = Color(0xFFD2D2CC),
        solvedWash = Color(0xFFDFE0DC),
        progressAmber = Color(0xFF3A3A38),
        progressAmberWash = Color(0xFFE4E4DE),
        progressNeutral = Color(0xFF3A3A38),
        progressNeutralWash = Color(0xFFE4E4DE),
        generatedInk = Color(0xFF2E2E2C),
        generatedWash = Color(0xFFE2E2DC),
        errorText = Color(0xFFC92A2A),
        gold = ThemeMedalColors(Color(0xFFE5E5DF), Color(0xFF2B2B29), Color(0xFF141414)),
        silver = ThemeMedalColors(Color(0xFFEAEAE6), Color(0xFF666662), Color(0xFF2E2E2C)),
        bronze = ThemeMedalColors(Color(0xFFE8E7E3), Color(0xFF52524E), Color(0xFF262624)),
        breezy = ThemeTierColors(Color(0xFF4A4A47), Color(0xFFE6E6E1), Color(0xFF222220)),
        moderate = ThemeTierColors(Color(0xFF383836), Color(0xFFE3E3DE), Color(0xFF1E1E1C)),
        tricky = ThemeTierColors(Color(0xFF262624), Color(0xFFDFDFDA), Color(0xFF181816)),
        chewy = ThemeTierColors(Color(0xFF141414), Color(0xFFDADAD4), Color(0xFF101010)),
        boardGround = Srgb(0xED, 0xED, 0xEA),
        selectTint = Color(0xFF000000).copy(alpha = 0.16f),
        peerTint = Color(0xFF000000).copy(alpha = 0.06f),
        sameDigitTint = Color(0xFF000000).copy(alpha = 0.12f),
        centerMarkTint = Color(0xFF000000).copy(alpha = 0.09f),
        conflictTint = Color(0xFFD93025).copy(alpha = 0.24f),
        selectRing = Color(0xFF141414),
        selectRingOnFog = Color(0xFFE8E8E4),
        conflictRing = Color(0xFFC92A2A),
        conflictRingOnFog = Color(0xFFFF7A7A),
        sameRing = Color(0xFF444440),
        sameRingOnFog = Color(0xFFD0D0CC),
        centerMarksRing = Color(0xFF585854),
        centerMarksRingOnFog = Color(0xFFC4C4C0),
        peerRingOnFog = Color(0xFF8A8A86),
        fogShade = Color(0xFF52524E),
        gridThin = Color(0xFF141414).copy(alpha = 0.28f),
        gridThick = Color(0xFF141414),
        givenInk = Color(0xFF111111),
        enteredInk = Color(0xFF3A3A38),
        markInk = Color(0xFF4A4A46),
        conflictMarkInk = Color(0xFFC92A2A),
        isMonochromeBoard = true,
        boardClueMode = BoardClueMode.Newsprint,
        clueFill = Color(0xFFD4D2CA),
        clueStroke = Color(0xFFA6A49C),
        solvedCard = Color(0xFFDFE0DC),
    )
}

}

val LocalAppPalette = compositionLocalOf { paletteFor(AppTheme.SOLARIZED_LIGHT) }

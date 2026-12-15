package dev.connie.sudoku.app

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import dev.connie.sudoku.model.Puzzle
import dev.connie.sudoku.progress.ProgressNote
import dev.connie.sudoku.progress.SavedProgress
import dev.connie.sudoku.state.PlayState
import kotlinx.coroutines.CoroutineDispatcher

/** Boolean preferences. Android keeps the existing `catalog` SharedPreferences file. */
interface PrefStore {
    fun contains(key: String): Boolean
    fun getBoolean(key: String, default: Boolean): Boolean
    fun putBoolean(key: String, value: Boolean)
    fun remove(key: String)
}

/** Text files under the catalog directory (`index.json`, `mirror.json`, `puzzles/<id>.json`). */
interface TextFiles {
    fun read(path: String): String?
    fun write(path: String, text: String)
    fun list(directory: String): List<String>
    fun deleteRecursively(path: String)
}

class HttpStatus(val code: Int, url: String) : Exception("HTTP $code from $url")

interface HttpGet {
    fun get(url: String): String
}

/** Saved solve sessions. The Android store is the existing progress directory. */
interface ProgressStore {
    fun read(puzzle: Puzzle): SavedProgress?
    fun write(
        puzzle: Puzzle,
        state: PlayState,
        solvedNow: Boolean,
        cageStrikes: Map<String, List<String>>? = null,
    )

    fun readIndex(nowEpochMillis: Long): Map<String, ProgressNote>
    fun ids(): Set<String>
    fun restart(puzzle: Puzzle, fresh: PlayState): PlayState
}

interface SudokuHost {
    val library: PuzzleLibrary
    val progress: ProgressStore
    fun unmeteredNetwork(): Boolean
    fun openUrl(url: String)
}

internal expect val IoDispatcher: CoroutineDispatcher

internal expect fun epochMillis(): Long

internal expect fun uptimeMillis(): Long

@Composable
internal expect fun ObserveForeground(key: Any?, onStop: () -> Unit, onStart: () -> Unit)

internal enum class GlyphAlign { Left, Center }

/**
 * Canvas text. The Android actual uses `android.graphics.Paint` the way the
 * grid did before the UI moved, so digits land on the same baselines.
 */
internal expect class Glyphs() {
    fun draw(
        scope: DrawScope,
        text: String,
        x: Float,
        baseline: Float,
        sizePx: Float,
        argb: Int,
        align: GlyphAlign,
        fakeBold: Boolean,
        boldFace: Boolean,
        start: Int,
        end: Int,
    )

    fun measure(
        text: String,
        sizePx: Float,
        fakeBold: Boolean,
        boldFace: Boolean,
        start: Int,
        end: Int,
    ): Float

    fun baseline(centerY: Float, sizePx: Float, boldFace: Boolean): Float

    fun halfHeight(sizePx: Float, boldFace: Boolean): Float
}

internal expect fun parseHexColor(hex: String): Color

internal expect fun packRgb(red: Int, green: Int, blue: Int): Int

internal fun Color.packedArgb(): Int {
    val a = (alpha * 255f).toInt()
    val r = (red * 255f).toInt()
    val g = (green * 255f).toInt()
    val b = (blue * 255f).toInt()
    return (a shl 24) or (r shl 16) or (g shl 8) or b
}

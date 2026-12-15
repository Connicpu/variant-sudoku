package dev.connie.sudoku.app

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import dev.connie.sudoku.model.Puzzle
import dev.connie.sudoku.progress.ProgressNote
import dev.connie.sudoku.progress.SavedProgress
import dev.connie.sudoku.progress.contentHash
import dev.connie.sudoku.state.PlayState
import kotlin.JsFun
import kotlin.js.ExperimentalWasmJsInterop
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers

@OptIn(ExperimentalWasmJsInterop::class)
@JsFun("() => Date.now()")
private external fun dateNow(): Double

internal actual val IoDispatcher: CoroutineDispatcher = Dispatchers.Default

internal actual fun epochMillis(): Long = dateNow().toLong()

internal actual fun uptimeMillis(): Long = dateNow().toLong()

@Composable
internal actual fun ObserveForeground(key: Any?, onStop: () -> Unit, onStart: () -> Unit) {
}

internal actual class Glyphs actual constructor() {
    actual fun draw(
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
    ) = Unit

    actual fun measure(
        text: String,
        sizePx: Float,
        fakeBold: Boolean,
        boldFace: Boolean,
        start: Int,
        end: Int,
    ): Float = (end - start).coerceAtLeast(0) * sizePx * 0.5f

    actual fun baseline(centerY: Float, sizePx: Float, boldFace: Boolean): Float = centerY + sizePx * 0.15f

    actual fun halfHeight(sizePx: Float, boldFace: Boolean): Float = sizePx * 0.5f
}

internal actual fun parseHexColor(hex: String): Color {
    val body = hex.trim().removePrefix("#")
    val expanded = when (body.length) {
        3 -> body.flatMap { listOf(it, it) }.joinToString("")
        4 -> body.flatMap { listOf(it, it) }.joinToString("")
        6 -> "FF$body"
        8 -> body
        else -> return Color(0xFFB0B7C3)
    }
    val packed = expanded.toLongOrNull(16) ?: return Color(0xFFB0B7C3)
    val a = ((packed shr 24) and 0xff).toInt()
    val r = ((packed shr 16) and 0xff).toInt()
    val g = ((packed shr 8) and 0xff).toInt()
    val b = (packed and 0xff).toInt()
    return Color(r / 255f, g / 255f, b / 255f, a / 255f)
}

internal actual fun packRgb(red: Int, green: Int, blue: Int): Int =
    (0xFF shl 24) or (red shl 16) or (green shl 8) or blue

internal actual class Latest<T> actual constructor(initial: T) {
    private var value: T = initial
    actual fun get(): T = value
    actual fun set(value: T) {
        this.value = value
    }
}

private class MemoryFiles : TextFiles {
    private val files = HashMap<String, String>()

    override fun read(path: String): String? = files[path]

    override fun write(path: String, text: String) {
        files[path] = text
    }

    override fun list(directory: String): List<String> {
        val prefix = directory.trimEnd('/') + "/"
        return files.keys.filter { it.startsWith(prefix) && '/' !in it.removePrefix(prefix) }
            .map { it.removePrefix(prefix) }
    }

    override fun deleteRecursively(path: String) {
        val prefix = path.trimEnd('/')
        files.keys.filter { it == prefix || it.startsWith("$prefix/") }.toList().forEach { files.remove(it) }
    }
}

private class MemoryPrefs : PrefStore {
    private val values = HashMap<String, Boolean>()
    private val present = HashSet<String>()

    override fun contains(key: String): Boolean = key in present

    override fun getBoolean(key: String, default: Boolean): Boolean = values[key] ?: default

    override fun putBoolean(key: String, value: Boolean) {
        present += key
        values[key] = value
    }

    override fun remove(key: String) {
        present -= key
        values.remove(key)
    }
}

private class MemoryProgress : ProgressStore {
    private val saved = HashMap<String, SavedProgress>()

    override fun read(puzzle: Puzzle): SavedProgress? = saved[puzzle.id]

    override fun write(
        puzzle: Puzzle,
        state: PlayState,
        solvedNow: Boolean,
        cageStrikes: Map<String, List<String>>?,
    ) {
        saved[puzzle.id] = SavedProgress(
            puzzleId = puzzle.id,
            contentHash = puzzle.contentHash(),
            completed = solvedNow,
            inProgress = true,
            state = state,
            cageStrikes = cageStrikes.orEmpty(),
        )
    }

    override fun readIndex(nowEpochMillis: Long): Map<String, ProgressNote> = emptyMap()

    override fun ids(): Set<String> = saved.keys.toSet()

    override fun restart(puzzle: Puzzle, fresh: PlayState): PlayState {
        saved.remove(puzzle.id)
        return fresh
    }
}

private object EmptyHttp : HttpGet {
    override fun get(url: String): String = throw HttpStatus(0, url)
}

class WasmHost : SudokuHost {
    override val progress: ProgressStore = MemoryProgress()
    override val library: PuzzleLibrary = PuzzleLibrary(MemoryFiles(), MemoryPrefs(), EmptyHttp)
    override fun unmeteredNetwork(): Boolean = false
    override fun openUrl(url: String) = Unit
}

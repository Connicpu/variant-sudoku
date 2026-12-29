package dev.connie.sudoku.app

import androidx.compose.foundation.focusable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.text.drawText
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.sp
import androidx.compose.ui.geometry.Offset
import dev.connie.sudoku.io.PuzzleJson
import dev.connie.sudoku.model.Puzzle
import dev.connie.sudoku.progress.ProgressNote
import dev.connie.sudoku.progress.SavedProgress
import dev.connie.sudoku.progress.contentHash
import dev.connie.sudoku.progress.frozenForStorage
import dev.connie.sudoku.progress.hasLetterEntry
import dev.connie.sudoku.progress.hasWork
import dev.connie.sudoku.progress.listNote
import dev.connie.sudoku.progress.migratedTo
import dev.connie.sudoku.progress.retargeted
import dev.connie.sudoku.state.PlayState
import kotlin.JsFun
import kotlin.js.ExperimentalWasmJsInterop
import kotlinx.browser.document
import kotlinx.browser.window
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import org.w3c.dom.events.Event

@OptIn(ExperimentalWasmJsInterop::class)
@JsFun("() => Date.now()")
private external fun dateNow(): Double

@OptIn(ExperimentalWasmJsInterop::class)
@JsFun("(url) => { try { const xhr = new XMLHttpRequest(); xhr.open('GET', url, false); xhr.setRequestHeader('Accept', 'application/json'); xhr.send(null); return xhr.status + '\\n' + (xhr.responseText || ''); } catch (e) { return '0\\n'; } }")
private external fun syncGet(url: String): String

@OptIn(ExperimentalWasmJsInterop::class)
@JsFun("(url) => { window.open(url, '_blank', 'noopener,noreferrer'); }")
private external fun openExternal(url: String)

/**
 * Copies [text] to the clipboard. The async Clipboard API is preferred; when it is missing
 * (or rejects), a hidden textarea plus execCommand('copy') is used as a fallback.
 */
@JsFun("(text) => { try { if (navigator.clipboard && navigator.clipboard.writeText) { navigator.clipboard.writeText(text).catch(() => { try { const ta = document.createElement('textarea'); ta.value = text; ta.setAttribute('readonly', ''); ta.style.position = 'fixed'; ta.style.left = '-9999px'; document.body.appendChild(ta); ta.select(); document.execCommand('copy'); document.body.removeChild(ta); } catch (e) {} }); return true; } } catch (e) {} try { const ta = document.createElement('textarea'); ta.value = text; ta.setAttribute('readonly', ''); ta.style.position = 'fixed'; ta.style.left = '-9999px'; document.body.appendChild(ta); ta.select(); const ok = document.execCommand('copy'); document.body.removeChild(ta); return !!ok; } catch (e) { return false; } }")
private external fun copyTextToClipboard(text: String): Boolean

@OptIn(ExperimentalWasmJsInterop::class)
@JsFun("(key) => { try { return localStorage.getItem(key); } catch (e) { return null; } }")
internal external fun storageGet(key: String): String?

@OptIn(ExperimentalWasmJsInterop::class)
@JsFun("(key, value) => { try { localStorage.setItem(key, value); return true; } catch (e) { return false; } }")
internal external fun storageSet(key: String, value: String): Boolean

@OptIn(ExperimentalWasmJsInterop::class)
@JsFun("(key) => { try { localStorage.removeItem(key); } catch (e) {} }")
internal external fun storageRemove(key: String)

@OptIn(ExperimentalWasmJsInterop::class)
@JsFun("(prefix) => { try { const out = []; for (let i = 0; i < localStorage.length; i++) { const key = localStorage.key(i); if (key && key.startsWith(prefix)) out.push(key); } return out.join('\\n'); } catch (e) { return ''; } }")
private external fun storageKeys(prefix: String): String

@OptIn(ExperimentalWasmJsInterop::class)
@JsFun("() => { const hash = location.hash.startsWith('#') ? location.hash.slice(1) : ''; try { return decodeURIComponent(hash); } catch (e) { return hash; } }")
private external fun locationToken(): String

@OptIn(ExperimentalWasmJsInterop::class)
@JsFun("(token, push, depth) => { const hash = token ? '#' + encodeURIComponent(token) : ''; const url = location.pathname + location.search + hash; const state = { vs: depth }; if (push) history.pushState(state, '', url); else history.replaceState(state, '', url); }")
private external fun writeHistory(token: String, push: Boolean, depth: Int)

@OptIn(ExperimentalWasmJsInterop::class)
@JsFun("() => { const state = history.state; return (state && typeof state.vs === 'number') ? state.vs : 0; }")
private external fun historyDepth(): Int

@OptIn(ExperimentalWasmJsInterop::class)
@JsFun("() => { history.back(); }")
private external fun historyBack()

@OptIn(ExperimentalWasmJsInterop::class)
@JsFun("() => document.visibilityState === 'hidden'")
private external fun pageHidden(): Boolean

internal actual val IoDispatcher: CoroutineDispatcher = Dispatchers.Default

internal actual fun isoTimestampNow(): String = ""

internal actual fun epochMillis(): Long = dateNow().toLong()

@OptIn(ExperimentalWasmJsInterop::class)
@JsFun("() => { const d = new Date(); return d.getFullYear() + '-' + String(d.getMonth() + 1).padStart(2, '0') + '-' + String(d.getDate()).padStart(2, '0'); }")
private external fun localDateIso(): String

internal actual fun uptimeMillis(): Long = dateNow().toLong()

internal actual fun currentLocalDate(): ReleaseDay =
    ReleaseDay.parse("", localDateIso()) ?: ReleaseDay(1970, 1, 1)

@Composable
internal actual fun ObserveForeground(key: Any?, onStop: () -> Unit, onStart: () -> Unit) {
    val stop = rememberUpdatedState(onStop)
    val start = rememberUpdatedState(onStart)
    DisposableEffect(key) {
        val listener = { _: Event ->
            if (pageHidden()) stop.value() else start.value()
        }
        document.addEventListener("visibilitychange", listener)
        onDispose { document.removeEventListener("visibilitychange", listener) }
    }
}

internal actual fun tracksBrowserLocation(): Boolean = true

internal actual fun readLocationToken(): String? = locationToken()

internal actual fun writeLocationToken(token: String, push: Boolean) {
    val depth = if (push) historyDepth() + 1 else historyDepth()
    writeHistory(token, push, depth)
}

internal actual fun browserHistoryBack(): Boolean {
    if (historyDepth() <= 0) return false
    historyBack()
    return true
}

@Composable
internal actual fun ObserveBrowserBack(onToken: (String) -> Unit) {
    val current = rememberUpdatedState(onToken)
    DisposableEffect(Unit) {
        val listener = { _: Event -> current.value(locationToken()) }
        window.addEventListener("popstate", listener)
        window.addEventListener("hashchange", listener)
        onDispose {
            window.removeEventListener("popstate", listener)
            window.removeEventListener("hashchange", listener)
        }
    }
}

private object WasmText {
    var measurer: androidx.compose.ui.text.TextMeasurer? = null
    var density: Density = Density(1f, 1f)
    private val cache = HashMap<GlyphKey, Measured>()

    fun install(measurer: androidx.compose.ui.text.TextMeasurer, density: Density) {
        if (this.density != density) cache.clear()
        this.measurer = measurer
        this.density = density
    }

    fun layout(text: String, sizePx: Float, fakeBold: Boolean, boldFace: Boolean): Measured? {
        val measurer = this.measurer ?: return null
        val key = GlyphKey(text, sizePx.toRawBits(), fakeBold, boldFace, density.density, density.fontScale)
        cache[key]?.let { return it }
        val pxPerSp = (density.density * density.fontScale).coerceAtLeast(0.01f)
        val style = TextStyle(
            fontSize = (sizePx / pxPerSp).sp,
            fontWeight = when {
                boldFace -> FontWeight.Bold
                fakeBold -> FontWeight.SemiBold
                else -> FontWeight.Normal
            },
            fontFamily = FontFamily.SansSerif,
        )
        val result = measurer.measure(
            text = text,
            style = style,
            overflow = TextOverflow.Visible,
            softWrap = false,
            maxLines = 1,
            constraints = Constraints(maxWidth = Constraints.Infinity, maxHeight = Constraints.Infinity),
            density = density,
        )
        val measured = Measured(result, result.size.width.toFloat(), result.firstBaseline, result.size.height.toFloat())
        cache[key] = measured
        return measured
    }
}

private data class GlyphKey(
    val text: String,
    val sizeBits: Int,
    val fakeBold: Boolean,
    val boldFace: Boolean,
    val density: Float,
    val fontScale: Float,
)

private class Measured(
    val layout: androidx.compose.ui.text.TextLayoutResult,
    val width: Float,
    val baseline: Float,
    val height: Float,
)

@Composable
internal actual fun PrepareGlyphs() {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    WasmText.install(measurer, density)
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
    ) {
        if (start >= end || start < 0 || end > text.length) return
        val measured = WasmText.layout(text.substring(start, end), sizePx, fakeBold, boldFace) ?: return
        val left = if (align == GlyphAlign.Center) x - measured.width / 2f else x
        scope.drawText(
            textLayoutResult = measured.layout,
            color = argbColor(argb),
            topLeft = Offset(left, baseline - measured.baseline),
        )
    }

    actual fun measure(
        text: String,
        sizePx: Float,
        fakeBold: Boolean,
        boldFace: Boolean,
        start: Int,
        end: Int,
    ): Float {
        if (start >= end || start < 0 || end > text.length) return 0f
        return WasmText.layout(text.substring(start, end), sizePx, fakeBold, boldFace)?.width
            ?: (end - start) * sizePx * 0.5f
    }

    actual fun baseline(centerY: Float, sizePx: Float, boldFace: Boolean): Float {
        val measured = WasmText.layout("8", sizePx, false, boldFace) ?: return centerY + sizePx * 0.15f
        val ascent = measured.baseline
        val descent = measured.height - measured.baseline
        return centerY - (descent - ascent) / 2f
    }

    actual fun halfHeight(sizePx: Float, boldFace: Boolean): Float {
        val measured = WasmText.layout("8", sizePx, false, boldFace) ?: return sizePx * 0.5f
        return measured.height / 2f
    }
}

private fun argbColor(argb: Int): Color {
    val packed = argb.toLong() and 0xFFFFFFFFL
    val alpha = ((packed ushr 24) and 0xff) / 255f
    val red = ((packed ushr 16) and 0xff) / 255f
    val green = ((packed ushr 8) and 0xff) / 255f
    val blue = (packed and 0xff) / 255f
    return Color(red, green, blue, alpha)
}

@Composable
internal actual fun Modifier.playKeys(
    enabled: Boolean,
    letters: Boolean,
    onSymbol: (symbol: Int, asMode: InputMode?) -> Unit,
    onMode: (InputMode) -> Unit,
    onCycleMode: () -> Unit,
    onClear: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onArrow: (dRow: Int, dCol: Int) -> Unit,
): Modifier {
    val focus = remember { FocusRequester() }
    val held = remember { mutableSetOf<Key>() }
    val symbol = rememberUpdatedState(onSymbol)
    val setMode = rememberUpdatedState(onMode)
    val cycleMode = rememberUpdatedState(onCycleMode)
    val clear = rememberUpdatedState(onClear)
    val undo = rememberUpdatedState(onUndo)
    val redo = rememberUpdatedState(onRedo)
    val arrow = rememberUpdatedState(onArrow)
    val lettersNow = rememberUpdatedState(letters)
    val enabledNow = rememberUpdatedState(enabled)
    LaunchedEffect(Unit) {
        try {
            focus.requestFocus()
        } catch (_: Exception) {
            // The focus node is attached on the next frame. Keys still work after a click.
        }
    }
    return this
        .focusRequester(focus)
        .focusable()
        .onFocusChanged { if (!it.hasFocus) held.clear() }
        .onPreviewKeyEvent { event ->
            if (!enabledNow.value) return@onPreviewKeyEvent false
            if (event.type == KeyEventType.KeyUp) {
                held.remove(event.key)
                return@onPreviewKeyEvent false
            }
            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
            if (!held.add(event.key)) return@onPreviewKeyEvent true
            val action = playKeyAction(
                key = playKey(event.key),
                shift = event.isShiftPressed,
                command = event.isCtrlPressed || event.isMetaPressed,
                letters = lettersNow.value,
            ) ?: return@onPreviewKeyEvent false
            when (action) {
                PlayKeyAction.Clear -> clear.value()
                PlayKeyAction.Undo -> undo.value()
                PlayKeyAction.Redo -> redo.value()
                is PlayKeyAction.Move -> arrow.value(action.dRow, action.dCol)
                is PlayKeyAction.SetMode -> setMode.value(action.mode)
                PlayKeyAction.CycleMode -> cycleMode.value()
                is PlayKeyAction.Enter -> symbol.value(action.symbol, action.asMode)
            }
            true
        }
}

private fun playKey(key: Key): PlayKey = when (key) {
    Key.Z -> PlayKey.Z
    Key.X -> PlayKey.X
    Key.C -> PlayKey.C
    Key.V -> PlayKey.V
    Key.Y -> PlayKey.Y
    Key.Spacebar -> PlayKey.Space
    Key.Backspace -> PlayKey.Backspace
    Key.Delete -> PlayKey.Delete
    Key.DirectionUp -> PlayKey.Up
    Key.DirectionDown -> PlayKey.Down
    Key.DirectionLeft -> PlayKey.Left
    Key.DirectionRight -> PlayKey.Right
    Key.One, Key.NumPad1 -> PlayKey.Digit1
    Key.Two, Key.NumPad2 -> PlayKey.Digit2
    Key.Three, Key.NumPad3 -> PlayKey.Digit3
    Key.Four, Key.NumPad4 -> PlayKey.Digit4
    Key.Five, Key.NumPad5 -> PlayKey.Digit5
    Key.Six, Key.NumPad6 -> PlayKey.Digit6
    Key.Seven, Key.NumPad7 -> PlayKey.Digit7
    Key.Eight, Key.NumPad8 -> PlayKey.Digit8
    Key.Nine, Key.NumPad9 -> PlayKey.Digit9
    Key.A -> PlayKey.LetterA
    Key.B -> PlayKey.LetterB
    Key.D -> PlayKey.LetterD
    Key.E -> PlayKey.LetterE
    Key.F -> PlayKey.LetterF
    Key.G -> PlayKey.LetterG
    Key.H -> PlayKey.LetterH
    Key.I -> PlayKey.LetterI
    else -> PlayKey.Other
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

private const val FILE_PREFIX = "sudoku.file/"
private const val PREF_PREFIX = "sudoku.pref/"
private const val PROGRESS_PREFIX = "sudoku.progress/"
private const val MTIME_PREFIX = "sudoku.pmtime/"

private fun keysWith(prefix: String): List<String> {
    val listed = storageKeys(prefix)
    if (listed.isEmpty()) return emptyList()
    return listed.split('\n')
}

private class BrowserFiles : TextFiles {
    private val memory = HashMap<String, String>()
    private val missing = HashSet<String>()

    override fun read(path: String): String? {
        if (path in memory) return memory[path]
        if (path in missing) return null
        val stored = storageGet(FILE_PREFIX + path)
        if (stored == null) missing += path else memory[path] = stored
        return stored
    }

    override fun write(path: String, text: String) {
        memory[path] = text
        missing -= path
        storageSet(FILE_PREFIX + path, text)
    }

    override fun list(directory: String): List<String> {
        val prefix = directory.trimEnd('/') + "/"
        val names = LinkedHashSet<String>()
        fun take(path: String) {
            if (!path.startsWith(prefix)) return
            val name = path.removePrefix(prefix)
            if (name.isNotEmpty() && '/' !in name) names += name
        }
        memory.keys.forEach(::take)
        keysWith(FILE_PREFIX + prefix).forEach { take(it.removePrefix(FILE_PREFIX)) }
        return names.toList()
    }

    override fun deleteRecursively(path: String) {
        val root = path.trimEnd('/')
        val drop = memory.keys.filter { it == root || it.startsWith("$root/") }
        drop.forEach {
            memory.remove(it)
            missing += it
            storageRemove(FILE_PREFIX + it)
        }
        keysWith(FILE_PREFIX + root).forEach { key ->
            val relative = key.removePrefix(FILE_PREFIX)
            if (relative == root || relative.startsWith("$root/")) {
                memory.remove(relative)
                missing += relative
                storageRemove(key)
            }
        }
    }
}

private class BrowserPrefs : PrefStore {
    override fun contains(key: String): Boolean = storageGet(PREF_PREFIX + key) != null

    override fun getBoolean(key: String, default: Boolean): Boolean = when (storageGet(PREF_PREFIX + key)) {
        "true" -> true
        "false" -> false
        else -> default
    }

    override fun putBoolean(key: String, value: Boolean) {
        storageSet(PREF_PREFIX + key, if (value) "true" else "false")
    }

    override fun getString(key: String): String? = storageGet(PREF_PREFIX + key)

    override fun putString(key: String, value: String) {
        storageSet(PREF_PREFIX + key, value)
    }

    override fun remove(key: String) {
        storageRemove(PREF_PREFIX + key)
    }
}

private class BrowserProgress : ProgressStore {
    private fun fileName(puzzle: Puzzle, hash: String = puzzle.contentHash()): String {
        val safeId = puzzle.id.replace(Regex("[^A-Za-z0-9._-]"), "_")
        return "${safeId}__$hash.json"
    }

    override fun read(puzzle: Puzzle): SavedProgress? {
        val text = storageGet(PROGRESS_PREFIX + fileName(puzzle)) ?: return null
        val saved = runCatching {
            PuzzleJson.json.decodeFromString(SavedProgress.serializer(), text)
        }.getOrNull() ?: return null
        if (saved.puzzleId != puzzle.id || saved.contentHash != puzzle.contentHash()) return null
        if (saved.state.puzzleId != puzzle.id) return null
        return saved
    }

    override fun write(
        puzzle: Puzzle,
        state: PlayState,
        solvedNow: Boolean,
        cageStrikes: Map<String, List<String>>?,
        solvedDate: String?,
    ) {
        val name = fileName(puzzle)
        val previous = read(puzzle)
        val completed = solvedNow || previous?.completed == true
        val recordedSolvedDate = when {
            previous?.completed == true -> previous.solvedDate
            solvedNow -> solvedDate
            else -> null
        }
        val inProgress = !completed && state.hasWork(puzzle)
        val labeled = state.hasLetterEntry()
        val strikes = (cageStrikes ?: previous?.cageStrikes ?: emptyMap())
            .mapValues { (_, combos) -> combos.distinct() }
            .filterValues { it.isNotEmpty() }
        if (!completed && !inProgress && !labeled && strikes.isEmpty()) {
            storageRemove(PROGRESS_PREFIX + name)
            storageRemove(MTIME_PREFIX + name)
            return
        }
        val saved = SavedProgress(
            puzzleId = puzzle.id,
            contentHash = puzzle.contentHash(),
            completed = completed,
            inProgress = inProgress,
            // Undo history is useless once a puzzle is completed, and each step is a
            // full board snapshot, so drop it to keep saved sessions small.
            state = if (completed) {
                state.copy(puzzleId = puzzle.id, undo = emptyList(), redo = emptyList())
            } else {
                state.copy(puzzleId = puzzle.id)
            },
            cageStrikes = strikes,
            solvedDate = recordedSolvedDate,
        )
        val text = PuzzleJson.json.encodeToString(SavedProgress.serializer(), saved) + "\n"
        storageSet(PROGRESS_PREFIX + name, text)
        storageSet(MTIME_PREFIX + name, epochMillis().toString())
    }

    override fun readIndex(nowEpochMillis: Long): Map<String, ProgressNote> {
        val best = HashMap<String, Pair<Long, ProgressNote>>()
        for (key in keysWith(PROGRESS_PREFIX)) {
            val text = storageGet(key) ?: continue
            val saved = runCatching {
                PuzzleJson.json.decodeFromString(SavedProgress.serializer(), text)
            }.getOrNull() ?: continue
            val note = saved.listNote(nowEpochMillis) ?: continue
            val name = key.removePrefix(PROGRESS_PREFIX)
            val modified = storageGet(MTIME_PREFIX + name)?.toLongOrNull() ?: 0L
            val previous = best[saved.puzzleId]
            if (previous == null || modified >= previous.first) best[saved.puzzleId] = modified to note
        }
        return best.mapValues { it.value.second }
    }

    override fun ids(): Set<String> = keysWith(PROGRESS_PREFIX).mapNotNull { key ->
        val text = storageGet(key) ?: return@mapNotNull null
        runCatching { PuzzleJson.json.decodeFromString(SavedProgress.serializer(), text).puzzleId }.getOrNull()
    }.toSet()

    override fun retarget(puzzle: Puzzle, fromHash: String): ProgressNote? {
        val currentName = fileName(puzzle)
        if (storageGet(PROGRESS_PREFIX + currentName) != null) return null
        val oldName = fileName(puzzle, fromHash)
        val text = storageGet(PROGRESS_PREFIX + oldName) ?: return null
        val saved = runCatching {
            PuzzleJson.json.decodeFromString(SavedProgress.serializer(), text)
        }.getOrNull() ?: return null
        val moved = saved.retargeted(puzzle, fromHash) ?: return null
        val encoded = PuzzleJson.json.encodeToString(SavedProgress.serializer(), moved) + "\n"
        storageSet(PROGRESS_PREFIX + currentName, encoded)
        storageSet(MTIME_PREFIX + currentName, epochMillis().toString())
        storageRemove(PROGRESS_PREFIX + oldName)
        storageRemove(MTIME_PREFIX + oldName)
        return moved.listNote(epochMillis())
    }

    override fun migrate(puzzle: Puzzle, fromHash: String?): SavedProgress? {
        read(puzzle)?.let { return it }
        val currentName = fileName(puzzle)
        val safeId = puzzle.id.replace(Regex("[^A-Za-z0-9._-]"), "_")
        val namePrefix = "${safeId}__"
        val candidateNames = if (fromHash != null) {
            listOf(fileName(puzzle, fromHash))
        } else {
            keysWith(PROGRESS_PREFIX)
                .map { it.removePrefix(PROGRESS_PREFIX) }
                .filter { it.startsWith(namePrefix) && it.endsWith(".json") && it != currentName }
                .sortedByDescending { storageGet(MTIME_PREFIX + it)?.toLongOrNull() ?: 0L }
        }
        for (oldName in candidateNames) {
            val text = storageGet(PROGRESS_PREFIX + oldName) ?: continue
            val saved = runCatching {
                PuzzleJson.json.decodeFromString(SavedProgress.serializer(), text)
            }.getOrNull() ?: continue
            if (fromHash != null && saved.contentHash != fromHash) continue
            val moved = saved.migratedTo(puzzle) ?: continue
            val encoded = PuzzleJson.json.encodeToString(SavedProgress.serializer(), moved) + "\n"
            storageSet(PROGRESS_PREFIX + currentName, encoded)
            storageSet(MTIME_PREFIX + currentName, epochMillis().toString())
            if (oldName != currentName) {
                storageRemove(PROGRESS_PREFIX + oldName)
                storageRemove(MTIME_PREFIX + oldName)
            }
            return moved
        }
        return null
    }

    override fun discardStaleSessions(puzzle: Puzzle) {
        val keep = fileName(puzzle)
        if (storageGet(PROGRESS_PREFIX + keep) == null) return
        val safeId = puzzle.id.replace(Regex("[^A-Za-z0-9._-]"), "_")
        val namePrefix = "${safeId}__"
        for (key in keysWith(PROGRESS_PREFIX)) {
            val name = key.removePrefix(PROGRESS_PREFIX)
            if (name.startsWith(namePrefix) && name != keep) {
                storageRemove(key)
                storageRemove(MTIME_PREFIX + name)
            }
        }
    }

    override fun snapshotFiles(): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        for (key in keysWith(PROGRESS_PREFIX).sorted()) {
            val text = storageGet(key) ?: continue
            out[key.removePrefix(PROGRESS_PREFIX)] = text
        }
        return out
    }

    override fun writeRawFile(fileName: String, contents: String) {
        require(ProgressBackup.isValidFilename(fileName)) { "Invalid progress filename: $fileName" }
        storageSet(PROGRESS_PREFIX + fileName, contents)
        storageSet(MTIME_PREFIX + fileName, epochMillis().toString())
    }

    override fun restart(puzzle: Puzzle, fresh: PlayState): PlayState {
        write(
            puzzle,
            fresh.frozenForStorage(fresh.timerAnchorEpochMillis ?: 0L),
            solvedNow = false,
            cageStrikes = emptyMap(),
        )
        return fresh
    }
}

private object BrowserHttp : HttpGet {
    override fun get(url: String): String {
        val raw = syncGet(url)
        val split = raw.indexOf('\n')
        val code = if (split < 0) 0 else raw.substring(0, split).toIntOrNull() ?: 0
        val body = if (split < 0) "" else raw.substring(split + 1)
        if (code !in 200..299) throw HttpStatus(code, url)
        return body
    }
}

class WasmHost : SudokuHost {
    override val progress: ProgressStore = BrowserProgress()
    override val solveLogs: SolveLogSink = browserSolveLogs()
    override val library: PuzzleLibrary = PuzzleLibrary(
        files = BrowserFiles(),
        prefs = BrowserPrefs(),
        http = BrowserHttp,
        catalogBaseUrl = "",
    )

    override fun unmeteredNetwork(): Boolean = false

    override fun openUrl(url: String) {
        openExternal(url)
    }

    override fun shareText(text: String, title: String): Boolean = copyTextToClipboard(text)
}

@Composable
internal actual fun rememberProgressBackupActions(
    suggestedFileName: String,
    buildExport: () -> ProgressExport,
    onExported: (fileCount: Int) -> Unit,
    onImported: (jsonText: String) -> Unit,
    onError: (String) -> Unit,
): ProgressBackupActions? = null

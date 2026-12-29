package dev.connie.sudoku.app

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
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
    fun getString(key: String): String? = null
    fun putString(key: String, value: String) {}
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
        solvedDate: String? = null,
    )

    fun readIndex(nowEpochMillis: Long): Map<String, ProgressNote>
    fun ids(): Set<String>
    fun restart(puzzle: Puzzle, fresh: PlayState): PlayState

    /**
     * Moves a session stored under [fromHash] onto [puzzle]'s current content hash.
     * A session already stored for the current hash is left in place. The board,
     * the completion flag, and the cage strikes stay as they were.
     */
    fun retarget(puzzle: Puzzle, fromHash: String): ProgressNote?

    /**
     * Migrates a compatible saved session for [puzzle] onto its current content hash
     * (recomputing fog visibility). Returns the migrated or existing session, or null
     * when no compatible session exists.
     */
    fun migrate(puzzle: Puzzle, fromHash: String? = null): SavedProgress? = null

    /** Deletes session files for [puzzle] other than the one for its current content hash. */
    fun discardStaleSessions(puzzle: Puzzle)

    /** Raw filename -> contents snapshot of every stored session file. */
    fun snapshotFiles(): Map<String, String> = emptyMap()

    /** Writes a single raw session file after validating [fileName]. */
    fun writeRawFile(fileName: String, contents: String) {}
}

interface SudokuHost {
    val library: PuzzleLibrary
    val progress: ProgressStore
    val solveLogs: SolveLogSink get() = SilentSolveLogs
    val appVersion: String get() = ""
    fun unmeteredNetwork(): Boolean
    fun openUrl(url: String)

    /**
     * Shares plain text through the platform share sheet (Android) or copies it to the
     * clipboard (browser). Returns false when sharing is unavailable.
     */
    fun shareText(text: String, title: String = "Daily Variant Sudoku"): Boolean = false
    suspend fun registerOwnerDevice(url: String = OWNER_REGISTER_URL): String? = null
}

internal expect val IoDispatcher: CoroutineDispatcher

internal expect fun epochMillis(): Long

internal expect fun isoTimestampNow(): String

internal expect fun uptimeMillis(): Long

/** Current civil date in the device's local timezone. */
internal expect fun currentLocalDate(): ReleaseDay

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

/**
 * Hash for the settings screen. A catalog id cannot contain `~`, so this token
 * never collides with `/play/#<puzzle-id>`.
 */
internal const val LocationSettings = "~settings"

/** Hash for the Daily Offline Downloads page, which sits above Settings. */
internal const val LocationOfflineDownloads = "~settings/offline"

/** True on the browser target, where the address bar is the shareable link. */
internal expect fun tracksBrowserLocation(): Boolean

/** Hash without `#`, or null when this platform has no address bar. */
internal expect fun readLocationToken(): String?

/** [push] adds a history entry. A replace updates the current entry. No-op on Android. */
internal expect fun writeLocationToken(token: String, push: Boolean)

/** Browser Back when this page pushed the current entry. False on Android, and when Back would leave the site. */
internal expect fun browserHistoryBack(): Boolean

@Composable
internal expect fun ObserveBrowserBack(onToken: (String) -> Unit)

/** Installs canvas text on wasm. No-op on Android, which draws with `android.graphics.Paint`. */
@Composable
internal expect fun PrepareGlyphs()

/**
 * Digit, letter, undo, and arrow keys. The Android actual is the modifier unchanged,
 * so a hardware keyboard on a phone does not gain a new path.
 */
@Composable
internal expect fun Modifier.playKeys(
    enabled: Boolean,
    letters: Boolean,
    onSymbol: (symbol: Int, asMode: InputMode?) -> Unit,
    onMode: (InputMode) -> Unit,
    onCycleMode: () -> Unit,
    onClear: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onArrow: (dRow: Int, dCol: Int) -> Unit,
): Modifier

internal data class ProgressBackupActions(
    val launchExport: () -> Unit,
    val launchImport: () -> Unit,
)

@Composable
internal expect fun rememberProgressBackupActions(
    suggestedFileName: String,
    buildExport: () -> ProgressExport,
    onExported: (fileCount: Int) -> Unit,
    onImported: (jsonText: String) -> Unit,
    onError: (String) -> Unit,
): ProgressBackupActions?

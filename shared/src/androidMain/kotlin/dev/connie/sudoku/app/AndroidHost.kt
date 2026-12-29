package dev.connie.sudoku.app

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Paint
import android.graphics.Typeface
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.nativeCanvas
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.connie.sudoku.catalog.DEFAULT_CATALOG_BASE_URL
import dev.connie.sudoku.model.Puzzle
import dev.connie.sudoku.progress.ProgressFiles
import dev.connie.sudoku.progress.ProgressNote
import dev.connie.sudoku.progress.SavedProgress
import dev.connie.sudoku.state.PlayState
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal actual val IoDispatcher: CoroutineDispatcher = Dispatchers.IO

internal actual fun epochMillis(): Long = System.currentTimeMillis()

internal actual fun isoTimestampNow(): String = java.time.Instant.now().toString()

internal actual fun uptimeMillis(): Long = SystemClock.uptimeMillis()

internal actual fun currentLocalDate(): ReleaseDay {
    val today = java.time.LocalDate.now()
    return ReleaseDay(today.year, today.monthValue, today.dayOfMonth)
}

@Composable
internal actual fun ObserveForeground(key: Any?, onStop: () -> Unit, onStart: () -> Unit) {
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, key) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> onStop()
                Lifecycle.Event.ON_START -> onStart()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
}

internal actual class Glyphs actual constructor() {
    private fun paint(
        sizePx: Float,
        argb: Int,
        align: GlyphAlign,
        fakeBold: Boolean,
        boldFace: Boolean,
    ): Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = argb
        textAlign = if (align == GlyphAlign.Center) Paint.Align.CENTER else Paint.Align.LEFT
        textSize = sizePx
        isFakeBoldText = fakeBold
        if (boldFace) typeface = Typeface.DEFAULT_BOLD
    }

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
        val glyph = paint(sizePx, argb, align, fakeBold, boldFace)
        scope.drawContext.canvas.nativeCanvas.drawText(text, start, end, x, baseline, glyph)
    }

    actual fun measure(
        text: String,
        sizePx: Float,
        fakeBold: Boolean,
        boldFace: Boolean,
        start: Int,
        end: Int,
    ): Float = paint(sizePx, 0, GlyphAlign.Left, fakeBold, boldFace).measureText(text, start, end)

    actual fun baseline(centerY: Float, sizePx: Float, boldFace: Boolean): Float {
        val metrics = paint(sizePx, 0, GlyphAlign.Center, false, boldFace).fontMetrics
        return centerY - (metrics.ascent + metrics.descent) / 2f
    }

    actual fun halfHeight(sizePx: Float, boldFace: Boolean): Float {
        val metrics = paint(sizePx, 0, GlyphAlign.Center, false, boldFace).fontMetrics
        return (metrics.descent - metrics.ascent) / 2f
    }
}

internal actual fun parseHexColor(hex: String): Color = try {
    Color(android.graphics.Color.parseColor(if (hex.startsWith("#")) hex else "#$hex"))
} catch (_: IllegalArgumentException) {
    Color(0xFFB0B7C3)
}

internal actual fun packRgb(red: Int, green: Int, blue: Int): Int =
    android.graphics.Color.rgb(red, green, blue)

class AndroidHost(
    private val context: Context,
    catalogBaseUrl: String = DEFAULT_CATALOG_BASE_URL,
    solveLogToken: String = "",
    solveLogUrl: String = "",
    override val appVersion: String = "",
) : SudokuHost {
    private val catalogRoot = File(context.filesDir, "catalog")
    override val progress: ProgressStore = FileProgressStore(File(context.filesDir, "progress"))
    override val library: PuzzleLibrary = PuzzleLibrary(
        files = CatalogFilesOnDisk(catalogRoot),
        prefs = SharedPrefStore(context.getSharedPreferences(PuzzleLibrary.PREFS, Context.MODE_PRIVATE)),
        http = AndroidHttp,
        catalogBaseUrl = catalogBaseUrl,
    )
    override val solveLogs: SolveLogSink = AndroidSolveLogs(
        root = context.filesDir,
        token = solveLogToken,
        url = solveLogUrl,
        appVersion = appVersion,
        ownerKeyProvider = { library.ownerTraceKey() },
        posterWithOwner = HttpSolveLogPoster,
    )

    override fun unmeteredNetwork(): Boolean = try {
        val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val network = manager.activeNetwork ?: return false
        val capabilities = manager.getNetworkCapabilities(network) ?: return false
        capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
    } catch (_: Exception) {
        false
    }

    override fun openUrl(url: String) {
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: ActivityNotFoundException) {
            // No browser or YouTube app can take this link.
        }
    }

    override fun shareText(text: String, title: String): Boolean = try {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
            putExtra(Intent.EXTRA_TITLE, title)
        }
        val chooser = Intent.createChooser(send, title)
        if (context !is android.app.Activity) chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(chooser)
        true
    } catch (_: Exception) {
        false
    }

    override suspend fun registerOwnerDevice(url: String): String? = withContext(Dispatchers.IO) {
        val connection = try {
            (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 6_000
                readTimeout = 8_000
                doOutput = true
                setFixedLengthStreamingMode(0)
                setRequestProperty("Accept", "application/json")
            }
        } catch (_: Exception) {
            return@withContext null
        }
        try {
            connection.outputStream.close()
            if (connection.responseCode != 200) return@withContext null
            val body = connection.inputStream.bufferedReader().use { it.readText() }
            parseOwnerRegistrationResponse(body)
        } catch (_: Exception) {
            null
        } finally {
            connection.disconnect()
        }
    }
}

class FileProgressStore(private val directory: File) : ProgressStore {
    override fun read(puzzle: Puzzle): SavedProgress? = ProgressFiles.read(directory, puzzle)

    override fun write(
        puzzle: Puzzle,
        state: PlayState,
        solvedNow: Boolean,
        cageStrikes: Map<String, List<String>>?,
        solvedDate: String?,
    ) {
        ProgressFiles.write(directory, puzzle, state, solvedNow, cageStrikes, solvedDate)
    }

    override fun readIndex(nowEpochMillis: Long): Map<String, ProgressNote> =
        ProgressFiles.readIndex(directory, nowEpochMillis)

    override fun ids(): Set<String> = ProgressFiles.ids(directory)

    override fun restart(puzzle: Puzzle, fresh: PlayState): PlayState =
        ProgressFiles.restart(directory, puzzle, fresh)

    override fun retarget(puzzle: Puzzle, fromHash: String): ProgressNote? =
        ProgressFiles.retarget(directory, puzzle, fromHash, epochMillis())

    override fun migrate(puzzle: Puzzle, fromHash: String?): SavedProgress? =
        ProgressFiles.migrate(directory, puzzle, fromHash)

    override fun discardStaleSessions(puzzle: Puzzle) {
        ProgressFiles.discardStaleSessions(directory, puzzle)
    }

    override fun snapshotFiles(): Map<String, String> = ProgressFiles.snapshotFiles(directory)

    override fun writeRawFile(fileName: String, contents: String) {
        ProgressFiles.writeRawFile(directory, fileName, contents)
    }
}

private class CatalogFilesOnDisk(private val root: File) : TextFiles {
    private fun file(path: String) = File(root, path)

    override fun read(path: String): String? {
        val file = file(path)
        if (!file.isFile) return null
        return file.readText()
    }

    override fun write(path: String, text: String) {
        val file = file(path)
        file.parentFile?.mkdirs()
        file.writeText(text)
    }

    override fun list(directory: String): List<String> {
        val dir = file(directory)
        if (!dir.isDirectory) return emptyList()
        return dir.listFiles().orEmpty().filter { it.isFile }.map { it.name }
    }

    override fun deleteRecursively(path: String) {
        file(path).deleteRecursively()
    }
}

private class SharedPrefStore(private val prefs: SharedPreferences) : PrefStore {
    override fun contains(key: String): Boolean = prefs.contains(key)

    override fun getBoolean(key: String, default: Boolean): Boolean = prefs.getBoolean(key, default)

    override fun putBoolean(key: String, value: Boolean) {
        prefs.edit().putBoolean(key, value).apply()
    }

    override fun getString(key: String): String? = prefs.getString(key, null)

    override fun putString(key: String, value: String) {
        prefs.edit().putString(key, value).apply()
    }

    override fun remove(key: String) {
        prefs.edit().remove(key).apply()
    }
}

private object AndroidHttp : HttpGet {
    override fun get(url: String): String {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 15_000
            readTimeout = 20_000
            instanceFollowRedirects = true
            setRequestProperty("Accept", "application/json")
        }
        try {
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) throw HttpStatus(code, url)
            return body
        } finally {
            connection.disconnect()
        }
    }
}

internal actual fun tracksBrowserLocation(): Boolean = false

internal actual fun readLocationToken(): String? = null

internal actual fun writeLocationToken(token: String, push: Boolean) = Unit

internal actual fun browserHistoryBack(): Boolean = false

@Composable
internal actual fun ObserveBrowserBack(onToken: (String) -> Unit) = Unit

@Composable
internal actual fun PrepareGlyphs() = Unit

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
): Modifier = this

internal actual class Latest<T> actual constructor(initial: T) {
    private val ref = java.util.concurrent.atomic.AtomicReference(initial)
    actual fun get(): T = ref.get()
    actual fun set(value: T) {
        ref.set(value)
    }
}

@Composable
internal actual fun rememberProgressBackupActions(
    suggestedFileName: String,
    buildExport: () -> ProgressExport,
    onExported: (fileCount: Int) -> Unit,
    onImported: (jsonText: String) -> Unit,
    onError: (String) -> Unit,
): ProgressBackupActions? {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val currentBuildExport = rememberUpdatedState(buildExport)
    val currentOnExported = rememberUpdatedState(onExported)
    val currentOnImported = rememberUpdatedState(onImported)
    val currentOnError = rememberUpdatedState(onError)

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val result = withContext(IoDispatcher) {
                runCatching {
                    val exported = currentBuildExport.value()
                    val stream = context.contentResolver.openOutputStream(uri)
                        ?: throw java.io.IOException("Could not open file for writing.")
                    stream.bufferedWriter(Charsets.UTF_8).use { it.write(exported.json) }
                    exported.fileCount
                }
            }
            result.fold(
                onSuccess = { count -> currentOnExported.value(count) },
                onFailure = { currentOnError.value("Could not export progress.") },
            )
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val result = withContext(IoDispatcher) {
                runCatching {
                    val stream = context.contentResolver.openInputStream(uri)
                        ?: throw java.io.IOException("Could not open selected file.")
                    stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                }
            }
            result.fold(
                onSuccess = { text -> currentOnImported.value(text) },
                onFailure = { currentOnError.value("Could not read selected file.") },
            )
        }
    }

    return remember(suggestedFileName, exportLauncher, importLauncher) {
        ProgressBackupActions(
            launchExport = { exportLauncher.launch(suggestedFileName) },
            launchImport = { importLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) },
        )
    }
}

package dev.connie.sudoku.app

import dev.connie.sudoku.catalog.OriginFilter
import dev.connie.sudoku.catalog.PuzzleOrigin
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventTimeoutCancellationException
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavType
import androidx.savedstate.read
import androidx.navigation.createGraph
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController
import dev.connie.sudoku.catalog.CatalogIndex
import dev.connie.sudoku.catalog.isCatalogId
import dev.connie.sudoku.draw.ArrowPill
import dev.connie.sudoku.draw.CORNER_MARK_RATIO
import dev.connie.sudoku.draw.Plane
import dev.connie.sudoku.draw.CellShade
import dev.connie.sudoku.draw.FilledMark
import dev.connie.sudoku.draw.LittleKillerLayout
import dev.connie.sudoku.draw.sideMargins
import dev.connie.sudoku.draw.MarkShape
import dev.connie.sudoku.draw.ParityMarks
import dev.connie.sudoku.draw.inequalityDirection
import dev.connie.sudoku.draw.boardFrame
import dev.connie.sudoku.draw.cellsCrossed
import dev.connie.sudoku.draw.centerBand
import dev.connie.sudoku.draw.placeCornerMarks
import dev.connie.sudoku.draw.Readable
import dev.connie.sudoku.draw.Srgb
import dev.connie.sudoku.draw.arrowHeadVisible
import dev.connie.sudoku.draw.layoutCenterMarks
import dev.connie.sudoku.engine.LoadedPuzzle
import dev.connie.sudoku.engine.conflictingPencilDigits
import dev.connie.sudoku.grid.FogCover
import dev.connie.sudoku.engine.load
import dev.connie.sudoku.model.ArrowFeature
import dev.connie.sudoku.model.CageFeature
import dev.connie.sudoku.model.CellMarkFeature
import dev.connie.sudoku.model.CellShadeFeature
import dev.connie.sudoku.model.CellRef
import dev.connie.sudoku.model.CornerFeature
import dev.connie.sudoku.model.EMPTY
import dev.connie.sudoku.model.EdgeFeature
import dev.connie.sudoku.model.HighlightFeature
import dev.connie.sudoku.model.LabelFeature
import dev.connie.sudoku.model.LineFeature
import dev.connie.sudoku.model.BetweenSpec
import dev.connie.sudoku.model.OutsideFeature
import dev.connie.sudoku.model.ParitySpec
import dev.connie.sudoku.model.ThermometerSpec
import dev.connie.sudoku.model.Puzzle
import dev.connie.sudoku.model.RawFeature
import dev.connie.sudoku.model.ShapeFeature
import dev.connie.sudoku.progress.ProgressNote
import dev.connie.sudoku.progress.listNote
import dev.connie.sudoku.progress.progressNote
import dev.connie.sudoku.progress.shownProgress
import dev.connie.sudoku.progress.withProgress
import dev.connie.sudoku.progress.formatElapsed
import dev.connie.sudoku.progress.ProgressGlance
import dev.connie.sudoku.progress.ProgressStatus
import dev.connie.sudoku.progress.contentHash
import dev.connie.sudoku.replay.BuildReplay
import dev.connie.sudoku.progress.isSolved
import dev.connie.sudoku.progress.openedPlay
import dev.connie.sudoku.progress.resumeClock
import dev.connie.sudoku.progress.storedSession
import dev.connie.sudoku.samples.SamplePuzzles
import dev.connie.sudoku.state.PlayState
import dev.connie.sudoku.state.centerMarksForDoubleTap
import dev.connie.sudoku.state.cellsShowingLetter
import dev.connie.sudoku.state.digitExhausted
import dev.connie.sudoku.state.letterExhausted
import dev.connie.sudoku.state.cellsWithAllCenterMarks
import dev.connie.sudoku.state.selectionAfterDoubleTap
import dev.connie.sudoku.state.selectionAfterLetterDoubleTap
import dev.connie.sudoku.rules.activeRules
import dev.connie.sudoku.rules.cageComboLines
import dev.connie.sudoku.rules.cageTargetAt
import dev.connie.sudoku.state.selectionAfterStationaryLongPress
import dev.connie.sudoku.state.selectionAtLongPressThreshold
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import dev.connie.sudoku.catalog.CatalogSyncPlan
import kotlin.random.Random

private var activePaletteState by mutableStateOf(paletteFor(AppTheme.SOLARIZED_LIGHT))

val Paper: Color get() = activePaletteState.paper
val Ink: Color get() = activePaletteState.ink
internal val GridInk: Color get() = activePaletteState.gridInk
private val ConflictTint: Color get() = activePaletteState.conflictTint
private val SelectTint: Color get() = activePaletteState.selectTint
private val PeerTint: Color get() = activePaletteState.peerTint
private val SameDigitTint: Color get() = activePaletteState.sameDigitTint
private val CenterMarkTint: Color get() = activePaletteState.centerMarkTint
private val FogShade: Color get() = activePaletteState.fogShade
private val ProgressAmber: Color get() = activePaletteState.progressAmber
private val ProgressAmberWash: Color get() = activePaletteState.progressAmberWash
private val ProgressNeutral: Color get() = activePaletteState.progressNeutral
private val ProgressNeutralWash: Color get() = activePaletteState.progressNeutralWash
/** Badge for puzzles made by the generator, kept apart from the progress and difficulty colours. */
private val GeneratedInk: Color get() = activePaletteState.generatedInk
private val GeneratedWash: Color get() = activePaletteState.generatedWash
private val SolvedWash: Color get() = activePaletteState.solvedWash

private data class Accent(val stripe: Color, val chip: Color, val ink: Color)

/** Cool green through gold and terracotta to plum. Dark ink stays readable on the cream chips. */
private val DifficultyAccents = listOf(
    Accent(Color(0xFF1B5A40), Color(0xFFE4F2EA), Color(0xFF1B5A40)),
    Accent(Color(0xFF1A4C5C), Color(0xFFE2F0F4), Color(0xFF1A4C5C)),
    Accent(Color(0xFF6A4E10), Color(0xFFF8F0D8), Color(0xFF6A4E10)),
    Accent(Color(0xFF7A3018), Color(0xFFF8E6DE), Color(0xFF7A3018)),
    Accent(Color(0xFF5A2344), Color(0xFFF4E6EE), Color(0xFF5A2344)),
)

private fun difficultyAccent(level: Int): Accent = DifficultyAccents[(level - 1).coerceIn(0, DifficultyAccents.lastIndex)]


private val PlayerColors = Readable.playerColors

private const val CatalogRoute = "catalog"
private const val SettingsRoute = "settings"
private const val OfflineDownloadsRoute = "offline-downloads"
private const val PuzzleRoute = "puzzle/{puzzleId}/{onServer}"

private class BrowserLocationSync {
    var suppress: Boolean = false
    var previous: String? = null
}

private fun locationToken(entry: NavBackStackEntry?): String {
    val route = entry?.destination?.route ?: return ""
    return when (route) {
        CatalogRoute -> ""
        SettingsRoute -> LocationSettings
        OfflineDownloadsRoute -> LocationOfflineDownloads
        else -> entry.arguments?.read { getStringOrNull("puzzleId") }.orEmpty()
    }
}

private fun applyBrowserToken(nav: NavHostController, token: String, dailyEdition: Boolean) {
    when {
        token.isEmpty() -> nav.popBackStack(CatalogRoute, inclusive = false)
        token == LocationSettings -> nav.navigate(SettingsRoute) {
            popUpTo(CatalogRoute) { inclusive = false }
            launchSingleTop = true
        }
        token == LocationOfflineDownloads && dailyEdition -> {
            nav.navigate(SettingsRoute) {
                popUpTo(CatalogRoute) { inclusive = false }
                launchSingleTop = true
            }
            nav.navigate(OfflineDownloadsRoute) { launchSingleTop = true }
        }
        isCatalogId(token) -> nav.navigate("puzzle/$token/1") {
            popUpTo(CatalogRoute) { inclusive = false }
            launchSingleTop = true
        }
        else -> {
            nav.popBackStack(CatalogRoute, inclusive = false)
            writeLocationToken("", push = false)
        }
    }
}

@Composable
private fun TrackBrowserLocation(nav: NavHostController, dailyEdition: Boolean, onReady: () -> Unit) {
    if (!tracksBrowserLocation()) return
    val sync = remember { BrowserLocationSync() }
    DisposableEffect(nav) {
        val listener = androidx.navigation.NavController.OnDestinationChangedListener { _, _, _ ->
            if (readLocationToken() == null) return@OnDestinationChangedListener
            val token = locationToken(nav.currentBackStackEntry)
            if (sync.suppress) {
                sync.previous = token
                return@OnDestinationChangedListener
            }
            val previous = sync.previous
            sync.previous = token
            if (previous == null) return@OnDestinationChangedListener
            val current = readLocationToken().orEmpty()
            if (token == current) return@OnDestinationChangedListener
            val wentBack = token.isEmpty() && previous.isNotEmpty()
            writeLocationToken(token, push = !wentBack)
        }
        nav.addOnDestinationChangedListener(listener)
        onDispose { nav.removeOnDestinationChangedListener(listener) }
    }
    ObserveBrowserBack { token ->
        sync.suppress = true
        try {
            applyBrowserToken(nav, token, dailyEdition)
        } finally {
            sync.suppress = false
        }
    }
    LaunchedEffect(Unit) {
        val token = readLocationToken()
        if (!token.isNullOrEmpty()) {
            sync.suppress = true
            try {
                applyBrowserToken(nav, token, dailyEdition)
            } finally {
                sync.suppress = false
            }
        }
        onReady()
    }
}

/** Status bar, navigation bar, and cutout. Applied on the list, the puzzle, and the loading screen. */
@Composable
internal fun Modifier.systemSafePadding(): Modifier =
    windowInsetsPadding(
        WindowInsets.statusBars
            .union(WindowInsets.navigationBars)
            .union(WindowInsets.displayCutout)
            .union(WindowInsets.ime),
    )

/**
 * Held outside the navigation graph on purpose. Rebuilding that graph drops the
 * back stack, which would throw the solver off a puzzle on every save.
 */
private class ShellState(catalog: CatalogIndex?) {
    var catalog by mutableStateOf(catalog)
    var status by mutableStateOf<String?>(null)
    var refreshing by mutableStateOf(false)
    var offlinePlan by mutableStateOf<CatalogSyncPlan?>(null)
    var progressNotes by mutableStateOf<Map<String, ProgressNote>>(emptyMap())
    var cachedIds by mutableStateOf<Set<String>>(emptySet())
    var bodyHashes by mutableStateOf<Map<String, String>>(emptyMap())
    private val sessions = HashMap<String, Pair<String, PlayState>>()

    fun rememberSession(puzzle: Puzzle, state: PlayState) {
        sessions[puzzle.id] = puzzle.contentHash() to state
    }

    fun sessionFor(puzzle: Puzzle): PlayState? {
        val saved = sessions[puzzle.id] ?: return null
        return saved.second.takeIf { saved.first == puzzle.contentHash() }?.resumeClock(epochMillis())
    }

    fun noteProgress(id: String, note: ProgressNote?) {
        val existing = progressNotes[id]
        val normalized = if (
            note != null &&
            note.status == ProgressStatus.Completed &&
            existing?.status == ProgressStatus.Completed
        ) {
            note.copy(solvedDate = existing.solvedDate)
        } else {
            note
        }
        progressNotes = progressNotes.withProgress(id, normalized)
    }
    var downloading by mutableStateOf(false)
    var downloadIndex by mutableIntStateOf(0)
    var downloadTotal by mutableIntStateOf(0)
    var autoUpdate by mutableStateOf(true)
    var shareSolveTraces by mutableStateOf(true)
    var ownerRegistered by mutableStateOf(false)
    var dailyManifest by mutableStateOf<DailyManifest?>(null)
    var dailyDays by mutableStateOf<Map<String, DailyDayIndex>>(emptyMap())
    var dailyLoadingDate by mutableStateOf<String?>(null)
    var offlineOverview by mutableStateOf<OfflineDownloadsOverview?>(null)
    var offlineMonthProgress by mutableStateOf<OfflineMonthDownloadProgress?>(null)
    var offlineMessage by mutableStateOf<String?>(null)
    var offlineMessageIsError by mutableStateOf(false)
}

@Composable
fun SudokuApp(
    host: SudokuHost,
    dailyEdition: Boolean = false,
    onThemeChanged: (AppTheme) -> Unit = {},
) {
    val appThemeState = remember { mutableStateOf(host.library.appTheme()) }
    val systemDark = isSystemInDarkTheme()
    val resolvedTheme = appThemeState.value.resolve(systemDark)
    val palette = remember(resolvedTheme) { paletteFor(resolvedTheme) }
    activePaletteState = palette
    LaunchedEffect(resolvedTheme) {
        onThemeChanged(resolvedTheme)
    }
    CompositionLocalProvider(LocalAppPalette provides palette) {
        MaterialTheme(colorScheme = palette.materialColorScheme()) {
            Surface(modifier = Modifier.fillMaxSize(), color = palette.paper) {
                SudokuScaffold(
                    host = host,
                    dailyEdition = dailyEdition,
                    appThemeState = appThemeState,
                    onAppTheme = { next ->
                        appThemeState.value = next
                        host.library.setAppTheme(next)
                    },
                )
            }
        }
    }
}

@Composable
private fun SudokuScaffold(
    host: SudokuHost,
    dailyEdition: Boolean,
    appThemeState: State<AppTheme>,
    onAppTheme: (AppTheme) -> Unit,
) {
    PrepareGlyphs()
    val library = host.library
    val scope = rememberCoroutineScope()
    val progress = host.progress
    val nav = rememberNavController()
    var routeReady by remember {
        mutableStateOf(!tracksBrowserLocation() || readLocationToken().isNullOrEmpty())
    }
    TrackBrowserLocation(nav, dailyEdition) { routeReady = true }
    fun back() {
        if (!browserHistoryBack()) nav.popBackStack()
    }
    val dailyClient = remember(library) { library.dailyIndexClient() }
    val offlineStore = remember(library) { library.dailyOfflineStore() }
    val shell = remember {
        ShellState(if (dailyEdition) null else library.cachedIndex()).also {
            it.autoUpdate = library.autoUpdateEnabled()
            it.shareSolveTraces = library.shareSolveTracesEnabled()
            it.ownerRegistered = library.ownerTraceKey() != null
        }
    }
    val solveLogs = remember(host.solveLogs, shell) {
        ToggleableSolveLogSink(host.solveLogs) { shell.shareSolveTraces }
    }

    suspend fun adoptBodies() {
        val hashes = library.hashes()
        shell.bodyHashes = hashes
        shell.cachedIds = library.cachedIds()
        val mismatched = shell.progressNotes.filter { (id, note) ->
            val hash = hashes[id]
            hash != null && hash != note.contentHash
        }
        if (mismatched.isEmpty()) return
        val migrated = withContext(IoDispatcher) {
            val out = HashMap<String, ProgressNote>()
            val now = epochMillis()
            for ((id, note) in mismatched) {
                val puzzle = library.storedPuzzle(id) ?: library.peekPuzzle(id) ?: continue
                val moved = progress.migrate(puzzle, note.contentHash)?.listNote(now) ?: continue
                progress.discardStaleSessions(puzzle)
                out[id] = moved
            }
            out
        }
        val updated = LinkedHashMap<String, ProgressNote>(shell.progressNotes.size)
        for ((id, note) in shell.progressNotes) {
            val hash = hashes[id]
            if (hash == null || hash == note.contentHash) {
                updated[id] = note
            } else {
                migrated[id]?.let { updated[id] = it }
            }
        }
        shell.progressNotes = updated
    }
    val saveScope = remember { CoroutineScope(SupervisorJob() + IoDispatcher) }
    val progressWrites = remember { Mutex() }
    var downloadJob by remember { mutableStateOf<Job?>(null) }
    var quietSuppressed by remember { mutableStateOf(false) }

    suspend fun reloadPlan(index: CatalogIndex): CatalogSyncPlan {
        val effective = if (dailyEdition) index.copy(puzzles = filterDesignedCatalog(index.puzzles)) else index
        val plan = withContext(IoDispatcher) { library.syncPlan(effective, progress.ids()) }
        shell.offlinePlan = plan
        return plan
    }

    fun startDownload() {
        if (shell.downloading) return
        val index = shell.catalog ?: return
        shell.downloading = true
        downloadJob = scope.launch {
            try {
                val plan = reloadPlan(index)
                shell.downloadTotal = plan.total
                shell.downloadIndex = plan.downloaded
                for (entry in plan.pending) {
                    ensureActive()
                    withContext(IoDispatcher) { library.downloadEntry(entry) }
                    adoptBodies()
                    shell.downloadIndex += 1
                }
                for (id in plan.extraIds) {
                    ensureActive()
                    withContext(IoDispatcher) { library.downloadExtra(id) }
                    adoptBodies()
                }
                val current = shell.catalog ?: index
                var after = reloadPlan(current)
                if (!after.needsFetch) {
                    withContext(IoDispatcher) { library.noteSyncComplete(current) }
                    after = reloadPlan(current)
                }
                adoptBodies()
                shell.status = null
            } catch (error: CancellationException) {
                val current = shell.catalog
                if (current != null) {
                    withContext(NonCancellable) { reloadPlan(current) }
                }
                throw error
            } catch (error: Exception) {
                val current = shell.catalog
                if (current != null) reloadPlan(current)
                shell.status = error.message ?: "Could not download the catalog."
            } finally {
                shell.downloading = false
            }
        }
    }

    fun refreshCatalog(quietAfter: Boolean) {
        scope.launch {
            shell.refreshing = true
            try {
                val fresh = try {
                    withContext(IoDispatcher) { library.refreshIndex() }
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    val saved = shell.catalog
                    if (saved != null) {
                        val plan = reloadPlan(saved)
                        shell.status = listOfNotNull("Offline. Showing the saved catalog.", plan.coverageLabel()).joinToString(" ")
                    } else {
                        shell.status = error.message ?: "Could not refresh the catalog."
                    }
                    return@launch
                }
                shell.catalog = fresh
                val plan = reloadPlan(fresh)
                shell.status = null
                if (quietAfter && !quietSuppressed && shell.autoUpdate && host.unmeteredNetwork() && plan.needsFetch && !shell.downloading) {
                    startDownload()
                }
            } finally {
                shell.refreshing = false
            }
        }
    }

    fun publishDailyCatalog(manifest: DailyManifest?, days: Map<String, DailyDayIndex>) {
        val today = currentLocalDate()
        val visibleDays = days.filterKeys { iso ->
            val parsed = ReleaseDay.parse("", iso)
            parsed != null && parsed <= today
        }
        val allPuzzles = visibleDays.values.flatMap { it.puzzles }
        if (allPuzzles.isNotEmpty() || manifest != null) {
            shell.catalog = CatalogIndex(
                updatedAt = manifest?.updatedAt.orEmpty(),
                puzzles = allPuzzles,
            )
        }
    }

    fun selectDailyDay(date: String, force: Boolean = false) {
        val parsedDate = ReleaseDay.parse("", date)
        if (parsedDate != null && parsedDate > currentLocalDate()) return
        val expected = shell.dailyManifest?.days?.firstOrNull { it.date == date }?.updatedAt
        val existing = shell.dailyDays[date]
        if (!force && existing != null && (expected.isNullOrBlank() || existing.updatedAt == expected)) {
            return
        }
        scope.launch {
            shell.dailyLoadingDate = date
            try {
                val loaded = withContext(IoDispatcher) {
                    dailyClient.loadDay(date, expectedUpdatedAt = expected, force = force)
                }
                val updated = shell.dailyDays + (date to loaded)
                shell.dailyDays = updated
                publishDailyCatalog(shell.dailyManifest, updated)
                shell.catalog?.let { reloadPlan(it) }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                // Keep any previously cached day or show offline message in UI.
            } finally {
                if (shell.dailyLoadingDate == date) shell.dailyLoadingDate = null
            }
        }
    }

    fun refreshDaily(selectedDate: String?, forceDay: Boolean) {
        scope.launch {
            shell.refreshing = true
            try {
                val manifest = try {
                    withContext(IoDispatcher) { dailyClient.refreshManifest() }
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    val saved = shell.dailyManifest
                    if (saved != null) {
                        shell.status = "Offline. Showing cached daily puzzles."
                    } else {
                        shell.status = error.message ?: "Could not refresh daily puzzles."
                    }
                    return@launch
                }
                shell.dailyManifest = manifest
                val localToday = currentLocalDate()
                val visibleManifest = manifest.releasedThrough(localToday)
                val cachedMap = withContext(IoDispatcher) {
                    dailyClient.cachedDays(visibleManifest.days.map { it.date })
                }
                var merged = shell.dailyDays + cachedMap
                shell.dailyDays = merged

                val targetEntry = visibleManifest.days.firstOrNull { it.date == selectedDate } ?: visibleManifest.days.firstOrNull()
                if (targetEntry != null) {
                    val loaded = runCatching {
                        withContext(IoDispatcher) {
                            dailyClient.loadDay(targetEntry.date, expectedUpdatedAt = targetEntry.updatedAt, force = forceDay)
                        }
                    }.getOrNull()
                    if (loaded != null) {
                        merged = merged + (targetEntry.date to loaded)
                        shell.dailyDays = merged
                    }
                }

                val progressDays = runCatching {
                    withContext(IoDispatcher) {
                        dailyClient.syncDaysForProgress(visibleManifest, shell.progressNotes.keys, maxDate = localToday)
                    }
                }.getOrDefault(emptyMap())
                if (progressDays.isNotEmpty()) {
                    merged = merged + progressDays
                    shell.dailyDays = merged
                }

                if (shell.autoUpdate) {
                    val windowDates = runCatching {
                        withContext(IoDispatcher) { offlineStore.downloadDefaultWindow(manifest, localToday) }
                    }.getOrDefault(emptySet())
                    if (windowDates.isNotEmpty()) {
                        val windowDays = withContext(IoDispatcher) { dailyClient.cachedDays(windowDates) }
                        merged = merged + windowDays
                        shell.dailyDays = merged
                        adoptBodies()
                    }
                    // Older downloaded months: bring their cached day indexes up to the manifest,
                    // then replace stored bodies the day index lists as changed.
                    val refreshed = runCatching {
                        withContext(IoDispatcher) {
                            val older = visibleManifest.days.filter { it.date !in windowDates }
                            for (entry in older) {
                                if (dailyClient.cachedDay(entry.date) == null) continue
                                runCatching { dailyClient.loadDay(entry.date, expectedUpdatedAt = entry.updatedAt) }
                                    .getOrNull()
                                    ?.let { merged = merged + (entry.date to it) }
                            }
                            shell.dailyDays = merged
                            offlineStore.refreshStaleBodies(older.map { it.date })
                        }
                    }.getOrDefault(emptySet())
                    if (refreshed.isNotEmpty()) adoptBodies()
                }

                publishDailyCatalog(manifest, merged)
                shell.catalog?.let { reloadPlan(it) }
                shell.status = null
            } finally {
                shell.refreshing = false
            }
        }
    }

    suspend fun reloadOfflineOverview() {
        val overview = withContext(IoDispatcher) {
            offlineStore.overview(
                manifest = shell.dailyManifest ?: dailyClient.cachedManifest(),
                today = currentLocalDate(),
                progressNotes = shell.progressNotes,
                bodyHashes = shell.bodyHashes,
            )
        }
        shell.offlineOverview = overview
    }

    fun downloadOfflineMonth(month: OfflineMonth) {
        if (shell.offlineMonthProgress != null) return
        val manifest = shell.dailyManifest ?: return
        shell.offlineMessage = null
        shell.offlineMonthProgress = OfflineMonthDownloadProgress(month, 0, 0)
        scope.launch {
            try {
                withContext(IoDispatcher) {
                    offlineStore.downloadMonth(manifest, month, currentLocalDate()) { done, total ->
                        shell.offlineMonthProgress = OfflineMonthDownloadProgress(month, done, total)
                    }
                }
                val cached = withContext(IoDispatcher) {
                    dailyClient.cachedDays(manifest.days.map { it.date })
                }
                shell.dailyDays = shell.dailyDays + cached
                publishDailyCatalog(shell.dailyManifest, shell.dailyDays)
                adoptBodies()
                shell.offlineMessage = "${month.longName()} downloaded."
                shell.offlineMessageIsError = false
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                shell.offlineMessage = "Couldn't download ${month.longName()}. Check your connection and try again."
                shell.offlineMessageIsError = true
            } finally {
                shell.offlineMonthProgress = null
                adoptBodies()
                reloadOfflineOverview()
            }
        }
    }

    fun clearOfflineMonth(month: OfflineMonth?) {
        if (shell.offlineMonthProgress != null) return
        scope.launch {
            val deleted = withContext(IoDispatcher) {
                val manifest = shell.dailyManifest ?: dailyClient.cachedManifest()
                val today = currentLocalDate()
                if (month == null) offlineStore.clearOldMonths(manifest, today) else offlineStore.clearMonth(manifest, month, today)
            }
            adoptBodies()
            shell.catalog?.let { reloadPlan(it) }
            shell.offlineMessage = when {
                deleted == 0 -> "Nothing to clear."
                month == null -> "Cleared old months ($deleted puzzle files)."
                else -> "Cleared ${month.longName()} ($deleted puzzle files)."
            }
            shell.offlineMessageIsError = false
            reloadOfflineOverview()
        }
    }

    LaunchedEffect(Unit) {
        solveLogs.flush()
        val notes = withContext(IoDispatcher) {
            SamplePuzzles.all.forEach { library.rememberPuzzle(it) }
            library.loadCachedIds()
            // Repair hashes cached before contentHash() changed, or the list shows
            // a solved puzzle as not started while its saved grid is still on disk.
            library.reconcileProgress(
                progress.readIndex(epochMillis()),
                progress::retarget,
                progress::discardStaleSessions,
                migrate = { puzzle, fromHash -> progress.migrate(puzzle, fromHash)?.listNote(epochMillis()) },
            )
        }
        shell.progressNotes = notes
        adoptBodies()
        if (dailyEdition) {
            val cachedManifest = withContext(IoDispatcher) { dailyClient.cachedManifest() }
            if (cachedManifest != null) {
                shell.dailyManifest = cachedManifest
                val visibleCached = cachedManifest.releasedThrough(currentLocalDate())
                val cachedDays = withContext(IoDispatcher) {
                    dailyClient.cachedDays(visibleCached.days.map { it.date })
                }
                shell.dailyDays = cachedDays
                publishDailyCatalog(cachedManifest, cachedDays)
                shell.catalog?.let { reloadPlan(it) }
            }
            refreshDaily(selectedDate = null, forceDay = false)
        } else {
            val cached = shell.catalog
            if (cached != null) reloadPlan(cached)
            refreshCatalog(quietAfter = true)
        }
    }

    // Built once. A new graph on a later composition clears the back stack.
    val graph = remember(nav) {
        nav.createGraph(startDestination = CatalogRoute) {
            composable(CatalogRoute) {
                if (dailyEdition) {
                    DailyHomeScreen(
                        library = library,
                        manifest = shell.dailyManifest,
                        loadedDays = shell.dailyDays,
                        loadingDate = shell.dailyLoadingDate,
                        refreshing = shell.refreshing,
                        progressNotes = shell.progressNotes,
                        cachedIds = shell.cachedIds,
                        bodyHashes = shell.bodyHashes,
                        onSelectDay = { date -> selectDailyDay(date) },
                        onRefresh = { selectedDate -> refreshDaily(selectedDate = selectedDate, forceDay = true) },
                        // Daily downloads are managed per month on Offline Downloads; the catalog-wide
                        // "new puzzles" count has no download action here, so it is not shown.
                        newHint = null,
                        onShown = { solveLogs.flush() },
                        onSettings = {
                            nav.navigate(SettingsRoute) { launchSingleTop = true }
                        },
                        onOpen = { id, onServer ->
                            nav.navigate("puzzle/$id/${if (onServer) 1 else 0}") {
                                launchSingleTop = true
                            }
                        },
                        onShareDay = { group -> host.shareText(formatDailyShareText(group)) },
                    )
                } else {
                    CatalogScreen(
                        library = library,
                        catalog = shell.catalog,
                        refreshing = shell.refreshing,
                        progressNotes = shell.progressNotes,
                        cachedIds = shell.cachedIds,
                        bodyHashes = shell.bodyHashes,
                        onRefresh = { refreshCatalog(quietAfter = false) },
                        newHint = shell.offlinePlan?.newLabel(),
                        onShown = { solveLogs.flush() },
                        onSettings = {
                            nav.navigate(SettingsRoute) { launchSingleTop = true }
                        },
                        onOpen = { row ->
                            nav.navigate("puzzle/${row.id}/${if (row.onServer) 1 else 0}") {
                                launchSingleTop = true
                            }
                        },
                    )
                }
            }
            composable(SettingsRoute) {
                SettingsScreen(
                    status = shell.status,
                    offlinePlan = shell.offlinePlan,
                    downloading = shell.downloading,
                    downloadIndex = shell.downloadIndex,
                    downloadTotal = shell.downloadTotal,
                    autoUpdate = shell.autoUpdate,
                    onAutoUpdate = { enabled ->
                        shell.autoUpdate = enabled
                        library.setAutoUpdateEnabled(enabled)
                    },
                    appTheme = appThemeState.value,
                    onAppTheme = onAppTheme,
                    dailyEdition = dailyEdition,
                    onExportProgress = {
                        ProgressBackup.export(
                            store = progress,
                            theme = appThemeState.value,
                        )
                    },
                    onImportProgress = { jsonText ->
                        val result = withContext(IoDispatcher) {
                            ProgressBackup.import(jsonText, progress)
                        }
                        if (result is ProgressImportResult.Success) {
                            val notes = withContext(IoDispatcher) {
                                library.reconcileProgress(
                                    progress.readIndex(epochMillis()),
                                    progress::retarget,
                                    progress::discardStaleSessions,
                                    migrate = { puzzle, fromHash -> progress.migrate(puzzle, fromHash)?.listNote(epochMillis()) },
                                )
                            }
                            shell.progressNotes = notes
                            adoptBodies()
                            result.summary.restoredTheme?.let { onAppTheme(it) }
                            if (dailyEdition) {
                                refreshDaily(selectedDate = null, forceDay = false)
                            }
                        }
                        result
                    },
                    shareSolveTraces = shell.shareSolveTraces,
                    onShareSolveTraces = { enabled ->
                        shell.shareSolveTraces = enabled
                        library.setShareSolveTracesEnabled(enabled)
                        if (!enabled) solveLogs.discardPending()
                    },
                    onPrivacyPolicy = {
                        host.openUrl("${library.baseUrl().trimEnd('/')}/privacy.html")
                    },
                    appVersion = host.appVersion,
                    ownerRegistered = shell.ownerRegistered,
                    onRegisterOwner = {
                        val key = host.registerOwnerDevice()
                        if (key != null) {
                            library.setOwnerTraceKey(key)
                            shell.ownerRegistered = true
                            true
                        } else {
                            false
                        }
                    },
                    onClearOwner = {
                        library.setOwnerTraceKey(null)
                        shell.ownerRegistered = false
                    },
                    onDownload = { startDownload() },
                    onCancelDownload = {
                        quietSuppressed = true
                        downloadJob?.cancel()
                    },
                    offlineOverview = shell.offlineOverview,
                    onOpenOfflineDownloads = {
                        shell.offlineMessage = null
                        nav.navigate(OfflineDownloadsRoute) { launchSingleTop = true }
                    },
                    onRefreshOfflineOverview = { scope.launch { reloadOfflineOverview() } },
                    onRemoveOffline = {
                        scope.launch {
                            withContext(IoDispatcher) { library.clearOfflinePuzzles() }
                            val index = shell.catalog
                            if (index != null) reloadPlan(index)
                            adoptBodies()
                            shell.status = null
                        }
                    },
                    onBack = { back() },
                )
            }
            composable(OfflineDownloadsRoute) {
                if (!dailyEdition) {
                    // Personal edition has no Offline Downloads page; never show it.
                    LaunchedEffect(Unit) { nav.popBackStack(CatalogRoute, inclusive = false) }
                } else OfflineDownloadsScreen(
                    overview = shell.offlineOverview,
                    progress = shell.offlineMonthProgress,
                    message = shell.offlineMessage,
                    messageIsError = shell.offlineMessageIsError,
                    onRefresh = { scope.launch { reloadOfflineOverview() } },
                    onDownloadMonth = { month -> downloadOfflineMonth(month) },
                    onClearMonth = { month -> clearOfflineMonth(month) },
                    onClearOldMonths = { clearOfflineMonth(null) },
                    onBack = { back() },
                )
            }
            composable(
                route = PuzzleRoute,
                arguments = listOf(
                    navArgument("puzzleId") { type = NavType.StringType },
                    navArgument("onServer") { type = NavType.IntType },
                ),
            ) { entry ->
                val puzzleId = entry.arguments?.read { getStringOrNull("puzzleId") }.orEmpty()
                val listed = shell.catalog?.puzzles?.find { it.id == puzzleId }
                PuzzleRoute(
                    puzzleId = puzzleId,
                    onServer = entry.arguments?.read { getIntOrNull("onServer") } == 1,
                    library = library,
                    progress = progress,
                    solveLogs = solveLogs,
                    openUrl = host::openUrl,
                    videoUrl = listed?.videoUrl,
                    sourceUrl = listed?.sourceUrl,
                    saveScope = saveScope,
                    progressWrites = progressWrites,
                    sessionFor = shell::sessionFor,
                    alreadyCompleted = { shell.progressNotes[puzzleId]?.status == ProgressStatus.Completed },
                    onProgressNote = shell::noteProgress,
                    onSession = shell::rememberSession,
                    onCached = { adoptBodies() },
                    onBack = { back() },
                    dailyEdition = dailyEdition,
                )
            }
        }
    }
    if (tracksBrowserLocation()) {
        Box(Modifier.fillMaxSize()) {
            NavHost(navController = nav, graph = graph, modifier = Modifier.fillMaxSize())
            if (!routeReady) Box(Modifier.fillMaxSize().background(Paper))
        }
    } else {
        NavHost(navController = nav, graph = graph, modifier = Modifier.fillMaxSize())
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun CatalogScreen(
    library: PuzzleLibrary,
    catalog: CatalogIndex?,
    refreshing: Boolean,
    progressNotes: Map<String, ProgressNote>,
    cachedIds: Set<String>,
    bodyHashes: Map<String, String>,
    onRefresh: () -> Unit,
    newHint: String?,
    onShown: () -> Unit,
    onSettings: () -> Unit,
    onOpen: (LibraryRow) -> Unit,
) {
    LaunchedEffect(Unit) { onShown() }
    var tagText by rememberSaveable { mutableStateOf("") }
    var variantOpen by remember { mutableStateOf(library.filterSectionExpanded("variant")) }
    var progressOpen by remember { mutableStateOf(library.filterSectionExpanded("progress")) }
    var makerOpen by remember { mutableStateOf(library.filterSectionExpanded("maker")) }
    var difficultyOpen by remember { mutableStateOf(library.filterSectionExpanded("difficulty")) }
    var difficultyFilter by rememberSaveable { mutableStateOf(-1) }
    var progressTouched by rememberSaveable { mutableStateOf(false) }
    var progressName by rememberSaveable { mutableStateOf(ProgressFilter.All.name) }
    var originName by rememberSaveable { mutableStateOf(OriginFilter.All.name) }
    val originFilter = OriginFilter.valueOf(originName)
    val tagFilter = remember(tagText) { tagText.split('\n').filter { it.isNotEmpty() }.toSet() }
    val rows = libraryRows(catalog, cachedIds)
    val progressById = progressNotes.mapValues { (id, note) -> shownProgress(note, bodyHashes[id]) }
    val anyInProgress = progressById.values.any { it.status == ProgressStatus.InProgress }
    // An automatic In progress choice follows the list in this same pass. A tap locks it.
    val progressFilter = if (progressTouched) {
        ProgressFilter.valueOf(progressName)
    } else if (anyInProgress) {
        ProgressFilter.InProgress
    } else {
        ProgressFilter.All
    }
    if (progressName != progressFilter.name) progressName = progressFilter.name
    val userChoseEmptyProgress = progressTouched &&
        progressFilter == ProgressFilter.InProgress &&
        !anyInProgress
    val visibleRows = rows.filter { row ->
        val progress = progressById[row.id]?.status ?: ProgressStatus.NotStarted
        (tagFilter.isEmpty() || row.tags.any { it in tagFilter }) &&
            (difficultyFilter < 0 || row.difficulty == difficultyFilter) &&
            originFilter.matches(row.origin) &&
            (progressFilter == ProgressFilter.All || progressFilter.matches(progress))
    }
    val availableTags = rows.flatMap { it.tags }.distinct().sorted()

    PullToRefreshBox(
        isRefreshing = refreshing,
        onRefresh = onRefresh,
        modifier = Modifier.fillMaxSize().systemSafePadding(),
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Variant Sudoku",
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = GridInk,
                )
                TextButton(
                    onClick = onSettings,
                    modifier = Modifier.semantics { contentDescription = "Settings" },
                ) { Text("⚙", fontSize = 22.sp, color = GridInk) }
            }
            if (!newHint.isNullOrBlank()) {
                Text(
                    newHint,
                    color = GridInk.copy(alpha = 0.7f),
                    fontSize = 13.sp,
                    modifier = Modifier.clickable(onClick = onSettings),
                )
            }
            if (availableTags.isNotEmpty()) {
                FilterSection("Variant", variantSummary(tagFilter), variantOpen) {
                    variantOpen = !variantOpen
                    library.setFilterSectionExpanded("variant", variantOpen)
                }
                if (variantOpen) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = tagFilter.isEmpty(),
                        onClick = { tagText = "" },
                        label = { Text("All") },
                    )
                    availableTags.forEach { tag ->
                        FilterChip(
                            selected = tag in tagFilter,
                            onClick = {
                                val next = tagFilter.toMutableSet()
                                if (!next.add(tag)) next.remove(tag)
                                tagText = next.sorted().joinToString("\n")
                            },
                            label = { Text(tag) },
                        )
                    }
                }
            }
            FilterSection("Progress", progressFilter.label, progressOpen) {
                progressOpen = !progressOpen
                library.setFilterSectionExpanded("progress", progressOpen)
            }
            if (progressOpen) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ProgressFilter.entries.forEach { filter ->
                    FilterChip(
                        selected = progressFilter == filter,
                        onClick = {
                            progressTouched = true
                            progressName = filter.name
                        },
                        label = { Text(filter.label) },
                        colors = progressChipColors(filter),
                        border = accentChipBorder(progressFilter == filter, progressAccent(filter).ink),
                    )
                }
            }
            if (rows.any { it.origin == PuzzleOrigin.Generated }) {
                FilterSection("Made by", originFilter.label, makerOpen) {
                    makerOpen = !makerOpen
                    library.setFilterSectionExpanded("maker", makerOpen)
                }
                if (makerOpen) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OriginFilter.entries.forEach { filter ->
                        FilterChip(
                            selected = originFilter == filter,
                            onClick = { originName = filter.name },
                            label = { Text(filter.label) },
                        )
                    }
                }
            }
            FilterSection("Difficulty", if (difficultyFilter < 0) "Any" else "★ $difficultyFilter", difficultyOpen) {
                difficultyOpen = !difficultyOpen
                library.setFilterSectionExpanded("difficulty", difficultyOpen)
            }
            if (difficultyOpen) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = difficultyFilter < 0,
                    onClick = { difficultyFilter = -1 },
                    label = { Text("Any") },
                )
                (1..5).forEach { level ->
                    val accent = difficultyAccent(level)
                    val selected = difficultyFilter == level
                    FilterChip(
                        selected = selected,
                        onClick = { difficultyFilter = if (selected) -1 else level },
                        label = { Text("★ $level") },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = accent.chip,
                            labelColor = accent.ink,
                            selectedContainerColor = accent.ink,
                            selectedLabelColor = Color.White,
                        ),
                        border = accentChipBorder(selected, accent.ink),
                    )
                }
            }
            Text(
                "${visibleRows.size} of ${rows.size}",
                color = GridInk.copy(alpha = 0.7f),
                fontSize = 13.sp,
            )
            if (visibleRows.isEmpty() && progressTouched && progressFilter == ProgressFilter.InProgress) {
                Text(
                    if (userChoseEmptyProgress) "Nothing in progress." else "No puzzles match these filters.",
                    color = GridInk,
                )
                Button(onClick = {
                    progressTouched = true
                    progressName = ProgressFilter.All.name
                }) { Text("Show all") }
            }
            }
            items(visibleRows, key = { it.id }) { row ->
                CatalogRow(
                    row = row,
                    glance = progressById[row.id] ?: ProgressGlance(ProgressStatus.NotStarted),
                    onOpen = { onOpen(row) },
                )
            }
        }
    }
}

@Composable
private fun FilterSection(title: String, summary: String, expanded: Boolean, onToggle: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .semantics {
                role = Role.Button
                contentDescription = if (expanded) "Hide $title" else "Show $title"
            }
            .clickable(onClick = onToggle),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(if (expanded) "▾" else "▸", color = Ink, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Text(title, color = GridInk, fontWeight = FontWeight.Medium)
        Text(
            summary,
            modifier = Modifier.weight(1f),
            color = GridInk.copy(alpha = 0.7f),
            fontSize = 13.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun SettingsScreen(
    status: String?,
    offlinePlan: CatalogSyncPlan?,
    downloading: Boolean,
    downloadIndex: Int,
    downloadTotal: Int,
    autoUpdate: Boolean,
    onAutoUpdate: (Boolean) -> Unit,
    appTheme: AppTheme,
    onAppTheme: (AppTheme) -> Unit,
    dailyEdition: Boolean,
    onExportProgress: () -> ProgressExport,
    onImportProgress: suspend (String) -> ProgressImportResult,
    shareSolveTraces: Boolean,
    onShareSolveTraces: (Boolean) -> Unit,
    onPrivacyPolicy: () -> Unit,
    appVersion: String,
    ownerRegistered: Boolean,
    onRegisterOwner: suspend () -> Boolean,
    onClearOwner: () -> Unit,
    onDownload: () -> Unit,
    onCancelDownload: () -> Unit,
    onRemoveOffline: () -> Unit,
    onBack: () -> Unit,
    offlineOverview: OfflineDownloadsOverview? = null,
    onOpenOfflineDownloads: () -> Unit = {},
    onRefreshOfflineOverview: () -> Unit = {},
) {
    LaunchedEffect(dailyEdition) {
        if (dailyEdition) onRefreshOfflineOverview()
    }
    var confirmRemove by remember { mutableStateOf(false) }
    var showOwnerDialog by remember { mutableStateOf(false) }
    var backupStatus by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    val settingsScope = rememberCoroutineScope()
    val tapUnlock = remember { RapidTapUnlock() }
    val backupActions = rememberProgressBackupActions(
        suggestedFileName = if (dailyEdition) "daily-sudoku-progress.json" else "variant-sudoku-progress.json",
        buildExport = onExportProgress,
        onExported = { count ->
            backupStatus = ProgressBackup.formatExportStatus(count) to false
        },
        onImported = { jsonText ->
            settingsScope.launch {
                when (val result = onImportProgress(jsonText)) {
                    is ProgressImportResult.Success -> {
                        backupStatus = ProgressBackup.formatImportStatus(result.summary) to false
                    }
                    is ProgressImportResult.Failure -> {
                        backupStatus = result.message to true
                    }
                }
            }
        },
        onError = { message ->
            backupStatus = message to true
        },
    )
    Column(modifier = Modifier.fillMaxSize().systemSafePadding()) {
        PuzzleTopBar(title = "Settings", onBack = onBack)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (dailyEdition) {
                OfflineDownloadsEntry(
                    summary = offlineOverview?.let { formatOfflineBytes(it.totalBytes) },
                    autoUpdate = autoUpdate,
                    onAutoUpdate = onAutoUpdate,
                    onOpen = onOpenOfflineDownloads,
                )
            } else OfflineCatalogBar(
                plan = offlinePlan,
                downloading = downloading,
                downloadIndex = downloadIndex,
                downloadTotal = downloadTotal,
                autoUpdate = autoUpdate,
                onAutoUpdate = onAutoUpdate,
                onDownload = onDownload,
                onCancelDownload = onCancelDownload,
                onRemove = { confirmRemove = true },
            )
            status?.let { Text(it, color = LocalAppPalette.current.errorText, fontSize = 13.sp) }
            ThemePickerSection(
                selected = appTheme,
                onSelect = onAppTheme,
            )
            if (backupActions != null) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("Progress", color = GridInk, fontWeight = FontWeight.Medium)
                    Text(
                        "Save your solve progress to a file or import a backup on another device.",
                        color = GridInk.copy(alpha = 0.7f),
                        fontSize = 12.sp,
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = backupActions.launchExport) {
                            Text("Export progress")
                        }
                        OutlinedButton(onClick = backupActions.launchImport) {
                            Text("Import progress")
                        }
                    }
                    backupStatus?.let { (message, isError) ->
                        Text(
                            text = message,
                            color = if (isError) LocalAppPalette.current.errorText else Ink,
                            fontSize = 13.sp,
                        )
                    }
                }
            }
            Column(
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("Privacy", color = GridInk, fontWeight = FontWeight.Medium)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Text("Share anonymous solve traces", color = GridInk, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Text(
                            "Send anonymous move timings to help improve puzzle quality.",
                            color = GridInk.copy(alpha = 0.7f),
                            fontSize = 12.sp,
                        )
                    }
                    Switch(checked = shareSolveTraces, onCheckedChange = onShareSolveTraces)
                }
                TextButton(
                    onClick = onPrivacyPolicy,
                    contentPadding = PaddingValues(horizontal = 0.dp, vertical = 4.dp),
                ) {
                    Text("Privacy Policy", color = Ink, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                }
            }
            val versionText = if (appVersion.isNotBlank()) "Version $appVersion" else "Variant Sudoku"
            Text(
                text = versionText,
                color = LocalAppPalette.current.mutedInk.copy(alpha = 0.7f),
                fontSize = 12.sp,
                modifier = Modifier
                    .padding(top = 20.dp, bottom = 8.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) {
                        if (tapUnlock.recordTap(uptimeMillis())) {
                            showOwnerDialog = true
                        }
                    },
            )
        }
    }
    if (confirmRemove) {
        AlertDialog(
            onDismissRequest = { confirmRemove = false },
            title = { Text("Remove offline puzzles?") },
            text = { Text("Downloaded puzzles are deleted. Solve progress stays on this phone.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmRemove = false
                    onRemoveOffline()
                }) { Text("Remove") }
            },
            dismissButton = {
                TextButton(onClick = { confirmRemove = false }) { Text("Cancel") }
            },
        )
    }
    if (showOwnerDialog) {
        OwnerRegistrationDialog(
            registered = ownerRegistered,
            onRegister = onRegisterOwner,
            onClear = onClearOwner,
            onDismiss = { showOwnerDialog = false },
        )
    }
}

@Composable
private fun OwnerRegistrationDialog(
    registered: Boolean,
    onRegister: suspend () -> Boolean,
    onClear: () -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = LocalAppPalette.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var justRegistered by remember { mutableStateOf(false) }

    fun triggerRegister() {
        if (busy) return
        busy = true
        errorMessage = null
        justRegistered = false
        scope.launch {
            val ok = onRegister()
            busy = false
            if (ok) {
                justRegistered = true
            } else {
                errorMessage = "Could not reach Tailscale registration server. Connect to Tailscale and try again."
            }
        }
    }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        containerColor = palette.cardSurface,
        title = {
            Text(
                text = "Owner device",
                color = palette.gridInk,
                fontWeight = FontWeight.SemiBold,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = if (registered) {
                        "Owner device registered. Solve traces from this device are tagged as owner traces."
                    } else {
                        "Register this device over Tailscale so solve traces are tagged as owner traces, even when off Tailscale."
                    },
                    color = palette.gridInk,
                    fontSize = 14.sp,
                )
                if (busy) {
                    Text(
                        text = "Registering over Tailscale...",
                        color = palette.mutedInk,
                        fontSize = 13.sp,
                    )
                }
                if (justRegistered) {
                    Text(
                        text = "Registration saved.",
                        color = palette.ink,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
                errorMessage?.let { msg ->
                    Text(
                        text = msg,
                        color = palette.errorText,
                        fontSize = 13.sp,
                    )
                }
            }
        },
        confirmButton = {
            if (registered) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(
                        onClick = {
                            onClear()
                            justRegistered = false
                            errorMessage = null
                        },
                        enabled = !busy,
                    ) {
                        Text("Clear registration", color = palette.errorText)
                    }
                    TextButton(onClick = { triggerRegister() }, enabled = !busy) {
                        Text("Re-register", color = palette.ink)
                    }
                }
            } else {
                TextButton(onClick = { triggerRegister() }, enabled = !busy) {
                    Text("Register this device", color = palette.ink, fontWeight = FontWeight.SemiBold)
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !busy) {
                Text("Close", color = palette.mutedInk)
            }
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OfflineCatalogBar(
    plan: CatalogSyncPlan?,
    downloading: Boolean,
    downloadIndex: Int,
    downloadTotal: Int,
    autoUpdate: Boolean,
    onAutoUpdate: (Boolean) -> Unit,
    onDownload: () -> Unit,
    onCancelDownload: () -> Unit,
    onRemove: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Offline", color = GridInk, fontWeight = FontWeight.Medium)
        val label = if (downloading && downloadTotal > 0) {
            "Downloading $downloadIndex of $downloadTotal"
        } else {
            plan?.coverageLabel() ?: "Nothing downloaded yet"
        }
        val news = if (downloading) null else plan?.newLabel()
        Text(
            listOfNotNull(label, news).joinToString(" · "),
            color = GridInk,
            fontSize = 13.sp,
        )
        if (downloading && downloadTotal > 0) {
            LinearProgressIndicator(
                progress = { (downloadIndex.toFloat() / downloadTotal.toFloat()).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth(),
                color = Ink,
                trackColor = ProgressNeutralWash,
            )
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (downloading) {
                TextButton(onClick = onCancelDownload) { Text("Cancel") }
            } else {
                plan?.actionLabel()?.let { action ->
                    Button(onClick = onDownload, enabled = plan.needsFetch) { Text(action) }
                }
                if (plan != null && plan.downloaded > 0) {
                    TextButton(onClick = onRemove) { Text("Remove offline data") }
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                "Update new puzzles on unmetered connections",
                modifier = Modifier.weight(1f),
                color = GridInk,
                fontSize = 13.sp,
            )
            Switch(checked = autoUpdate, onCheckedChange = onAutoUpdate)
        }
    }
}

@Composable
private fun ThemePickerSection(
    selected: AppTheme,
    onSelect: (AppTheme) -> Unit,
) {
    val active = LocalAppPalette.current
    Column(
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("Appearance", color = active.gridInk, fontWeight = FontWeight.Medium)
        for (option in AppTheme.entries) {
            val isSelected = option == selected
            val preview = when (option) {
                AppTheme.SYSTEM -> paletteFor(AppTheme.SOLARIZED_LIGHT)
                else -> paletteFor(option)
            }
            val darkPreview = if (option == AppTheme.SYSTEM) paletteFor(AppTheme.DARK) else null
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .border(
                        width = if (isSelected) 2.dp else 1.dp,
                        color = if (isSelected) active.ink else active.cardBorder,
                        shape = RoundedCornerShape(12.dp),
                    )
                    .clickable { onSelect(option) },
                color = active.cardSurface,
                shape = RoundedCornerShape(12.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(preview.paper)
                            .border(1.dp, preview.cardBorder, RoundedCornerShape(8.dp))
                            .padding(horizontal = 6.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(12.dp)
                                .clip(CircleShape)
                                .background(preview.ink),
                        )
                        Box(
                            modifier = Modifier
                                .size(12.dp)
                                .clip(CircleShape)
                                .background(darkPreview?.paper ?: preview.gridInk),
                        )
                        Box(
                            modifier = Modifier
                                .size(12.dp)
                                .clip(CircleShape)
                                .background(
                                    if (option == AppTheme.NEWSPAPER) preview.errorText
                                    else darkPreview?.ink ?: preview.gold.accent,
                                ),
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = option.label,
                            color = active.gridInk,
                            fontSize = 14.sp,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        )
                        Text(
                            text = option.subtitle,
                            color = active.mutedInk,
                            fontSize = 12.sp,
                        )
                    }
                    if (isSelected) {
                        Text(
                            text = "Active",
                            color = active.ink,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CatalogRow(row: LibraryRow, glance: ProgressGlance, onOpen: () -> Unit) {
    val accent = row.difficulty?.let { difficultyAccent(it) }
    val progress = progressAccent(glance.status)
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = Paper,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 72.dp)
                .drawBehind {
                    drawRect(
                        color = accent?.stripe ?: ProgressNeutral.copy(alpha = 0.28f),
                        size = Size(6.dp.toPx(), size.height),
                    )
                }
                .padding(start = 6.dp)
                .clickable(onClick = onOpen),
        ) {
            Column(
                modifier = Modifier.weight(1f).padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        row.title,
                        modifier = Modifier.weight(1f),
                        color = GridInk,
                        fontWeight = FontWeight.Medium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (row.origin == PuzzleOrigin.Generated) {
                        Text(
                            "Generated",
                            color = GeneratedInk,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp,
                            modifier = Modifier
                                .background(GeneratedWash, RoundedCornerShape(8.dp))
                                .padding(horizontal = 8.dp, vertical = 2.dp),
                        )
                    }
                    if (row.difficulty != null && accent != null) {
                        Text(
                            "★ ${row.difficulty}",
                            color = accent.ink,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp,
                            modifier = Modifier
                                .background(accent.chip, RoundedCornerShape(8.dp))
                                .padding(horizontal = 8.dp, vertical = 2.dp),
                        )
                    }
                }
                val subtitle = listOfNotNull(row.author, row.rating?.takeIf { it.isNotBlank() })
                if (subtitle.isNotEmpty()) {
                    Text(subtitle.joinToString(" · "), color = GridInk.copy(alpha = 0.75f), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (row.tags.isNotEmpty()) {
                    Text(row.tags.joinToString(" "), color = GridInk.copy(alpha = 0.7f), fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                // Completed stays after a restart, so the check can outlive the finished grid.
                // The clock is the stored elapsed time, and a restart leaves that at zero.
                val time = glance.elapsedMillis.takeIf { it > 0 && glance.status != ProgressStatus.NotStarted }?.let { formatElapsed(it) }
                val (mark, label) = when (glance.status) {
                    ProgressStatus.Completed -> "✓" to "Solved"
                    ProgressStatus.InProgress -> "●" to "In progress"
                    ProgressStatus.NotStarted -> "○" to "Not started"
                }
                Text(
                    listOfNotNull(mark, label, time).joinToString(" "),
                    color = progress.ink,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier
                        .background(progress.chip, RoundedCornerShape(8.dp))
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                )
                Text(row.detail, color = GridInk.copy(alpha = 0.55f), fontSize = 12.sp)
            }
        }
    }
}

private fun progressAccent(status: ProgressStatus): Accent = when (status) {
    ProgressStatus.Completed -> Accent(Ink, SolvedWash, Ink)
    ProgressStatus.InProgress -> Accent(ProgressAmber, ProgressAmberWash, ProgressAmber)
    ProgressStatus.NotStarted -> Accent(ProgressNeutral, ProgressNeutralWash, ProgressNeutral)
}

private fun progressAccent(filter: ProgressFilter): Accent = when (filter) {
    ProgressFilter.Completed -> progressAccent(ProgressStatus.Completed)
    ProgressFilter.InProgress -> progressAccent(ProgressStatus.InProgress)
    ProgressFilter.NotStarted, ProgressFilter.All -> progressAccent(ProgressStatus.NotStarted)
}

@Composable
private fun progressChipColors(filter: ProgressFilter) = FilterChipDefaults.filterChipColors(
    containerColor = progressAccent(filter).chip,
    labelColor = progressAccent(filter).ink,
    selectedContainerColor = progressAccent(filter).ink,
    selectedLabelColor = Color.White,
)

@Composable
private fun accentChipBorder(selected: Boolean, ink: Color) = FilterChipDefaults.filterChipBorder(
    enabled = true,
    selected = selected,
    borderColor = ink.copy(alpha = 0.35f),
    selectedBorderColor = ink,
)

@Composable
private fun PuzzleRoute(
    puzzleId: String,
    onServer: Boolean,
    library: PuzzleLibrary,
    progress: ProgressStore,
    solveLogs: SolveLogSink,
    openUrl: (String) -> Unit,
    videoUrl: String?,
    sourceUrl: String?,
    saveScope: CoroutineScope,
    progressWrites: Mutex,
    sessionFor: (Puzzle) -> PlayState?,
    alreadyCompleted: () -> Boolean,
    onProgressNote: (String, ProgressNote?) -> Unit,
    onSession: (Puzzle, PlayState) -> Unit,
    onCached: suspend () -> Unit,
    onBack: () -> Unit,
    dailyEdition: Boolean = false,
) {
    // Daily: a puzzle decoded earlier this session is not reused, since its stored file may have been replaced.
    val readyNow = if (dailyEdition) null else library.peekPuzzle(puzzleId)
    var puzzle by remember(puzzleId, onServer) { mutableStateOf(readyNow) }
    var warning by remember(puzzleId, onServer) { mutableStateOf<String?>(null) }
    var failed by remember(puzzleId, onServer) { mutableStateOf<String?>(null) }
    var showLoading by remember(puzzleId, onServer) { mutableStateOf(false) }
    LaunchedEffect(puzzleId, onServer) {
        if (puzzle != null) {
            onCached()
            return@LaunchedEffect
        }
        if (dailyEdition) {
            // A stored copy the day index lists as changed is fetched again before play,
            // so saved progress migrates onto the updated puzzle.
            val refreshed = withContext(IoDispatcher) {
                runCatching { library.refreshStaleDailyPuzzle(puzzleId) }.getOrDefault(false)
            }
            if (refreshed) {
                val fresh = library.peekPuzzle(puzzleId)
                if (fresh != null) {
                    onCached()
                    puzzle = fresh
                    return@LaunchedEffect
                }
            }
        }
        val flash = launch {
            delay(150)
            showLoading = true
        }
        try {
            val outcome = withContext(IoDispatcher) { library.loadPuzzle(puzzleId) }
            onCached()
            puzzle = outcome.puzzle
            warning = outcome.warning
        } catch (error: Exception) {
            failed = error.message ?: "Could not open $puzzleId."
        } finally {
            flash.cancel()
        }
    }
    val ready = puzzle
    if (ready == null) {
        Column(modifier = Modifier.fillMaxSize().systemSafePadding()) {
            PuzzleTopBar(title = "Variant Sudoku", onBack = onBack)
            if (failed != null || showLoading) {
                Text(
                    failed ?: "Loading…",
                    modifier = Modifier.padding(16.dp),
                    color = if (failed == null) GridInk else loadErrorInk(),
                )
            }
        }
    } else {
        PuzzleScreen(
            puzzle = ready,
            warning = warning,
            progress = progress,
            solveLogs = solveLogs,
            openUrl = openUrl,
            videoUrl = videoUrl,
            sourceUrl = sourceUrl,
            descriptionExpanded = library.descriptionExpanded(),
            onDescriptionExpanded = library::setDescriptionExpanded,
            initialPlay = sessionFor(ready),
            saveScope = saveScope,
            progressWrites = progressWrites,
            alreadyCompleted = alreadyCompleted,
            onProgressNote = onProgressNote,
            onSession = onSession,
            onBack = onBack,
            dailyEdition = dailyEdition,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PuzzleScreen(
    puzzle: Puzzle,
    warning: String?,
    progress: ProgressStore,
    solveLogs: SolveLogSink,
    openUrl: (String) -> Unit,
    videoUrl: String?,
    sourceUrl: String?,
    descriptionExpanded: Boolean,
    onDescriptionExpanded: (Boolean) -> Unit,
    initialPlay: PlayState?,
    saveScope: CoroutineScope,
    progressWrites: Mutex,
    alreadyCompleted: () -> Boolean,
    onProgressNote: (String, ProgressNote?) -> Unit,
    onSession: (Puzzle, PlayState) -> Unit,
    onBack: () -> Unit,
    dailyEdition: Boolean = false,
) {
    val loaded = remember(puzzle.id, puzzle.contentHash()) { puzzle.load() }
    // start() without a timestamp leaves the clock paused. A saved clock
    // continues only when that session itself was running.
    val session = remember(puzzle.id, puzzle.contentHash()) {
        PuzzleSession(
            openedPlay(puzzle, initialPlay, epochMillis()),
            loaded = initialPlay != null,
        )
    }
    var play by session.playValue
    var progressLoaded by session.progressLoaded
    var cageStrikes by session.strikesValue
    LaunchedEffect(puzzle.id, puzzle.contentHash()) {
        val existing = withContext(IoDispatcher) { progress.read(puzzle) }
        val saved = existing ?: withContext(IoDispatcher) { progress.migrate(puzzle) }
        if (existing == null && saved != null) {
            saved.listNote(epochMillis())?.let { onProgressNote(puzzle.id, it) }
        }
        cageStrikes = saved?.cageStrikes.orEmpty().mapValues { it.value.toSet() }
        if (initialPlay == null && saved != null) {
            play = openedPlay(puzzle, saved.state, epochMillis())
        }
        progressLoaded = true
    }
    var solveLogReady by remember(puzzle.id, puzzle.contentHash()) { mutableStateOf(false) }
    var loggedPlay by remember(puzzle.id, puzzle.contentHash()) { mutableStateOf(play) }
    var selected by remember(puzzle.id) { mutableStateOf(setOf<Int>()) }
    var primaryCell by remember(puzzle.id) { mutableStateOf<Int?>(null) }
    var cageOpen by remember(puzzle.id) { mutableStateOf(false) }
    var showDescription by remember(puzzle.id) { mutableStateOf(descriptionExpanded) }
    var centerQuery by remember(puzzle.id) { mutableStateOf<CenterMarkQuery?>(null) }
    val selectionBridge = remember(puzzle.id) { SelectionBridge() }
    // What the player can see. Fogged cells read as empty here, so a hidden given never
    // shows up in conflicts, red pencil marks, same-digit highlighting, or a double tap.
    val board = remember(play.values, play.revealed, puzzle.id) { play.visibleValues(puzzle) }
    selectionBridge.cells = selected
    selectionBridge.values = board
    selectionBridge.letters = play.letters
    selectionBridge.centerMarks = play.centerMarks
    selectionBridge.letterCenters = play.letterCenters
    selectionBridge.colors = play.colors
    var mode by remember { mutableStateOf(InputMode.Digit) }
    var letters by remember { mutableStateOf(false) }
    selectionBridge.letterMode = letters
    var now by remember { mutableLongStateOf(epochMillis()) }
    var confirmRestart by remember { mutableStateOf(false) }
    // validate() stays empty on a legal but unfinished grid, so a quiet board is not a
    // win. The previous screen stored isSolved and then ignored it, which left the clock running.
    val solved = remember(play.values, puzzle.id) { play.isSolved(loaded) }
    val replay = remember(puzzle.id, puzzle.buildTrace) { BuildReplay.of(puzzle) }
    var watchingBuild by remember(puzzle.id) { mutableStateOf(false) }
    var replayIndex by remember(puzzle.id) { mutableIntStateOf(0) }
    var replayPlaying by remember(puzzle.id) { mutableStateOf(true) }
    var replaySpeed by remember(puzzle.id) { mutableFloatStateOf(1f) }
    val replayFrame = if (watchingBuild) replay?.frame(replayIndex) else null
    val replayPulse = rememberReplayPulse(replayFrame ?: ReplayFrameIdle, replaySpeed)
    ReplayAdvance(
        playing = watchingBuild && replayPlaying,
        speed = replaySpeed,
        index = replayIndex,
        last = replay?.lastIndex ?: 0,
        holdMs = replayFrame?.holdMs ?: 900L,
        onIndex = { replayIndex = it },
        onPlaying = { replayPlaying = it },
    )
    // Armed only after this visit has seen an unsolved board, so opening a finished
    // puzzle does not throw confetti again.
    var confettiArmed by remember(puzzle.id) { mutableStateOf(false) }
    var confettiBurst by remember(puzzle.id) { mutableIntStateOf(0) }
    val conflicts = remember(board, play.letters, puzzle.id) {
        val digits = loaded.validate(board.toIntArray()).flatMap { it.cells }
        val letterCells = play.conflictingLetterCells(loaded).map { loaded.grid.cellOf(it) }
        (digits + letterCells).toSet()
    }
    // True while the activity is stopped and the on-screen clock is paused, but the
    // saved session is still marked running so coming back (or a process kill) resumes.
    var heldForBackground by remember(puzzle.id) { mutableStateOf(false) }
    fun persist(at: Long, resumeLater: Boolean) {
        if (!session.progressLoaded.current()) return
        val current = session.playValue.current()
        val stored = current.storedSession(at, resumeWhenForeground = resumeLater)
        onSession(puzzle, stored)
        val solvedNow = current.isSolved(loaded)
        val wasCompleted = alreadyCompleted()
        val solvedDate = if (solvedNow && !wasCompleted) currentLocalDate().iso() else null
        onProgressNote(puzzle.id, progressNote(puzzle, stored, solvedNow, wasCompleted, at, solvedDate))
        saveScope.launch {
            progressWrites.withLock {
                session.save(progress, puzzle, at, resumeLater)
            }
        }
    }

    LaunchedEffect(solved, play.timerRunning) {
        if (solved && play.timerRunning) {
            val at = epochMillis()
            play = play.pauseTimer(at)
            now = at
        }
    }
    LaunchedEffect(solved, progressLoaded) {
        if (!progressLoaded) return@LaunchedEffect
        if (!solved) {
            confettiArmed = true
        } else if (confettiArmed) {
            confettiBurst++
        }
    }
    LaunchedEffect(progressLoaded, puzzle.id, puzzle.contentHash()) {
        if (!progressLoaded) return@LaunchedEffect
        val now = epochMillis()
        solveLogs.openPuzzle(puzzle, play, play.isSolved(loaded), now)
        loggedPlay = play
        solveLogReady = true
    }
    LaunchedEffect(play, solveLogReady, solved) {
        if (!solveLogReady) return@LaunchedEffect
        val previous = loggedPlay
        if (previous != play) {
            solveLogs.notePlay(puzzle, loaded, previous, play, epochMillis())
            loggedPlay = play
            solveLogs.persistActive()
        }
        if (solved) {
            solveLogs.markSolved(puzzle, epochMillis())
        }
    }
    LaunchedEffect(play.timerRunning, puzzle.id) {
        while (play.timerRunning) {
            delay(250)
            now = epochMillis()
        }
    }
    LaunchedEffect(
        puzzle.contentHash(),
        play.values,
        play.cornerMarks,
        play.centerMarks,
        play.colors,
        play.revealed,
        play.undo,
        play.redo,
        play.elapsedMillis,
        play.timerRunning,
        heldForBackground,
        cageStrikes,
        progressLoaded,
    ) {
        if (!progressLoaded) return@LaunchedEffect
        persist(epochMillis(), heldForBackground)
    }
    DisposableEffect(puzzle.id) {
        onDispose {
            // The session is updated when the board changes, not when the screen
            // redraws. A stop can pause the clock before the next frame, and this
            // save must keep that edit instead of writing the last drawn board.
            persist(epochMillis(), heldForBackground)
            solveLogs.leavePuzzle(epochMillis())
        }
    }
    ObserveForeground(puzzle.id, onStop = {
        val at = epochMillis()
        val snapshot = play
        // A second stop, after the clock is already parked, must not write
        // timerRunning false over the snapshot that says to resume.
        if (heldForBackground) {
            persist(at, true)
        } else {
            val resumeLater = snapshot.timerRunning && !snapshot.isSolved(loaded)
            persist(at, resumeLater)
            if (resumeLater) {
                heldForBackground = true
                play = snapshot.pauseTimer(at)
                now = at
            }
        }
        solveLogs.pause(at)
    }, onStart = {
        val at = epochMillis()
        if (heldForBackground) {
            heldForBackground = false
            val snapshot = play
            if (!snapshot.isSolved(loaded) && !snapshot.timerRunning) {
                play = snapshot.resumeTimer(at)
            }
            now = at
        }
        solveLogs.resume(at)
    })

    val elapsed = formatElapsed(play.displayedElapsed(now))
    if (confirmRestart) {
        AlertDialog(
            onDismissRequest = { confirmRestart = false },
            title = { Text("Restart puzzle?") },
            text = { Text("The board will be cleared and the clock started over. It stays marked completed.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmRestart = false
                    val at = epochMillis()
                    val fresh = PlayState.start(puzzle, at)
                    cageStrikes = emptyMap()
                    solveLogs.markRestart(puzzle, at)
                    play = fresh
                    loggedPlay = fresh
                    onSession(puzzle, fresh)
                    onProgressNote(puzzle.id, progressNote(puzzle, fresh, solvedNow = false, alreadyCompleted(), at))
                    saveScope.launch {
                        progressWrites.withLock { progress.restart(puzzle, fresh) }
                    }
                    selected = emptySet()
                    now = epochMillis()
                }) { Text("Restart") }
            },
            dismissButton = {
                TextButton(onClick = { confirmRestart = false }) { Text("Cancel") }
            },
        )
    }

    fun applySymbol(digit: Int, asMode: InputMode? = null) {
        if (selected.isEmpty() || solved) return
        // [asMode] is a mark asked for by Shift or Ctrl with the key, for this press only.
        val target = asMode ?: mode
        play = if (letters) {
            when (target) {
                InputMode.Digit -> play.enterSelectionLetter(loaded, selected, digit)
                InputMode.Corner -> play.toggleLetterCorner(loaded, selected, digit)
                InputMode.Center -> play.toggleLetterCenter(loaded, selected, digit)
                InputMode.Color -> play
            }
        } else {
            when (target) {
                InputMode.Digit -> play.enterSelectionDigit(loaded, selected, digit)
                InputMode.Corner -> play.toggleMarks(loaded, selected, digit, corner = true)
                InputMode.Center -> play.toggleMarks(loaded, selected, digit, corner = false)
                InputMode.Color -> play
            }
        }
    }
    fun clearEntry() {
        if (selected.isEmpty() || solved) return
        play = if (letters) {
            when (mode) {
                InputMode.Digit -> play.clearSelectionLetters(loaded, selected)
                InputMode.Corner -> play.clearLetterCorners(loaded, selected)
                InputMode.Center -> play.clearLetterCenters(loaded, selected)
                InputMode.Color -> play
            }
        } else {
            when (mode) {
                InputMode.Digit -> play.clearSelection(loaded, selected)
                InputMode.Corner -> play.clearCornerMarks(loaded, selected)
                InputMode.Center -> play.clearCenterMarks(loaded, selected)
                InputMode.Color -> play.clearColors(loaded, selected)
            }
        }
    }
    fun moveSelection(dRow: Int, dCol: Int) {
        if (solved) return
        val current = primaryCell?.takeIf { it in selected } ?: selected.lastOrNull() ?: return
        val cell = loaded.grid.cellOf(current)
        val row = (cell.row + dRow).coerceIn(0, loaded.grid.rows - 1)
        val col = (cell.col + dCol).coerceIn(0, loaded.grid.cols - 1)
        val next = loaded.grid.index(row, col)
        primaryCell = next
        selected = setOf(next)
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .systemSafePadding()
            .playKeys(
                enabled = !solved && !confirmRestart && !cageOpen && !watchingBuild,
                letters = letters,
                onSymbol = { symbol, asMode -> if (symbol in loaded.grid.digits) applySymbol(symbol, asMode) },
                onMode = { mode = it },
                onCycleMode = { mode = nextInputMode(mode) },
                onClear = { clearEntry() },
                onUndo = { if (!solved) play = play.undo() },
                onRedo = { if (!solved) play = play.redo() },
                onArrow = { dRow, dCol -> moveSelection(dRow, dCol) },
            ),
    ) {
    Column(modifier = Modifier.fillMaxSize()) {
        PuzzleTopBar(title = puzzle.title, onBack = onBack, onRestart = { confirmRestart = true })
        Column(modifier = Modifier.padding(horizontal = 16.dp)) {
            val structuredRules = remember(puzzle.contentHash(), puzzle.fog != null, puzzle.constraints) { activeRules(puzzle) }
            val infoDisplay = remember(dailyEdition, structuredRules.isNotEmpty()) {
                playInfoDisplay(dailyEdition = dailyEdition, hasActiveRules = structuredRules.isNotEmpty())
            }
            DescriptionHeader(expanded = showDescription, display = infoDisplay) {
                showDescription = !showDescription
                onDescriptionExpanded(showDescription)
            }
            if (showDescription) {
                Column(
                    modifier = Modifier
                        .heightIn(max = 112.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (infoDisplay.showAuthor) {
                        puzzle.author?.let { Text(it, color = GridInk.copy(alpha = 0.7f)) }
                    }
                    if (infoDisplay.showProseRules) {
                        puzzle.rules?.let { Text(it, color = GridInk) }
                    }
                    ActiveRules(puzzle, showHeading = infoDisplay.showRulesSubheading)
                    val video = videoUrl?.takeIf { it.isNotBlank() }
                    val source = sourceUrl?.takeIf { it.isNotBlank() }
                    if (video != null || source != null) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (video != null) {
                                TextButton(onClick = { openUrl(video) }) { Text("Watch the video") }
                            }
                            if (source != null) {
                                TextButton(onClick = { openUrl(source) }) { Text("Original puzzle") }
                            }
                        }
                    }
                    if (puzzle.notes.isNotEmpty()) {
                        Text(puzzle.notes.joinToString(" "), color = noteInk(), fontSize = 13.sp)
                    }
                }
            }
            warning?.let { Text(it, color = noteInk(), fontSize = 13.sp) }
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(bottom = 4.dp),
        ) {
            if (solved && !watchingBuild) {
                Surface(color = Ink, shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            "Solved in $elapsed",
                            color = Paper,
                            modifier = Modifier.padding(vertical = 6.dp),
                            fontWeight = FontWeight.SemiBold,
                        )
                        if (replay != null) {
                            TextButton(onClick = {
                                watchingBuild = true
                                replayIndex = 0
                                replayPlaying = true
                            }) { Text("How it was built", color = Paper) }
                        }
                    }
                }
            }
            val cage = run {
                val anchor = primaryCell?.takeIf { it in selected } ?: selected.lastOrNull()
                anchor?.let { cageTargetAt(loaded.grid, it) }
            }
            if (!watchingBuild) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    elapsed,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.widthIn(min = 56.dp),
                )
                TextButton(
                    onClick = {
                        play = if (play.timerRunning) {
                            play.pauseTimer(epochMillis())
                        } else {
                            play.resumeTimer(epochMillis())
                        }
                        now = epochMillis()
                    },
                    enabled = !solved,
                ) { Text(if (solved) "Paused" else if (play.timerRunning) "Pause" else "Resume", maxLines = 1, softWrap = false) }
                TextButton(onClick = { play = play.undo() }, enabled = !solved) { Text("Undo", maxLines = 1, softWrap = false) }
                TextButton(onClick = { play = play.redo() }, enabled = !solved) { Text("Redo", maxLines = 1, softWrap = false) }
                if (cage != null) {
                    TextButton(
                        onClick = { cageOpen = true },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                        modifier = Modifier.semantics { contentDescription = "Cage combinations, sum ${cage.sum}" },
                    ) { Text("Σ", maxLines = 1, softWrap = false) }
                }
            }
            }
            if (cage != null && cageOpen && !watchingBuild) {
                CageCalculatorDialog(
                    sum = cage.sum,
                    cellCount = cage.cells.size,
                    lines = cageComboLines(loaded.grid, cage, play.values) { play.showsCell(puzzle, it) },
                    struck = cageStrikes[cage.key].orEmpty(),
                    onToggle = { combo ->
                        if (!session.progressLoaded.current()) return@CageCalculatorDialog
                        val current = session.strikesValue.current()
                        val marks = current[cage.key].orEmpty()
                        val updated = if (combo in marks) marks - combo else marks + combo
                        cageStrikes = if (updated.isEmpty()) current - cage.key else current + (cage.key to updated)
                    },
                    onDismiss = { cageOpen = false },
                )
            }
            val focus = selected.singleOrNull()
            val focusDigit = focus?.let { board.getOrNull(it) } ?: EMPTY
            val focusLetter = focus?.let { play.letters.getOrNull(it) } ?: EMPTY
            val focusVisible = focus != null && play.showsCell(puzzle, focus) && focusDigit != EMPTY
            val letterVisible = focus != null && play.showsCell(puzzle, focus) && focusDigit == EMPTY && focusLetter != EMPTY
            val peers = remember(selected, play) {
                loaded.selectionSeen(selected, board, play.letters) { play.showsCell(puzzle, it) }
            }
            val sameDigits = if (focusVisible) {
                board.indices.filter {
                    it != focus && board[it] == focusDigit
                }.toSet()
            } else if (letterVisible) {
                cellsShowingLetter(play.values, play.letters, focusLetter).filterTo(linkedSetOf()) {
                    it != focus && play.showsCell(puzzle, it)
                }
            } else {
                emptySet()
            }
            val armedCenter = centerQuery?.takeIf {
                val board = if (it.letters) play.letterCenters else play.centerMarks
                val covered = (play.values.getOrNull(it.cell) ?: EMPTY) != EMPTY ||
                    (play.letters.getOrNull(it.cell) ?: EMPTY) != EMPTY
                selected == setOf(it.cell) && board === it.board && !covered
            }
            if (centerQuery != null && armedCenter == null) centerQuery = null
            val centerMatches = if (armedCenter == null) {
                emptySet()
            } else {
                cellsWithAllCenterMarks(armedCenter.board, armedCenter.marks).filterTo(linkedSetOf()) { index ->
                    index == armedCenter.cell || play.showsCell(puzzle, index)
                }
            }
            Box(modifier = Modifier.weight(1f).fillMaxWidth().padding(top = 2.dp)) {
                val drawPuzzle = replayFrame?.puzzle ?: puzzle
                val drawLoaded = remember(drawPuzzle) { drawPuzzle.load() }
                val drawPlay = replayFrame?.play ?: play
                val drawBoard = if (replayFrame != null) drawPlay.visibleValues(drawPuzzle) else board
                PuzzleCanvas(
                    loaded = if (replayFrame != null) drawLoaded else loaded,
                    play = drawPlay,
                    board = drawBoard,
                    conflicts = if (replayFrame != null) emptySet() else conflicts,
                    selected = if (replayFrame != null) emptySet() else selected,
                    peers = if (replayFrame != null) emptySet() else peers,
                    sameDigits = if (replayFrame != null) emptySet() else sameDigits,
                    centerMatches = if (replayFrame != null) emptySet() else centerMatches,
                    selectionBridge = selectionBridge,
                    replayPopCell = replayFrame?.placedCell,
                    replayPulse = replayPulse,
                    onSelection = { next ->
                        val added = next - selected
                        primaryCell = when {
                            added.isNotEmpty() -> added.last()
                            next.isEmpty() -> null
                            primaryCell != null && primaryCell !in next -> next.last()
                            else -> primaryCell ?: next.last()
                        }
                        selected = next
                        val marks = selectionBridge.centerQuery
                        centerQuery = if (marks.isNullOrEmpty()) {
                            null
                        } else {
                            val board = if (selectionBridge.centerQueryLetters) {
                                selectionBridge.letterCenters
                            } else {
                                selectionBridge.centerMarks
                            }
                            CenterMarkQuery(
                                selectionBridge.centerQueryCell,
                                marks,
                                board,
                                letters = selectionBridge.centerQueryLetters,
                            )
                        }
                    },
                )
                if (replayFrame != null) {
                    ReplayOverlay(drawLoaded, replayFrame, replayPulse, Modifier.fillMaxSize())
                }
            }
            if (watchingBuild && replay != null) {
                BuildReplayControls(
                    replay = replay,
                    index = replayIndex,
                    playing = replayPlaying,
                    speed = replaySpeed,
                    onIndex = { replayIndex = it },
                    onPlaying = { replayPlaying = it },
                    onSpeed = { replaySpeed = it },
                    onExit = { watchingBuild = false },
                )
            } else {
            EntryModeRow(
                mode = mode,
                letters = letters,
                enabled = !solved,
                onMode = { mode = it },
                onToggleLetters = { letters = !letters },
            )
            if (mode == InputMode.Color) {
                FlowRow(modifier = Modifier.padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PlayerColors.forEach { hex ->
                        Box(
                            modifier = Modifier
                                .background(parseHex(hex), RoundedCornerShape(8.dp))
                                .border(1.dp, GridInk, RoundedCornerShape(8.dp))
                                .clickable(enabled = !solved) {
                                if (selected.isEmpty()) return@clickable
                                play = play.paintCells(loaded, selected, hex)
                                }
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                        )
                    }
                }
            } else {
                val exhausted = remember(play.values, play.revealed, play.letters, loaded.placementTargets, letters, loaded.grid.rows) {
                    if (letters) {
                        loaded.grid.digits.filter { letterExhausted(play.letters, it, loaded.grid.rows) }.toSet()
                    } else {
                        val shown = play.shownValues(loaded)
                        loaded.grid.digits.filter { digitExhausted(shown, it, loaded.placementTargets) }.toSet()
                    }
                }
                FlowRow(modifier = Modifier.padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    loaded.grid.digits.forEach { digit ->
                        val full = digit in exhausted
                        Button(
                            onClick = { applySymbol(digit) },
                            enabled = !solved,
                            colors = if (full) {
                                ButtonDefaults.buttonColors(
                                    containerColor = Readable.dimKeyFill.compose(),
                                    contentColor = Readable.dimmedKeyLabel().compose(),
                                )
                            } else {
                                ButtonDefaults.buttonColors()
                            },
                        ) { Text(if (letters) letterLabel(digit) else digit.toString()) }
                    }
                    Button(
                        onClick = { clearEntry() },
                        enabled = !solved,
                    ) { Text("Clear") }
                }
            }
            }
        }
    }
        if (confettiBurst > 0) {
            key(confettiBurst) {
                Confetti(Modifier.fillMaxSize())
            }
        }
    }
}

@Composable
private fun DescriptionHeader(expanded: Boolean, display: PlayInfoDisplay, onToggle: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .semantics {
                role = Role.Button
                contentDescription = if (expanded) display.hideContentDescription else display.showContentDescription
            }
            .clickable(onClick = onToggle),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(if (expanded) "▾" else "▸", color = Ink, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Text(display.headerLabel, color = GridInk, fontWeight = FontWeight.Medium)
    }
}

@Composable
internal fun PuzzleTopBar(title: String, onBack: () -> Unit, onRestart: (() -> Unit)? = null) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 4.dp, end = 4.dp, top = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TextButton(onClick = onBack) { Text("Back") }
        Text(
            title,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = GridInk,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (onRestart != null) {
            TextButton(onClick = onRestart) { Text("Restart") }
        }
    }
}

private class ConfettiPiece(
    val x0: Float,
    val y0: Float,
    val vx: Float,
    val vy: Float,
    val spin: Float,
    val color: Color,
    val width: Float,
    val height: Float,
    val circle: Boolean,
    val delay: Float,
)

/** A short burst and a fall of paper over the finished grid. It is not modal. */
@Composable
private fun Confetti(modifier: Modifier = Modifier) {
    val pieces = remember { burstPieces() }
    var elapsed by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(pieces) {
        val start = withFrameNanos { it }
        while (true) {
            val frame = withFrameNanos { it }
            elapsed = (frame - start) / 1_000_000_000f
            if (elapsed > 3.4f) break
        }
    }
    if (elapsed > 3.4f) return
    Canvas(modifier) {
        for (piece in pieces) {
            val age = elapsed - piece.delay
            if (age <= 0f) continue
            val x = (piece.x0 + piece.vx * age) * size.width
            val y = (piece.y0 + piece.vy * age + 0.42f * age * age) * size.height
            if (y > size.height + 48f) continue
            val fade = if (age < 2.3f) 1f else (1f - (age - 2.3f) / 0.9f).coerceIn(0f, 1f)
            if (fade <= 0f) continue
            val color = piece.color.copy(alpha = fade)
            rotate(piece.spin * age, Offset(x, y)) {
                if (piece.circle) {
                    drawCircle(color, radius = piece.width * 0.55f, center = Offset(x, y))
                } else {
                    drawRect(
                        color,
                        topLeft = Offset(x - piece.width / 2f, y - piece.height / 2f),
                        size = Size(piece.width, piece.height),
                    )
                }
            }
        }
    }
}

private fun burstPieces(): List<ConfettiPiece> {
    val colors = PlayerColors.map { parseHex(it) } + listOf(Ink, Color(0xFFE07A5F))
    return List(80) { index ->
        val burst = index < 28
        ConfettiPiece(
            x0 = if (burst) 0.5f else Random.nextFloat(),
            y0 = if (burst) 0.4f else -0.08f - Random.nextFloat() * 0.5f,
            vx = if (burst) (Random.nextFloat() - 0.5f) * 0.9f else (Random.nextFloat() - 0.5f) * 0.2f,
            vy = if (burst) -0.08f - Random.nextFloat() * 0.4f else 0.2f + Random.nextFloat() * 0.45f,
            spin = (Random.nextFloat() - 0.5f) * 520f,
            color = colors[Random.nextInt(colors.size)],
            width = 6f + Random.nextFloat() * 8f,
            height = 10f + Random.nextFloat() * 12f,
            circle = Random.nextFloat() < 0.3f,
            delay = if (burst) Random.nextFloat() * 0.08f else Random.nextFloat() * 0.3f,
        )
    }
}

private const val RULES_ALWAYS_OPEN = 6

@Composable
private fun ActiveRules(puzzle: Puzzle, showHeading: Boolean = true) {
    val rules = remember(puzzle.contentHash(), puzzle.fog != null, puzzle.constraints) { activeRules(puzzle) }
    if (rules.isEmpty()) return
    val collapsible = showHeading && rules.size > RULES_ALWAYS_OPEN
    var open by rememberSaveable(puzzle.id) { mutableStateOf(true) }
    if (showHeading) {
        if (collapsible) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { open = !open },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("Rules", color = GridInk, fontWeight = FontWeight.Medium, fontSize = 13.sp)
                Text(
                    if (open) "Hide" else "${rules.size}",
                    color = Ink,
                    fontSize = 13.sp,
                )
            }
        } else {
            Text("Rules", color = GridInk, fontWeight = FontWeight.Medium, fontSize = 13.sp)
        }
    }
    if (!collapsible || open) {
        rules.forEach { rule ->
            Text(
                "${rule.name}: ${rule.definition}",
                color = GridInk,
                fontSize = 12.sp,
                lineHeight = 16.sp,
            )
        }
    }
}

private class SelectionBridge {
    var cells: Set<Int> = emptySet()
    var values: List<Int> = emptyList()
    var letters: List<Int> = emptyList()
    var centerMarks: List<List<Int>> = emptyList()
    var letterCenters: List<List<Int>> = emptyList()
    var letterMode: Boolean = false
    var colors: List<String?> = emptyList()
    var centerQueryCell: Int = -1
    var centerQuery: List<Int>? = null
    var centerQueryLetters: Boolean = false
}

private data class CenterMarkQuery(
    val cell: Int,
    val marks: List<Int>,
    val board: List<List<Int>>,
    val letters: Boolean = false,
)

@Composable
private fun PuzzleCanvas(
    loaded: LoadedPuzzle,
    play: PlayState,
    board: List<Int>,
    conflicts: Set<CellRef>,
    selected: Set<Int>,
    peers: Set<Int>,
    sameDigits: Set<Int>,
    centerMatches: Set<Int>,
    selectionBridge: SelectionBridge,
    onSelection: (Set<Int>) -> Unit,
    replayPopCell: Int? = null,
    replayPulse: Float = 1f,
) {
    val grid = loaded.grid
    val margins = sideMargins(
        loaded.puzzle.features.filterIsInstance<OutsideFeature>().map { it.side }.toSet(),
        loaded.puzzle.features.filterIsInstance<OutsideFeature>().filter { it.kind == "little-killer" }.map { it.side }.toSet(),
    )
    val onSelectionState = rememberUpdatedState(onSelection)
    val haptic = LocalHapticFeedback.current
    val palette = LocalAppPalette.current
    Box(modifier = Modifier.fillMaxSize()) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(grid.rows, grid.cols, margins) {
                    val slop = viewConfiguration.touchSlop
                    fun cellAt(position: Offset): Int? {
                        val metrics = metrics(size.width.toFloat(), size.height.toFloat(), grid.rows, grid.cols, margins)
                        val col = ((position.x - metrics.origin.x) / metrics.cell).toInt()
                        val row = ((position.y - metrics.origin.y) / metrics.cell).toInt()
                        if (row !in 0 until grid.rows || col !in 0 until grid.cols) return null
                        return grid.index(row, col)
                    }
                    var lastTapCell = -1
                    var lastTapUptime = 0L
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        val start = cellAt(down.position) ?: return@awaitEachGesture
                        // The grid owns this gesture, including the vertical part a scroller would take.
                        down.consume()
                        val sinceTap = uptimeMillis() - lastTapUptime
                        val doubleTap = start == lastTapCell &&
                            sinceTap in viewConfiguration.doubleTapMinTimeMillis..viewConfiguration.doubleTapTimeoutMillis
                        val base = selectionBridge.cells.toSet()
                        val path = LinkedHashSet<Int>()
                        path += start
                        var last = start
                        var moved = false
                        var published: Set<Int>? = null
                        fun publish(next: Set<Int>, centerMarks: List<Int>? = null, letterMarks: Boolean = false) {
                            if (next == published && centerMarks == selectionBridge.centerQuery &&
                                letterMarks == selectionBridge.centerQueryLetters
                            ) {
                                return
                            }
                            published = next
                            selectionBridge.cells = next
                            selectionBridge.centerQueryCell = start
                            selectionBridge.centerQuery = centerMarks
                            selectionBridge.centerQueryLetters = letterMarks && centerMarks != null
                            onSelectionState.value(next)
                        }
                        fun absorb(index: Int): Boolean {
                            val from = grid.cellOf(last)
                            val to = grid.cellOf(index)
                            var changed = false
                            for ((row, col) in cellsCrossed(from.row, from.col, to.row, to.col)) {
                                if (path.add(grid.index(row, col))) changed = true
                            }
                            last = index
                            return changed
                        }
                        var extend = false
                        var tapped = false
                        try {
                            withTimeout(viewConfiguration.longPressTimeoutMillis) {
                                while (!moved) {
                                    val event = awaitPointerEvent(PointerEventPass.Initial)
                                    val next = event.changes.firstOrNull { it.id == down.id }
                                    if (next == null) {
                                        tapped = true
                                        break
                                    }
                                    next.consume()
                                    if (!next.pressed) {
                                        // Select immediately. A second tap widens by colour, then marks or digit.
                                        if (doubleTap) {
                                            val color = selectionBridge.colors.getOrNull(start)?.takeIf { it.isNotEmpty() }
                                            val digit = selectionBridge.values.getOrNull(start) ?: EMPTY
                                            val letter = selectionBridge.letters.getOrNull(start) ?: EMPTY
                                            if (color != null) {
                                                publish(selectionAfterDoubleTap(selectionBridge.values, selectionBridge.colors, start))
                                            } else if (digit != EMPTY || letter != EMPTY) {
                                                publish(selectionAfterLetterDoubleTap(selectionBridge.values, selectionBridge.letters, start))
                                            } else {
                                                val marks = centerMarksForDoubleTap(
                                                    selectionBridge.letterMode,
                                                    selectionBridge.centerMarks.getOrNull(start).orEmpty(),
                                                    selectionBridge.letterCenters.getOrNull(start).orEmpty(),
                                                )
                                                if (marks.isNotEmpty()) {
                                                    publish(setOf(start), marks, letterMarks = selectionBridge.letterMode)
                                                } else {
                                                    publish(setOf(start))
                                                }
                                            }
                                            lastTapCell = -1
                                        } else {
                                            publish(setOf(start))
                                            lastTapCell = start
                                            lastTapUptime = uptimeMillis()
                                        }
                                        tapped = true
                                        break
                                    }
                                    if ((next.position - down.position).getDistance() > slop) {
                                        moved = true
                                        lastTapCell = -1
                                        cellAt(next.position)?.let { absorb(it) }
                                        publish(path.toSet())
                                    }
                                }
                            }
                        } catch (_: PointerEventTimeoutCancellationException) {
                            extend = true
                            lastTapCell = -1
                            publish(selectionAtLongPressThreshold(base, start))
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        }
                        if (tapped) return@awaitEachGesture
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val next = event.changes.firstOrNull { it.id == down.id } ?: return@awaitEachGesture
                            next.consume()
                            if (!next.pressed) {
                                if (!moved && extend) {
                                    publish(selectionAfterStationaryLongPress(base, start))
                                }
                                return@awaitEachGesture
                            }
                            if ((next.position - down.position).getDistance() > slop) moved = true
                            val cell = cellAt(next.position) ?: continue
                            if (absorb(cell)) publish(if (extend) base + path else path.toSet())
                        }
                    }
                },
        ) {
            val metrics = metrics(size.width, size.height, grid.rows, grid.cols, margins)
            val cell = metrics.cell
            val origin = metrics.origin
            fun center(index: Int): Offset {
                val at = grid.cellOf(index)
                return Offset(origin.x + (at.col + 0.5f) * cell, origin.y + (at.row + 0.5f) * cell)
            }
            fun topLeft(index: Int) = Offset(origin.x + grid.cellOf(index).col * cell, origin.y + grid.cellOf(index).row * cell)
            fun visible(index: Int) = play.showsCell(loaded.puzzle, index)
            val shadeByCell = HashMap<Int, Srgb>()
            for (feature in loaded.puzzle.features) {
                if (feature !is CellShadeFeature) continue
                val color = CellShade.drawn(Srgb.parse(feature.fill))
                for (address in feature.cells) {
                    val index = runCatching { grid.indexOf(address) }.getOrNull() ?: continue
                    shadeByCell[index] = color
                }
            }
            fun ground(index: Int): Srgb = Readable.cellBackground(
                fogged = !visible(index),
                peer = index in peers,
                sameDigit = index in sameDigits,
                conflict = conflicts.any { grid.index(it) == index },
                selected = index in selected,
                centerMarks = index in centerMatches,
                base = shadeByCell[index],
            )
            val cageLabels = loaded.puzzle.features.filterIsInstance<CageFeature>().mapNotNull { feature ->
                if (feature.total == null) return@mapNotNull null
                feature.cells.mapNotNull { runCatching { grid.indexOf(it) }.getOrNull() }.minOrNull()
            }.toSet()
            val hasFog = loaded.puzzle.fog != null
            val arrowBulbs = loaded.puzzle.features.filterIsInstance<ArrowFeature>().map { it.bulb.toSet() }
            val parityCells = loaded.puzzle.constraints.filterIsInstance<ParitySpec>()
                .flatMap { it.even + it.odd }
                .toSet()
            val thermoBulbs = buildSet {
                for (spec in loaded.puzzle.constraints.filterIsInstance<ThermometerSpec>()) {
                    for (line in spec.lines) line.firstOrNull()?.let { add(it) }
                }
                for (feature in loaded.puzzle.features) {
                    if (feature is LineFeature && feature.style == "thermometer") {
                        feature.cells.firstOrNull()?.let { add(it) }
                    }
                }
            }
            val betweenEnds = buildSet {
                for (spec in loaded.puzzle.constraints.filterIsInstance<BetweenSpec>()) {
                    for (line in spec.lines) {
                        line.firstOrNull()?.let { add(it) }
                        line.lastOrNull()?.let { add(it) }
                    }
                }
            }
            fun openOf(feature: dev.connie.sudoku.model.Feature): Pair<dev.connie.sudoku.draw.OpenCircle, String>? = when (feature) {
                is CellMarkFeature -> {
                    val mark = ParityMarks.openCircle(
                        feature.kind,
                        null,
                        feature.color,
                        null,
                        1,
                        parityCell = feature.cell in parityCells,
                        thermoBulb = feature.cell in thermoBulbs,
                        betweenEnd = feature.cell in betweenEnds,
                    )
                    mark?.let { it to feature.cell }
                }
                is ShapeFeature -> {
                    val arrow = feature.kind == "circle" && feature.text == null && feature.cells.toSet() in arrowBulbs
                    val cell = feature.cells.singleOrNull()
                    val mark = ParityMarks.openCircle(
                        feature.kind,
                        feature.text,
                        feature.fill,
                        feature.stroke,
                        feature.cells.size,
                        parityCell = cell != null && cell in parityCells,
                        arrowBulb = arrow,
                        thermoBulb = cell != null && cell in thermoBulbs,
                        betweenEnd = cell != null && cell in betweenEnds,
                    )
                    if (mark != null && cell != null) mark to cell else null
                }
                else -> null
            }
            fun shapePill(bulb: List<String>): Boolean {
                val cells = bulb.toSet()
                return cells.size > 1 && loaded.puzzle.features.any { feature ->
                    feature is ShapeFeature && feature.kind == "circle" && feature.cells.toSet() == cells
                }
            }
            fun clipToRevealed(block: androidx.compose.ui.graphics.drawscope.DrawScope.() -> Unit) {
                if (!hasFog) {
                    block()
                    return
                }
                val cover = Path()
                for (index in 0 until grid.cellCount) {
                    if (!visible(index)) continue
                    val tl = topLeft(index)
                    cover.addRect(Rect(tl.x, tl.y, tl.x + cell, tl.y + cell))
                }
                clipPath(cover) { block() }
            }

            for (feature in loaded.puzzle.features) {
                if (feature !is CellShadeFeature) continue
                val color = palette.adaptBoardClue(CellShade.drawn(Srgb.parse(feature.fill)).compose(), BoardClueRole.Region)
                for (address in feature.cells) {
                    val index = runCatching { grid.indexOf(address) }.getOrNull() ?: continue
                    drawRect(color, topLeft(index), Size(cell, cell))
                }
            }
            clipToRevealed {
            for (feature in loaded.puzzle.features) {
                if (feature is HighlightFeature) {
                    val index = runCatching { grid.indexOf(feature.cell) }.getOrNull() ?: continue
                    if (!visible(index)) continue
                    drawRect(palette.adaptBoardClue(parseHex(feature.color), BoardClueRole.Region).copy(alpha = 0.45f), topLeft(index), Size(cell, cell))
                }
            }
            fun wash(index: Int, tint: Color) {
                if (!visible(index)) return
                drawRect(tint, topLeft(index), Size(cell, cell))
            }
            peers.forEach { wash(it, PeerTint) }
            sameDigits.forEach { wash(it, SameDigitTint) }
            centerMatches.forEach { wash(it, CenterMarkTint) }
            conflicts.forEach { wash(grid.index(it), ConflictTint) }
            selected.forEach { wash(it, SelectTint) }
            for (feature in loaded.puzzle.features) {
                val mark = when (feature) {
                    is CellMarkFeature -> ParityMarks.cellMark(
                        feature.kind,
                        feature.color,
                        parityCell = feature.cell in parityCells,
                        thermoBulb = feature.cell in thermoBulbs,
                        betweenEnd = feature.cell in betweenEnds,
                    )
                    is ShapeFeature -> {
                        if (feature.kind == "circle" && feature.text == null && feature.cells.toSet() in arrowBulbs) {
                            null
                        } else {
                            val cell = feature.cells.singleOrNull()
                            ParityMarks.shapeCircle(
                                feature.kind,
                                feature.text,
                                feature.fill,
                                feature.cells.size,
                                parityCell = cell != null && cell in parityCells,
                                thermoBulb = cell != null && cell in thermoBulbs,
                            )
                        }
                    }
                    else -> null
                } ?: continue
                val address = when (feature) {
                    is CellMarkFeature -> feature.cell
                    is ShapeFeature -> feature.cells.firstOrNull()
                    else -> null
                } ?: continue
                val index = runCatching { grid.indexOf(address) }.getOrNull() ?: continue
                drawFilledMark(mark, center(index), cell, palette)
            }
            for (feature in loaded.puzzle.features) {
                when (feature) {
                    is LineFeature -> drawPolyline(
                        feature.cells.mapNotNull { runCatching { grid.indexOf(it) }.getOrNull() },
                        cell,
                        ::center,
                        palette.adaptBoardClue(
                            parseHex(feature.color ?: defaultLineColor(feature.style)),
                            if (feature.style == "zipper") BoardClueRole.Stroke else BoardClueRole.Fill,
                        ),
                        bulb = feature.style == "thermometer",
                        zipper = feature.style == "zipper",
                    )
                    is ArrowFeature -> drawArrow(
                        feature.bulb.mapNotNull { runCatching { grid.indexOf(it) }.getOrNull() },
                        feature.lines.map { line -> line.mapNotNull { runCatching { grid.indexOf(it) }.getOrNull() } },
                        cell,
                        ::center,
                        arrowInk(feature.color, palette),
                        heads = false,
                        visible = ::visible,
                        ownBulb = !shapePill(feature.bulb),
                    )
                    is CageFeature -> drawCage(
                        grid,
                        feature.cells,
                        cell,
                        origin,
                        feature.label ?: feature.total?.toString(),
                        cageInk(feature, grid, ::ground, palette),
                    )
                    is CellMarkFeature -> {
                        if (ParityMarks.cellMark(
                                feature.kind,
                                feature.color,
                                parityCell = feature.cell in parityCells,
                                thermoBulb = feature.cell in thermoBulbs,
                                betweenEnd = feature.cell in betweenEnds,
                            ) != null ||
                            openOf(feature) != null
                        ) Unit
                        else {
                            val index = runCatching { grid.indexOf(feature.cell) }.getOrNull()
                            if (index != null) {
                                val c = center(index)
                                if (feature.kind == "dot") {
                                    drawCircle(GridInk, cell * 0.12f, c)
                                } else {
                                    drawRect(
                                        GridInk,
                                        Offset(c.x - cell * 0.22f, c.y - cell * 0.22f),
                                        Size(cell * 0.44f, cell * 0.44f),
                                        style = Stroke(cell * 0.04f),
                                    )
                                }
                            }
                        }
                    }
                    is EdgeFeature -> {
                        if (feature.cells.size == 2) {
                            val a = runCatching { grid.indexOf(feature.cells[0]) }.getOrNull()
                            val b = runCatching { grid.indexOf(feature.cells[1]) }.getOrNull()
                            if (a != null && b != null) {
                                val mid = Offset((center(a).x + center(b).x) / 2f, (center(a).y + center(b).y) / 2f)
                                when (feature.kind) {
                                    "xv-x" -> drawLabel("X", mid, cell * 0.32f, GridInk)
                                    "xv-v" -> drawLabel("V", mid, cell * 0.32f, GridInk)
                                    "consecutive" -> drawLine(GridInk, center(a), center(b), strokeWidth = cell * 0.08f)
                                    "inequality" -> {
                                        val direction = inequalityDirection(feature.cells, feature.pointsTo)
                                        if (direction != null) drawInequalityChevron(mid, direction.col, direction.row, cell, GridInk)
                                    }
                                    "kropki-black" -> {
                                        drawCircle(GridInk, cell * 0.09f, mid)
                                    }
                                    "kropki-white" -> {
                                        drawCircle(Paper, cell * 0.09f, mid)
                                        drawCircle(GridInk, cell * 0.09f, mid, style = Stroke(1.5f))
                                    }
                                    "tick" -> {
                                        val dx = center(b).x - center(a).x
                                        val dy = center(b).y - center(a).y
                                        val span = kotlin.math.hypot(dx.toDouble(), dy.toDouble()).toFloat().coerceAtLeast(0.001f)
                                        val acrossX = -dy / span
                                        val acrossY = dx / span
                                        val half = cell * 0.08f
                                        drawLine(
                                            GridInk,
                                            Offset(mid.x - acrossX * half, mid.y - acrossY * half),
                                            Offset(mid.x + acrossX * half, mid.y + acrossY * half),
                                            strokeWidth = cell * 0.04f,
                                            cap = StrokeCap.Round,
                                        )
                                    }
                                }
                            }
                        }
                    }
                    is OutsideFeature -> Unit
                    is CornerFeature -> {
                        val points = feature.cells.mapNotNull { runCatching { center(grid.indexOf(it)) }.getOrNull() }
                        if (points.isNotEmpty()) {
                            val mid = Offset(points.map { it.x }.average().toFloat(), points.map { it.y }.average().toFloat())
                            drawLabel(feature.values.joinToString(""), mid, cell * 0.22f, GridInk)
                        }
                    }
                    is ShapeFeature -> {
                        val arrowCircle = feature.kind == "circle" &&
                            feature.text == null &&
                            feature.cells.toSet() in arrowBulbs
                        val cellAddress = feature.cells.singleOrNull()
                        val parity = ParityMarks.shapeCircle(
                            feature.kind,
                            feature.text,
                            feature.fill,
                            feature.cells.size,
                            parityCell = cellAddress != null && cellAddress in parityCells,
                            thermoBulb = cellAddress != null && cellAddress in thermoBulbs,
                        ) != null
                        if (arrowCircle && feature.cells.size < 2) Unit
                        else if (parity || openOf(feature) != null) Unit
                        else drawShape(grid, feature, cell, origin, palette)
                    }
                    is LabelFeature -> feature.cell?.let { address ->
                        runCatching { grid.indexOf(address) }.getOrNull()?.let { index ->
                            drawLabel(feature.text, center(index), cell * 0.28f, palette.adaptBoardClue(parseHex(feature.color ?: "#24312C"), BoardClueRole.Stroke))
                        }
                    }
                    is RawFeature -> feature.polylines().forEach { line ->
                        drawPolyline(line.mapNotNull { runCatching { grid.indexOf(it) }.getOrNull() }, cell, ::center, palette.adaptBoardClue(Color(0xFF9AA0A6), BoardClueRole.Fill), bulb = false)
                    }
                    else -> Unit
                }
            }
            for (feature in loaded.puzzle.features) {
                val open = openOf(feature) ?: continue
                val index = runCatching { grid.indexOf(open.second) }.getOrNull() ?: continue
                if (!visible(index)) continue
                drawOpenCircle(center(index), cell, open.first, palette)
            }
            }

            for (feature in loaded.puzzle.features) {
                if (feature is OutsideFeature && !FogCover.outsideFogged(feature, loaded.puzzle.fog, grid.rows, grid.cols)) {
                    drawOutside(feature, grid.rows, grid.cols, cell, origin)
                }
            }
            if (hasFog) {
                for (index in 0 until grid.cellCount) {
                    if (visible(index)) continue
                    drawRect(FogShade, topLeft(index), Size(cell, cell))
                }
            }
            for (feature in loaded.puzzle.features) {
                if (feature !is ArrowFeature) continue
                drawArrow(
                    feature.bulb.mapNotNull { runCatching { grid.indexOf(it) }.getOrNull() },
                    feature.lines.map { line -> line.mapNotNull { runCatching { grid.indexOf(it) }.getOrNull() } },
                    cell,
                    ::center,
                    arrowInk(feature.color, palette),
                    heads = true,
                    visible = ::visible,
                    ownBulb = false,
                )
            }

            val regionOf = grid.regionOf
            for (row in 0 until grid.rows) {
                for (col in 0 until grid.cols) {
                    val index = grid.index(row, col)
                    val x = origin.x + col * cell
                    val y = origin.y + row * cell
                    fun thick(neighbor: Int?): Boolean = neighbor == null || regionOf[index] != regionOf[neighbor] || regionOf[index] < 0 && neighbor < 0
                    val left = if (col == 0) null else index - 1
                    val right = if (col == grid.cols - 1) null else index + 1
                    val up = if (row == 0) null else index - grid.cols
                    val down = if (row == grid.rows - 1) null else index + grid.cols
                    drawEdge(x, y, x, y + cell, thick(up).let { false }, thick(left))
                    drawEdge(x, y, x + cell, y, false, thick(up))
                    if (col == grid.cols - 1) drawEdge(x + cell, y, x + cell, y + cell, false, thick(right))
                    if (row == grid.rows - 1) drawEdge(x, y + cell, x + cell, y + cell, false, thick(down))
                }
            }

            val glyphs = Glyphs()
            val conflictCells = conflicts.map { grid.index(it) }.toSet()
            fun ring(index: Int, color: Color, width: Float) {
                val tl = topLeft(index)
                val inset = width / 2f
                drawRect(
                    color,
                    Offset(tl.x + inset, tl.y + inset),
                    Size((cell - width).coerceAtLeast(1f), (cell - width).coerceAtLeast(1f)),
                    style = Stroke(width),
                )
            }
            val ringWidth = (cell * 0.07f).coerceAtLeast(2.5f)
            fun hue(onPaper: Color, onFog: Color, index: Int) =
                if (visible(index)) onPaper else onFog
            for (index in selected) {
                ring(index, hue(palette.selectRing, palette.selectRingOnFog, index), ringWidth)
            }
            for (index in conflictCells) {
                if (index in selected) continue
                ring(index, hue(palette.conflictRing, palette.conflictRingOnFog, index), ringWidth * 0.7f)
            }
            for (index in sameDigits) {
                if (index in selected || index in conflictCells) continue
                ring(index, hue(palette.sameRing, palette.sameRingOnFog, index), ringWidth * 0.55f)
            }
            for (index in centerMatches) {
                if (index in selected || index in conflictCells || index in sameDigits) continue
                ring(index, hue(palette.centerMarksRing, palette.centerMarksRingOnFog, index), ringWidth * 0.5f)
            }
            for (index in peers) {
                if (visible(index) || index in selected || index in conflictCells || index in sameDigits || index in centerMatches) continue
                ring(index, palette.peerRingOnFog, ringWidth * 0.45f)
            }
            play.colors.forEachIndexed { index, color ->
                if (color == null) return@forEachIndexed
                // A given that fog has uncovered shows only its digit; a colour painted while
                // it was fogged comes back if the fog does.
                if (visible(index) && loaded.isGiven(index) && loaded.puzzle.startingColors[grid.cellOf(index).toAddress()] != color) return@forEachIndexed
                val at = topLeft(index)
                drawCircle(parseHex(color), cell * 0.12f, Offset(at.x + cell * 0.82f, at.y + cell * 0.18f))
            }
            val ruledCenters = loaded.ruledOutCenterDigits(board)
            val ruledLetters = play.ruledOutLetters(loaded)
            for (index in 0 until grid.cellCount) {
                val seen = visible(index)
                val given = loaded.isGiven(index)
                // A given still under fog draws whatever the player put there, like any other
                // fogged cell, so the fog does not give the hidden given away.
                val hiddenGiven = given && !seen
                val value = if (hiddenGiven) play.fogGivenDigit(index) else play.values[index]
                val letter = play.letters.getOrNull(index) ?: EMPTY
                val at = center(index)
                val background = ground(index)
                if (value != EMPTY) {
                    val asGiven = given && !hiddenGiven
                    val inkArgb = if (asGiven) palette.givenArgb(background, !seen) else palette.enteredArgb(background, !seen)
                    val label = value.toString()
                    val pop = if (index == replayPopCell) (0.55f + 0.45f * replayPulse.coerceIn(0f, 1f)) else 1f
                    glyphs.draw(this, label, at.x, at.y + cell * 0.18f, cell * 0.55f * pop, inkArgb, GlyphAlign.Center, asGiven, false, 0, label.length)
                } else if (letter != EMPTY) {
                    val inkArgb = palette.enteredArgb(background, !seen)
                    val label = letterLabel(letter)
                    glyphs.draw(this, label, at.x, at.y + cell * 0.18f, cell * 0.55f, inkArgb, GlyphAlign.Center, false, false, 0, label.length)
                } else {
                    drawMarks(
                        play.cornerMarks[index],
                        play.centerMarks[index],
                        topLeft(index),
                        cell,
                        palette.markArgb(background, !seen),
                        conflictInk = palette.conflictMarkArgb(background, !seen),
                        ruledCenterDigits = ruledCenters[index],
                        avoidCage = index in cageLabels,
                    )
                    drawMarks(
                        play.letterCorners.getOrNull(index).orEmpty(),
                        play.letterCenters.getOrNull(index).orEmpty(),
                        topLeft(index),
                        cell,
                        palette.markArgb(background, !seen),
                        conflictInk = palette.conflictMarkArgb(background, !seen),
                        ruledCenterDigits = ruledLetters.getOrElse(index) { emptySet() },
                        avoidCage = index in cageLabels,
                        label = ::letterLabel,
                    )
                }
            }
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawPill(
    start: Plane,
    end: Plane,
    radius: Float,
    color: Color,
    stroke: Float,
) {
    val axis = end - start
    val length = axis.length().coerceAtLeast(0.001f)
    val forwardX = axis.x / length
    val forwardY = axis.y / length
    val sideX = -forwardY
    val sideY = forwardX
    val path = Path()
    path.moveTo(start.x - sideX * radius, start.y - sideY * radius)
    path.lineTo(end.x - sideX * radius, end.y - sideY * radius)
    val forwardDegrees = (kotlin.math.atan2(forwardY.toDouble(), forwardX.toDouble()) * 180.0 / kotlin.math.PI).toFloat()
    path.arcTo(
        Rect(end.x - radius, end.y - radius, end.x + radius, end.y + radius),
        forwardDegrees - 90f,
        180f,
        false,
    )
    path.lineTo(start.x + sideX * radius, start.y + sideY * radius)
    path.arcTo(
        Rect(start.x - radius, start.y - radius, start.x + radius, start.y + radius),
        forwardDegrees + 90f,
        180f,
        false,
    )
    path.close()
    if (stroke <= 0f) drawPath(path, color) else drawPath(path, color, style = Stroke(width = stroke))
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawEdge(x1: Float, y1: Float, x2: Float, y2: Float, unused: Boolean, thick: Boolean) {
    val edgeColor = if (thick) activePaletteState.gridThick else activePaletteState.gridThin
    drawLine(edgeColor, Offset(x1, y1), Offset(x2, y2), strokeWidth = if (thick) 4f else 1.2f)
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawArrow(
    bulb: List<Int>,
    shafts: List<List<Int>>,
    cell: Float,
    center: (Int) -> Offset,
    color: Color,
    heads: Boolean,
    visible: (Int) -> Boolean = { true },
    ownBulb: Boolean = true,
) {
    if (bulb.isEmpty()) return
    val radius = cell * ArrowPill.RADIUS_CELLS
    val stroke = (cell * 0.045f).coerceAtLeast(1.6f)
    val bulbCenters = bulb.map { center(it) }.map { Plane(it.x, it.y) }
    val pill = ArrowPill.centerLine(bulbCenters, cell)
    if (!heads && ownBulb) {
        if (pill != null) {
            drawPill(pill.first, pill.second, radius, color, stroke)
        } else {
            bulb.forEach { index ->
                drawCircle(color, radius, center(index), style = Stroke(width = stroke))
            }
        }
    }
    for (shaft in shafts) {
        if (shaft.isEmpty()) continue
        val points = if (pill != null) {
            val anchor = ArrowPill.shaftAnchor(bulbCenters, Plane(center(shaft.first()).x, center(shaft.first()).y), cell)
            val start = anchor?.let { Offset(it.x, it.y) } ?: center(shaft.first())
            listOf(start) + shaft.map(center)
        } else {
            arrowPoints(bulb, shaft, center, radius)
        }
        if (points.size < 2) continue
        val showHead = arrowHeadVisible(shaft, visible)
        if (!heads) {
            val path = Path()
            path.moveTo(points[0].x, points[0].y)
            val lastLine = if (showHead) points.lastIndex else points.size
            for (index in 1 until lastLine) path.lineTo(points[index].x, points[index].y)
            if (showHead) {
                val neck = arrowNeck(points, cell)
                path.lineTo(neck.x, neck.y)
            }
            drawPath(path, color, style = Stroke(width = stroke, cap = StrokeCap.Round))
        } else if (showHead) {
            drawArrowHead(points, cell, color)
        }
    }
}

private fun arrowPoints(
    bulb: List<Int>,
    shaft: List<Int>,
    center: (Int) -> Offset,
    radius: Float,
): List<Offset> {
    val first = center(shaft.first())
    val originIndex = bulb.minBy { index ->
        val at = center(index)
        val dx = at.x - first.x
        val dy = at.y - first.y
        dx * dx + dy * dy
    }
    val bulbCenter = center(originIndex)
    val toFirst = Offset(first.x - bulbCenter.x, first.y - bulbCenter.y)
    val dist = toFirst.getDistance()
    val start = if (dist > radius + 0.5f) {
        Offset(
            bulbCenter.x + toFirst.x / dist * radius,
            bulbCenter.y + toFirst.y / dist * radius,
        )
    } else {
        first
    }
    val points = ArrayList<Offset>(shaft.size + 1)
    points += start
    shaft.forEach { points += center(it) }
    return points
}

private fun arrowNeck(points: List<Offset>, cell: Float): Offset {
    val head = cell * 0.34f
    val tip = points.last()
    val prev = points[points.lastIndex - 1]
    val back = Offset(tip.x - prev.x, tip.y - prev.y)
    val length = back.getDistance().coerceAtLeast(0.001f)
    return Offset(tip.x - back.x / length * head, tip.y - back.y / length * head)
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawArrowHead(points: List<Offset>, cell: Float, color: Color) {
    val head = cell * 0.34f
    val tip = points.last()
    val neck = arrowNeck(points, cell)
    val back = Offset(tip.x - neck.x, tip.y - neck.y)
    val length = back.getDistance().coerceAtLeast(0.001f)
    val side = Offset(-back.y / length, back.x / length) * (head * 0.62f)
    val arrowHead = Path()
    arrowHead.moveTo(tip.x, tip.y)
    arrowHead.lineTo(neck.x + side.x, neck.y + side.y)
    arrowHead.lineTo(neck.x - side.x, neck.y - side.y)
    arrowHead.close()
    drawPath(arrowHead, color)
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawInequalityChevron(
    mid: Offset,
    col: Int,
    row: Int,
    cell: Float,
    color: Color,
) {
    val alongX = col.toFloat()
    val alongY = row.toFloat()
    val sideX = -alongY
    val sideY = alongX
    val reach = cell * 0.16f
    val wing = cell * 0.11f
    val tip = Offset(mid.x + alongX * reach, mid.y + alongY * reach)
    val open = Offset(mid.x - alongX * reach, mid.y - alongY * reach)
    val width = cell * 0.05f
    drawLine(color, Offset(open.x + sideX * wing, open.y + sideY * wing), tip, strokeWidth = width, cap = StrokeCap.Round)
    drawLine(color, Offset(open.x - sideX * wing, open.y - sideY * wing), tip, strokeWidth = width, cap = StrokeCap.Round)
}

private fun defaultLineColor(style: String): String = when (style) {
    "zipper" -> "#4A5560"
    "nabner" -> "#B5683A"
    "parity-line" -> "#C45B8A"
    else -> "#8D99AE"
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawPolyline(
    indexes: List<Int>,
    cell: Float,
    center: (Int) -> Offset,
    color: Color,
    bulb: Boolean,
    zipper: Boolean = false,
) {
    if (indexes.size < 2) return
    val path = Path()
    val points = indexes.map(center)
    points.forEachIndexed { i, point ->
        if (i == 0) path.moveTo(point.x, point.y) else path.lineTo(point.x, point.y)
    }
    drawPath(path, color, style = Stroke(if (zipper) cell * 0.055f else cell * 0.16f, cap = StrokeCap.Round))
    if (bulb) drawCircle(color, cell * 0.22f, points.first())
    if (!zipper) return
    val tooth = cell * 0.12f
    for (i in 0 until points.lastIndex) {
        val start = points[i]
        val end = points[i + 1]
        val dx = end.x - start.x
        val dy = end.y - start.y
        val length = kotlin.math.hypot(dx.toDouble(), dy.toDouble()).toFloat().coerceAtLeast(0.001f)
        val across = Offset(-dy / length, dx / length)
        val mid = Offset((start.x + end.x) / 2f, (start.y + end.y) / 2f)
        val side = if (i % 2 == 0) 1f else -1f
        drawLine(
            color,
            mid,
            Offset(mid.x + across.x * tooth * side, mid.y + across.y * tooth * side),
            strokeWidth = cell * 0.045f,
            cap = StrokeCap.Round,
        )
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawShape(
    grid: dev.connie.sudoku.grid.Grid,
    feature: dev.connie.sudoku.model.ShapeFeature,
    cell: Float,
    origin: Offset,
    palette: AppPalette,
) {
    val indexes = feature.cells.mapNotNull { runCatching { grid.indexOf(it) }.getOrNull() }
    if (indexes.isEmpty()) return
    if (feature.kind == "circle" && indexes.size > 1) {
        val centers = indexes.map { index ->
            val at = grid.cellOf(index)
            Plane(origin.x + (at.col + 0.5f) * cell, origin.y + (at.row + 0.5f) * cell)
        }
        val pill = ArrowPill.centerLine(centers, cell)
        if (pill != null) {
            val fill = palette.adaptBoardClue(parseHex(feature.fill ?: "#00000000"), BoardClueRole.Fill)
            val stroke = palette.adaptBoardClue(parseHex(feature.stroke ?: "#5C6B64"), BoardClueRole.Stroke)
            val radius = cell * ArrowPill.RADIUS_CELLS
            if (fill.alpha > 0.01f) drawPill(pill.first, pill.second, radius, fill, 0f)
            drawPill(pill.first, pill.second, radius, stroke, (cell * 0.045f).coerceAtLeast(1.6f))
            feature.text?.let { text ->
                val mid = Plane((pill.first.x + pill.second.x) / 2f, (pill.first.y + pill.second.y) / 2f)
                drawLabel(text, Offset(mid.x, mid.y), cell * 0.28f, stroke)
            }
            return
        }
    }
    val rows = indexes.map { grid.cellOf(it).row }
    val cols = indexes.map { grid.cellOf(it).col }
    val left = origin.x + cols.min() * cell + cell * 0.08f
    val top = origin.y + rows.min() * cell + cell * 0.08f
    val width = (cols.max() - cols.min() + 1) * cell - cell * 0.16f
    val height = (rows.max() - rows.min() + 1) * cell - cell * 0.16f
    val fill = palette.adaptBoardClue(parseHex(feature.fill ?: "#00000000"), BoardClueRole.Fill)
    val stroke = palette.adaptBoardClue(parseHex(feature.stroke ?: "#5C6B64"), BoardClueRole.Stroke)
    val circle = feature.kind == "circle"
    if (fill.alpha > 0.01f) {
        if (circle) drawOval(fill, Offset(left, top), Size(width, height))
        else drawRect(fill, Offset(left, top), Size(width, height))
    }
    if (circle) drawOval(stroke, Offset(left, top), Size(width, height), style = Stroke(cell * 0.045f))
    else drawRect(stroke, Offset(left, top), Size(width, height), style = Stroke(cell * 0.045f))
    feature.text?.let { text ->
        drawLabel(text, Offset(left + width / 2f, top + height / 2f), cell * 0.28f, stroke)
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawCage(
    grid: dev.connie.sudoku.grid.Grid,
    cells: List<String>,
    cell: Float,
    origin: Offset,
    clue: String?,
    ink: Color,
) {
    val indexes = cells.mapNotNull { runCatching { grid.indexOf(it) }.getOrNull() }.toSet()
    if (indexes.isEmpty()) return
    val inset = cell * 0.08f
    for (index in indexes) {
        val at = grid.cellOf(index)
        val x = origin.x + at.col * cell
        val y = origin.y + at.row * cell
        fun border(dr: Int, dc: Int): Boolean {
            val r = at.row + dr
            val c = at.col + dc
            if (!grid.inGrid(r, c)) return true
            return grid.index(r, c) !in indexes
        }
        if (border(0, -1)) drawLine(ink, Offset(x + inset, y + inset), Offset(x + inset, y + cell - inset), 2f)
        if (border(0, 1)) drawLine(ink, Offset(x + cell - inset, y + inset), Offset(x + cell - inset, y + cell - inset), 2f)
        if (border(-1, 0)) drawLine(ink, Offset(x + inset, y + inset), Offset(x + cell - inset, y + inset), 2f)
        if (border(1, 0)) drawLine(ink, Offset(x + inset, y + cell - inset), Offset(x + cell - inset, y + cell - inset), 2f)
    }
    if (clue != null) {
        val first = indexes.minBy { grid.cellOf(it).row * grid.cols + grid.cellOf(it).col }
        val at = grid.cellOf(first)
        drawLabel(clue, Offset(origin.x + at.col * cell + cell * 0.22f, origin.y + at.row * cell + cell * 0.22f), cell * 0.22f, ink)
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawOutside(
    feature: OutsideFeature,
    rows: Int,
    cols: Int,
    cell: Float,
    origin: Offset,
) {
    val along = when (feature.side) {
        "top", "bottom" -> feature.index
        else -> feature.index
    }
    val point = when (feature.side) {
        "top" -> Offset(origin.x + (along + 0.5f) * cell, origin.y - cell * 0.35f)
        "bottom" -> Offset(origin.x + (along + 0.5f) * cell, origin.y + rows * cell + cell * 0.35f)
        "left" -> Offset(origin.x - cell * 0.4f, origin.y + (along + 0.5f) * cell)
        else -> Offset(origin.x + cols * cell + cell * 0.4f, origin.y + (along + 0.5f) * cell)
    }
    if (feature.kind == "little-killer") {
        val placed = LittleKillerLayout.place(
            side = feature.side,
            index = feature.index,
            direction = feature.direction ?: "DR",
            text = feature.text,
            rows = rows,
            cols = cols,
            cell = cell,
            originX = origin.x,
            originY = origin.y,
            canvasWidth = size.width,
            canvasHeight = size.height,
            start = feature.start,
        )
        drawLittleKillerArrow(placed.tailX, placed.tailY, placed.tipX, placed.tipY, cell)
        drawBoldLabel(feature.text, Offset(placed.numberX, placed.numberY), placed.textSize, GridInk)
        return
    }
    drawLabel(feature.text, point, cell * 0.28f, GridInk)
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawMarks(
    corners: List<Int>,
    centers: List<Int>,
    topLeft: Offset,
    cell: Float,
    ink: Int,
    conflictInk: Int,
    ruledCenterDigits: Set<Int>,
    avoidCage: Boolean,
    label: (Int) -> String = Int::toString,
) {
    val glyphs = Glyphs()
    if (corners.isNotEmpty()) {
        val conflicted = conflictingPencilDigits(corners, ruledCenterDigits)
        val markSize = cell * CORNER_MARK_RATIO
        placeCornerMarks(corners, avoidCage).forEach { placed ->
            val x = topLeft.x + cell * placed.slot.x
            val y = topLeft.y + cell * placed.slot.y
            val text = label(placed.digit)
            val color = if (placed.digit in conflicted) conflictInk else ink
            glyphs.draw(this, text, x, glyphs.baseline(y, markSize, false), markSize, color, GlyphAlign.Center, false, false, 0, text.length)
        }
    }
    if (centers.isNotEmpty()) {
        val layout = layoutCenterMarks(
            centers.joinToString("") { label(it) },
            cell,
            { text, size -> glyphs.measure(text, size, false, false, 0, text.length) },
            maxWidth = centerBand(cell).first,
            maxBlock = centerBand(cell).second,
        )
        val lineHeight = layout.textSize * 1.15f
        val blockTop = topLeft.y + (cell - lineHeight * layout.lines.size) / 2f
        layout.lines.forEachIndexed { index, line ->
            val centerY = blockTop + lineHeight * index + lineHeight / 2f
            drawCenterLine(
                line,
                ruledCenterDigits,
                ink,
                conflictInk,
                topLeft.x + cell / 2f,
                glyphs.baseline(centerY, layout.textSize, false),
                layout.textSize,
                glyphs,
            )
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawCenterLine(
    line: String,
    ruled: Set<Int>,
    normal: Int,
    conflict: Int,
    centerX: Float,
    baselineY: Float,
    sizePx: Float,
    glyphs: Glyphs,
) {
    val conflicted = line.any { char -> markedDigit(char)?.let { it in ruled } == true }
    if (!conflicted) {
        glyphs.draw(this, line, centerX, baselineY, sizePx, normal, GlyphAlign.Center, false, false, 0, line.length)
        return
    }
    val widths = FloatArray(line.length) { glyphs.measure(line, sizePx, false, false, it, it + 1) }
    var x = centerX - widths.sum() / 2f
    for (index in line.indices) {
        val digit = markedDigit(line[index])
        val color = if (digit != null && digit in ruled) conflict else normal
        glyphs.draw(this, line, x, baselineY, sizePx, color, GlyphAlign.Left, false, false, index, index + 1)
        x += widths[index]
    }
}

private fun letterLabel(digit: Int): String = ('A' + digit - 1).toString()

private fun markedDigit(char: Char): Int? = when {
    char.isDigit() -> char.digitToIntOrNull()
    char in 'A'..'I' -> char - 'A' + 1
    else -> null
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawOpenCircle(at: Offset, cell: Float, mark: dev.connie.sudoku.draw.OpenCircle, palette: AppPalette) {
    val radius = cell * mark.diameter / 2f
    drawCircle(Paper, radius, at)
    drawCircle(palette.adaptBoardClue(parseHex(mark.outline), BoardClueRole.Stroke), radius, at, style = Stroke((cell * 0.045f).coerceAtLeast(1.6f)))
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawFilledMark(mark: FilledMark, at: Offset, cell: Float, palette: AppPalette) {
    val color = palette.adaptBoardClue(parseHex(mark.color), BoardClueRole.Fill)
    if (mark.shape == MarkShape.Circle) {
        drawCircle(color, cell * mark.sizeRatio / 2f, at)
    } else {
        val side = cell * mark.sizeRatio
        drawRect(color, Offset(at.x - side / 2f, at.y - side / 2f), Size(side, side))
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawLittleKillerArrow(
    tailX: Float,
    tailY: Float,
    tipX: Float,
    tipY: Float,
    cell: Float,
) {
    val alongX = tipX - tailX
    val alongY = tipY - tailY
    val length = kotlin.math.hypot(alongX.toDouble(), alongY.toDouble()).toFloat().coerceAtLeast(0.001f)
    val ux = alongX / length
    val uy = alongY / length
    val head = cell * LittleKillerLayout.HEAD
    val wing = cell * LittleKillerLayout.WING
    val baseX = tipX - ux * head
    val baseY = tipY - uy * head
    drawLine(
        GridInk,
        Offset(tailX, tailY),
        Offset(baseX, baseY),
        strokeWidth = cell * LittleKillerLayout.STROKE,
        cap = StrokeCap.Round,
    )
    val path = Path().apply {
        moveTo(tipX, tipY)
        lineTo(baseX - uy * wing, baseY + ux * wing)
        lineTo(baseX + uy * wing, baseY - ux * wing)
        close()
    }
    drawPath(path, GridInk)
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawBoldLabel(text: String, at: Offset, size: Float, color: Color) {
    if (text.isEmpty()) return
    val glyphs = Glyphs()
    val measured = glyphs.measure(text, size, false, true, 0, text.length)
    val halfWidth = measured / 2f
    val halfHeight = glyphs.halfHeight(size, true)
    val (x, y) = LittleKillerLayout.clamp(at.x, at.y, halfWidth, halfHeight, this.size.width, this.size.height)
    glyphs.draw(this, text, x, glyphs.baseline(y, size, true), size, color.packedArgb(), GlyphAlign.Center, false, true, 0, text.length)
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawLabel(text: String, at: Offset, size: Float, color: Color) {
    val glyphs = Glyphs()
    glyphs.draw(this, text, at.x, at.y + size * 0.3f, size, color.packedArgb(), GlyphAlign.Center, false, false, 0, text.length)
}

internal data class Metrics(val cell: Float, val origin: Offset)

internal fun metrics(
    width: Float,
    height: Float,
    rows: Int,
    cols: Int,
    margins: dev.connie.sudoku.draw.SideMargins,
): Metrics {
    val frame = boardFrame(width, height, rows, cols, margins.left, margins.right, margins.top, margins.bottom)
    return Metrics(frame.cell, Offset(frame.originX, frame.originY))
}

private fun arrowInk(hex: String?, palette: AppPalette): Color {
    val base = Readable.graphic(Srgb.parse(hex ?: "#6B7280"), palette.boardGround).compose()
    return palette.adaptBoardClue(base, BoardClueRole.Stroke)
}

private fun cageInk(
    feature: CageFeature,
    grid: dev.connie.sudoku.grid.Grid,
    ground: (Int) -> Srgb,
    palette: AppPalette,
): Color {
    if (palette.boardClueMode != BoardClueMode.Original) {
        return palette.adaptBoardClue(palette.clueStroke, BoardClueRole.Stroke)
    }
    if (palette.theme.isDark) return palette.gridInk.copy(alpha = 0.85f)
    if (palette.isMonochromeBoard) return palette.gridInk.copy(alpha = 0.85f)
    val label = feature.cells.mapNotNull { runCatching { grid.indexOf(it) }.getOrNull() }.minOrNull()
    val background = if (label == null) palette.boardGround else ground(label)
    return Readable.ink(background, Srgb.parse(feature.color ?: "#24312C"), Readable.SMALL_TEXT).compose()
}

private fun Srgb.compose(): Color = Color(red / 255f, green / 255f, blue / 255f)

private fun Srgb.wash(alpha: Int): Color = Color(red / 255f, green / 255f, blue / 255f, alpha / 255f)

private fun Srgb.argb(): Int = packRgb(red, green, blue)

/** Puzzle notes and load warnings: the original brown on Solarized Light, the theme's error ink elsewhere. */
@Composable
private fun noteInk(): Color =
    if (LocalAppPalette.current.theme == AppTheme.SOLARIZED_LIGHT) Color(0xFF8C4A32) else LocalAppPalette.current.errorText

private fun loadErrorInk(): Color =
    if (activePaletteState.theme == AppTheme.SOLARIZED_LIGHT) Color(0xFF9C3B2E) else activePaletteState.errorText

private fun parseHex(hex: String): Color = parseHexColor(hex)

private fun variantSummary(tags: Set<String>): String = when {
    tags.isEmpty() -> "All"
    tags.size <= 2 -> tags.sorted().joinToString(", ")
    else -> "${tags.size} selected"
}

private enum class ProgressFilter(val label: String) {
    All("All"),
    InProgress("In progress"),
    NotStarted("Not started"),
    Completed("Solved"),
    ;

    fun matches(status: ProgressStatus): Boolean = when (this) {
        All -> true
        InProgress -> status == ProgressStatus.InProgress
        Completed -> status == ProgressStatus.Completed
        NotStarted -> status == ProgressStatus.NotStarted
    }
}

package dev.connie.sudoku.progress

import dev.connie.sudoku.engine.LoadedPuzzle
import dev.connie.sudoku.engine.load
import dev.connie.sudoku.io.PuzzleJson
import dev.connie.sudoku.model.ConstraintSpec
import dev.connie.sudoku.model.EMPTY
import dev.connie.sudoku.model.Puzzle
import dev.connie.sudoku.platform.sha256
import dev.connie.sudoku.state.PlayState
import dev.connie.sudoku.state.visibleFog
import kotlinx.serialization.Serializable

/**
 * Local solve progress for one puzzle body. [contentHash] is part of the file
 * name so a republished puzzle cannot reopen a session from different givens,
 * rules, fog, or solution.
 */
@Serializable
data class SavedProgress(
    val puzzleId: String,
    val contentHash: String,
    val completed: Boolean = false,
    val inProgress: Boolean = false,
    val state: PlayState,
    /** Struck killer-cage combinations, keyed by the cage's sorted cells. Not progress. */
    val cageStrikes: Map<String, List<String>> = emptyMap(),
    /** Local civil date (YYYY-MM-DD) when the puzzle was first completed, or null for legacy/unsolved. */
    val solvedDate: String? = null,
)

enum class ProgressStatus {
    NotStarted,
    InProgress,
    Completed,
}

/**
 * One line for the play-screen clock. Under an hour every value is `mm:ss`,
 * so 9:59 and 10:00 are the same width. An hour or more is `h:mm:ss`.
 */
fun formatElapsed(millis: Long): String {
    val total = millis.coerceAtLeast(0) / 1000
    val seconds = (total % 60).toInt()
    val minutes = ((total / 60) % 60).toInt()
    val hours = total / 3600
    val mm = minutes.toString().padStart(2, '0')
    val ss = seconds.toString().padStart(2, '0')
    return if (hours > 0) "$hours:$mm:$ss" else "$mm:$ss"
}

/** What the catalog list needs from a saved session: the sticky state, and the clock if one was stored. */
data class ProgressGlance(
    val status: ProgressStatus,
    val elapsedMillis: Long = 0,
    val solvedDate: String? = null,
)

/**
 * One saved session, keyed by puzzle id, so the list can show progress without
 * opening every puzzle file. [contentHash] is the body the session was saved against.
 */
data class ProgressNote(
    val puzzleId: String,
    val contentHash: String,
    val status: ProgressStatus,
    val elapsedMillis: Long,
    val solvedDate: String? = null,
) {
    val glance: ProgressGlance get() = ProgressGlance(status, elapsedMillis, solvedDate)
}

/**
 * The mark the list should show after this board is saved. A cleared board that
 * was never completed drops out of the index. [alreadyCompleted] keeps a solved
 * puzzle solved after the board is restarted.
 */
fun progressNote(
    puzzle: Puzzle,
    state: PlayState,
    solvedNow: Boolean,
    alreadyCompleted: Boolean,
    nowEpochMillis: Long,
    solvedDate: String? = null,
): ProgressNote? {
    val completed = solvedNow || alreadyCompleted
    val inProgress = !completed && state.hasWork(puzzle)
    if (!completed && !inProgress) return null
    val status = if (completed) ProgressStatus.Completed else ProgressStatus.InProgress
    return ProgressNote(
        puzzle.id,
        puzzle.contentHash(),
        status,
        state.displayedElapsed(nowEpochMillis),
        if (completed) solvedDate else null,
    )
}

/** Replace or drop one puzzle in a list index. Other puzzles stay as they were. */
fun Map<String, ProgressNote>.withProgress(id: String, note: ProgressNote?): Map<String, ProgressNote> =
    if (note == null) this - id else this + (id to note)

/**
 * The list mark for [note] against the body currently cached for that id.
 * A missing body hash means this process has not decoded that puzzle yet, so the
 * saved note is kept. A different hash means the body changed and the session
 * does not apply, the same as reading a progress file for another puzzle body.
 *
 * A hash remembered when the file was downloaded has to be repaired first
 * ([repairCachedBodyHashes]). Left stale, it reports a solved puzzle as not
 * started even though the saved grid still matches the file.
 */
fun shownProgress(note: ProgressNote?, bodyHash: String?): ProgressGlance {
    if (note == null || (bodyHash != null && note.contentHash != bodyHash)) {
        return ProgressGlance(ProgressStatus.NotStarted)
    }
    return note.glance
}

/**
 * Bump when the canonical form in [Puzzle.contentHash] changes. Catalog caches
 * written by an older form keep the previous hash until startup repairs them.
 * Omitted on old mirrors, which read as 0.
 */
const val CONTENT_HASH_VERSION = 1

/** What [repairCachedBodyHashes] decided. [retarget] still needs the session file moved. */
data class CachedHashRepair(
    val hashes: Map<String, String>,
    val notes: Map<String, ProgressNote>,
    /** Puzzle id to the content hash its session file is still stored under. */
    val retarget: Map<String, String> = emptyMap(),
    /** Puzzle id to an older content hash whose session may migrate if compatible with the new body. */
    val migrate: Map<String, String> = emptyMap(),
)

/**
 * The catalog remembers a content hash so the list does not open every puzzle.
 * That memory goes stale when [Puzzle.contentHash] changes and the file is not
 * downloaded again: a session saved under the new hash looks like a different
 * body, and the list shows the puzzle as not started while its grid is still saved.
 *
 * [currentHash] reads the puzzle file. It is called only when [migrate] is set
 * or the cached hash already disagrees with the session. A file that matches
 * the session refreshes the cache. A file that matches the cache, with a session
 * from some other hash, drops that session. A cache that still matches the
 * session while the file hashes differently is left for [CachedHashRepair.retarget].
 */
fun repairCachedBodyHashes(
    notes: Map<String, ProgressNote>,
    cachedHashes: Map<String, String>,
    migrate: Boolean,
    currentHash: (String) -> String?,
): CachedHashRepair {
    val hashes = HashMap(cachedHashes)
    val kept = LinkedHashMap<String, ProgressNote>()
    val retarget = LinkedHashMap<String, String>()
    val candidates = LinkedHashMap<String, String>()
    var hashChanged = false
    for ((id, note) in notes) {
        val cached = cachedHashes[id]
        if (cached == null || (!migrate && cached == note.contentHash)) {
            kept[id] = note
            continue
        }
        val fresh = currentHash(id)
        if (fresh == null) {
            kept[id] = note
            continue
        }
        if (fresh == note.contentHash) {
            if (cached != fresh) {
                hashes[id] = fresh
                hashChanged = true
            }
            kept[id] = note
            continue
        }
        if (cached == note.contentHash) {
            retarget[id] = note.contentHash
            kept[id] = note
            continue
        }
        if (cached != fresh) {
            hashes[id] = fresh
            hashChanged = true
        }
        candidates[id] = note.contentHash
    }
    return CachedHashRepair(
        hashes = if (hashChanged) hashes else cachedHashes,
        notes = kept,
        retarget = retarget,
        migrate = candidates,
    )
}

/** The list line for a saved file, or null when the file records no session. */
fun SavedProgress.listNote(nowEpochMillis: Long): ProgressNote? {
    val status = when {
        completed -> ProgressStatus.Completed
        state.hasLetterEntry() || inProgress -> ProgressStatus.InProgress
        else -> return null
    }
    return ProgressNote(
        puzzleId,
        contentHash,
        status,
        state.displayedElapsed(nowEpochMillis),
        if (completed) solvedDate else null,
    )
}

/**
 * The same session stored against [puzzle]'s current content hash.
 * Null when [fromHash] is not this file, or it is already the current hash.
 */
fun SavedProgress.retargeted(puzzle: Puzzle, fromHash: String): SavedProgress? {
    if (puzzleId != puzzle.id || contentHash != fromHash || state.puzzleId != puzzle.id) return null
    val current = puzzle.contentHash()
    if (fromHash == current) return null
    return copy(contentHash = current)
}

/**
 * Migrates a saved session onto [puzzle]'s current content hash when the puzzle
 * body changed (for example, updated fog triggers) without changing the solution.
 * Returns null when already current, when [puzzle] has no solution, or when any
 * placed digit or given disagrees with [puzzle]'s solution. Recomputes fog
 * visibility so any newly added triggers reveal their cells immediately.
 */
fun SavedProgress.migratedTo(puzzle: Puzzle): SavedProgress? {
    if (puzzleId != puzzle.id || state.puzzleId != puzzle.id) return null
    val current = puzzle.contentHash()
    if (contentHash == current) return null
    val solution = puzzle.solution ?: return null
    val loaded = puzzle.load()
    val count = loaded.grid.cellCount
    if (solution.size != count || state.values.size != count) return null
    val newValues = state.values.toMutableList()
    for ((address, digit) in puzzle.givens) {
        val index = runCatching { loaded.grid.indexOf(address) }.getOrNull() ?: return null
        if (solution[index] != digit) return null
        val existing = newValues[index]
        if (existing != EMPTY && existing != digit) return null
        newValues[index] = digit
    }
    for (i in 0 until count) {
        val placed = newValues[i]
        if (placed != EMPTY && placed != solution[i]) return null
    }
    val newRevealed = visibleFog(puzzle, loaded.grid, newValues)
    return copy(
        contentHash = current,
        state = state.copy(
            values = newValues,
            revealed = newRevealed,
        ),
    )
}

/** The note that still belongs to a body that was just decoded or downloaded. */
fun noteForBody(note: ProgressNote?, bodyHash: String): ProgressNote? =
    note?.takeIf { it.contentHash == bodyHash }

/**
 * SHA-256 of the fields that define the solve, not the title or rules prose.
 * Bump [CONTENT_HASH_VERSION] when this canonical form changes.
 */
fun Puzzle.contentHash(): String {
    val canonical = buildString {
        append(rows).append('x').append(cols).append('\n')
        append(digits.joinToString(",")).append('\n')
        append(boxRows ?: "").append('x').append(boxCols ?: "").append('\n')
        append(regions.orEmpty().joinToString(";") { it.joinToString(",") }).append('\n')
        append(givens.entries.sortedBy { it.key }.joinToString(";") { "${it.key}=${it.value}" }).append('\n')
        append(solution?.joinToString(",") ?: "").append('\n')
        append(fog?.lights?.sorted()?.joinToString(",") ?: "").append('\n')
        fog?.triggers.orEmpty().forEach { trigger ->
            append(trigger.cells.joinToString(",")).append('>').append(trigger.reveal.joinToString(","))
            if (trigger.requiresReveal) append(">revealed")
            append('\n')
        }
        val outsideFog = fog?.outsideCovered.orEmpty()
        if (outsideFog.isNotEmpty()) append(outsideFog.sorted().joinToString(",")).append('\n')
        constraints.forEach { append(PuzzleJson.json.encodeToString(ConstraintSpec.serializer(), it)).append('\n') }
    }
    val digest = sha256(canonical.encodeToByteArray())
    return digest.joinToString("") { byte ->
        val value = byte.toInt() and 0xff
        val hex = "0123456789abcdef"
        "${hex[value ushr 4]}${hex[value and 0xf]}"
    }
}

/**
 * A puzzle with a solution is complete when every cell matches it, including cells
 * the solution leaves empty. Without a solution, every cell must be filled and the
 * rules must accept the grid.
 *
 * An empty conflict list is not a win. [dev.connie.sudoku.engine.LoadedPuzzle.validate]
 * stays quiet while an unfinished grid is still legal, so a screen that only paints
 * conflicts will not notice that the puzzle is solved.
 */
fun PlayState.isSolved(loaded: LoadedPuzzle): Boolean {
    if (values.size != loaded.grid.cellCount) return false
    val solution = loaded.puzzle.solution
    if (solution != null && solution.size == values.size) {
        return values.indices.all { values[it] == solution[it] }
    }
    if (values.any { it == EMPTY }) return false
    return loaded.validate(valueArray()).isEmpty()
}

/**
 * Freeze the on-screen elapsed time and clear the anchor so time the app spends
 * closed is not counted. [PlayState.timerRunning] is kept so a resume can continue.
 */
fun PlayState.frozenForStorage(nowEpochMillis: Long): PlayState = copy(
    elapsedMillis = displayedElapsed(nowEpochMillis),
    timerAnchorEpochMillis = null,
)

/**
 * The snapshot written when the puzzle screen leaves, including when the app is
 * only backgrounded. Elapsed time is baked and the anchor is cleared.
 * [resumeWhenForeground] keeps the clock marked running after the on-screen timer
 * has been paused, so a process killed in the background still resumes, and the
 * time in between is not counted.
 */
fun PlayState.storedSession(nowEpochMillis: Long, resumeWhenForeground: Boolean = false): PlayState {
    val frozen = frozenForStorage(nowEpochMillis)
    return if (resumeWhenForeground) frozen.copy(timerRunning = true) else frozen
}

/** Continue a timer that was running when the session was saved. */
fun PlayState.resumeClock(nowEpochMillis: Long): PlayState =
    if (timerRunning) copy(timerAnchorEpochMillis = nowEpochMillis) else this

/**
 * The board shown when a puzzle opens. A saved clock that was running continues
 * from [nowEpochMillis]. A clock the player paused stays paused. A puzzle with
 * no session starts at zero with the clock running.
 */
fun openedPlay(puzzle: Puzzle, saved: PlayState?, nowEpochMillis: Long): PlayState =
    saved?.resumeClock(nowEpochMillis) ?: PlayState.start(puzzle, nowEpochMillis)

/**
 * True when the board has a player entry: a digit, corner mark, centre mark,
 * cell colour, placed letter, or letter pencil mark, beyond the puzzle's givens
 * and starting marks. Letters mark the puzzle started the same way a pencil mark
 * does. They are not part of the solution, so [isSolved] ignores them. The clock,
 * undo history, and fog reveals do not count.
 */
fun PlayState.hasWork(puzzle: Puzzle): Boolean {
    val fresh = PlayState.start(puzzle)
    return values != fresh.values ||
        cornerMarks != fresh.cornerMarks ||
        centerMarks != fresh.centerMarks ||
        colors != fresh.colors ||
        fogDigits.any { it != EMPTY } ||
        hasLetterEntry()
}

/**
 * A placed letter or a letter pencil mark. The puzzle never starts with these,
 * so a saved session can be recognised without the puzzle body.
 */
fun PlayState.hasLetterEntry(): Boolean =
    letters.any { it != EMPTY } ||
        letterCorners.any { it.isNotEmpty() } ||
        letterCenters.any { it.isNotEmpty() }

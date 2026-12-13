package dev.connie.sudoku.progress

import dev.connie.sudoku.engine.LoadedPuzzle
import dev.connie.sudoku.io.PuzzleJson
import dev.connie.sudoku.model.ConstraintSpec
import dev.connie.sudoku.model.EMPTY
import dev.connie.sudoku.model.Puzzle
import dev.connie.sudoku.state.PlayState
import kotlinx.serialization.Serializable
import java.io.File
import java.security.MessageDigest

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
    return if (hours > 0) {
        "%d:%02d:%02d".format(hours, minutes, seconds)
    } else {
        "%02d:%02d".format(minutes, seconds)
    }
}

/** What the catalog list needs from a saved session: the sticky state, and the clock if one was stored. */
data class ProgressGlance(
    val status: ProgressStatus,
    val elapsedMillis: Long = 0,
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
) {
    val glance: ProgressGlance get() = ProgressGlance(status, elapsedMillis)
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
): ProgressNote? {
    val completed = solvedNow || alreadyCompleted
    val inProgress = !completed && state.hasWork(puzzle)
    if (!completed && !inProgress) return null
    val status = if (completed) ProgressStatus.Completed else ProgressStatus.InProgress
    return ProgressNote(puzzle.id, puzzle.contentHash(), status, state.displayedElapsed(nowEpochMillis))
}

/** Replace or drop one puzzle in a list index. Other puzzles stay as they were. */
fun Map<String, ProgressNote>.withProgress(id: String, note: ProgressNote?): Map<String, ProgressNote> =
    if (note == null) this - id else this + (id to note)

/**
 * The list mark for [note] against the body currently cached for that id.
 * A missing body hash means this process has not decoded that puzzle yet, so the
 * saved note is kept. A different hash means the body changed and the session
 * does not apply, the same as reading a progress file for another puzzle body.
 */
fun shownProgress(note: ProgressNote?, bodyHash: String?): ProgressGlance {
    if (note == null || (bodyHash != null && note.contentHash != bodyHash)) {
        return ProgressGlance(ProgressStatus.NotStarted)
    }
    return note.glance
}

/** The note that still belongs to a body that was just decoded or downloaded. */
fun noteForBody(note: ProgressNote?, bodyHash: String): ProgressNote? =
    note?.takeIf { it.contentHash == bodyHash }

/** SHA-256 of the fields that define the solve, not the title or rules prose. */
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
    val digest = MessageDigest.getInstance("SHA-256").digest(canonical.toByteArray(Charsets.UTF_8))
    return digest.joinToString("") { "%02x".format(it) }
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

object ProgressFiles {
    fun status(directory: File, puzzle: Puzzle): ProgressStatus = glance(directory, puzzle).status

    fun glance(directory: File, puzzle: Puzzle, nowEpochMillis: Long = System.currentTimeMillis()): ProgressGlance {
        val saved = read(directory, puzzle) ?: return ProgressGlance(ProgressStatus.NotStarted)
        val status = when {
            saved.completed -> ProgressStatus.Completed
            saved.state.hasWork(puzzle) -> ProgressStatus.InProgress
            else -> ProgressStatus.NotStarted
        }
        return ProgressGlance(status, saved.state.displayedElapsed(nowEpochMillis))
    }

    fun read(directory: File, puzzle: Puzzle): SavedProgress? {
        val file = fileFor(directory, puzzle)
        if (!file.isFile) return null
        val saved = runCatching {
            PuzzleJson.json.decodeFromString(SavedProgress.serializer(), file.readText())
        }.getOrNull() ?: return null
        if (saved.puzzleId != puzzle.id || saved.contentHash != puzzle.contentHash()) return null
        if (saved.state.puzzleId != puzzle.id) return null
        return saved
    }

    /**
     * Writes the session. Completion sticks for this content hash: finishing once
     * keeps the puzzle completed even if the board is later cleared.
     */
    fun write(
        directory: File,
        puzzle: Puzzle,
        state: PlayState,
        solvedNow: Boolean,
        cageStrikes: Map<String, List<String>>? = null,
    ) {
        val hash = puzzle.contentHash()
        val previous = read(directory, puzzle)
        val completed = solvedNow || previous?.completed == true
        val inProgress = !completed && state.hasWork(puzzle)
        val labeled = state.hasLetterEntry()
        val strikes = (cageStrikes ?: previous?.cageStrikes ?: emptyMap())
            .mapValues { (_, combos) -> combos.distinct() }
            .filterValues { it.isNotEmpty() }
        if (!completed && !inProgress && !labeled && strikes.isEmpty()) {
            fileFor(directory, puzzle).delete()
            return
        }
        val saved = SavedProgress(
            puzzleId = puzzle.id,
            contentHash = hash,
            completed = completed,
            inProgress = inProgress,
            state = state.copy(puzzleId = puzzle.id),
            cageStrikes = strikes,
        )
        directory.mkdirs()
        fileFor(directory, puzzle).writeText(PuzzleJson.json.encodeToString(SavedProgress.serializer(), saved) + "\n")
    }

    /**
     * Every saved session, one entry per puzzle id. When several files share an id,
     * the newest file wins. Built from the progress directory alone.
     */
    fun readIndex(directory: File, nowEpochMillis: Long): Map<String, ProgressNote> {
        if (!directory.isDirectory) return emptyMap()
        val best = HashMap<String, Pair<Long, ProgressNote>>()
        for (file in directory.listFiles().orEmpty()) {
            if (!file.isFile) continue
            val saved = runCatching {
                PuzzleJson.json.decodeFromString(SavedProgress.serializer(), file.readText())
            }.getOrNull() ?: continue
            val status = when {
                saved.completed -> ProgressStatus.Completed
                saved.state.hasLetterEntry() || saved.inProgress -> ProgressStatus.InProgress
                else -> continue
            }
            val note = ProgressNote(
                saved.puzzleId,
                saved.contentHash,
                status,
                saved.state.displayedElapsed(nowEpochMillis),
            )
            val previous = best[saved.puzzleId]
            if (previous == null || file.lastModified() >= previous.first) {
                best[saved.puzzleId] = file.lastModified() to note
            }
        }
        return best.mapValues { it.value.second }
    }

    /** Puzzle ids named by saved sessions. Used to keep an in-progress puzzle that the index no longer lists. */
    fun ids(directory: File): Set<String> {
        if (!directory.isDirectory) return emptySet()
        return directory.listFiles().orEmpty().mapNotNull { file ->
            if (!file.isFile) return@mapNotNull null
            runCatching { PuzzleJson.json.decodeFromString(SavedProgress.serializer(), file.readText()).puzzleId }
                .getOrNull()
        }.toSet()
    }

    fun restart(directory: File, puzzle: Puzzle, fresh: PlayState): PlayState {
        write(
            directory,
            puzzle,
            fresh.frozenForStorage(fresh.timerAnchorEpochMillis ?: 0L),
            solvedNow = false,
            cageStrikes = emptyMap(),
        )
        return fresh
    }

    private fun fileFor(directory: File, puzzle: Puzzle): File {
        val safeId = puzzle.id.replace(Regex("[^A-Za-z0-9._-]"), "_")
        return File(directory, "${safeId}__${puzzle.contentHash()}.json")
    }
}

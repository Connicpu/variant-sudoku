package dev.connie.sudoku.progress

import dev.connie.sudoku.io.PuzzleJson
import dev.connie.sudoku.model.Puzzle
import dev.connie.sudoku.state.PlayState
import java.io.File

object ProgressFiles {
    fun status(directory: File, puzzle: Puzzle): ProgressStatus = glance(directory, puzzle).status

    fun glance(directory: File, puzzle: Puzzle, nowEpochMillis: Long = System.currentTimeMillis()): ProgressGlance {
        val saved = read(directory, puzzle) ?: return ProgressGlance(ProgressStatus.NotStarted)
        val status = when {
            saved.completed -> ProgressStatus.Completed
            saved.state.hasWork(puzzle) -> ProgressStatus.InProgress
            else -> ProgressStatus.NotStarted
        }
        return ProgressGlance(
            status,
            saved.state.displayedElapsed(nowEpochMillis),
            if (saved.completed) saved.solvedDate else null,
        )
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
        solvedDate: String? = null,
    ) {
        val hash = puzzle.contentHash()
        val previous = read(directory, puzzle)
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
            fileFor(directory, puzzle).delete()
            return
        }
        val saved = SavedProgress(
            puzzleId = puzzle.id,
            contentHash = hash,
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
            val note = saved.listNote(nowEpochMillis) ?: continue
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

    /**
     * Moves the session stored under [fromHash] onto [puzzle]'s current content hash.
     * A session already stored for the current hash is left in place.
     */
    fun retarget(directory: File, puzzle: Puzzle, fromHash: String, nowEpochMillis: Long): ProgressNote? {
        val current = fileFor(directory, puzzle)
        if (current.isFile) return null
        val source = named(directory, puzzle.id, fromHash)
        if (!source.isFile) return null
        val saved = runCatching {
            PuzzleJson.json.decodeFromString(SavedProgress.serializer(), source.readText())
        }.getOrNull() ?: return null
        val moved = saved.retargeted(puzzle, fromHash) ?: return null
        directory.mkdirs()
        current.writeText(PuzzleJson.json.encodeToString(SavedProgress.serializer(), moved) + "\n")
        if (source != current) source.delete()
        return moved.listNote(nowEpochMillis)
    }

    /**
     * Migrates a compatible saved session for [puzzle] onto its current content hash.
     * When [fromHash] is given, only that session file is checked; otherwise the newest
     * session file for [puzzle]'s id is tried. Returns the current or migrated session,
     * or null when no compatible session exists.
     */
    fun migrate(directory: File, puzzle: Puzzle, fromHash: String? = null): SavedProgress? {
        read(directory, puzzle)?.let { return it }
        val candidates = if (fromHash != null) {
            listOf(named(directory, puzzle.id, fromHash)).filter { it.isFile }
        } else {
            if (!directory.isDirectory) {
                emptyList()
            } else {
                val prefix = sessionPrefix(puzzle.id)
                directory.listFiles().orEmpty()
                    .filter { it.isFile && it.name.startsWith(prefix) && it.name.endsWith(".json") }
                    .sortedByDescending { it.lastModified() }
            }
        }
        val current = fileFor(directory, puzzle)
        for (source in candidates) {
            val saved = runCatching {
                PuzzleJson.json.decodeFromString(SavedProgress.serializer(), source.readText())
            }.getOrNull() ?: continue
            if (fromHash != null && saved.contentHash != fromHash) continue
            val moved = saved.migratedTo(puzzle) ?: continue
            directory.mkdirs()
            current.writeText(PuzzleJson.json.encodeToString(SavedProgress.serializer(), moved) + "\n")
            if (source != current) source.delete()
            return moved
        }
        return null
    }

    /** Deletes session files for [puzzle] other than the one for its current content hash. */
    fun discardStaleSessions(directory: File, puzzle: Puzzle) {
        if (!directory.isDirectory) return
        val keepFile = fileFor(directory, puzzle)
        if (!keepFile.isFile) return
        val keep = keepFile.name
        val prefix = sessionPrefix(puzzle.id)
        for (file in directory.listFiles().orEmpty()) {
            if (file.isFile && file.name.startsWith(prefix) && file.name != keep) file.delete()
        }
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

    /** Raw filename -> contents snapshot of all files in [directory]. */
    fun snapshotFiles(directory: File): Map<String, String> {
        if (!directory.isDirectory) return emptyMap()
        val out = LinkedHashMap<String, String>()
        for (file in directory.listFiles().orEmpty().sortedBy { it.name }) {
            if (file.isFile) {
                out[file.name] = file.readText()
            }
        }
        return out
    }

    /** Writes a single raw progress file into [directory], rejecting path separators or traversal. */
    fun writeRawFile(directory: File, fileName: String, contents: String) {
        require(
            fileName.isNotEmpty() &&
                fileName == fileName.trim() &&
                fileName != "." &&
                !fileName.contains('/') &&
                !fileName.contains('\\') &&
                !fileName.contains("..") &&
                !fileName.contains('\u0000'),
        ) { "Invalid progress filename: $fileName" }
        directory.mkdirs()
        val target = File(directory, fileName)
        require(target.canonicalFile.parentFile == directory.canonicalFile) {
            "Progress filename escapes directory: $fileName"
        }
        target.writeText(contents)
    }

    private fun fileFor(directory: File, puzzle: Puzzle): File =
        named(directory, puzzle.id, puzzle.contentHash())

    private fun named(directory: File, puzzleId: String, hash: String): File =
        File(directory, "${sessionPrefix(puzzleId)}$hash.json")

    private fun sessionPrefix(puzzleId: String): String {
        val safeId = puzzleId.replace(Regex("[^A-Za-z0-9._-]"), "_")
        return "${safeId}__"
    }
}

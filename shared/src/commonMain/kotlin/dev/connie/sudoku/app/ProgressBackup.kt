package dev.connie.sudoku.app

import dev.connie.sudoku.io.PuzzleJson
import dev.connie.sudoku.progress.SavedProgress
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

/** Version written by new exports: compact JSON with structured [ProgressBackupPayload.entries]. */
const val PROGRESS_BACKUP_VERSION = 2

/** Version written by 0.12.5: pretty JSON whose [ProgressBackupPayload.files] are escaped file contents. */
const val PROGRESS_BACKUP_LEGACY_VERSION = 1

@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class ProgressBackupPayload(
    @EncodeDefault(EncodeDefault.Mode.ALWAYS)
    val version: Int = PROGRESS_BACKUP_VERSION,
    val exportedAt: String = "",
    /** Legacy (version 1) entries: filename -> raw saved-progress JSON text. */
    val files: Map<String, String> = emptyMap(),
    /** Version 2 entries: filename -> saved progress. */
    val entries: Map<String, SavedProgress> = emptyMap(),
    val theme: String? = null,
)

data class ProgressExport(
    val fileCount: Int,
    val json: String,
)

data class ProgressImportSummary(
    val importedCount: Int,
    val solvedCount: Int,
    val inProgressCount: Int,
    val skippedCount: Int,
    val restoredTheme: AppTheme?,
)

sealed interface ProgressImportResult {
    data class Success(val summary: ProgressImportSummary) : ProgressImportResult
    data class Failure(val message: String) : ProgressImportResult
}

/** Drops the undo/redo history, which is not needed to restore a board. */
private fun SavedProgress.withoutHistory(): SavedProgress =
    if (state.undo.isEmpty() && state.redo.isEmpty()) {
        this
    } else {
        copy(state = state.copy(undo = emptyList(), redo = emptyList()))
    }

object ProgressBackup {
    private val backupJson = Json {
        prettyPrint = false
        // Omit empty defaults (e.g. empty undo/redo lists, the unused legacy `files` map).
        encodeDefaults = false
        explicitNulls = false
        ignoreUnknownKeys = true
    }

    fun isValidFilename(name: String): Boolean =
        name.isNotEmpty() &&
            name == name.trim() &&
            name != "." &&
            !name.contains('/') &&
            !name.contains('\\') &&
            !name.contains("..") &&
            !name.contains('\u0000')

    /**
     * Exports every saved session as a compact version 2 backup. Undo/redo history is
     * stripped from every entry (solved or in progress), so the backup stays small.
     * Files that are not saved progress are left out.
     */
    fun export(
        store: ProgressStore,
        theme: AppTheme?,
        exportedAt: String = isoTimestampNow(),
    ): ProgressExport {
        val entries = LinkedHashMap<String, SavedProgress>()
        for ((fileName, raw) in store.snapshotFiles().entries.sortedBy { it.key }) {
            if (!isValidFilename(fileName)) continue
            val saved = runCatching {
                PuzzleJson.json.decodeFromString(SavedProgress.serializer(), raw)
            }.getOrNull() ?: continue
            entries[fileName] = saved.withoutHistory()
        }
        val payload = ProgressBackupPayload(
            version = PROGRESS_BACKUP_VERSION,
            exportedAt = exportedAt,
            files = emptyMap(),
            entries = entries,
            theme = theme?.key,
        )
        val encoded = backupJson.encodeToString(ProgressBackupPayload.serializer(), payload) + "\n"
        return ProgressExport(fileCount = entries.size, json = encoded)
    }

    private data class PendingEntry(val fileName: String, val saved: SavedProgress, val raw: String?)

    /**
     * Imports a version 1 backup (`files`: filename -> escaped JSON text, as written by
     * 0.12.5) or a version 2 backup (`entries`: filename -> saved progress). Completed
     * entries are stored without their undo/redo history.
     */
    fun import(jsonText: String, store: ProgressStore): ProgressImportResult {
        val root = try {
            backupJson.parseToJsonElement(jsonText) as? JsonObject
        } catch (_: Exception) {
            null
        } ?: return ProgressImportResult.Failure("Not a valid progress backup file.")
        val payload = try {
            backupJson.decodeFromJsonElement(ProgressBackupPayload.serializer(), root)
        } catch (_: Exception) {
            return ProgressImportResult.Failure("Not a valid progress backup file.")
        }
        val version = payload.version
        if (version != PROGRESS_BACKUP_LEGACY_VERSION && version != PROGRESS_BACKUP_VERSION) {
            return ProgressImportResult.Failure("Unsupported backup version ($version).")
        }
        // A version 2 file that only carries legacy `files` (or a version 1 file that
        // carries `entries`) is still read from whichever map is present.
        val useEntries = if (version == PROGRESS_BACKUP_VERSION) {
            "entries" in root || "files" !in root
        } else {
            "files" !in root && "entries" in root
        }

        val pending = ArrayList<PendingEntry>()
        if (useEntries) {
            for ((fileName, saved) in payload.entries) {
                if (!isValidFilename(fileName)) {
                    return ProgressImportResult.Failure("Invalid filename in backup.")
                }
                pending += PendingEntry(fileName, saved, raw = null)
            }
        } else {
            for ((fileName, rawContent) in payload.files) {
                if (!isValidFilename(fileName)) {
                    return ProgressImportResult.Failure("Invalid filename in backup.")
                }
                val saved = try {
                    PuzzleJson.json.decodeFromString(SavedProgress.serializer(), rawContent)
                } catch (_: Exception) {
                    return ProgressImportResult.Failure("Corrupted progress entry in backup.")
                }
                pending += PendingEntry(fileName, saved, raw = rawContent)
            }
        }

        val existingSolvedIds = store.snapshotFiles().values.mapNotNull { raw ->
            runCatching { PuzzleJson.json.decodeFromString(SavedProgress.serializer(), raw) }
                .getOrNull()
                ?.takeIf { it.completed }
                ?.puzzleId
        }.toSet()

        var importedCount = 0
        var solvedCount = 0
        var inProgressCount = 0
        var skippedCount = 0

        for ((fileName, saved, raw) in pending) {
            if (saved.puzzleId in existingSolvedIds && !saved.completed) {
                skippedCount++
                continue
            }
            val contents = when {
                saved.completed -> {
                    val stripped = saved.withoutHistory()
                    if (raw != null && stripped === saved) {
                        raw
                    } else {
                        PuzzleJson.json.encodeToString(SavedProgress.serializer(), stripped) + "\n"
                    }
                }
                raw != null -> raw
                else -> PuzzleJson.json.encodeToString(SavedProgress.serializer(), saved) + "\n"
            }
            store.writeRawFile(fileName, contents)
            importedCount++
            if (saved.completed) {
                solvedCount++
            } else if (saved.inProgress) {
                inProgressCount++
            }
        }

        val restoredTheme = payload.theme?.let { key ->
            AppTheme.entries.firstOrNull { it.key == key }
        }

        return ProgressImportResult.Success(
            ProgressImportSummary(
                importedCount = importedCount,
                solvedCount = solvedCount,
                inProgressCount = inProgressCount,
                skippedCount = skippedCount,
                restoredTheme = restoredTheme,
            ),
        )
    }

    fun formatExportStatus(fileCount: Int): String = when (fileCount) {
        1 -> "Exported 1 puzzle"
        else -> "Exported $fileCount puzzles"
    }

    fun formatImportStatus(summary: ProgressImportSummary): String {
        if (summary.importedCount == 0 && summary.skippedCount == 0) {
            return "No puzzles in backup"
        }
        val base = when {
            summary.solvedCount > 0 || summary.inProgressCount > 0 ->
                "Imported ${summary.solvedCount} solved, ${summary.inProgressCount} in progress"
            summary.importedCount == 1 -> "Imported 1 puzzle"
            summary.importedCount > 1 -> "Imported ${summary.importedCount} puzzles"
            else -> "No puzzles changed"
        }
        return if (summary.skippedCount > 0) {
            "$base (${summary.skippedCount} already solved kept)"
        } else {
            base
        }
    }
}

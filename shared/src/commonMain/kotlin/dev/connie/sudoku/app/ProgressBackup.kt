package dev.connie.sudoku.app

import dev.connie.sudoku.io.PuzzleJson
import dev.connie.sudoku.progress.SavedProgress
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

const val PROGRESS_BACKUP_VERSION = 1

@Serializable
data class ProgressBackupPayload(
    val version: Int = PROGRESS_BACKUP_VERSION,
    val exportedAt: String = "",
    val files: Map<String, String> = emptyMap(),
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

object ProgressBackup {
    private val backupJson = Json {
        prettyPrint = true
        encodeDefaults = true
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

    fun export(
        store: ProgressStore,
        theme: AppTheme?,
        exportedAt: String = isoTimestampNow(),
    ): ProgressExport {
        val snapshot = store.snapshotFiles()
            .filterKeys(::isValidFilename)
            .toSortedMap()
        val payload = ProgressBackupPayload(
            version = PROGRESS_BACKUP_VERSION,
            exportedAt = exportedAt,
            files = snapshot,
            theme = theme?.key,
        )
        val encoded = backupJson.encodeToString(ProgressBackupPayload.serializer(), payload) + "\n"
        return ProgressExport(fileCount = snapshot.size, json = encoded)
    }

    fun import(jsonText: String, store: ProgressStore): ProgressImportResult {
        val payload = try {
            backupJson.decodeFromString(ProgressBackupPayload.serializer(), jsonText)
        } catch (_: Exception) {
            return ProgressImportResult.Failure("Not a valid progress backup file.")
        }
        if (payload.version != PROGRESS_BACKUP_VERSION) {
            return ProgressImportResult.Failure("Unsupported backup version (${payload.version}).")
        }

        val validated = ArrayList<Triple<String, String, SavedProgress>>(payload.files.size)
        for ((fileName, rawContent) in payload.files) {
            if (!isValidFilename(fileName)) {
                return ProgressImportResult.Failure("Invalid filename in backup.")
            }
            val saved = try {
                PuzzleJson.json.decodeFromString(SavedProgress.serializer(), rawContent)
            } catch (_: Exception) {
                return ProgressImportResult.Failure("Corrupted progress entry in backup.")
            }
            validated += Triple(fileName, rawContent, saved)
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

        for ((fileName, rawContent, saved) in validated) {
            if (saved.puzzleId in existingSolvedIds && !saved.completed) {
                skippedCount++
                continue
            }
            store.writeRawFile(fileName, rawContent)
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

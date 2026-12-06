package dev.connie.sudoku.catalog

import dev.connie.sudoku.model.Puzzle
import dev.connie.sudoku.progress.contentHash
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicReference

/**
 * Decoded puzzles and the ids known to be on disk. Safe to read from the UI
 * thread and update from a download. [peek] and [cachedIds] never touch a file.
 * A body's [contentHash] is computed when it is remembered, then reused.
 */
class PuzzleMemory {
    private val decoded = ConcurrentHashMap<String, Puzzle>()
    private val hashes = ConcurrentHashMap<String, String>()
    private val onDiskIds = AtomicReference<Set<String>>(emptySet())

    fun peek(id: String): Puzzle? = decoded[id]

    fun bodyHash(id: String): String? = hashes[id]

    fun hashes(): Map<String, String> = hashes.toMap()

    fun cachedIds(): Set<String> = onDiskIds.get()

    /**
     * Remembers [puzzle] and returns the hash of the body now stored.
     * [onDisk] is set for a file in the catalog cache, not for a bundled sample.
     */
    fun remember(puzzle: Puzzle, onDisk: Boolean = false): String {
        val hash = puzzle.contentHash()
        decoded[puzzle.id] = puzzle
        hashes[puzzle.id] = hash
        if (onDisk) {
            onDiskIds.updateAndGet { current -> if (puzzle.id in current) current else current + puzzle.id }
        }
        return hash
    }

    /** Ids found by a directory listing. Does not drop an id remembered since the listing started. */
    fun publishIds(ids: Set<String>) {
        onDiskIds.updateAndGet { current -> current + ids }
    }

    /** Hashes saved with puzzle files. A hash already computed from a body wins. */
    fun restoreHashes(saved: Map<String, String>) {
        for ((id, hash) in saved) hashes.putIfAbsent(id, hash)
    }

    fun dropDownloaded(keep: Set<String>) {
        decoded.keys.removeIf { it !in keep }
        hashes.keys.removeIf { it !in keep }
        onDiskIds.set(emptySet())
    }
}

package dev.connie.sudoku.catalog

import dev.connie.sudoku.model.Puzzle
import dev.connie.sudoku.platform.Gate
import dev.connie.sudoku.progress.contentHash

/**
 * Decoded puzzles and the ids known to be on disk. Safe to read from the UI
 * thread and update from a download. [peek] and [cachedIds] never touch a file.
 * A body's [contentHash] is computed when it is remembered, then reused.
 */
class PuzzleMemory {
    private val gate = Gate()
    private val decoded = HashMap<String, Puzzle>()
    private val hashes = HashMap<String, String>()
    private var onDiskIds: Set<String> = emptySet()

    fun peek(id: String): Puzzle? = gate.withLock { decoded[id] }

    fun bodyHash(id: String): String? = gate.withLock { hashes[id] }

    fun hashes(): Map<String, String> = gate.withLock { hashes.toMap() }

    fun cachedIds(): Set<String> = gate.withLock { onDiskIds }

    /**
     * Remembers [puzzle] and returns the hash of the body now stored.
     * [onDisk] is set for a file in the catalog cache, not for a bundled sample.
     */
    fun remember(puzzle: Puzzle, onDisk: Boolean = false): String = gate.withLock {
        val hash = puzzle.contentHash()
        decoded[puzzle.id] = puzzle
        hashes[puzzle.id] = hash
        if (onDisk && puzzle.id !in onDiskIds) onDiskIds = onDiskIds + puzzle.id
        hash
    }

    /** Ids found by a directory listing. Does not drop an id remembered since the listing started. */
    fun publishIds(ids: Set<String>) {
        gate.withLock {
            onDiskIds = onDiskIds + ids
        }
    }

    /** Hashes saved with puzzle files. A hash already computed from a body wins. */
    fun restoreHashes(saved: Map<String, String>) {
        gate.withLock {
            for ((id, hash) in saved) {
                if (id !in hashes) hashes[id] = hash
            }
        }
    }

    /** Replaces cached hashes after a repair. Unlike [restoreHashes], these values win. */
    fun correctHashes(saved: Map<String, String>) {
        if (saved.isEmpty()) return
        gate.withLock {
            for ((id, hash) in saved) hashes[id] = hash
        }
    }

    fun dropDownloaded(keep: Set<String>) {
        gate.withLock {
            decoded.keys.retainAll(keep)
            hashes.keys.retainAll(keep)
            onDiskIds = emptySet()
        }
    }
}

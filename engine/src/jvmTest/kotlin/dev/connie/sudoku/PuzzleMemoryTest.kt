package dev.connie.sudoku

import dev.connie.sudoku.catalog.PuzzleMemory
import dev.connie.sudoku.progress.contentHash
import dev.connie.sudoku.samples.SamplePuzzles
import org.junit.jupiter.api.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PuzzleMemoryTest {
    @Test
    fun rememberAndPeekStayConsistentAcrossThreads() {
        val memory = PuzzleMemory()
        val puzzles = SamplePuzzles.all
        val start = CountDownLatch(1)
        val pool = Executors.newFixedThreadPool(puzzles.size * 2)
        val errors = java.util.Collections.synchronizedList(mutableListOf<Throwable>())
        try {
            val tasks = puzzles.flatMap { puzzle ->
                listOf(
                    Runnable {
                        start.await()
                        memory.remember(puzzle)
                    },
                    Runnable {
                        start.await()
                        repeat(20) {
                            memory.peek(puzzle.id)?.let { seen ->
                                if (seen.id != puzzle.id) error("saw ${seen.id}")
                            }
                            memory.cachedIds()
                        }
                    },
                )
            }
            tasks.forEach { task ->
                pool.execute {
                    try {
                        task.run()
                    } catch (error: Throwable) {
                        errors += error
                    }
                }
            }
            start.countDown()
        } finally {
            pool.shutdown()
            assertTrue(pool.awaitTermination(10, java.util.concurrent.TimeUnit.SECONDS))
        }
        assertTrue(errors.isEmpty(), errors.joinToString("\n"))
        puzzles.forEach { puzzle ->
            assertEquals(puzzle.id, memory.peek(puzzle.id)?.id)
            assertEquals(puzzle.contentHash(), memory.bodyHash(puzzle.id))
        }
        assertTrue(memory.cachedIds().isEmpty())
    }

    @Test
    fun replacingADownloadedBodyKeepsTheIdAndPublishesTheNewHash() {
        val memory = PuzzleMemory()
        val original = SamplePuzzles.byId("classic-4")
        val first = memory.remember(original, onDisk = true)
        val updated = original.copy(givens = original.givens + ("r2c1" to 3))
        val second = memory.remember(updated, onDisk = true)
        assertTrue(first != second)
        assertEquals(updated.contentHash(), second)
        assertEquals(second, memory.bodyHash(original.id))
        assertEquals(updated.givens["r2c1"], memory.peek(original.id)?.givens?.get("r2c1"))
        assertTrue(original.id in memory.cachedIds())
        assertNull(memory.peek("missing"))
    }

    @Test
    fun aDirectoryListingDoesNotEraseAnIdRememberedAlongsideIt() {
        val memory = PuzzleMemory()
        val puzzle = SamplePuzzles.byId("thermo-4")
        memory.publishIds(setOf("already"))
        memory.remember(puzzle, onDisk = true)
        memory.publishIds(setOf("listed"))
        assertTrue("already" in memory.cachedIds())
        assertTrue("listed" in memory.cachedIds())
        assertTrue(puzzle.id in memory.cachedIds())
        memory.dropDownloaded(keep = setOf(puzzle.id))
        assertEquals(puzzle.id, memory.peek(puzzle.id)?.id)
        assertTrue(memory.cachedIds().isEmpty())
    }

    @Test
    fun correctHashesReplacesARestoredHash() {
        val memory = PuzzleMemory()
        val puzzle = SamplePuzzles.byId("classic-4")
        memory.restoreHashes(mapOf(puzzle.id to "stale"))
        assertEquals("stale", memory.bodyHash(puzzle.id))
        memory.restoreHashes(mapOf(puzzle.id to "ignored"))
        assertEquals("stale", memory.bodyHash(puzzle.id))
        memory.correctHashes(mapOf(puzzle.id to "repaired"))
        assertEquals("repaired", memory.bodyHash(puzzle.id))
        memory.remember(puzzle)
        assertEquals(puzzle.contentHash(), memory.bodyHash(puzzle.id))
    }
}

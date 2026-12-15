package dev.connie.sudoku

import dev.connie.sudoku.catalog.CatalogEntry
import dev.connie.sudoku.catalog.planCatalogSync
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CatalogSyncTest {
    @Test
    fun nothingStoredNeedsEveryListedPuzzle() {
        val plan = planCatalogSync(
            remote = listOf(entry("a"), entry("b"), entry("c")),
            syncedIds = emptySet(),
            presentIds = emptySet(),
            bodies = emptyMap(),
        )
        assertEquals(0, plan.downloaded)
        assertEquals(3, plan.total)
        assertEquals(listOf("a", "b", "c"), plan.pending.map { it.id })
        assertEquals("0 of 3 downloaded", plan.coverageLabel())
        assertNull(plan.newLabel())
        assertEquals("Download all for offline", plan.actionLabel())
    }

    @Test
    fun aFinishedCopyIsDownloadedAndAPartialCopyCanResume() {
        val remote = listOf(entry("a", "1"), entry("b", "1"), entry("c", "1"))
        val done = planCatalogSync(remote, setOf("a", "b", "c"), setOf("a", "b", "c"), mapOf("a" to "1", "b" to "1", "c" to "1"))
        assertEquals("Downloaded", done.coverageLabel())
        assertNull(done.actionLabel())
        assertTrue(done.pending.isEmpty())

        val partial = planCatalogSync(remote, setOf("a", "b", "c"), setOf("a"), mapOf("a" to "1"))
        assertEquals(1, partial.downloaded)
        assertEquals(listOf("b", "c"), partial.pending.map { it.id })
        assertEquals("1 of 3 downloaded", partial.coverageLabel())
        assertEquals("Resume", partial.actionLabel())
    }

    @Test
    fun aNewIndexIdIsAnUpdateAndAChangedTimestampIsFetchedAgain() {
        val remote = listOf(entry("a", "1"), entry("b", "2"), entry("c", "1"))
        val plan = planCatalogSync(
            remote,
            syncedIds = setOf("a", "b"),
            presentIds = setOf("a", "b"),
            bodies = mapOf("a" to "1", "b" to "1"),
        )
        assertEquals(listOf("c"), plan.newIds)
        assertEquals("1 new puzzle available", plan.newLabel())
        assertEquals(listOf("b", "c"), plan.pending.map { it.id })
        assertEquals("Update", plan.actionLabel())
        assertEquals("1 of 3 downloaded", plan.coverageLabel())
    }

    @Test
    fun anUnlistedSessionIsFetchedAndNotCountedInTheList() {
        val plan = planCatalogSync(
            remote = listOf(entry("listed")),
            syncedIds = setOf("listed"),
            presentIds = setOf("listed"),
            bodies = mapOf("listed" to ""),
            extraIds = setOf("in-progress", "../hidden", "listed"),
        )
        assertEquals(listOf("in-progress"), plan.extraIds)
        assertEquals(1, plan.total)
        assertEquals("Downloaded", plan.coverageLabel())
        assertTrue(plan.needsFetch)
        assertEquals("Update", plan.actionLabel())
        assertTrue(plan.newIds.isEmpty())
    }

    @Test
    fun bundledSamplesAndMissingSessionsAreNotRequested() {
        val listed = planCatalogSync(
            remote = listOf(entry("listed"), entry("classic-4")),
            syncedIds = setOf("listed", "classic-4"),
            presentIds = setOf("listed"),
            bodies = mapOf("listed" to ""),
            extraIds = setOf("classic-4", "gone-session"),
            bundledIds = setOf("classic-4"),
            unavailableIds = setOf("gone-session"),
        )
        assertTrue(listed.extraIds.isEmpty())
        assertTrue(listed.pending.isEmpty())
        assertEquals("Downloaded", listed.coverageLabel())
        assertEquals(false, listed.needsFetch)

        val onlyExtra = planCatalogSync(
            remote = listOf(entry("listed")),
            syncedIds = setOf("listed"),
            presentIds = setOf("listed"),
            bodies = mapOf("listed" to ""),
            extraIds = setOf("classic-4", "gone-session"),
            bundledIds = setOf("classic-4", "classic-9"),
            unavailableIds = setOf("gone-session"),
        )
        assertTrue(onlyExtra.extraIds.isEmpty())
        assertEquals("Downloaded", onlyExtra.coverageLabel())
        assertEquals(false, onlyExtra.needsFetch)
    }

    @Test
    fun aFileWithNoStampCountsAsTheCurrentIndexCopy() {
        val plan = planCatalogSync(
            remote = listOf(entry("a", "9")),
            syncedIds = emptySet(),
            presentIds = setOf("a"),
            bodies = emptyMap(),
        )
        assertEquals(1, plan.downloaded)
        assertEquals("Downloaded", plan.coverageLabel())
        assertEquals("9", plan.bodies["a"])
    }

    @Test
    fun duplicateIndexRowsCollapseToOnePuzzle() {
        val plan = planCatalogSync(
            remote = listOf(entry("a", "1"), entry("a", "2")),
            syncedIds = emptySet(),
            presentIds = setOf("a"),
            bodies = mapOf("a" to "2"),
        )
        assertEquals(1, plan.total)
        assertEquals("Downloaded", plan.coverageLabel())
    }

    private fun entry(id: String, updatedAt: String = "") = CatalogEntry(id = id, title = id, updatedAt = updatedAt)
}

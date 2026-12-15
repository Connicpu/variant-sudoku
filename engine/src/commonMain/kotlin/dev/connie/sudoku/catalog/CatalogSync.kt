package dev.connie.sudoku.catalog

/**
 * What to fetch so the phone holds the catalog index's puzzle files.
 * The list itself stays the index: [extraIds] are saved sessions whose puzzles
 * are not listed, and they are not part of [total].
 */
data class CatalogSyncPlan(
    val total: Int,
    val downloaded: Int,
    val pending: List<CatalogEntry>,
    val newIds: List<String>,
    val extraIds: List<String>,
    /** Body stamps to persist. Missing files are dropped. A file with no stamp takes the index time. */
    val bodies: Map<String, String>,
) {
    val needsFetch: Boolean get() = pending.isNotEmpty() || extraIds.isNotEmpty()

    fun coverageLabel(): String = when {
        total == 0 -> "No puzzles in the catalog"
        downloaded >= total -> "Downloaded"
        else -> "$downloaded of $total downloaded"
    }

    /** Set only after a catalog was already on the phone and the server gained puzzles. */
    fun newLabel(): String? = when (newIds.size) {
        0 -> null
        1 -> "1 new puzzle available"
        else -> "${newIds.size} new puzzles available"
    }

    /** The button for a manual download. Null when nothing is waiting. */
    fun actionLabel(): String? = when {
        !needsFetch -> null
        downloaded == 0 && newIds.isEmpty() -> "Download all for offline"
        newIds.isNotEmpty() -> "Update"
        downloaded in 1 until total -> "Resume"
        else -> "Update"
    }
}

/**
 * Compare the online index with puzzle files already stored.
 *
 * [syncedIds] is the index the phone last finished downloading. [bodies] maps a
 * stored puzzle id to the `updatedAt` it was saved with. A file whose stamp
 * differs from the index is fetched again. [extraIds] are saved sessions that
 * are not listed. Bundled sample ids and ids already known to be missing on
 * the server are left out, so they are not requested again.
 */
fun planCatalogSync(
    remote: List<CatalogEntry>,
    syncedIds: Set<String>,
    presentIds: Set<String>,
    bodies: Map<String, String>,
    extraIds: Set<String> = emptySet(),
    bundledIds: Set<String> = emptySet(),
    unavailableIds: Set<String> = emptySet(),
): CatalogSyncPlan {
    val listed = remote.groupBy { it.id }.map { (_, copies) -> copies.last() }
    val listedIds = listed.map { it.id }.toSet()
    val recorded = bodies.filterKeys { it in presentIds }.toMutableMap()
    for (entry in listed) {
        if (entry.id in bundledIds) continue
        if (entry.id in presentIds && entry.id !in recorded) recorded[entry.id] = entry.updatedAt
    }
    val pending = listed.filter { entry ->
        entry.id !in bundledIds && (entry.id !in presentIds || !bodyMatches(recorded[entry.id], entry.updatedAt))
    }
    val downloaded = listed.size - pending.size
    val baseline = when {
        syncedIds.isNotEmpty() -> syncedIds
        recorded.isNotEmpty() -> recorded.keys
        else -> emptySet()
    }
    val newIds = if (baseline.isEmpty()) emptyList() else listed.map { it.id }.filter { it !in baseline }
    val extras = extraIds
        .filter {
            isCatalogId(it) &&
                it !in listedIds &&
                it !in presentIds &&
                it !in bundledIds &&
                it !in unavailableIds
        }
        .distinct()
    return CatalogSyncPlan(
        total = listed.size,
        downloaded = downloaded,
        pending = pending,
        newIds = newIds,
        extraIds = extras,
        bodies = recorded,
    )
}

private fun bodyMatches(stamp: String?, updatedAt: String): Boolean {
    if (stamp == null) return false
    return updatedAt.isEmpty() || stamp == updatedAt
}

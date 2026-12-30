package com.meowmelody.music.domain

/**
 * Pure, unit-testable reconciliation helpers for incremental MediaStore sync.
 * Fixes the >900-track SQLite variable limit deletion bug by chunking stale IDs
 * into batches of <= 450 items.
 */
object SyncLogic {

    const val SQLITE_DELETE_CHUNK_SIZE = 450

    enum class SyncPlan {
        SKIP_UNCHANGED,
        INCREMENTAL_GENERATION,
        FULL_SCAN
    }

    /**
     * Decides whether a volume needs a full scan, an incremental generation query, or can be skipped.
     */
    fun planVolumeSync(
        forceFullRescan: Boolean,
        cachedTrackCount: Int,
        previousState: SyncVolumeState?,
        currentVersion: String,
        currentGeneration: Long
    ): SyncPlan {
        if (forceFullRescan || cachedTrackCount == 0 || previousState == null) {
            return SyncPlan.FULL_SCAN
        }
        if (previousState.mediaStoreVersion != currentVersion || previousState.mediaStoreVersion.isBlank()) {
            return SyncPlan.FULL_SCAN
        }
        if (currentGeneration == previousState.lastGeneration) {
            return SyncPlan.SKIP_UNCHANGED
        }
        return if (currentGeneration > previousState.lastGeneration) {
            SyncPlan.INCREMENTAL_GENERATION
        } else {
            // Generation rolled backwards (e.g., MediaStore reset) -> safely do full scan
            SyncPlan.FULL_SCAN
        }
    }

    /**
     * Computes IDs present in [cachedIds] that are absent from [activeMediaStoreIds].
     * Works correctly for arbitrarily large libraries (1,500+, 10,000+ tracks).
     */
    fun findStaleTrackIds(
        cachedIds: Collection<Long>,
        activeMediaStoreIds: Set<Long>
    ): List<Long> {
        if (cachedIds.isEmpty()) return emptyList()
        if (activeMediaStoreIds.isEmpty()) return cachedIds.toList()
        val stale = ArrayList<Long>()
        for (id in cachedIds) {
            if (id !in activeMediaStoreIds) {
                stale.add(id)
            }
        }
        return stale
    }

    /**
     * Splits [ids] into SQLite-safe deletion batches so `WHERE id IN (...)` never exceeds variable limits.
     */
    fun chunkIdsForDelete(
        ids: List<Long>,
        chunkSize: Int = SQLITE_DELETE_CHUNK_SIZE
    ): List<List<Long>> {
        val safeChunk = chunkSize.coerceIn(1, 900)
        if (ids.isEmpty()) return emptyList()
        return ids.chunked(safeChunk)
    }

    /**
     * Normalizes folder paths for case-insensitive exclusion matching.
     */
    fun isFolderExcluded(folderPath: String, excludedPrefixesLower: Set<String>): Boolean {
        if (excludedPrefixesLower.isEmpty()) return false
        val normalized = folderPath.trimEnd('/').lowercase()
        return excludedPrefixesLower.any { prefix ->
            normalized == prefix || normalized.startsWith("$prefix/")
        }
    }
}

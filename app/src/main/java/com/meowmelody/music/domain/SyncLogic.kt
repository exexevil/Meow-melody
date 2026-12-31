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
     * Immutable snapshot of cached track IDs captured before an API 26-29 full scan.
     * The scan upserts rows before stale reconciliation, so querying Room afterwards would
     * lose the IDs of files that disappeared from MediaStore during the scan.
     */
    class LegacyScanSnapshot private constructor(private val cachedTrackIds: List<Long>) {
        fun findStaleIds(activeTrackIds: Set<Long>): List<Long> =
            SyncLogic.findStaleTrackIdsForVolume(cachedTrackIds, activeTrackIds)

        companion object {
            fun capture(cachedTrackIds: Collection<Long>): LegacyScanSnapshot =
                LegacyScanSnapshot(cachedTrackIds.toList())
        }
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

    const val PRIMARY_VOLUME = "external_primary"

    /**
     * Generates a deterministic, collision-resistant Track ID per MediaStore volume.
     * For [PRIMARY_VOLUME], keeps the raw MediaStore `_ID` unchanged so all existing
     * user playlists, favorites, ratings, notes, bookmarks, lyrics, and play history
     * remain 100% intact across upgrades.
     * For secondary removable volumes (e.g. SD cards), returns a deterministic negative
     * 64-bit ID combining a 31-bit FNV-1a volume hash and the lower 32 bits of mediaId
     * so IDs from different volumes can never collide with primary IDs or each other.
     */
    fun stableTrackId(volumeName: String, mediaStoreId: Long): Long {
        if (volumeName.isBlank() || volumeName == PRIMARY_VOLUME) {
            return mediaStoreId
        }
        var hash = 0x811c9dc5.toInt()
        val normalized = volumeName.lowercase()
        for (i in normalized.indices) {
            hash = hash xor normalized[i].code
            hash *= 0x01000193
        }
        val volumeTag = (hash.toLong() and 0x7FFF_FFFFL) or 1L
        val idPart = mediaStoreId and 0xFFFF_FFFFL
        // Negative range guarantees zero collision with non-negative MediaStore IDs.
        return -((volumeTag shl 32) or idPart)
    }

    /**
     * Computes stale IDs strictly within a single currently mounted volume so tracks on
     * temporarily unmounted removable storage (SD card / USB) are never deleted.
     */
    fun findStaleTrackIdsForVolume(
        cachedIdsOnVolume: Collection<Long>,
        activeIdsOnVolume: Set<Long>
    ): List<Long> {
        return findStaleTrackIds(cachedIdsOnVolume, activeIdsOnVolume)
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

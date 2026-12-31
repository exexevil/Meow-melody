package com.meowmelody.music

import com.meowmelody.music.domain.SyncLogic
import com.meowmelody.music.domain.SyncVolumeState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncLogicTest {

    @Test
    fun planVolumeSyncSkipsWhenVersionAndGenerationMatch() {
        val prev = SyncVolumeState("external_primary", mediaStoreVersion = "v123", lastGeneration = 420L)
        val plan = SyncLogic.planVolumeSync(
            forceFullRescan = false,
            cachedTrackCount = 1500,
            previousState = prev,
            currentVersion = "v123",
            currentGeneration = 420L
        )
        assertEquals(SyncLogic.SyncPlan.SKIP_UNCHANGED, plan)
    }

    @Test
    fun planVolumeSyncUsesIncrementalWhenGenerationAdvances() {
        val prev = SyncVolumeState("external_primary", mediaStoreVersion = "v123", lastGeneration = 420L)
        val plan = SyncLogic.planVolumeSync(
            forceFullRescan = false,
            cachedTrackCount = 1500,
            previousState = prev,
            currentVersion = "v123",
            currentGeneration = 435L
        )
        assertEquals(SyncLogic.SyncPlan.INCREMENTAL_GENERATION, plan)
    }

    @Test
    fun planVolumeSyncFallsBackToFullScanOnVersionChangeOrForceOrEmptyCache() {
        val prev = SyncVolumeState("external_primary", mediaStoreVersion = "v123", lastGeneration = 420L)
        assertEquals(
            SyncLogic.SyncPlan.FULL_SCAN,
            SyncLogic.planVolumeSync(false, 1500, prev, currentVersion = "v124", currentGeneration = 425L)
        )
        assertEquals(
            SyncLogic.SyncPlan.FULL_SCAN,
            SyncLogic.planVolumeSync(true, 1500, prev, currentVersion = "v123", currentGeneration = 420L)
        )
        assertEquals(
            SyncLogic.SyncPlan.FULL_SCAN,
            SyncLogic.planVolumeSync(false, 0, prev, currentVersion = "v123", currentGeneration = 420L)
        )
        assertEquals(
            SyncLogic.SyncPlan.FULL_SCAN,
            SyncLogic.planVolumeSync(false, 1500, prev, currentVersion = "v123", currentGeneration = 100L)
        )
    }

    @Test
    fun staleIdReconciliationAndChunkingHandlesLargeLibraryOver900Tracks() {
        val cachedIds = (1L..1_800L).toList()
        val deletedIds = (1_100L..1_750L).toSet() // 651 deleted tracks in a >900-track library
        val activeIds = cachedIds.filterNot { it in deletedIds }.toSet()

        val stale = SyncLogic.findStaleTrackIds(cachedIds, activeIds)
        assertEquals(651, stale.size)
        assertEquals(deletedIds, stale.toSet())

        val chunks = SyncLogic.chunkIdsForDelete(stale)
        assertTrue("Expected multiple chunks under SQLite limit", chunks.size >= 2)
        assertTrue("No chunk should exceed 450 IDs", chunks.all { it.size <= SyncLogic.SQLITE_DELETE_CHUNK_SIZE })
        assertEquals(stale.toSet(), chunks.flatten().toSet())
    }

    @Test
    fun staleIdReconciliationDeletesEverythingWhenMediaStoreIsEmpty() {
        val cachedIds = listOf(10L, 20L, 30L)
        val stale = SyncLogic.findStaleTrackIds(cachedIds, emptySet())
        assertEquals(cachedIds, stale)
    }

    @Test
    fun folderExclusionMatchesExactAndSubfoldersCaseInsensitively() {
        val excluded = setOf("/storage/emulated/0/recordings", "/sdcard/whatsapp audio")
        assertTrue(SyncLogic.isFolderExcluded("/storage/emulated/0/Recordings", excluded))
        assertTrue(SyncLogic.isFolderExcluded("/storage/emulated/0/Recordings/2026", excluded))
        assertTrue(SyncLogic.isFolderExcluded("/sdcard/WhatsApp Audio/Voice", excluded))
        assertFalse(SyncLogic.isFolderExcluded("/storage/emulated/0/RecordingsBackup", excluded))
        assertFalse(SyncLogic.isFolderExcluded("/storage/emulated/0/Music", excluded))
    }

    @Test
    fun stableTrackIdPreservesPrimaryAndAvoidsCrossVolumeCollisions() {
        val primaryId = SyncLogic.stableTrackId("external_primary", 12345L)
        assertEquals(12345L, primaryId)

        val sd1Id = SyncLogic.stableTrackId("1A2B-3C4D", 12345L)
        val sd2Id = SyncLogic.stableTrackId("9F8E-7D6C", 12345L)

        assertTrue("Secondary volume IDs must not collide with primary", sd1Id != primaryId)
        assertTrue("Different SD card volumes must not collide", sd1Id != sd2Id)
        assertTrue("Secondary volume IDs must be deterministic", sd1Id == SyncLogic.stableTrackId("1a2b-3c4d", 12345L))
    }

    @Test
    fun legacyFullRescanReconcilesAgainstImmutablePreScanTrackIds() {
        val databaseIdsBeforeScan = mutableListOf(10L, 20L, 30L)
        val snapshot = SyncLogic.LegacyScanSnapshot.capture(databaseIdsBeforeScan)

        // Simulate the scan upserting a new track after the snapshot was taken.
        databaseIdsBeforeScan.clear()
        databaseIdsBeforeScan.addAll(listOf(10L, 30L, 40L))

        assertEquals(listOf(20L), snapshot.findStaleIds(setOf(10L, 30L, 40L)))
        assertEquals(
            listOf(10L, 20L, 30L),
            SyncLogic.LegacyScanSnapshot.capture(listOf(10L, 20L, 30L)).findStaleIds(emptySet())
        )
    }

    @Test
    fun perVolumeStaleCheckLeavesOtherVolumesUntouched() {
        val cachedPrimary = listOf(1L, 2L, 3L)
        val activePrimary = setOf(1L, 3L)
        val stalePrimary = SyncLogic.findStaleTrackIdsForVolume(cachedPrimary, activePrimary)
        assertEquals(listOf(2L), stalePrimary)
    }
}

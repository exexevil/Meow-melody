package com.meowmelody.music

import com.meowmelody.music.core.DeviceTier
import com.meowmelody.music.domain.PlaybackHelpers
import com.meowmelody.music.ui.theme.resolveKawaiiMotionConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackEngineHelpersTest {

    @Test
    fun endlessQueueAppendsOnlyLibraryTracksMissingFromTheCurrentQueue() {
        val additions = PlaybackHelpers.additionalLibraryTrackIds(
            currentQueueTrackIds = listOf("12", "8", "12"),
            libraryTrackIds = listOf("8", "12", "4", "4", "19", "2", "")
        )

        assertEquals(listOf("4", "19", "2"), additions)
    }

    @Test
    fun endlessQueueRefreshRequiresADueIntervalAndAReadyTrack() {
        assertFalse(PlaybackHelpers.hasPreparedEndlessQueue(refreshDue = false, preparedTrackCount = 8))
        assertFalse(PlaybackHelpers.hasPreparedEndlessQueue(refreshDue = true, preparedTrackCount = 0))
        assertTrue(PlaybackHelpers.hasPreparedEndlessQueue(refreshDue = true, preparedTrackCount = 1))
    }

    @Test
    fun playCountTrackerIgnoresInstantSkipsAndCountsOnceAtThreshold() {
        val tracker = PlaybackHelpers.PlayCountTracker()
        tracker.onTrackStarted(trackId = 42L, durationMs = 200_000L) // threshold = 30s

        // Instant skip after 1.5s must not increment
        assertNull(tracker.onPlayingTick(1_500L))
        assertFalse(tracker.isCounted())

        // Accumulate 30s in 1s ticks -> triggers exactly once
        var hitCount = 0
        var hitId: Long? = null
        repeat(45) {
            val res = tracker.onPlayingTick(1_000L)
            if (res != null) {
                hitCount += 1
                hitId = res
            }
        }
        assertEquals(1, hitCount)
        assertEquals(42L, hitId)
        assertTrue(tracker.isCounted())

        // Repeat restarts tracking cleanly for the same track
        tracker.onTrackRepeated(trackId = 42L, durationMs = 8_000L) // threshold = 5s
        assertFalse(tracker.isCounted())
        var repeatHit: Long? = null
        repeat(6) {
            val r = tracker.onPlayingTick(1_000L)
            if (r != null) repeatHit = r
        }
        assertEquals(42L, repeatHit)
    }

    @Test
    fun crossfadeScheduleRespectsShortAndLongDurations() {
        assertEquals(0, PlaybackHelpers.computeCrossfadeSchedule(0).steps)
        assertEquals(0, PlaybackHelpers.computeCrossfadeSchedule(80).steps)

        val short = PlaybackHelpers.computeCrossfadeSchedule(300)
        assertTrue(short.steps in 4..10)
        assertTrue(short.totalDurationMs <= 320L)

        val long = PlaybackHelpers.computeCrossfadeSchedule(5_000)
        assertEquals(30, long.steps)
        assertTrue(long.totalDurationMs in 4_500L..5_200L)
    }

    @Test
    fun crossfadeStateMachineRejectsStaleTokensAndCancelsCleanly() {
        val sm = PlaybackHelpers.CrossfadeStateMachine()
        assertFalse(sm.isActive)

        val t1 = sm.begin()
        assertTrue(sm.isActive)
        assertTrue(sm.markFading(t1))

        val t2 = sm.cancel()
        assertFalse(sm.isActive)
        assertTrue(t2 > t1)
        assertFalse(sm.markCompleting(t1))

        val t3 = sm.begin()
        assertTrue(sm.markFading(t3))
        assertTrue(sm.markCompleting(t3))
        sm.finish(t3)
        assertFalse(sm.isActive)
    }

    @Test
    fun commandQueueCoalescesStalePlayRequestsAndPreservesActions() {
        val queue = PlaybackHelpers.PlaybackCommandQueue()
        val seq1 = queue.enqueuePlayTracks(listOf(1L, 2L), 0, false, "Albums")
        val seq2 = queue.enqueuePlaySingleUri("content://media/99", "Voice Note", "External")
        assertTrue(seq2 > seq1)

        var ran = false
        queue.enqueueAction("shuffle") { ran = true }

        val drained = queue.drain()
        assertEquals(2, drained.size)
        assertTrue(drained[0] is PlaybackHelpers.PendingCommand.PlaySingleUri)
        val action = drained[1] as PlaybackHelpers.PendingCommand.Action
        action.block()
        assertTrue(ran)
        assertTrue(queue.isEmpty())
    }

    @Test
    fun classifyPlaybackErrorMapsCodesToUserFriendlyMessages() {
        val missing = PlaybackHelpers.classifyPlaybackError(2005, "Lofi Cat", "FileNotFoundException")
        assertFalse(missing.retryable)
        assertTrue(missing.shouldSkipToNext)
        assertTrue(missing.userMessage.contains("Lofi Cat"))

        val sink = PlaybackHelpers.classifyPlaybackError(5001, "Purr Wave", "AudioSink error")
        assertTrue(sink.retryable)
        assertFalse(sink.shouldSkipToNext)

        val unknown = PlaybackHelpers.classifyPlaybackError(9999, "", null)
        assertNotNull(unknown.userMessage)
        assertTrue(unknown.userMessage.isNotBlank())
    }

    @Test
    fun kawaiiMotionConfigAdaptsToDeviceTierAndReducedMotion() {
        val low = resolveKawaiiMotionConfig(DeviceTier.LOW_END, reducedMotion = false)
        val mid = resolveKawaiiMotionConfig(DeviceTier.MID_RANGE, reducedMotion = false)
        val high = resolveKawaiiMotionConfig(DeviceTier.HIGH_END, reducedMotion = false)
        val reduced = resolveKawaiiMotionConfig(DeviceTier.HIGH_END, reducedMotion = true)

        assertTrue(low.maxParticles < mid.maxParticles)
        assertTrue(mid.maxParticles < high.maxParticles)
        assertFalse(low.animateClouds)
        assertTrue(high.animateClouds)
        assertFalse(reduced.animateParticles)
        assertFalse(reduced.animateMascot)
        assertFalse(reduced.animateClouds)
    }
}

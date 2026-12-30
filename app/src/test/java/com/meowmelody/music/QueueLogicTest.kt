package com.meowmelody.music

import com.meowmelody.music.domain.NamedQueue
import com.meowmelody.music.domain.QueueLogic
import com.meowmelody.music.domain.RepeatMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class QueueLogicTest {

    @Test
    fun addNextInsertsRightAfterCurrent() {
        val q = NamedQueue("q1", "Main", trackIds = listOf(10, 20, 30), currentIndex = 0)
        val updated = QueueLogic.addNext(q, 99)
        assertEquals(listOf(10L, 99L, 20L, 30L), updated.trackIds)
    }

    @Test
    fun moveAndRemoveKeepCurrentIndexAccurate() {
        val q = NamedQueue("q1", "Main", trackIds = listOf(1, 2, 3, 4), currentIndex = 2)
        val moved = QueueLogic.moveItem(q, fromIndex = 0, toIndex = 3)
        assertEquals(listOf(2L, 3L, 4L, 1L), moved.trackIds)
        assertEquals(1, moved.currentIndex)

        val removed = QueueLogic.removeAt(moved, 0)
        assertEquals(listOf(3L, 4L, 1L), removed.trackIds)
        assertEquals(0, removed.currentIndex)
    }

    @Test
    fun shuffleAndRestoreOriginalOrder() {
        val q = NamedQueue("q1", "Main", trackIds = listOf(1, 2, 3, 4, 5), currentIndex = 2)
        val shuffled = QueueLogic.toggleShuffle(q, Random(42))
        assertTrue(shuffled.isShuffled)
        assertEquals(3L, shuffled.trackIds.first())
        assertEquals(0, shuffled.currentIndex)

        val restored = QueueLogic.toggleShuffle(shuffled, Random(42))
        assertEquals(listOf(1L, 2L, 3L, 4L, 5L), restored.trackIds)
        assertEquals(2, restored.currentIndex)
    }

    @Test
    fun repeatCyclingAndBoundaries() {
        assertEquals(RepeatMode.ALL, QueueLogic.cycleRepeat(RepeatMode.OFF))
        assertEquals(RepeatMode.ONE, QueueLogic.cycleRepeat(RepeatMode.ALL))
        assertEquals(RepeatMode.OFF, QueueLogic.cycleRepeat(RepeatMode.ONE))

        assertNull(QueueLogic.nextIndex(2, 3, RepeatMode.OFF))
        assertEquals(0, QueueLogic.nextIndex(2, 3, RepeatMode.ALL))
        assertEquals(2, QueueLogic.nextIndex(2, 3, RepeatMode.ONE))
    }

    @Test
    fun namedQueueSnapshotCarriesRepeatModeAndPosition() {
        val q = NamedQueue(
            id = "saved_1",
            name = "Evening Chill",
            trackIds = listOf(10L, 20L, 30L),
            currentIndex = 1,
            currentPositionMs = 45_000L,
            isShuffled = true,
            repeatMode = RepeatMode.ALL,
            sourceLabel = "Saved Snapshot"
        )
        assertEquals(RepeatMode.ALL, q.repeatMode)
        assertEquals(45_000L, q.currentPositionMs)
        assertEquals(1, q.currentIndex)
    }
}

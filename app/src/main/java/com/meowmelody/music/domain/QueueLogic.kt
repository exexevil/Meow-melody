package com.meowmelody.music.domain

import kotlin.random.Random

object QueueLogic {

    fun addNext(queue: NamedQueue, trackId: Long): NamedQueue {
        if (queue.trackIds.isEmpty()) {
            return queue.copy(trackIds = listOf(trackId), originalTrackIds = listOf(trackId), currentIndex = 0)
        }
        val mutable = queue.trackIds.toMutableList()
        val insertAt = (queue.currentIndex + 1).coerceIn(0, mutable.size)
        mutable.add(insertAt, trackId)
        val origMutable = queue.originalTrackIds.toMutableList().apply { add(trackId) }
        return queue.copy(trackIds = mutable, originalTrackIds = origMutable)
    }

    fun addToEnd(queue: NamedQueue, trackIdsToAdd: List<Long>): NamedQueue {
        if (trackIdsToAdd.isEmpty()) return queue
        return queue.copy(
            trackIds = queue.trackIds + trackIdsToAdd,
            originalTrackIds = queue.originalTrackIds + trackIdsToAdd
        )
    }

    fun removeAt(queue: NamedQueue, index: Int): NamedQueue {
        if (index !in queue.trackIds.indices) return queue
        val mutable = queue.trackIds.toMutableList()
        val removed = mutable.removeAt(index)
        val newIndex = when {
            mutable.isEmpty() -> 0
            index < queue.currentIndex -> (queue.currentIndex - 1).coerceAtLeast(0)
            index == queue.currentIndex -> queue.currentIndex.coerceAtMost(mutable.lastIndex)
            else -> queue.currentIndex
        }
        val origMutable = queue.originalTrackIds.toMutableList().apply { remove(removed) }
        return queue.copy(trackIds = mutable, originalTrackIds = origMutable, currentIndex = newIndex)
    }

    fun moveItem(queue: NamedQueue, fromIndex: Int, toIndex: Int): NamedQueue {
        if (fromIndex !in queue.trackIds.indices || toIndex !in queue.trackIds.indices || fromIndex == toIndex) {
            return queue
        }
        val mutable = queue.trackIds.toMutableList()
        val item = mutable.removeAt(fromIndex)
        mutable.add(toIndex, item)
        val newCurrent = when {
            queue.currentIndex == fromIndex -> toIndex
            fromIndex < queue.currentIndex && toIndex >= queue.currentIndex -> queue.currentIndex - 1
            fromIndex > queue.currentIndex && toIndex <= queue.currentIndex -> queue.currentIndex + 1
            else -> queue.currentIndex
        }
        return queue.copy(trackIds = mutable, currentIndex = newCurrent)
    }

    fun shuffleUpcoming(queue: NamedQueue, random: Random = Random.Default): NamedQueue {
        if (queue.trackIds.size <= 1) return queue
        val currentIdx = queue.currentIndex.coerceIn(0, queue.trackIds.lastIndex)
        val playedAndCurrent = queue.trackIds.subList(0, currentIdx + 1)
        val upcoming = queue.trackIds.subList(currentIdx + 1, queue.trackIds.size).shuffled(random)
        return queue.copy(trackIds = playedAndCurrent + upcoming, isShuffled = true)
    }

    fun toggleShuffle(queue: NamedQueue, random: Random = Random.Default): NamedQueue {
        if (queue.trackIds.isEmpty()) return queue.copy(isShuffled = !queue.isShuffled)
        val currentTrackId = queue.trackIds.getOrNull(queue.currentIndex)
        return if (!queue.isShuffled) {
            val rest = queue.trackIds.filterIndexed { idx, _ -> idx != queue.currentIndex }.shuffled(random)
            val newList = if (currentTrackId != null) listOf(currentTrackId) + rest else rest
            queue.copy(trackIds = newList, currentIndex = 0, isShuffled = true)
        } else {
            val restored = queue.originalTrackIds.ifEmpty { queue.trackIds }
            val newIdx = if (currentTrackId != null) restored.indexOf(currentTrackId).coerceAtLeast(0) else 0
            queue.copy(trackIds = restored, currentIndex = newIdx, isShuffled = false)
        }
    }

    fun cycleRepeat(mode: RepeatMode): RepeatMode = when (mode) {
        RepeatMode.OFF -> RepeatMode.ALL
        RepeatMode.ALL -> RepeatMode.ONE
        RepeatMode.ONE -> RepeatMode.OFF
    }

    fun nextIndex(currentIndex: Int, size: Int, repeatMode: RepeatMode): Int? {
        if (size <= 0) return null
        return when (repeatMode) {
            RepeatMode.ONE -> currentIndex.coerceIn(0, size - 1)
            RepeatMode.ALL -> (currentIndex + 1) % size
            RepeatMode.OFF -> if (currentIndex + 1 < size) currentIndex + 1 else null
        }
    }

    fun previousIndex(currentIndex: Int, size: Int, repeatMode: RepeatMode): Int? {
        if (size <= 0) return null
        return when (repeatMode) {
            RepeatMode.ONE -> currentIndex.coerceIn(0, size - 1)
            RepeatMode.ALL -> (currentIndex - 1 + size) % size
            RepeatMode.OFF -> if (currentIndex - 1 >= 0) currentIndex - 1 else 0
        }
    }
}

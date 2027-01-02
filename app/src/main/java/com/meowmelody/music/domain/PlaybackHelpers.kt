package com.meowmelody.music.domain

/**
 * Pure, unit-testable playback engine helpers covering:
 * - Play-count meaningful listening threshold tracking
 * - Crossfade state machine and accurate step timing
 * - Pending command queue for reliable controller-connection transitions
 * - Human-friendly playback error classification & retry gating
 */
object PlaybackHelpers {

    /**
     * Tracks accumulated playing duration for a single track session so rapid skips
     * or duplicate transition callbacks never inflate play counts or play history.
     */
    /**
     * Returns library IDs missing from the active queue. Existing IDs and duplicates
     * are excluded while the library's own order is retained.
     */
    fun additionalLibraryTrackIds(
        currentQueueTrackIds: Iterable<String>,
        libraryTrackIds: Iterable<String>
    ): List<String> {
        val alreadyQueued = currentQueueTrackIds.toHashSet()
        return libraryTrackIds.filter { it.isNotBlank() && alreadyQueued.add(it) }
    }

    /**
     * A prepared library queue may replace the current cycle only after the refresh
     * interval is due and at least one successor track is ready.
     */
    fun hasPreparedEndlessQueue(refreshDue: Boolean, preparedTrackCount: Int): Boolean {
        return refreshDue && preparedTrackCount > 0
    }

    class PlayCountTracker {
        private var currentTrackId: Long? = null
        private var currentDurationMs: Long = 0L
        private var accumulatedPlayMs: Long = 0L
        private var countedForSession: Boolean = false

        fun onTrackStarted(trackId: Long, durationMs: Long) {
            currentTrackId = trackId
            currentDurationMs = durationMs.coerceAtLeast(0L)
            accumulatedPlayMs = 0L
            countedForSession = false
        }

        fun onTrackRepeated(trackId: Long, durationMs: Long) {
            onTrackStarted(trackId, durationMs)
        }

        fun clear() {
            currentTrackId = null
            currentDurationMs = 0L
            accumulatedPlayMs = 0L
            countedForSession = false
        }

        /**
         * Adds actual playing elapsed time (clamped to avoid clock jumps) and returns
         * the trackId once when the listening threshold is crossed.
         */
        fun onPlayingTick(deltaMs: Long): Long? {
            val trackId = currentTrackId ?: return null
            if (countedForSession || deltaMs <= 0L) return null
            accumulatedPlayMs += deltaMs.coerceAtMost(2_000L)
            if (accumulatedPlayMs >= thresholdMs(currentDurationMs)) {
                countedForSession = true
                return trackId
            }
            return null
        }

        fun thresholdMs(durationMs: Long): Long {
            if (durationMs <= 0L) return 15_000L
            if (durationMs < 5_000L) return (durationMs * 0.8).toLong().coerceAtLeast(1_000L)
            val half = durationMs / 2L
            return minOf(30_000L, half).coerceAtLeast(5_000L)
        }

        fun isCounted(): Boolean = countedForSession
    }

    /**
     * Pure crossfade timing helper that picks step count dynamically so short fades
     * (e.g. 300ms) never overshoot their configured duration.
     */
    data class CrossfadeSchedule(
        val steps: Int,
        val stepDelayMs: Long,
        val totalDurationMs: Long
    )

    fun computeCrossfadeSchedule(fadeMs: Int): CrossfadeSchedule {
        val safeMs = fadeMs.coerceIn(0, 12_000)
        if (safeMs < 120) return CrossfadeSchedule(steps = 0, stepDelayMs = 0L, totalDurationMs = 0L)
        val steps = (safeMs / 40).coerceIn(4, 30)
        val stepDelay = (safeMs.toLong() / steps.toLong()).coerceAtLeast(25L)
        return CrossfadeSchedule(
            steps = steps,
            stepDelayMs = stepDelay,
            totalDurationMs = stepDelay * steps
        )
    }

    enum class CrossfadePhase {
        IDLE,
        PREPARING,
        FADING,
        COMPLETING,
        CANCELLED
    }

    class CrossfadeStateMachine {
        var phase: CrossfadePhase = CrossfadePhase.IDLE
            private set
        var generation: Long = 0L
            private set

        fun begin(): Long {
            generation += 1L
            phase = CrossfadePhase.PREPARING
            return generation
        }

        fun markFading(token: Long): Boolean {
            if (token != generation || phase != CrossfadePhase.PREPARING) return false
            phase = CrossfadePhase.FADING
            return true
        }

        fun markCompleting(token: Long): Boolean {
            if (token != generation || phase != CrossfadePhase.FADING) return false
            phase = CrossfadePhase.COMPLETING
            return true
        }

        fun finish(token: Long) {
            if (token == generation) {
                phase = CrossfadePhase.IDLE
            }
        }

        fun cancel(): Long {
            generation += 1L
            phase = CrossfadePhase.CANCELLED
            phase = CrossfadePhase.IDLE
            return generation
        }

        val isActive: Boolean
            get() = phase == CrossfadePhase.PREPARING || phase == CrossfadePhase.FADING || phase == CrossfadePhase.COMPLETING
    }

    /**
     * Queues controller commands issued while MediaController is still connecting.
     * Play-now commands replace stale earlier play-now commands (latest wins), while
     * non-conflicting commands (queue additions, mode updates) are preserved in order.
     */
    sealed interface PendingCommand {
        val sequenceId: Long

        data class PlayTracks(
            override val sequenceId: Long,
            val trackIds: List<Long>,
            val startIndex: Int,
            val shuffle: Boolean,
            val sourceLabel: String
        ) : PendingCommand

        data class PlaySingleUri(
            override val sequenceId: Long,
            val uri: String,
            val title: String,
            val artist: String
        ) : PendingCommand

        data class RestoreQueue(
            override val sequenceId: Long,
            val queueId: String,
            val autoPlay: Boolean
        ) : PendingCommand

        data class Action(
            override val sequenceId: Long,
            val tag: String,
            val block: () -> Unit
        ) : PendingCommand
    }

    class PlaybackCommandQueue {
        private var nextSeq = 0L
        private var latestPlayRequest: PendingCommand? = null
        private val actions = ArrayDeque<PendingCommand.Action>()

        @Synchronized
        fun currentSequence(): Long = nextSeq

        @Synchronized
        fun enqueuePlayTracks(
            trackIds: List<Long>,
            startIndex: Int,
            shuffle: Boolean,
            sourceLabel: String
        ): Long {
            val seq = ++nextSeq
            latestPlayRequest = PendingCommand.PlayTracks(seq, trackIds, startIndex, shuffle, sourceLabel)
            return seq
        }

        @Synchronized
        fun enqueuePlaySingleUri(uri: String, title: String, artist: String): Long {
            val seq = ++nextSeq
            latestPlayRequest = PendingCommand.PlaySingleUri(seq, uri, title, artist)
            return seq
        }

        @Synchronized
        fun enqueueRestoreQueue(queueId: String, autoPlay: Boolean): Long {
            val seq = ++nextSeq
            latestPlayRequest = PendingCommand.RestoreQueue(seq, queueId, autoPlay)
            return seq
        }

        @Synchronized
        fun enqueueAction(tag: String, block: () -> Unit): Long {
            val seq = ++nextSeq
            actions.addLast(PendingCommand.Action(seq, tag, block))
            if (actions.size > 32) actions.removeFirst()
            return seq
        }

        @Synchronized
        fun drain(): List<PendingCommand> {
            val result = ArrayList<PendingCommand>(actions.size + 1)
            latestPlayRequest?.let { result.add(it) }
            latestPlayRequest = null
            while (actions.isNotEmpty()) {
                result.add(actions.removeFirst())
            }
            return result
        }

        @Synchronized
        fun isEmpty(): Boolean = latestPlayRequest == null && actions.isEmpty()

        @Synchronized
        fun clear() {
            latestPlayRequest = null
            actions.clear()
        }
    }

    data class ClassifiedPlaybackError(
        val userMessage: String,
        val retryable: Boolean,
        val shouldSkipToNext: Boolean
    )

    /**
     * Converts Media3/ExoPlayer numeric error codes into concise user-friendly messages
     * and determines whether a single bounded retry or skip-to-next is safe.
     */
    fun classifyPlaybackError(errorCode: Int, trackTitle: String, message: String?): ClassifiedPlaybackError {
        val label = trackTitle.ifBlank { "This track" }
        val lower = message.orEmpty().lowercase()
        return when {
            errorCode == 2005 || lower.contains("filenotfound") || lower.contains("no such file") ->
                ClassifiedPlaybackError(
                    userMessage = "\"$label\" could not be found. It may have been moved or removed.",
                    retryable = false,
                    shouldSkipToNext = true
                )
            errorCode == 2004 || lower.contains("permission") || lower.contains("securityexception") ->
                ClassifiedPlaybackError(
                    userMessage = "Permission is needed to play \"$label\".",
                    retryable = false,
                    shouldSkipToNext = true
                )
            errorCode in 3001..3004 || lower.contains("unsupported") || lower.contains("malformed") ->
                ClassifiedPlaybackError(
                    userMessage = "\"$label\" uses an unsupported or damaged audio format.",
                    retryable = false,
                    shouldSkipToNext = true
                )
            errorCode in 4001..4006 || lower.contains("decoder") || lower.contains("codec") ->
                ClassifiedPlaybackError(
                    userMessage = "Audio decoder error while playing \"$label\". Skipping to the next track.",
                    retryable = true,
                    shouldSkipToNext = true
                )
            errorCode in 5001..5002 || lower.contains("audiosink") || lower.contains("audiotrack") ->
                ClassifiedPlaybackError(
                    userMessage = "Audio output was interrupted. Retrying playback.",
                    retryable = true,
                    shouldSkipToNext = false
                )
            else ->
                ClassifiedPlaybackError(
                    userMessage = "Unable to play \"$label\".",
                    retryable = true,
                    shouldSkipToNext = true
                )
        }
    }
}

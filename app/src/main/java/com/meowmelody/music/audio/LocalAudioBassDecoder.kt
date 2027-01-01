package com.meowmelody.music.audio

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import com.meowmelody.music.data.TrackEntity
import kotlinx.coroutines.CancellationException
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Samples three short regions of a local track through Android's platform decoder.
 * It never writes to the source file and never runs in the playback pipeline.
 */
internal object LocalAudioBassDecoder {
    private const val WINDOW_US = 8_000_000L
    private const val UNKNOWN_DURATION_WINDOW_US = 12_000_000L
    private const val CODEC_TIMEOUT_US = 10_000L
    private const val MAX_EMPTY_OUTPUT_LOOPS = 300
    private const val MAX_STALLED_LOOPS = 600

    fun analyze(
        context: Context,
        track: TrackEntity,
        shouldContinue: () -> Boolean
    ): BassAnalysisProfile? {
        val uri = runCatching { Uri.parse(track.contentUri) }.getOrNull() ?: return null
        if (uri.scheme != "content" && uri.scheme != "file") return null

        val extractor = MediaExtractor()
        try {
            when (uri.scheme) {
                "content" -> extractor.setDataSource(context, uri, null)
                "file" -> extractor.setDataSource(uri.path ?: return null)
            }

            var audioTrackIndex = -1
            var audioFormat: MediaFormat? = null
            for (index in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(index)
                val candidateMime = format.getString(MediaFormat.KEY_MIME).orEmpty()
                if (candidateMime.startsWith("audio/")) {
                    audioTrackIndex = index
                    audioFormat = format
                    break
                }
            }

            if (audioTrackIndex < 0 || audioFormat == null) return null
            val mime = audioFormat.getString(MediaFormat.KEY_MIME) ?: return null
            val sourceSampleRate = intOrDefault(
                audioFormat,
                MediaFormat.KEY_SAMPLE_RATE,
                44_100
            ).coerceAtLeast(8_000)

            val reportedDurationUs = runCatching {
                audioFormat.getLong(MediaFormat.KEY_DURATION)
            }.getOrDefault(0L).takeIf { it > 0L }
                ?: (track.durationMs.takeIf { it > 0L }?.times(1_000L) ?: 0L)

            extractor.selectTrack(audioTrackIndex)
            val analyzer = BassQualityAnalyzer(sourceSampleRate)
            val segmentStarts = buildSegmentStarts(reportedDurationUs)
            var decodedAny = false

            for ((segmentIndex, segmentStartUs) in segmentStarts.withIndex()) {
                ensureContinue(shouldContinue)
                if (segmentIndex > 0) analyzer.beginNextSegment()
                val segmentEndUs = if (reportedDurationUs > 0L) {
                    minOf(
                        segmentStartUs + if (reportedDurationUs <= WINDOW_US) {
                            reportedDurationUs
                        } else {
                            WINDOW_US
                        },
                        reportedDurationUs
                    )
                } else {
                    segmentStartUs + UNKNOWN_DURATION_WINDOW_US
                }
                if (segmentEndUs <= segmentStartUs) continue

                extractor.seekTo(segmentStartUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
                val decoded = decodeWindow(
                    extractor = extractor,
                    audioFormat = audioFormat,
                    mime = mime,
                    segmentStartUs = segmentStartUs,
                    segmentEndUs = segmentEndUs,
                    analyzer = analyzer,
                    shouldContinue = shouldContinue
                )
                decodedAny = decodedAny || decoded
            }

            if (!decodedAny) return null
            return analyzer.finish(
                trackId = track.id,
                trackModifiedSec = track.dateModifiedSec,
                trackSizeBytes = track.sizeBytes
            )
        } finally {
            runCatching { extractor.release() }
        }
    }

    private fun buildSegmentStarts(durationUs: Long): List<Long> {
        if (durationUs <= 0L || durationUs <= WINDOW_US * 2L) return listOf(0L)
        val middle = ((durationUs / 2L) - (WINDOW_US / 2L)).coerceAtLeast(0L)
        val end = (durationUs - WINDOW_US).coerceAtLeast(0L)
        return listOf(0L, middle, end).distinct()
    }

    private fun decodeWindow(
        extractor: MediaExtractor,
        audioFormat: MediaFormat,
        mime: String,
        segmentStartUs: Long,
        segmentEndUs: Long,
        analyzer: BassQualityAnalyzer,
        shouldContinue: () -> Boolean
    ): Boolean {
        val codec = MediaCodec.createDecoderByType(mime)
        var codecStarted = false
        var inputDone = false
        var outputDone = false
        var emptyOutputLoops = 0
        var stalledLoops = 0
        var decodedSamples = 0L
        val bufferInfo = MediaCodec.BufferInfo()

        try {
            codec.configure(audioFormat, null, null, 0)
            codec.start()
            codecStarted = true

            while (!outputDone) {
                ensureContinue(shouldContinue)
                var madeProgress = false

                if (!inputDone) {
                    val inputIndex = codec.dequeueInputBuffer(CODEC_TIMEOUT_US)
                    if (inputIndex >= 0) {
                        madeProgress = true
                        val inputBuffer = codec.getInputBuffer(inputIndex)
                            ?: throw IllegalStateException("Decoder returned a null input buffer")
                        inputBuffer.clear()

                        val sampleTimeUs = extractor.sampleTime
                        if (sampleTimeUs < 0L || sampleTimeUs >= segmentEndUs) {
                            codec.queueInputBuffer(
                                inputIndex,
                                0,
                                0,
                                segmentEndUs,
                                MediaCodec.BUFFER_FLAG_END_OF_STREAM
                            )
                            inputDone = true
                        } else {
                            val size = extractor.readSampleData(inputBuffer, 0)
                            if (size < 0) {
                                codec.queueInputBuffer(
                                    inputIndex,
                                    0,
                                    0,
                                    segmentEndUs,
                                    MediaCodec.BUFFER_FLAG_END_OF_STREAM
                                )
                                inputDone = true
                            } else {
                                codec.queueInputBuffer(inputIndex, 0, size, sampleTimeUs, 0)
                                extractor.advance()
                            }
                        }
                    }
                }

                val outputIndex = codec.dequeueOutputBuffer(bufferInfo, CODEC_TIMEOUT_US)
                when {
                    outputIndex >= 0 -> {
                        madeProgress = true
                        emptyOutputLoops = 0
                        val outputFormat = codec.outputFormat
                        val outputBuffer = codec.getOutputBuffer(outputIndex)
                        if (outputBuffer != null &&
                            bufferInfo.size > 0 &&
                            bufferInfo.presentationTimeUs >= segmentStartUs &&
                            bufferInfo.presentationTimeUs <= segmentEndUs
                        ) {
                            decodedSamples += consumePcm(
                                outputBuffer = outputBuffer,
                                offset = bufferInfo.offset,
                                size = bufferInfo.size,
                                outputFormat = outputFormat,
                                fallbackSampleRate = intOrDefault(
                                    audioFormat,
                                    MediaFormat.KEY_SAMPLE_RATE,
                                    44_100
                                ),
                                fallbackChannels = intOrDefault(
                                    audioFormat,
                                    MediaFormat.KEY_CHANNEL_COUNT,
                                    2
                                ),
                                analyzer = analyzer
                            )
                        }

                        val endOfStream =
                            (bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                        codec.releaseOutputBuffer(outputIndex, false)
                        if (endOfStream) outputDone = true
                    }

                    outputIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        madeProgress = true
                        // The next output buffer is decoded using the updated PCM format.
                    }

                    outputIndex == MediaCodec.INFO_TRY_AGAIN_LATER && inputDone -> {
                        emptyOutputLoops++
                        if (emptyOutputLoops >= MAX_EMPTY_OUTPUT_LOOPS) {
                            outputDone = true
                        }
                    }
                }

                if (madeProgress) {
                    stalledLoops = 0
                } else {
                    stalledLoops++
                    if (stalledLoops >= MAX_STALLED_LOOPS) {
                        throw IllegalStateException("MediaCodec decoder stalled without buffer progress")
                    }
                }
            }
        } finally {
            if (codecStarted) runCatching { codec.stop() }
            runCatching { codec.release() }
        }

        return decodedSamples > 0L
    }

    private fun consumePcm(
        outputBuffer: ByteBuffer,
        offset: Int,
        size: Int,
        outputFormat: MediaFormat,
        fallbackSampleRate: Int,
        fallbackChannels: Int,
        analyzer: BassQualityAnalyzer
    ): Long {
        val encoding = intOrDefault(
            outputFormat,
            MediaFormat.KEY_PCM_ENCODING,
            AudioFormat.ENCODING_PCM_16BIT
        )
        val bytesPerSample = when (encoding) {
            AudioFormat.ENCODING_PCM_FLOAT -> Float.SIZE_BYTES
            AudioFormat.ENCODING_PCM_16BIT -> Short.SIZE_BYTES
            else -> return 0L
        }
        val actualChannelCount = intOrDefault(
            outputFormat,
            MediaFormat.KEY_CHANNEL_COUNT,
            fallbackChannels
        ).coerceIn(1, 32)
        val analyzedChannelCount = actualChannelCount.coerceAtMost(8)
        val frameBytes = actualChannelCount * bytesPerSample
        if (frameBytes <= 0 || size < frameBytes) return 0L

        // Some OEM decoders may report a different output rate. The feature filters are
        // designed around the source rate; skip such a buffer instead of mis-scaling bands.
        val outputRate = intOrDefault(
            outputFormat,
            MediaFormat.KEY_SAMPLE_RATE,
            fallbackSampleRate
        )
        if (outputRate != analyzer.sampleRate) return 0L

        val buffer = outputBuffer.duplicate().order(ByteOrder.LITTLE_ENDIAN)
        val safeStart = offset.coerceIn(0, buffer.limit())
        val safeEnd = (offset + size).coerceIn(safeStart, buffer.limit())
        buffer.position(safeStart)
        buffer.limit(safeEnd)

        val frameCount = (safeEnd - safeStart) / frameBytes
        val frameSamples = FloatArray(analyzedChannelCount)
        repeat(frameCount) {
            repeat(actualChannelCount) { channel ->
                val sample = if (encoding == AudioFormat.ENCODING_PCM_FLOAT) {
                    buffer.float
                } else {
                    buffer.short.toFloat() / 32768f
                }
                if (channel < analyzedChannelCount) {
                    frameSamples[channel] = sample
                }
            }
            analyzer.addFrame(frameSamples, analyzedChannelCount)
        }
        return frameCount.toLong()
    }

    private fun intOrDefault(format: MediaFormat, key: String, fallback: Int): Int =
        // Avoid MediaFormat.containsKey(), which is not present on every supported API level.
        runCatching { format.getInteger(key) }.getOrDefault(fallback)

    private fun ensureContinue(shouldContinue: () -> Boolean) {
        if (!shouldContinue()) {
            throw CancellationException("Idle bass analysis interrupted")
        }
    }
}

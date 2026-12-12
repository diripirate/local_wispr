package com.diripirate.localwispr.audio

import java.io.ByteArrayOutputStream

/**
 * Lightweight energy-based voice activity and pause segmenter for continuous dictation.
 * Accumulates spoken PCM chunks and emits a complete segment whenever the user pauses
 * for [pauseDurationMs] after speaking at least [minSpeechMs].
 */
class PauseSegmenter(
    private val sampleRate: Int = 16000,
    private val pauseDurationMs: Int = 1200,
    private val minSpeechMs: Int = 400,
    private val maxSegmentMs: Int = 25000,
    private val speechLevelThreshold: Float = 0.085f,
) {
    private val preRollMaxChunks = 3
    private val preRoll = ArrayDeque<ByteArray>()
    private val activeBuffer = ByteArrayOutputStream()

    private var inSpeech = false
    private var speechMs = 0
    private var totalSegmentMs = 0
    private var trailingSilenceMs = 0

    @Synchronized
    fun feed(pcm: ByteArray, length: Int = pcm.size): ByteArray? {
        if (length <= 0) return null
        val chunk = if (length == pcm.size) pcm.copyOf() else pcm.copyOf(length)
        val chunkMs = ((length / 2) * 1000L / sampleRate).toInt().coerceAtLeast(1)
        val level = WavCodec.computeNormalizedLevel(chunk, chunk.size)
        val isVoice = level >= speechLevelThreshold

        if (!inSpeech) {
            if (isVoice) {
                inSpeech = true
                speechMs = chunkMs
                totalSegmentMs = 0
                trailingSilenceMs = 0
                while (preRoll.isNotEmpty()) {
                    val pre = preRoll.removeFirst()
                    activeBuffer.write(pre)
                    totalSegmentMs += ((pre.size / 2) * 1000L / sampleRate).toInt()
                }
                activeBuffer.write(chunk)
                totalSegmentMs += chunkMs
            } else {
                if (preRoll.size >= preRollMaxChunks) preRoll.removeFirst()
                preRoll.addLast(chunk)
            }
            return null
        }

        // Currently inside a spoken segment
        activeBuffer.write(chunk)
        totalSegmentMs += chunkMs

        if (isVoice) {
            speechMs += chunkMs
            trailingSilenceMs = 0
        } else {
            trailingSilenceMs += chunkMs
        }

        val hitPause = speechMs >= minSpeechMs && trailingSilenceMs >= pauseDurationMs
        val hitMaxLen = totalSegmentMs >= maxSegmentMs

        if (hitPause || hitMaxLen) {
            return emitAndReset()
        }
        return null
    }

    /** Flush any remaining spoken audio when the user manually stops recording. */
    @Synchronized
    fun flushRemaining(): ByteArray? {
        if (!inSpeech || speechMs < 200) {
            reset()
            return null
        }
        return emitAndReset()
    }

    @Synchronized
    fun reset() {
        inSpeech = false
        speechMs = 0
        totalSegmentMs = 0
        trailingSilenceMs = 0
        preRoll.clear()
        activeBuffer.reset()
    }

    private fun emitAndReset(): ByteArray {
        val raw = activeBuffer.toByteArray()
        // Keep up to ~200 ms of trailing silence so words aren't clipped, drop extra silence tail
        val keepSilenceMs = 200
        val excessSilenceMs = (trailingSilenceMs - keepSilenceMs).coerceAtLeast(0)
        val excessBytes = ((excessSilenceMs.toLong() * sampleRate / 1000L) * 2L).toInt()
            .coerceAtMost((raw.size - 3200).coerceAtLeast(0))
        val trimmedLen = (raw.size - excessBytes).coerceAtLeast(0)
        val result = if (trimmedLen < raw.size) raw.copyOf(trimmedLen) else raw
        reset()
        return result
    }
}

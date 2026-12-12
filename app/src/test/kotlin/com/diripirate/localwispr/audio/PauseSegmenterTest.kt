package com.diripirate.localwispr.audio

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PauseSegmenterTest {

    private fun makeChunk(amplitude: Short, samples: Int = 1600): ByteArray {
        val out = ByteArray(samples * 2)
        val lo = (amplitude.toInt() and 0xFF).toByte()
        val hi = ((amplitude.toInt() ushr 8) and 0xFF).toByte()
        for (i in 0 until samples) {
            out[i * 2] = lo
            out[i * 2 + 1] = hi
        }
        return out
    }

    @Test
    fun emitsSegmentAfterSpeechFollowedByConfiguredPause() {
        val segmenter = PauseSegmenter(
            sampleRate = 16000,
            pauseDurationMs = 800,
            minSpeechMs = 400,
        )
        val silence = makeChunk(0)
        val voice = makeChunk(6000)

        // Leading silence does not trigger emission
        repeat(4) { assertNull(segmenter.feed(silence)) }

        // 500 ms of speech (5 chunks of 100 ms)
        repeat(5) { assertNull(segmenter.feed(voice)) }

        // 700 ms of silence: not yet reached 800 ms pause
        repeat(7) { assertNull(segmenter.feed(silence)) }

        // 800 ms of silence -> emits segment!
        val emitted = segmenter.feed(silence)
        assertNotNull(emitted)
        assertTrue(emitted!!.size >= 5 * 3200)
    }

    @Test
    fun flushRemainingReturnsTrailingSpeechAndNullForPureSilence() {
        val segmenter = PauseSegmenter(sampleRate = 16000, pauseDurationMs = 1200)
        val silence = makeChunk(0)
        val voice = makeChunk(6000)

        repeat(3) { segmenter.feed(silence) }
        assertNull(segmenter.flushRemaining())

        repeat(3) { segmenter.feed(voice) }
        val tail = segmenter.flushRemaining()
        assertNotNull(tail)
        assertTrue(tail!!.isNotEmpty())
    }
}

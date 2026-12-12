package com.diripirate.localwispr.audio

import com.diripirate.localwispr.data.DictationEntry
import com.diripirate.localwispr.data.DictationHistory
import com.diripirate.localwispr.data.WisprSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class WavAndHistoryTest {

    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun wavRecorderWritesValidHeaderAndDecodesBackToFloat() {
        val file = File(tmp.root, "sample.wav")
        val rec = PcmWavFileRecorder(file, sampleRate = 16000)
        rec.start()

        // 4 samples: 0, 16384 (~0.5), -16384 (~-0.5), 0
        val pcm = byteArrayOf(
            0x00, 0x00,
            0x00, 0x40,
            0x00, 0xC0.toByte(),
            0x00, 0x00,
        )
        rec.writePcm(pcm)
        val written = rec.finish()

        assertEquals(8L, written)
        assertEquals(44 + 8, file.length().toInt())

        val floats = WavCodec.readWavToFloatArray(file)
        assertEquals(4, floats.size)
        assertEquals(0f, floats[0], 0.001f)
        assertEquals(0.5f, floats[1], 0.001f)
        assertEquals(-0.5f, floats[2], 0.001f)
        assertEquals(0f, floats[3], 0.001f)

        val level = WavCodec.computeNormalizedLevel(pcm)
        assertTrue(level > 0.5f)
    }

    @Test
    fun historyRoundTripsThroughJson() {
        val original = listOf(
            DictationEntry(
                id = "1",
                timestampMs = 1700000000000L,
                finalText = "Hola, nos vemos luego.",
                rawText = "eh hola nos vemos luego",
                engineLabel = "Local + Gemini",
                languageCode = "es",
                polished = true,
            ),
        )
        val json = DictationHistory.toJson(original)
        val parsed = DictationHistory.parseJson(json)
        assertEquals(1, parsed.size)
        assertEquals("Hola, nos vemos luego.", parsed[0].finalText)
        assertTrue(parsed[0].polished)
    }

    @Test
    fun vocabularyParsesCommasSemicolonsAndNewlines() {
        val s = WisprSettings(customVocabulary = "Local Wispr, Iñaki\nSherpa-ONNX; Iñaki")
        assertEquals(listOf("Local Wispr", "Iñaki", "Sherpa-ONNX"), s.parsedVocabulary())
    }
}

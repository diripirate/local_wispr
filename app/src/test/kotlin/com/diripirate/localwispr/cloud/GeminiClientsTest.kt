package com.diripirate.localwispr.cloud

import com.diripirate.localwispr.data.DictationLanguage
import com.diripirate.localwispr.data.PolishStyle
import com.diripirate.localwispr.service.ScreenContext
import com.diripirate.localwispr.service.ScreenContextCapture
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GeminiClientsTest {

    @Test
    fun liveSetupIncludesSpanishBcp47SmartModeAndVocabulary() {
        val raw = GeminiLiveClient.buildSetupJson(
            model = "gemini-transcribe-live-1",
            languageBcp47 = DictationLanguage.ES.bcp47,
            smartMode = true,
            customVocabulary = listOf("Local Wispr", "Sherpa-ONNX"),
        )
        val obj = JSONObject(raw)
        val setup = obj.getJSONObject("setup")
        assertEquals("models/gemini-transcribe-live-1", setup.getString("model"))

        val tr = setup.getJSONObject("inputAudioTranscription")
        assertEquals("SMART", tr.getString("mode"))
        assertEquals("es-ES", tr.getJSONArray("languageCodes").getString(0))
        assertEquals(2, tr.getJSONArray("customVocabulary").length())
    }

    @Test
    fun liveSetupOmitsLanguageCodesInAutoMode() {
        val raw = GeminiLiveClient.buildSetupJson(
            model = "gemini-transcribe-live-1",
            languageBcp47 = DictationLanguage.AUTO.bcp47,
            smartMode = false,
        )
        val tr = JSONObject(raw).getJSONObject("setup").getJSONObject("inputAudioTranscription")
        assertFalse(tr.has("languageCodes"))
        assertFalse(tr.has("mode"))
    }

    @Test
    fun liveSmartSessionReplacesCumulativeTranscriptWithoutDuplicating() {
        var lastCommitted = ""
        val session = GeminiLiveClient.LiveSession(
            model = "gemini-transcribe-live-1",
            languageBcp47 = "es-ES",
            smartMode = true,
            customVocabulary = emptyList(),
            listener = object : GeminiLiveClient.StreamListener {
                override fun onTranscriptUpdate(committed: String, interim: String) {
                    lastCommitted = committed
                }
                override fun onFinalized(fullText: String) {}
                override fun onError(message: String, partialCommitted: String) {}
            },
        )
        session.onServerText("""{"serverContent":{"inputTranscription":{"text":"Hola, quedamos el martes."}}}""")
        session.onServerText("""{"serverContent":{"inputTranscription":{"text":"Hola, quedamos el jueves."}}}""")

        assertEquals("Hola, quedamos el jueves.", lastCommitted)
        assertEquals("Hola, quedamos el jueves.", session.currentFullText())
    }

    @Test
    fun liveVerbatimSessionAppendsSegments() {
        val session = GeminiLiveClient.LiveSession(
            model = "gemini-transcribe-live-1",
            languageBcp47 = "es-ES",
            smartMode = false,
            customVocabulary = emptyList(),
            listener = object : GeminiLiveClient.StreamListener {
                override fun onTranscriptUpdate(committed: String, interim: String) {}
                override fun onFinalized(fullText: String) {}
                override fun onError(message: String, partialCommitted: String) {}
            },
        )
        session.onServerText("""{"serverContent":{"inputTranscription":{"text":"Hola mundo"}}}""")
        session.onServerText("""{"serverContent":{"inputTranscription":{"text":"qué tal"}}}""")

        assertEquals("Hola mundo qué tal", session.currentFullText())
    }

    @Test
    fun restParserIgnoresThoughtPartsAndExtractsText() {
        val json = """
        {
          "candidates": [{
            "content": {
              "parts": [
                {"text": "thinking...", "thought": true},
                {"text": "Nos vemos mañana a las diez."}
              ]
            }
          }]
        }
        """.trimIndent()

        val result = GeminiLiveClient.parseRestResponse(json)
        assertNull(result.error)
        assertEquals("Nos vemos mañana a las diez.", result.text)
    }

    @Test
    fun postProcessorBuildsNativeGeminiPayloadAndValidatesGuardrails() {
        val body = GeminiPostProcessor.buildRequestBody(
            rawText = "eh hola quedamos el martes no perdón el jueves",
            style = PolishStyle.NATURAL,
            context = ScreenContext(appLabel = "WhatsApp", textBeforeCursor = "Buenas, "),
            language = DictationLanguage.ES,
            vocabulary = listOf("Iñaki"),
            model = "gemini-3.5-flash-lite",
        )
        assertTrue(body.has("systemInstruction"))
        assertTrue(body.has("contents"))
        val genCfg = body.getJSONObject("generationConfig")
        assertFalse(genCfg.has("temperature"))
        val thinkingCfg = genCfg.getJSONObject("thinkingConfig")
        assertEquals("MINIMAL", thinkingCfg.getString("thinkingLevel"))
        assertFalse(thinkingCfg.has("thinkingBudget"))

        val cleaned = ScreenContextCapture.validateAndCleanOutput(
            cleaned = "Buenas, quedamos el jueves.",
            rawDictation = "eh hola quedamos el martes no perdón el jueves",
            textBeforeCursor = "Buenas, ",
        )
        assertNotNull(cleaned)
        assertEquals("quedamos el jueves.", cleaned)
    }

    @Test
    fun thinkingConfigAdaptsPerGeminiModelFamily() {
        val lite = GeminiPostProcessor.thinkingConfigForModel("gemini-3.5-flash-lite")!!
        assertEquals("MINIMAL", lite.getString("thinkingLevel"))

        val flash38 = GeminiPostProcessor.thinkingConfigForModel("gemini-3.8-flash")!!
        assertEquals("LOW", flash38.getString("thinkingLevel"))

        val legacy25 = GeminiPostProcessor.thinkingConfigForModel("gemini-2.5-flash")!!
        assertEquals(0, legacy25.getInt("thinkingBudget"))

        assertNull(GeminiPostProcessor.thinkingConfigForModel("gemini-transcribe-1"))

        val restBodyTranscribe = GeminiLiveClient.buildRestAudioBody(
            wavBytes = byteArrayOf(1, 2, 3),
            language = DictationLanguage.ES,
            smartMode = true,
            customVocabulary = emptyList(),
            model = "gemini-transcribe-1",
        )
        assertFalse(restBodyTranscribe.has("generationConfig"))
    }
}

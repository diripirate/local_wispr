package com.diripirate.localwispr.asr

import com.diripirate.localwispr.data.DictationLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class LocalTranscriberTest {

    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun whisperConfigAppliesExplicitSpanishAndAutoLanguage() {
        val dir = tmp.newFolder("sherpa-onnx-whisper-turbo")
        File(dir, "turbo-encoder.int8.onnx").writeText("enc")
        File(dir, "turbo-decoder.int8.onnx").writeText("dec")
        File(dir, "turbo-tokens.txt").writeText("tok")

        val cfgEs = LocalTranscriber.buildRecognizerConfig(dir, ModelArchitecture.WHISPER, DictationLanguage.ES)
        assertNotNull(cfgEs)
        assertEquals("es", cfgEs!!.modelConfig.whisper.language)
        assertEquals("transcribe", cfgEs.modelConfig.whisper.task)
        assertEquals("whisper", cfgEs.modelConfig.modelType)

        val cfgAuto = LocalTranscriber.buildRecognizerConfig(dir, ModelArchitecture.WHISPER, DictationLanguage.AUTO)
        assertNotNull(cfgAuto)
        assertEquals("", cfgAuto!!.modelConfig.whisper.language)

        val cfgCa = LocalTranscriber.buildRecognizerConfig(dir, ModelArchitecture.WHISPER, DictationLanguage.CA)
        assertNotNull(cfgCa)
        assertEquals("ca", cfgCa!!.modelConfig.whisper.language)
    }

    @Test
    fun canaryConfigAppliesExplicitLanguageAndPunctuation() {
        val dir = tmp.newFolder("sherpa-onnx-nemo-canary-180m-flash-en-es-de-fr-int8")
        File(dir, "encoder.int8.onnx").writeText("enc")
        File(dir, "decoder.int8.onnx").writeText("dec")
        File(dir, "tokens.txt").writeText("tok")

        val cfgEs = LocalTranscriber.buildRecognizerConfig(dir, ModelArchitecture.NEMO_CANARY, DictationLanguage.ES)
        assertNotNull(cfgEs)
        assertEquals("es", cfgEs!!.modelConfig.canary.srcLang)
        assertEquals("es", cfgEs.modelConfig.canary.tgtLang)
        assertTrue(cfgEs.modelConfig.canary.usePnc)

        val cfgFr = LocalTranscriber.buildRecognizerConfig(dir, ModelArchitecture.NEMO_CANARY, DictationLanguage.FR)
        assertNotNull(cfgFr)
        assertEquals("fr", cfgFr!!.modelConfig.canary.srcLang)
        assertEquals("fr", cfgFr.modelConfig.canary.tgtLang)
    }

    @Test
    fun moonshineV2DetectsOrtEncoderAndMergedDecoder() {
        val dir = tmp.newFolder("sherpa-onnx-moonshine-base-es-quantized-2026-02-27")
        File(dir, "encoder_model.ort").writeText("enc")
        File(dir, "decoder_model_merged.ort").writeText("dec")
        File(dir, "tokens.txt").writeText("tok")

        val cfg = LocalTranscriber.buildRecognizerConfig(dir, ModelArchitecture.MOONSHINE_V2, DictationLanguage.ES)
        assertNotNull(cfg)
        assertTrue(cfg!!.modelConfig.moonshine.encoder.endsWith("encoder_model.ort"))
        assertTrue(cfg.modelConfig.moonshine.mergedDecoder.endsWith("decoder_model_merged.ort"))
    }

    @Test
    fun parakeetTdtV3UsesNemoTransducerConfig() {
        val dir = tmp.newFolder("sherpa-onnx-nemo-parakeet-tdt-0.6b-v3-int8")
        File(dir, "encoder.int8.onnx").writeText("enc")
        File(dir, "decoder.int8.onnx").writeText("dec")
        File(dir, "joiner.int8.onnx").writeText("join")
        File(dir, "tokens.txt").writeText("tok")

        val cfg = LocalTranscriber.buildRecognizerConfig(dir, ModelArchitecture.NEMO_TRANSDUCER, DictationLanguage.ES)
        assertNotNull(cfg)
        assertEquals("nemo_transducer", cfg!!.modelConfig.modelType)
        assertTrue(cfg.modelConfig.transducer.joiner.endsWith("joiner.int8.onnx"))
    }

    @Test
    fun catalogHasUniqueIdsAndSpanishSupportMetadata() {
        val ids = ModelCatalog.models.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
        val moonshineEs = ModelCatalog.findById("moonshine-es")!!
        assertTrue(moonshineEs.supportsLanguage(DictationLanguage.ES))
        assertFalse(moonshineEs.supportsLanguage(DictationLanguage.EN))

        val whisperTurbo = ModelCatalog.findById("whisper-turbo")!!
        assertTrue(whisperTurbo.supportsLanguage(DictationLanguage.ES))
        assertTrue(whisperTurbo.supportsLanguage(DictationLanguage.CA))
        assertTrue(whisperTurbo.supportsExplicitLanguage)

        val parakeetUltra = ModelCatalog.findById("parakeet-ultra")!!
        assertEquals("sherpa-onnx-nemo-parakeet-tdt-0.6b-ultra-int8", parakeetUltra.archive)
        assertEquals(ModelArchitecture.NEMO_TRANSDUCER, parakeetUltra.architecture)
        assertTrue(parakeetUltra.supportsLanguage(DictationLanguage.ES))
        assertTrue(parakeetUltra.hasAutoPunctuation)
    }

    @Test
    fun installedModelsArePinnedToTopAndReturnToOriginalOrderWhenDeleted() {
        val originalIds = ModelCatalog.models.map { it.id }

        // No models downloaded -> exact original order
        val (noneInstalled, allAvailable) = ModelCatalog.partitionByInstalled(emptyMap())
        assertTrue(noneInstalled.isEmpty())
        assertEquals(originalIds, allAvailable.map { it.id })

        // Download bottom-of-list models -> pinned to top preserving their relative catalog order
        val statesWithTwoInstalled = mapOf(
            "moonshine-en" to DownloadState.Installed,
            "whisper-turbo" to DownloadState.Installed,
            "canary-180m" to DownloadState.Downloading(0.5f, 70, 146),
        )
        val (installed, available) = ModelCatalog.partitionByInstalled(statesWithTwoInstalled)
        assertEquals(listOf("whisper-turbo", "moonshine-en"), installed.map { it.id })
        assertEquals(
            originalIds.filterNot { it == "whisper-turbo" || it == "moonshine-en" },
            available.map { it.id },
        )
        assertEquals(
            listOf("whisper-turbo", "moonshine-en") + available.map { it.id },
            ModelCatalog.orderedModels(statesWithTwoInstalled).map { it.id },
        )

        // Delete whisper-turbo -> returns cleanly to its original slot in the available list
        val afterDelete = mapOf(
            "moonshine-en" to DownloadState.Installed,
            "whisper-turbo" to DownloadState.Idle,
        )
        val (installedAfter, availableAfter) = ModelCatalog.partitionByInstalled(afterDelete)
        assertEquals(listOf("moonshine-en"), installedAfter.map { it.id })
        assertEquals(
            originalIds.filterNot { it == "moonshine-en" },
            availableAfter.map { it.id },
        )
    }
}

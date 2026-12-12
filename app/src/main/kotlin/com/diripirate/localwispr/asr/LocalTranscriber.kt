package com.diripirate.localwispr.asr

import android.content.Context
import android.util.Log
import com.diripirate.localwispr.data.DictationLanguage
import com.k2fsa.sherpa.onnx.OfflineCanaryModelConfig
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineMoonshineModelConfig
import com.k2fsa.sherpa.onnx.OfflineNemoEncDecCtcModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineTransducerModelConfig
import com.k2fsa.sherpa.onnx.OfflineWhisperModelConfig
import java.io.File

/**
 * Local on-device speech recognition engine powered by sherpa-onnx.
 * Properly passes the user-selected language to multilingual models (Whisper, Canary)
 * and manages recognizer lifecycle cleanly without leaking native memory.
 */
class LocalTranscriber private constructor(
    private val recognizer: OfflineRecognizer,
    val modelArchive: String,
    val language: DictationLanguage,
) {
    @Volatile
    private var released = false

    @Synchronized
    fun transcribe(samples: FloatArray, sampleRate: Int = 16000): String {
        if (released || samples.isEmpty()) return ""
        val stream = recognizer.createStream()
        return try {
            stream.acceptWaveform(samples, sampleRate)
            recognizer.decode(stream)
            recognizer.getResult(stream).text.trim()
        } finally {
            stream.release()
        }
    }

    @Synchronized
    fun release() {
        if (released) return
        released = true
        try {
            recognizer.release()
        } catch (e: Exception) {
            Log.w(TAG, "Error releasing recognizer: ${e.message}")
        }
    }

    companion object {
        private const val TAG = "LocalTranscriber"
        private val CANARY_LANGS = setOf("en", "es", "de", "fr")

        fun resolveActiveModel(ctx: Context, preferredModelId: String): LocalAsrModel? {
            if (preferredModelId.isNotBlank()) {
                val chosen = ModelCatalog.findById(preferredModelId)
                    ?: ModelCatalog.findByArchive(preferredModelId)
                if (chosen != null && ModelDownloader.isInstalled(ctx, chosen)) {
                    return chosen
                }
            }
            return ModelDownloader.installedModels(ctx).firstOrNull()
        }

        fun create(
            ctx: Context,
            model: LocalAsrModel,
            language: DictationLanguage,
        ): LocalTranscriber? {
            val dir = ModelDownloader.modelDir(ctx, model)
            if (!dir.exists()) {
                Log.e(TAG, "Model directory missing: $dir")
                return null
            }

            val threads = Runtime.getRuntime().availableProcessors().coerceIn(2, 4)
            val config = buildRecognizerConfig(dir, model.architecture, language, threads) ?: run {
                Log.e(TAG, "Could not build recognizer config for ${model.archive}")
                return null
            }

            return try {
                val recognizer = OfflineRecognizer(assetManager = null, config = config)
                Log.i(TAG, "Loaded local model=${model.id} (${model.archive}) lang=${language.code} threads=$threads")
                LocalTranscriber(recognizer, model.archive, language)
            } catch (e: Throwable) {
                Log.e(TAG, "Failed to load local model ${model.archive}: ${e.message}", e)
                null
            }
        }

        internal fun buildRecognizerConfig(
            dir: File,
            hintArch: ModelArchitecture?,
            language: DictationLanguage,
            numThreads: Int = 4,
        ): OfflineRecognizerConfig? {
            val tokens = dir.listFiles()?.firstOrNull { it.name.endsWith("tokens.txt") }?.absolutePath
                ?: return null

            val arch = hintArch ?: inferArchitecture(dir) ?: return null

            val modelConfig = when (arch) {
                ModelArchitecture.MOONSHINE_V2 -> {
                    val encoder = findFile(dir, "encoder") ?: return null
                    val mergedDecoder = findFile(dir, "merged") ?: return null
                    OfflineModelConfig(
                        moonshine = OfflineMoonshineModelConfig(
                            encoder = encoder,
                            mergedDecoder = mergedDecoder,
                        ),
                        tokens = tokens,
                        numThreads = numThreads,
                    )
                }

                ModelArchitecture.NEMO_CANARY -> {
                    val encoder = findFile(dir, "encoder") ?: return null
                    val decoder = findFile(dir, "decoder") ?: return null
                    val canaryLang = resolveCanaryLanguage(language)
                    OfflineModelConfig(
                        canary = OfflineCanaryModelConfig(
                            encoder = encoder,
                            decoder = decoder,
                            srcLang = canaryLang,
                            tgtLang = canaryLang,
                            usePnc = true,
                        ),
                        tokens = tokens,
                        numThreads = numThreads,
                    )
                }

                ModelArchitecture.NEMO_TRANSDUCER -> {
                    val encoder = findFile(dir, "encoder") ?: return null
                    val decoder = findFile(dir, "decoder") ?: return null
                    val joiner = findFile(dir, "joiner") ?: return null
                    OfflineModelConfig(
                        transducer = OfflineTransducerModelConfig(
                            encoder = encoder,
                            decoder = decoder,
                            joiner = joiner,
                        ),
                        tokens = tokens,
                        numThreads = numThreads,
                        modelType = "nemo_transducer",
                    )
                }

                ModelArchitecture.WHISPER -> {
                    val encoder = findFile(dir, "encoder") ?: return null
                    val decoder = findFile(dir, "decoder") ?: return null
                    val whisperLang = if (dir.name.contains(".en")) "en" else language.whisperCode
                    OfflineModelConfig(
                        whisper = OfflineWhisperModelConfig(
                            encoder = encoder,
                            decoder = decoder,
                            language = whisperLang,
                            task = "transcribe",
                        ),
                        tokens = tokens,
                        numThreads = numThreads,
                        modelType = "whisper",
                    )
                }

                ModelArchitecture.NEMO_CTC -> {
                    val modelFile = findFile(dir, "model") ?: return null
                    OfflineModelConfig(
                        nemo = OfflineNemoEncDecCtcModelConfig(model = modelFile),
                        tokens = tokens,
                        numThreads = numThreads,
                    )
                }
            }

            return OfflineRecognizerConfig(modelConfig = modelConfig)
        }

        internal fun resolveCanaryLanguage(language: DictationLanguage): String {
            val code = language.code.lowercase()
            return if (code in CANARY_LANGS) code else "es"
        }

        internal fun inferArchitecture(dir: File): ModelArchitecture? {
            val name = dir.name.lowercase()
            if (name.contains("canary")) return ModelArchitecture.NEMO_CANARY
            if (findFile(dir, "merged") != null) return ModelArchitecture.MOONSHINE_V2
            if (findFile(dir, "joiner") != null) return ModelArchitecture.NEMO_TRANSDUCER
            if (name.contains("whisper") || (findFile(dir, "encoder") != null && findFile(dir, "decoder") != null)) {
                return ModelArchitecture.WHISPER
            }
            if (findFile(dir, "model") != null) return ModelArchitecture.NEMO_CTC
            return null
        }

        internal fun findFile(dir: File, keyword: String): String? {
            val candidates = dir.listFiles()?.filter {
                (it.name.endsWith(".onnx") || it.name.endsWith(".ort")) &&
                    it.name.contains(keyword, ignoreCase = true)
            } ?: return null
            return candidates.firstOrNull { it.name.contains("int8", ignoreCase = true) }?.absolutePath
                ?: candidates.firstOrNull()?.absolutePath
        }
    }
}

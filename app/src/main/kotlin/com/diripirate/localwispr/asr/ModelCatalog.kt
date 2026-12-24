package com.diripirate.localwispr.asr

import com.diripirate.localwispr.data.DictationLanguage

enum class ModelArchitecture {
    NEMO_TRANSDUCER,
    NEMO_CANARY,
    MOONSHINE_V2,
    WHISPER,
    NEMO_CTC,
}

data class LocalAsrModel(
    val id: String,
    val name: String,
    val archive: String,
    val sizeMb: Int,
    val architecture: ModelArchitecture,
    val badge: String,
    val summary: String,
    val supportedLanguages: Set<String>, // empty = 99+ languages (auto/all)
    val supportsExplicitLanguage: Boolean,
    val hasAutoPunctuation: Boolean,
    val recommended: Boolean = false,
) {
    val downloadUrl: String
        get() = "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/$archive.tar.bz2"

    fun supportsLanguage(lang: DictationLanguage): Boolean {
        if (lang == DictationLanguage.AUTO) return true
        if (supportedLanguages.isEmpty()) return true
        return lang.code in supportedLanguages
    }
}

/**
 * Curated, verified optimal 2026 local ASR models hosted on k2-fsa/sherpa-onnx (asr-models release).
 * Every archive name and size has been verified against the upstream release assets.
 */
object ModelCatalog {
    val models: List<LocalAsrModel> = listOf(
        LocalAsrModel(
            id = "parakeet-ultra",
            name = "Parakeet TDT 0.6B Ultra",
            archive = "sherpa-onnx-nemo-parakeet-tdt-0.6b-ultra-int8",
            sizeMb = 465,
            architecture = ModelArchitecture.NEMO_TRANSDUCER,
            badge = "Recomendado",
            summary = "Evolución de Parakeet v3 (25 idiomas) · Mayor precisión en Español e Inglés · Puntuación automática",
            supportedLanguages = setOf("es", "en", "fr", "de", "it", "pt"),
            supportsExplicitLanguage = false,
            hasAutoPunctuation = true,
            recommended = true,
        ),
        LocalAsrModel(
            id = "parakeet-v3",
            name = "Parakeet TDT 0.6B v3",
            archive = "sherpa-onnx-nemo-parakeet-tdt-0.6b-v3-int8",
            sizeMb = 464,
            architecture = ModelArchitecture.NEMO_TRANSDUCER,
            badge = "25 idiomas",
            summary = "25 idiomas (ES, EN, FR, DE, IT, PT…) · Puntuación automática · Rápido y muy preciso",
            supportedLanguages = setOf("es", "en", "fr", "de", "it", "pt"),
            supportsExplicitLanguage = false,
            hasAutoPunctuation = true,
            recommended = false,
        ),
        LocalAsrModel(
            id = "moonshine-es",
            name = "Moonshine v2 Español",
            archive = "sherpa-onnx-moonshine-base-es-quantized-2026-02-27",
            sizeMb = 48,
            architecture = ModelArchitecture.MOONSHINE_V2,
            badge = "Ultra ligero",
            summary = "Solo Español · Solo 48 MB · Instantáneo incluso en teléfonos modestos",
            supportedLanguages = setOf("es"),
            supportsExplicitLanguage = false,
            hasAutoPunctuation = true,
            recommended = false,
        ),
        LocalAsrModel(
            id = "canary-180m",
            name = "Canary 180M Flash",
            archive = "sherpa-onnx-nemo-canary-180m-flash-en-es-de-fr-int8",
            sizeMb = 146,
            architecture = ModelArchitecture.NEMO_CANARY,
            badge = "Equilibrado",
            summary = "ES, EN, DE, FR · Selector de idioma nativo · Puntuación y mayúsculas",
            supportedLanguages = setOf("es", "en", "de", "fr"),
            supportsExplicitLanguage = true,
            hasAutoPunctuation = true,
        ),
        LocalAsrModel(
            id = "fastconformer-es",
            name = "FastConformer Español",
            archive = "sherpa-onnx-nemo-fast-conformer-transducer-es-1424-int8",
            sizeMb = 102,
            architecture = ModelArchitecture.NEMO_TRANSDUCER,
            badge = "Solo ES",
            summary = "NVIDIA NeMo especializado en Español · Muy veloz y bajo consumo",
            supportedLanguages = setOf("es"),
            supportsExplicitLanguage = false,
            hasAutoPunctuation = false,
        ),
        LocalAsrModel(
            id = "whisper-turbo",
            name = "Whisper Large v3 Turbo",
            archive = "sherpa-onnx-whisper-turbo",
            sizeMb = 537,
            architecture = ModelArchitecture.WHISPER,
            badge = "99 idiomas",
            summary = "ES, EN, CA y 96 idiomas más · Cambio de idioma real desde Ajustes",
            supportedLanguages = emptySet(),
            supportsExplicitLanguage = true,
            hasAutoPunctuation = true,
        ),
        LocalAsrModel(
            id = "whisper-base",
            name = "Whisper Base Multilingüe",
            archive = "sherpa-onnx-whisper-base",
            sizeMb = 197,
            architecture = ModelArchitecture.WHISPER,
            badge = "Compacto",
            summary = "99 idiomas (ES, EN, CA…) · Más ligero que Turbo con idioma configurable",
            supportedLanguages = emptySet(),
            supportsExplicitLanguage = true,
            hasAutoPunctuation = true,
        ),
        LocalAsrModel(
            id = "moonshine-en",
            name = "Moonshine v2 English",
            archive = "sherpa-onnx-moonshine-base-en-quantized-2026-02-27",
            sizeMb = 106,
            architecture = ModelArchitecture.MOONSHINE_V2,
            badge = "Solo EN",
            summary = "Solo Inglés · Ultra rápido y compacto",
            supportedLanguages = setOf("en"),
            supportsExplicitLanguage = false,
            hasAutoPunctuation = true,
        ),
    )

    fun findById(id: String): LocalAsrModel? = models.firstOrNull { it.id == id }
    fun findByArchive(archive: String): LocalAsrModel? = models.firstOrNull { it.archive == archive }

    /**
     * Splits catalog models into downloaded/installed models first and remaining models second,
     * preserving the original catalog order within each group. When a model is deleted it
     * automatically returns to its original position in the non-downloaded list.
     */
    fun partitionByInstalled(
        downloadStates: Map<String, DownloadState>,
    ): Pair<List<LocalAsrModel>, List<LocalAsrModel>> =
        models.partition { downloadStates[it.id] is DownloadState.Installed }

    /**
     * Returns all catalog models with installed ones pinned at the top in their original catalog
     * order, followed by non-installed models in their original catalog order.
     */
    fun orderedModels(downloadStates: Map<String, DownloadState>): List<LocalAsrModel> {
        val (installed, available) = partitionByInstalled(downloadStates)
        return installed + available
    }
}

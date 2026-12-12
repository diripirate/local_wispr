package com.diripirate.localwispr.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class TranscriptionMode(val id: String) {
    LOCAL("local"),
    GEMINI_CLOUD("gemini_cloud");

    companion object {
        fun fromId(id: String?): TranscriptionMode =
            entries.firstOrNull { it.id == id } ?: LOCAL
    }
}

enum class GeminiCloudMode(val id: String) {
    LIVE_STREAM("live_stream"),
    BATCH_REST("batch_rest");

    companion object {
        fun fromId(id: String?): GeminiCloudMode =
            entries.firstOrNull { it.id == id } ?: LIVE_STREAM
    }
}

enum class PolishStyle(val id: String, val label: String, val description: String) {
    VERBATIM("verbatim", "Literal", "Sin reescritura IA; inserta la transcripción tal cual."),
    NATURAL("natural", "Natural (Wispr)", "Elimina muletillas, corrige puntuación y autocorrecciones manteniendo tu tono."),
    CASUAL("casual", "Mensaje casual", "Ágil y natural para WhatsApp, Telegram o chats."),
    PROFESSIONAL("professional", "Profesional", "Redacción limpia y formal para correos o trabajo.");

    companion object {
        fun fromId(id: String?): PolishStyle =
            entries.firstOrNull { it.id == id } ?: NATURAL
    }
}

enum class DictationLanguage(
    val code: String,
    val whisperCode: String,
    val bcp47: String?,
    val shortBadge: String,
    val displayName: String,
    val englishName: String,
) {
    ES("es", "es", "es-ES", "ES", "Español", "Spanish"),
    AUTO("auto", "", null, "AUTO", "Automático", "Auto-detect"),
    EN("en", "en", "en-US", "EN", "Inglés", "English"),
    CA("ca", "ca", "ca-ES", "CA", "Catalán", "Catalan"),
    FR("fr", "fr", "fr-FR", "FR", "Francés", "French"),
    DE("de", "de", "de-DE", "DE", "Alemán", "German"),
    IT("it", "it", "it-IT", "IT", "Italiano", "Italian"),
    PT("pt", "pt", "pt-PT", "PT", "Portugués", "Portuguese");

    companion object {
        fun fromCode(code: String?): DictationLanguage =
            entries.firstOrNull { it.code.equals(code, ignoreCase = true) } ?: ES
    }
}

data class WisprSettings(
    val transcriptionMode: TranscriptionMode = TranscriptionMode.LOCAL,
    val language: DictationLanguage = DictationLanguage.ES,
    val selectedLocalModelId: String = "",
    val showOnlyWhenEditing: Boolean = true,
    val hapticFeedback: Boolean = true,
    val geminiApiKey: String = "",
    val geminiCloudMode: GeminiCloudMode = GeminiCloudMode.LIVE_STREAM,
    val geminiLiveModel: String = DEFAULT_GEMINI_LIVE_MODEL,
    val geminiRestModel: String = DEFAULT_GEMINI_REST_MODEL,
    val geminiSmartTranscription: Boolean = true,
    val enableGeminiPolish: Boolean = false,
    val polishStyle: PolishStyle = PolishStyle.NATURAL,
    val useScreenContext: Boolean = false,
    val customVocabulary: String = "",
    val autoFallbackToLocal: Boolean = true,
    val bubbleOnRightEdge: Boolean = true,
    val bubbleYFraction: Float = 0.62f,
) {
    fun parsedVocabulary(): List<String> = customVocabulary
        .split('\n', ',', ';')
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .distinct()
        .take(1000)

    companion object {
        const val DEFAULT_GEMINI_LIVE_MODEL = "gemini-transcribe-live-1"
        const val DEFAULT_GEMINI_REST_MODEL = "gemini-3.5-flash-lite"
    }
}

object AppSettings {
    private const val PREFS_NAME = "local_wispr_prefs"

    private const val KEY_MODE = "transcription_mode"
    private const val KEY_LANGUAGE = "dictation_language"
    private const val KEY_LOCAL_MODEL = "selected_local_model"
    private const val KEY_SHOW_ONLY_EDITING = "show_only_when_editing"
    private const val KEY_HAPTIC = "haptic_feedback"
    private const val KEY_GEMINI_API_KEY = "gemini_api_key"
    private const val KEY_GEMINI_CLOUD_MODE = "gemini_cloud_mode"
    private const val KEY_GEMINI_LIVE_MODEL = "gemini_live_model"
    private const val KEY_GEMINI_REST_MODEL = "gemini_rest_model"
    private const val KEY_GEMINI_SMART = "gemini_smart_transcription"
    private const val KEY_ENABLE_POLISH = "enable_gemini_polish"
    private const val KEY_POLISH_STYLE = "polish_style"
    private const val KEY_SCREEN_CONTEXT = "use_screen_context"
    private const val KEY_CUSTOM_VOCAB = "custom_vocabulary"
    private const val KEY_AUTO_FALLBACK = "auto_fallback_local"
    private const val KEY_BUBBLE_RIGHT = "bubble_on_right"
    private const val KEY_BUBBLE_Y = "bubble_y_fraction"

    private val _state = MutableStateFlow(WisprSettings())
    val state: StateFlow<WisprSettings> = _state.asStateFlow()

    @Volatile
    private var initialized = false

    private fun prefs(ctx: Context): SharedPreferences =
        ctx.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun load(ctx: Context): WisprSettings {
        val p = prefs(ctx)
        val loaded = WisprSettings(
            transcriptionMode = TranscriptionMode.fromId(p.getString(KEY_MODE, TranscriptionMode.LOCAL.id)),
            language = DictationLanguage.fromCode(p.getString(KEY_LANGUAGE, DictationLanguage.ES.code)),
            selectedLocalModelId = p.getString(KEY_LOCAL_MODEL, "") ?: "",
            showOnlyWhenEditing = p.getBoolean(KEY_SHOW_ONLY_EDITING, true),
            hapticFeedback = p.getBoolean(KEY_HAPTIC, true),
            geminiApiKey = p.getString(KEY_GEMINI_API_KEY, "") ?: "",
            geminiCloudMode = GeminiCloudMode.fromId(p.getString(KEY_GEMINI_CLOUD_MODE, GeminiCloudMode.LIVE_STREAM.id)),
            geminiLiveModel = p.getString(KEY_GEMINI_LIVE_MODEL, WisprSettings.DEFAULT_GEMINI_LIVE_MODEL)
                ?.takeIf { it.isNotBlank() } ?: WisprSettings.DEFAULT_GEMINI_LIVE_MODEL,
            geminiRestModel = p.getString(KEY_GEMINI_REST_MODEL, WisprSettings.DEFAULT_GEMINI_REST_MODEL)
                ?.takeIf { it.isNotBlank() } ?: WisprSettings.DEFAULT_GEMINI_REST_MODEL,
            geminiSmartTranscription = p.getBoolean(KEY_GEMINI_SMART, true),
            enableGeminiPolish = p.getBoolean(KEY_ENABLE_POLISH, false),
            polishStyle = PolishStyle.fromId(p.getString(KEY_POLISH_STYLE, PolishStyle.NATURAL.id)),
            useScreenContext = p.getBoolean(KEY_SCREEN_CONTEXT, false),
            customVocabulary = p.getString(KEY_CUSTOM_VOCAB, "") ?: "",
            autoFallbackToLocal = p.getBoolean(KEY_AUTO_FALLBACK, true),
            bubbleOnRightEdge = p.getBoolean(KEY_BUBBLE_RIGHT, true),
            bubbleYFraction = p.getFloat(KEY_BUBBLE_Y, 0.62f).coerceIn(0.12f, 0.88f),
        )
        _state.value = loaded
        initialized = true
        return loaded
    }

    fun current(ctx: Context): WisprSettings =
        if (initialized) _state.value else load(ctx)

    fun update(ctx: Context, transform: (WisprSettings) -> WisprSettings): WisprSettings {
        val updated = transform(current(ctx))
        save(ctx, updated)
        return updated
    }

    fun save(ctx: Context, settings: WisprSettings) {
        _state.value = settings
        initialized = true
        prefs(ctx).edit()
            .putString(KEY_MODE, settings.transcriptionMode.id)
            .putString(KEY_LANGUAGE, settings.language.code)
            .putString(KEY_LOCAL_MODEL, settings.selectedLocalModelId)
            .putBoolean(KEY_SHOW_ONLY_EDITING, settings.showOnlyWhenEditing)
            .putBoolean(KEY_HAPTIC, settings.hapticFeedback)
            .putString(KEY_GEMINI_API_KEY, settings.geminiApiKey.trim())
            .putString(KEY_GEMINI_CLOUD_MODE, settings.geminiCloudMode.id)
            .putString(KEY_GEMINI_LIVE_MODEL, settings.geminiLiveModel.trim().ifBlank { WisprSettings.DEFAULT_GEMINI_LIVE_MODEL })
            .putString(KEY_GEMINI_REST_MODEL, settings.geminiRestModel.trim().ifBlank { WisprSettings.DEFAULT_GEMINI_REST_MODEL })
            .putBoolean(KEY_GEMINI_SMART, settings.geminiSmartTranscription)
            .putBoolean(KEY_ENABLE_POLISH, settings.enableGeminiPolish)
            .putString(KEY_POLISH_STYLE, settings.polishStyle.id)
            .putBoolean(KEY_SCREEN_CONTEXT, settings.useScreenContext)
            .putString(KEY_CUSTOM_VOCAB, settings.customVocabulary)
            .putBoolean(KEY_AUTO_FALLBACK, settings.autoFallbackToLocal)
            .putBoolean(KEY_BUBBLE_RIGHT, settings.bubbleOnRightEdge)
            .putFloat(KEY_BUBBLE_Y, settings.bubbleYFraction.coerceIn(0.12f, 0.88f))
            .apply()
    }
}

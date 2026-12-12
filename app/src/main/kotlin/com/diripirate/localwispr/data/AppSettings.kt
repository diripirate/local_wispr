package com.diripirate.localwispr.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject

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

enum class BubbleIconStyle(val id: String, val label: String) {
    MICROPHONE("mic", "Micrófono"),
    APP_LOGO("logo", "Logo de la app");

    companion object {
        fun fromId(id: String?): BubbleIconStyle =
            entries.firstOrNull { it.id == id } ?: MICROPHONE
    }
}

enum class BubbleShape(val id: String, val label: String) {
    CIRCLE("circle", "Redondo"),
    ROUNDED_SQUARE("rounded_square", "Cuadrado redondeado");

    companion object {
        fun fromId(id: String?): BubbleShape =
            entries.firstOrNull { it.id == id } ?: CIRCLE
    }
}

enum class WritingStyle(val id: String, val label: String, val description: String) {
    NORMAL(
        id = "normal",
        label = "Normal",
        description = "Puntuación estándar con signos de apertura (¡ ¿) y punto final.",
    ),
    INFORMAL(
        id = "informal",
        label = "Informal",
        description = "Sin signos de apertura (¡ ¿) y quitando el último punto final del mensaje.",
    );

    companion object {
        fun fromId(id: String?): WritingStyle =
            entries.firstOrNull { it.id == id } ?: NORMAL
    }
}

enum class AppCategory(val label: String) {
    MESSAGING("Mensajería"),
    EMAIL("Correo electrónico"),
}

data class KnownApp(
    val id: String,
    val name: String,
    val category: AppCategory,
    val packageNames: Set<String>,
)

/**
 * Curated catalog of popular Android messaging and email apps so per-app writing style rules
 * work without needing the invasive QUERY_ALL_PACKAGES permission.
 */
object KnownAppsCatalog {
    val apps: List<KnownApp> = listOf(
        // Messaging
        KnownApp("whatsapp", "WhatsApp", AppCategory.MESSAGING, setOf("com.whatsapp", "com.whatsapp.w4b")),
        KnownApp(
            "telegram",
            "Telegram",
            AppCategory.MESSAGING,
            setOf("org.telegram.messenger", "org.telegram.messenger.web", "org.thunderdog.challegram"),
        ),
        KnownApp("signal", "Signal", AppCategory.MESSAGING, setOf("org.thoughtcrime.securesms")),
        KnownApp("threema", "Threema", AppCategory.MESSAGING, setOf("ch.threema.app")),
        KnownApp("instagram", "Instagram", AppCategory.MESSAGING, setOf("com.instagram.android")),
        KnownApp("messenger", "Messenger", AppCategory.MESSAGING, setOf("com.facebook.orca")),
        KnownApp("discord", "Discord", AppCategory.MESSAGING, setOf("com.discord")),
        KnownApp("slack", "Slack", AppCategory.MESSAGING, setOf("com.Slack")),
        KnownApp("teams", "Microsoft Teams", AppCategory.MESSAGING, setOf("com.microsoft.teams")),
        KnownApp(
            "sms",
            "Mensajes (SMS)",
            AppCategory.MESSAGING,
            setOf("com.google.android.apps.messaging", "com.samsung.android.messaging"),
        ),
        // Email
        KnownApp("gmail", "Gmail", AppCategory.EMAIL, setOf("com.google.android.gm")),
        KnownApp("outlook", "Outlook", AppCategory.EMAIL, setOf("com.microsoft.office.outlook")),
        KnownApp("protonmail", "Proton Mail", AppCategory.EMAIL, setOf("ch.protonmail.android")),
        KnownApp("samsung_mail", "Samsung Email", AppCategory.EMAIL, setOf("com.samsung.android.email.provider")),
        KnownApp("thunderbird", "Thunderbird / K-9", AppCategory.EMAIL, setOf("net.thunderbird.android", "com.fsck.k9")),
        KnownApp("spark", "Spark Mail", AppCategory.EMAIL, setOf("com.readdle.spark")),
    )

    fun findByPackage(packageName: String?): KnownApp? {
        if (packageName.isNullOrBlank()) return null
        return apps.firstOrNull { packageName in it.packageNames }
    }
}

enum class InsertionTimingMode(val id: String, val label: String, val description: String) {
    ON_STOP(
        id = "on_stop",
        label = "Al detener el dictado",
        description = "Inserta todo el texto junto cuando vuelves a tocar el botón o Listo ✓.",
    ),
    ON_PAUSE(
        id = "on_pause",
        label = "Al hacer pausas",
        description = "Va escribiendo cada frase automáticamente al detectar una pausa mientras sigues hablando.",
    );

    companion object {
        fun fromId(id: String?): InsertionTimingMode =
            entries.firstOrNull { it.id == id } ?: ON_STOP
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
    val alwaysCopyToClipboard: Boolean = false,
    val bubbleSizeDp: Int = DEFAULT_BUBBLE_SIZE_DP,
    val bubbleAlpha: Float = DEFAULT_BUBBLE_ALPHA,
    val bubbleIconStyle: BubbleIconStyle = BubbleIconStyle.MICROPHONE,
    val bubbleShape: BubbleShape = BubbleShape.CIRCLE,
    val defaultWritingStyle: WritingStyle = WritingStyle.NORMAL,
    val appWritingStyleOverrides: Map<String, WritingStyle> = emptyMap(),
    val insertionTimingMode: InsertionTimingMode = InsertionTimingMode.ON_STOP,
    val pauseDurationMs: Int = DEFAULT_PAUSE_DURATION_MS,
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

    fun writingStyleForPackage(packageName: String?): WritingStyle {
        val known = KnownAppsCatalog.findByPackage(packageName)
        if (known != null) {
            appWritingStyleOverrides[known.id]?.let { return it }
        }
        return defaultWritingStyle
    }

    companion object {
        const val DEFAULT_GEMINI_LIVE_MODEL = "gemini-transcribe-live-1"
        const val DEFAULT_GEMINI_REST_MODEL = "gemini-3.5-flash-lite"
        const val DEFAULT_BUBBLE_SIZE_DP = 48
        const val MIN_BUBBLE_SIZE_DP = 36
        const val MAX_BUBBLE_SIZE_DP = 72
        const val DEFAULT_BUBBLE_ALPHA = 0.92f
        const val MIN_BUBBLE_ALPHA = 0.25f
        const val MAX_BUBBLE_ALPHA = 1.0f
        const val DEFAULT_PAUSE_DURATION_MS = 1200

        internal fun encodeAppStyles(map: Map<String, WritingStyle>): String {
            val obj = JSONObject()
            map.forEach { (k, v) -> obj.put(k, v.id) }
            return obj.toString()
        }

        internal fun decodeAppStyles(raw: String?): Map<String, WritingStyle> {
            if (raw.isNullOrBlank()) return emptyMap()
            return try {
                val obj = JSONObject(raw)
                val out = linkedMapOf<String, WritingStyle>()
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val value = obj.optString(key, "")
                    if (value.isNotEmpty()) {
                        out[key] = WritingStyle.fromId(value)
                    }
                }
                out
            } catch (_: Exception) {
                emptyMap()
            }
        }
    }
}

object AppSettings {
    private const val PREFS_NAME = "local_wispr_prefs"

    private const val KEY_MODE = "transcription_mode"
    private const val KEY_LANGUAGE = "dictation_language"
    private const val KEY_LOCAL_MODEL = "selected_local_model"
    private const val KEY_SHOW_ONLY_EDITING = "show_only_when_editing"
    private const val KEY_HAPTIC = "haptic_feedback"
    private const val KEY_ALWAYS_CLIPBOARD = "always_copy_clipboard"
    private const val KEY_BUBBLE_SIZE_DP = "bubble_size_dp"
    private const val KEY_BUBBLE_ALPHA = "bubble_alpha"
    private const val KEY_BUBBLE_ICON = "bubble_icon_style"
    private const val KEY_BUBBLE_SHAPE = "bubble_shape"
    private const val KEY_DEFAULT_WRITING_STYLE = "default_writing_style"
    private const val KEY_APP_WRITING_STYLES = "app_writing_styles_json"
    private const val KEY_INSERTION_TIMING = "insertion_timing_mode"
    private const val KEY_PAUSE_DURATION_MS = "pause_duration_ms"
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
            alwaysCopyToClipboard = p.getBoolean(KEY_ALWAYS_CLIPBOARD, false),
            bubbleSizeDp = p.getInt(KEY_BUBBLE_SIZE_DP, WisprSettings.DEFAULT_BUBBLE_SIZE_DP)
                .coerceIn(WisprSettings.MIN_BUBBLE_SIZE_DP, WisprSettings.MAX_BUBBLE_SIZE_DP),
            bubbleAlpha = p.getFloat(KEY_BUBBLE_ALPHA, WisprSettings.DEFAULT_BUBBLE_ALPHA)
                .coerceIn(WisprSettings.MIN_BUBBLE_ALPHA, WisprSettings.MAX_BUBBLE_ALPHA),
            bubbleIconStyle = BubbleIconStyle.fromId(p.getString(KEY_BUBBLE_ICON, BubbleIconStyle.MICROPHONE.id)),
            bubbleShape = BubbleShape.fromId(p.getString(KEY_BUBBLE_SHAPE, BubbleShape.CIRCLE.id)),
            defaultWritingStyle = WritingStyle.fromId(p.getString(KEY_DEFAULT_WRITING_STYLE, WritingStyle.NORMAL.id)),
            appWritingStyleOverrides = WisprSettings.decodeAppStyles(p.getString(KEY_APP_WRITING_STYLES, null)),
            insertionTimingMode = InsertionTimingMode.fromId(p.getString(KEY_INSERTION_TIMING, InsertionTimingMode.ON_STOP.id)),
            pauseDurationMs = p.getInt(KEY_PAUSE_DURATION_MS, WisprSettings.DEFAULT_PAUSE_DURATION_MS)
                .coerceIn(600, 2500),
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
        val clamped = settings.copy(
            bubbleSizeDp = settings.bubbleSizeDp.coerceIn(WisprSettings.MIN_BUBBLE_SIZE_DP, WisprSettings.MAX_BUBBLE_SIZE_DP),
            bubbleAlpha = settings.bubbleAlpha.coerceIn(WisprSettings.MIN_BUBBLE_ALPHA, WisprSettings.MAX_BUBBLE_ALPHA),
            pauseDurationMs = settings.pauseDurationMs.coerceIn(600, 2500),
            bubbleYFraction = settings.bubbleYFraction.coerceIn(0.12f, 0.88f),
        )
        _state.value = clamped
        initialized = true
        prefs(ctx).edit()
            .putString(KEY_MODE, clamped.transcriptionMode.id)
            .putString(KEY_LANGUAGE, clamped.language.code)
            .putString(KEY_LOCAL_MODEL, clamped.selectedLocalModelId)
            .putBoolean(KEY_SHOW_ONLY_EDITING, clamped.showOnlyWhenEditing)
            .putBoolean(KEY_HAPTIC, clamped.hapticFeedback)
            .putBoolean(KEY_ALWAYS_CLIPBOARD, clamped.alwaysCopyToClipboard)
            .putInt(KEY_BUBBLE_SIZE_DP, clamped.bubbleSizeDp)
            .putFloat(KEY_BUBBLE_ALPHA, clamped.bubbleAlpha)
            .putString(KEY_BUBBLE_ICON, clamped.bubbleIconStyle.id)
            .putString(KEY_BUBBLE_SHAPE, clamped.bubbleShape.id)
            .putString(KEY_DEFAULT_WRITING_STYLE, clamped.defaultWritingStyle.id)
            .putString(KEY_APP_WRITING_STYLES, WisprSettings.encodeAppStyles(clamped.appWritingStyleOverrides))
            .putString(KEY_INSERTION_TIMING, clamped.insertionTimingMode.id)
            .putInt(KEY_PAUSE_DURATION_MS, clamped.pauseDurationMs)
            .putString(KEY_GEMINI_API_KEY, clamped.geminiApiKey.trim())
            .putString(KEY_GEMINI_CLOUD_MODE, clamped.geminiCloudMode.id)
            .putString(KEY_GEMINI_LIVE_MODEL, clamped.geminiLiveModel.trim().ifBlank { WisprSettings.DEFAULT_GEMINI_LIVE_MODEL })
            .putString(KEY_GEMINI_REST_MODEL, clamped.geminiRestModel.trim().ifBlank { WisprSettings.DEFAULT_GEMINI_REST_MODEL })
            .putBoolean(KEY_GEMINI_SMART, clamped.geminiSmartTranscription)
            .putBoolean(KEY_ENABLE_POLISH, clamped.enableGeminiPolish)
            .putString(KEY_POLISH_STYLE, clamped.polishStyle.id)
            .putBoolean(KEY_SCREEN_CONTEXT, clamped.useScreenContext)
            .putString(KEY_CUSTOM_VOCAB, clamped.customVocabulary)
            .putBoolean(KEY_AUTO_FALLBACK, clamped.autoFallbackToLocal)
            .putBoolean(KEY_BUBBLE_RIGHT, clamped.bubbleOnRightEdge)
            .putFloat(KEY_BUBBLE_Y, clamped.bubbleYFraction)
            .apply()
    }
}

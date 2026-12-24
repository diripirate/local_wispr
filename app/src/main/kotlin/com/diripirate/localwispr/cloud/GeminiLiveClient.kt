package com.diripirate.localwispr.cloud

import com.diripirate.localwispr.data.DictationLanguage
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.Base64
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Native Google Gemini speech-to-text client:
 * - Real-time streaming via Gemini Live API (`gemini-transcribe-live-1`) with optional
 *   Smart Transcription (Wispr-like filler removal & formatting) and custom vocabulary.
 * - Batch/fallback REST transcription via Gemini `generateContent` (`gemini-3.5-flash-lite` or `gemini-transcribe-1`).
 */
object GeminiLiveClient {
    private const val WS_ENDPOINT =
        "wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent"
    private const val REST_BASE =
        "https://generativelanguage.googleapis.com/v1beta/models"

    private const val MAX_PRE_SETUP_CHUNKS = 150
    private const val FINISH_TIMEOUT_MS = 5000L

    private val wsClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .pingInterval(20, TimeUnit.SECONDS)
        .build()

    private val restClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .build()

    private val scheduler = Executors.newSingleThreadScheduledExecutor { r ->
        Thread(r, "gemini-live-timer").apply { isDaemon = true }
    }

    interface StreamListener {
        fun onReady() {}
        fun onTranscriptUpdate(committed: String, interim: String)
        fun onSegmentCommitted(newSegment: String) {}
        fun onFinalized(fullText: String)
        fun onError(message: String, partialCommitted: String)
    }

    data class RestResult(val text: String?, val error: String?)

    sealed class ServerEvent {
        data object SetupComplete : ServerEvent()
        data class Interim(val text: String) : ServerEvent()
        data class FinalSegment(val text: String) : ServerEvent()
        data object GenerationComplete : ServerEvent()
        data class Error(val message: String) : ServerEvent()
    }

    fun normalizeModel(model: String): String {
        val m = model.trim()
        return if (m.startsWith("models/")) m else "models/$m"
    }

    fun buildSetupJson(
        model: String,
        languageBcp47: String?,
        smartMode: Boolean = true,
        customVocabulary: List<String> = emptyList(),
    ): String {
        val transcriptionCfg = JSONObject().apply {
            if (!languageBcp47.isNullOrBlank()) {
                put("languageCodes", JSONArray().put(languageBcp47))
            }
            if (smartMode) {
                put("mode", "SMART")
            }
            if (customVocabulary.isNotEmpty()) {
                val vocabArr = JSONArray()
                customVocabulary.take(1000).forEach { vocabArr.put(it) }
                put("customVocabulary", vocabArr)
            }
        }
        val setup = JSONObject().apply {
            put("model", normalizeModel(model))
            put("generationConfig", JSONObject().apply {
                put("responseModalities", JSONArray().put("TEXT"))
            })
            put("inputAudioTranscription", transcriptionCfg)
        }
        return JSONObject().put("setup", setup).toString()
    }

    fun buildAudioChunkJson(pcm: ByteArray, length: Int = pcm.size): String {
        val slice = if (length == pcm.size) pcm else pcm.copyOf(length)
        val encoded = Base64.getEncoder().encodeToString(slice)
        val audio = JSONObject().apply {
            put("mimeType", "audio/pcm;rate=16000")
            put("data", encoded)
        }
        return JSONObject()
            .put("realtimeInput", JSONObject().put("audio", audio))
            .toString()
    }

    fun buildAudioStreamEndJson(): String =
        JSONObject()
            .put("realtimeInput", JSONObject().put("audioStreamEnd", true))
            .toString()

    fun parseServerMessage(json: String): List<ServerEvent> {
        val events = mutableListOf<ServerEvent>()
        try {
            val obj = JSONObject(json)
            if (obj.has("setupComplete")) {
                events.add(ServerEvent.SetupComplete)
            }
            if (obj.has("error")) {
                val err = obj.optJSONObject("error")
                val msg = err?.optString("message")?.takeIf { it.isNotBlank() } ?: "Error del servidor Gemini"
                events.add(ServerEvent.Error(msg))
            }
            val sc = obj.optJSONObject("serverContent")
            if (sc != null) {
                val interim = sc.optJSONObject("interimInputTranscription")?.optString("text")
                if (!interim.isNullOrEmpty()) {
                    events.add(ServerEvent.Interim(interim))
                }
                val finalTr = sc.optJSONObject("inputTranscription")?.optString("text")
                if (!finalTr.isNullOrEmpty()) {
                    events.add(ServerEvent.FinalSegment(finalTr))
                }
                if (sc.optBoolean("generationComplete", false) || sc.optBoolean("turnComplete", false)) {
                    events.add(ServerEvent.GenerationComplete)
                }
            }
        } catch (_: Exception) {
        }
        return events
    }

    fun parseRestResponse(json: String): RestResult = try {
        val obj = JSONObject(json)
        when {
            obj.has("candidates") -> {
                val candidates = obj.getJSONArray("candidates")
                if (candidates.length() > 0) {
                    val parts = candidates.getJSONObject(0)
                        .optJSONObject("content")
                        ?.optJSONArray("parts")
                    val sb = StringBuilder()
                    if (parts != null) {
                        for (i in 0 until parts.length()) {
                            val part = parts.getJSONObject(i)
                            if (part.optBoolean("thought", false)) continue
                            val t = part.optString("text", "")
                            if (t.isNotEmpty()) sb.append(t)
                        }
                    }
                    val text = sb.toString().trim()
                    if (text.isNotEmpty()) RestResult(text, null)
                    else RestResult(null, "Transcripción vacía")
                } else {
                    RestResult(null, "Sin respuesta de Gemini")
                }
            }
            obj.has("error") -> RestResult(null, obj.getJSONObject("error").optString("message", "Error API Gemini"))
            else -> RestResult(null, "Formato de respuesta desconocido")
        }
    } catch (e: Exception) {
        RestResult(null, e.message ?: "Error al analizar respuesta")
    }

    class LiveSession internal constructor(
        private val model: String,
        private val languageBcp47: String?,
        private val smartMode: Boolean,
        private val customVocabulary: List<String>,
        private val listener: StreamListener,
    ) {
        private var ws: WebSocket? = null
        private val pendingChunks = ArrayDeque<String>()
        private val committedSegments = mutableListOf<String>()
        private var cumulativeSmartText: String = ""
        private var interimText: String = ""
        private var setupComplete = false
        private var finishRequested = false
        private var streamEndSent = false
        private val terminated = AtomicBoolean(false)
        private var finishTimer: ScheduledFuture<*>? = null

        internal fun attach(webSocket: WebSocket) {
            synchronized(this) { ws = webSocket }
        }

        internal fun onOpen(webSocket: WebSocket) {
            if (terminated.get()) {
                webSocket.close(1000, "cancelled")
                return
            }
            webSocket.send(buildSetupJson(model, languageBcp47, smartMode, customVocabulary))
        }

        @Synchronized
        fun sendPcm(pcm: ByteArray, length: Int = pcm.size) {
            if (terminated.get() || finishRequested || length <= 0) return
            val frame = buildAudioChunkJson(pcm, length)
            if (setupComplete) {
                ws?.send(frame)
            } else {
                if (pendingChunks.size >= MAX_PRE_SETUP_CHUNKS) pendingChunks.removeFirst()
                pendingChunks.addLast(frame)
            }
        }

        @Synchronized
        fun finish() {
            if (terminated.get() || finishRequested) return
            finishRequested = true
            if (setupComplete && !streamEndSent) {
                streamEndSent = true
                ws?.send(buildAudioStreamEndJson())
            }
            scheduleFinishTimeout()
        }

        fun cancel() {
            if (!terminated.compareAndSet(false, true)) return
            synchronized(this) {
                finishTimer?.cancel(false)
                finishTimer = null
                pendingChunks.clear()
                ws?.close(1000, "cancelled")
                ws = null
            }
        }

        @Synchronized
        fun currentCommittedText(): String =
            if (smartMode) cumulativeSmartText.trim()
            else committedSegments.joinToString(" ").trim()

        @Synchronized
        fun currentFullText(): String {
            val c = currentCommittedText()
            val i = interimText.trim()
            return when {
                c.isEmpty() -> i
                i.isEmpty() -> c
                smartMode && i.startsWith(c, ignoreCase = true) -> i
                else -> "$c $i"
            }
        }

        internal fun onServerText(raw: String) {
            if (terminated.get()) return
            val events = parseServerMessage(raw)
            var readyCallback = false
            var updatePair: Pair<String, String>? = null
            var committedDelta: String? = null
            var finalizedText: String? = null
            var errorPair: Pair<String, String>? = null

            synchronized(this) {
                if (terminated.get()) return
                for (ev in events) {
                    when (ev) {
                        is ServerEvent.SetupComplete -> {
                            setupComplete = true
                            while (pendingChunks.isNotEmpty()) {
                                ws?.send(pendingChunks.removeFirst())
                            }
                            if (finishRequested && !streamEndSent) {
                                streamEndSent = true
                                ws?.send(buildAudioStreamEndJson())
                                scheduleFinishTimeout()
                            }
                            readyCallback = true
                        }
                        is ServerEvent.Interim -> {
                            interimText = ev.text
                            updatePair = currentCommittedText() to interimText
                        }
                        is ServerEvent.FinalSegment -> {
                            val clean = ev.text.trim()
                            if (clean.isNotEmpty()) {
                                if (smartMode) {
                                    // Per Gemini Live SMART mode spec, inputTranscription returns the cumulative text so far.
                                    val prev = cumulativeSmartText
                                    cumulativeSmartText = clean
                                    val delta = when {
                                        prev.isEmpty() -> clean
                                        clean.startsWith(prev) -> clean.substring(prev.length).trim()
                                        else -> ""
                                    }
                                    if (delta.isNotEmpty()) committedDelta = delta
                                } else {
                                    committedSegments.add(clean)
                                    committedDelta = clean
                                }
                            }
                            interimText = ""
                            updatePair = currentCommittedText() to ""
                        }
                        is ServerEvent.GenerationComplete -> {
                            if (finishRequested && terminated.compareAndSet(false, true)) {
                                finishTimer?.cancel(false)
                                finishTimer = null
                                finalizedText = currentFullText()
                                ws?.close(1000, "done")
                                ws = null
                            }
                        }
                        is ServerEvent.Error -> {
                            if (terminated.compareAndSet(false, true)) {
                                finishTimer?.cancel(false)
                                finishTimer = null
                                errorPair = ev.message to currentFullText()
                                ws?.close(1000, "error")
                                ws = null
                            }
                        }
                    }
                }
            }

            if (readyCallback) listener.onReady()
            updatePair?.let { (c, i) -> listener.onTranscriptUpdate(c, i) }
            committedDelta?.let { listener.onSegmentCommitted(it) }
            finalizedText?.let { listener.onFinalized(it) }
            errorPair?.let { (msg, partial) -> listener.onError(msg, partial) }
        }

        internal fun onFailure(reason: String) {
            if (!terminated.compareAndSet(false, true)) return
            val partial: String
            synchronized(this) {
                finishTimer?.cancel(false)
                finishTimer = null
                partial = currentFullText()
                ws = null
            }
            listener.onError(reason, partial)
        }

        internal fun onClosed(code: Int, reason: String) {
            if (!terminated.compareAndSet(false, true)) return
            var finishText: String? = null
            var errorMsg: String? = null
            val partial: String
            synchronized(this) {
                finishTimer?.cancel(false)
                finishTimer = null
                partial = currentFullText()
                ws = null
                if (finishRequested) {
                    finishText = partial
                } else {
                    errorMsg = reason.ifBlank { "Conexión cerrada ($code)" }
                }
            }
            if (finishText != null) listener.onFinalized(finishText!!)
            else if (errorMsg != null) listener.onError(errorMsg!!, partial)
        }

        private fun scheduleFinishTimeout() {
            finishTimer?.cancel(false)
            finishTimer = scheduler.schedule({
                if (!terminated.compareAndSet(false, true)) return@schedule
                val finalStr: String
                synchronized(this) {
                    finalStr = currentFullText()
                    ws?.close(1000, "timeout_done")
                    ws = null
                }
                listener.onFinalized(finalStr)
            }, FINISH_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        }
    }

    fun startStream(
        apiKey: String,
        model: String,
        language: DictationLanguage,
        smartMode: Boolean = true,
        customVocabulary: List<String> = emptyList(),
        listener: StreamListener,
    ): LiveSession {
        val session = LiveSession(
            model = model,
            languageBcp47 = language.bcp47,
            smartMode = smartMode,
            customVocabulary = customVocabulary,
            listener = listener,
        )
        val request = Request.Builder()
            .url("$WS_ENDPOINT?key=$apiKey")
            .build()
        val webSocket = wsClient.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                session.onOpen(webSocket)
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                session.onServerText(text)
            }

            override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                session.onServerText(bytes.utf8())
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                val msg = t.message ?: response?.message ?: "Error de red"
                session.onFailure(msg)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                session.onClosed(code, reason)
            }
        })
        session.attach(webSocket)
        return session
    }

    internal fun buildRestAudioBody(
        wavBytes: ByteArray,
        language: DictationLanguage,
        smartMode: Boolean,
        customVocabulary: List<String>,
        model: String = com.diripirate.localwispr.data.WisprSettings.DEFAULT_GEMINI_REST_MODEL,
    ): JSONObject {
        val langHint = if (language == DictationLanguage.AUTO) {
            "in the spoken language"
        } else {
            "in ${language.englishName}"
        }
        val styleHint = if (smartMode) {
            "Clean up filler words (um, uh, eh, mmm, o sea), resolve spoken self-corrections naturally, and ALWAYS apply complete natural capitalization and punctuation (commas, periods, and inferred question/exclamation marks, using proper ¿...? and ¡...! in Spanish) while preserving the speaker's exact meaning."
        } else {
            "Transcribe verbatim with accurate sentence capitalization and full natural punctuation (commas, periods, question and exclamation marks)."
        }
        val vocabHint = if (customVocabulary.isNotEmpty()) {
            " Pay special attention to these names/terms: ${customVocabulary.take(100).joinToString(", ")}."
        } else {
            ""
        }
        val prompt = "Transcribe this audio $langHint. $styleHint$vocabHint Output ONLY the transcribed text with no quotes, tags, or commentary."

        val parts = JSONArray().apply {
            put(JSONObject().put("text", prompt))
            put(JSONObject().put("inlineData", JSONObject().apply {
                put("mimeType", "audio/wav")
                put("data", Base64.getEncoder().encodeToString(wavBytes))
            }))
        }
        val genCfg = JSONObject().apply {
            GeminiPostProcessor.thinkingConfigForModel(model)?.let { put("thinkingConfig", it) }
        }
        return JSONObject().apply {
            put("contents", JSONArray().put(JSONObject().put("parts", parts)))
            if (genCfg.length() > 0) {
                put("generationConfig", genCfg)
            }
        }
    }

    fun transcribeWavRest(
        wavBytes: ByteArray,
        apiKey: String,
        model: String,
        language: DictationLanguage,
        smartMode: Boolean = true,
        customVocabulary: List<String> = emptyList(),
        callback: (RestResult) -> Unit,
    ): Call {
        val cleanModel = model.trim().removePrefix("models/")
        val bodyJson = buildRestAudioBody(wavBytes, language, smartMode, customVocabulary, cleanModel)
        val request = Request.Builder()
            .url("$REST_BASE/$cleanModel:generateContent?key=$apiKey")
            .post(bodyJson.toString().toRequestBody("application/json".toMediaType()))
            .build()

        val call = restClient.newCall(request)
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (call.isCanceled()) return
                callback(RestResult(null, e.message ?: "Error de red"))
            }

            override fun onResponse(call: Call, response: Response) {
                if (call.isCanceled()) return
                val raw = response.body?.string() ?: ""
                if (!response.isSuccessful && raw.isBlank()) {
                    callback(RestResult(null, "HTTP ${response.code}"))
                    return
                }
                callback(parseRestResponse(raw))
            }
        })
        return call
    }
}

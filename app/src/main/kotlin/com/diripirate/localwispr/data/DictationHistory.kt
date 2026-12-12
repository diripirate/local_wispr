package com.diripirate.localwispr.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

data class DictationEntry(
    val id: String = UUID.randomUUID().toString(),
    val timestampMs: Long = System.currentTimeMillis(),
    val finalText: String,
    val rawText: String,
    val engineLabel: String,
    val languageCode: String,
    val polished: Boolean = false,
)

object DictationHistory {
    private const val FILE_NAME = "dictation_history.json"
    private const val MAX_ENTRIES = 25

    private val _entries = MutableStateFlow<List<DictationEntry>>(emptyList())
    val entries: StateFlow<List<DictationEntry>> = _entries.asStateFlow()

    @Volatile
    private var loaded = false

    fun load(ctx: Context): List<DictationEntry> {
        val file = File(ctx.applicationContext.filesDir, FILE_NAME)
        val parsed = if (!file.exists()) {
            emptyList()
        } else {
            try {
                parseJson(file.readText())
            } catch (_: Exception) {
                emptyList()
            }
        }
        _entries.value = parsed
        loaded = true
        return parsed
    }

    fun add(ctx: Context, entry: DictationEntry) {
        if (!loaded) load(ctx)
        val updated = (listOf(entry) + _entries.value).take(MAX_ENTRIES)
        _entries.value = updated
        persist(ctx, updated)
    }

    fun clear(ctx: Context) {
        _entries.value = emptyList()
        loaded = true
        File(ctx.applicationContext.filesDir, FILE_NAME).delete()
    }

    private fun persist(ctx: Context, list: List<DictationEntry>) {
        try {
            val file = File(ctx.applicationContext.filesDir, FILE_NAME)
            file.writeText(toJson(list))
        } catch (_: Exception) {
        }
    }

    internal fun toJson(list: List<DictationEntry>): String {
        val arr = JSONArray()
        for (e in list) {
            arr.put(JSONObject().apply {
                put("id", e.id)
                put("timestampMs", e.timestampMs)
                put("finalText", e.finalText)
                put("rawText", e.rawText)
                put("engineLabel", e.engineLabel)
                put("languageCode", e.languageCode)
                put("polished", e.polished)
            })
        }
        return arr.toString()
    }

    internal fun parseJson(raw: String): List<DictationEntry> {
        val arr = JSONArray(raw)
        val out = mutableListOf<DictationEntry>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val finalText = o.optString("finalText", "").trim()
            if (finalText.isEmpty()) continue
            out.add(
                DictationEntry(
                    id = o.optString("id", UUID.randomUUID().toString()),
                    timestampMs = o.optLong("timestampMs", 0L),
                    finalText = finalText,
                    rawText = o.optString("rawText", finalText),
                    engineLabel = o.optString("engineLabel", ""),
                    languageCode = o.optString("languageCode", "es"),
                    polished = o.optBoolean("polished", false),
                )
            )
        }
        return out
    }
}

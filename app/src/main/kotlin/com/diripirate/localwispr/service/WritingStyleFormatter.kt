package com.diripirate.localwispr.service

import com.diripirate.localwispr.data.WritingStyle

/**
 * Deterministic local formatter for Normal vs Informal writing styles.
 * Works identically across local offline models and Google Gemini cloud modes.
 */
object WritingStyleFormatter {
    private val OPENING_PUNCT_RE = Regex("[¡¿]+\\s*")
    private val MULTI_SPACE_RE = Regex(" {2,}")

    fun format(text: String, style: WritingStyle): String {
        val trimmed = text.trim()
        if (trimmed.isEmpty() || style == WritingStyle.NORMAL) return trimmed

        // 1. Remove opening exclamation/question marks (¡ and ¿) and any stray space right after them
        var out = OPENING_PUNCT_RE.replace(trimmed, "")
        // Collapse accidental multi-spaces on the same line without touching newlines
        out = out.lines().joinToString("\n") { line ->
            MULTI_SPACE_RE.replace(line.trimStart(), " ").trimEnd()
        }.trim()

        // 2. Remove ONLY the final trailing period of the message, keeping internal sentence periods
        //    and preserving ellipses ("..." or "..").
        if (out.endsWith('.') && !out.endsWith("..")) {
            out = out.dropLast(1).trimEnd()
        }

        return out
    }
}

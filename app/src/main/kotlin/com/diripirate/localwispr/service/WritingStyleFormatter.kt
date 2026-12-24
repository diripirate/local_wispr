package com.diripirate.localwispr.service

import com.diripirate.localwispr.data.WritingStyle

/**
 * Deterministic local formatter for Normal vs Informal writing styles.
 * Also applies safe local sentence capitalization and punctuation-spacing cleanup
 * so offline models never start sentences in lowercase or leave stray spaces before punctuation.
 */
object WritingStyleFormatter {
    private val OPENING_PUNCT_RE = Regex("[¡¿]+\\s*")
    private val MULTI_SPACE_RE = Regex(" {2,}")
    private val SPACE_BEFORE_PUNCT_RE = Regex(" +([,.;:?!])")

    fun format(text: String, style: WritingStyle): String {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return ""

        // 1. Clean up stray spaces before punctuation and collapse multi-spaces per line
        var out = trimmed.lines().joinToString("\n") { line ->
            val cleaned = SPACE_BEFORE_PUNCT_RE.replace(line.trim(), "$1")
            MULTI_SPACE_RE.replace(cleaned, " ")
        }.trim()

        if (style == WritingStyle.INFORMAL) {
            // 2. Remove opening exclamation/question marks (¡ and ¿) and any stray space right after them
            out = OPENING_PUNCT_RE.replace(out, "")
            out = out.lines().joinToString("\n") { line ->
                MULTI_SPACE_RE.replace(line.trimStart(), " ").trimEnd()
            }.trim()

            // 3. Remove ONLY the final trailing period of the message, keeping internal sentence periods
            //    and preserving ellipses ("..." or "..").
            if (out.endsWith('.') && !out.endsWith("..")) {
                out = out.dropLast(1).trimEnd()
            }
        }

        // 4. Capitalize start of message, after line breaks, and after sentence-ending punctuation (. ? !) + whitespace
        return capitalizeSentences(out)
    }

    /**
     * Capitalizes the first alphabetic character of each sentence while leaving URLs,
     * domains, numbers, acronyms, and mid-sentence words untouched.
     */
    internal fun capitalizeSentences(text: String): String {
        if (text.isEmpty()) return text
        val sb = StringBuilder(text.length)
        var capitalizeNext = true
        var sawSentenceEnd = false

        for (i in text.indices) {
            val ch = text[i]
            when {
                ch == '\n' -> {
                    sb.append(ch)
                    capitalizeNext = true
                    sawSentenceEnd = false
                }
                ch == '.' || ch == '?' || ch == '!' -> {
                    sb.append(ch)
                    sawSentenceEnd = true
                }
                ch.isWhitespace() -> {
                    sb.append(ch)
                    if (sawSentenceEnd) {
                        capitalizeNext = true
                        sawSentenceEnd = false
                    }
                }
                capitalizeNext && ch in OPENING_WRAPPERS -> {
                    // Keep capitalizeNext armed across leading ¡ ¿ " ' « ( [
                    sb.append(ch)
                }
                capitalizeNext -> {
                    if (ch.isLowerCase()) {
                        sb.append(ch.uppercaseChar())
                    } else {
                        sb.append(ch)
                    }
                    capitalizeNext = false
                    sawSentenceEnd = false
                }
                else -> {
                    sb.append(ch)
                    // A non-whitespace character right after '.' (e.g. "google.com" or "3.5") cancels sentence end
                    sawSentenceEnd = false
                }
            }
        }
        return sb.toString()
    }

    private const val OPENING_WRAPPERS = "¡¿\"'«(["
}

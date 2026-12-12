package com.diripirate.localwispr.service

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityNodeInfo
import com.diripirate.localwispr.data.DictationLanguage

data class ScreenContext(
    val appLabel: String = "",
    val screenText: String = "",
    val textBeforeCursor: String = "",
) {
    fun isEmpty(): Boolean =
        appLabel.isBlank() && screenText.isBlank() && textBeforeCursor.isBlank()
}

object ScreenContextCapture {
    private const val MAX_NODES = 180
    private const val MAX_DEPTH = 20
    private const val MAX_BEFORE_CURSOR_CHARS = 400
    private const val MAX_SCREEN_CHARS = 1000
    private val NOISE_TIME_RE = Regex("^\\d{1,2}:\\d{2}(\\s?[AP]M)?$", RegexOption.IGNORE_CASE)

    fun capture(
        service: AccessibilityService,
        focusedNode: AccessibilityNodeInfo?,
    ): ScreenContext {
        return try {
            val textBefore = extractTextBeforeCursor(focusedNode)
            val root = service.rootInActiveWindow
            val pkg = focusedNode?.packageName?.toString()
                ?: root?.packageName?.toString()
                ?: ""
            val appLabel = resolveAppLabel(service, pkg)
            val snippets = mutableListOf<String>()
            var visited = 0

            fun walk(node: AccessibilityNodeInfo?, depth: Int) {
                if (node == null || depth > MAX_DEPTH || visited >= MAX_NODES) return
                visited++
                if (!node.isVisibleToUser || node.isPassword) return
                if (focusedNode != null && node == focusedNode) return

                val txt = node.text?.toString()?.trim()
                if (!txt.isNullOrEmpty() && txt.length > 1 && !NOISE_TIME_RE.matches(txt)) {
                    if (snippets.lastOrNull() != txt) snippets.add(txt)
                }
                for (i in 0 until node.childCount) {
                    if (visited >= MAX_NODES) break
                    walk(node.getChild(i), depth + 1)
                }
            }

            if (root != null) walk(root, 0)
            val joined = snippets.joinToString("\n")
            val screenText = if (joined.length > MAX_SCREEN_CHARS) {
                joined.takeLast(MAX_SCREEN_CHARS)
            } else {
                joined
            }

            ScreenContext(
                appLabel = appLabel,
                screenText = screenText,
                textBeforeCursor = textBefore,
            )
        } catch (_: Exception) {
            ScreenContext()
        }
    }

    internal fun extractTextBeforeCursor(focusedNode: AccessibilityNodeInfo?): String {
        if (focusedNode == null || focusedNode.isPassword) return ""
        val hint = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            focusedNode.hintText?.toString()
        } else {
            null
        }
        val showingHint = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O &&
            focusedNode.isShowingHintText
        val full = TextInsertionHelper.resolveExistingText(
            rawText = focusedNode.text?.toString(),
            hintText = hint,
            isShowingHintText = showingHint,
            selectionStart = focusedNode.textSelectionStart,
            selectionEnd = focusedNode.textSelectionEnd,
        )
        if (full.isEmpty()) return ""
        val selStart = focusedNode.textSelectionStart
        val end = if (selStart in 0..full.length) selStart else full.length
        return full.substring(0, end).takeLast(MAX_BEFORE_CURSOR_CHARS)
    }

    private fun resolveAppLabel(service: AccessibilityService, pkg: String): String {
        if (pkg.isBlank()) return ""
        return try {
            val pm = service.packageManager
            val info = pm.getApplicationInfo(pkg, 0)
            pm.getApplicationLabel(info).toString().trim()
        } catch (_: Exception) {
            pkg.substringAfterLast('.')
        }
    }

    fun formatUserMessage(
        rawDictation: String,
        context: ScreenContext?,
        language: DictationLanguage,
        vocabulary: List<String> = emptyList(),
    ): String {
        val sb = StringBuilder()
        if (context != null) {
            if (context.appLabel.isNotBlank()) {
                sb.append("<app>").append(context.appLabel.trim()).append("</app>\n")
            }
            if (context.screenText.isNotBlank()) {
                sb.append("<screen_context>\n").append(context.screenText.trim()).append("\n</screen_context>\n")
            }
            if (context.textBeforeCursor.isNotBlank()) {
                sb.append("<text_before_cursor>").append(context.textBeforeCursor).append("</text_before_cursor>\n")
            }
        }
        if (vocabulary.isNotEmpty()) {
            sb.append("<custom_vocabulary>").append(vocabulary.joinToString(", ")).append("</custom_vocabulary>\n")
        }
        if (language != DictationLanguage.AUTO) {
            sb.append("<language>").append(language.englishName).append("</language>\n")
        }
        sb.append("<raw_dictation>\n").append(rawDictation.trim()).append("\n</raw_dictation>")
        return sb.toString()
    }

    fun validateAndCleanOutput(
        cleaned: String,
        rawDictation: String,
        textBeforeCursor: String = "",
    ): String? {
        var out = cleaned.trim()
        if (out.startsWith("<raw_dictation>") && out.endsWith("</raw_dictation>")) {
            out = out.removePrefix("<raw_dictation>").removeSuffix("</raw_dictation>").trim()
        }
        // Strip accidental outer quotes if the model wrapped the whole reply
        if (out.length >= 2 && ((out.startsWith('"') && out.endsWith('"')) || (out.startsWith('«') && out.endsWith('»')))) {
            if (!rawDictation.trim().startsWith('"')) {
                out = out.substring(1, out.length - 1).trim()
            }
        }
        if (out.isEmpty()) return null

        val prefixTrimmed = textBeforeCursor.trim()
        if (prefixTrimmed.length >= 4 && out.startsWith(prefixTrimmed, ignoreCase = true)) {
            val remainder = out.substring(prefixTrimmed.length).trimStart()
            if (remainder.isNotEmpty()) out = remainder
        }

        val rawLen = rawDictation.trim().length
        val maxAllowed = maxOf(rawLen * 2 + 100, 320)
        if (out.length > maxAllowed) return null

        return out
    }
}

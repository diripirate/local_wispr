package com.diripirate.localwispr.service

/**
 * Pure, unit-testable helper for safely inserting dictated text into Android EditText fields
 * without accidentally keeping placeholder/hint strings (such as WhatsApp's "Mensaje").
 */
data class TextInsertPlan(
    val newText: String,
    val newCursorPos: Int,
)

object TextInsertionHelper {
    private val KNOWN_PLACEHOLDERS = setOf(
        "mensaje",
        "message",
        "escribe un mensaje",
        "escribir un mensaje",
        "enviar mensaje",
        "enviar un mensaje",
        "type a message",
        "write a message",
        "send a message",
        "message...",
        "mensaje...",
        "mensaje…",
        "añade un comentario",
        "añadir un comentario",
        "escribe un comentario",
        "add a comment",
        "write a comment",
        "comentario",
        "comment",
        "responder",
        "reply",
        "buscar",
        "search",
        "escribe aquí",
        "escribir aquí",
        "type here",
        "nota",
        "note",
        "título",
        "title",
        "asunto",
        "subject",
        "redactar un correo",
        "compose email",
    )

    private val NO_LEADING_SPACE_CHARS = setOf('.', ',', ';', ':', '!', '?', ')', ']', '}')

    /**
     * Resolves the real user-typed text currently in the field, filtering out hint/placeholder text
     * even in custom views (like WhatsApp's MentionableEntry) where `isShowingHintText` may return false.
     */
    fun resolveExistingText(
        rawText: String?,
        hintText: String?,
        isShowingHintText: Boolean,
        selectionStart: Int,
        selectionEnd: Int,
    ): String {
        if (isShowingHintText) return ""
        val text = rawText ?: return ""
        if (text.isEmpty()) return ""

        // Direct hint match (handles custom EditTexts that populate hintText but leave isShowingHintText=false)
        if (!hintText.isNullOrEmpty() && text.trim().equals(hintText.trim(), ignoreCase = true)) {
            return ""
        }

        // Fallback for apps (e.g., WhatsApp on some Android versions/OEMs) that expose the grey placeholder
        // inside `node.text` with selection at 0 or -1 and without setting `hintText` or `isShowingHintText`.
        val cursorAtStartOrUnset = selectionStart <= 0 && selectionEnd <= 0
        if (cursorAtStartOrUnset) {
            val normalized = text.trim().lowercase()
            if (normalized in KNOWN_PLACEHOLDERS) {
                return ""
            }
        }

        return text
    }

    fun buildInsertPlan(
        existingText: String,
        rawSelectionStart: Int,
        rawSelectionEnd: Int,
        textToInsert: String,
    ): TextInsertPlan {
        val cleanInsert = textToInsert.trim()
        if (cleanInsert.isEmpty()) {
            val pos = if (rawSelectionStart in 0..existingText.length) rawSelectionStart else existingText.length
            return TextInsertPlan(existingText, pos)
        }

        if (existingText.isEmpty()) {
            return TextInsertPlan(cleanInsert, cleanInsert.length)
        }

        val selStart = if (rawSelectionStart in 0..existingText.length) rawSelectionStart else existingText.length
        val selEnd = if (rawSelectionEnd in selStart..existingText.length) rawSelectionEnd else selStart

        val before = existingText.substring(0, selStart)
        val after = existingText.substring(selEnd)

        val firstChar = cleanInsert.first()
        val needsLeadingSpace = before.isNotEmpty() &&
            !before.last().isWhitespace() &&
            firstChar !in NO_LEADING_SPACE_CHARS

        val needsTrailingSpace = after.isNotEmpty() &&
            !after.first().isWhitespace() &&
            !cleanInsert.last().isWhitespace() &&
            after.first() !in NO_LEADING_SPACE_CHARS

        val insertedPiece = buildString {
            if (needsLeadingSpace) append(' ')
            append(cleanInsert)
            if (needsTrailingSpace) append(' ')
        }

        val combined = before + insertedPiece + after
        val newCursor = before.length + (if (needsLeadingSpace) 1 else 0) + cleanInsert.length
        return TextInsertPlan(combined, newCursor)
    }
}

package com.diripirate.localwispr.service

import org.junit.Assert.assertEquals
import org.junit.Test

class TextInsertionHelperTest {

    @Test
    fun filtersWhatsAppMensajeWhenIsShowingHintTextIsFalseAndHintMatches() {
        val existing = TextInsertionHelper.resolveExistingText(
            rawText = "Mensaje",
            hintText = "Mensaje",
            isShowingHintText = false,
            selectionStart = 0,
            selectionEnd = 0,
        )
        assertEquals("", existing)

        val plan = TextInsertionHelper.buildInsertPlan(existing, 0, 0, "Hola qué tal")
        assertEquals("Hola qué tal", plan.newText)
        assertEquals(12, plan.newCursorPos)
    }

    @Test
    fun filtersWhatsAppMensajeEvenWhenHintTextIsNullAndCursorAtStart() {
        val existing = TextInsertionHelper.resolveExistingText(
            rawText = "Mensaje",
            hintText = null,
            isShowingHintText = false,
            selectionStart = 0,
            selectionEnd = 0,
        )
        assertEquals("", existing)
    }

    @Test
    fun filtersPlaceholderWhenSelectionIsUnsetMinusOne() {
        val existing = TextInsertionHelper.resolveExistingText(
            rawText = "Escribe un mensaje",
            hintText = null,
            isShowingHintText = false,
            selectionStart = -1,
            selectionEnd = -1,
        )
        assertEquals("", existing)
    }

    @Test
    fun preservesRealUserTypedMensajeWhenCursorIsAtEnd() {
        val existing = TextInsertionHelper.resolveExistingText(
            rawText = "Mensaje",
            hintText = null,
            isShowingHintText = false,
            selectionStart = 7,
            selectionEnd = 7,
        )
        assertEquals("Mensaje", existing)

        val plan = TextInsertionHelper.buildInsertPlan(existing, 7, 7, "importante")
        assertEquals("Mensaje importante", plan.newText)
        assertEquals(18, plan.newCursorPos)
    }

    @Test
    fun appendsMultiplePhrasesCleanlyWithoutSpaceBeforePunctuation() {
        val p1 = TextInsertionHelper.buildInsertPlan("Hola mundo", 10, 10, "cómo estás")
        assertEquals("Hola mundo cómo estás", p1.newText)

        val p2 = TextInsertionHelper.buildInsertPlan("Hola mundo", 10, 10, ", todo bien.")
        assertEquals("Hola mundo, todo bien.", p2.newText)
    }
}

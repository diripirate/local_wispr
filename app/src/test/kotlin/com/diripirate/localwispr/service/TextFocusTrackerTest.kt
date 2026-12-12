package com.diripirate.localwispr.service

import org.junit.Assert.assertEquals
import org.junit.Test

class TextFocusTrackerTest {

    @Test
    fun hiddenByDefaultWhenNoTextFieldFocused() {
        val decision = TextFocusTracker.evaluate(
            signal = FocusSignal(hasEditableFocus = false, isPasswordFocused = false, isImeVisible = false),
            showOnlyWhenEditing = true,
            isSessionActive = false,
        )
        assertEquals(BubbleVisibilityDecision.SCHEDULE_HIDE, decision)
    }

    @Test
    fun showsImmediatelyWhenEditableFieldFocused() {
        val decision = TextFocusTracker.evaluate(
            signal = FocusSignal(hasEditableFocus = true, isPasswordFocused = false, isImeVisible = false),
            showOnlyWhenEditing = true,
            isSessionActive = false,
        )
        assertEquals(BubbleVisibilityDecision.SHOW_IMMEDIATELY, decision)
    }

    @Test
    fun showsImmediatelyWhenKeyboardIsOpen() {
        val decision = TextFocusTracker.evaluate(
            signal = FocusSignal(hasEditableFocus = false, isPasswordFocused = false, isImeVisible = true),
            showOnlyWhenEditing = true,
            isSessionActive = false,
        )
        assertEquals(BubbleVisibilityDecision.SHOW_IMMEDIATELY, decision)
    }

    @Test
    fun hidesImmediatelyOnPasswordField() {
        val decision = TextFocusTracker.evaluate(
            signal = FocusSignal(hasEditableFocus = false, isPasswordFocused = true, isImeVisible = true),
            showOnlyWhenEditing = true,
            isSessionActive = false,
        )
        assertEquals(BubbleVisibilityDecision.HIDE_IMMEDIATELY, decision)
    }

    @Test
    fun staysVisibleWhileRecordingEvenIfFocusDrops() {
        val decision = TextFocusTracker.evaluate(
            signal = FocusSignal(hasEditableFocus = false, isPasswordFocused = false, isImeVisible = false),
            showOnlyWhenEditing = true,
            isSessionActive = true,
        )
        assertEquals(BubbleVisibilityDecision.SHOW_IMMEDIATELY, decision)
    }

    @Test
    fun alwaysVisibleWhenSmartFocusToggleDisabled() {
        val decision = TextFocusTracker.evaluate(
            signal = FocusSignal(hasEditableFocus = false, isPasswordFocused = false, isImeVisible = false),
            showOnlyWhenEditing = false,
            isSessionActive = false,
        )
        assertEquals(BubbleVisibilityDecision.SHOW_IMMEDIATELY, decision)
    }
}

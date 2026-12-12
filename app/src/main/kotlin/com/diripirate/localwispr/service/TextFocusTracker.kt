package com.diripirate.localwispr.service

/**
 * Pure, deterministic state machine that decides when the floating mic bubble
 * should be visible, implementing the "show only when a text box is selected" behavior
 * with zero flicker and password-field privacy protection.
 */
data class FocusSignal(
    val hasEditableFocus: Boolean,
    val isPasswordFocused: Boolean,
    val isImeVisible: Boolean,
)

enum class BubbleVisibilityDecision {
    SHOW_IMMEDIATELY,
    SCHEDULE_HIDE,
    HIDE_IMMEDIATELY,
}

object TextFocusTracker {
    const val HIDE_DEBOUNCE_MS = 380L

    fun evaluate(
        signal: FocusSignal,
        showOnlyWhenEditing: Boolean,
        isSessionActive: Boolean,
    ): BubbleVisibilityDecision {
        // Never hide the bubble while recording, transcribing, or polishing.
        if (isSessionActive) return BubbleVisibilityDecision.SHOW_IMMEDIATELY

        // Never pop up over password fields when smart focus mode is active.
        if (signal.isPasswordFocused && showOnlyWhenEditing) {
            return BubbleVisibilityDecision.HIDE_IMMEDIATELY
        }

        if (!showOnlyWhenEditing) return BubbleVisibilityDecision.SHOW_IMMEDIATELY

        val isEditingText = signal.hasEditableFocus || signal.isImeVisible
        return if (isEditingText) {
            BubbleVisibilityDecision.SHOW_IMMEDIATELY
        } else {
            BubbleVisibilityDecision.SCHEDULE_HIDE
        }
    }
}

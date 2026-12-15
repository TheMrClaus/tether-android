package com.tether.app.client

import com.tether.app.protocol.model.AgentSession

/**
 * v188 (W118 SUGGEST-1): the composer's decisions for the suggested next message, as pure functions (lib/prompt-suggestions.ts
 * promptSuggestionVisible / promptSuggestionDismissedAfterInput, which the web pins in tests/prompt-suggestion-composer.test.mjs).
 * Android shows the suggestion as a tap-to-use chip (a phone has no Tab): it appears ONLY while the input is empty and the
 * session idle; tapping puts the text in the field and NEVER sends it; typing anything, or a field that holds text, hides it;
 * a row that arrives without the field clears it (the row is the one source: [textOf] reads nothing then).
 */
object PromptSuggestionChip {
    /** The suggestion the row carries, Claude only (Codex has none yet); null = nothing to show. */
    fun textOf(session: AgentSession?): String? =
        if (session?.provider == "claude") session.promptSuggestionText else null

    /**
     * The chip shows only in the EMPTY field of an idle, writable, plain composer, and not for a suggestion already taken or dismissed
     * ([dismissed]: a DIFFERENT suggestion shows again).
     */
    fun visible(
        suggestion: String?,
        dismissed: String?,
        draft: String,
        busy: Boolean,
        readOnly: Boolean,
        handoverView: Boolean,
        replyChip: Boolean,
    ): Boolean = suggestion != null && suggestion != dismissed && draft.isEmpty() && !busy && !readOnly && !handoverView && !replyChip

    /** The dismissed marker after the field changes to [value]: typing anything (a non-empty field) dismisses the current suggestion. */
    fun dismissedAfterInput(value: String, suggestion: String?, dismissed: String?): String? =
        if (value.isNotEmpty() && suggestion != null) suggestion else dismissed
}

package com.tether.app.client

import com.tether.app.protocol.helpers.CodexModePresets
import com.tether.app.protocol.model.AgentSession
import com.tether.app.protocol.tree.JsObj
import com.tether.app.protocol.tree.JsStr

/** W142: a Mode picked inside a chat of [origin] that its server has now shown: the start Mode of [entryKey]'s next new chat. */
data class ConfirmedMode(val origin: String, val entryKey: String, val mode: String)

/**
 * W142 (tth-sahu, web lib/live-mode-memory.ts): a Mode the operator picks inside a running chat is remembered only once the
 * server's own session row shows it. The server sends no success reply, so the pick waits here until a row matches it; a
 * refusal, a closed socket, process death or a minute without an answer drops it. A row that changes with no pick waiting
 * (an old chat, another device, an agent) stores nothing. Not thread safe: the client calls it under its lock.
 */
class LiveModeMemory(
    private val clock: () -> Long,
    private val remember: (entryKey: String, mode: String) -> Unit,
) {
    private class Waiting(val sessionId: String, val control: SessionControl, val requestId: String, val sentAt: Long)

    private var waiting = emptyList<Waiting>()

    /** The operator's [control] went out with [requestId]. Controls that change no Mode are not kept. */
    fun sent(sessionId: String, control: SessionControl, requestId: String) {
        if (control !is SessionControl.Mode && control !is SessionControl.CodexAutoApprove && control !is SessionControl.OpencodeMode) return
        waiting = waiting + Waiting(sessionId, control, requestId, clock())
    }

    /** A `session` row arrived. The oldest pick it shows is confirmed; the chat's picks sent before that one are over. */
    fun row(session: AgentSession) {
        waiting = waiting.filter { clock() - it.sentAt < TTL_MS }
        for ((index, item) in waiting.withIndex()) {
            if (item.sessionId != session.id) continue
            val mode = confirmedMode(session, item.control) ?: continue
            waiting = waiting.filterIndexed { i, other -> i > index || other.sessionId != session.id }
            if (mode.isNotEmpty()) remember(session.profileId ?: session.provider, mode)
            return
        }
    }

    /** The server refused the frame carrying [requestId]. */
    fun refused(requestId: String) {
        waiting = waiting.filterNot { it.requestId == requestId }
    }

    /** A control action failed. The result does not name it, so every waiting control-action pick of the chat goes. */
    fun controlFailed(sessionId: String) {
        waiting = waiting.filterNot { it.sessionId == sessionId && it.control is SessionControl.ProviderAction }
    }

    /** The socket went: its answers are lost. */
    fun clear() {
        waiting = emptyList()
    }

    /** What to remember if [session] shows that [control] took effect; "" when New chat has no row for it; null while it does not. */
    private fun confirmedMode(session: AgentSession, control: SessionControl): String? = when (control) {
        is SessionControl.CodexAutoApprove -> {
            val on = session.approvalPolicy == "never" && session.sandboxPolicy == "off"
            when {
                on != control.enabled -> null
                on -> "full-access"
                // Off: what the chat's own Mode shows now; a setup with no row of its own (read-only) reads "default".
                else -> CodexModePresets.codexModeForSession(
                    JsObj.of(
                        "sandboxPolicy" to session.sandboxPolicy?.let(::JsStr),
                        "approvalPolicy" to session.approvalPolicy?.let(::JsStr),
                        "approvalsReviewer" to session.approvalsReviewerCode?.let(::JsStr),
                    ),
                )
            }
        }
        is SessionControl.Mode -> shownAs(session, control.value)
        is SessionControl.OpencodeMode -> shownAs(session, control.mode)
        else -> null
    }

    private fun shownAs(session: AgentSession, picked: String): String? {
        val shown = when {
            session.provider == AcpModes.PROVIDER -> AcpModes.value(session)
            session.provider == "opencode" && session.approvalPolicy == "never" -> ModeVocabulary.AUTO
            else -> session.permissionMode
        }
        if (shown != picked) return null
        val offered = DraftModes.options(session.provider, acpModes = true).orEmpty().any { it.value == picked } ||
            (session.provider == "opencode" && picked == ModeVocabulary.AUTO)
        return if (offered) picked else ""
    }

    companion object {
        const val TTL_MS = 60_000L
    }
}

package com.tether.app.ui

import com.tether.app.client.ReplyChip
import com.tether.app.client.SIDE_CHAT_LINK_DOWN
import com.tether.app.client.SideChatReply
import com.tether.app.client.TetherClient
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** dashboard.tsx :1046: the selection that opens a side chat; [seq] grows per Ask, so a new seed replaces the composer's chip. */
data class SideChatSeed(val chip: ReplyChip, val sourceSessionId: String, val seq: Long)

/**
 * dashboard.tsx :1046: the side chat of the session on screen (one at a time, memory only). [requestId] is this device's open in
 * flight; its answer ([SideChatReply]) names the side chat or the refusal, and wins over the stored [sessionId] / [error].
 */
data class SideChatUi(
    val sourceId: String,
    val requestId: String?,
    val sessionId: String?,
    val error: String?,
    val seed: SideChatSeed,
)

/**
 * W110 U3 (dashboard.tsx :1043-1097): the side chat's lifecycle, a pure port over [client]. Ask / Retry / Keep / Close and the
 * late-answer close rule. The UI reads [state] through [shown] and [visible]; focusing the main composer and announcing "Kept as a
 * session" are counters ([mainComposerFocusSeq], [keptAnnouncementSeq]) the screen turns into focus and a polite announcement.
 * Closing the browser pane on Ask (dashboard.tsx :1061) is the screen's: it watches [state]'s seed seq.
 */
class SideChatModel(private val client: TetherClient) {
    private val _state = MutableStateFlow<SideChatUi?>(null)
    val state: StateFlow<SideChatUi?> = _state.asStateFlow()
    private val _mainComposerFocusSeq = MutableStateFlow(0)
    val mainComposerFocusSeq: StateFlow<Int> = _mainComposerFocusSeq.asStateFlow()
    private val _keptAnnouncementSeq = MutableStateFlow(0)
    val keptAnnouncementSeq: StateFlow<Int> = _keptAnnouncementSeq.asStateFlow()

    private val _reply = MutableStateFlow<SideChatReply?>(null)

    /** The last answer; the screen reads [shownSessionId] / [shownError] with both [state] and this in its composition. */
    val reply: StateFlow<SideChatReply?> = _reply.asStateFlow()
    private var seq = 0L
    private val closedRequests = LinkedHashSet<String>()

    /** The answer matching the open in flight, else null (dashboard.tsx :1048). */
    private fun answer(current: SideChatUi?): SideChatReply? = current?.let { c -> _reply.value?.takeIf { it.requestId == c.requestId } }

    /** The side chat's session id as shown: the matching answer's, else the stored one (:1049). */
    fun shownSessionId(current: SideChatUi? = _state.value): String? = answer(current)?.let { it.sessionId } ?: if (answer(current) != null) null else current?.sessionId

    /** The error as shown (:1050). */
    fun shownError(current: SideChatUi? = _state.value): String? = answer(current)?.error ?: if (answer(current) != null) null else current?.error

    /** The panel shows only while its source is the session on screen and no settings page or browser pane covers it (:1052). */
    fun visible(activeSessionId: String?, settingsPageOpen: Boolean, browserOpen: Boolean): Boolean {
        val current = _state.value ?: return false
        return activeSessionId != null && current.sourceId == activeSessionId && !settingsPageOpen && !browserOpen
    }

    /** Ask in side chat (:1053-1068): [chip] is the selection, [activeSessionId] the session on screen (the side chat's source). */
    fun ask(activeSessionId: String, chip: ReplyChip) {
        val current = _state.value
        val keepSession = if (current != null && current.sourceId == activeSessionId) shownSessionId(current) else null
        val requestId = client.openSideChat(activeSessionId)
        seq += 1
        _state.value = SideChatUi(
            sourceId = activeSessionId,
            requestId = requestId,
            sessionId = keepSession,
            error = if (requestId != null) null else SIDE_CHAT_LINK_DOWN,
            seed = SideChatSeed(chip.copy(sourceSessionId = chip.sourceSessionId ?: activeSessionId), activeSessionId, seq),
        )
    }

    /** Try again (:1073-1077). */
    fun retry() {
        val current = _state.value ?: return
        val requestId = client.openSideChat(current.sourceId)
        _state.value = current.copy(requestId = requestId, sessionId = null, error = if (requestId != null) null else SIDE_CHAT_LINK_DOWN)
    }

    /** Keep as session (:1078-1084): only once the side chat exists. */
    fun keep() {
        val id = shownSessionId() ?: return
        client.keepSideChat(id)
        _state.value = null
        _keptAnnouncementSeq.value += 1
        _mainComposerFocusSeq.value += 1
    }

    /** Close (:1088-1094): archives an existing side chat; one still starting is remembered closed, so its late answer archives it. */
    fun close() {
        val current = _state.value
        val id = shownSessionId(current)
        if (id != null) client.closeSideChat(id)
        else if (current?.requestId != null && shownError(current) == null) closedRequests.add(current.requestId)
        _state.value = null
        _mainComposerFocusSeq.value += 1
    }

    /** An answer arrived ([TetherClient.sideChatReply]); a late one for a closed open archives its side chat (:1093-1097). */
    fun onReply(answer: SideChatReply?) {
        if (answer == null) return
        _reply.value = answer
        if (!closedRequests.remove(answer.requestId)) return
        // A newer Ask on the same source owns the (one unkept per source) side chat now: it is not archived from under it.
        if (answer.sessionId != null && _state.value?.sourceId != answer.sourceId) client.closeSideChat(answer.sessionId!!)
    }
}

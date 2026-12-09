package com.tether.app.client

import com.tether.app.protocol.MessageContext

// W110 (tether v183): the pure rules behind a message's Reply and Fork from here. Ports of components/reply-excerpt.ts and
// components/fork-actions.ts at tether f9ac19b4; the chip, the stub and the confirm sheet are :feature:chat's.

/** The first server protocol that takes `send.context` / `queue-add.context` and the `session-fork` frame (lib/protocol.ts :1223). */
const val MESSAGE_CONTEXT_MIN_PROTOCOL = 183

/**
 * Reply and Fork show only for the CONNECTED server's protocol (never the app's own hello number): a newer native client must
 * not send v183 fields or frames to a server below 183 (lib/protocol.ts :1236-1237). Null (no ready yet) = no.
 */
fun messageContextSupported(serverProtocol: Int?): Boolean = serverProtocol != null && serverProtocol >= MESSAGE_CONTEXT_MIN_PROTOCOL

/** Fork from here rides the same protocol bump as Reply. */
fun forkSupported(serverProtocol: Int?): Boolean = messageContextSupported(serverProtocol)

/** The composer's Reply chip: the agent message it answers ([text] is its stored text, bounded) and the one-line [excerpt]. */
data class ReplyChip(val turnId: String, val blockId: String, val text: String) {
    val excerpt: String get() = ReplyExcerpt.chip(text)

    /** The wire context of a send from [sessionId] (chat-view.tsx f9ac19b4 :3893-3898, `kind: "reply"`). */
    fun context(sessionId: String): MessageContext =
        MessageContext("reply", ReplyExcerpt.contextText(text), sourceSessionId = sessionId, sourceTurnId = turnId, sourceBlockId = blockId)
}

object ReplyExcerpt {
    private const val CHIP_CHARS = 80
    private val RULE_LINE = Regex("^[ \\t]*(?:-{3,}|\\*{3,}|_{3,})[ \\t]*$")
    private val LINE_MARKER = Regex("^\\s*(?:[-*+]\\s+|\\d+[.)]\\s+|#{1,6}\\s+|>\\s?)")
    private val SPACE = Regex("\\s+")

    private fun withoutRuleLines(text: String): List<String> = text.split(Regex("\\r?\\n")).filter { !RULE_LINE.matches(it) }

    /** excerptDisplay: whole rule lines dropped, whitespace collapsed. */
    fun display(excerpt: String): String = withoutRuleLines(excerpt).joinToString(" ").replace(SPACE, " ").trim()

    /** replyChipExcerpt: line markers and rule lines dropped, whitespace collapsed, the first ~80 characters ("…" inside). */
    fun chip(text: String): String {
        val flat = display(withoutRuleLines(text).joinToString(" ") { it.replace(LINE_MARKER, "") })
        val count = flat.codePointCount(0, flat.length)
        if (count <= CHIP_CHARS) return flat
        val end = flat.offsetByCodePoints(0, CHIP_CHARS - 1)
        return flat.substring(0, end).trimEnd() + "…"
    }

    /** replyContextText: within the wire bound (UTF-16 units, never splitting a surrogate pair, "…" inside the bound). */
    fun contextText(text: String): String {
        if (text.length <= MessageContext.TEXT_UNITS) return text
        var cut = MessageContext.TEXT_UNITS - 1
        if (Character.isHighSurrogate(text[cut - 1])) cut -= 1
        return text.substring(0, cut) + "…"
    }
}

object ForkActions {
    /** The facts that decide whether Fork exists at all (fork-actions.ts ForkSessionFacts). */
    data class Facts(
        val capable: Boolean,
        val readOnly: Boolean,
        val hasConversation: Boolean,
        val unkeptSideChat: Boolean = false,
        val archived: Boolean = false,
    )

    /** One turn as the show rule reads it. */
    data class Turn(val turnId: String, val status: String?, val forkAnchor: String?)

    /**
     * forkableTurnIds: an ended turn with a fork anchor, or (on a chat from before the feature) the latest ended turn while the
     * session is idle. Empty when the session cannot fork at all.
     */
    fun forkableTurnIds(turns: List<Turn>, activeTurnId: String?, facts: Facts): Set<String> {
        if (!facts.capable || facts.readOnly || facts.unkeptSideChat || facts.archived || !facts.hasConversation) return emptySet()
        val out = LinkedHashSet<String>()
        for (turn in turns) if (turn.status == "done" && !turn.forkAnchor.isNullOrEmpty()) out.add(turn.turnId)
        val latestEnded = turns.lastOrNull { it.status == "done" }
        if (latestEnded != null && activeTurnId == null) out.add(latestEnded.turnId)
        return out
    }

    private val REASONS: Map<String, String> = mapOf(
        "fork_bad_turn" to "no fork point is recorded for that turn. The latest turn can always be forked.",
        "fork_turn_unavailable" to "on an older chat only the latest turn can be forked, while the session is idle.",
        "fork_no_native" to "this session has no conversation to fork yet.",
        "fork_unknown_session" to "that session no longer exists.",
        "fork_not_failed" to "this fork is not one that failed, so there is nothing to retry.",
        "fork_not_side_chat" to "that session is not a side chat.",
        "fork_preparing" to "the fork is still being prepared. Try again in a moment.",
        "fork_unavailable" to "the fork could not be created. Try again in a moment.",
        "fork_unsupported" to "this engine cannot fork a conversation.",
        "fork_failed" to "the engine refused to make this fork. Use Fork again to retry it, or start a new session.",
        "grade_refused" to "this sign-in may not fork a session with these settings.",
    )

    fun isForkErrorCode(code: String?): Boolean = code != null && code in REASONS

    /** forkErrorText: "Could not fork: <reason>" for a refusal [code], else the server's own words, else a generic reason. */
    fun errorText(code: String?, serverMessage: String?): String {
        REASONS[code]?.let { return "Could not fork: $it" }
        val text = serverMessage?.replace(Regex("\\s+"), " ")?.trim().orEmpty()
        return "Could not fork: ${text.ifEmpty { "the fork could not be created." }}"
    }
}

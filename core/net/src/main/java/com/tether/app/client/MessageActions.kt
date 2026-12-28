package com.tether.app.client

import com.tether.app.protocol.MessageContext
import com.tether.app.protocol.i18n.perLanguage
import com.tether.app.protocol.i18n.tr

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

/** Which kind of context a composer chip sends (reply-excerpt.ts :6; chat-view.tsx :2159, :3939-3942). */
enum class ChipKind { Reply, Selection }

/**
 * The composer's context chip: the agent message it answers ([text] is its stored text, bounded) and the one-line [excerpt].
 * A [ChipKind.Selection] chip (the side chat's "Asking about") may carry empty [turnId] / [blockId] (= none) and names the
 * session it was selected in ([sourceSessionId]).
 */
data class ReplyChip(
    val turnId: String,
    val blockId: String,
    val text: String,
    val kind: ChipKind = ChipKind.Reply,
    val sourceSessionId: String? = null,
) {
    val excerpt: String get() = ReplyExcerpt.chip(text)

    /** The wire context of a send from [sessionId] (chat-view.tsx f9ac19b4 :3893-3898; selection: ids only when BOTH are set). */
    fun context(sessionId: String): MessageContext = when (kind) {
        ChipKind.Reply ->
            MessageContext("reply", ReplyExcerpt.contextText(text), sourceSessionId = sessionId, sourceTurnId = turnId, sourceBlockId = blockId)
        ChipKind.Selection -> {
            val ids = turnId.isNotEmpty() && blockId.isNotEmpty()
            MessageContext(
                "selection", ReplyExcerpt.contextText(text), sourceSessionId = sourceSessionId ?: sessionId,
                sourceTurnId = if (ids) turnId else null, sourceBlockId = if (ids) blockId else null,
            )
        }
    }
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

    /** lastAgentMessageBlockId: the turn's LAST finished agent message block with text (the one that carries Fork), or null. */
    fun lastAgentMessageBlockId(turn: com.tether.app.protocol.model.TurnProjection?): String? {
        val ids = turn?.blocks ?: return null
        for (index in ids.indices.reversed()) {
            val block = turn.blocksById[ids[index]] ?: continue
            if (block.kind == "message" && block.done == true && !block.text.isNullOrEmpty()) return ids[index]
        }
        return null
    }

    /** chat-view.tsx f9ac19b4 :1734-1738: a fork has a conversation of its own once a turn after its copied prefix exists. */
    fun forkHasOwnTurn(origin: com.tether.app.protocol.model.ForkOrigin?, projection: com.tether.app.protocol.model.SessionProjection?): Boolean =
        dividerTurnId(origin, projection) != null

    /** chat-view.tsx :1760-1764: the "Forked here" divider sits before the fork's first turn of its own (none before the first send). */
    fun dividerTurnId(origin: com.tether.app.protocol.model.ForkOrigin?, projection: com.tether.app.protocol.model.SessionProjection?): String? {
        if (origin == null || projection == null) return null
        val at = projection.turnOrder.indexOf(origin.throughTurnId)
        return if (at >= 0 && at + 1 < projection.turnOrder.size) projection.turnOrder[at + 1] else null
    }

    /** chat-view.tsx :1743-1749: the session facts of [session] ([capable] = its provider's capabilities.fork). */
    fun factsOf(
        session: com.tether.app.protocol.model.AgentSession,
        projection: com.tether.app.protocol.model.SessionProjection?,
        capable: Boolean,
    ): Facts {
        val origin = session.forkOrigin
        val native = session.nativeSessionId ?: projection?.nativeSessionId
        return Facts(
            capable = capable,
            readOnly = session.readOnly,
            hasConversation = native != null || (if (origin != null) forkHasOwnTurn(origin, projection) && session.forkFailedReason == null else true),
            unkeptSideChat = session.sideChatKept == false,
            archived = session.runtimeArchived,
        )
    }

    /** The footer's Fork placement: turnId -> the block id of its last finished agent message, for every forkable turn. */
    fun forkBlocks(projection: com.tether.app.protocol.model.SessionProjection?, facts: Facts): Map<String, String> {
        if (projection == null) return emptyMap()
        val turns = projection.turnOrder.map { id -> projection.turnsById[id].let { Turn(id, it?.status, it?.forkAnchor) } }
        val out = LinkedHashMap<String, String>()
        for (turnId in forkableTurnIds(turns, projection.activeTurnId, facts)) {
            lastAgentMessageBlockId(projection.turnsById[turnId])?.let { out[turnId] = it }
        }
        return out
    }

    private val REASONS: Map<String, String> by perLanguage { mapOf(
        "fork_bad_turn" to tr("no fork point is recorded for that turn. The latest turn can always be forked."),
        "fork_turn_unavailable" to tr("on an older chat only the latest turn can be forked, while the session is idle."),
        "fork_no_native" to tr("this session has no conversation to fork yet."),
        "fork_unknown_session" to tr("that session no longer exists."),
        "fork_not_failed" to tr("this fork is not one that failed, so there is nothing to retry."),
        "fork_not_side_chat" to tr("that session is not a side chat."),
        "fork_preparing" to tr("the fork is still being prepared. Try again in a moment."),
        "fork_unavailable" to tr("the fork could not be created. Try again in a moment."),
        "fork_unsupported" to tr("this engine cannot fork a conversation."),
        "fork_failed" to tr("the engine refused to make this fork. Use Fork again to retry it, or start a new session."),
        "grade_refused" to tr("this sign-in may not fork a session with these settings."),
    ) }

    fun isForkErrorCode(code: String?): Boolean = code != null && code in REASONS

    /** forkErrorText: "Could not fork: <reason>" for a refusal [code], else the server's own words, else a generic reason. */
    fun errorText(code: String?, serverMessage: String?): String = tr("Could not fork: {reason}", "reason" to reason(code, serverMessage))

    private fun reason(code: String?, serverMessage: String?): String {
        REASONS[code]?.let { return it }
        val text = serverMessage?.replace(Regex("\\s+"), " ")?.trim().orEmpty()
        return text.ifEmpty { tr("the fork could not be created.") }
    }

    /** sideChatErrorText (fork-actions.ts :101-103): a refused side-chat-open, same reasons as a fork. */
    fun sideChatErrorText(code: String?, serverMessage: String?): String =
        tr("Could not start the side chat: {reason}", "reason" to reason(code, serverMessage))

    /** forkFailedText (fork-actions.ts :106-109): the failed fork's composer notice (the row's forkFailed.reason). */
    fun forkFailedText(reason: String?): String {
        val why = reason?.replace(Regex("\\s+"), " ")?.trim().orEmpty()
        return if (why.isNotEmpty()) tr("This fork could not be made: {why}", "why" to why) else tr("This fork could not be made.")
    }

    /**
     * use-tether.ts :1860-1863: a fork-code `error` with no requestId (Fork again, Keep, Close refusals) reads as the plain fork
     * sentence; `fork_failed` / `fork_preparing` (a refused send) keep the server's own sentence, which names the fork's reason.
     */
    fun readsAsForkSentence(code: String?): Boolean = isForkErrorCode(code) && code != "fork_failed" && code != "fork_preparing"
}

/**
 * W110 U3 (use-tether.ts SideChatReply): the answer to this device's `side-chat-open` [requestId] from [sourceId]: the side chat's
 * [sessionId] (also for a reused one), else the [error] sentence.
 */
data class SideChatReply(val requestId: String, val sourceId: String, val sessionId: String?, val error: String?)

/** use-tether.ts :1074: an Ask that could not be sent. */
val SIDE_CHAT_LINK_DOWN: String get() = tr("Could not start the side chat: the secure link is down. Try again.")

/** use-tether.ts :1890: an open in flight when the link dropped (the side chat may still have been made; Try again reuses it). */
val SIDE_CHAT_LINK_DROPPED: String get() = tr("Could not start the side chat: the secure link dropped. Try again.")

/** W110 (use-tether.ts f9ac19b4 ForkRequest): this device's fork in flight, from [sessionId] through turn [turnId]. */
data class ForkRequest(val sessionId: String, val turnId: String, val requestId: String)

/** W110 (use-tether.ts ForkRefusal): the last refusal of this device's fork; [seq] grows per refusal (a newer one reopens the confirmation). */
data class ForkRefusal(val sessionId: String, val turnId: String, val text: String, val seq: Long)

/** W110: the client's fork state: at most one fork in flight per device, and its last refusal. */
data class ForkState(val pending: ForkRequest? = null, val refusal: ForkRefusal? = null)

/** use-tether.ts :1868: the refusal shown when the link drops before the fork answered (the fork may still have been made). */
val FORK_LINK_DROPPED_TEXT: String get() = tr("Could not fork: the secure link dropped before the fork answered. Check the session list before you try again.")

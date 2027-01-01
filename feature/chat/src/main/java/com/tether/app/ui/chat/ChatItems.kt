package com.tether.app.ui.chat

import androidx.compose.runtime.Immutable
import com.tether.app.protocol.helpers.MessageTime
import com.tether.app.protocol.helpers.NewSinceDivider
import com.tether.app.protocol.i18n.tr
import com.tether.app.protocol.i18n.trn
import com.tether.app.protocol.model.SessionProjection
import com.tether.app.protocol.model.TurnBlock
import com.tether.app.protocol.model.TurnProjection
import com.tether.app.protocol.model.Vocab
import com.tether.app.protocol.tree.JsStr
import com.tether.app.protocol.tree.JsCodec
import com.tether.app.protocol.tree.JsArr
import com.tether.app.protocol.tree.JsNull
import com.tether.app.protocol.tree.JsNum
import com.tether.app.protocol.tree.JsObj
import com.tether.app.protocol.tree.JsValue
import java.time.ZoneId

/**
 * One transcript row of the chat view, keyed stably for the LazyColumn (`<turnId>/<blockId>`,
 * the web's React keys): a streaming delta replaces ONE block, every other row keeps an equal
 * item — the adapter memoizes untouched blocks by identity — so Compose skips it (the web's
 * `memo(BlockView)` on block identity, chat-view.tsx:533-540).
 *
 * [startsGroup]: the row opens a `.chat-turn` (or is a direct `.chat-scroll` child such as the
 * load-earlier key), so it is spaced by the scroll gap; other rows by the turn gap.
 */
@Immutable
internal sealed interface ChatItem {
    val key: String
    val startsGroup: Boolean

    /** T6.2: spaced by `space-sm` (inside an activity group or a turn's rich details), not the turn gap. */
    val tight: Boolean get() = false

    /** w105 (chat-view.tsx:4560-4565): the "New since you left" divider, before the first turn the operator has not seen. */
    data object NewSince : ChatItem {
        override val key: String get() = "new-since"
        override val startsGroup: Boolean get() = true
    }

    /** v115: the "Load N earlier turns" key standing in for the trimmed leading turns. */
    data class LoadEarlier(val count: Int) : ChatItem {
        override val key: String get() = LOAD_EARLIER_KEY
        override val startsGroup: Boolean get() = true
    }

    data class Continuation(val turnId: String, override val startsGroup: Boolean) : ChatItem {
        override val key: String get() = "$turnId/continuation"
    }

    /**
     * A user / agent / thinking / tool block; [timeLabel] is the bubble's `HH:MM` ("" = none).
     * T6.2: [raw] is the block's projection-tree object (tool cards read it with JS semantics);
     * [grouped] = a tool card inside an open activity group (`.chat-activity-body`).
     */
    data class Block(
        val turnId: String,
        val block: TurnBlock,
        val timeLabel: String,
        override val startsGroup: Boolean,
        val raw: JsObj? = null,
        val grouped: Boolean = false,
        /** #273: the handover label of a user row ("Handover from <name>" / "Handover instruction · from Tether"), or null. */
        val attribution: UserAttribution? = null,
        /** R2 (chat-view.tsx:836-843): the turn's first rendering reply carries the named agent head; null on every other block. */
        val replyLead: AgentHead? = null,
        /** R10 (live-thinking.ts): the newest thinking block of a turn with no reply text yet shows its latest lines under its row. */
        val liveThinking: Boolean = false,
        /** M2 (chat-view.tsx:4314-4322): a permission denial is anchored to this block (its row reads "denied"). */
        val denied: Boolean = false,
        /** M2: the block's turn is not done (a thinking row is only "running" while it is). */
        val turnOpen: Boolean = false,
    ) : ChatItem {
        override val key: String get() = "$turnId/${block.blockId}"
        override val tight: Boolean get() = grouped
    }

    /**
     * T6.2: a run of consecutive tool calls collapsed into one summary line (chat-view.tsx
     * `ToolActivityGroup`). Open, its cards follow as [Block] rows with `grouped = true`, so a
     * long run stays lazy row by row. [defaultOpen]: running, or a child row carries inline media.
     */
    data class ToolGroup(
        val turnId: String,
        val firstBlockId: String,
        val summary: String,
        val running: Boolean,
        val hasErrors: Boolean,
        val defaultOpen: Boolean,
        val open: Boolean,
        override val startsGroup: Boolean,
    ) : ChatItem {
        override val key: String get() = groupKey(turnId, firstBlockId)
    }

    /** T6.2: a Codex turn's plan card (`CodexRichTurnDetails`). */
    data class TurnPlan(val turnId: String, val plan: PlanView, override val startsGroup: Boolean, override val tight: Boolean) : ChatItem {
        override val key: String get() = "$turnId/plan"
    }

    /** T6.2: a Codex turn's aggregate "Turn changes" diff (`turn/diff/updated`). */
    data class TurnDiff(val turnId: String, val unifiedDiff: String, override val startsGroup: Boolean, override val tight: Boolean) : ChatItem {
        override val key: String get() = "$turnId/diff"
    }

    /** T6.2: one Codex review (`review_started` / `review_completed`). */
    data class TurnReview(val turnId: String, val review: ReviewView, override val startsGroup: Boolean, override val tight: Boolean) : ChatItem {
        override val key: String get() = "$turnId/review/${review.reviewId}"
    }

    /**
     * T6.3: a permission denial, placed after the call it refused (denial-target-model.mjs
     * placeDenials): [nested] inside an open activity group, else in its turn; [turnId] null for a
     * homeless one below the transcript. [ordinal] keeps a repeated toolId's key unique.
     */
    data class Denial(
        val turnId: String?,
        val denial: DenialView,
        val target: DenialTarget?,
        val run: RunRef?,
        val nested: Boolean,
        override val startsGroup: Boolean,
        override val tight: Boolean = false,
        val ordinal: Int = 0,
    ) : ChatItem {
        override val key: String
            get() = (if (turnId != null) "$turnId/denial/" else "late-denial/") + denial.toolId + (if (ordinal > 0) "#$ordinal" else "")
    }

    /** T6.3: a v104 answered-question record, in its AskUserQuestion slot or at its turn's tail. */
    data class Answered(val turnId: String, val answered: AnsweredView, override val startsGroup: Boolean) : ChatItem {
        override val key: String get() = "$turnId/answered/${answered.requestId}"
    }

    data class Retry(val turn: TurnProjection, override val startsGroup: Boolean) : ChatItem {
        override val key: String get() = "${turn.turnId}/retry"
    }

    /** T6.3: the active turn's pending approval, below the transcript (a `.chat-scroll` child). */
    data class Approval(val approval: ApprovalView) : ChatItem {
        // Round 3 (N1): the identity rides in the lazy key, so a request re-raised under the same id
        // with other content is a NEW row and never inherits the old row's saved slot.
        override val key: String get() = "approval/${approval.requestId}/${approval.contentFp}"
        override val startsGroup: Boolean get() = true
    }

    /** T6.3: the active turn's pending question; [answered] when an answer is already on record. */
    data class Question(val question: QuestionRequestView, val answered: Boolean) : ChatItem {
        override val key: String get() = "question/${question.requestId}/${question.contentFp}"
        override val startsGroup: Boolean get() = true
    }

    /** A non-ok outcome; T6.6 [interrupt]: the turn's `turn_interrupted` notice (issue #184), if any. */
    data class Outcome(val turn: TurnProjection, override val startsGroup: Boolean, val interrupt: InterruptNoticeView? = null, val at: Double? = null, val restartMessageFollows: Boolean = false) : ChatItem {
        override val key: String get() = "${turn.turnId}/outcome"
    }

    /*
     * T6.6 r2: every notice / limit key carries its session ([scope]): the transcript is not keyed
     * per session, so without it a session switch onto the same key would hand the new row the old
     * row's slot (an X already armed, a card already "Choice sent").
     */

    /** T6.6: a provider notice (Codex, or Claude's model fallback) of a turn, or of the session ([turnId] null). */
    data class ProviderNotice(val scope: String, val turnId: String?, val notice: ProviderNoticeView, override val startsGroup: Boolean, override val tight: Boolean) : ChatItem {
        override val key: String get() = "$scope/" + (if (turnId != null) "$turnId/notice/" else "session-notice/") + notice.noticeId
    }

    /** T6.6: a Codex turn's "Context compacted" record. */
    data class Compaction(val scope: String, val turnId: String, val compaction: CompactionView, override val startsGroup: Boolean, override val tight: Boolean, val providerLabel: String = "Codex") : ChatItem {
        override val key: String get() = "$scope/$turnId/compaction/${compaction.itemId}"
    }

    /** T6.6: an external-advancement or background-loss notice at the transcript foot. */
    data class SessionNotice(val scope: String, val notice: SessionNoticeView, val ordinal: Int) : ChatItem {
        override val key: String get() = "$scope/notice/${notice.dismissKey ?: "${notice.kind}#$ordinal"}"
        override val startsGroup: Boolean get() = true
    }

    /** R9 (chat-view.tsx:4591-4597): the pinned live row of a restart this client asked for ([force]: "Stopping the turn, then restarting the engine…"). */
    data class RestartLive(val scope: String, val force: Boolean) : ChatItem {
        override val key: String get() = "$scope/restart-live"
        override val startsGroup: Boolean get() = true
    }

    /** T6.6: the limit prompt, as its card (awaiting a choice) or its scheduled row. */
    data class RateLimit(val scope: String, val prompt: RateLimitPromptView) : ChatItem {
        override val key: String get() = "$scope/rate-limit/${prompt.resetsAt}/${prompt.status}"
        override val startsGroup: Boolean get() = true
    }

    /**
     * T6.7: the session's `lastError` (an `error` event with no turn, events.mjs:2729), after the
     * turns (chat-view.tsx:3534-3536). [text] is the engine's words, cleaned.
     */
    data class SessionError(val scope: String, val text: String, val ts: Double? = null, val keySuffix: String = "last-error") : ChatItem {
        override val key: String get() = "$scope/$keySuffix"
        override val startsGroup: Boolean get() = true
    }

    /** W149: the chat's program account is signed out (or was just signed back in): the foot of the turns says so. */
    data class SignedOut(val scope: String, val row: SignedOutRow) : ChatItem {
        override val key: String get() = "$scope/signed-out"
        override val startsGroup: Boolean get() = true
    }

    /** v175 (#293): the agent's new-session proposal, as its card; it replaces the `propose_session` tool row of its turn. */
    data class Proposal(val turnId: String, val proposal: ProposalView, override val startsGroup: Boolean) : ChatItem {
        override val key: String get() = "$turnId/proposal/${proposal.proposalId}"
    }

    /** T6.4: a finished background `!` command, anchored where it was launched (a `.chat-scroll` child). */
    data class BgCommand(val command: BackgroundCommandView) : ChatItem {
        override val key: String get() = "bg-${command.commandId}"
        override val startsGroup: Boolean get() = true
    }

    /**
     * L5b (chat-view.tsx:4383-4394, 4575-4580): a finished background task's row, after the segment that holds its launcher
     * (or, [residue], after every turn). Carries the row's whole immutable [model] and nothing else: an unrelated change of the
     * tree gives an equal item, so the row does not recompose.
     */
    data class Task(val scope: String, val model: TaskRowModel, override val startsGroup: Boolean, val residue: Boolean = false) : ChatItem {
        override val key: String get() = "$scope/task${if (residue) "-residue" else ""}/${model.taskId}"
    }

    companion object {
        const val LOAD_EARLIER_KEY = "load-earlier"

        /** The web's React key `group-<first block id>`, scoped to its turn. */
        fun groupKey(turnId: String, firstBlockId: String): String = "$turnId/group/$firstBlockId"
    }
}

/**
 * v115 bounded snapshots (chat-view.tsx:3489-3500): how many LEADING turns arrived trimmed —
 * `blocks` and `blocksById` both empty. Trimmed turns are always a prefix, so the count stops at
 * the first turn with content (or a turn id with no turn).
 */
internal fun trimmedTurnCount(projection: SessionProjection): Int {
    var count = 0
    for (turnId in projection.turnOrder) {
        val turn = projection.turnsById[turnId]
        if (turn != null && turn.blocks.isEmpty() && turn.blocksById.isEmpty()) count++ else break
    }
    return count
}

/**
 * The `fetch-turns` range the load-earlier key asks for: `fetchTurns(session.id, 0, trimmedCount)`
 * (chat-view.tsx:3503) — 0-based, exclusive end (server.mjs:8757-8760).
 */
internal fun loadEarlierRange(trimmedCount: Int): IntRange = 0 until trimmedCount

/** "Load 3 earlier turns" / "Load 1 earlier turn" (chat-view.tsx:3512). */
internal fun loadEarlierLabel(count: Int): String = trn(count, "Load {n} earlier turn", "Load {n} earlier turns")

/**
 * `messageClockTime(block.ts ?? turnStartedAt)` (chat-view.tsx:557, 679): the block's journal
 * stamp from the projection tree, else the turn's `startedAt` (v37).
 */
internal fun blockTimeLabel(tree: JsObj?, turn: TurnProjection, blockId: String, zone: ZoneId): String {
    val turnObj = (tree?.get("turnsById") as? JsObj)?.get(turn.turnId) as? JsObj
    val blockObj = (turnObj?.get("blocksById") as? JsObj)?.get(blockId) as? JsObj
    val ts: JsValue? = blockObj?.get("ts")
    val stamp: JsValue? = when {
        ts is JsNum -> ts
        ts != null && ts !is JsNull -> ts // a non-number `ts` is not nullish: "" / NaN:NaN like the web
        else -> turnObj?.get("startedAt") ?: turn.startedAt?.let { JsNum(it.toDouble()) }
    }
    return MessageTime.messageClockTime(stamp, zone)
}

/** The agent reply head (chat-view.tsx:782-797): provider glyph, the provider's name, the model the turn was served by. */
@Immutable
internal data class AgentHead(val label: String, val provider: String?, val servedModel: String?)

/** W6-B R2 (chat-view.tsx:836-843): the id of the turn's first message block that renders (text, or the interrupted mark), else null. */
internal fun firstReplyBlockId(turn: TurnProjection): String? {
    for (id in turn.blocks) {
        val b = turn.blocksById[id] ?: continue
        if (b.kind == Vocab.BLOCK_MESSAGE && (!b.text.isNullOrEmpty() || b.aborted == true)) return id
    }
    return null
}

/**
 * R10 (components/live-thinking.ts:20-35): the id of the turn's live thinking block, or null. Off without [showThinking] or on a
 * finished turn; any message block with non-blank text (even before a tool call) ends it; otherwise the newest thinking block
 * with non-empty text is the live one.
 */
internal fun liveThinkingBlockId(turn: TurnProjection, showThinking: Boolean): String? {
    if (!showThinking || turn.status == Vocab.TURN_DONE) return null
    var newest: String? = null
    for (id in turn.blocks) {
        val b = turn.blocksById[id] ?: continue
        if (b.kind == Vocab.BLOCK_MESSAGE && !b.text.isNullOrBlank()) return null
        if (b.kind == Vocab.BLOCK_THINKING && !b.text.isNullOrEmpty()) newest = id
    }
    return newest
}

/**
 * The transcript rows for [projection], turn by turn in `turnOrder` (chat-view.tsx:3351-3527):
 * trimmed leading turns collapse into one [ChatItem.LoadEarlier]; each turn yields its
 * continuation marker, then its blocks segmented like the web's `segmentBlocks` — every run of
 * consecutive tool calls without media becomes one [ChatItem.ToolGroup] (its cards follow only
 * while [groupOpen] says it is open), every other block its own row (thinking only when
 * [showThinking] and non-empty; a message only with text or the interrupted mark; AskUserQuestion's
 * card suppressed — the question card stands in). A hidden block still breaks a run, as on the web.
 * Then, for a rich Codex session ([richCodex]), the turn's plan, aggregate diff and reviews;
 * denials, the api-retry marker and a non-ok outcome.
 *
 * T6.3: a permission denial follows the call it refused (placeDenials; inside an open group, after
 * its block), else trails its turn; an answered AskUserQuestion shows its record in the tool's slot
 * (or at the turn's tail when the block is gone). Below every turn: the homeless denials, then the
 * ACTIVE turn's pending approvals (unless [showApprovals] is off: `interactiveApprovals === false`)
 * and questions, as chat-view.tsx:3544-3662 orders them.
 */
internal fun buildChatItems(
    projection: SessionProjection,
    tree: JsObj?,
    showThinking: Boolean,
    zone: ZoneId = ZoneId.systemDefault(),
    richCodex: Boolean = false,
    groupOpen: (key: String, default: Boolean) -> Boolean = { _, default -> default },
    showApprovals: Boolean = true,
    /** I-1: the client's key for this session (the cards' identity); null = the tree's own id (tests). */
    consentSessionId: String? = null,
    /** #273: the session this one continues after a handover (AgentSession.handedOffFrom), for the "Handover from" label. */
    handedOffFrom: String? = null,
    /** W34: the server speaks protocol >= 151 ([com.tether.app.client.Handover.v151]): the handover notices read the web's new words. */
    handoverV151: Boolean = false,
    /** v175: the server speaks protocol >= 175 ([com.tether.app.client.proposalCardSupported]): a proposal shows as its card and replaces its tool row. */
    proposalCard: Boolean = false,
    /** R9: a restart commit is pending (its force flag); null = none. Drawn after the session's provider notices. */
    restartLive: Boolean? = null,
    /** w105: the mark captured when the session was opened (null = no divider). */
    newSince: NewSinceDivider.Mark? = null,
    signedOut: SignedOutRow? = null,
): List<ChatItem> {
    val items = ArrayList<ChatItem>(projection.turnOrder.size * 3)
    // T6.6 r2: the session the notice / limit rows belong to (their lazy keys carry it).
    val scope = consentSessionId ?: projection.tetherSessionId
    val trimmed = trimmedTurnCount(projection)
    if (trimmed > 0) items.add(ChatItem.LoadEarlier(trimmed))
    // T6.3: the cards read the tree (the typed projection's when there is none).
    val state = cardTree(projection, tree)
    val placement = placeDenials(state)
    val taskAnchors = anchorTaskRows(state)
    val firstUserTurn by lazy(LazyThreadSafetyMode.NONE) { firstUserTurnId(state) }
    val runs by lazy(LazyThreadSafetyMode.NONE) { collectSubagentRuns(state) }
    val denialKeys = HashMap<String, Int>()
    fun runFor(d: DenialView): RunRef? =
        if (!d.subagent) null else runForToolId(runs, d.toolId)?.let { RunRef(it.runId, it.title, d.toolId) }
    fun denialItem(turnId: String?, turnObj: JsObj?, d: DenialView, nested: Boolean, startsGroup: Boolean, tight: Boolean): ChatItem.Denial {
        val base = (if (turnId != null) "$turnId/denial/" else "late-denial/") + d.toolId
        val ordinal = denialKeys.getOrDefault(base, 0).also { denialKeys[base] = it + 1 }
        val input = if (turnId != null) deniedToolInput(turnObj, d.toolId) else lateDenialToolInput(state, d.toolId)
        return ChatItem.Denial(turnId, d, denialTarget(input), runFor(d), nested, startsGroup, tight, ordinal)
    }
    val treeTurns = tree?.get("turnsById") as? JsObj
    val stateTurns = state["turnsById"] as? JsObj
    // T6.4 (chat-view.tsx:3480-3528): finished background commands join the turns by launch time.
    // T6.6: whose provider notices show (a rich Codex session's, a Claude session's), and the
    // turn_interrupted accounts by turn.
    val sessionNoticeLabel = sessionNoticeProviderLabel(projection.provider) // D-GH-21: the session tail shows for every provider (web E.3)
    val turnNoticeLabel = turnNoticeProviderLabel(projection.provider, richCodex)
    val interrupts = interruptNoticesByTurn(state)
    val finishedBg = finishedBackgroundCommands(state)
    var bgIndex = 0
    var lastTs = 0.0
    // w105 (chat-view.tsx:2343): the turn the divider goes before; a turn with no start time is old.
    val newSinceTurnId = NewSinceDivider.dividerTurnId(
        projection.turnOrder,
        { id -> (treeTurns?.get(id) as? JsObj)?.get("startedAt").let { (it as? JsNum)?.value } ?: projection.turnsById[id]?.startedAt?.toDouble() },
        trimmed,
        newSince,
    )
    val errors = SessionErrorFlusher(sessionErrorEntries(projection, tree), scope) { items.add(it) }
    fun flushBg(ts: Double) {
        while (bgIndex < finishedBg.size && finishedBg[bgIndex].startedAt <= ts) items.add(ChatItem.BgCommand(finishedBg[bgIndex++]))
    }
    // v194 (chat-view.tsx answeredPrompts): answered dialogs no turn owned: before the first turn, after their turn, or at the end.
    val answeredSession = answeredSessionQuestions(state)
    fun sessionRecords(list: List<AnsweredSession>) = list.forEach { items.add(ChatItem.Answered("session", it.view, startsGroup = true)) }
    if (trimmed == 0) sessionRecords(answeredSession.filter { it.afterTurnId == null })
    projection.turnOrder.forEachIndexed { turnIndex, turnId ->
        if (turnIndex < trimmed) return@forEachIndexed
        val turn = projection.turnsById[turnId] ?: return@forEachIndexed
        val firstReply = firstReplyBlockId(turn)
        val liveThinking = liveThinkingBlockId(turn, showThinking)
        val turnObj = treeTurns?.get(turnId) as? JsObj
        // Monotonic clamp: a turn with no startedAt inherits the last known stamp.
        val startedAt = (turnObj?.get("startedAt") as? JsNum)?.value ?: turn.startedAt?.toDouble()
        lastTs = maxOf(lastTs, startedAt ?: lastTs)
        errors.flush(lastTs, drop = turnIndex == trimmed && trimmed > 0)
        flushBg(lastTs)
        if (turnId == newSinceTurnId) items.add(ChatItem.NewSince)
        val treeBlocks = turnObj?.get("blocksById") as? JsObj
        fun rawFor(blockId: String): JsObj? =
            treeBlocks?.get(blockId) as? JsObj ?: turn.blocksById[blockId]?.asTree()
        var first = true
        fun opens(): Boolean = first.also { first = false }
        val cardTurn = stateTurns?.get(turnId) as? JsObj
        val compactionPlace = placeCompactions(turnObj)
        val turnDenials = placement.byTurn[turnId]
        val answeredList = (cardTurn?.get("answeredQuestions") as? JsArr)?.mapNotNull { (it as? JsObj)?.let(::answeredView) }.orEmpty()
        if (turn.continuation) items.add(ChatItem.Continuation(turnId, opens()))
        // v175: with the card shown, each `propose_session` tool row gives way to its card, in place (below 175 the tool rows stay).
        val proposals = if (proposalCard) proposalViews(cardTurn) else emptyList()
        val chunks = proposalChunks(turn.blocks, proposals) { id ->
            val block = turn.blocksById[id]
            val raw = rawFor(id)
            // A cut (interrupted) call may still have made its proposal: it takes one like a call with no result. A failed call takes none.
            if (block?.kind != Vocab.BLOCK_TOOL || !isProposeSessionTool(block.name) || (raw?.isErrorBlock() == true && !raw.isInterrupted())) null
            else when (val output = raw?.get("output")) {
                null -> ""
                is JsStr -> output.value
                else -> JsCodec.stringify(output)
            }
        }
        for (chunk in chunks) {
        for (segment in segmentBlocks(chunk.blockIds, compactionPlace.anchors, ::rawFor)) {
            // `continue` below means "this segment draws nothing"; the do-while keeps the compaction note after it (v179) either way.
            do { when (segment) {
                is ActivitySegment.Group -> {
                    val raws = segment.blockIds.mapNotNull(::rawFor)
                    if (raws.isEmpty()) continue
                    val firstId = segment.blockIds.first()
                    val default = groupOpenByDefault(raws)
                    val open = groupOpen(ChatItem.groupKey(turnId, firstId), default)
                    items.add(
                        ChatItem.ToolGroup(
                            turnId = turnId,
                            firstBlockId = firstId,
                            summary = activitySummary(raws),
                            running = groupHasRunning(raws),
                            hasErrors = groupHasErrors(raws),
                            defaultOpen = default,
                            open = open,
                            startsGroup = opens(),
                        ),
                    )
                    if (open) {
                        segment.blockIds.forEach { blockId ->
                            val block = turn.blocksById[blockId] ?: return@forEach
                            items.add(ChatItem.Block(turnId, block, "", startsGroup = false, raw = rawFor(blockId), grouped = true, denied = !turnDenials?.byBlock?.get(blockId).isNullOrEmpty(), turnOpen = turn.status != Vocab.TURN_DONE))
                            turnDenials?.byBlock?.get(blockId)?.forEach { d ->
                                items.add(denialItem(turnId, cardTurn, d, nested = true, startsGroup = false, tight = true))
                            }
                        }
                    }
                }
                is ActivitySegment.Single -> {
                    val blockId = segment.blockId
                    val block = turn.blocksById[blockId] ?: continue
                    if (block.kind == Vocab.BLOCK_TOOL && block.name == "AskUserQuestion") {
                        // chat-view.tsx:3383-3393: the answer record takes the suppressed card's slot.
                        answeredList.firstOrNull { it.toolId == blockId }?.let { items.add(ChatItem.Answered(turnId, it, opens())) }
                        continue
                    }
                    val keep = when (block.kind) {
                        Vocab.BLOCK_THINKING -> showThinking && !block.text.isNullOrEmpty()
                        Vocab.BLOCK_MESSAGE -> !block.text.isNullOrEmpty() || block.aborted == true
                        else -> true
                    }
                    if (!keep) {
                        turnDenials?.byBlock?.get(blockId)?.forEach { d -> items.add(denialItem(turnId, cardTurn, d, nested = false, startsGroup = opens(), tight = false)) }
                        continue
                    }
                    val time = when (block.kind) {
                        Vocab.BLOCK_USER_MESSAGE -> blockTimeLabel(tree, turn, blockId, zone)
                        // R3: the web stamps a streaming reply too (chat-view.tsx:784, 815).
                        Vocab.BLOCK_MESSAGE -> blockTimeLabel(tree, turn, blockId, zone)
                        else -> ""
                    }
                    // T7.3: a `!` command's output block reads the tree too (its fields are not typed).
                    val raw = if (block.kind == Vocab.BLOCK_TOOL || block.kind == COMMAND_OUTPUT_BLOCK) rawFor(blockId) else null
                    val attribution = if (block.kind == Vocab.BLOCK_USER_MESSAGE) {
                        userMessageAttribution(rawFor(blockId), scope, handedOffFrom, firstUserBlock = turnId == firstUserTurn)
                    } else null
                    val replyLead = if (block.kind == Vocab.BLOCK_MESSAGE && blockId == firstReply) {
                        AgentHead(sessionNoticeLabel, projection.provider, turn.usage?.model?.takeIf { it.isNotBlank() })
                    } else null
                    items.add(ChatItem.Block(turnId, block, time, opens(), raw = raw, attribution = attribution, replyLead = replyLead, liveThinking = blockId == liveThinking, denied = !turnDenials?.byBlock?.get(blockId).isNullOrEmpty(), turnOpen = turn.status != Vocab.TURN_DONE))
                    turnDenials?.byBlock?.get(blockId)?.forEach { d -> items.add(denialItem(turnId, cardTurn, d, nested = false, startsGroup = opens(), tight = false)) }
                }
            } } while (false)
            // v179 (chat-view.tsx:4387): a compaction note follows the segment that ends on its anchor block.
            val lastId = when (segment) { is ActivitySegment.Group -> segment.blockIds.last(); is ActivitySegment.Single -> segment.blockId }
            compactionPlace.byBlock[lastId]?.forEach { items.add(ChatItem.Compaction(scope, turnId, it, opens(), tight = false, providerLabel = sessionNoticeLabel)) }
            // L5b (chat-view.tsx:4389-4394): the finished background tasks launched in this segment, after its note, never inside a group.
            if (taskAnchors.afterBlock.isNotEmpty()) {
                val segmentIds = when (segment) { is ActivitySegment.Group -> segment.blockIds; is ActivitySegment.Single -> listOf(segment.blockId) }
                segmentIds.forEach { id -> taskAnchors.afterBlock[id]?.forEach { items.add(ChatItem.Task(scope, taskRowView(it, state, residue = false), startsGroup = true)) } }
            }
        }
        chunk.card?.let { items.add(ChatItem.Proposal(turnId, it, opens())) }
        }
        if (richCodex && turnObj != null) {
            // `CodexRichTurnDetails`: one `.turnDetails` stack (space-sm apart) after the blocks.
            var inDetails = false
            fun tight(): Boolean = inDetails.also { inDetails = true }
            transcriptPlan(turnObj)?.takeIf(::planShows)?.let { items.add(ChatItem.TurnPlan(turnId, it, opens(), tight())) }
            turnUnifiedDiff(turnObj)?.takeIf { it.isNotEmpty() && !hasInlineFileChangeDiffs(turnObj) }?.let {
                items.add(ChatItem.TurnDiff(turnId, it, opens(), tight()))
            }
            reviews(turnObj).forEach { items.add(ChatItem.TurnReview(turnId, it, opens(), tight())) }
            // T6.6: `CodexNotices` (compactions first, then the turn's provider notices), same stack.
            compactionPlace.trailing.forEach { items.add(ChatItem.Compaction(scope, turnId, it, opens(), tight(), providerLabel = "Codex")) }
            providerNotices(turnObj["providerNotices"], "Codex", handoverV151).forEach { items.add(ChatItem.ProviderNotice(scope, turnId, it, opens(), tight())) }
        } else if (turnNoticeLabel != null && turnObj != null) {
            // issue #179 (chat-view.tsx:3438, 3751-3768): Claude / opencode / Pi / Reasonix turn notices, one `.notices` stack.
            var inStack = false
            providerNotices(turnObj["providerNotices"], turnNoticeLabel, handoverV151).forEach {
                items.add(ChatItem.ProviderNotice(scope, turnId, it, opens(), inStack))
                inStack = true
            }
        }
        turnDenials?.trailing?.forEach { d -> items.add(denialItem(turnId, cardTurn, d, nested = false, startsGroup = opens(), tight = false)) }
        val blocksById = cardTurn?.get("blocksById") as? JsObj
        answeredList.filter { blocksById?.has(it.toolId) != true }.forEach { items.add(ChatItem.Answered(turnId, it, opens())) }
        if (turn.apiRetry != null && turn.status != Vocab.TURN_DONE) items.add(ChatItem.Retry(turn, opens()))
        if (turn.outcome != null && turn.outcome != Vocab.OUTCOME_OK) {
            items.add(ChatItem.Outcome(turn, opens(), if (turn.outcome == Vocab.OUTCOME_CANCELLED) interrupts[turnId] else null, outcomeAt(turnObj, turn), turn.errorCause == TETHER_RESTART_TURN_CAUSE && restartMessageFollows(projection, turnId)))
        }
        sessionRecords(answeredSession.filter { it.afterTurnId == turnId })
    }
    sessionRecords(answeredSession.filter { it.afterTurnId != null && it.afterTurnId !in projection.turnOrder })
    errors.flush(Double.POSITIVE_INFINITY, drop = false) // errors newer than every turn (chat-view.tsx:3877)
    flushBg(Double.POSITIVE_INFINITY) // any command launched after the last turn
    // L5b (chat-view.tsx:4575-4580): a finished task with no launcher but a summary or an output file, after every turn.
    taskAnchors.residue.forEach { items.add(ChatItem.Task(scope, taskRowView(it, state, residue = true), startsGroup = true, residue = true)) }
    // T6.7: the `lastError` row stays as the fallback for a server before v145 (no sessionErrors), only where no entry says it (R1).
    fallbackLastError(projection.lastError, sessionErrorEntries(projection, tree))?.let { items.add(ChatItem.SessionError(scope, it)) }
    // T6.6 (chat-view.tsx:3537-3539): the session's own provider notices, one `.notices` stack.
    var sessionStack = false
    providerNotices(state["providerNotices"], sessionNoticeLabel, handoverV151).forEach {
        items.add(ChatItem.ProviderNotice(scope, null, it, startsGroup = !sessionStack, tight = sessionStack))
        sessionStack = true
    }
    if (restartLive != null) items.add(ChatItem.RestartLive(scope, restartLive))
    placement.homeless.forEach { d -> items.add(denialItem(null, null, d, nested = false, startsGroup = true, tight = false)) }
    // T6.6 (chat-view.tsx:3555-3604): external advancement / background loss.
    sessionNotices(state).forEachIndexed { i, n -> items.add(ChatItem.SessionNotice(scope, n, i)) }
    // ta-4za3: the card's host rows are built here, off the main thread (the layout cache), not when it composes.
    if (showApprovals) pendingApprovals(state, consentSessionId).forEach { GrantLayouts.of(it); items.add(ChatItem.Approval(it)) }
    // T6.6 (chat-view.tsx:3628-3652): the limit card or its scheduled row, before the questions.
    rateLimitPrompt(state)?.let { items.add(ChatItem.RateLimit(scope, it)) }
    val answeredIds = answeredRequestIds(state)
    pendingQuestions(state, consentSessionId).forEach { items.add(ChatItem.Question(it, answered = it.requestId in answeredIds)) }
    signedOut?.let { items.add(ChatItem.SignedOut(scope, it)) }
    return items
}

/** T6.7: the session's `lastError` as the row shows it (cleaned, bounded), or null when nothing is left. */
internal fun sessionErrorText(lastError: String?): String? =
    com.tether.app.client.LabelText.clean(lastError, NOTICE_BODY_MAX).ifEmpty { null }

/** W50-R1 (chat-view.tsx:3802): `turn.errorAt ?? turn.endedAt`, the tree's number first (a fractional ts stays whole). */
internal fun outcomeAt(turnObj: JsObj?, turn: TurnProjection): Double? =
    (turnObj?.get("errorAt") as? JsNum)?.value ?: (turnObj?.get("endedAt") as? JsNum)?.value
        ?: turn.errorAt?.toDouble() ?: turn.endedAt?.toDouble()

/** A run of a turn's blocks and the proposal card that follows it (null for the last run when no card is owed there). */
internal class ProposalChunk(val blockIds: List<String>, val card: ProposalView?)

/** Which proposal stands at which call of a turn; [unplaced] have no call in the turn and close it. */
internal class ProposalPlaces(val byBlock: Map<String, ProposalView>, val unplaced: List<ProposalView>)

private val OTHER_RESULT = Regex("""error\\*"\s*:\s*\\*"|proposalId""")

/**
 * proposal-card-model.ts pairProposals. [callOutput] is null for a block that is no propose call which went through (another tool,
 * failed without being cut), else the call's result as text ("" while it has none). A result names its proposalId; a call with no
 * readable result takes the next proposal in order.
 */
internal fun pairProposals(blocks: List<String>, proposals: List<ProposalView>, callOutput: (String) -> String?): ProposalPlaces {
    val byBlock = HashMap<String, ProposalView>()
    val left = ArrayList(proposals)
    val unnamed = ArrayList<String>()
    for (id in blocks) {
        if (left.isEmpty()) break
        val output = callOutput(id) ?: continue
        val at = left.indexOfFirst { output.contains(it.proposalId) }
        if (at >= 0) byBlock[id] = left.removeAt(at)
        // The tool's own refusal ({"error": "…"}, however often it was re-encoded) or another proposal's result takes nothing.
        else if (!OTHER_RESULT.containsMatchIn(output)) unnamed.add(id)
    }
    for (id in unnamed) if (left.isNotEmpty()) byBlock[id] = left.removeAt(0)
    return ProposalPlaces(byBlock, left)
}

/** The turn's blocks split at each call a card stands at ([pairProposals]); the unplaced cards follow the last run. */
internal fun proposalChunks(blocks: List<String>, proposals: List<ProposalView>, callOutput: (String) -> String?): List<ProposalChunk> {
    if (proposals.isEmpty()) return listOf(ProposalChunk(blocks, null))
    val places = pairProposals(blocks, proposals, callOutput)
    val out = ArrayList<ProposalChunk>()
    var run = ArrayList<String>()
    for (id in blocks) {
        val card = places.byBlock[id]
        if (card != null) {
            out.add(ProposalChunk(run, card))
            run = ArrayList()
        } else run.add(id)
    }
    out.add(ProposalChunk(run, places.unplaced.firstOrNull()))
    places.unplaced.drop(1).forEach { out.add(ProposalChunk(emptyList(), it)) }
    return out
}

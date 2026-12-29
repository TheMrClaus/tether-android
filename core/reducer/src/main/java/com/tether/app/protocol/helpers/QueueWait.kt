package com.tether.app.protocol.helpers

import com.tether.app.protocol.i18n.tr
import com.tether.app.protocol.i18n.trn
import com.tether.app.protocol.model.QueuedMessage
import com.tether.app.protocol.tree.JsStr

/**
 * Delivery UI words (delivery-composer-spec §1 V4/V5, §3.2, §4.1, §4.1a A/C). Pure, no clock reads. ta-ceo's
 * deferred-wait copy (formatWaited, liveWorkCopy, deferredWaitCopy, the 60 s choice) is RETIRED with the old row wait choice
 * (spec §3.2): a queued row now says V4 or V5, and the only client action is "Interrupt and send" (§4.2).
 * [stopConfirms] only decides WHETHER the composer's Stop confirms (live visible work that Stop ends); the words are [interruptCostCopy] + [steeredStopCopy].
 */
object QueueWait {

    /** What a turn-wide Stop would destroy right now (chat-view.tsx:1974 `liveWork`). */
    data class LiveWork(val openTools: Int = 0, val outstandingBackground: Int = 0) {
        companion object {
            val None = LiveWork()
        }
    }

    private fun both(items: List<String>): String =
        if (items.size <= 1) items.joinToString("") else tr("{head} and {last}", "head" to items.dropLast(1).joinToString(", "), "last" to items.last())

    // lib/queue-wait.mjs:17
    private fun count(value: Int): Int = if (value > 0) value else 0

    /**
     * Whether the composer's Stop asks for a confirmation (spec §4.3, §4.1c A.3): an open tool call, or a visible background task
     * that Stop ENDS. Background tasks that Stop spares ([backgroundSpared]) never open it. The words are [interruptCostCopy].
     */
    fun stopConfirms(work: LiveWork, backgroundSpared: Boolean = false): Boolean =
        count(work.openTools) > 0 || (count(work.outstandingBackground) > 0 && !backgroundSpared)

    /** First protocol version whose server declares the persistent Claude engine's Stop spares background work (D-L148-1 (1)). */
    const val SPARED_PROTOCOL_MIN = 155

    /**
     * Spec §4.1c A.2 / D-L148-1 (1): background tasks are spared only for provider `claude`, when the connected server's protocol is
     * >= [SPARED_PROTOCOL_MIN] AND the provider row's `capabilities.persistentSessions` is true. Anything else (an older server,
     * the per-turn engine, an unknown version) keeps the §4.1 "may stop" words.
     */
    fun backgroundSpared(provider: String?, serverProtocol: Int?, persistentSessions: Boolean): Boolean =
        provider == "claude" && persistentSessions && serverProtocol != null && serverProtocol >= SPARED_PROTOCOL_MIN

    /**
     * The screen-level input of [backgroundSpared] (ChatScreen's composer): the session's provider row is looked up in [providers] by
     * id, and [serverProtocol] must be the CONNECTED SERVER's protocol (`serverProtocolVersion`), never a client constant. No session = false.
     */
    fun backgroundSparedFor(
        session: com.tether.app.protocol.model.AgentSession?,
        providers: List<com.tether.app.protocol.model.ProviderInfo>,
        serverProtocol: Int?,
    ): Boolean = session != null && backgroundSpared(
        session.provider,
        serverProtocol,
        providers.firstOrNull { it.id == session.provider }?.capabilities?.persistentSessions == true,
    )

    // ---- spec §4.1: the cost sentence ----------------------------------------------------------------

    /** Spec §4.1: foreground tool calls are certain to stop only on Claude and Pi (probed); every other engine is not. */
    fun foregroundCertain(provider: String?): Boolean = provider == "claude" || provider == "pi"

    /** Spec §4.1: background tasks are visible to Tether only where the engine reports them (today Claude). */
    fun backgroundVisible(provider: String?): Boolean = provider == "claude"

    /** First protocol whose server accepts `interrupt.stopBackground` and reports `backgroundTerminals` / `unstoppedBackground` (v156, additive). */
    const val STOP_BACKGROUND_PROTOCOL_MIN = 156

    /** The ONE gate of the "Also stop" box and of the `stopBackground` flag: the CONNECTED SERVER's protocol (`serverProtocolVersion`), never a client constant. */
    fun stopBackgroundSupported(serverProtocol: Int?): Boolean = serverProtocol != null && serverProtocol >= STOP_BACKGROUND_PROTOCOL_MIN

    // ---- v165: Steer on a waiting message ----------------------------------------------------------------

    /** First protocol whose server takes `queue-steer`, `interrupt.queueId` and the `queueSteerMode` setting (v165). */
    const val STEER_PROTOCOL_MIN = 165

    /** The ONE gate of the Steer frame, the row-specific interrupt and the setting row: the CONNECTED SERVER's protocol, never a client constant. */
    fun steerSupported(serverProtocol: Int?): Boolean = serverProtocol != null && serverProtocol >= STEER_PROTOCOL_MIN

    const val QUEUE_STEER_MODE_AUTO = "auto"
    const val QUEUE_STEER_MODE_HOLD = "hold"

    /** `queueSteerMode` "hold" only: absent, "auto" or any other value is automatic (the default). A server below 165 never holds. */
    fun steerHeld(mode: String?, serverProtocol: Int?): Boolean = steerSupported(serverProtocol) && mode == QUEUE_STEER_MODE_HOLD

    /** What pressing the action on one row does: the label follows the ROW's outcome, not the engine alone. */
    enum class RowAction { Steer, InterruptAndSend }

    /**
     * The row's action: a row that would go into the running turn natively (the engine can steer, no attachments, the server has not
     * refused it) reads Steer; a row whose Steer would interrupt (attachments, an engine that cannot steer, or a refused steer)
     * reads Interrupt and send.
     */
    fun rowAction(steerCapable: Boolean, message: QueuedMessage, refused: Boolean = false): RowAction =
        if (steerCapable && !refused && message.attachmentIds.isNullOrEmpty() && message.attachments.isNullOrEmpty()) RowAction.Steer else RowAction.InterruptAndSend

    /**
     * Whether a row gets the action at all: the operator's own or another session's (editing stays the operator's), waiting (not
     * held), and either every row (v165) or the next one (older). Tether's handover instruction never does, and another session's
     * row does not while a handover is pending ([handoverPending]: the server refuses it).
     */
    fun rowOffersAction(message: QueuedMessage, steerSupported: Boolean, nextRowId: String?, handoverPending: Boolean = false): Boolean =
        !message.held && !message.isHandoverRequest && !(handoverPending && message.isPeer) && (steerSupported || message.queueId == nextRowId)

    // ---- spec §4.1f F.1 / F.3 / B.1 / B.3 (twin of lib/queue-wait.ts + lib/claude-stop-band.ts, tether w2-int) ----------------

    /** lib/claude-stop-band.ts CLAUDE_SPARES_BACKGROUND_FROM: the first Claude CLI whose interrupt spares background agents. */
    const val CLAUDE_SPARES_BACKGROUND_FROM = "2.1.246"

    enum class ClaudeStopBand { Spares, EndsAgents, Unknown }

    /** lib/claude-stop-band.ts `claudeStopBand`: `Spares` >= 2.1.246, `EndsAgents` below it, `Unknown` for an absent or malformed version (never a guess). */
    fun claudeStopBand(cliVersion: String?): ClaudeStopBand {
        if (cliVersion.isNullOrEmpty()) return ClaudeStopBand.Unknown
        return try {
            if (VersionCompare.compareVersionTriples(JsStr(cliVersion), JsStr(CLAUDE_SPARES_BACKGROUND_FROM)) >= 0.0) {
                ClaudeStopBand.Spares
            } else {
                ClaudeStopBand.EndsAgents
            }
        } catch (_: JsError) {
            ClaudeStopBand.Unknown
        }
    }

    /** spec §4.1f F.3: what the sentence says about background work an engine does NOT report. */
    enum class BackgroundTail { MayStop, KeepsRunning }

    /** lib/queue-wait.ts `stopFactsFor` result. */
    data class StopFacts(
        val foregroundCertain: Boolean,
        val backgroundVisible: Boolean,
        val backgroundSpared: Boolean,
        val backgroundTail: BackgroundTail,
    )

    /**
     * lib/queue-wait.ts `stopFactsFor`: per-engine facts of the cost sentence. [cliVersion] is the version the RUNNING Claude CLI
     * reported (the projection's `cliVersion`): a CLI below 2.1.246 (or one that reported none) does not spare background agents, so
     * `backgroundSpared` needs the Spares band (F.1) as well as `persistentSessions`. Supersedes [backgroundSparedFor]'s protocol-155 stand-in.
     */
    fun stopFactsFor(
        provider: String?,
        persistentSessions: Boolean = false,
        cliVersion: String? = null,
        engineGeneration: String? = null,
    ): StopFacts = StopFacts(
        foregroundCertain = provider == "claude" || provider == "pi" || provider == "reasonix",
        backgroundVisible = provider == "claude",
        backgroundSpared = provider == "claude" && persistentSessions && claudeStopBand(cliVersion) == ClaudeStopBand.Spares,
        backgroundTail = if (provider == "reasonix" || (provider == "codex" && engineGeneration == "codex-app-server-v2")) {
            BackgroundTail.KeepsRunning
        } else {
            BackgroundTail.MayStop
        },
    )

    /** spec §4.1f B.1: the background work a checked "Also stop" box would stop, per kind. */
    data class BackgroundStoppable(val tasks: Int = 0, val terminals: Int = 0, val spawned: Int = 0)

    /** A spawned-run row as [backgroundStoppable] reads it. */
    data class SpawnedRun(val status: String? = null, val origin: String? = null)

    /**
     * lib/queue-wait.ts `backgroundStoppable`: Claude persistent = every counted background task ([outstandingBackground] is the
     * server's basis, `stoppableBackgroundTaskCount`); Codex terminals = the app-server's main-thread count (`backgroundTerminals`); every
     * harness = the RUNNING spawn_agent runs this server started (origin "spawned").
     */
    fun backgroundStoppable(
        provider: String?,
        persistentSessions: Boolean = false,
        outstandingBackground: Int = 0,
        terminals: Int = 0,
        spawnedRuns: List<SpawnedRun> = emptyList(),
    ): BackgroundStoppable = BackgroundStoppable(
        tasks = if (provider == "claude" && persistentSessions) count(outstandingBackground) else 0,
        terminals = count(terminals),
        spawned = spawnedRuns.count { it.status == "running" && it.origin == "spawned" },
    )

    fun stoppableTotal(stoppable: BackgroundStoppable?): Int =
        if (stoppable == null) 0 else count(stoppable.tasks) + count(stoppable.terminals) + count(stoppable.spawned)

    /** spec §4.1f B.3: `1 background task and 2 spawned agents` - kinds in this order, zero counts dropped. */
    fun stopItems(stoppable: BackgroundStoppable?): String {
        val items = ArrayList<String>(3)
        if (stoppable != null) {
            if (count(stoppable.tasks) > 0) items.add(trn(count(stoppable.tasks), "{n} background task", "{n} background tasks"))
            if (count(stoppable.terminals) > 0) items.add(trn(count(stoppable.terminals), "{n} background terminal", "{n} background terminals"))
            if (count(stoppable.spawned) > 0) items.add(trn(count(stoppable.spawned), "{n} spawned agent", "{n} spawned agents"))
        }
        return both(items)
    }

    /** The box label: `Also stop {items}`, no full stop. */
    fun alsoStopLabel(stoppable: BackgroundStoppable?): String = tr("Also stop {items}", "items" to stopItems(stoppable))

    /**
     * The ONE cost sentence of Stop and of Interrupt and send (spec §4.1 + §4.1f B.3), word for word lib/queue-wait.ts `interruptCostCopy`.
     * [alsoStop] = what the "Also stop" box covers WHEN CHECKED (null when unchecked or when there is no box).
     */
    fun interruptCostCopy(
        work: LiveWork,
        foregroundCertain: Boolean,
        backgroundVisible: Boolean,
        backgroundSpared: Boolean = false,
        backgroundTail: BackgroundTail = BackgroundTail.MayStop,
        alsoStop: BackgroundStoppable? = null,
    ): String {
        val spared = backgroundVisible && backgroundSpared
        val tools = count(work.openTools)
        val bg = count(work.outstandingBackground)
        val toolText = trn(tools, "{n} running tool call", "{n} running tool calls")
        val bgText = trn(bg, "{n} background task", "{n} background tasks")
        val covered = count(alsoStop?.tasks ?: 0) > 0
        val alsoItems = stopItems(alsoStop)
        val certain = ArrayList<String>(2).apply {
            add(tr("the current response"))
            if (foregroundCertain && tools > 0) add(toolText)
        }
        val maybe = ArrayList<String>(2).apply {
            if (!foregroundCertain && tools > 0) add(toolText)
            if (backgroundVisible && !spared && !covered && bg > 0) add(bgText)
        }
        val stops = if (maybe.isEmpty()) tr("Stops {certain}.", "certain" to both(certain))
        else tr("Stops {certain}, and may stop {maybe}.", "certain" to both(certain), "maybe" to both(maybe))
        return stops +
            (if (alsoItems.isNotEmpty()) tr(" It also stops {alsoItems}.", "alsoItems" to alsoItems) else "") +
            (if (covered) trn(count(alsoStop?.tasks ?: 0), " Claude is told the task stopped and may reply right away.", " Claude is told the tasks stopped and may reply right away.") else "") +
            (if (spared && !covered && bg > 0) trn(bg, " {n} background task keeps running.", " {n} background tasks keep running.") else "") +
            (if (backgroundVisible) "" else if (backgroundTail == BackgroundTail.KeepsRunning) {
                if (alsoItems.isNotEmpty()) tr(" Other background work the agent started keeps running.") else tr(" Background work the agent started keeps running.")
            } else {
                if (alsoItems.isNotEmpty()) tr(" It may also stop other background work the agent started.") else tr(" It may also stop background work the agent started.")
            })
    }

    /**
     * Spec §4.1a A: the line for messages already sent INTO the running turn ([steered] = n of them), or "" when n = 0 or
     * the engine has no row below. Every line says "may".
     */
    fun steeredStopCopy(provider: String?, steered: Int): String {
        if (steered < 1) return ""
        return when (provider) {
            "claude" -> trn(steered, "The message you sent into this turn may still run after Stop.", "The {n} messages you sent into this turn may still run after Stop.")
            "opencode" -> trn(steered, "The message you sent into this turn may wait and go with your next message.", "The {n} messages you sent into this turn may wait and go with your next message.")
            "codex", "pi" -> trn(steered, "The message you sent into this turn may go back to the queue, after any newer messages.", "The {n} messages you sent into this turn may go back to the queue, after any newer messages.")
            else -> ""
        }
    }

    /** lib/queue-wait.ts `stopDescription`: `{cost} {line}`, the line omitted when empty. */
    fun stopDescription(cost: String, line: String): String = listOf(cost, line).filter { it.isNotEmpty() }.joinToString(" ")

    // ---- spec §1 V4/V5, §3.2 --------------------------------------------------------------------------

    val QUEUED_TURN_END_COPY: String get() = tr("Queued on the server \u00B7 sends when this turn ends")
    val QUEUED_STEER_COPY: String get() = tr("Queued on the server \u00B7 goes into this turn at the agent\u2019s next step")
    val QUEUED_HOLD_COPY: String get() = tr("Queued on the server \u00B7 waits for Steer or the end of this turn")
    val QUEUED_NOT_STEERED_COPY: String get() = tr("Queued on the server \u00B7 the agent could not take it into this turn; it sends when this turn ends")
    val NOT_STEERED_LABEL: String get() = tr("Not steered")
    val NOT_STEERED_META: String get() = tr("Not steered \u00B7 sends when this turn ends")
    val HOLD_META: String get() = tr("Waits for Steer or the turn end")

    /**
     * THE one V5 predicate (label and glyph both read it): the engine can steer, the row has no attachments (never steered in the
     * first ship, D-L143-3) and it is not a legacy `next-call` row (spec §3.2: legacy renders as V4). Otherwise V4.
     */
    fun isSteered(steerCapable: Boolean, message: QueuedMessage): Boolean =
        steerCapable && message.attachmentIds.isNullOrEmpty() && message.attachments.isNullOrEmpty() && !message.atToolBoundary

    /**
     * The wait label of a waiting operator row. [hold]: the setting is "Hold until I press Steer" (v165), so a row that would go in
     * on its own waits for Steer or the turn end instead. [refused]: the server could not take this row into the turn; it keeps
     * its place and sends when the turn ends.
     */
    fun queuedLabel(steerCapable: Boolean, message: QueuedMessage, hold: Boolean = false, refused: Boolean = false): String = when {
        refused -> QUEUED_NOT_STEERED_COPY
        isSteered(steerCapable, message) -> if (hold) QUEUED_HOLD_COPY else QUEUED_STEER_COPY
        else -> QUEUED_TURN_END_COPY
    }

    // ---- spec §4.1a C: held rows ----------------------------------------------------------------------

    /** The reason lead of a held row: `open_failed` or absent, `steer_uncertain`, `attachment_missing`; any other value reads "Not sent.". */
    fun heldReasonLead(reason: String?): String = when (reason) {
        null, "open_failed" -> tr("Not sent: the session failed to open.")
        "steer_uncertain" -> tr("May not have reached the agent; it was not sent again.")
        "attachment_missing" -> tr("Not sent: an attachment was missing when it was time to send.")
        else -> tr("Not sent.")
    }

    /** The row's hint: names only what works, by row kind and reason. */
    fun heldHint(reason: String?, peer: Boolean, handoverRequest: Boolean): String = when {
        handoverRequest -> tr("Stop handover in the Session links menu (\u22EF) cancels it.")
        peer -> tr("This message from another session cannot be edited; remove it.")
        reason == "steer_uncertain" -> tr("Edit to resend it, or remove it.")
        reason == "attachment_missing" -> tr("Edit to send the text without it, or remove this message.")
        else -> tr("Edit to send it again, or remove it.")
    }

    /** Label = reason lead + " " + hint (exact). [message] must be [QueuedMessage.held]. */
    fun heldLabel(message: QueuedMessage): String =
        heldReasonLead(message.heldReason) + " " + heldHint(message.heldReason, message.isPeer, message.isHandoverRequest)

    // ---- spec §4.2: Interrupt and send ----------------------------------------------------------------

    /**
     * The one row that may offer "Interrupt and send": the FIRST non-held row of the WHOLE queue (the server delivers one row
     * per turn, in order), and only when it is the operator's own. A peer, handover or notice row first = none.
     */
    fun interruptAndSendRowId(queue: List<QueuedMessage>): String? {
        val next = queue.firstOrNull { !it.held } ?: return null
        return next.queueId.takeIf { next.isOperatorMessage }
    }

    // ---- tth-5u90 / D-GH-8: the compact queue row (twin of lib/queue-wait.ts queueRowSummary) -----------

    const val QUEUE_PREVIEW_CAP = 300
    private const val PEER_HEAD = "Message from session "

    enum class QueueRowGlyph { Clock, CornerDownRight, AlertTriangle, ArrowRightLeft }
    enum class QueueLeadTone { Muted, Ink, Danger }

    /** One row's compact words: the same table, strings and precedence as the web's `queueRowSummary` (parity test pins both). */
    data class QueueRowSummary(
        val glyph: QueueRowGlyph,
        val lead: String,
        val leadTone: QueueLeadTone,
        val preview: String,
        /** "2 files" / "1 image" / "" */
        val attachments: String,
        val kindName: String,
        val sheetTitle: String,
        val meta: String,
    )

    private fun attachmentWords(count: Int, images: Int): String {
        if (count <= 0) return ""
        return if (images == count) trn(count, "{n} image", "{n} images") else trn(count, "{n} file", "{n} files")
    }

    private fun oneLine(text: String): String = text.replace(Regex("\\s+"), " ").trim().take(QUEUE_PREVIEW_CAP)

    /** Mirrors lib/peer-message.mjs displayPrefix + peerBodyFromDisplay (server code, so mirrored not imported). */
    private fun peerSplit(text: String, fromSessionId: String?, fromSessionName: String?): Pair<String, String> {
        val id = fromSessionId ?: ""
        if (id.isNotEmpty() && text.startsWith(PEER_HEAD)) {
            val marker = " ($id): "
            val at = text.indexOf(marker, PEER_HEAD.length)
            if (at >= 0) return text.substring(PEER_HEAD.length, at) to text.substring(at + marker.length)
        }
        return (fromSessionName?.takeIf { it.isNotEmpty() } ?: tr("another session")) to text
    }

    /**
     * The summary of one queued row. [handedOff]: the row stayed on a handed-off source (held recipe, Remove only). A held handover instruction reads "Not sent" like a handed-off one (QA B1). Precedence
     * (spec 2.2 + QD round 2 R2-N1/N2): a held operator `steer_uncertain` row reads "Unconfirmed" (danger tone, warning glyph) even on a
     * handed-off strip, whose wait label stays handedOffRowLabel; every other held or handed-off row reads "Not sent".
     */
    fun queueRowSummary(
        message: QueuedMessage,
        steer: Boolean = false,
        movesToNewSession: Boolean = false,
        handedOff: Boolean = false,
        /** v165: a row the setting holds (it would steer on its own): the turn-end row, with the hold words in the sheet. */
        holdByMode: Boolean = false,
        /** v165: the server could not take this row into the turn: "Not steered", it sends when the turn ends. */
        steerRefused: Boolean = false,
    ): QueueRowSummary {
        val count = message.attachments?.size ?: message.attachmentIds?.size ?: 0
        val images = message.attachments?.count { it.mediaType.startsWith("image/") } ?: 0
        val files = attachmentWords(count, images)
        fun withFiles(name: String) = if (files.isNotEmpty()) "$name, $files" else name
        fun previewOf(text: String) = oneLine(text).ifEmpty { files }
        val heldLike = message.held || handedOff
        val operator = !message.isPeer && !message.isHandoverRequest

        if (message.isHandoverRequest) {
            return QueueRowSummary(
                if (heldLike) QueueRowGlyph.AlertTriangle else QueueRowGlyph.ArrowRightLeft,
                if (heldLike) tr("Not sent") else tr("Handover"),
                if (heldLike) QueueLeadTone.Danger else QueueLeadTone.Muted,
                previewOf(message.text), "", tr("Tether\u2019s handover instruction"), tr("Handover instruction"),
                if (heldLike) tr("Not sent") else tr("Runs when this turn ends"),
            )
        }
        if (message.isPeer) {
            val (name, body) = peerSplit(message.text, message.fromSessionId, message.fromSessionName)
            val kindName = tr("Message from session {name}, another agent, not you", "name" to name)
            return if (heldLike) {
                QueueRowSummary(QueueRowGlyph.AlertTriangle, tr("Not sent"), QueueLeadTone.Danger, previewOf(message.text), "", kindName, tr("From {name}", "name" to name), tr("Not sent"))
            } else {
                QueueRowSummary(QueueRowGlyph.Clock, tr("From {name}", "name" to name), QueueLeadTone.Ink, previewOf(body), "", kindName, tr("From {name}", "name" to name), tr("Another session, not you"))
            }
        }
        check(operator)
        if (heldLike) {
            val uncertain = message.held && message.heldReasonValue == "steer_uncertain"
            return QueueRowSummary(
                QueueRowGlyph.AlertTriangle, if (uncertain) tr("Unconfirmed") else tr("Not sent"), QueueLeadTone.Danger, previewOf(message.text), files,
                withFiles(if (uncertain) tr("Your queued message, unconfirmed") else tr("Your message, not sent")),
                tr("Queued message"), if (uncertain) tr("Maybe not delivered") else tr("Not sent"),
            )
        }
        if (movesToNewSession) {
            return QueueRowSummary(QueueRowGlyph.Clock, tr("To new session"), QueueLeadTone.Muted, previewOf(message.text), files, withFiles(tr("Your queued message")), tr("Queued message"), tr("Goes to the new session"))
        }
        if (steerRefused) {
            return QueueRowSummary(QueueRowGlyph.Clock, NOT_STEERED_LABEL, QueueLeadTone.Muted, previewOf(message.text), files, withFiles(tr("Your queued message, not steered")), tr("Queued message"), NOT_STEERED_META)
        }
        if (steer) {
            return QueueRowSummary(QueueRowGlyph.CornerDownRight, tr("Into this turn"), QueueLeadTone.Muted, previewOf(message.text), files, withFiles(tr("Your queued message")), tr("Queued message"), tr("Goes into this turn"))
        }
        return QueueRowSummary(QueueRowGlyph.Clock, "", QueueLeadTone.Muted, previewOf(message.text), files, withFiles(tr("Your queued message")), tr("Queued message"), if (holdByMode) HOLD_META else tr("Sends when this turn ends"))
    }
}

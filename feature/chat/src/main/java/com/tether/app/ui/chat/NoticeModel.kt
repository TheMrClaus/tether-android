package com.tether.app.ui.chat

import androidx.compose.runtime.Immutable
import com.tether.app.client.LabelText
import com.tether.app.protocol.i18n.perLanguage
import com.tether.app.protocol.i18n.tr
import com.tether.app.protocol.i18n.trn
import com.tether.app.protocol.model.SessionProjection
import com.tether.app.protocol.tree.JsArr
import com.tether.app.protocol.tree.JsNum
import com.tether.app.protocol.tree.JsObj
import com.tether.app.protocol.tree.JsStr
import com.tether.app.protocol.tree.JsValue
import java.time.Instant
import java.time.ZoneId

/*
 * T6.6: the notices of one session, read from its projection TREE (the typed projection carries no
 * dismiss keys): chat-view.tsx 3434-3471 (turn tails), 3533-3652 (session notices, the limit card,
 * the scheduled resume), codex-rich-renderers.tsx 366-418 (CodexNotices), lib/interrupt-notice.mjs.
 * Pure. Every server string is cleaned and bounded here (LabelText), before any composable sees it.
 */

/** A notice body's display bound (the reducer already bounds the stored text; this is the screen's). */
internal const val NOTICE_BODY_MAX = 2_000

/** One provider notice (`ProviderNoticeProjection`): a Codex notice, or Claude's model fallback (v124). */
@Immutable
data class ProviderNoticeView(
    val noticeId: String,
    /** "info" | "warning" | "error" (anything else was folded to "warning"). */
    val level: String,
    /** The bold lead-in: "<provider> · <code>" or just the provider. */
    val heading: String,
    val message: String,
    /** Null when the fold stamped none: the row then shows no X. */
    val dismissKey: String?,
    /** The engine-restart line (GH #287): the web's RotateCcw icon, no heading. */
    val restart: Boolean = false,
    private val dismissName: String? = null,
) {
    /** The dismiss button's accessible name. */
    val dismissLabel: String get() = dismissName ?: tr("Dismiss notice")
}

/** A Codex `context_compacted` record of one turn. */
@Immutable
internal data class CompactionView(val itemId: String, val dismissKey: String?, val afterBlockId: String? = null)

/** The session notices the transcript foot shows (external advancement, background loss). */
@Immutable
internal data class SessionNoticeView(val kind: String, val text: String, val dismissKey: String?, val dismissLabel: String)

/** A `turn_interrupted` notice, shown in words at its turn's outcome row (issue #184). */
@Immutable
internal data class InterruptNoticeView(val by: String?, val at: Double?, val stoppedTools: Int, val stoppedBackground: Int, val unstoppedBackground: Int = 0)

/** `state.rateLimitResume` while it asks for a choice or holds a schedule. */
@Immutable
internal data class RateLimitPromptView(
    /** "awaiting_choice" | "scheduled". */
    val status: String,
    /** The prompt's reset instant, exactly as the wire carries it (the choice is bound to it). */
    val resetsAt: Long,
    val resumeAt: Long,
)

private fun JsValue?.str(): String? = (this as? JsStr)?.value
private fun JsValue?.num(): Double? = (this as? JsNum)?.value?.takeIf { it.isFinite() }

/** A dismiss key as the wire may carry it (protocol-validate: non-empty, ≤ 512 units), else null. */
private fun dismissKeyOf(value: JsValue?): String? = value.str()?.takeIf { it.isNotEmpty() && it.length <= 512 }

/** codex-rich-renderers.tsx:402-404 — `<provider> · <code>` when the notice has a code. */
internal fun providerNoticeHeading(providerLabel: String, code: String?): String {
    val shown = LabelText.label(code)
    if (shown.isEmpty()) return providerLabel
    val title = if (providerLabel == "Reasonix") reasonixNoticeTitle(shown) else null
    return "$providerLabel · ${title ?: shown}"
}

private val REASONIX_NOTICE_TITLES by perLanguage {
    mapOf(
        "reasonix_approval_reported" to tr("Approvals not reported"),
        "reasonix_approval_mismatch" to tr("Approvals differ"),
        "reasonix_approval_changed" to tr("Approvals changed"),
        "reasonix_mode_changed" to tr("Mode changed"),
    )
}
private val REASONIX_NOT_APPLIED = Regex("^reasonix_.+_not_applied$")

/** lib/reasonix-notice-titles.ts, verbatim: human titles for Reasonix notice codes; unmapped codes are null. */
internal fun reasonixNoticeTitle(code: String?): String? {
    if (code.isNullOrEmpty()) return null
    REASONIX_NOTICE_TITLES[code]?.let { return it }
    if (REASONIX_NOT_APPLIED.matches(code)) return tr("Setting not applied")
    return null
}

/** The heading of a handover notice (#273): one plain "Tether" line, never the raw code. */
internal const val HANDOVER_NOTICE_HEADING = "Tether"

private val HANDOVER_NOTICE_QUIET = setOf("handover_scheduled", "handover_done", "handover_from")
private val HANDOVER_NOTICE_WORDS by perLanguage {
    mapOf(
        "handover_cancelled" to tr("The handover did not complete. Nothing more will be sent automatically."),
        "handover_not_delivered" to tr("The handover prompt was not delivered to the new session."),
        "handover_prompt_failed" to tr("The handover prompt could not be started."),
        "handover_row_not_moved" to tr("A queued message could not be moved to the new session."),
    )
}
internal val HANDOVER_NOTICE_GENERIC: String get() = tr("The handover did not complete as planned.")

/**
 * v151 (hu:292-309, ta-9wdf §4.4): the words that CHANGE on a server at protocol >= 151 ([com.tether.app.client.Handover.v151]).
 * An operator's Stop is its own notice code, and a held row now flushes on the source after any end, so "nothing more will be
 * sent" would be false. Keyed on the code alone, never the level. Below 151 the W33 words above stay byte for byte.
 */
private val HANDOVER_NOTICE_WORDS_V151 by perLanguage {
    mapOf(
        "handover_cancelled" to tr("The handover could not continue and has ended. Nothing was sent to a new session; waiting messages run here."),
        "handover_operator_stopped" to tr("You stopped the handover. Nothing was sent."),
    )
}

/**
 * lib/handover-ui.mjs handoverNoticeView: null for a notice that is not a handover one (render as usual); the quiet
 * success codes are hidden (the banners carry that state); any other `handover_*` code reads as ONE plain line.
 */
internal sealed interface HandoverNoticeView {
    data object Hide : HandoverNoticeView
    data class Words(val text: String) : HandoverNoticeView
}

internal fun handoverNoticeView(code: String?, v151: Boolean = false): HandoverNoticeView? {
    if (code == null || !code.startsWith("handover_")) return null
    if (code in HANDOVER_NOTICE_QUIET) return HandoverNoticeView.Hide
    val words = (if (v151) HANDOVER_NOTICE_WORDS_V151[code] else null) ?: HANDOVER_NOTICE_WORDS[code]
    return HandoverNoticeView.Words(words ?: HANDOVER_NOTICE_GENERIC)
}

/** The code of a peer-message receipt (GH #265): the server tells the SENDER what became of its queued peer message. */
private const val PEER_MESSAGE_RECEIPT_CODE = "peer_message_receipt"

/** GH #287: the restart result notice; lib/restart-engine-ui.ts RESTART_NOTICE_CODE / RESTART_DISMISS_LABEL / restartNoticeView. */
private const val ENGINE_RESTARTED_CODE = "engine_restarted"
internal val ENGINE_RESTART_DISMISS_LABEL: String get() = tr("Dismiss engine-restart notice")
internal val ENGINE_RESTART_FALLBACK: String get() = tr("Engine restarted")

/** A `providerNotices` list (session- or turn-scoped), in order; rows without an id or message are skipped.
 *
 * A `peer_message_receipt` notice with a non-empty message reads as the plain "Tether" line, as on the web (tether
 * lib/handover-ui.ts `peerReceiptNoticeView`, rendered by components/codex-rich-renderers.tsx): no provider heading, no
 * code, the server's sentence as the body, the same dismiss key as any notice (the web shows its dismiss control for it too). The web tests the raw message, the phone the cleaned one (the
 * same cleaning it applies to any server message). An empty message falls through to the usual heading. */
fun providerNotices(list: JsValue?, providerLabel: String, v151: Boolean = false): List<ProviderNoticeView> =
    (list as? JsArr)?.mapNotNull { item ->
        val o = item as? JsObj ?: return@mapNotNull null
        val id = o["noticeId"].str()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
        val message = LabelText.clean(o["message"].str(), NOTICE_BODY_MAX)
        val level = o["level"].str().takeIf { it == "info" || it == "error" } ?: "warning"
        // D-GH-25 / D-GH-L14: a success receipt (delivered, carried) is code + level "info" and shows nothing, on both tails;
        // the failure receipts (level warning) keep the Tether row below. The same rule as the web.
        if (o["code"].str() == PEER_MESSAGE_RECEIPT_CODE && o["level"].str() == "info") return@mapNotNull null
        if (o["code"].str() == ENGINE_RESTARTED_CODE) {
            // codex-rich-renderers.tsx:420-432: no heading, no code, the message (fallback words), the rotate icon, its own dismiss words.
            return@mapNotNull ProviderNoticeView(
                id, level, "", message.ifEmpty { ENGINE_RESTART_FALLBACK }, dismissKeyOf(o["dismissKey"]),
                restart = true, dismissName = ENGINE_RESTART_DISMISS_LABEL,
            )
        }
        if (o["code"].str() == PEER_MESSAGE_RECEIPT_CODE && message.isNotEmpty()) {
            return@mapNotNull ProviderNoticeView(id, level, HANDOVER_NOTICE_HEADING, message, dismissKeyOf(o["dismissKey"]))
        }
        // W129: a queued command that was not sent is a Tether line in the reader's language.
        val slashCode = o["code"].str()?.takeIf { it.startsWith("slash_") }
        if (slashCode != null) {
            val name = LabelText.label((o["params"] as? JsObj)?.get("name").str())
            val words = com.tether.app.protocol.reduce.SlashReasons.queued(slashCode, name) ?: message
            return@mapNotNull ProviderNoticeView(id, level, HANDOVER_NOTICE_HEADING, words, dismissKeyOf(o["dismissKey"]))
        }
        when (val handover = handoverNoticeView(o["code"].str(), v151)) {
            HandoverNoticeView.Hide -> return@mapNotNull null
            is HandoverNoticeView.Words ->
                return@mapNotNull ProviderNoticeView(id, level, HANDOVER_NOTICE_HEADING, handover.text, dismissKeyOf(o["dismissKey"]))
            null -> Unit
        }
        ProviderNoticeView(id, level, providerNoticeHeading(providerLabel, o["code"].str()), message, dismissKeyOf(o["dismissKey"]))
    }?.take(LabelText.MAX_ITEMS).orEmpty()

/** A turn's `compactions` (Codex). */
internal fun compactions(turn: JsObj?): List<CompactionView> =
    (turn?.get("compactions") as? JsArr)?.mapNotNull { item ->
        val o = item as? JsObj ?: return@mapNotNull null
        val id = o["itemId"].str() ?: return@mapNotNull null
        CompactionView(id, dismissKeyOf(o["dismissKey"]), o["afterBlockId"].str())
    }?.take(LabelText.MAX_ITEMS).orEmpty()

/**
 * v179 `placeCompactions` (chat-view.tsx:966-982): a note whose `afterBlockId` names a block of this turn follows that block
 * ([byBlock]); every other note (no anchor, null, an id the turn does not hold) keeps the end-of-turn row ([trailing]).
 */
internal data class CompactionPlace(val byBlock: Map<String, List<CompactionView>>, val trailing: List<CompactionView>) {
    val anchors: Set<String> get() = byBlock.keys
}

internal fun placeCompactions(turn: JsObj?): CompactionPlace {
    val blocks = turn?.get("blocksById") as? JsObj
    val byBlock = LinkedHashMap<String, MutableList<CompactionView>>()
    val trailing = ArrayList<CompactionView>()
    for (c in compactions(turn)) {
        val anchor = c.afterBlockId
        if (anchor != null && blocks?.has(anchor) == true) byBlock.getOrPut(anchor) { ArrayList() }.add(c) else trailing.add(c)
    }
    return CompactionPlace(byBlock, trailing)
}

/**
 * The provider whose notices the chat shows for this session, or null: a rich Codex session's
 * ("Codex") and a Claude session's ("Claude", issue #179 model fallback); nobody else's
 * (chat-view.tsx:3434-3440, 3537-3539).
 */
internal fun noticeProviderLabel(provider: String?, richCodex: Boolean): String? = when {
    richCodex -> "Codex"
    provider == "claude" -> "Claude"
    provider == "pi" -> "Pi"
    provider == "reasonix" -> "Reasonix"
    else -> null
}

/**
 * lib/provider-notice-label.ts (web E.3, tth-8d6; chat-view.tsx:3880-3887): the heading word of the SESSION tail's notice
 * block, for every provider; an id this app does not know (a newer server) reads "Agent". Turn tails and compactions keep
 * [noticeProviderLabel] / [turnNoticeProviderLabel].
 */
internal fun sessionNoticeProviderLabel(provider: String?): String = when (provider) {
    "claude" -> "Claude"
    "codex" -> "Codex"
    "opencode" -> "opencode"
    "pi" -> "Pi"
    "reasonix" -> "Reasonix"
    "dsh" -> "DeepSeek Harness"
    "antigravity" -> "Antigravity"
    "acp" -> "ACP"
    "gemini" -> "Gemini"
    else -> tr("Agent")
}

/**
 * The TURN tail's label (chat-view.tsx:3751-3768): the session list plus opencode, which the web
 * shows on turn tails only (the session tail, :3894-3898, has no opencode).
 */
internal fun turnNoticeProviderLabel(provider: String?, richCodex: Boolean): String? =
    noticeProviderLabel(provider, richCodex) ?: if (provider == "opencode") "opencode" else null

/** The plural rule's number for a JS count: only an exact 1 is singular. */
private fun pluralCount(value: Double): Int = if (value == 1.0) 1 else value.toInt().let { if (it == 1) 2 else it }

internal fun externalAdvancementText(turns: Double): String = trn(
    pluralCount(turns),
    "{n} turn advanced outside Tether (resumed in a terminal or another editor) — the latest turn above reflects that external activity.",
    "{n} turns advanced outside Tether (resumed in a terminal or another editor) — the latest turns above reflect that external activity.",
    "n" to jsCount(turns),
)

/** One whole sentence per cause; the task count is said only above one. */
internal fun backgroundLossText(kind: String, reason: String?, outstanding: Double): String {
    val n = pluralCount(outstanding)
    val count = jsCount(outstanding)
    val many = outstanding > 1
    return when {
        kind == "background_interrupted" ->
            if (many) trn(n, "A background task was interrupted by a restart and won’t report back ({n} task) — re-run it if you still need the result.", "A background task was interrupted by a restart and won’t report back ({n} tasks) — re-run it if you still need the result.", "n" to count)
            else tr("A background task was interrupted by a restart and won’t report back — re-run it if you still need the result.")
        reason == "engine_died" ->
            if (many) trn(n, "A background task was dropped because the agent process terminated unexpectedly and won’t report back ({n} task) — re-run it if you still need the result.", "A background task was dropped because the agent process terminated unexpectedly and won’t report back ({n} tasks) — re-run it if you still need the result.", "n" to count)
            else tr("A background task was dropped because the agent process terminated unexpectedly and won’t report back — re-run it if you still need the result.")
        else ->
            if (many) trn(n, "A background task was dropped when its idle session was recycled and won’t report back ({n} task) — re-run it if you still need the result.", "A background task was dropped when its idle session was recycled and won’t report back ({n} tasks) — re-run it if you still need the result.", "n" to count)
            else tr("A background task was dropped when its idle session was recycled and won’t report back — re-run it if you still need the result.")
    }
}

/**
 * chat-view.tsx:3555-3604: the session notices at the transcript foot, in their order. A
 * `turn_interrupted` notice is not here (it reads at its turn's outcome row).
 */
internal fun sessionNotices(tree: JsObj?): List<SessionNoticeView> =
    (tree?.get("notices") as? JsArr)?.mapNotNull { item ->
        val o = item as? JsObj ?: return@mapNotNull null
        when (val kind = o["kind"].str()) {
            "external_advancement" -> {
                val turns = o["count"].num() ?: 0.0
                SessionNoticeView(
                    kind,
                    externalAdvancementText(turns),
                    dismissKeyOf(o["dismissKey"]),
                    tr("Dismiss external-advancement notice"),
                )
            }
            "background_interrupted", "background_abandoned" -> {
                val outstanding = o["outstanding"].num() ?: 0.0
                SessionNoticeView(
                    kind,
                    backgroundLossText(kind, o["reason"].str(), outstanding),
                    dismissKeyOf(o["dismissKey"]),
                    tr("Dismiss background-loss notice"),
                )
            }
            else -> null
        }
    }?.take(LabelText.MAX_ITEMS).orEmpty()

/** A JS number as `${n}` prints it for the counts these notices carry (whole numbers, no ".0"). */
private fun jsCount(value: Double): String =
    if (value == Math.floor(value) && kotlin.math.abs(value) < 1e15) value.toLong().toString() else value.toString()

/** lib/interrupt-notice.mjs interruptNoticesByTurn: the latest `turn_interrupted` per turn. */
internal fun interruptNoticesByTurn(tree: JsObj?): Map<String, InterruptNoticeView> {
    val byTurn = HashMap<String, InterruptNoticeView>()
    (tree?.get("notices") as? JsArr)?.forEach { item ->
        val o = item as? JsObj ?: return@forEach
        if (o["kind"].str() != "turn_interrupted") return@forEach
        val turnId = o["interruptedTurnId"].str() ?: return@forEach
        byTurn[turnId] = InterruptNoticeView(
            by = o["by"].str(),
            at = o["at"].num(),
            stoppedTools = wholeCount(o["stoppedTools"]),
            stoppedBackground = wholeCount(o["stoppedBackground"]),
            // AW.3.6 (v156): absent = 0, so an old journal reads as before.
            unstoppedBackground = wholeCount(o["unstoppedBackground"]),
        )
    }
    return byTurn
}

/** `Number.isInteger(v) ? v : 0`, clamped to a displayable Int. */
private fun wholeCount(value: JsValue?): Int {
    val d = value.num() ?: return 0
    if (d != Math.floor(d)) return 0
    return d.coerceIn(Int.MIN_VALUE.toDouble(), Int.MAX_VALUE.toDouble()).toInt()
}

private val INTERRUPTED_BY_COPY by perLanguage {
    mapOf(
        "message-send" to tr("by your message"),
        "operator-stop" to tr("by Stop"),
        "control-api" to tr("by a Control API client"),
        "parent-cancel" to tr("by its parent session"),
        "watchdog" to tr("by the watchdog (no output for too long)"),
        "teardown" to tr("when the session was ended"),
    )
}

/**
 * lib/interrupt-notice.mjs interruptedNoticeCopy: "Interrupted at 09:58:53 by your message · 1 tool
 * stopped · 2 background tasks killed" (the time in the device's zone, like the browser's).
 */
internal fun interruptedNoticeCopy(notice: InterruptNoticeView?, zone: ZoneId = ZoneId.systemDefault(), restart: Boolean = false): String {
    notice ?: return ""
    val time = notice.at?.let { at ->
        val local = Instant.ofEpochMilli(at.toLong()).atZone(zone)
        "%02d:%02d:%02d".format(local.hour, local.minute, local.second)
    } ?: ""
    // tth-5i8m (D7 1, a2): a requested engine restart replaces only the "by ..." phrase ("by Stop" -> "by an engine restart").
    val by = if (restart) RESTART_TURN_BY else INTERRUPTED_BY_COPY[notice.by] ?: ""
    val head = when {
        time.isNotEmpty() && by.isNotEmpty() -> tr("Interrupted at {time} {by}", "time" to time, "by" to by)
        time.isNotEmpty() -> tr("Interrupted at {time}", "time" to time)
        by.isNotEmpty() -> tr("Interrupted {by}", "by" to by)
        else -> tr("Interrupted")
    }
    val parts = mutableListOf(head)
    if (notice.stoppedTools > 0) parts.add(toolsStoppedText(notice.stoppedTools))
    if (notice.stoppedBackground > 0) parts.add(backgroundKilledText(notice.stoppedBackground))
    if (notice.unstoppedBackground > 0) parts.add(backgroundUnstoppedText(notice.unstoppedBackground))
    return parts.joinToString(" · ")
}

internal fun toolsStoppedText(count: Int): String = trn(count, "{n} tool stopped", "{n} tools stopped")

internal fun backgroundKilledText(count: Int): String = trn(count, "{n} background task killed", "{n} background tasks killed")

internal fun backgroundUnstoppedText(count: Int): String =
    trn(count, "{n} background task could not be stopped", "{n} background tasks could not be stopped")

/** tth-5i8m (D7 1, lib/restart-engine-ui.ts): the requested-restart words; the cause is `turn.errorCause` / `turn_end.cause`. */
internal const val RESTART_TURN_CAUSE = "engine_restart"
internal val RESTART_TURN_BY: String get() = tr("by an engine restart")
internal val RESTART_TURN_STOPPED_COPY: String get() = tr("Interrupted by an engine restart")
internal val RESTART_TURN_UNKNOWN_COPY: String get() = tr("Outcome unknown — an engine restart ended the turn before it finished (it may have partially applied)")

/** v167 (lib/restart-resume.ts): a turn the boot reconcile ended as cut off by a Tether restart. */
internal const val TETHER_RESTART_TURN_CAUSE = "tether_restart"
internal const val RESTART_RESUME_NOTICE_ONLY = "notice"
internal const val RESTART_RESUME_KEY_PREFIX = "restart-resume:"
/** The outcome row when the one automated message follows. */
internal val RESTART_OUTCOME_MESSAGE_COPY: String get() = tr("Outcome unknown — a Tether restart ended the turn before it finished (it may have partially applied)")
/** The outcome row when nothing follows (the notice only). */
internal val RESTART_OUTCOME_NOTICE_COPY: String get() =
    tr("Outcome unknown — a Tether restart ended the turn before it finished (it may have partially applied). Send a message to continue.")

/** chat-view.tsx OUTCOME_COPY. */
internal val OUTCOME_COPY by perLanguage {
    mapOf(
        "cancelled" to tr("Turn interrupted"),
        "error" to tr("Turn ended with an error"),
        "outcome_unknown" to tr("Outcome unknown — the turn was interrupted before it finished (it may have partially applied)"),
    )
}

/**
 * v167 (lib/interrupt-notice.ts restartMessageFollows): whether the one automated message of a restart-cut turn went out, a waiting
 * row or a later turn carrying its key `restart-resume:<turnId>`.
 */
internal fun restartMessageFollows(projection: SessionProjection, turnId: String): Boolean {
    val key = "$RESTART_RESUME_KEY_PREFIX$turnId"
    return projection.queuedMessages.any { it.queueId == key } || projection.turnsById.values.any { it.idempotencyKey == key }
}

/**
 * chat-view.tsx:3468-3471: the outcome row's words — the interrupt notice's account (a cancelled
 * turn only), else the turn's error, else the outcome's copy, else the raw outcome.
 */
internal fun outcomeText(outcome: String, error: String?, interrupt: InterruptNoticeView?, zone: ZoneId = ZoneId.systemDefault(), cause: String? = null, restartResume: String? = null, restartMessageFollows: Boolean = false): String {
    val restart = cause == RESTART_TURN_CAUSE
    val interrupted = if (outcome == "cancelled") interruptedNoticeCopy(interrupt, zone, restart) else ""
    return interrupted.ifEmpty { null }
        ?: (if (restart && outcome == "cancelled") RESTART_TURN_STOPPED_COPY else null)
        ?: LabelText.clean(error, NOTICE_BODY_MAX).ifEmpty { null }
        ?: (if (restart && outcome == "outcome_unknown") RESTART_TURN_UNKNOWN_COPY else null)
        // v167 (lib/interrupt-notice.ts turnOutcomeCopy): a message follows -> R-ON; the notice mark or nothing followed -> N1.
        ?: (if (cause == TETHER_RESTART_TURN_CAUSE && outcome == "outcome_unknown") {
            if (restartResume != RESTART_RESUME_NOTICE_ONLY && restartMessageFollows) RESTART_OUTCOME_MESSAGE_COPY else RESTART_OUTCOME_NOTICE_COPY
        } else null)
        ?: OUTCOME_COPY[outcome]
        ?: LabelText.label(outcome)
}

/** chat-view.tsx API_RETRY_COPY: the SDK's coarse retry reason as a sentence fragment. */
private val API_RETRY_COPY by perLanguage {
    mapOf(
        "overloaded" to tr("the model is overloaded"),
        "rate_limit" to tr("rate limited"),
        "server_error" to tr("the provider had a server error"),
        "authentication_failed" to tr("authentication failed"),
        "oauth_org_not_allowed" to tr("this organisation is not allowed"),
        "billing_error" to tr("a billing problem was reported"),
        "invalid_request" to tr("the request was rejected as invalid"),
        "model_not_found" to tr("the model was not found"),
        "max_output_tokens" to tr("the response hit the output-token limit"),
        "unknown" to tr("the provider call failed"),
    )
}

/** chat-view.tsx:3459-3460: "<why> — retrying (attempt N[ of M])". */
internal fun apiRetryText(error: String?, attempt: Int, maxRetries: Int?): String {
    val why = API_RETRY_COPY[error ?: ""] ?: tr("the provider call failed")
    return if (maxRetries != null && maxRetries != 0) {
        tr("{why} — retrying (attempt {attempt} of {max})", "why" to why, "attempt" to attempt, "max" to maxRetries)
    } else {
        tr("{why} — retrying (attempt {attempt})", "why" to why, "attempt" to attempt)
    }
}

/**
 * The limit prompt (chat-view.tsx:3628-3652): the card while it awaits a choice, the scheduled
 * row while a resume is armed; nothing for fired / dismissed. The instants must be positive whole
 * numbers (what `rate-limit-resume.resetsAt` must echo).
 */
internal fun rateLimitPrompt(tree: JsObj?): RateLimitPromptView? {
    val o = tree?.get("rateLimitResume") as? JsObj ?: return null
    val status = o["status"].str()?.takeIf { it == "awaiting_choice" || it == "scheduled" } ?: return null
    val resetsAt = wholeInstant(o["resetsAt"]) ?: return null
    val resumeAt = wholeInstant(o["resumeAt"]) ?: return null
    return RateLimitPromptView(status, resetsAt, resumeAt)
}

private fun wholeInstant(value: JsValue?): Long? {
    val d = value.num() ?: return null
    if (d <= 0 || d != Math.floor(d) || d > 9.0e15) return null
    return d.toLong()
}

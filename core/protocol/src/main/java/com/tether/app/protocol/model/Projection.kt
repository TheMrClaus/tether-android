@file:OptIn(ExperimentalSerializationApi::class)

package com.tether.app.protocol.model

import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.nullable
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive

/**
 * Kotlin port of Tether's SessionProjection (see specs/reducer-spec.md and
 * aidash/lib/protocol.ts). These classes are BOTH the
 * wire shape of `snapshot.state` (deserialized with ignoreUnknownKeys=true,
 * explicitNulls=false) and the in-memory state folded by the reducer.
 *
 * Conventions:
 * - Vocabulary fields (status, outcome, reason, ...) are Strings, stored
 *   verbatim for forward-compat; constants live in [Vocab].
 * - "absent key" in JS maps to null here (elapsedSeconds, aborted, exit, ...).
 * - Timestamps are epoch milliseconds (Long); they come from journal `ts`,
 *   never from the device clock.
 */

object Vocab {
    const val OUTCOME_OK = "ok"
    const val OUTCOME_CANCELLED = "cancelled"
    const val OUTCOME_ERROR = "error"
    const val OUTCOME_UNKNOWN = "outcome_unknown"

    const val SESSION_READY = "ready"
    const val SESSION_ACTIVE = "active"
    const val SESSION_WAITING = "waiting"
    const val SESSION_EXITED = "exited"

    const val TURN_RUNNING = "running"
    const val TURN_CANCELLING = "cancelling"
    const val TURN_DONE = "done"

    const val BLOCK_USER_MESSAGE = "user_message"
    const val BLOCK_MESSAGE = "message"
    const val BLOCK_THINKING = "thinking"
    const val BLOCK_TOOL = "tool"

    const val RATE_LIMIT_RESUME_DELAY_MS = 120_000L
}

@Serializable
data class SessionProjection(
    val tetherSessionId: String,
    val provider: String,
    val cwd: String,
    val nativeSessionId: String? = null,
    val cliCapabilities: List<String> = emptyList(),
    val cliVersion: String? = null,
    val cliInventory: CliInventory? = null,
    val mcpHealth: Map<String, McpHealthProjection> = emptyMap(),
    val rateLimit: RateLimitState? = null,
    val rateLimitResume: RateLimitResumeState? = null,
    /** W149 (tth-ls5d): the account this session runs on is signed out; null = not. */
    @EncodeDefault(EncodeDefault.Mode.NEVER) val accountAuth: AccountAuthState? = null,
    val todo: TodoProjection? = null,
    val status: String = Vocab.SESSION_READY,
    val lastTurnOutcome: String? = null,
    val lastError: String? = null,
    /**
     * v145 (#256, protocol-schema-w4.ts sessionErrorProjectionSchema): every turn-less `error`, oldest first (the server keeps the
     * newest 20). A row that does not fit is dropped, never fatal to the snapshot ([SessionErrorListSerializer]); the FOLD is R1.
     */
    @Serializable(with = SessionErrorListSerializer::class)
    // (W48) The v145-v152 additions are @EncodeDefault NEVER: a consumer that encodes with encodeDefaults (the v40 parity rule, the
    // demo trees) keeps the exact bytes it had before the field existed. They still decode and encode when set.
    @EncodeDefault(EncodeDefault.Mode.NEVER) val sessionErrors: List<SessionErrorProjection> = emptyList(),
    val unattributedPermissionDenials: List<PermissionDenialProjection> = emptyList(),
    val providerNotices: List<ProviderNoticeProjection> = emptyList(),
    val notices: List<SessionNotice> = emptyList(),
    val turnOrder: List<String> = emptyList(),
    val turnsById: Map<String, TurnProjection> = emptyMap(),
    val activeTurnId: String? = null,
    val queuedMessages: List<QueuedMessage> = emptyList(),
    /**
     * v145 (#249, w4:857): the last 50 queueIds the operator WITHDREW, oldest first (settled, but not proof of delivery,
     * unlike removedQueueIds). Absent = empty. Non-string entries are dropped.
     */
    @Serializable(with = SkippingStringListSerializer::class)
    @EncodeDefault(EncodeDefault.Mode.NEVER) val withdrawnQueueIds: List<String> = emptyList(),
    /**
     * v192 (W122 OCB-C, protocol-schema-w4 pendingSteers): steers OpenCode accepted behind a parked approval or question and has not
     * run yet, oldest first (the server keeps the newest 50). Never a queue row; the transcript shows each as a waiting user bubble.
     * Absent = empty. A malformed entry is skipped ([PendingSteerListSerializer]).
     */
    @Serializable(with = PendingSteerListSerializer::class)
    @EncodeDefault(EncodeDefault.Mode.NEVER) val pendingSteers: List<PendingSteer> = emptyList(),
)

/** v192: one `SessionProjection.pendingSteers` entry, the display fields of the deferred steer (the sent `engineText` never lands here). */
@Serializable
data class PendingSteer(
    val queueId: String,
    val text: String,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val attachments: List<AttachmentMeta>? = null,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val context: MessageContextExcerpt? = null,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val from: MessageSource? = null,
    @Serializable(with = com.tether.app.protocol.NullOnBadNumberSerializer::class)
    @EncodeDefault(EncodeDefault.Mode.NEVER) val ts: Long? = null,
)

/**
 * v145 (#256): one turn-less `error` event. [seq] / [ts] are null only for a never-journaled event (the schema's own nullable).
 * [cause] stays RAW ("auth_expired" | "usage_limit" today): an unknown cause keeps the row.
 */
@Serializable
data class SessionErrorProjection(
    @Serializable(with = com.tether.app.protocol.NullOnBadNumberSerializer::class)
    val seq: Long? = null,
    @Serializable(with = com.tether.app.protocol.NullOnBadNumberSerializer::class)
    val ts: Long? = null,
    val message: String,
    val cause: String? = null,
)

@Serializable
data class TurnProjection(
    val turnId: String,
    val idempotencyKey: String? = null,
    val continuation: Boolean = false,
    val status: String = Vocab.TURN_RUNNING,
    val startedAt: Long? = null,
    val liveTokens: Long? = null,
    val run: TurnRun? = null,
    val runCount: Int = 0,
    val activeMs: Long = 0,
    val outcome: String? = null,
    val blocks: List<String> = emptyList(),
    val blocksById: Map<String, TurnBlock> = emptyMap(),
    val pendingApprovals: Map<String, PendingApproval> = emptyMap(),
    val pendingQuestions: Map<String, PendingQuestion> = emptyMap(),
    val permissionDenials: List<PermissionDenialProjection> = emptyList(),
    val usage: TurnUsage? = null,
    val apiRetry: ApiRetryState? = null,
    val plan: PlanProjection? = null,
    val diff: DiffProjection? = null,
    val modelReroutes: List<ModelRerouteProjection> = emptyList(),
    val reviews: List<ReviewProjection> = emptyList(),
    val compactions: List<CompactionProjection> = emptyList(),
    val providerNotices: List<ProviderNoticeProjection> = emptyList(),
    val error: String? = null,
    /** v159 (tth-5i8m): why the turn ended when the server says so: "auth_expired" | "usage_limit" | "interrupted" | "engine_restart". Raw; absent = none. */
    @EncodeDefault(EncodeDefault.Mode.NEVER) val errorCause: String? = null,
    /** W149 (tth-ls5d): where to sign in again for this turn's `auth_expired`; absent from an older server. */
    @EncodeDefault(EncodeDefault.Mode.NEVER) val errorSignIn: SignInTarget? = null,
    /** v167: "notice" on a turn the boot reconcile ended as cut off by a Tether restart when nothing starts on its own after it; absent otherwise. */
    @EncodeDefault(EncodeDefault.Mode.NEVER) val restartResume: String? = null,
    /** v183 (W110 Fork from here): the engine's fork point of this turn, from turn_end / cancelled `.forkAnchor`; absent = none recorded. */
    @EncodeDefault(EncodeDefault.Mode.NEVER) val forkAnchor: String? = null,
    /** v145 (#256): the first `error` event's journal ts; absent on a pre-#256 projection. */
    @EncodeDefault(EncodeDefault.Mode.NEVER) val errorAt: Long? = null,
    /** v145 (#256): the turn_end journal ts; absent until the turn ended (and on a pre-#256 projection). */
    @EncodeDefault(EncodeDefault.Mode.NEVER) val endedAt: Long? = null,
    /** Written by process_exit; undeclared in protocol.ts but present on the wire. */
    val exit: ProcessExit? = null,
    val warnings: List<TurnWarning> = emptyList(),
    /**
     * v184 (tth-7ekr.18): +1 for every change to the body of a turn already `done` (absent = 0). Read only by
     * [com.tether.app.protocol.tree.sameFinalTurn] on the tree, to drop a kept older body the server has since changed.
     */
    @EncodeDefault(EncodeDefault.Mode.NEVER) val contentVersion: Int? = null,
)

/**
 * W149 (protocol-schema-w4 signInTargetSchema): the account as the `/api/providers/:p/accounts` routes name it (incl.
 * "<provider>-host-default"). [method] is "sign_in" or "api_key" (the key has to be replaced, there is nothing to sign in).
 */
@Serializable
data class SignInTarget(val provider: String = "", val accountId: String = "", val method: String = "sign_in")

/** W149 (accountAuthStateSchema): [turnId] is null for a turn-less error. */
@Serializable
data class AccountAuthState(val status: String = "expired", val turnId: String? = null, val signIn: SignInTarget? = null)

@Serializable
data class TurnRun(val index: Int, val startedAt: Long, val tokensStart: Long)

@Serializable
data class ProcessExit(val code: Int? = null, val signal: String? = null)

@Serializable
data class TurnWarning(val type: String, val message: String? = null, val raw: JsonElement? = null)

@Serializable
data class TurnBlock(
    val blockId: String,
    val kind: String,
    val text: String? = null,
    val attachments: List<AttachmentMeta>? = null,
    val name: String? = null,
    val input: JsonElement? = null,
    val output: JsonElement? = null,
    val isError: Boolean? = null,
    val done: Boolean? = null,
    /** Present only while a tool is live; DELETED (null) on tool_end. */
    val elapsedSeconds: Double? = null,
    /** Only ever literal true; never false. */
    val aborted: Boolean? = null,
    val subagent: SubagentThread? = null,
    /**
     * v149 (GH #265, w4:464): present on a `user_message` block another Tether session sent (`message_session`), never the
     * operator's own words.
     */
    @EncodeDefault(EncodeDefault.Mode.NEVER) val from: MessageSource? = null,
    /** v155 (delivery L1, w4:464): literal true on a `user:<turnId>:<queueId>` block a queued message was STEERED in as. */
    @EncodeDefault(EncodeDefault.Mode.NEVER) val steered: Boolean? = null,
    /** v155: the id of the queue row a steered block came from. */
    @EncodeDefault(EncodeDefault.Mode.NEVER) val queueId: String? = null,
    /**
     * v162: a tool block's result instant (journal-stamped), kept through whole-turn compaction. The web reads it only in
     * lib/subagent-card.ts (a sub-agent card's run end), which this app has no counterpart of: its run rows time themselves from
     * `spawnedRuns`. Decoded so the field is not dropped from the typed projection.
     */
    @Serializable(with = com.tether.app.protocol.NullOnBadNumberSerializer::class)
    @EncodeDefault(EncodeDefault.Mode.NEVER) val endedAt: Long? = null,
    /** v183 (W110 Reply): the display form of what a `user_message` answers (the "Replying to" stub). */
    @EncodeDefault(EncodeDefault.Mode.NEVER) val context: MessageContextExcerpt? = null,
)

/** v183 `TurnBlock.context`: [kind] "reply" | "selection", [excerpt] at most 200 characters, the source ids when known. */
@Serializable
data class MessageContextExcerpt(
    val kind: String,
    val excerpt: String,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val sourceTurnId: String? = null,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val sourceBlockId: String? = null,
)

/** v149 `from`: the sending session of a peer message. */
@Serializable
data class MessageSource(val sessionId: String, val name: String)

/**
 * v15 / v112 (lib/protocol.ts AttachmentMeta): what the operator attached, as the journal keeps it.
 * [delivery] is "image" (sent to the model as a native image) or "path" (staged to disk and named
 * by path); absent for non-images and legacy entries. [mediaRef] is the server-materialized
 * `ToolMediaRef` of an image's own bytes (`/api/tool-media/…`), kept raw: the transcript validates
 * it through the same tool-media path as a tool result's pictures. The base64 bytes never reach the
 * journal.
 */
@Serializable
data class AttachmentMeta(
    val name: String,
    val mediaType: String,
    val delivery: String? = null,
    val mediaRef: JsonElement? = null,
)

@Serializable
data class SubagentThread(
    val order: List<String> = emptyList(),
    val entries: Map<String, SubagentEntry> = emptyMap(),
    val usage: SubagentUsage? = null,
)

@Serializable
data class SubagentEntry(
    val key: String,
    val kind: String,
    val text: String? = null,
    val name: String? = null,
    val input: JsonElement? = null,
    val output: JsonElement? = null,
    val isError: Boolean? = null,
    val done: Boolean? = null,
    val elapsedSeconds: Double? = null,
)

@Serializable
data class SubagentUsage(
    val model: String? = null,
    val inputTokens: Long? = null,
    val outputTokens: Long? = null,
    val cacheReadInputTokens: Long? = null,
    val cacheCreationInputTokens: Long? = null,
)

@Serializable
data class PendingApproval(
    val requestId: String,
    val toolId: String,
    val name: String,
    val input: JsonElement? = null,
    val choices: List<ApprovalChoice>? = null,
    val metadata: ApprovalRequestMetadata? = null,
)

@Serializable
data class ApprovalChoice(
    val choiceId: String,
    val label: String,
    val description: String? = null,
    /** "exact" | "subset" */
    val permissionGrant: String? = null,
    /** v172: "allow" | "deny" (the producer's polarity; absent when unknown). */
    @EncodeDefault(EncodeDefault.Mode.NEVER) val kind: String? = null,
)

@Serializable
data class ApprovalRequestMetadata(
    val provider: String,
    val kind: String,
    val reason: String? = null,
    val command: String? = null,
    val cwd: String? = null,
    val paths: List<String>? = null,
    val network: ApprovalNetwork? = null,
    val requestedPermissions: GrantedPermissions? = null,
)

@Serializable
data class ApprovalNetwork(val host: String, val protocol: String? = null, val port: Int? = null)

@Serializable
data class GrantedPermissions(
    val fileSystem: GrantedFileSystem? = null,
    val network: GrantedNetwork? = null,
)

@Serializable
data class GrantedFileSystem(val read: List<String>? = null, val write: List<String>? = null)

@Serializable
data class GrantedNetwork(val enabled: Boolean)

@Serializable
data class PendingQuestion(
    val requestId: String,
    val toolId: String,
    val questions: List<QuestionPrompt> = emptyList(),
)

@Serializable
data class QuestionPrompt(
    val question: String,
    val header: String,
    val multiSelect: Boolean = false,
    val options: List<QuestionOption> = emptyList(),
)

@Serializable
data class QuestionOption(
    val label: String,
    val description: String = "",
    val preview: String? = null,
)

@Serializable
data class PermissionDenialProjection(
    val toolId: String,
    val name: String,
    val reason: String = "unknown",
    val reasonCode: String? = null,
    val subagent: Boolean? = null,
)

@Serializable
data class ProviderNoticeProjection(
    val noticeId: String,
    val level: String = "warning",
    val code: String? = null,
    val message: String,
)

@Serializable
data class SessionNotice(
    val kind: String,
    val outstanding: Long? = null,
    val count: Long? = null,
    val reason: String? = null,
    val seq: Long? = null,
)

/**
 * lib/protocol.ts QueuedMessage. [flushMode] `"next-call"` (issue #47/#183): the message is
 * delivered at the agent's next safe tool boundary; absent for the default end-of-turn flush.
 */
@Serializable
data class QueuedMessage(
    val queueId: String,
    val text: String,
    val flushMode: String? = null,
    /**
     * v133 (issue #211): "user" (the operator's draft) | "system" (an automated Tether notice).
     * Absent on a pre-v133 journal entry, which replays as the operator's. Raw, like
     * [noticeKind], so a malformed value never drops the queue; read [originKind]. An explicit
     * JSON `null` is kept as [kotlinx.serialization.json.JsonNull] (T15.6): the web tells JS
     * `null` (not the operator's) from `undefined` (the operator's), and so must this.
     */
    @Serializable(with = KeepNullJsonElement::class)
    val origin: JsonElement? = null,
    /** v133: a system notice's kind — "spawn" | "command" | "continuation". Read [noticeKindValue]. */
    val noticeKind: JsonElement? = null,
    /**
     * v136 (issue #229): the journal-stamped time (epoch ms) a DEFERRED ([flushMode] "next-call")
     * message was queued, so it can say how long it has waited. Absent on every other row.
     */
    val queuedAt: Double? = null,
    /**
     * v147 (tth-6lw, w4:748): literal `true` on a row that must NOT be sent automatically (composed while the engine was still
     * opening and the open failed). Absent / false = a normal row.
     */
    @EncodeDefault(EncodeDefault.Mode.NEVER) val held: Boolean = false,
    /** v149 (GH #265): the sending session of a "peer" row; absent on every other row. */
    @EncodeDefault(EncodeDefault.Mode.NEVER) val fromSessionId: String? = null,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val fromSessionName: String? = null,
    /** v155 (delivery L1, D-L141-7 B2): why a held row is held, "open_failed" | "steer_uncertain"; absent = open_failed. Read [heldReasonValue]. */
    @EncodeDefault(EncodeDefault.Mode.NEVER) val heldReason: String? = null,
    /** v155 (delivery L1): descriptors of the files/photos queued with the row, and the ids of the server-staged attachments. */
    @EncodeDefault(EncodeDefault.Mode.NEVER) val attachments: List<AttachmentMeta>? = null,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val attachmentIds: List<String>? = null,
) {
    /** v155: a held row's reason; absent (every pre-155 row) reads "open_failed". Meaningful only when [held]. */
    val heldReasonValue: String get() = heldReason ?: "open_failed"

    /** v149 (queued-message.ts isPeerQueuedMessage): a row another session sent (origin "system", noticeKind "peer"). */
    val isPeer: Boolean get() = originKind == QueuedOrigin.SYSTEM && noticeKindValue == QueuedOrigin.PEER

    val atToolBoundary: Boolean get() = flushMode == "next-call"

    /** Port of lib/queued-message.mjs queuedMessageOrigin: absent = "user", unknown = null. */
    val originKind: String?
        get() = QueuedOrigin.of((origin as? JsonPrimitive)?.takeIf { it.isString }?.content, absent = origin == null)

    /** True for the operator's own queued message (what the web composer lists). */
    val isOperatorMessage: Boolean get() = originKind == QueuedOrigin.USER

    /** [noticeKind] when it is a JSON string (an unknown kind is kept as-is), else null. */
    val noticeKindValue: String? get() = (noticeKind as? JsonPrimitive)?.takeIf { it.isString }?.content

    /**
     * v150 (#273, lib/queued-message.ts isHandoverRequestQueuedMessage): the operator's handover instruction row
     * (origin "system", noticeKind "handover-request"). Listed in the composer queue but READ-ONLY: withdrawable
     * (queue-remove cancels the request), never editable or sendable now.
     */
    val isHandoverRequest: Boolean
        get() = originKind == QueuedOrigin.SYSTEM && noticeKindValue == QueuedOrigin.HANDOVER_REQUEST

    /**
     * The rows the composer queue lists (lib/queued-message.ts operatorQueuedMessages): the operator's drafts, the handover
     * instruction row and (tth-y1hv) a peer session's message, in order. A peer row is visible and withdrawable, never editable.
     */
    val isListedInComposer: Boolean get() = isOperatorMessage || isHandoverRequest || isPeer || isReopenHeld

    /** tth-w641 (queued-message.ts isReopenHeldQueuedMessage): queued before an archive, held by the reopen. Listed whatever its origin. */
    val isReopenHeld: Boolean get() = held && heldReason == "reopened"
}

/** v133 (issue #211): lib/queued-message.mjs, the queued-message provenance vocabulary. */
object QueuedOrigin {
    const val USER = "user"
    const val SYSTEM = "system"
    val ORIGINS: Set<String> = setOf(USER, SYSTEM)
    /** v150: the operator's handover instruction row on the source. */
    const val HANDOVER_REQUEST = "handover-request"
    /** v150: the successor's first prompt row; hidden from the composer queue, as the web. */
    const val HANDOVER = "handover"
    /** v149: a peer session's message (`message_session`). */
    const val PEER = "peer"
    val NOTICE_KINDS: Set<String> = setOf("spawn", "command", "continuation", HANDOVER, HANDOVER_REQUEST)

    /**
     * queuedMessageOrigin: [absent] (JS undefined) -> "user"; a known string -> itself; anything
     * else (an unknown string, [text] null for a non-string value) -> null.
     */
    internal fun of(text: String?, absent: Boolean): String? =
        if (absent) USER else text?.takeIf { it in ORIGINS }
}

/**
 * Port of lib/queued-message.ts operatorQueuedMessages: the operator's own queued drafts (origin
 * "user" or absent) plus (v150) the read-only handover instruction row, in ONE ordered list. What the web composer lists; a system notice and an unknown or
 * explicitly null origin are left out. Display only.
 */
fun operatorQueuedMessages(messages: List<QueuedMessage>): List<QueuedMessage> = messages.filter { it.isListedInComposer }

/**
 * A raw optional [JsonElement] field that keeps JS `null` apart from `undefined`: an explicit JSON
 * `null` decodes to [JsonNull] (the default nullable decoding would fold it into Kotlin null, i.e.
 * "absent"), an absent key stays Kotlin null. Encodes back the same way.
 */
internal object KeepNullJsonElement : KSerializer<JsonElement?> {
    override val descriptor: SerialDescriptor = JsonElement.serializer().nullable.descriptor

    override fun deserialize(decoder: Decoder): JsonElement? = (decoder as JsonDecoder).decodeJsonElement()

    override fun serialize(encoder: Encoder, value: JsonElement?) {
        if (value == null) encoder.encodeNull() else encoder.encodeSerializableValue(JsonElement.serializer(), value)
    }
}

@Serializable
data class TurnUsage(
    val model: String? = null,
    val rawModel: String? = null,
    val perTurnTokens: Long? = null,
    val cumulativeTokens: Long? = null,
    val contextWindow: Long? = null,
    val estimatedCostUSD: Double? = null,
    val modelUsages: List<ModelUsageEntry>? = null,
)

@Serializable
data class ModelUsageEntry(
    val model: String,
    val canonicalModel: String? = null,
    val provider: String? = null,
    val inputTokens: Long? = null,
    val outputTokens: Long? = null,
    val cacheReadInputTokens: Long? = null,
    val cacheCreationInputTokens: Long? = null,
    val webSearchRequests: Long? = null,
    val costUSD: Double? = null,
    val contextWindow: Long? = null,
    val maxOutputTokens: Long? = null,
)

@Serializable
data class ApiRetryState(
    val attempt: Int,
    val maxRetries: Int? = null,
    val delayMs: Long? = null,
    val errorStatus: Int? = null,
    val error: String? = null,
)

@Serializable
data class PlanProjection(
    val explanation: String? = null,
    val steps: List<PlanStepProjection> = emptyList(),
)

@Serializable
data class PlanStepProjection(val step: String, val status: String)

@Serializable
data class DiffProjection(val unifiedDiff: String)

@Serializable
data class ModelRerouteProjection(val fromModel: String, val toModel: String, val reason: String)

@Serializable
data class ReviewProjection(
    val reviewId: String,
    val status: String,
    val target: String? = null,
    val result: String? = null,
)

@Serializable
/** v179: [afterBlockId] = the turn block the compaction followed (null = none yet; absent on older rows). Decoded only: the fold port still re-derives rows from the v155 corpus. */
data class CompactionProjection(val itemId: String, val afterBlockId: String? = null)

@Serializable
data class McpHealthProjection(
    val name: String,
    val status: String = "unknown",
    val error: String? = null,
    val failureReason: String? = null,
)

@Serializable
data class RateLimitState(
    val status: String,
    val limitType: String? = null,
    val utilization: Double? = null,
    val resetsAt: Long? = null,
)

@Serializable
data class RateLimitResumeState(
    val status: String,
    val resetsAt: Long,
    val resumeAt: Long,
)

@Serializable
data class CliInventory(
    val commands: List<CliCommand> = emptyList(),
    val tools: List<String> = emptyList(),
    val mcpServers: List<CliMcpServer> = emptyList(),
)

@Serializable
data class CliCommand(
    val name: String,
    val description: String? = null,
    val argumentHint: String? = null,
    val aliases: List<String>? = null,
)

@Serializable
data class CliMcpServer(val name: String, val status: String = "unknown")

@Serializable
data class TodoProjection(
    val items: List<TodoItemProjection> = emptyList(),
    val activeForm: String? = null,
    val completed: Int = 0,
    val total: Int = 0,
)

@Serializable
data class TodoItemProjection(
    val content: String,
    val activeForm: String = "",
    val status: String,
)

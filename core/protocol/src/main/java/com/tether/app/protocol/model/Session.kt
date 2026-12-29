package com.tether.app.protocol.model

import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.descriptors.nullable
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.KSerializer
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** v197 [AgentSession.activity]. `since` is a journaled instant, `agents` counts running sub-agents, `until` ends a failed mark. */
data class SessionActivity(
    val state: String,
    val since: Long,
    val reason: String? = null,
    val agents: Int = 0,
    val until: Long? = null,
) {
    companion object {
        const val NEEDS_YOU = "needs_you"
        const val RUNNING = "running"
        const val FAILED = "failed"
        const val READY = "ready"
        private val STATES = setOf(NEEDS_YOU, RUNNING, FAILED, READY)

        fun of(raw: JsonElement?): SessionActivity? {
            val o = raw as? JsonObject ?: return null
            fun text(key: String) = (o[key] as? JsonPrimitive)?.takeIf { it.isString }?.content
            fun number(key: String) = (o[key] as? JsonPrimitive)?.takeIf { !it.isString }?.content?.toDoubleOrNull()?.takeIf { it.isFinite() }
            val state = text("state")?.takeIf { it in STATES } ?: return null
            val since = number("since") ?: return null
            return SessionActivity(state, since.toLong(), text("reason"), number("agents")?.toInt() ?: 0, number("until")?.toLong())
        }
    }
}

/** Wire shape of an AgentSession row (server publicSession()). */
@Serializable
data class AgentSession(
    val id: String,
    val provider: String,
    val engineGeneration: String? = null,
    val name: String,
    val cwd: String,
    val runtimeCwd: String? = null,
    val worktree: WorktreeInfo? = null,
    val status: String,
    /**
     * v197 (W126, lib/protocol-schema-w3.ts sessionActivitySchema): what the session is doing, `{ state, since, reason?, agents?, until? }`.
     * Absent (older server) = [status] alone decides. Raw so a malformed value never drops the session row; read it with [sessionActivity].
     * [status] keeps meaning "a turn is open".
     */
    val activity: JsonElement? = null,
    /** v197: the folder the session list files this session under when it is not [cwd]; absent = [cwd]. Carried only, not read yet. */
    val listCwd: String? = null,
    val startedAt: Long,
    val updatedAt: Long,
    val endedAt: Long? = null,
    val exitCode: Int? = null,
    val historyId: String? = null,
    val pinned: Boolean = false,
    val runtimeArchived: Boolean = false,
    val metrics: SessionMetrics? = null,
    val mode: String = "headless",
    val nativeSessionId: String? = null,
    val resumeTargetNativeId: String? = null,
    val permissionMode: String? = null,
    val model: String? = null,
    val sandboxPolicy: String? = null,
    val lastTurnOutcome: String? = null,
    /**
     * v52 (lib/protocol.ts:2135): the ready-to-paste shell command that continues this conversation in an
     * external terminal, server-built per provider. Absent when the session cannot be resumed from one (the
     * fake engine; a fresh chat with no native id yet): the header hides its copy control then.
     */
    val resumeCommand: String? = null,
    // T5.1: the sidebar fields (lib/protocol.ts AgentSession). v70 `lastMessageAt` keys the
    // "last-active" sort; `nameIsCustom` keeps an operator rename over the discovered title;
    // v101 `parentSessionId` groups delegate children, `handedOffTo` badges a handed-off source.
    val lastMessageAt: Long? = null,
    /** v199: the time of the last engine event of a running turn silent for 30 minutes or more; live only, else absent. */
    val silentSince: Long? = null,
    // v130 (S13.1, SYNC_DESIGN §6.1 A): the session's journal head seq as of serialization, on
    // every AgentSession the server emits. A HINT: the attach reply's `throughSeq` stays
    // authoritative. Absent when the server holds no journal for the session, or before v130.
    val lastSeq: Long? = null,
    val nameIsCustom: Boolean = false,
    /**
     * v152 (W28): true when Tether generated the name itself (nameSource default/derived/llm/agent); false for a typed name and
     * for no provenance. Absent (older server) = false. Only names the operator typed nest in the sidebar.
     */
    val nameGenerated: Boolean = false,
    val parentSessionId: String? = null,
    val handedOffTo: String? = null,
    // T6.3: lib/protocol.ts:1723 — an imported replay (or replay-only provider) Tether does not drive.
    val readOnly: Boolean = false,
    // T7.2 (lib/protocol.ts:1733-1768): the session settings the composer row reads.
    /** The operator-selected reasoning effort (opencode `--variant`, Claude SDK `effort`). */
    val reasoningEffort: String? = null,
    /** v95: Claude fast mode, the CLI's own report: "off" | "cooldown" | "on". */
    val fastModeState: String? = null,
    val fastModeDisabledReason: String? = null,
    /** Codex: the applied collaboration mode (matched against the catalog's items). */
    val collaborationMode: CollaborationMode? = null,
    /** Codex + OpenCode: "never" behind their Auto toggle; null keeps interactive prompts. */
    val approvalPolicy: String? = null,
    /** v101 (T6.6): Claude / Codex "auto-continue when the limit resets" (set-auto-continue-on-limit). */
    val autoContinueOnLimit: Boolean = false,
    /**
     * v188 (W118 SUGGEST-1, Claude): this session's own "suggested next message" choice; only `false` is sent (off for this session,
     * absent = follows the server setting). Raw so a hostile type never drops the row; read it with [promptSuggestionsOn].
     */
    val promptSuggestions: JsonElement? = null,
    /**
     * v188: the CLI's latest suggested next message (one line, at most 400 chars; ephemeral, never journaled). A row that arrives
     * without it means there is none now. Raw so a hostile type never drops the row; read it with [promptSuggestionText].
     */
    val promptSuggestion: JsonElement? = null,
    /**
     * v190 (tth-l9im): OpenCode serve-v2 rows only, the server's RESOLVED "native" | "ask" (absent on every other provider). Raw so a
     * hostile type never drops the row; read it with [approvalRulesValue].
     */
    val approvalRules: JsonElement? = null,
    /** v74 (T9.1, lib/protocol.ts AgentSession): the generic `acp` engine's agent id; absent for other providers. */
    val acpAgentId: String? = null,
    /**
     * v84: the custom-providers registry id this session runs on (absent / null = the implicit default profile; `provider`
     * stays the profile's `extends` value). The handover composer seeds its provider row from it (entryForSource).
     */
    val profileId: String? = null,
    /**
     * v135 (issue #227 part 2): how this session came to exist — "console" | "api-requested" |
     * "api-agent" | "delegate" | "handoff" | "adopted", null on a manifest predating the field.
     * DISPLAY METADATA ONLY: nothing may branch an approval, consent, scope or lease on it. Raw so
     * a malformed stamp never drops the session row; read it with [createdViaStamp].
     */
    val createdVia: JsonElement? = null,
    /** v150 (#273): the source session this one continues after a handover (the successor's back-link). */
    val handedOffFrom: String? = null,
    /** v150: an accepted handover (operator request or the agent's own tool call) until link or cancel. */
    val handoverPending: Boolean = false,
    /**
     * v150: a STABLE CODE (null = eligible, absent = not a live managed session). Raw so a malformed value never
     * drops the session row; read it with [handoverBlockedCode].
     */
    val handoverBlockedReason: JsonElement? = null,
    /**
     * v151 (tether #273 part 2): where an underway handover is: "requested" | "scheduled" | "waiting_background";
     * absent when nothing is underway. Raw so a malformed value never drops the session row; read it with
     * [handoverStageCode].
     */
    val handoverStage: JsonElement? = null,
    /**
     * v100: Codex's reviewer, `"auto_review"` or null/absent (the third key of its sandbox / approvals / reviewer triple;
     * the handover composer seeds from it). Raw so a malformed value never drops the session row; read it with
     * [approvalsReviewerCode].
     */
    val approvalsReviewer: JsonElement? = null,
    /** v151: the background tasks a "waiting_background" handover waits for (present only then). Read with [handoverBackgroundTaskCount]. */
    val handoverBackgroundTasks: JsonElement? = null,
    /** v151: the server's display hint for the successor's name (present only while eligible). Read with [handoverSuccessorHint]. */
    val handoverSuccessorName: JsonElement? = null,
    /**
     * v146 (w3:108 reasonixToolApprovalStateSchema): what an open Reasonix engine reports for tool_approval, `{ value, assumed,
     * options, requested }`. Raw so a malformed value never drops the session row; read it with [toolApprovalState]. Absent
     * (not Reasonix, a cold engine, or a legacy-shimmed client) is NOT "ask".
     */
    val toolApproval: JsonElement? = null,
    /**
     * v164 (#301): what a completed handover changed on the successor's model / effort, `{ model?: {from, to}, effort?: {from, to}, reason? }`,
     * set on BOTH the source and the successor, absent when nothing changed. Raw so a malformed value never drops the session row; read it
     * with the chat module's `HandoverChangeModel`.
     */
    val handoverChange: JsonElement? = null,
    /** v146 r4 (w3:112): Reasonix's live mode id (additive, reasonix only). Raw; read it with [agentModeId]. */
    val agentMode: JsonElement? = null,
    /**
     * v183 (W110 Fork from here): the session this one was forked from, `{ sessionId, name?, throughTurnId, at }`. Display metadata.
     * Raw so a malformed value never drops the session row; read it with [forkOrigin].
     */
    val forkedFrom: JsonElement? = null,
    /** v183: the native fork was refused, `{ reason }`; absent otherwise. Raw; read it with [forkFailedReason]. */
    val forkFailed: JsonElement? = null,
    /** v183: this session is the side chat of session `of`, `{ of, kept }`. Raw; read it with [sideChatKept]. */
    val sideChat: JsonElement? = null,
) {
    /** [forkedFrom] decoded tolerantly: null unless `sessionId` and `throughTurnId` are strings and `at` is a number. */
    val forkOrigin: ForkOrigin?
        get() = ForkOrigin.of(forkedFrom)

    /** [activity] decoded tolerantly: null when absent, when the state is not one this build knows, or without a numeric `since`. */
    val sessionActivity: SessionActivity?
        get() = SessionActivity.of(activity)

    /** [forkFailed] `.reason` when the row carries a failed fork ("" for a reasonless one), else null. */
    val forkFailedReason: String?
        get() {
            val o = forkFailed as? JsonObject ?: return null
            return (o["reason"] as? JsonPrimitive)?.takeIf { it.isString }?.content ?: ""
        }

    /** [sideChat] `.kept`: null when this is no side chat, else whether it was kept. */
    val sideChatKept: Boolean?
        get() {
            val o = sideChat as? JsonObject ?: return null
            return (o["kept"] as? JsonPrimitive)?.takeIf { !it.isString }?.content == "true"
        }

    /** [toolApproval] decoded tolerantly; null when absent or not an object. */
    val toolApprovalState: ToolApprovalState?
        get() = ToolApprovalState.of(toolApproval)

    /** [agentMode] when it is a JSON string, else null. */
    val agentModeId: String?
        get() = (agentMode as? JsonPrimitive)?.takeIf { it.isString }?.content

    /** [handoverStage] when it is a JSON string (the web's `typeof session.handoverStage === "string"`), else null. */
    val handoverStageCode: String?
        get() = (handoverStage as? JsonPrimitive)?.takeIf { it.isString }?.content

    /** [approvalsReviewer] when it is a JSON string, else null. */
    val approvalsReviewerCode: String?
        get() = (approvalsReviewer as? JsonPrimitive)?.takeIf { it.isString }?.content

    /** [handoverBackgroundTasks] when it is a finite JSON number (the web's Number.isFinite), truncated; else null. */
    val handoverBackgroundTaskCount: Int?
        get() = (handoverBackgroundTasks as? JsonPrimitive)?.takeIf { !it.isString }?.content?.toDoubleOrNull()
            ?.takeIf { it.isFinite() }?.toInt()

    /** [handoverSuccessorName] when it is a JSON string (trim is the caller's), else null. */
    val handoverSuccessorHint: String?
        get() = (handoverSuccessorName as? JsonPrimitive)?.takeIf { it.isString }?.content

    /** [handoverBlockedReason] when it is a non-empty JSON string (an unknown future code is kept), else null. */
    val handoverBlockedCode: String?
        get() = (handoverBlockedReason as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf { it.isNotEmpty() }

    /** v188: false only when the row carries `promptSuggestions: false` (the session switch is off); anything else follows the setting. */
    val promptSuggestionsOn: Boolean
        get() = !((promptSuggestions as? JsonPrimitive)?.let { !it.isString && it.content == "false" } ?: false)

    /** v190: [approvalRules] when it is exactly "native" or "ask" (the web's `session.approvalRules === "native" || === "ask"`), else null. */
    val approvalRulesValue: String?
        get() = (approvalRules as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf { it == "native" || it == "ask" }

    /** v188: the row's suggested next message, or null when absent, not a string, or blank (the web's `typeof === "string" && !== ""`). */
    val promptSuggestionText: String?
        get() = (promptSuggestion as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf { it.isNotBlank() }

    /** [createdVia] when it is a JSON string (an unknown future stamp is kept as-is), else null. */
    val createdViaStamp: String?
        get() = (createdVia as? JsonPrimitive)?.takeIf { it.isString }?.content
}

/** v183 `AgentSession.forkedFrom`: the source session, its [name] at the fork, the last kept turn and the fork instant (ms epoch). */
data class ForkOrigin(val sessionId: String, val name: String?, val throughTurnId: String, val at: Long) {
    companion object {
        fun of(element: JsonElement?): ForkOrigin? {
            val o = element as? JsonObject ?: return null
            fun str(key: String) = (o[key] as? JsonPrimitive)?.takeIf { it.isString }?.content
            val at = (o["at"] as? JsonPrimitive)?.takeIf { !it.isString }?.content?.toDoubleOrNull()?.takeIf { it.isFinite() } ?: return null
            return ForkOrigin(str("sessionId") ?: return null, str("name"), str("throughTurnId") ?: return null, at.toLong())
        }
    }
}

/**
 * v146 `AgentSession.toolApproval`. [value] stays RAW ("ask" | "auto" | "yolo" today): an unknown string is kept and a null / absent /
 * non-string value is null, NEVER defaulted to "ask" (the legacy shim exists because "Ask" reads safer than what runs).
 */
data class ToolApprovalState(
    val value: String?,
    val assumed: Boolean,
    val options: List<String>,
    val requested: String?,
) {
    companion object {
        fun of(element: JsonElement?): ToolApprovalState? {
            val o = element as? JsonObject ?: return null
            fun str(key: String) = (o[key] as? JsonPrimitive)?.takeIf { it.isString }?.content
            return ToolApprovalState(
                value = str("value"),
                assumed = (o["assumed"] as? JsonPrimitive)?.takeIf { !it.isString }?.content == "true",
                options = (o["options"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content },
                requested = str("requested"),
            )
        }
    }
}

/** TS `AgentSession.collaborationMode`: `{ mode, settings: { model, reasoning_effort } }`. */
@Serializable
data class CollaborationMode(
    val mode: String? = null,
    val settings: CollaborationSettings? = null,
)

@Serializable
data class CollaborationSettings(
    val model: String? = null,
    @kotlinx.serialization.SerialName("reasoning_effort") val reasoningEffort: String? = null,
)

@Serializable
data class WorktreeInfo(
    val path: String,
    val branch: String,
    val status: String,
    val notice: String? = null,
    // T9.1: the v98 fields the inspector's Runtime details read (lib/protocol.ts SessionWorktree).
    // All absent on a pre-v98 manifest (the legacy `tether/<id>` layout).
    val slug: String? = null,
    /** "branch-off" | "checkout-branch" | "checkout-pr" (open: an unknown mode reads as branch-off). */
    val mode: String? = null,
    val baseRef: String? = null,
    val baseCommit: String? = null,
    val prNumber: Long? = null,
    /** "none" | "pending" | "running" | "ok" | "failed". */
    val setupStatus: String? = null,
    /**
     * v143 (ta-6t1): present only when this checkout's hooks were not run: "consent-missing" |
     * "consent-mismatch" | "consent-not-owner" (open: an unknown value reads as skipped).
     */
    val setupSkipped: String? = null,
    /**
     * v143 r3: present only when a declared teardown did not run at archive: "consent-missing" | "declined" |
     * "consent-mismatch" | "consent-not-owner" | "checkout-tampered" | "checkout-changed" | "processes-alive" |
     * "sessions-changed" (open: an unknown value reads as skipped).
     */
    val teardownSkipped: String? = null,
    /**
     * Bounded prose from the project-config parser, raw: a `string[]` on the wire, kept as the
     * element so a malformed list never drops the session row (read it with [configWarningList]).
     */
    val configWarnings: JsonElement? = null,
) {
    /** [configWarnings]' string elements, in order (anything else is skipped). */
    val configWarningList: List<String>
        get() = (configWarnings as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content }.orEmpty()
}

/** A whole number, else null: a fraction, a string or an object never drops the row it sits in. */
internal object TolerantLongSerializer : KSerializer<Long?> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("TolerantLong", PrimitiveKind.LONG).nullable

    override fun deserialize(decoder: Decoder): Long? =
        ((decoder as JsonDecoder).decodeJsonElement() as? JsonPrimitive)?.takeIf { !it.isString }?.content?.toLongOrNull()

    @OptIn(ExperimentalSerializationApi::class)
    override fun serialize(encoder: Encoder, value: Long?) {
        if (value == null) encoder.encodeNull() else encoder.encodeLong(value)
    }
}

/** v191 `SessionMetrics.limitsReading` (lib/protocol-schema-w1.ts:290): [id] = the Accounts page's reading id, [at] ms, [source] session | http | probe | transcript. */
data class LimitsReading(val id: String, val at: Long, val source: String, val rateLimited: Boolean)

@Serializable
data class SessionMetrics(
    val model: String? = null,
    val effort: String? = null,
    val totalTokens: Long? = null,
    val contextWindow: Long? = null,
    val subagents: Int? = null,
    val fiveHour: UsageWindow? = null,
    val weekly: UsageWindow? = null,
    val fable: UsageWindow? = null,
    val contextPercent: Double? = null,
    val contextTokens: Long? = null,
    /** tth-9dct (v195): Claude's auto-compact window, sent only while auto-compact is on and it is smaller than [contextWindow]. */
    @Serializable(with = TolerantLongSerializer::class) val autoCompactWindow: Long? = null,
    val sessionCostUSD: Double? = null,
    val gitBranch: String? = null,
    val gitAhead: Int? = null,
    val gitBehind: Int? = null,
    // T9.1: the SessionMetrics fields the inspector reads (lib/protocol.ts SessionMetrics, all <= v126).
    /** Cache read / miss partition the provider-cumulative input tokens (not additive to [totalTokens]). */
    val cacheReadInputTokens: Long? = null,
    val cacheMissInputTokens: Long? = null,
    /** Issue #164: set when the context reading came from the transcript tail (its wall-clock ms), never live. */
    val contextSnapshotAt: Long? = null,
    /** v92: the Claude identity this session talks to (Claude only; absent until resolved). */
    val accountEmail: String? = null,
    val accountOrganization: String? = null,
    /**
     * v90: `CodexResetCreditsSummary` (Codex only), raw so a malformed summary never drops the row.
     * Present-but-empty (`availableCount: 0`) differs from absent (never checked).
     */
    val codexResetCredits: JsonElement? = null,
    /** v126: `ClaudeResetGrantsSummary` (Claude only; a cache the Usage page fills), raw like [codexResetCredits]. */
    val claudeResetGrants: JsonElement? = null,
    /**
     * v138 (ta-coik.10): `Record<agentType, SubagentDefault>`, the model and/or effort each Claude
     * subagent TYPE declares (a declaration, never a reading; at most 64 entries server-side). Raw so
     * a malformed map never drops the row; read it with [subagentDefaultMap]. Absent from older
     * servers and from sessions where no type declares either.
     */
    val subagentDefaults: JsonElement? = null,
    /** v173: the Antigravity plan tier (`_meta.antigravity.tier.name` on session open); the Inspector's "Plan" row (web inspector.tsx:661, :725). */
    val planName: String? = null,
    /**
     * v191 (GH #346): the stored account reading [fiveHour] / [weekly] / [fable] were taken from. Raw so a hostile type never drops the row;
     * read it with [limitsReadingValue]. The web has no component that reads it (lib/protocol.ts:1280 only); it is carried so the row round-trips.
     */
    val limitsReading: JsonElement? = null,
) {
    /** v191: [limitsReading] decoded tolerantly; null when absent or not the `{ id, at, source, rateLimited }` shape. */
    val limitsReadingValue: LimitsReading?
        get() {
            val o = limitsReading as? JsonObject ?: return null
            fun prim(k: String) = o[k] as? JsonPrimitive
            val id = prim("id")?.takeIf { it.isString }?.content ?: return null
            val at = prim("at")?.takeIf { !it.isString }?.content?.toDoubleOrNull()?.toLong() ?: return null
            val source = prim("source")?.takeIf { it.isString }?.content ?: return null
            val limited = prim("rateLimited")?.takeIf { !it.isString }?.content?.let { if (it == "true") true else if (it == "false") false else null } ?: return null
            return LimitsReading(id, at, source, limited)
        }

    /**
     * [subagentDefaults] decoded tolerantly: entries that are not objects, and fields that are not
     * non-blank strings, are skipped; an entry left with neither field is dropped. Capped at
     * [MAX_SUBAGENT_DEFAULTS] (the server's own cap), in the server's order.
     */
    val subagentDefaultMap: Map<String, SubagentDefault>
        get() {
            val obj = subagentDefaults as? JsonObject ?: return emptyMap()
            val out = LinkedHashMap<String, SubagentDefault>()
            for ((name, value) in obj) {
                if (out.size >= MAX_SUBAGENT_DEFAULTS) break
                val entry = value as? JsonObject ?: continue
                fun field(key: String): String? =
                    (entry[key] as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim()?.takeIf { it.isNotEmpty() }
                val model = field("model")
                val effort = field("effort")
                if (model == null && effort == null) continue
                out[name] = SubagentDefault(model, effort)
            }
            return out
        }

    companion object {
        /** lib/subagent-defaults.mjs MAX_SUBAGENT_DEFAULTS. */
        const val MAX_SUBAGENT_DEFAULTS: Int = 64
    }
}

/** v138: one entry of [SessionMetrics.subagentDefaults] (lib/protocol.ts `SubagentDefault`). */
@Serializable
data class SubagentDefault(val model: String? = null, val effort: String? = null)

@Serializable
data class UsageWindow(
    val usedPercent: Double,
    val windowMinutes: Long,
    val resetsAt: Long? = null,
)

@Serializable
data class ProviderInfo(
    val id: String,
    val label: String,
    val glyph: String,
    val available: Boolean,
    val capabilities: ProviderCapabilities? = null,
)

@Serializable
data class ProviderCapabilities(
    val persistentSessions: Boolean = false,
    val interactiveApprovals: Boolean = false,
    val interactiveQuestions: Boolean = false,
    val sandboxChoices: Boolean = false,
    val streamingText: Boolean = false,
    val streamingToolOutput: Boolean = false,
    val tokenDeltas: Boolean = false,
    val reasoningVisibility: Boolean = false,
    val reasoningSummaries: Boolean = false,
    val plans: Boolean = false,
    val diffs: Boolean = false,
    val modelSelection: Boolean = false,
    val collaborationModes: Boolean = false,
    val providerControls: Boolean = false,
    val providerCatalogs: Boolean = false,
    /**
     * T7.3 (v53, lib/protocol.ts:974): the composer's `!` command mode is offered for this
     * provider (a server-side Tether feature, not an engine one). False when absent: the app never
     * offers command mode unless the server says so.
     */
    val commandRunner: Boolean = false,
    /** v155 (delivery L1, w1:104): the engine can take a message into the RUNNING turn (steer). Absent = false. */
    val steer: Boolean = false,
    /** v183 (W110 Fork from here): the engine can fork a conversation (`session-fork`). Absent = false. */
    val fork: Boolean = false,
)

@Serializable
data class HistorySession(
    val historyId: String,
    val provider: String,
    val name: String,
    val cwd: String,
    @Serializable(with = com.tether.app.protocol.LenientEpochMsSerializer::class)
    val updatedAt: Long,
    val digest: HistoryDigest? = null,
    // T5.1: the sidebar fields (lib/protocol.ts HistorySession). v68 `lastSeenAt` is the
    // server's authoritative seen stamp; v122 `origin` / `spawnedBy` drive the agent-CLI lens.
    @Serializable(with = com.tether.app.protocol.LenientEpochMsOrNullSerializer::class)
    val createdAt: Long? = null,
    @Serializable(with = com.tether.app.protocol.LenientEpochMsOrNullSerializer::class)
    val lastSeenAt: Long? = null,
    val origin: String? = null,
    val spawnedBy: HistorySpawnLink? = null,
    // T5.2: v89 (issue #105) the profile the transcript was written under; absent for the
    // implicit default profile. Sent back on `resume` (use-tether.ts resumeHistory).
    val profileId: String? = null,
    /** v146 (w3:252): the saved Approvals ("ask" | "auto" | "yolo"). Raw so a malformed value never drops the row; read [toolApprovalValue]. */
    val toolApproval: JsonElement? = null,
    /** v194 (tth-xl8): the server's count of turns ended since [lastSeenAt], every engine; absent from an older server or when 0. */
    @Serializable(with = com.tether.app.protocol.LenientCountSerializer::class)
    @EncodeDefault(EncodeDefault.Mode.NEVER) val unseenTurns: Int? = null,
) {
    /** [toolApproval] when it is a JSON string (an unknown value is kept as-is, never defaulted), else null. */
    val toolApprovalValue: String?
        get() = (toolApproval as? JsonPrimitive)?.takeIf { it.isString }?.content
}

/** v122 HistorySession.spawnedBy (lib/protocol.ts HistorySpawnLink). */
@Serializable
data class HistorySpawnLink(
    val tetherSessionId: String,
    val spawnKey: String? = null,
    val completion: String? = null,
)

@Serializable
data class HistoryDigest(val newTurns: Int, val snippet: String)

@Serializable
data class DirectoryListing(
    val current: String,
    val parent: String? = null,
    val entries: List<DirectoryEntry> = emptyList(),
)

@Serializable
data class DirectoryEntry(val name: String, val path: String)

package com.tether.app.client

import com.tether.app.protocol.ClientMessage
import com.tether.app.protocol.ServerMessage
import com.tether.app.protocol.SessionModelOption
import com.tether.app.protocol.model.AgentSession
import com.tether.app.protocol.tree.JsNum
import com.tether.app.protocol.tree.JsObj
import com.tether.app.protocol.tree.JsStr
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * T7.2: what became of one operator session-control tap. Only [Sent] means a frame went on the wire;
 * every other value means nothing was transmitted and nothing is held for later.
 */
enum class ControlResult {
    Sent,

    /** No live, handshaken socket (or the frame could not be handed to it). */
    NotConnected,

    /** Connected, but the row was drawn for another server. */
    NotLive,

    /** The session is read-only or handed off, or not listed at all (fail closed). */
    Locked,

    /** The value is not one the server (or, for the static vocabularies, the web) offers this session now. */
    NotOffered,
}

/** One operator choice on the composer row, the session sheet or a provider-controls panel. */
sealed interface SessionControl {
    /**
     * `set-mode`: a permission / agent mode from the provider's vocabulary. Auto and a danger agent
     * are sent on the pick, as the web's chooseMode (chat-view.tsx:2500-2510) sends them.
     */
    data class Mode(val value: String) : SessionControl

    /** `set-model`: a listed row, or ([typed]) a `/model <id>` argument that passes [looksLikeModelId]. */
    data class Model(val value: String, val typed: Boolean = false) : SessionControl

    /** `set-reasoning-effort`: one of the active model's variants, or "" (the model's default). */
    data class Effort(val value: String) : SessionControl

    /** `set-fast-mode` (v95, Claude, a model that reports supportsFastMode). */
    data class FastMode(val enabled: Boolean) : SessionControl

    /**
     * T6.6 `set-auto-continue-on-limit` (v101, Claude / Codex): [enabled] is the flip of the value the
     * toggle was drawn with, and is refused once the session already holds it (another device moved it).
     * Either way it is sent on the tap, as the web's toggle (chat-view.tsx:2546-2548).
     */
    data class AutoContinueOnLimit(val enabled: Boolean) : SessionControl

    /**
     * v188 `set-prompt-suggestions` (Claude): [enabled] is the flip of the value the switch was drawn with. Never sent to a server
     * below 188 ([promptSuggestionsSupported]); refused once the session already holds the value.
     */
    data class PromptSuggestions(val enabled: Boolean) : SessionControl

    /**
     * v190 `set-approval-rules` (OpenCode serve-v2, "Ask first"): [enabled] true = "ask", false = "native". Refused once the row already holds
     * the value (another device moved it); never offered when the row carries no resolved value (an older server).
     */
    data class AskFirst(val enabled: Boolean) : SessionControl

    /**
     * T6.6 `rate-limit-resume` (v88): one of the limit card's three choices, bound to the [resetsAt] of
     * the prompt it was drawn for. `schedule` / `resume-now` only while that prompt awaits a choice;
     * `dismiss` also cancels a scheduled resume (chat-view.tsx:3638-3652).
     */
    data class RateLimitResume(val resetsAt: Long, val action: String) : SessionControl

    /**
     * A provider action (Codex / opencode-serve): bound to the [revision] of the catalog snapshot the
     * row or panel was drawn from. The client refuses it when the snapshot has moved on (round 2, L1)
     * and sends exactly this revision.
     */
    sealed interface ProviderAction : SessionControl {
        val revision: String
    }

    /** Codex `set-model-selection`: a catalog model and one of ITS efforts. */
    data class CodexModelSelection(val modelId: String?, val effortId: String, override val revision: String) : ProviderAction

    /**
     * v179 (lib/model-picker.ts `codexEffortAction`): an Effort pick on a Codex session with NO pinned model changes only the effort (`set-reasoning-effort`),
     * so the thread keeps the model Codex resolves from its own config. [effortId] must be one of the effort source's levels.
     */
    data class CodexEffortOnly(val effortId: String) : SessionControl

    /** Codex `set-collaboration-mode`: a catalog item id. */
    data class CodexCollaboration(val collaborationId: String, override val revision: String) : ProviderAction

    /** Codex `set-approval-policy`: Auto approve on ("never") or off (null), as chat-view.tsx:2488-2497. */
    data class CodexAutoApprove(val enabled: Boolean, override val revision: String) : ProviderAction

    /** Codex `set-skill-enabled`: a catalog skill. */
    data class CodexSkill(val skillId: String, val enabled: Boolean, override val revision: String) : ProviderAction

    /** Codex `start-review`. */
    data class CodexReview(val target: ReviewTarget, val delivery: String, override val revision: String) : ProviderAction

    /** Codex `start-compaction`. */
    data class CodexCompaction(override val revision: String) : ProviderAction

    /** opencode-serve `set-model-selection`: a catalog model and null or one of ITS variants. */
    data class OpencodeModelSelection(val modelId: String, val variantId: String?, override val revision: String) : ProviderAction

    /** opencode-serve `set-mode`: a catalog agent (a danger one too, as on the web). */
    data class OpencodeMode(val mode: String, override val revision: String) : ProviderAction
}

/** codex-control-action `start-review` targets (validateCodexReviewTarget). */
sealed interface ReviewTarget {
    data object UncommittedChanges : ReviewTarget
    data class BaseBranch(val branch: String) : ReviewTarget
    data class Commit(val sha: String) : ReviewTarget
    data class Custom(val instructions: String) : ReviewTarget
}

/**
 * T7.2 security semantics for the session controls, as pure checks. Run by RealTetherClient under its
 * lock, after the link / liveness / lock checks, against the session's CURRENT state: the session row,
 * the last `session-controls` reply, and the provider-control snapshot received on this socket. A
 * value is sent only when it is exactly one the state offers (the web's static vocabularies for
 * Claude / reasonix / pi modes), a typed `/model` id only when it passes [looksLikeModelId], a review
 * target only in the shape the server validates. A change to the most permissive posture (Auto,
 * Codex Auto approve, a danger agent, auto-continue on) is sent like any other offered value, with no
 * confirmation: the web switches on the pick.
 */
object SessionControlsGuard {

    /** Null when [control] may be sent for [session]; otherwise why not. */
    fun check(
        session: AgentSession,
        controls: ServerMessage.SessionControls?,
        codex: CodexSnapshot?,
        opencode: OpencodeSnapshot?,
        control: SessionControl,
        /** T6.6: the session's current projection tree (the rate-limit prompt lives only there). */
        tree: JsObj? = null,
        /** v188: the connected server's protocol; null (unknown) is below every floor. */
        serverProtocol: Int? = null,
    ): ControlResult? {
        val offered = ComposerControlsModel.derive(session, controls, codex?.let { ProviderControlsState(it, false, null) }, emptyList(), serverProtocol = serverProtocol)
        val provider = session.provider
        if (control is SessionControl.ProviderAction) {
            val current = when (control) {
                is SessionControl.OpencodeModelSelection, is SessionControl.OpencodeMode -> opencode?.revision
                else -> codex?.revision
            }
            // Drawn from a catalog that has since been replaced (or from none on this socket).
            if (current == null || current != control.revision) return ControlResult.NotOffered
        }
        return when (control) {
            is SessionControl.Mode -> {
                if (provider !in MODE_PROVIDERS) return ControlResult.NotOffered
                val options = ComposerControlsModel.modeOptions(session, controls, opencode)
                val option = options.firstOrNull { it.value == control.value }
                val auto = control.value == ModeVocabulary.AUTO && offered.auto != null
                if (option == null && !auto) ControlResult.NotOffered else null
            }
            is SessionControl.Model -> {
                if (provider !in MODEL_PROVIDERS) return ControlResult.NotOffered
                if (control.value == LEGACY_GROUP_VALUE) return ControlResult.NotOffered
                if (control.typed) {
                    // chat-view.tsx:3015-3024: every engine with a model select but Codex pins a
                    // plausible typed id (Codex's model is one paired catalog selection).
                    if (typedModelAllowed(provider) && looksLikeModelId(control.value)) null else ControlResult.NotOffered
                } else {
                    if (controls?.models.orEmpty().any { it.value == control.value }) null else ControlResult.NotOffered
                }
            }
            is SessionControl.Effort -> {
                if (provider !in EFFORT_PROVIDERS) return ControlResult.NotOffered
                if (control.value.isEmpty()) return null
                val variants = ComposerControlsModel.activeModel(session, controls)?.variants.orEmpty()
                // tth-r5zv: a row without levels still offers the level in force (chat-view.tsx effortOptions).
                if (variants.any { it.value == control.value } || offered.effort?.options.orEmpty().any { it.value == control.value }) null else ControlResult.NotOffered
            }
            is SessionControl.FastMode ->
                if (provider == "claude" && ComposerControlsModel.activeModel(session, controls)?.supportsFastMode == true) null else ControlResult.NotOffered
            is SessionControl.AutoContinueOnLimit ->
                when {
                    offered.autoContinue == null || control.enabled == session.autoContinueOnLimit -> ControlResult.NotOffered
                    else -> null
                }
            is SessionControl.PromptSuggestions ->
                when {
                    !promptSuggestionsSupported(serverProtocol) || offered.promptSuggestions == null || control.enabled == session.promptSuggestionsOn -> ControlResult.NotOffered
                    else -> null
                }
            is SessionControl.AskFirst ->
                when {
                    offered.askFirst == null || control.enabled == (session.approvalRulesValue == "ask") -> ControlResult.NotOffered
                    else -> null
                }
            is SessionControl.RateLimitResume -> rateLimitResumeOffered(tree, control)
            is SessionControl.CodexEffortOnly -> {
                val snap = codexV2(session, codex) ?: return ControlResult.NotOffered
                val source = snap.models.takeIf { it.ready }?.let { ComposerControlsModel.codexEffortModel(it.items, ComposerControlsModel.codexPickerModel(it.items, session.model, session.metrics?.model)) }
                if (source != null && source.reasoningEfforts.any { it.id == control.effortId } && bounded(control.effortId, 200)) null else ControlResult.NotOffered
            }
            is SessionControl.CodexModelSelection -> {
                val snap = codexV2(session, codex) ?: return ControlResult.NotOffered
                if (!snap.models.ready) return ControlResult.NotOffered
                // v179: a null model is the unpin (chat-view.tsx:3032-3044): only on a pinned session, and only keeping an effort.
                if (control.modelId == null) {
                    return if (!session.model.isNullOrEmpty() && control.effortId.isNotEmpty() && bounded(control.effortId, 200)) null else ControlResult.NotOffered
                }
                val model = snap.models.items.firstOrNull { it.id == control.modelId } ?: return ControlResult.NotOffered
                if (model.reasoningEfforts.none { it.id == control.effortId }) return ControlResult.NotOffered
                if (!bounded(control.modelId, 200) || !bounded(control.effortId, 200)) ControlResult.NotOffered else null
            }
            is SessionControl.CodexCollaboration -> {
                val snap = codexV2(session, codex) ?: return ControlResult.NotOffered
                if (!snap.collaborationModes.ready) return ControlResult.NotOffered
                if (snap.collaborationModes.items.any { it.id == control.collaborationId } && bounded(control.collaborationId, 200)) null else ControlResult.NotOffered
            }
            is SessionControl.CodexAutoApprove -> if (codexV2(session, codex) == null) ControlResult.NotOffered else null
            is SessionControl.CodexSkill -> {
                val snap = codexV2(session, codex) ?: return ControlResult.NotOffered
                if (!snap.skills.ready) return ControlResult.NotOffered
                if (snap.skills.items.any { it.id == control.skillId } && bounded(control.skillId, 200)) null else ControlResult.NotOffered
            }
            is SessionControl.CodexReview -> {
                val snap = codexV2(session, codex) ?: return ControlResult.NotOffered
                if (snap.reviewStatus != "ready") return ControlResult.NotOffered
                if (control.delivery != "inline" && control.delivery != "detached") return ControlResult.NotOffered
                if (validReviewTarget(control.target)) null else ControlResult.NotOffered
            }
            is SessionControl.CodexCompaction -> {
                val snap = codexV2(session, codex) ?: return ControlResult.NotOffered
                if (snap.compactionStatus == "ready") null else ControlResult.NotOffered
            }
            is SessionControl.OpencodeModelSelection -> {
                val snap = opencodeV2(session, opencode) ?: return ControlResult.NotOffered
                if (!snap.models.ready) return ControlResult.NotOffered
                val model = snap.models.items.firstOrNull { it.value == control.modelId } ?: return ControlResult.NotOffered
                if (!bounded(control.modelId, 200)) return ControlResult.NotOffered
                val variant = control.variantId ?: return null
                if (model.variants.orEmpty().any { it.value == variant } && bounded(variant, 200)) null else ControlResult.NotOffered
            }
            is SessionControl.OpencodeMode -> {
                val snap = opencodeV2(session, opencode) ?: return ControlResult.NotOffered
                if (!snap.modes.ready) return ControlResult.NotOffered
                snap.modes.items.firstOrNull { it.value == control.mode } ?: return ControlResult.NotOffered
                if (!bounded(control.mode, 200)) ControlResult.NotOffered else null
            }
        }
    }

    /**
     * The frame for a [check]ed control. Provider actions carry the explicit operator envelope
     * (protocol-validate.mjs validateCodexControlAction): the revision of the snapshot the value was
     * checked against, `operatorAction: true`, and a fresh [operatorActionId].
     */
    fun frame(sessionId: String, control: SessionControl, operatorActionId: String): ClientMessage = when (control) {
        is SessionControl.Mode -> ClientMessage.SetMode(sessionId, control.value)
        is SessionControl.Model -> ClientMessage.SetModel(sessionId, control.value)
        is SessionControl.Effort -> ClientMessage.SetReasoningEffort(sessionId, control.value)
        is SessionControl.FastMode -> ClientMessage.SetFastMode(sessionId, control.enabled)
        is SessionControl.AutoContinueOnLimit -> ClientMessage.SetAutoContinueOnLimit(sessionId, control.enabled)
        is SessionControl.PromptSuggestions -> ClientMessage.SetPromptSuggestions(sessionId, control.enabled)
        is SessionControl.CodexEffortOnly -> ClientMessage.SetReasoningEffort(sessionId, control.effortId)
        is SessionControl.AskFirst -> ClientMessage.SetApprovalRules(sessionId, if (control.enabled) "ask" else "native")
        is SessionControl.RateLimitResume -> ClientMessage.RateLimitResume(sessionId, control.resetsAt, control.action)
        is SessionControl.CodexModelSelection -> codexAction(sessionId, control.revision, operatorActionId, "set-model-selection") {
            // v179: null = unpin (lib/model-picker.ts:475-478), keeping the effort.
            if (control.modelId == null) put("modelId", JsonNull) else put("modelId", control.modelId)
            put("reasoningEffortId", control.effortId)
        }
        is SessionControl.CodexCollaboration -> codexAction(sessionId, control.revision, operatorActionId, "set-collaboration-mode") {
            put("collaborationId", control.collaborationId)
        }
        is SessionControl.CodexAutoApprove -> codexAction(sessionId, control.revision, operatorActionId, "set-approval-policy") {
            if (control.enabled) put("approvalPolicy", "never") else put("approvalPolicy", JsonNull)
        }
        is SessionControl.CodexSkill -> codexAction(sessionId, control.revision, operatorActionId, "set-skill-enabled") {
            put("skillId", control.skillId)
            put("enabled", control.enabled)
        }
        is SessionControl.CodexReview -> codexAction(sessionId, control.revision, operatorActionId, "start-review") {
            put("target", reviewTargetJson(control.target))
            put("delivery", control.delivery)
        }
        is SessionControl.CodexCompaction -> codexAction(sessionId, control.revision, operatorActionId, "start-compaction") {}
        is SessionControl.OpencodeModelSelection -> ClientMessage.OpencodeControlAction(
            sessionId,
            envelope(control.revision, operatorActionId, "set-model-selection") {
                put("modelId", control.modelId)
                if (control.variantId != null) put("variantId", control.variantId) else put("variantId", JsonNull)
            },
        )
        is SessionControl.OpencodeMode -> ClientMessage.OpencodeControlAction(
            sessionId,
            envelope(control.revision, operatorActionId, "set-mode") { put("mode", control.mode) },
        )
    }

    /** True for controls that travel as `codex-control-action` (their state shows busy until the result). */
    fun isCodexAction(control: SessionControl): Boolean = control is SessionControl.ProviderAction && !isOpencodeAction(control)

    fun isOpencodeAction(control: SessionControl): Boolean =
        control is SessionControl.OpencodeModelSelection || control is SessionControl.OpencodeMode

    /** validateCodexReviewTarget: branch 1-200 units, a 7-64 hex sha (title null), instructions 1-4096. */
    fun validReviewTarget(target: ReviewTarget): Boolean = when (target) {
        ReviewTarget.UncommittedChanges -> true
        is ReviewTarget.BaseBranch -> bounded(target.branch, 200) && validBranchName(target.branch)
        is ReviewTarget.Commit -> SHA.matches(target.sha)
        is ReviewTarget.Custom -> bounded(target.instructions, 4096)
    }

    /**
     * I3: a base branch the way `git check-ref-format --branch` accepts one: no leading "-" (never
     * read as an option), no whitespace, control or `~^:?*[\\` characters, no "..", "@{" or "//", not
     * "@", no leading/trailing "/" or ".", no component starting with "." or ending in ".lock".
     */
    fun validBranchName(name: String): Boolean {
        if (name.isEmpty() || name.startsWith("-") || name == "@") return false
        if (name.any { it.isWhitespace() || it.isISOControl() || it == '\u007f' || it in "~^:?*[\\" }) return false
        if (name.contains("..") || name.contains("@{") || name.contains("//")) return false
        if (name.startsWith("/") || name.endsWith("/") || name.endsWith(".")) return false
        return name.split('/').none { it.startsWith(".") || it.endsWith(".lock") }
    }

    private fun reviewTargetJson(target: ReviewTarget): JsonObject = buildJsonObject {
        when (target) {
            ReviewTarget.UncommittedChanges -> put("type", "uncommittedChanges")
            is ReviewTarget.BaseBranch -> { put("type", "baseBranch"); put("branch", target.branch) }
            is ReviewTarget.Commit -> { put("type", "commit"); put("sha", target.sha); put("title", JsonNull) }
            is ReviewTarget.Custom -> { put("type", "custom"); put("instructions", target.instructions) }
        }
    }

    private fun codexAction(
        sessionId: String,
        revision: String,
        operatorActionId: String,
        type: String,
        fields: kotlinx.serialization.json.JsonObjectBuilder.() -> Unit,
    ): ClientMessage = ClientMessage.CodexControlAction(sessionId, envelope(revision, operatorActionId, type, fields))

    private fun envelope(revision: String, operatorActionId: String, type: String, fields: kotlinx.serialization.json.JsonObjectBuilder.() -> Unit): JsonObject = buildJsonObject {
        put("type", type)
        fields()
        put("revision", revision)
        put("operatorAction", true)
        put("operatorActionId", operatorActionId)
    }

    /**
     * The prompt [control] was drawn for is still the one in [tree]: the same `resetsAt` (a positive
     * whole number, exactly what goes on the wire), `awaiting_choice` for every action, `scheduled`
     * for `dismiss` alone (the row's cancel). Anything else (fired, dismissed, replaced) sends nothing.
     */
    private fun rateLimitResumeOffered(tree: JsObj?, control: SessionControl.RateLimitResume): ControlResult? {
        if (control.action !in RATE_LIMIT_ACTIONS || control.resetsAt <= 0) return ControlResult.NotOffered
        val prompt = tree?.get("rateLimitResume") as? JsObj ?: return ControlResult.NotOffered
        val resetsAt = (prompt["resetsAt"] as? JsNum)?.value ?: return ControlResult.NotOffered
        if (resetsAt != control.resetsAt.toDouble()) return ControlResult.NotOffered
        return when ((prompt["status"] as? JsStr)?.value) {
            "awaiting_choice" -> null
            "scheduled" -> if (control.action == "dismiss") null else ControlResult.NotOffered
            else -> ControlResult.NotOffered
        }
    }

    /**
     * T6.6 r2 / ta-coik.23 r2: the controls a handed-off session still sends — every
     * `rate-limit-resume` action (dismiss, schedule, resume-now), as on the web: chat-view.tsx 90fbb9f
     * :3693-3700 draws the card whatever the handoff, its keys wait only on a sent choice (:1386-1394),
     * and neither server.mjs (:708-713) nor session-manager.mjs decideRateLimitResume (:2279-2285)
     * checks the handoff. Every other control stays locked.
     */
    fun allowedWhileHandedOff(control: SessionControl): Boolean = control is SessionControl.RateLimitResume

    /**
     * ta-coik.23 r2: the controls a read-only session still sends — `rate-limit-resume`, whose keys
     * the web draws live there too; server.mjs READ_ONLY_MUTATIONS (:708-713, :9604) refuses it with
     * an `error`, which the client shows. Every other control stays locked.
     */
    fun allowedWhileReadOnly(control: SessionControl): Boolean = control is SessionControl.RateLimitResume

    /** protocol-validate.mjs "rate-limit-resume": the three actions it accepts. */
    val RATE_LIMIT_ACTIONS = setOf("dismiss", "schedule", "resume-now")

    private fun codexV2(session: AgentSession, codex: CodexSnapshot?): CodexSnapshot? =
        if (session.provider == "codex" && session.engineGeneration == CODEX_V2) codex else null

    private fun opencodeV2(session: AgentSession, opencode: OpencodeSnapshot?): OpencodeSnapshot? =
        if (session.provider == "opencode" && session.engineGeneration == OPENCODE_V2) opencode else null

    private fun bounded(value: String, max: Int): Boolean = value.isNotEmpty() && value.length <= max

    private val SHA = Regex("^[0-9a-f]{7,64}$", RegexOption.IGNORE_CASE)

    private val MODE_PROVIDERS = setOf("claude", "opencode", "reasonix", "pi", "antigravity")
    private val MODEL_PROVIDERS = setOf("claude", "opencode", "reasonix", "pi", "dsh", "antigravity")
    private val EFFORT_PROVIDERS = setOf("claude", "opencode", "reasonix", "pi", "antigravity")
}

/**
 * chat-view.tsx:2976 looksLikeModelId: text that could be a model id or alias (the CLI is the real
 * validator). Screens out spaces and prose punctuation so a typo'd command is never pinned.
 */
fun looksLikeModelId(arg: String): Boolean = MODEL_ID.matches(arg)

private val MODEL_ID = Regex("^[A-Za-z0-9][A-Za-z0-9._:-]{1,63}$")

/** Round 3 (F2): the providers whose composer pins a typed `/model <id>` — the same set as the UI. */
fun typedModelAllowed(provider: String): Boolean = provider != "codex" && provider in setOf("claude", "opencode", "reasonix", "pi", "dsh", "antigravity")

/** lib/model-picker.mjs LEGACY_GROUP_VALUE: the group row's sentinel, never a model id. */
const val LEGACY_GROUP_VALUE = "__legacy_models__"

const val CODEX_V2 = "codex-app-server-v2"
const val OPENCODE_V2 = "opencode-serve-v2"

internal fun List<SessionModelOption>?.orEmpty(): List<SessionModelOption> = this ?: emptyList()

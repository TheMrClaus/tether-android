package com.tether.app.client

import com.tether.app.protocol.fold.jsTrim
import com.tether.app.protocol.helpers.CodexModePresets
import com.tether.app.protocol.helpers.DraftForm
import com.tether.app.protocol.i18n.perLanguage
import com.tether.app.protocol.i18n.tr
import com.tether.app.protocol.model.AgentSession
import com.tether.app.protocol.tree.JsArr
import com.tether.app.protocol.tree.JsObj
import com.tether.app.protocol.tree.JsStr
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * ta-74gu (tether v151, tth-wtl.3): the pure form rules of the handover composer, ported key for key from the web's
 * lib/draft-form.ts at 62ceca46 (seedFromSource :822, codexCurrentModeOption :886, buildHandoverSuccessor :903, and
 * createPermissionModeFor :45). No I/O, no Compose.
 *
 * The server resolves the `successor` with `own(frame, key)` (lib/fresh-create.mjs:145-182): an ABSENT key inherits
 * the source's value, an explicit `null` is a choice. [buildSuccessor] therefore keeps absent and null distinct.
 * `toolApproval` is seeded from the source's reported Approvals (Ask when it reports none, df:910-916) and sent for a
 * Reasonix successor only, the explicit choice even untouched (df:977-978 createToolApprovalFor); never for another harness.
 */
object HandoverDraftForm {
    /** The Codex Mode value that means "keep the source's raw sandbox / approvals / reviewer" (df:870). */
    const val CODEX_CURRENT_MODE = "current"

    /**
     * df:174 DraftCodexCurrent: the source's RAW triple, sent unchanged while Mode is [CODEX_CURRENT_MODE] and the
     * provider is unchanged. [approvalPolicy] is "never" or null; [approvalsReviewer] "auto_review" | "guardian_subagent"
     * | "user" | null.
     */
    data class CodexCurrent(
        val sandboxPolicy: String?,
        val approvalPolicy: String?,
        val approvalsReviewer: String?,
        val sourceName: String,
    )

    /** df:793 DraftSeed. [extraModel] is a source model the live catalog does not list (kept as-is, never a pin). */
    data class Seed(
        val key: String,
        val model: String,
        val reasoningEffort: String,
        val mode: String,
        val cwd: String,
        val codexCurrent: CodexCurrent?,
        val extraModel: String?,
        val toolApproval: String = DraftApprovals.DEFAULT,
    )

    private fun normalizeId(value: String?): String = if (value == null) "" else jsTrim(value)

    /**
     * df:822 seedFromSource: every field of the new lead's form, from the source. The model is the source's own id: one
     * the catalog does not list is kept as-is (and reported in [Seed.extraModel]), never replaced by a fallback; the
     * Mode follows each provider's own mapping; the cwd is the source's own folder.
     */
    fun seedFromSource(entry: ProviderCatalogEntry, source: AgentSession): Seed {
        val models: JsArr = entry.toDraftEntry()["models"] as JsArr
        val sourceModel = normalizeId(source.model)
        val canonical = if (sourceModel.isNotEmpty()) DraftForm.resolveCanonicalModelId(models, JsStr(sourceModel)) else ""
        val model = if (sourceModel.isNotEmpty()) canonical.ifEmpty { sourceModel } else ""
        val extraModel = if (sourceModel.isNotEmpty() && canonical.isEmpty()) sourceModel else null
        val known: JsArr = if (canonical.isNotEmpty()) models else JsArr.of(listOf(JsObj.of("value" to JsStr(model), "displayName" to JsStr(model))) + models.toList())
        val effort = DraftForm.resolveReasoningEffortForModel(known, JsStr(model), JsStr(normalizeId(source.reasoningEffort)), JsStr(entry.provider))
        var mode = ""
        var current: CodexCurrent? = null
        when (entry.provider) {
            "claude" -> mode = normalizeId(source.permissionMode).ifEmpty { DraftForm.defaultModeFor(JsStr("claude")) }
            "codex" -> {
                val sandbox = source.sandboxPolicy
                val policy = if (source.approvalPolicy == "never") "never" else null
                val reviewer = if (source.approvalsReviewerCode == "auto_review") "auto_review" else null
                val preset = CodexModePresets.codexModeForSession(
                    JsObj.of(
                        "sandboxPolicy" to (sandbox?.let { JsStr(it) } ?: com.tether.app.protocol.tree.JsNull),
                        "approvalPolicy" to (policy?.let { JsStr(it) } ?: com.tether.app.protocol.tree.JsNull),
                        "approvalsReviewer" to (reviewer?.let { JsStr(it) } ?: com.tether.app.protocol.tree.JsNull),
                    ),
                )
                val triple = CodexModePresets.codexModePreset(JsStr(preset))
                val exact = (triple["sandboxPolicy"] as? JsStr)?.value == sandbox &&
                    (triple["approvalPolicy"] as? JsStr)?.value == policy &&
                    (triple["approvalsReviewer"] as? JsStr)?.value == (reviewer ?: "user")
                if (exact) {
                    mode = preset
                } else {
                    mode = CODEX_CURRENT_MODE
                    current = CodexCurrent(sandbox, policy, reviewer, source.name)
                }
            }
            "opencode" -> mode = if (source.approvalPolicy == "never") "bypassPermissions" else normalizeId(source.permissionMode)
            "reasonix" -> mode = normalizeId(source.permissionMode)
            // W131: the source's Auto is its approval policy, never its stored mode; a source of another harness gives Manual.
            AcpModes.PROVIDER -> if (entry.acpModes) mode = if (source.provider == AcpModes.PROVIDER) AcpModes.value(source) else AcpModes.MANUAL
            // W131: the source chat's own Mode; none stored is Manual, never the new-chat default.
            "antigravity" -> mode = normalizeId(source.permissionMode).ifEmpty { "default" }
        }
        // df:910-916: Reasonix Approvals = the source's reported value, Ask when it reports none (or a value the draft does not know).
        val reported = source.toolApprovalState?.value
        val approvals = if (entry.provider == "reasonix" && DraftApprovals.isChoice(reported)) reported!! else DraftApprovals.DEFAULT
        return Seed(entry.key, model, effort, mode, source.cwd, current, extraModel, approvals)
    }

    private val SANDBOX_WORDS by perLanguage { mapOf("workspace-write" to tr("workspace-write sandbox"), "off" to tr("no sandbox")) }
    private val APPROVAL_WORDS by perLanguage { mapOf(
        "never" to tr("never asks"),
        "on-request" to tr("asks on request"),
        "on-failure" to tr("asks on failure"),
        "untrusted" to tr("asks for untrusted commands"),
    ) }
    private val REVIEWER_WORDS by perLanguage { mapOf(
        "user" to tr("you review"),
        "auto_review" to tr("the auto-reviewer reviews"),
        "guardian_subagent" to tr("the guardian subagent reviews"),
    ) }

    /** df:886 codexCurrentModeOption: the "Current (custom)" Mode row, first in the list; danger only when unsandboxed. */
    data class CodexCurrentOption(val value: String, val label: String, val hint: String, val danger: Boolean)

    fun codexCurrentOption(current: CodexCurrent): CodexCurrentOption {
        val sandbox = SANDBOX_WORDS[current.sandboxPolicy.orEmpty()]
            ?: current.sandboxPolicy?.takeIf { it.isNotEmpty() }?.let { tr("{policy} sandbox", "policy" to it) }
            ?: tr("its sandbox")
        val approvals = APPROVAL_WORDS[current.approvalPolicy.orEmpty()] ?: tr("Codex's default approvals")
        val reviewer = REVIEWER_WORDS[current.approvalsReviewer ?: "user"] ?: REVIEWER_WORDS.getValue("user")
        return CodexCurrentOption(
            value = CODEX_CURRENT_MODE,
            label = tr("Current (custom)"),
            hint = tr("Kept from {sourceName}: {sandbox}, {approvals}, {reviewer}. Pick a mode to replace it.", "sourceName" to current.sourceName, "sandbox" to sandbox, "approvals" to approvals, "reviewer" to reviewer),
            danger = current.sandboxPolicy == "off",
        )
    }

    /** df:45 createPermissionModeFor (the successor builder's rule; the ordinary Create's is [CreateFrame]). */
    fun permissionModeFor(provider: String, formMode: String, acpModes: Boolean = false): String = when (provider) {
        // W131: a custom ACP agent's Mode row; a server without it keeps the wire shape it always got (else).
        AcpModes.PROVIDER -> if (acpModes && formMode != AcpModes.AUTO) AcpModes.MANUAL else AcpModes.AUTO
        "claude", "opencode" -> formMode.ifEmpty { "bypassPermissions" }
        "reasonix" -> "default"
        // df:49 (W1-UI): agy's three modes; anything else is Manual; Auto (bypassPermissions) is Tether-side approve-all, kept as chosen.
        "antigravity" -> if (formMode == "acceptEdits" || formMode == "plan" || formMode == "bypassPermissions") formMode else "default"
        else -> "bypassPermissions"
    }

    /**
     * df:903 buildHandoverSuccessor. Every field the form shows is sent EXPLICITLY except where it still equals the seed
     * AND is empty (then the server inherits the source's value, "as it is"). The name rides only when the operator
     * edited it to something non-empty. Never a worktree, an attachment or text. [form] is the draft form tree.
     */
    fun buildSuccessor(
        form: JsObj,
        entry: ProviderCatalogEntry,
        seedModel: String,
        seedEffort: String,
        codexCurrent: CodexCurrent?,
        name: String,
        nameEdited: Boolean,
    ): JsonObject {
        fun f(key: String) = (form[key] as? JsStr)?.value ?: ""
        val provider = entry.provider
        val out = linkedMapOf<String, kotlinx.serialization.json.JsonElement>()
        out["provider"] = JsonPrimitive(provider)
        out["cwd"] = JsonPrimitive(f("cwd"))
        entry.profileId?.takeIf { it.isNotEmpty() }?.let { out["profileId"] = JsonPrimitive(it) }
        val model = f("model")
        if (model != seedModel) out["model"] = JsonPrimitive(model.ifEmpty { "default" })
        else if (model.isNotEmpty()) out["model"] = JsonPrimitive(model)
        // lib/draft-form.ts:952 effortToSend: nothing for a known-none Claude model (the remembered value stays in the form, unsent).
        val effort = DraftForm.effortToSend(provider, entry.toDraftEntry()["models"], f("model"), f("reasoningEffort"))
        if (effort != seedEffort) out["reasoningEffort"] = JsonPrimitive(effort.ifEmpty { "default" })
        else if (effort.isNotEmpty()) out["reasoningEffort"] = JsonPrimitive(effort)
        val mode = f("mode")
        out["permissionMode"] = JsonPrimitive(permissionModeFor(provider, mode, entry.acpModes))
        if (provider == "codex") {
            if (mode == CODEX_CURRENT_MODE && codexCurrent != null) {
                codexCurrent.sandboxPolicy?.takeIf { it.isNotEmpty() }?.let { out["sandboxPolicy"] = JsonPrimitive(it) }
                out["approvalPolicy"] = codexCurrent.approvalPolicy?.let { JsonPrimitive(it) } ?: JsonNull
                // The wire carries only "auto_review" | null; a guardian reviewer is left to inherit (the server keeps it).
                if (codexCurrent.approvalsReviewer == "auto_review") out["approvalsReviewer"] = JsonPrimitive("auto_review")
                else if (codexCurrent.approvalsReviewer != "guardian_subagent") out["approvalsReviewer"] = JsonNull
            } else {
                val preset = CodexModePresets.codexModePreset(JsStr(mode))
                out["sandboxPolicy"] = JsonPrimitive((preset["sandboxPolicy"] as JsStr).value)
                out["approvalPolicy"] = (preset["approvalPolicy"] as? JsStr)?.value?.let { JsonPrimitive(it) } ?: JsonNull
                out["approvalsReviewer"] = if ((preset["approvalsReviewer"] as? JsStr)?.value == "auto_review") JsonPrimitive("auto_review") else JsonNull
            }
        } else if (provider == "opencode") {
            out["approvalPolicy"] = if (mode == "bypassPermissions") JsonPrimitive("never") else JsonNull
        } else if (entry.acpModes) {
            out["approvalPolicy"] = if (mode == AcpModes.AUTO) JsonPrimitive("never") else JsonNull
        }
        // df:977-978: Reasonix always carries the explicit choice (Ask unless picked otherwise); no other harness a field.
        DraftApprovals.createValueFor(provider, f("toolApproval"))?.let { out["toolApproval"] = JsonPrimitive(it) }
        val trimmed = jsTrim(name)
        if (nameEdited && trimmed.isNotEmpty()) out["name"] = JsonPrimitive(trimmed)
        return JsonObject(out)
    }
}

package com.tether.app.client

import com.tether.app.protocol.ClientMessage
import com.tether.app.protocol.OrNull
import com.tether.app.protocol.SessionModelOption
import com.tether.app.protocol.WorktreeCreateRequest
import com.tether.app.protocol.helpers.CodexModePresets
import com.tether.app.protocol.helpers.DraftForm
import com.tether.app.protocol.tree.JsArr
import com.tether.app.protocol.tree.JsBool
import com.tether.app.protocol.tree.JsNum
import com.tether.app.protocol.tree.JsObj
import com.tether.app.protocol.tree.JsStr

/**
 * ta-8cv (T8.1 slice 1): the new-session `create` frame, built exactly as the web's draft composer
 * builds it (hooks/use-draft-composer.ts submit, 887c222 ~313-347), from the draft form and its
 * `userModified` guard (both the lib/draft-form.ts shapes, [DraftForm]) and the catalog row the
 * session starts on.
 *
 * Every key the web sends, with the web's rule:
 * - `provider` = the row's engine; `cwd` = the form's folder; `requestId` = the submit's token (v76).
 * - `permissionMode`: Claude and opencode send the form's mode (empty: `bypassPermissions`, the web's
 *   cold-start default); Reasonix sends `default` (lib/draft-form.ts createPermissionModeFor); every
 *   other engine sends `bypassPermissions` (no engine meaning there; the web keeps it for wire-shape
 *   symmetry). One rule: [HandoverDraftForm.permissionModeFor].
 * - `sandboxPolicy`: Codex sends its Mode preset's tier ([CodexModePresets]); every other engine,
 *   Claude included, sends none (ta-93qs: tether 6e38663's composer names no tier for Claude, so the
 *   server's one rule decides, as it does for the web).
 * - `approvalPolicy`: Codex sends `"never"` when its preset says so (Full access); opencode sends
 *   `"never"` when its mode is `bypassPermissions` (Build + Auto, issue #44), and so does a custom ACP
 *   agent's Auto on a server that takes it ([AcpModes]); otherwise absent.
 * - `approvalsReviewer`: `"auto_review"` for Codex's Auto-review preset only.
 * - `useWorktree` always; `worktree` only when [DraftForm.buildWorktreeCreateRequest] makes one
 *   ([WorktreeDraft.request]: the web's builder as it is; [NewSessionGuard.resolve] then refuses an
 *   isolated create with no block at all, which the server would take for a default new branch).
 * - `profileId` only for a profile row.
 * - `name` (v151) only when non-empty after trim.
 * - `model` / `reasoningEffort` only when the operator picked them in THIS draft (userModified) and
 *   they are non-empty: a display pre-selection is never pinned.
 *
 * ta-coik.4 (owner rule: the app is as capable as the web): the form's mode, model and effort ride
 * as they are, exactly as use-draft-composer.ts:311-353 sends them. A mode the provider does not
 * offer (a retired `dontAsk`, an older build's value) and an effort the model does not list go out
 * unchanged; the server validates.
 *
 * Pure: no I/O, no clock, no randomness (the caller mints [requestId]).
 */
object CreateFrame {

    /** use-draft-composer.ts: the cold-start / non-mode providers' permissionMode. */
    const val DEFAULT_PERMISSION_MODE = DraftForm.CLAUDE_DEFAULT_PERMISSION_MODE

    fun build(form: JsObj, entry: ProviderCatalogEntry, modified: JsObj, requestId: String, name: String? = null): ClientMessage.Create {
        val provider = entry.provider
        val isCodex = provider == "codex"
        val isOpencode = provider == "opencode"
        // use-draft-composer.ts:305-311: the form's mode as it is.
        val mode = form.s("mode")
        // codexModePreset degrades any non-codex mode value to its "default" preset, harmlessly.
        val codexPreset = CodexModePresets.codexModePreset(JsStr(mode))
        val autoMode = !isCodex && mode == DEFAULT_PERMISSION_MODE
        // use-draft-composer.ts:312 buildWorktreeCreateRequest.
        val worktree = WorktreeDraft.request(form)?.let(::worktreeRequest)
        val approvalPolicy: String? = when {
            isCodex -> (codexPreset["approvalPolicy"] as? JsStr)?.value
            autoMode && (isOpencode || entry.acpModes) -> "never"
            else -> null
        }
        val approvalsReviewer = if (isCodex && (codexPreset["approvalsReviewer"] as? JsStr)?.value == "auto_review") "auto_review" else null
        val model = form.s("model")
        // use-draft-composer.ts:575 effortToSend: nothing for a known-none Claude model (the remembered value stays in the form, unsent).
        val effort = DraftForm.effortToSend(provider, entry.toDraftEntry()["models"], model, form.s("reasoningEffort"))
        return ClientMessage.Create(
            provider = provider,
            cwd = form.s("cwd"),
            requestId = requestId,
            permissionMode = HandoverDraftForm.permissionModeFor(provider, mode, entry.acpModes),
            sandboxPolicy = if (isCodex) (codexPreset["sandboxPolicy"] as JsStr).value else null,
            approvalPolicy = approvalPolicy?.let { OrNull(it) },
            approvalsReviewer = approvalsReviewer?.let { OrNull(it) },
            // lib/draft-form.ts:977 createToolApprovalFor: Reasonix always carries its Approvals choice (Ask untouched).
            toolApproval = DraftApprovals.createValueFor(provider, form.s("toolApproval"))?.let { OrNull(it) },
            useWorktree = form["useWorktree"] == JsBool.TRUE,
            worktree = worktree,
            profileId = entry.profileId?.takeIf { it.isNotEmpty() },
            // tth-wtl.3 (D8, use-draft-composer.ts:628): the Session name, only when non-empty after trim; empty is
            // auto-named exactly as today. The caller passes it only on a v151 server (Handover.v151).
            name = name?.trim()?.takeIf { it.isNotEmpty() },
            model = model.takeIf { modified.flag("model") && it.isNotEmpty() },
            reasoningEffort = effort.takeIf { modified.flag("reasoningEffort") && it.isNotEmpty() },
        )
    }

    /** The v98 `worktree` block, from [DraftForm.buildWorktreeCreateRequest]'s object. */
    internal fun worktreeRequest(o: JsObj): WorktreeCreateRequest = WorktreeCreateRequest(
        mode = (o["mode"] as? JsStr)?.value ?: "branch-off",
        baseRef = (o["baseRef"] as? JsStr)?.value,
        branch = (o["branch"] as? JsStr)?.value,
        slug = (o["slug"] as? JsStr)?.value,
        prNumber = (o["prNumber"] as? JsNum)?.value?.toLong(),
    )

    private fun JsObj.s(key: String): String = (this[key] as? JsStr)?.value ?: ""

    private fun JsObj.flag(key: String): Boolean = this[key] == JsBool.TRUE
}

/** One model row as the lib/draft-form.ts helpers read it. */
internal fun SessionModelOption.toDraftRow(): JsObj = JsObj.of(
    "value" to JsStr(value),
    "displayName" to JsStr(displayName),
    "resolvedModel" to resolvedModel?.let(::JsStr),
    "supportsEffort" to supportsEffort?.let { JsBool.of(it) },
    "defaultEffort" to defaultEffort?.let(::JsStr),
    "supportedEffortLevels" to supportedEffortLevels?.let { ls -> JsArr.of(ls.map(::JsStr)) },
    "variants" to variants?.let { vs -> JsArr.of(vs.map { v -> JsObj.of("value" to JsStr(v.value), "label" to JsStr(v.label)) }) },
)

/** The first protocol whose catalog gives a Codex account `defaultModel` only when its profile declares one (web c9ec528a). */
internal const val CODEX_DECLARED_DEFAULT_PROTOCOL = 195

/** The catalog as a server of [protocol] meant it; an unknown protocol counts as older. */
internal fun List<ProviderCatalogEntry>.fromServer(protocol: Int?): List<ProviderCatalogEntry> =
    map {
        when {
            it.provider == "codex" && it.profileId != null && (protocol == null || protocol < CODEX_DECLARED_DEFAULT_PROTOCOL) -> it.copy(presetDefault = true)
            it.provider == AcpModes.PROVIDER && AcpModes.supported(protocol) -> it.copy(acpModes = true)
            else -> it
        }
    }

/**
 * ta-8cv: a catalog row as the lib/draft-form.ts reducer reads one (a `ProviderCatalogEntry` tree:
 * key, provider, status, models with their variants, defaultModel, label, profileId).
 */
fun ProviderCatalogEntry.toDraftEntry(): JsObj = JsObj.of(
    "key" to JsStr(key),
    "provider" to JsStr(provider),
    "status" to JsStr(status),
    "models" to JsArr.of(models.map { it.toDraftRow() }),
    "defaultModel" to defaultModel?.takeUnless { presetDefault }?.let(::JsStr),
    "label" to label?.let(::JsStr),
    "profileId" to profileId?.let(::JsStr),
)

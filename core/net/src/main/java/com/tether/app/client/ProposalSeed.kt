package com.tether.app.client

import com.tether.app.protocol.helpers.CodexModePresets
import com.tether.app.protocol.helpers.DraftForm
import com.tether.app.protocol.i18n.tr
import com.tether.app.protocol.model.AgentSession
import com.tether.app.protocol.tree.JsBool
import com.tether.app.protocol.tree.JsNum
import com.tether.app.protocol.tree.JsObj
import com.tether.app.protocol.tree.JsStr
import kotlinx.serialization.json.JsonPrimitive

/**
 * v175 (#293): where the proposal card's Options rows start. A row the agent suggested starts on the suggestion; a row it left
 * out starts on the default the design names: folder, harness, account, model and effort from the proposing session, Mode and
 * Approvals from the operator's own new-session defaults, worktree off. Pure: no I/O.
 */
object ProposalSeed {
    class Result(
        val form: JsObj,
        /** Every seeded field carries its modified flag, so a later catalog refresh cannot overwrite any and Start sends them all. */
        val modified: JsObj,
        val codexCurrent: HandoverDraftForm.CodexCurrent?,
        /** A suggested model the catalog does not list: kept as typed, shown, never a pin. */
        val extraModel: String?,
        val key: String,
        /** False = seeded before the models were here (base rows, or a live row still loading): the card seeds again when they are. */
        val fromLive: Boolean = true,
    )

    private fun JsObj.s(key: String): String? = (this[key] as? JsStr)?.value

    private fun operatorMode(entry: ProviderCatalogEntry, preferences: JsObj): String {
        return remembered(entry, preferences).ifEmpty { DraftForm.defaultModeFor(JsStr(entry.provider)) }
    }

    private fun remembered(entry: ProviderCatalogEntry, preferences: JsObj): String =
        DraftForm.rememberedModeFor(JsStr(entry.provider), (preferences["providerPreferences"] as? JsObj)?.get(entry.key))

    /** W131: a Codex mode the agent NAMES answers all three axes: "plan" is read-only, Auto's name is Full access, any other Default permissions. */
    private fun codexNamedPreset(mode: String): JsObj = when (mode) {
        "plan" -> CodexModePresets.codexModePreset(JsStr(CodexModePresets.CODEX_DEFAULT_MODE)).put("sandboxPolicy", JsStr("read-only"))
        "bypassPermissions" -> CodexModePresets.codexModePreset(JsStr("full-access"))
        else -> CodexModePresets.codexModePreset(JsStr(mode))
    }

    /** Null when no row of the suggested harness and account is on this server (the card then has no editable rows). */
    fun of(suggestions: JsObj, entries: List<ProviderCatalogEntry>, session: AgentSession, preferences: JsObj, fromLive: Boolean = true): Result? {
        val provider = suggestions.s("provider") ?: session.provider
        val sameHarness = provider == session.provider
        val profileId = suggestions.s("profileId") ?: if (suggestions.s("provider") == null || sameHarness) session.profileId else null
        val probe = AgentSession(id = "proposal", provider = provider, name = tr("the proposal"), cwd = "", status = "idle", startedAt = 0, updatedAt = 0, profileId = profileId)
        val entry = Handover.entryForSource(entries, probe) ?: return null
        val fromSession = sameHarness && (entry.profileId.orEmpty()) == session.profileId.orEmpty()
        val model = suggestions.s("model") ?: if (fromSession) session.model.orEmpty() else ""
        val effort = suggestions.s("reasoningEffort") ?: if (fromSession) session.reasoningEffort.orEmpty() else ""
        val cwd = suggestions.s("cwd") ?: session.cwd
        val opMode = operatorMode(entry, preferences)
        // W131: once the agent names one Codex axis, the ones it left out come from the operator's pick, else Default permissions
        // (never from the Auto default, which would turn its suggestion into "nothing asks").
        val namedAxis = listOf("sandboxPolicy", "approvalPolicy", "approvalsReviewer").any { suggestions[it] != null }
        val named = if (entry.provider == "codex") suggestions.s("permissionMode") else null
        val base = if (named != null) {
            codexNamedPreset(named)
        } else {
            CodexModePresets.codexModePreset(JsStr(if (namedAxis) remembered(entry, preferences).ifEmpty { CodexModePresets.CODEX_DEFAULT_MODE } else opMode))
        }
        val baseSandbox = (base["sandboxPolicy"] as? JsStr)?.value
        val basePolicy = (base["approvalPolicy"] as? JsStr)?.value
        val baseReviewer = (base["approvalsReviewer"] as? JsStr)?.value
        val reviewer = suggestions.s("approvalsReviewer") ?: baseReviewer
        val source = AgentSession(
            id = "proposal", provider = entry.provider, name = tr("the proposal"), cwd = cwd, status = "idle", startedAt = 0, updatedAt = 0,
            profileId = entry.profileId, model = model, reasoningEffort = effort,
            permissionMode = suggestions.s("permissionMode") ?: opMode,
            sandboxPolicy = suggestions.s("sandboxPolicy") ?: baseSandbox,
            approvalPolicy = suggestions.s("approvalPolicy") ?: basePolicy,
            approvalsReviewer = if (reviewer == "auto_review") JsonPrimitive("auto_review") else null,
        )
        val seed = HandoverDraftForm.seedFromSource(entry, source)
        var mode = seed.mode
        if (entry.provider == "antigravity") {
            val perm = suggestions.s("permissionMode")
            mode = if (perm == "default" || perm == "acceptEdits" || perm == "plan" || perm == "bypassPermissions") perm else opMode
        } else if (entry.acpModes) {
            // W131: the agent's suggestion wins (Auto = the policy "never" or the Auto value), else the operator's pick, else Auto.
            val perm = suggestions.s("permissionMode")
            mode = when {
                suggestions.s("approvalPolicy") == "never" || perm == AcpModes.AUTO -> AcpModes.AUTO
                perm == AcpModes.MANUAL -> AcpModes.MANUAL
                opMode == AcpModes.MANUAL -> AcpModes.MANUAL
                else -> AcpModes.AUTO
            }
        }
        val worktree = suggestions["worktree"] as? JsObj
        val useWorktree = (suggestions["useWorktree"] as? JsBool)?.value ?: (worktree != null)
        val toolApproval = suggestions.s("toolApproval")?.takeIf { DraftApprovals.isChoice(it) } ?: DraftApprovals.DEFAULT
        fun w(key: String): String = worktree?.get(key).let { (it as? JsStr)?.value ?: (it as? JsNum)?.let { n -> n.value.toLong().toString() } }.orEmpty()
        val form = DraftForm.INITIAL_DRAFT_FORM
            .put("key", JsStr(entry.key)).put("model", JsStr(seed.model)).put("reasoningEffort", JsStr(seed.reasoningEffort))
            .put("mode", JsStr(mode)).put("autoMode", JsBool.FALSE).put("toolApproval", JsStr(toolApproval)).put("cwd", JsStr(cwd))
            .put("useWorktree", JsBool.of(useWorktree))
            .put("worktreeMode", JsStr(w("mode").ifEmpty { "branch-off" }))
            .put("worktreeBaseRef", JsStr(w("baseRef"))).put("worktreeBranch", JsStr(w("branch")))
            .put("worktreeSlug", JsStr(w("slug"))).put("worktreePr", JsStr(w("prNumber")))
        val modified = DraftForm.INITIAL_USER_MODIFIED.with(
            "key" to JsBool.TRUE, "model" to JsBool.TRUE, "reasoningEffort" to JsBool.TRUE, "mode" to JsBool.TRUE,
            "autoMode" to JsBool.TRUE, "cwd" to JsBool.TRUE, "useWorktree" to JsBool.TRUE, "worktree" to JsBool.TRUE,
        )
        return Result(form, modified, if (mode == HandoverDraftForm.CODEX_CURRENT_MODE) seed.codexCurrent else null, seed.extraModel, entry.key, fromLive && entry.status != "loading")
    }

    /** The fields that belong to the picked harness and account. */
    private val PICK = listOf("model", "reasoningEffort", "mode", "autoMode", "toolApproval")

    /**
     * [fresh] laid over a card the operator may have changed since [old] seeded it: returns the form and modified flags to use.
     * A field he changed keeps his value. A harness or account he picked keeps all of its fields; a model, effort or mode he
     * picked without it follows to the fresh row only on the same harness.
     */
    fun keepingChanges(old: Result, fresh: Result, form: JsObj, modified: JsObj, entries: List<ProviderCatalogEntry>): Pair<JsObj, JsObj> {
        fun changed(field: String) = form[field] != old.form[field]
        fun providerOf(key: String) = entries.firstOrNull { it.key == key }?.provider
        val picked = form.s("key").orEmpty()
        val keptPick: List<String> = when {
            changed("key") -> if (providerOf(picked) != null) PICK + "key" else emptyList()
            providerOf(old.key) == providerOf(fresh.key) -> PICK.filter(::changed)
            else -> emptyList()
        }
        val others = fresh.form.keys.filter { it != "key" && it !in PICK && changed(it) }
        var merged = fresh.form
        for (field in keptPick + others) form[field]?.let { merged = merged.put(field, it) }
        var flags = fresh.modified
        for (field in modified.keys) if (modified[field] == JsBool.TRUE) flags = flags.put(field, JsBool.TRUE)
        return merged to flags
    }
}

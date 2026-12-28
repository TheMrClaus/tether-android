package com.tether.app.ui.chat

import com.tether.app.protocol.i18n.portugueseDatePattern
import com.tether.app.protocol.i18n.DateKind
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.tether.app.client.CodexCatalog
import com.tether.app.client.CodexRateWindow
import com.tether.app.client.CodexSnapshot
import com.tether.app.client.OpencodeCatalog
import com.tether.app.client.OpencodeSnapshot
import com.tether.app.client.ProviderControlsState
import com.tether.app.client.ReviewTarget
import com.tether.app.client.SessionControl
import com.tether.app.client.SessionControlsGuard
import com.tether.app.protocol.i18n.I18n
import com.tether.app.protocol.i18n.tr
import com.tether.app.protocol.i18n.trn
import com.tether.app.protocol.serverStatusWord
import com.tether.app.ui.components.KeyClasses
import com.tether.app.ui.components.SelectTriggerStyle
import com.tether.app.ui.components.TetherInputWell
import com.tether.app.ui.components.TetherKey
import com.tether.app.ui.components.TetherSelect
import com.tether.app.ui.components.TetherSelectOption
import com.tether.app.ui.icons.TetherIcons
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.theme.LocalTetherTypography
import androidx.compose.runtime.saveable.rememberSaveable

/**
 * components/codex-controls.tsx `CodexControlsPanel`: the Codex v2 session's one-shot actions
 * (review, compaction, skills) and its read-only catalogs (hooks, apps, MCP health, rate limits).
 * Model / effort / mode live in the composer row, as on the web. Every action is a tap on its key;
 * [onControl] goes through the client's guard, which re-checks the value against the snapshot.
 * Android hosts this in the session sheet (the web keeps it in Settings → Advanced).
 */
@Composable
internal fun CodexControlsPanel(state: ProviderControlsState<CodexSnapshot>?, locked: Boolean, onControl: (SessionControl) -> Unit) {
    val snapshot = state?.snapshot
    val busy = state?.busy == true
    Column(Modifier.fillMaxWidth().testTag("codex-controls"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PanelTitle("Codex")
        if (snapshot == null) {
            PanelStatus(if (busy) tr("Loading bounded provider catalogs…") else tr("Send a message to open this Codex session, then reopen this panel."))
            return@Column
        }
        PanelSection(tr("Model, effort & mode"), TetherIcons.Sparkles) {
            PanelNote(tr("These moved to the composer row under the message box, where they apply immediately — the same place Claude and opencode sessions set theirs."))
        }
        PanelSection(tr("Review & compaction"), TetherIcons.GitPullRequest) {
            if (snapshot.reviewStatus != "ready" || snapshot.compactionStatus != "ready") {
                PanelStatus(
                    if (snapshot.reviewStatus == "unsupported" && snapshot.compactionStatus == "unsupported") {
                        tr("Review and compaction were not advertised by this Codex session.")
                    } else {
                        tr("Review or compaction is unavailable while the Codex engine is offline.")
                    },
                )
            }
            ReviewForm(snapshot, enabled = !busy && !locked, onControl = onControl)
            ArmedPanelKey(
                snapshot.revision, "compact", tr("Compact context"), icon = TetherIcons.RotateCcw,
                enabled = !busy && !locked && snapshot.compactionStatus == "ready", tag = "codex-compact",
            ) { onControl(SessionControl.CodexCompaction(snapshot.revision)) }
        }
        PanelSection(tr("Skills"), TetherIcons.PackageCheck) {
            if (snapshot.skills.ready && snapshot.skills.items.isNotEmpty()) {
                snapshot.skills.items.forEach { skill ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ItemCopy(skill.name, skill.description, "${skill.scope} · ${if (skill.enabled) tr("Enabled") else tr("Disabled")}", Modifier.weight(1f))
                        ArmedPanelKey(
                            snapshot.revision, "skill:${skill.id}:${skill.enabled}", if (skill.enabled) tr("Disable") else tr("Enable"),
                            enabled = !busy && !locked, tag = "codex-skill-${skill.id}",
                            contentDescription = if (skill.enabled) tr("Disable {name} skill", "name" to skill.name) else tr("Enable {name} skill", "name" to skill.name),
                        ) { onControl(SessionControl.CodexSkill(skill.id, !skill.enabled, snapshot.revision)) }
                    }
                }
            } else {
                EmptyCatalog(snapshot.skills, tr("No skills reported."))
            }
        }
        PanelSection(tr("Hooks"), TetherIcons.Braces) {
            if (snapshot.hooks.ready && snapshot.hooks.items.isNotEmpty()) {
                snapshot.hooks.items.forEach { hook ->
                    ItemCopy(hook.name, "${hook.event} · ${hook.handler}", "${if (hook.enabled) tr("Enabled") else tr("Disabled")} · ${hook.trust}${if (hook.managed) tr(" · Managed") else ""}")
                }
            } else {
                EmptyCatalog(snapshot.hooks, tr("No hooks reported."))
            }
        }
        PanelSection(tr("Apps & plugins"), TetherIcons.AppWindow) {
            if (snapshot.apps.ready && snapshot.apps.items.isNotEmpty()) {
                snapshot.apps.items.forEach { app ->
                    ItemCopy(
                        app.name,
                        app.description.ifEmpty { tr("No description provided") },
                        "${if (app.enabled) tr("Enabled") else tr("Disabled")} · ${if (app.accessible) tr("Accessible") else tr("Access required")}" +
                            if (app.plugins.isNotEmpty()) tr("\nPlugins · {plugins}", "plugins" to app.plugins.joinToString(", ")) else "",
                    )
                }
            } else {
                EmptyCatalog(snapshot.apps, tr("No apps or plugins reported."))
            }
        }
        PanelSection(tr("MCP health"), TetherIcons.Box) {
            if (snapshot.mcpServers.ready && snapshot.mcpServers.items.isNotEmpty()) {
                snapshot.mcpServers.items.forEach { server ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ItemCopy(server.name, toolsReported(server.toolCount), null, Modifier.weight(1f))
                        StatusWord(server.statusLabel, problem = server.status != "ready")
                    }
                }
            } else {
                EmptyCatalog(snapshot.mcpServers, tr("No MCP servers reported."))
            }
        }
        PanelSection(tr("Rate limits"), TetherIcons.Gauge) {
            if (snapshot.rateLimits.ready && snapshot.rateLimits.items.isNotEmpty()) {
                snapshot.rateLimits.items.forEach { limit ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(limit.name, style = body(13.sp, 600), color = LocalTetherTokens.current.white, modifier = Modifier.weight(1f))
                        StatusWord(limit.statusLabel, problem = limit.status == "limited")
                    }
                    limit.primary?.let { RateWindow(limit.name, tr("Primary limit"), it) }
                    limit.secondary?.let { RateWindow(limit.name, tr("Secondary limit"), it) }
                    if (limit.hasCredits != null || limit.unlimitedCredits != null) {
                        PanelNote(tr("Credits · {credits}", "credits" to if (limit.unlimitedCredits == true) tr("Unlimited") else if (limit.hasCredits == true) tr("Available") else tr("Unavailable")))
                    }
                }
            } else {
                EmptyCatalog(snapshot.rateLimits, tr("No rate-limit data reported."))
            }
        }
        Feedback(if (busy) tr("Applying operator action…") else state.message)
    }
}

/** The review target + delivery form; "Start review" sends only a target the server's validator accepts. */
@Composable
private fun ReviewForm(snapshot: CodexSnapshot, enabled: Boolean, onControl: (SessionControl) -> Unit) {
    var kind by rememberSaveable { mutableStateOf("uncommittedChanges") }
    var value by rememberSaveable { mutableStateOf("") }
    var delivery by rememberSaveable { mutableStateOf("inline") }
    val target: ReviewTarget = when (kind) {
        "baseBranch" -> ReviewTarget.BaseBranch(value.trim())
        "commit" -> ReviewTarget.Commit(value.trim())
        "custom" -> ReviewTarget.Custom(value.trim())
        else -> ReviewTarget.UncommittedChanges
    }
    val ready = snapshot.reviewStatus == "ready" && SessionControlsGuard.validReviewTarget(target)
    FieldLabel(tr("Review target"))
    TetherSelect(
        options = listOf(
            TetherSelectOption("uncommittedChanges", tr("Uncommitted changes")),
            TetherSelectOption("baseBranch", tr("Base branch")),
            TetherSelectOption("commit", tr("Commit")),
            TetherSelectOption("custom", tr("Custom instructions")),
        ),
        selectedValue = kind,
        onSelect = { kind = it.value; value = "" },
        style = SelectTriggerStyle.Field,
        enabled = enabled,
        contentDescription = tr("Review target"),
    )
    if (kind != "uncommittedChanges") {
        FieldLabel(when (kind) { "baseBranch" -> tr("Branch"); "commit" -> tr("Commit SHA"); else -> tr("Instructions") })
        val max = if (kind == "custom") 4096 else 200
        TetherInputWell(
            value = value,
            onValueChange = { value = com.tether.app.client.ConsentGuard.cutCodePoints(it, max) },
            singleLine = kind != "custom",
            enabled = enabled,
            modifier = Modifier.fillMaxWidth().testTag("codex-review-value"),
        )
    }
    FieldLabel(tr("Review delivery"))
    TetherSelect(
        options = listOf(TetherSelectOption("inline", tr("Current thread")), TetherSelectOption("detached", tr("Detached thread"))),
        selectedValue = delivery,
        onSelect = { delivery = it.value },
        style = SelectTriggerStyle.Field,
        enabled = enabled,
        contentDescription = tr("Review delivery"),
    )
    ArmedPanelKey(snapshot.revision, "review", tr("Start review"), enabled = enabled && ready, tag = "codex-start-review") {
        if (ready) onControl(SessionControl.CodexReview(target, delivery, snapshot.revision))
    }
}

/**
 * components/opencode-serve-controls.tsx `OpencodeServeControlsPanel`: stage a model (+ `--variant`)
 * or an agent locally, then Apply — nothing is sent until the Apply tap. The drafts re-seed when the
 * session's applied values or the catalog revision move. A danger agent applies like any other.
 */
@Composable
internal fun OpencodeControlsPanel(
    state: ProviderControlsState<OpencodeSnapshot>?,
    selectedModel: String,
    selectedVariant: String,
    selectedMode: String,
    locked: Boolean,
    onControl: (SessionControl) -> Unit,
    /** Round 2 (M2): the agent rows drawn in `--warning`, the same rule as the Mode row. Styling only. */
    markedDanger: (String) -> Boolean,
) {
    val snapshot = state?.snapshot
    val busy = state?.busy == true
    Column(Modifier.fillMaxWidth().testTag("opencode-controls"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PanelTitle("opencode")
        if (snapshot == null) {
            PanelStatus(if (busy) tr("Loading bounded provider catalogs…") else tr("Send a message to open this opencode session, then reopen this panel."))
            return@Column
        }
        val seed = listOf(selectedModel, selectedVariant, selectedMode, snapshot.revision)
        var modelDraft by rememberSaveable(seed) { mutableStateOf(selectedModel) }
        var variantDraft by rememberSaveable(seed) { mutableStateOf(selectedVariant) }
        var modeDraft by rememberSaveable(seed) { mutableStateOf(selectedMode) }
        PanelSection(tr("Model & reasoning effort"), TetherIcons.Sparkles) {
            if (!snapshot.models.ready) {
                OpencodeEmpty(snapshot.models, tr("No models reported."))
            } else {
                val active = snapshot.models.items.firstOrNull { it.value == modelDraft }
                val variants = active?.variants.orEmpty()
                FieldLabel(tr("Model"))
                TetherSelect(
                    options = snapshot.models.items.map { TetherSelectOption(it.value, it.displayName.ifEmpty { it.value }, tag = it.providerLabel) },
                    selectedValue = modelDraft,
                    onSelect = { modelDraft = it.value; variantDraft = "" },
                    style = SelectTriggerStyle.Field,
                    enabled = !busy && !locked,
                    contentDescription = tr("opencode model"),
                )
                FieldLabel(tr("Reasoning effort (--variant)"))
                TetherSelect(
                    options = if (variants.isNotEmpty()) {
                        listOf(TetherSelectOption("", tr("Provider default"))) + variants.map { TetherSelectOption(it.value, it.label.ifEmpty { it.value }) }
                    } else {
                        listOf(TetherSelectOption("", tr("Not offered by this model")))
                    },
                    selectedValue = if (variants.isNotEmpty()) variantDraft else "",
                    onSelect = { variantDraft = it.value },
                    style = SelectTriggerStyle.Field,
                    enabled = !busy && !locked && variants.isNotEmpty(),
                    contentDescription = tr("opencode reasoning-effort variant"),
                )
                ArmedPanelKey(snapshot.revision, "apply-model", tr("Apply model settings"), enabled = !busy && !locked && modelDraft.isNotEmpty(), tag = "opencode-apply-model") {
                    onControl(SessionControl.OpencodeModelSelection(modelDraft, if (variants.isNotEmpty() && variantDraft.isNotEmpty()) variantDraft else null, snapshot.revision))
                }
            }
        }
        PanelSection(tr("Agent / mode"), TetherIcons.Bot) {
            if (!snapshot.modes.ready) {
                OpencodeEmpty(snapshot.modes, tr("No agents reported."))
            } else {
                FieldLabel(tr("Agent (--agent)"))
                TetherSelect(
                    options = snapshot.modes.items.map {
                        TetherSelectOption(
                            it.value,
                            com.tether.app.client.ComposerControlsModel.opencodeAgentLabel(it.value, it.label),
                            description = it.hint.ifEmpty { null },
                            danger = markedDanger(it.value),
                        )
                    },
                    selectedValue = modeDraft,
                    onSelect = { modeDraft = it.value },
                    style = SelectTriggerStyle.Field,
                    enabled = !busy && !locked,
                    contentDescription = tr("opencode agent/mode"),
                )
                ArmedPanelKey(snapshot.revision, "apply-mode", tr("Apply agent / mode"), enabled = !busy && !locked && modeDraft.isNotEmpty(), tag = "opencode-apply-mode") {
                    // opencode-serve-controls.tsx:132-139: any agent, a danger one too, applies on the tap.
                    onControl(SessionControl.OpencodeMode(modeDraft, snapshot.revision))
                }
            }
        }
        Feedback(if (busy) tr("Applying operator action…") else state.message)
    }
}

/**
 * Round 2 (L2): a provider action key, bound to the snapshot it was drawn from. ta-coik.9: it acts
 * on the first tap, as the web's buttons do (codex-controls.tsx:312-320, opencode-serve-controls.tsx:
 * 193/225, disabled only while busy); a press begun before a new catalog revision is dropped
 * ([StaleTapGuard]). Only its tap calls [onTap].
 */
@Composable
private fun ArmedPanelKey(
    revision: String,
    id: String,
    label: String,
    enabled: Boolean,
    tag: String,
    icon: ImageVector? = null,
    contentDescription: String? = null,
    onTap: () -> Unit,
) {
    StaleTapGuard(revision to id) { guard ->
        TetherKey(
            onClick = onTap,
            classes = KeyClasses.ButtonSecondary,
            label = label,
            icon = icon,
            enabled = enabled,
            contentDescription = contentDescription,
            modifier = guard.testTag(tag),
        )
    }
}

@Composable
private fun PanelTitle(provider: String) {
    val t = LocalTetherTokens.current
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(provider.uppercase(), style = body(10.4.sp, 700).copy(letterSpacing = 0.08.em), color = t.faint, modifier = Modifier.clearAndSetSemantics { contentDescription = provider })
        Text(tr("Provider controls"), style = body(15.2.sp, 650), color = t.white, modifier = Modifier.semantics { heading() })
        Text(tr("Changes apply only after an explicit action."), style = body(11.2.sp, 400), color = t.muted)
    }
}

@Composable
private fun PanelSection(title: String, icon: ImageVector, content: @Composable () -> Unit) {
    val t = LocalTetherTokens.current
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(t.radiusMd))
            .background(t.mineralDeep)
            .padding(t.css.spaceMd),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(icon, contentDescription = null, tint = t.muted, modifier = Modifier.size(16.dp))
            Text(title, style = body(13.6.sp, 650), color = t.white, modifier = Modifier.semantics { heading() })
        }
        content()
    }
}

@Composable
private fun ItemCopy(name: String, detail: String?, meta: String?, modifier: Modifier = Modifier) {
    val t = LocalTetherTokens.current
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(name, style = body(13.sp, 600), color = t.white)
        detail?.takeIf { it.isNotEmpty() }?.let { Text(it, style = body(11.5.sp, 400), color = t.muted) }
        meta?.let { Text(it, style = body(11.sp, 500), color = t.faint) }
    }
}

/** A status spoken in words with its glyph (Check / CircleAlert): never colour alone. */
@Composable
private fun StatusWord(label: String, problem: Boolean) {
    val t = LocalTetherTokens.current
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Icon(if (problem) TetherIcons.CircleAlert else TetherIcons.Check, contentDescription = null, tint = if (problem) t.warning else t.muted, modifier = Modifier.size(14.dp))
        Text(serverStatusWord(label), style = body(11.5.sp, 600), color = if (problem) t.warning else t.muted)
    }
}

@Composable
private fun RateWindow(limitName: String, label: String, window: CodexRateWindow) {
    val t = LocalTetherTokens.current
    val used = Math.round(window.usedPercent * 10) / 10.0
    val shown = if (used == Math.floor(used)) used.toLong().toString() else used.toString()
    val tone = when {
        used >= 90 -> t.danger
        used >= 75 -> t.warning
        else -> t.violet
    }
    val reset = window.resetsAt?.let { formatUtc(it * 1000) }
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(label, style = body(11.sp, 600), color = t.muted)
        Box(
            Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(t.line)
                .semantics {
                    contentDescription = tr("{name} {label} usage", "name" to limitName, "label" to label)
                    progressBarRangeInfo = ProgressBarRangeInfo(used.toFloat().coerceIn(0f, 100f), 0f..100f)
                },
        ) {
            Box(Modifier.fillMaxWidth((used / 100.0).toFloat().coerceIn(0f, 1f)).height(6.dp).background(tone))
        }
        Text(tr("{shown}% used", "shown" to shown), style = body(12.sp, 650), color = t.ink)
        Text(
            rateResetLine(reset, window.windowDurationMins),
            style = body(11.sp, 400),
            color = t.faint,
        )
    }
}

/** The MCP server row's tool count. */
internal fun toolsReported(count: Long): String =
    trn(count.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(), "{n} tool reported", "{n} tools reported")

/** Under a rate-limit bar: when it resets and how long its window is, one sentence per case. */
internal fun rateResetLine(reset: String?, windowMins: Long?): String {
    if (windowMins == null) return if (reset != null) tr("Resets {reset}", "reset" to reset) else tr("Reset time unavailable")
    val n = windowMins.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    return if (reset != null) trn(n, "Resets {reset} · {n} minute window", "Resets {reset} · {n} minute window", "reset" to reset)
    else trn(n, "Reset time unavailable · {n} minute window", "Reset time unavailable · {n} minute window")
}

/** `Intl.DateTimeFormat("en", {month:"short", day:"numeric", hour:"2-digit", minute:"2-digit", timeZone:"UTC", timeZoneName:"short"})`. */
internal fun formatUtc(ms: Long): String {
    val pattern = portugueseDatePattern(DateKind.DayMonthTime)?.let { "$it 'UTC'" } ?: "MMM d, hh:mm a 'UTC'"
    val fmt = java.text.SimpleDateFormat(pattern, I18n.locale(java.util.Locale.ENGLISH))
    fmt.timeZone = java.util.TimeZone.getTimeZone("UTC")
    return fmt.format(java.util.Date(ms))
}

@Composable
private fun EmptyCatalog(catalog: CodexCatalog<*>, empty: String) = PanelNote(
    when (catalog.status) {
        "unsupported" -> tr("Not advertised by this Codex session.")
        "unavailable" -> tr("Unavailable while the Codex engine is offline.")
        else -> empty
    },
)

@Composable
private fun OpencodeEmpty(catalog: OpencodeCatalog<*>, empty: String) = PanelNote(
    when (catalog.status) {
        "unsupported" -> tr("Not advertised by this opencode-serve session.")
        "unavailable" -> tr("Unavailable while the opencode-serve engine is offline.")
        "error" -> catalog.error ?: tr("The opencode provider list could not be read.")
        else -> empty
    },
)

@Composable
private fun FieldLabel(text: String) {
    val t = LocalTetherTokens.current
    Text(text, style = body(11.5.sp, 600), color = t.muted, modifier = Modifier.padding(top = 2.dp))
}

@Composable
private fun PanelNote(text: String) {
    val t = LocalTetherTokens.current
    Text(text, style = body(12.sp, 400).copy(lineHeight = 1.45.em), color = t.muted)
}

@Composable
private fun PanelStatus(text: String) {
    val t = LocalTetherTokens.current
    Text(text, style = body(12.sp, 400), color = t.muted, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
}

@Composable
private fun Feedback(message: String?) {
    val t = LocalTetherTokens.current
    Text(
        message.orEmpty(),
        style = body(12.sp, 500),
        color = t.ink,
        modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }.testTag("provider-feedback"),
    )
}

@Composable
private fun body(size: androidx.compose.ui.unit.TextUnit, weight: Int) = LocalTetherTypography.current.body.copy(fontSize = size, fontWeight = FontWeight(weight))

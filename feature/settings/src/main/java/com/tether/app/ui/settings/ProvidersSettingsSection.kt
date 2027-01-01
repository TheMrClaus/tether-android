@file:OptIn(ExperimentalLayoutApi::class)

package com.tether.app.ui.settings

import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.relocation.BringIntoViewRequester
import com.tether.app.client.ProviderCliRemove
import com.tether.app.client.ProviderCliInstallJob
import com.tether.app.protocol.accountLabelText
import com.tether.app.protocol.i18n.tr
import com.tether.app.protocol.i18n.trn
import com.tether.app.protocol.serverSentence
import com.tether.app.ui.components.windowWidthDp
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import com.tether.app.client.ServerSetting
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.SideEffect
import kotlinx.coroutines.launch
import com.tether.app.ui.text.SafeText
import com.tether.app.client.ClaudeLoginLink
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.semantics.semantics
import com.tether.app.client.ProviderCliSubProvider
import androidx.compose.ui.semantics.password
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.foundation.text.KeyboardOptions
import android.content.ClipData
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRowScope
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import com.tether.app.ui.components.TetherSelect
import com.tether.app.ui.components.TetherSelectOption
import com.tether.app.ui.components.focusRing
import com.tether.app.ui.theme.LocalReducedMotion
import kotlinx.coroutines.delay
import com.tether.app.client.EngineCard
import com.tether.app.client.ProviderCliAccount
import com.tether.app.client.ProviderCliEntry
import com.tether.app.client.ProviderCliLoginState
import com.tether.app.ui.icons.ProviderTile
import com.tether.app.ui.icons.TetherIcons
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.theme.LocalTetherTypography
import com.tether.app.ui.theme.TetherTokens

internal val LOGIN_STARTING: String get() = tr("Starting sign-in flow…")

object ProviderCliTags {
    const val List = "providers-settings-list"
    const val Search = "providers-search"
    const val Back = "providers-back"
    const val Retry = "providers-retry"
    const val CancelLogin = "provider-login-cancel"
    const val ChooseAnother = "provider-login-choose-another"
    const val Runtime = "provider-runtime"
    const val Enabled = "provider-enabled"
    const val AccountError = "provider-account-error"
    const val OpenLink = "provider-login-open"
    const val LinkHost = "provider-login-host"
    const val Integration = "provider-integration"
    const val ConfirmSignOut = "provider-confirm-sign-out"
    const val ConfirmRemove = "provider-confirm-remove"
    const val InstallOutput = "provider-install-output"
    const val CheckAll = "providers-check-all"
    const val UpdateAll = "providers-update-all"
    const val RefreshModels = "providers-refresh-models"
    fun row(id: String) = "provider-row:$id"
    fun badge(id: String) = "provider-badge:$id"
    fun name(id: String) = "provider-name:$id"
    fun detail(id: String) = "provider-detail:$id"
    fun install(id: String) = "provider-install:$id"
    fun update(id: String) = "provider-update:$id"
    fun signOut(id: String) = "provider-sign-out:$id"
    fun signOutTarget(id: String) = "provider-sign-out-target:$id"
    fun remove(id: String) = "provider-remove:$id"
    fun rowError(id: String) = "provider-row-error:$id"
    fun rowCommand(id: String) = "provider-row-command:$id"
    fun removeHarness(id: String) = "provider-remove-harness:$id"
    fun removePanel(id: String) = "provider-remove-panel:$id"
    fun removeConfirm(id: String) = "provider-remove-confirm:$id"
    fun removeClose(id: String) = "provider-remove-close:$id"
    fun removeOutcome(id: String) = "provider-remove-outcome:$id"
    fun addAccount(id: String) = "provider-add-account:$id"
}

private fun formatRelativeAge(ts: Long, now: Long): String {
    val diffSec = ((now - ts) / 1000L).coerceAtLeast(0L)
    if (diffSec < 60L) return tr("just now")
    val mins = diffSec / 60L
    if (mins < 60L) return tr("{mins}m ago", "mins" to mins)
    val hrs = mins / 60L
    if (hrs < 24L) return tr("{hrs}h ago", "hrs" to hrs)
    return tr("{days}d ago", "days" to (hrs / 24L))
}

internal fun providersIntro(lastRefreshAge: String?): String =
    if (lastRefreshAge == null) {
        tr("Manage installed CLIs, updates, and accounts. Models auto-refresh every 6 hours.")
    } else {
        tr("Manage installed CLIs, updates, and accounts. Models auto-refresh every 6 hours · Last refresh {age}.", "age" to lastRefreshAge)
    }

internal fun detectedCount(installed: Int, total: Int): String =
    trn(installed, "{n} of {total} detected", "{n} of {total} detected", "total" to total)

internal fun accountCount(n: Int): String = trn(n, "{n} account", "{n} accounts")

/** The list row's model count: English reads "models" for one too (as before). */
internal fun modelsSummary(n: Int): String = trn(n, "{n} models", "{n} models")

internal fun modelCount(n: Int): String = trn(n, "{n} model", "{n} models")

internal fun modelsAvailable(n: Int): String = trn(
    n,
    "{n} available · Refreshes automatically every 6 hours and after updates",
    "{n} available · Refreshes automatically every 6 hours and after updates",
)

/** The accessible name of a row's Install / Update key. */
internal fun quickActionName(installed: Boolean, running: Boolean, provider: String): String = when {
    installed -> tr("Update {provider}", "provider" to provider)
    running -> tr("Installing… {provider}", "provider" to provider)
    else -> tr("Install {provider}", "provider" to provider)
}

/** What a finished removal job says: what detection measured afterwards, never what a new turn will start. Null: nothing to say. */
internal fun removeOutcomeText(label: String, job: ProviderCliInstallJob): String? {
    if (job.action != "remove") return null
    if (job.phase == "failed") {
        return if (job.unverified) tr("The removal command finished, but Tether couldn’t verify the result.")
        else job.reason?.let { serverSentence(SafeText.line(it)) } ?: tr("Removal failed")
    }
    if (job.phase != "done") return null
    val path = job.remaining?.path
    return when {
        path == null -> tr("Removed.")
        job.remaining?.source == "bundled" -> tr("Removed. Tether found its bundled copy of {label}.", "label" to label)
        else -> tr("Removed. Tether found another copy at {location}.", "location" to SafeText.exact(path))
    }
}

/** The question before a removal or a sign-out, naming the account and its folder. */
internal fun AnnotatedString.Builder.appendAccountQuestion(
    remove: Boolean,
    name: AnnotatedString.Builder.() -> Unit,
    provider: AnnotatedString.Builder.() -> Unit,
    folder: AnnotatedString.Builder.() -> Unit,
) {
    appendSlots(
        if (remove) tr("Remove {name} ({provider}), folder {folder}? Its stored login is deleted.") else tr("Sign out of {name} ({provider}), folder {folder}?"),
        "name" to name,
        "provider" to provider,
        "folder" to folder,
    )
}

internal fun AnnotatedString.Builder.appendLinkHost(host: AnnotatedString.Builder.() -> Unit) {
    appendSlots(tr("at {host}"), "host" to host)
}

/**
 * Compact OpenBot-inspired Providers settings screen (list + drill-in detail) for Android phone
 * and tablet, mirroring components/providers-settings.tsx and calling the server's providers API.
 */
@Composable
internal fun ProvidersSettingsSection(
    binding: ProviderCliBinding,
    selectedProvider: String?,
    onSelectProvider: (String) -> Unit,
    onSelectUtility: (String) -> Unit,
    onBackToList: () -> Unit,
    serverSettings: ServerSettingsBinding,
    claudeAccounts: ClaudeAccountsBinding,
    narrow: Boolean,
    accountHost: ClaudeAccountsHostScope? = null,
) {
    val controller = binding.controller
    val latestSettings by rememberUpdatedState(serverSettings)
    if (controller != null) {
        SideEffect { controller.onHostChanged = { latestSettings.scan() } }
        LifecycleStartEffect(controller) {
            controller.setVisible(true)
            onStopOrDispose { controller.setVisible(false) }
        }
        // Back on the list, what was typed into a provider is dropped (the web clears it too).
        LaunchedEffect(controller, selectedProvider == null) { if (selectedProvider == null) controller.resetForm() }
    }
    if (controller == null) {
        SettingsSection(
            title = tr("Providers"),
            caption = AnnotatedString(tr("Sign in to a server to manage installed CLIs, updates, and provider accounts.")),
            narrow = narrow,
            last = true,
        ) {}
        return
    }

    val overview = controller.overview
    if (selectedProvider != null) {
        val entry = overview?.providers?.firstOrNull { it.id == selectedProvider }
        LaunchedEffect(controller, selectedProvider) {
            controller.checkProvider(selectedProvider, onlyIfUnchecked = true)
        }
        if (entry != null) {
            ProviderDetailView(
                entry = entry,
                controller = controller,
                serverSettings = serverSettings,
                claudeAccounts = claudeAccounts,
                accountHost = accountHost,
                onBackToList = onBackToList,
                narrow = narrow,
                opener = binding.opener,
                serverProtocol = binding.serverProtocol,
            )
            return
        }
    }

    val departed = selectedProvider?.takeIf { overview != null && overview.providers.none { p -> p.id == it } }
    if (departed != null) LaunchedEffect(controller, departed) { controller.followDeparted(departed) }

    ProvidersListView(
        departed = departed,
        controller = controller,
        serverSettings = serverSettings,
        onSelectProvider = onSelectProvider,
        onSelectUtility = onSelectUtility,
    )
}

@Composable
private fun ProvidersListView(
    departed: String?,
    controller: ProviderCliController,
    serverSettings: ServerSettingsBinding,
    onSelectProvider: (String) -> Unit,
    onSelectUtility: (String) -> Unit,
) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val query = controller.query
    val overview = controller.overview
    val providers = overview?.providers.orEmpty()
    val needle = query.trim().lowercase()
    val filtered = remember(providers, needle) {
        if (needle.isEmpty()) providers
        else providers.filter { p ->
            p.label.lowercase().contains(needle) ||
                p.id.lowercase().contains(needle) ||
                p.binaryName.lowercase().contains(needle) ||
                p.accounts.any { it.label.lowercase().contains(needle) || (it.email?.lowercase()?.contains(needle) == true) }
        }
    }
    val installed = remember(filtered) { filtered.filter { it.installed } }
    val availableToInstall = remember(filtered) { filtered.filterNot { it.installed } }
    val updatableCount = providers.count { it.updatable }
    val anyRunning = providers.any { it.installJob.running }

    ProvidersRoot(ProviderCliTags.List) {
        controller.departedJob?.takeIf { it.provider == departed }?.let { RemoveOutcome(it.provider, SafeText.line(controller.removedLabel(it.provider)), it) }
        // `.topBar`: the line, then the keys and the search on one wrapping row. The bar above already says "Providers".
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                providersIntro(overview?.lastModelRefreshAt?.let { formatRelativeAge(it, controller.now()) }),
                color = t.muted,
                style = settingsText(type.ui, 12.48f, 400, lineHeight = 1.45f),
            )
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                if (updatableCount > 0) {
                    ProviderKey(
                        onClick = { controller.updateAll() },
                        enabled = !controller.updatingAll && !anyRunning,
                        tone = KeyTone.Warn,
                        label = tr("Update all ({updatableCount})", "updatableCount" to updatableCount),
                        icon = TetherIcons.CircleArrowUp,
                        iconSize = 14.dp,
                        modifier = Modifier.testTag(ProviderCliTags.UpdateAll),
                    )
                }
                ProviderKey(
                    onClick = { controller.checkAll() },
                    enabled = !controller.checkingAll,
                    label = if (controller.checkingAll) tr("Checking…") else tr("Check updates"),
                    icon = TetherIcons.RefreshCw,
                    spin = controller.checkingAll,
                    modifier = Modifier.testTag(ProviderCliTags.CheckAll),
                )
                ProviderKey(
                    onClick = { controller.refreshModels(null) },
                    enabled = !controller.refreshingModels,
                    label = if (controller.refreshingModels) tr("Refreshing…") else tr("Refresh models"),
                    icon = TetherIcons.RefreshCw,
                    spin = controller.refreshingModels,
                    modifier = Modifier.testTag(ProviderCliTags.RefreshModels),
                )
                ProviderSearchField(
                    value = query,
                    onValueChange = { controller.query = it },
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .widthIn(min = 192.dp, max = if (compactWidth()) Dp.Unspecified else 288.dp)
                        .fillMaxWidth()
                        .testTag(ProviderCliTags.Search),
                )
            }
        }

        controller.error?.let { ErrorNote(SafeText.line(it)) }

        if (controller.loading && overview == null) {
            InfoNote(tr("Detecting installed CLIs…"))
            return@ProvidersRoot
        }

        if (overview == null) {
            // Nothing was read: no "0 of 0 detected", only the error above and a way to ask again.
            ProviderKey(
                onClick = { controller.load(false) },
                label = tr("Retry"),
                icon = TetherIcons.RefreshCw,
                modifier = Modifier.testTag(ProviderCliTags.Retry),
            )
            AdvancedLinks(onSelectUtility)
            return@ProvidersRoot
        }

        CompactGroupSection(title = tr("Installed"), trailing = detectedCount(installed.size, providers.size)) {
            if (installed.isEmpty()) {
                NoteRow {
                    InfoNote(
                        if (needle.isNotEmpty()) tr("No installed providers match \"{trim}\".", "trim" to query.trim())
                        else tr("No provider CLIs detected yet. Install one below or click Check updates."),
                    )
                }
            }
            installed.forEachIndexed { idx, entry ->
                ProviderCompactRow(
                    entry = entry,
                    enabled = providerEnabled(entry, serverSettings),
                    onOpen = { onSelectProvider(entry.id) },
                    onQuickAction = { controller.installOrUpdate(entry.id, "update") },
                    showQuickAction = entry.updatable && !entry.installJob.running,
                    quickActionEnabled = controller.installRequests[entry.id] != true,
                    showDivider = idx < installed.lastIndex,
                )
            }
        }

        if (availableToInstall.isNotEmpty()) {
            CompactGroupSection(title = tr("Available to install"), trailing = tr("Click Install to set up on this host")) {
                availableToInstall.forEachIndexed { idx, entry ->
                    ProviderCompactRow(
                        entry = entry,
                        enabled = true,
                        onOpen = { onSelectProvider(entry.id) },
                        onQuickAction = { controller.installOrUpdate(entry.id, "install") },
                        showQuickAction = true,
                        quickActionEnabled = !entry.installJob.running && controller.installRequests[entry.id] != true,
                        showDivider = idx < availableToInstall.lastIndex,
                    )
                }
            }
        }

        AdvancedLinks(onSelectUtility)
    }
}

/** The Enabled switch's state, else the overview's own word (web `isEnabled`, providers-settings.tsx:363). */
private fun providerEnabled(entry: ProviderCliEntry, serverSettings: ServerSettingsBinding): Boolean {
    val modes = serverSettings.settings?.headlessModes
    return if (entry.id != "gemini" && modes != null) entry.id in modes else entry.enabled
}

/** Installed Gemini with no enabled profile (web `needsSetup`, :188). */
internal fun needsSetup(entry: ProviderCliEntry): Boolean =
    entry.id == "gemini" && entry.statusLabel.isNotEmpty() && !entry.enabled && entry.detected.found && !entry.updatable

private fun detectionSourceCopy(source: String): String = when (source) {
    "host install" -> tr("Host install")
    "user PATH" -> tr("Installed on PATH")
    "bundled" -> tr("Bundled fallback")
    else -> tr("Not installed")
}

/** `@media (max-width: 47.9375rem)`: phones and split windows get 44dp keys and stacked rows. */
@Composable
private fun compactWidth(): Boolean = windowWidthDp() < 768

@Composable
private fun ProvidersRoot(tag: String, content: @Composable ColumnScope.() -> Unit) {
    val compact = compactWidth()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = if (compact) 16.dp else 24.dp)
            .padding(top = if (compact) 14.4.dp else 20.dp, bottom = if (compact) 28.dp else 32.dp)
            .testTag(tag),
        verticalArrangement = Arrangement.spacedBy(20.dp),
        content = content,
    )
}

@Composable
private fun AdvancedLinks(onSelectUtility: (String) -> Unit) {
    CompactGroupSection(title = tr("Advanced configuration")) {
        UtilityNavRow(
            title = tr("Custom profiles & ACP agents"),
            subtitle = tr("Alternate homes, custom commands, environment overrides, and model pins"),
            onClick = { onSelectUtility(RuntimeDeskEntities.CustomProfiles) },
            showDivider = true,
        )
        UtilityNavRow(
            title = tr("Host config"),
            subtitle = tr("Share existing CLI configuration from this host"),
            onClick = { onSelectUtility(RuntimeDeskEntities.HostConfig) },
            showDivider = true,
        )
        UtilityNavRow(
            title = tr("Claude CLI version pinning"),
            subtitle = tr("Choose Auto, Bundled, or a specific installed Claude Code binary"),
            onClick = { onSelectUtility(RuntimeDeskEntities.ClaudeCli) },
            showDivider = false,
        )
    }
}

@Composable
private fun RowTitle(text: String, modifier: Modifier = Modifier) = Text(
    text,
    modifier = modifier,
    color = LocalTetherTokens.current.white,
    style = settingsText(LocalTetherTypography.current.ui, 13.76f, 650, lineHeight = 1.3f),
    maxLines = 1,
    overflow = TextOverflow.Ellipsis,
)

@Composable
private fun RowSub(text: String, wrap: Boolean) = Text(
    text,
    color = LocalTetherTokens.current.muted,
    style = settingsText(LocalTetherTypography.current.ui, 11.84f, 400, lineHeight = 1.35f),
    maxLines = if (wrap) Int.MAX_VALUE else 1,
    overflow = TextOverflow.Ellipsis,
)

@Composable
private fun Chevron() =
    Icon(TetherIcons.ChevronRight, contentDescription = null, tint = LocalTetherTokens.current.muted, modifier = Modifier.size(16.dp))

@Composable
internal fun Hairline() = Box(Modifier.fillMaxWidth().height(1.dp).background(LocalTetherTokens.current.line))

@Composable
private fun ProviderCompactRow(
    entry: ProviderCliEntry,
    enabled: Boolean,
    onOpen: () -> Unit,
    onQuickAction: () -> Unit,
    showQuickAction: Boolean,
    quickActionEnabled: Boolean,
    showDivider: Boolean,
) {
    // Narrow window or large text: the badge goes under the name, which would otherwise get no width.
    val stacked = compactWidth() || LocalDensity.current.fontScale > 1.3f
    val summary = remember(entry, enabled) {
        if (entry.installed) {
            buildList {
                add(entry.detected.version?.let { "v${SafeText.line(it)}" } ?: tr("Installed"))
                if (entry.accounts.isNotEmpty()) add(accountCount(entry.accounts.size))
                if (entry.modelCount > 0) add(modelsSummary(entry.modelCount))
                if (!enabled && entry.id != "gemini") add(tr("Disabled"))
            }.joinToString(" · ")
        } else {
            tr("CLI ({binaryName}) not detected on host", "binaryName" to entry.binaryName)
        }
    }

    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Row(
            modifier = Modifier
                .weight(1f)
                .heightIn(min = if (stacked) 56.dp else 53.6.dp)
                .clickable(role = Role.Button, onClick = onOpen)
                .testTag(ProviderCliTags.row(entry.id))
                .padding(horizontal = if (stacked) 12.dp else 14.4.dp, vertical = if (stacked) 10.4.dp else 9.6.dp),
            verticalAlignment = if (stacked) Alignment.Top else Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ProviderTile(entry.id, modifier = Modifier.size(32.dp), shape = RoundedCornerShape(8.dp), markSize = 17.6.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(1.6.dp)) {
                    RowTitle(SafeText.line(entry.label), Modifier.testTag(ProviderCliTags.name(entry.id)))
                    RowSub(summary, wrap = stacked)
                }
                if (stacked) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        ProviderStatusBadge(entry, Modifier.weight(1f, fill = false))
                        Chevron()
                    }
                }
            }
            if (!stacked) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    ProviderStatusBadge(entry)
                    Chevron()
                }
            }
        }
        if (showQuickAction) {
            val running = entry.installJob.running
            val removing = running && entry.installJob.action == "remove"
            val label = if (entry.installed) tr("Update") else if (removing) tr("Removing…") else if (running) tr("Installing…") else tr("Install")
            ProviderKey(
                onClick = onQuickAction,
                enabled = quickActionEnabled,
                tone = if (entry.installed) KeyTone.Warn else KeyTone.Primary,
                label = label,
                icon = if (entry.installed) null else if (running) TetherIcons.Loader else TetherIcons.Download,
                spin = running,
                contentDescription = if (removing) null else quickActionName(entry.installed, running, SafeText.line(entry.label)),
                modifier = Modifier
                    .padding(end = 12.dp)
                    .testTag(if (entry.installed) ProviderCliTags.update(entry.id) else ProviderCliTags.install(entry.id)),
            )
        }
    }
    if (showDivider) Hairline()
}

internal enum class BadgeTone { Ok, OkStrong, Warn, Muted, Running, Error }

/** What a badge or a key paints: its wash, its line and its text. */
internal data class ToneColours(val wash: Color, val edge: Color, val text: Color)

/** `.badge*` (web a5258c3b): `--run` and `--wait`, mixed as the web mixes them. */
internal fun badgeColours(tone: BadgeTone, t: TetherTokens): ToneColours = when (tone) {
    BadgeTone.Ok -> ToneColours(t.css.run.copy(alpha = 0.11f), t.css.run.copy(alpha = 0.28f), t.css.run)
    BadgeTone.OkStrong -> ToneColours(t.css.runBg, t.css.run.copy(alpha = 0.40f), t.css.run)
    BadgeTone.Warn -> ToneColours(t.css.wait.copy(alpha = 0.15f), t.css.wait.copy(alpha = 0.38f), t.css.wait)
    BadgeTone.Muted -> ToneColours(t.graphiteRaised, t.line, t.muted)
    BadgeTone.Running -> ToneColours(t.css.accentSoft, t.accent.copy(alpha = 0.35f), t.accent)
    BadgeTone.Error -> ToneColours(t.danger.copy(alpha = 0.12f), t.danger.copy(alpha = 0.34f), t.danger)
}

@Composable
private fun ProviderBadge(text: String, tone: BadgeTone, icon: ImageVector? = null, spin: Boolean = false, modifier: Modifier = Modifier) {
    val t = LocalTetherTokens.current
    val (bg, edge, fg) = badgeColours(tone, t)
    val shape = RoundedCornerShape(999.dp)
    Row(
        modifier = modifier
            .clip(shape)
            .background(bg)
            .border(1.dp, edge, shape)
            .padding(horizontal = 9.dp, vertical = 3.88.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.8.dp),
    ) {
        if (icon != null) Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(12.dp).spinning(spin))
        Text(
            text,
            color = fg,
            style = settingsText(LocalTetherTypography.current.ui, 11.2f, 650, lineHeight = 1.3f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ProviderStatusBadge(entry: ProviderCliEntry, modifier: Modifier = Modifier) {
    val m = modifier.testTag(ProviderCliTags.badge(entry.id))
    when {
        entry.installJob.running -> ProviderBadge(
            when (entry.installJob.action) {
                "update" -> tr("Updating…")
                "remove" -> tr("Removing…")
                else -> tr("Installing…")
            },
            BadgeTone.Running,
            TetherIcons.Loader,
            spin = true,
            modifier = m,
        )
        // An unverified removal is not a failed one: the badge says what detection finds, the details say the rest.
        entry.installJob.phase == "failed" && !entry.installJob.unverified ->
            ProviderBadge(if (entry.installJob.action == "remove") tr("Removal failed") else tr("Install failed"), BadgeTone.Error, TetherIcons.TriangleAlert, modifier = m)
        // Gemini has no switch: it runs through a profile the operator adds. A newer version still shows first.
        needsSetup(entry) -> ProviderBadge(tr("Needs setup"), BadgeTone.Warn, TetherIcons.TriangleAlert, modifier = m)
        entry.updateStatus == "recently_updated" -> ProviderBadge(tr("Recently updated"), BadgeTone.OkStrong, TetherIcons.Sparkles, modifier = m)
        entry.updateStatus == "update_available" -> ProviderBadge(
            entry.latestVersion?.takeIf { it.isNotEmpty() }?.let { tr("Update v{line}", "line" to SafeText.line(it)) } ?: tr("Update available"),
            BadgeTone.Warn,
            TetherIcons.CircleArrowUp,
            modifier = m,
        )
        entry.updateStatus == "up_to_date" -> ProviderBadge(tr("Up to date"), BadgeTone.Ok, TetherIcons.Check, modifier = m)
        entry.updateStatus == "not_installed" -> ProviderBadge(tr("Not installed"), BadgeTone.Muted, TetherIcons.Download, modifier = m)
        else -> ProviderBadge(entry.detected.version?.let { "v${SafeText.line(it)}" } ?: tr("Installed"), BadgeTone.Ok, TetherIcons.CircleCheck, modifier = m)
    }
}

internal enum class KeyTone { Plain, Primary, Warn, Danger }

/** `.compactBtn` and its tones (web a5258c3b); [lit]: pressed or under a pointer. */
internal fun keyColours(tone: KeyTone, lit: Boolean, t: TetherTokens): ToneColours = when (tone) {
    KeyTone.Primary -> ToneColours(if (lit) lerp(t.accent, Color.White, 0.06f) else t.accent, t.accent, t.accentInk)
    KeyTone.Warn -> ToneColours(if (lit) t.css.waitBg else t.css.wait.copy(alpha = 0.14f), t.css.wait.copy(alpha = 0.45f), t.css.wait)
    KeyTone.Danger -> ToneColours(if (lit) t.graphiteRaised else t.graphite, t.line, t.danger)
    KeyTone.Plain -> ToneColours(if (lit) t.graphiteRaised else t.graphite, t.line, t.white)
}

/** `.compactBtn` and its tones: a flat 7.2dp key, 44dp on phones and 36dp from 768 (the touch area stays larger than the face). */
@Composable
internal fun ProviderKey(
    onClick: () -> Unit,
    label: String?,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    iconSize: Dp = 13.dp,
    tone: KeyTone = KeyTone.Plain,
    enabled: Boolean = true,
    spin: Boolean = false,
    contentDescription: String? = null,
) {
    val t = LocalTetherTokens.current
    val compact = compactWidth()
    val shape = RoundedCornerShape(7.2.dp)
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val hovered by source.collectIsHoveredAsState()
    val focused by source.collectIsFocusedAsState()
    val lit = enabled && (pressed || hovered)
    val (bg, edge, fg) = keyColours(tone, lit, t)
    Row(
        modifier = modifier
            .focusRing(focused, shape, t.accent)
            .alpha(if (enabled) 1f else 0.55f)
            .clip(shape)
            .background(bg)
            .border(1.dp, edge, shape)
            .clickable(source, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
            .then(if (contentDescription != null) Modifier.semantics { this.contentDescription = contentDescription } else Modifier)
            .sizeIn(minWidth = if (compact) 44.dp else 0.dp, minHeight = if (compact) 44.dp else 36.dp)
            .padding(horizontal = if (compact) 13.dp else 12.2.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.6.dp, Alignment.CenterHorizontally),
    ) {
        if (icon != null) Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(iconSize).spinning(spin))
        if (label != null) {
            Text(label, color = fg, style = settingsText(LocalTetherTypography.current.ui, 12.48f, 620), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** `.spin`: one turn a second, still under reduced motion. */
@Composable
private fun Modifier.spinning(on: Boolean): Modifier {
    if (!on || LocalReducedMotion.current) return this
    val angle by rememberInfiniteTransition(label = "spin").animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(1_000, easing = LinearEasing)),
        label = "spin",
    )
    return this.graphicsLayer { rotationZ = angle }
}

@Composable
internal fun InfoNote(text: String, modifier: Modifier = Modifier) = Text(
    text,
    color = LocalTetherTokens.current.muted,
    style = settingsText(LocalTetherTypography.current.ui, 12.16f, 400, lineHeight = 1.4f),
    modifier = modifier,
)

@Composable
internal fun ErrorNote(text: String, modifier: Modifier = Modifier) = Text(
    serverSentence(text),
    color = LocalTetherTokens.current.danger,
    style = settingsText(LocalTetherTypography.current.ui, 12.16f, 400, lineHeight = 1.4f),
    modifier = modifier.semantics { liveRegion = LiveRegionMode.Polite },
)

@Composable
private fun NoteRow(content: @Composable () -> Unit) = Box(
    Modifier.fillMaxWidth().heightIn(min = 49.6.dp).padding(horizontal = 14.4.dp, vertical = 11.2.dp),
    contentAlignment = Alignment.CenterStart,
) { content() }

/** A wrapping `space-between` pair: [end] sits on the right while [start] keeps [basis], else it goes under it. */
@Composable
private fun WrapPair(basis: Dp?, gap: Dp, modifier: Modifier = Modifier, start: @Composable () -> Unit, end: @Composable () -> Unit) {
    val scale = LocalDensity.current.fontScale
    Layout(contents = listOf(start, end), modifier = modifier.fillMaxWidth()) { (starts, ends), constraints ->
        val width = constraints.maxWidth
        val g = gap.roundToPx()
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val e = ends.firstOrNull()?.measure(loose)
        val want = basis?.let { (it * scale).roundToPx() } ?: starts.first().maxIntrinsicWidth(constraints.maxHeight)
        val beside = e != null && want + g + e.width <= width
        val s = starts.first().measure(loose.copy(maxWidth = if (beside) width - g - e.width else width))
        val h = if (e == null) s.height else if (beside) maxOf(s.height, e.height) else s.height + g + e.height
        layout(width, h) {
            s.placeRelative(0, if (beside) (h - s.height) / 2 else 0)
            if (e != null) if (beside) e.placeRelative(width - e.width, (h - e.height) / 2) else e.placeRelative(0, s.height + g)
        }
    }
}

/** `.kvRow`: a strong line with small print, and its keys. */
@Composable
private fun KvRow(copy: @Composable ColumnScope.() -> Unit, actions: @Composable () -> Unit) = Box(
    Modifier.fillMaxWidth().heightIn(min = 49.6.dp).padding(horizontal = 14.4.dp, vertical = 11.2.dp),
    contentAlignment = Alignment.CenterStart,
) {
    WrapPair(
        basis = 192.dp,
        gap = 12.dp,
        start = { Column(verticalArrangement = Arrangement.spacedBy(1.92.dp), content = copy) },
        end = { KeyRow { actions() } },
    )
}

@Composable
internal fun KeyRow(content: @Composable FlowRowScope.() -> Unit) = FlowRow(
    horizontalArrangement = Arrangement.spacedBy(7.2.dp),
    verticalArrangement = Arrangement.spacedBy(7.2.dp),
    itemVerticalAlignment = Alignment.CenterVertically,
    content = content,
)

@Composable
private fun KvTitle(text: String) =
    Text(text, color = LocalTetherTokens.current.white, style = settingsText(LocalTetherTypography.current.ui, 13.44f, 640))

@Composable
private fun KvSmall(text: String) =
    Text(text, color = LocalTetherTokens.current.muted, style = settingsText(LocalTetherTypography.current.ui, 11.84f, 400))

@Composable
private fun ProviderDetailView(
    entry: ProviderCliEntry,
    controller: ProviderCliController,
    serverSettings: ServerSettingsBinding,
    claudeAccounts: ClaudeAccountsBinding,
    accountHost: ClaudeAccountsHostScope?,
    onBackToList: () -> Unit,
    narrow: Boolean,
    opener: LoginLinkOpener,
    serverProtocol: Int?,
) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val clipboard = sensitiveClipboard(LocalClipboard.current)
    val scope = rememberCoroutineScope()
    val form = controller.formFor(entry)
    val label = SafeText.line(entry.label)
    val running = entry.installJob.running
    val removingNow = running && entry.installJob.action == "remove"
    val copy: (String) -> Unit = { text -> scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("Tether", text))) } }
    val nonClaudeAccounts = remember(entry.id, entry.accounts) {
        if (entry.id == "claude") entry.accounts.filter { it.authKind == "api-key" } else entry.accounts
    }

    val latestSettings by rememberUpdatedState(serverSettings)
    val engineCard = remember(entry.id) { EngineCard.entries.firstOrNull { it.id == entry.id } }
    val settingsView = serverSettings.settings
    val blocked = engineCard != null && settingsView != null &&
        settingsView.needsHome(engineCard) && engineCard.home?.let(settingsView::forced) != true

    ProvidersRoot(ProviderCliTags.detail(entry.id)) {
        // The phone's top bar carries Back; `.backBar` is hidden below 48rem only.
        if (!compactWidth()) {
            val shape = RoundedCornerShape(8.dp)
            Row(
                modifier = Modifier
                    .clip(shape)
                    .background(t.graphite)
                    .border(1.dp, t.line, shape)
                    .clickable(role = Role.Button, onClick = onBackToList)
                    .testTag(ProviderCliTags.Back)
                    .heightIn(min = 40.dp)
                    .padding(start = 7.4.dp, end = 11.4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.6.dp),
            ) {
                Icon(TetherIcons.ArrowLeft, contentDescription = null, tint = t.ink, modifier = Modifier.size(15.dp))
                Text(tr("Providers"), color = t.ink, style = settingsText(type.ui, 12.8f, 620))
            }
        }

        CompactCard {
            val identity: @Composable () -> Unit = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    ProviderTile(entry.id, modifier = Modifier.size(40.dp), shape = RoundedCornerShape(9.6.dp), markSize = 21.6.dp)
                    Column(verticalArrangement = Arrangement.spacedBy(2.4.dp)) {
                        Text(label, color = t.white, style = settingsText(type.ui, 16f, 700), modifier = Modifier.semantics { heading() })
                        KeyRow {
                            ProviderStatusBadge(entry)
                            if (entry.modelCount > 0) {
                                ProviderBadge(modelCount(entry.modelCount), BadgeTone.Muted)
                            }
                        }
                    }
                }
            }
            WrapPair(
                basis = null,
                gap = 13.6.dp,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.4.dp),
                start = identity,
                end = {
                    if (engineCard != null && settingsView != null) {
                        // The engine card's switch: a real switch, locked when the environment or a missing home forbids it.
                        val on = providerEnabled(entry, serverSettings)
                        val compact = compactWidth()
                        EngineCardToggle(
                            engineCard,
                            on,
                            !settingsView.forced(ServerSetting.HeadlessModes) && !blocked,
                            latestSettings,
                            (if (compact) Modifier.fillMaxWidth() else Modifier).testTag(ProviderCliTags.Enabled),
                            full = compact,
                            bareLabel = if (on) tr("Enabled") else tr("Disabled"),
                        )
                    }
                },
            )
        }

        if (needsSetup(entry)) {
            InfoNote(tr("Tether runs Gemini through a profile: add or switch one on under Custom profiles (command gemini --acp, with a home folder)."))
        }
        if (blocked && entry.id != "gemini") InfoNote(tr("Set a home directory first (Runtime & path settings)."))
        controller.error?.let { ErrorNote(SafeText.line(it)) }

        CompactGroupSection(
            title = tr("CLI & updates"),
            trailing = entry.lastCheckedAt?.let { tr("Checked {age}", "age" to formatRelativeAge(it, controller.now())) } ?: tr("Click Check to inspect latest version"),
        ) {
            KvRow(
                copy = {
                    KvTitle(
                        if (entry.installed) entry.detected.version?.let { "${entry.binaryName} v${SafeText.line(it)}" } ?: tr("{binaryName} (installed)", "binaryName" to entry.binaryName)
                        else tr("{binaryName} not found", "binaryName" to entry.binaryName),
                    )
                    KvSmall(
                        if (entry.installed) {
                            SafeText.line(listOfNotNull(detectionSourceCopy(entry.detected.source), entry.detected.binPath).joinToString(" · "))
                        } else {
                            tr("Install {label} directly on this host or run: {line}", "label" to label, "line" to SafeText.line(entry.installHint))
                        },
                    )
                },
            ) {
                val canStart = !running && controller.installRequests[entry.id] != true
                if (!entry.installed) {
                    ProviderKey(
                        onClick = { controller.installOrUpdate(entry.id, "install") },
                        enabled = canStart,
                        tone = KeyTone.Primary,
                        label = if (removingNow) tr("Removing…") else if (running) tr("Installing…") else tr("Install {label}", "label" to label),
                        icon = if (running) TetherIcons.Loader else TetherIcons.Download,
                        iconSize = 14.dp,
                        spin = running,
                        modifier = Modifier.testTag(ProviderCliTags.install(entry.id)),
                    )
                } else if (entry.updatable && !removingNow) {
                    ProviderKey(
                        onClick = { controller.installOrUpdate(entry.id, "update") },
                        enabled = canStart,
                        tone = KeyTone.Warn,
                        label = if (running) tr("Updating…") else tr("Update to v{line}", "line" to SafeText.line(entry.latestVersion.orEmpty())),
                        icon = if (running) TetherIcons.Loader else TetherIcons.CircleArrowUp,
                        iconSize = 14.dp,
                        spin = running,
                        modifier = Modifier.testTag(ProviderCliTags.update(entry.id)),
                    )
                }
                val checking = controller.checkingProvider == entry.id
                ProviderKey(
                    onClick = { controller.checkProvider(entry.id) },
                    enabled = !checking && !running,
                    label = if (checking) tr("Checking…") else tr("Check"),
                    icon = TetherIcons.RefreshCw,
                    spin = checking,
                )
            }
            if (entry.installed) {
                Hairline()
                KvRow(
                    copy = {
                        KvTitle(tr("Models"))
                        KvSmall(
                            if (entry.modelCount > 0) modelsAvailable(entry.modelCount)
                            else tr("Refreshes automatically every 6 hours and after updates"),
                        )
                    },
                ) {
                    ProviderKey(
                        onClick = { controller.refreshModels(entry.id) },
                        enabled = !controller.refreshingModels,
                        label = if (controller.refreshingModels) tr("Refreshing…") else tr("Refresh models"),
                        icon = TetherIcons.RefreshCw,
                        spin = controller.refreshingModels,
                    )
                }
            }
            entry.checkError?.let {
                Hairline()
                NoteRow { InfoNote(tr("Version check note: {note}", "note" to SafeText.line(it))) }
            }
            entry.installJob.reason?.takeIf { entry.installJob.action != "remove" }?.let {
                Hairline()
                NoteRow { ErrorNote(SafeText.line(it)) }
            }
            if (entry.installJob.output.isNotEmpty() && (running || entry.installJob.phase == "failed")) {
                Hairline()
                Text(
                    entry.installJob.output.joinToString("\n") { SafeText.terminal(it) },
                    color = t.ink,
                    style = settingsText(type.mono, 11.52f, 400, lineHeight = 1.45f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(t.graphiteRaised)
                        .heightIn(max = 176.dp)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 14.4.dp, vertical = 12.dp)
                        .testTag(ProviderCliTags.InstallOutput),
                )
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionHead(tr("Accounts")) {
                if (entry.id != "claude" || entry.supportsApiKey) {
                    ProviderKey(
                        onClick = {
                            form.adding = !form.adding
                            form.keyPick = null
                            form.subProvider = ""
                            form.apiKey = ""
                            form.authKind = if (entry.id != "claude" && entry.supportsOAuth) "oauth" else "api-key"
                            form.apiKeyVar = entry.defaultApiKeyVar.orEmpty()
                        },
                        label = if (entry.id == "claude") tr("Add API key account") else tr("Add account"),
                        icon = TetherIcons.UserPlus,
                        iconSize = 14.dp,
                        modifier = Modifier.testTag(ProviderCliTags.addAccount(entry.id)),
                    )
                }
            }

            controller.accountError?.let { ErrorNote(SafeText.line(it), Modifier.testTag(ProviderCliTags.AccountError)) }

            // Once per opening of an OpenCode or Pi page: each account's status says which services it has connected.
            LaunchedEffect(controller, entry.id) {
                if (connectsServices(entry.id) && entry.detected.found) {
                    entry.accounts.filter { it.authKind != "api-key" && accountSignInSafe(it.imported, serverProtocol) }
                        .forEach { controller.checkAccountStatus(entry.id, it.id) }
                }
            }

            // The dialog's own accounts controller (the one Accounts draws), so both show the same list.
            if (entry.id == "claude" && claudeAccounts.origin != null) accountHost?.Credentials()

            CompactCard {
                if (form.adding) {
                    AddAccountForm(entry, form, controller, copy)
                    Hairline()
                }
                if (nonClaudeAccounts.isEmpty()) {
                    if (entry.id != "claude" || !form.adding) {
                        NoteRow {
                            InfoNote(
                                if (entry.id == "claude") tr("No Claude API-key accounts configured. Your OAuth accounts appear above.")
                                else tr("No accounts configured yet. Add an account to sign in or attach an API key."),
                            )
                        }
                    }
                }
                nonClaudeAccounts.forEachIndexed { idx, account ->
                    ProviderAccountRow(
                        entry = entry,
                        account = account,
                        controller = controller,
                        form = form,
                        signInSafe = accountSignInSafe(account.imported, serverProtocol),
                        opener = opener,
                        onCopy = copy,
                    )
                    if (idx < nonClaudeAccounts.lastIndex) Hairline()
                }
            }
        }

        // Collapsible Runtime & path settings
        if (engineCard != null) {
            CompactCard {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 44.dp)
                        .clickable(role = Role.Button) { form.runtimeExpanded = !form.runtimeExpanded }
                        .semantics { stateDescription = if (form.runtimeExpanded) tr("Expanded") else tr("Collapsed") }
                        .testTag(ProviderCliTags.Runtime)
                        .padding(horizontal = 14.4.dp, vertical = 9.6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(tr("Runtime & path settings"), color = t.white, style = settingsText(type.ui, 13.44f, 650), modifier = Modifier.weight(1f))
                    Icon(
                        if (form.runtimeExpanded) TetherIcons.ChevronDown else TetherIcons.ChevronRight,
                        contentDescription = null,
                        tint = t.white,
                        modifier = Modifier.size(16.dp),
                    )
                }
                if (form.runtimeExpanded) {
                    Hairline()
                    EngineDetails(serverSettings, engineCard.id, narrow)
                }
            }
        }

        RemoveSection(entry, controller, label, copy)
    }
}

@Composable
private fun RemoveOutcome(id: String, label: String, job: ProviderCliInstallJob) {
    val text = removeOutcomeText(label, job) ?: return
    val m = Modifier.testTag(ProviderCliTags.removeOutcome(id))
    // Already in the app's language (or passed through [serverSentence]).
    if (job.phase == "failed") ErrorNote(text, m) else InfoNote(text, m.semantics { liveRegion = LiveRegionMode.Polite })
}

/** The end of a provider's page (web `removeSection`): the last outcome, the quiet Remove key and its panel. */
@Composable
private fun RemoveSection(entry: ProviderCliEntry, controller: ProviderCliController, label: String, onCopy: (String) -> Unit) {
    val job = entry.installJob
    val info = entry.remove
    val outcome = removeOutcomeText(label, job) != null
    if (info == null && !outcome) return
    val removingNow = job.running && job.action == "remove"
    val open = controller.removing == entry.id
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (outcome) RemoveOutcome(entry.id, label, job)
        if (info != null) {
            ProviderKey(
                onClick = { if (open) controller.closeRemoval() else controller.openRemoval(entry.id) },
                enabled = !job.running,
                label = if (removingNow) tr("Removing…") else tr("Remove"),
                icon = if (removingNow) TetherIcons.Loader else TetherIcons.Trash2,
                spin = removingNow,
                contentDescription = tr("Remove {label}", "label" to label),
                modifier = Modifier
                    .semantics { stateDescription = if (open) tr("Expanded") else tr("Collapsed") }
                    .testTag(ProviderCliTags.removeHarness(entry.id)),
            )
            if (open) RemovePanel(entry, info, controller, label, onCopy)
        }
    }
}

/** What goes, what stays and who is running; or, with no proof, where it is and how to remove it by hand. */
@Composable
private fun RemovePanel(entry: ProviderCliEntry, info: ProviderCliRemove, controller: ProviderCliController, label: String, onCopy: (String) -> Unit) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val reveal = remember { BringIntoViewRequester() }
    LaunchedEffect(Unit) { reveal.bringIntoView() }
    val location = SafeText.exact(info.location.orEmpty())
    val named = tr("Confirm removal of {label}", "label" to label)

    @Composable
    fun sentence(text: String) = Text(text, color = t.ink, style = settingsText(type.ui, 12.8f, 400, lineHeight = 1.4f))

    @Composable
    fun exact(text: String) = Text(SafeText.exact(text), color = t.ink, style = settingsText(type.mono, 11.52f, 400, lineHeight = 1.45f))

    CompactCard {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .bringIntoViewRequester(reveal)
                .semantics { contentDescription = named }
                .testTag(ProviderCliTags.removePanel(entry.id))
                .padding(horizontal = 14.4.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            when (info.kind) {
                ProviderCliRemove.BUNDLED -> sentence(tr("This copy comes with Tether and cannot be removed here."))
                ProviderCliRemove.MANUAL -> {
                    sentence(tr("Remove this copy the way you installed it. It is at {location}.", "location" to location))
                    info.blocker?.let {
                        sentence(tr("Tether does not remove this copy: it cannot confirm that {file} belongs to it, and this command may delete that file. Check it first.", "file" to SafeText.exact(it)))
                    }
                    info.command?.let {
                        exact(it)
                        CopyKey(tr("Copy command"), it, onCopy)
                    }
                }
                else -> {
                    val version = entry.detected.version?.let { "v${SafeText.line(it)}" }
                    sentence(tr("Remove {program} at {location}?", "program" to listOfNotNull(label, version).joinToString(" "), "location" to location))
                    info.files.forEach { exact(it) }
                    if (info.kind == ProviderCliRemove.NPM) info.command?.let { exact(it) }
                    sentence(tr("Your sign-ins, settings and chats stay."))
                    if (info.runningChats > 0) {
                        sentence(
                            trn(
                                info.runningChats,
                                "{n} chat with {label} is running. Removing it won’t stop the chat.",
                                "{n} chats with {label} are running. Removing it won’t stop them.",
                                "label" to label,
                            ),
                        )
                    }
                    sentence(tr("New turns may fail if they need this copy."))
                }
            }
            if (controller.removalChanged) ErrorNote(tr("This copy changed since it was shown, so nothing was removed. Check it again."))
            KeyRow {
                if (info.removable) {
                    ProviderKey(
                        onClick = { controller.remove(entry.id, info) },
                        enabled = !controller.checkingRemoval && !entry.installJob.running && controller.removeRequests[entry.id] != true,
                        tone = KeyTone.Danger,
                        label = tr("Remove {label}", "label" to label),
                        icon = TetherIcons.Trash2,
                        modifier = Modifier.testTag(ProviderCliTags.removeConfirm(entry.id)),
                    )
                }
                ProviderKey(
                    onClick = { controller.closeRemoval() },
                    label = if (info.removable) tr("Cancel") else tr("Close"),
                    modifier = Modifier.testTag(ProviderCliTags.removeClose(entry.id)),
                )
            }
        }
    }
}

@Composable
private fun AddAccountForm(entry: ProviderCliEntry, form: ProviderCliForm, controller: ProviderCliController, onCopy: (String) -> Unit) {
    val t = LocalTetherTokens.current
    val apiKey = form.authKind == "api-key"
    val services = connectsServices(entry.id)
    val pick = form.keyPick?.takeIf { apiKey && it.id == form.subProvider }
    val nameFocus = remember { FocusRequester() }
    val reveal = remember { BringIntoViewRequester() }
    LaunchedEffect(form.keyPick) {
        if (form.keyPick != null) {
            reveal.bringIntoView()
            runCatching { nameFocus.requestFocus() }
        }
    }
    Column(
        modifier = Modifier.fillMaxWidth().then(if (form.keyPick != null) Modifier.bringIntoViewRequester(reveal) else Modifier)
            .background(t.graphiteRaised).padding(horizontal = 14.4.dp, vertical = 13.6.dp),
        verticalArrangement = Arrangement.spacedBy(11.2.dp),
    ) {
        pick?.let { InfoNote(tr("This saves a new account for {service}. The account you started from is not changed.", "service" to SafeText.line(it.label))) }
        if (entry.id != "claude" && entry.supportsOAuth && entry.supportsApiKey) {
            val shape = RoundedCornerShape(8.dp)
            Row(Modifier.clip(shape).background(t.graphite).border(1.dp, t.line, shape).selectableGroup()) {
                val link = if (services) tr("Sign in with a link") else if (entry.oauthMode == "device") tr("Sign in (Device code)") else tr("Sign in (OAuth)")
                AuthTab(link, TetherIcons.LogIn, !apiKey) { form.authKind = "oauth" }
                AuthTab(tr("API key"), TetherIcons.KeyRound, apiKey) { form.authKind = "api-key" }
            }
        }
        val fields = buildList<@Composable () -> Unit> {
            add { ProviderInput(tr("Account name"), form.label, { form.label = it }, tr("e.g. Work {provider}", "provider" to SafeText.line(entry.label)), focus = nameFocus) }
            if (entry.subProviders.isNotEmpty() && (apiKey || !services)) {
                add {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        FieldLabel(tr("Integration"))
                        val keyed = entry.subProviders.filter { sp -> sp.key || entry.subProviders.none { it.key } }
                        val options = keyed.map { TetherSelectOption(it.id, SafeText.line(it.label)) }
                        TetherSelect(
                            options = if (form.subProvider.isEmpty()) listOf(TetherSelectOption("", tr("Choose a service"))) + options else options,
                            selectedValue = form.subProvider,
                            onSelect = { option ->
                                // Another service never keeps what was typed for the last one.
                                if (form.subProvider.isNotEmpty() && option.value != form.subProvider) {
                                    form.label = ""
                                    form.apiKey = ""
                                }
                                form.subProvider = option.value
                                form.apiKeyVar = entry.subProviders.firstOrNull { it.id == option.value }?.apiKeyVar.orEmpty()
                            },
                            modifier = Modifier.fillMaxWidth().testTag(ProviderCliTags.Integration),
                            contentDescription = tr("Integration"),
                        )
                    }
                }
            }
            if (apiKey) {
                add { ProviderInput(tr("Environment variable"), form.apiKeyVar, { form.apiKeyVar = it.uppercase() }, entry.defaultApiKeyVar ?: "API_KEY", readOnly = services) }
                add { ProviderInput(tr("API key"), form.apiKey, { form.apiKey = it }, tr("Paste API key…"), secret = true) }
            }
        }
        // `.formGrid`: as many 12rem columns as fit.
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val columns = ((maxWidth + 9.6.dp) / (192.dp * LocalDensity.current.fontScale + 9.6.dp)).toInt().coerceIn(1, fields.size)
            Column(verticalArrangement = Arrangement.spacedBy(9.6.dp)) {
                fields.chunked(columns).forEach { line ->
                    Row(horizontalArrangement = Arrangement.spacedBy(9.6.dp)) {
                        line.forEach { field -> Box(Modifier.weight(1f)) { field() } }
                        repeat(columns - line.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
        pick?.keyCommand?.let { command ->
            TerminalCommand(tr("Or add the key to {account} in a terminal on the Tether computer:", "account" to form.keyPickFrom), command, onCopy)
        }
        KeyRow {
            ProviderKey(
                onClick = {
                    controller.addAccount(
                        provider = entry.id,
                        label = form.label.trim(),
                        authKind = form.authKind,
                        apiKey = if (apiKey) form.apiKey.trim() else null,
                        apiKeyEnvVar = if (apiKey) form.apiKeyVar.trim().ifBlank { null } else null,
                        subProvider = form.subProvider.ifBlank { null },
                    ) {
                        form.adding = false
                        form.label = ""
                        form.apiKey = ""
                        form.keyPick = null
                    }
                },
                enabled = !controller.accountBusy && form.label.isNotBlank() && (!apiKey || (form.apiKey.isNotBlank() && (!services || form.subProvider.isNotEmpty()))),
                tone = KeyTone.Primary,
                label = if (controller.accountBusy) tr("Saving…") else if (apiKey) tr("Save account") else if (services) tr("Create & connect a service") else tr("Create & sign in"),
                icon = TetherIcons.Plus,
                iconSize = 14.dp,
            )
            ProviderKey(onClick = { form.adding = false; form.label = ""; form.apiKey = "" }, label = tr("Cancel"))
        }
    }
}

@Composable
private fun AuthTab(label: String, icon: ImageVector, on: Boolean, onClick: () -> Unit) {
    val t = LocalTetherTokens.current
    val fg = if (on) t.accent else t.muted
    Row(
        modifier = Modifier
            .background(if (on) t.css.accentSoft else Color.Transparent)
            .selectable(selected = on, role = Role.Tab, onClick = onClick)
            .heightIn(min = if (compactWidth()) 44.dp else 36.dp)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(13.dp))
        Text(label, color = fg, style = settingsText(LocalTetherTypography.current.ui, 12.48f, 620), maxLines = 1)
    }
}

/** `.loginBox`: the raised band under an account row (sign-out question, new key, sign-in). */
@Composable
private fun AccountBand(content: @Composable ColumnScope.() -> Unit) {
    Hairline()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(LocalTetherTokens.current.graphiteRaised)
            .padding(horizontal = 14.4.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.8.dp),
        content = content,
    )
}

/**
 * One account: its state, sign in, services, sign out, key and removal. Settings > Providers and Settings > Accounts
 * ([ProviderAccountAccessList]) draw this same row. [onKeyPick]: a key picked for a service, where the new-account form is elsewhere.
 */
@Composable
internal fun ProviderAccountRow(
    entry: ProviderCliEntry,
    account: ProviderCliAccount,
    controller: ProviderCliController,
    form: ProviderCliForm,
    signInSafe: Boolean,
    opener: LoginLinkOpener,
    onCopy: (String) -> Unit,
    onKeyPick: ((ProviderCliSubProvider) -> Unit)? = null,
) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val key = "${entry.id}:${account.id}"
    val status = controller.accountStatuses[key]
    val checking = controller.checkingAccountStatus[key] == true
    val login = controller.logins[key]
    val busy = controller.accountBusy
    val signingIn = loginActive(login?.status)
    val name = SafeText.line(accountLabelText(account.label))
    val apiKey = account.authKind == "api-key"
    val unverified = status?.unverified == true
    val liveLoggedIn = if (unverified) null else status?.loggedIn ?: account.loggedIn
    val multi = connectsServices(entry.id)
    val services = status?.services.takeIf { multi }
    // Sign out names a saved sign-in; a status that lists none leaves the provider's fixed list.
    val signOutChoices = services?.filter { it.saved } ?: entry.subProviders
    val unchecked = if (unverified) {
        val missing = if (status?.detail == "Pi CLI not installed") " " + tr("Pi is not installed on the Tether computer.") else ""
        tr("Could not check this account.") + missing
    } else null

    KvRow(
        copy = {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(7.2.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                KvTitle(name)
                if (account.imported) ProviderBadge(tr("Host"), BadgeTone.Muted) else if (apiKey) ProviderBadge(tr("API key"), BadgeTone.Muted)
                if (liveLoggedIn == true) ProviderBadge(tr("Connected"), BadgeTone.Ok, TetherIcons.Check)
                else if (liveLoggedIn == false) ProviderBadge(tr("Signed out"), BadgeTone.Muted)
            }
            KvSmall(
                SafeText.line(
                    when {
                        checking -> tr("Checking status…")
                        unchecked != null -> unchecked
                        services != null -> services.filter { it.connected }.map { serviceName(entry.id, it) }.let { names ->
                            if (names.isEmpty()) tr("No service connected yet") else tr("Connected: {services}", "services" to names.joinToString(", "))
                        }
                        !status?.detail.isNullOrBlank() -> status.detail.orEmpty()
                        account.hasApiKey -> "${account.apiKeyEnvVar ?: tr("API key")} (${account.apiKeyHint ?: "••••"})"
                        !account.email.isNullOrBlank() -> account.email.orEmpty()
                        else -> account.configDir
                    },
                ),
            )
        },
    ) {
        // While this account signs in, the sign-in box is the one thing to act on (web provider-account-row.tsx).
        if (signingIn) return@KvRow
        if (signInSafe && entry.supportsOAuth && !apiKey) {
            ProviderKey(
                onClick = { if (multi) controller.openConnect(form, account.id) else controller.startLogin(entry.id, account.id) },
                enabled = entry.installed,
                tone = KeyTone.Primary,
                label = if (multi) tr("Connect a service") else if (liveLoggedIn == true) tr("Re-sign in") else tr("Sign in"),
                icon = TetherIcons.LogIn,
                modifier = Modifier.testTag(ConnectTags.open(account.id)),
            )
        }
        if (apiKey) {
            ProviderKey(
                onClick = {
                    form.editingKeyAccountId = if (form.editingKeyAccountId == account.id) null else account.id
                    form.editingKey = ""
                },
                label = tr("Update key"),
                icon = TetherIcons.KeyRound,
            )
        }
        ProviderKey(onClick = { controller.checkAccountStatus(entry.id, account.id) }, label = tr("Check"), icon = TetherIcons.RefreshCw, spin = checking)
        if (signInSafe && liveLoggedIn == true && !apiKey && !(services != null && signOutChoices.isEmpty())) {
            ProviderKey(
                onClick = {
                    // Only a sign-in the list shows is picked first, so Confirm never sends a hidden one (web PROV r3 note 1).
                    form.signOutTarget = account.subProvider?.takeIf { sp -> signOutChoices.any { it.id == sp } } ?: signOutChoices.firstOrNull()?.id.orEmpty()
                    form.toggleConfirm(account.id, ProviderCliConfirm.Action.SignOut)
                },
                label = tr("Sign out"),
                icon = TetherIcons.LogOut,
                modifier = Modifier.testTag(ProviderCliTags.signOut(account.id)),
            )
        }
        if (account.managed) {
            ProviderKey(
                onClick = { form.toggleConfirm(account.id, ProviderCliConfirm.Action.Remove) },
                enabled = !busy,
                tone = KeyTone.Danger,
                label = null,
                icon = TetherIcons.Trash2,
                contentDescription = tr("Remove {name}", "name" to name),
                modifier = Modifier.testTag(ProviderCliTags.remove(account.id)),
            )
        }
    }

    if (multi && form.connecting == account.id) {
        ConnectServiceSheet(
            provider = entry.id,
            providerLabel = SafeText.line(entry.label),
            services = services ?: entry.subProviders,
            known = services != null,
            loading = checking,
            reason = status?.error ?: unchecked ?: status?.detail,
            onPick = { service, byKey ->
                if (byKey && onKeyPick != null) {
                    form.connecting = null
                    onKeyPick(service)
                } else {
                    controller.pickService(form, account.id, name, service, byKey)
                }
            },
            onSignOut = { service ->
                form.connecting = null
                form.signOutTarget = service.id
                if (form.confirming != ProviderCliConfirm(account.id, ProviderCliConfirm.Action.SignOut)) {
                    form.toggleConfirm(account.id, ProviderCliConfirm.Action.SignOut)
                }
            },
            onClose = { form.connecting = null },
        )
    }

    // Asked first, with the account and its folder named (web a5258c3b :1165-1212).
    val asked = form.confirming?.takeIf { it.accountId == account.id && !signingIn }?.action
    if (asked != null) {
        val remove = asked == ProviderCliConfirm.Action.Remove
        AccountBand {
            Text(
                buildAnnotatedString {
                    appendAccountQuestion(
                        remove,
                        name = { withStyle(SpanStyle(fontWeight = FontWeight(700))) { append(name) } },
                        provider = { append(SafeText.line(entry.label)) },
                        folder = { withStyle(SpanStyle(fontFamily = type.mono)) { append(SafeText.line(account.configDir).ifEmpty { tr("the host default") }) } },
                    )
                },
                color = t.ink,
                style = settingsText(type.ui, 12.48f, 400, lineHeight = 1.4f),
            )
            // Pi and OpenCode sign out of one named sign-in; the web asks which (PROV-125).
            // The sign-in to remove is the one on screen, never one put in its place by a newer status.
            val target = signOutChoices.firstOrNull { it.id == form.signOutTarget }
            val envVar = services?.firstOrNull { it.id == target?.id }?.envVar
            if (!remove && target != null && envVar != null) {
                InfoNote(tr("{variable} is also set for this account, so {service} keeps working after you sign out.", "variable" to SafeText.line(envVar), "service" to serviceName(entry.id, target)))
            }
            if (!remove && signOutChoices.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    FieldLabel(tr("Sign-in to remove"))
                    val targets = signOutChoices.map { TetherSelectOption(it.id, serviceName(entry.id, it)) }
                    val picked = targets.firstOrNull { it.value == form.signOutTarget }?.label
                    TetherSelect(
                        options = if (target == null) listOf(TetherSelectOption("", tr("Choose a service"))) + targets else targets,
                        selectedValue = target?.id.orEmpty(),
                        onSelect = { form.signOutTarget = it.value },
                        modifier = Modifier.fillMaxWidth().testTag(ProviderCliTags.signOutTarget(account.id)),
                        // The trigger's own value is not read out, so the picked sign-in rides in its name (as ClaudeAccountsSection's sync select).
                        contentDescription = if (picked != null) tr("Sign-in to remove: {picked}", "picked" to picked) else tr("Sign-in to remove"),
                    )
                }
            }
            KeyRow {
                ProviderKey(
                    onClick = {
                        form.closeConfirm()
                        if (remove) controller.removeAccount(entry.id, account.id) else controller.logoutAccount(entry.id, account.id, target?.id)
                    },
                    enabled = if (remove) !busy else !checking && (!(multi || signOutChoices.isNotEmpty()) || target != null),
                    tone = KeyTone.Danger,
                    label = if (remove) tr("Confirm removal") else tr("Confirm sign out"),
                    icon = if (remove) TetherIcons.Trash2 else TetherIcons.LogOut,
                    modifier = Modifier.testTag(if (remove) ProviderCliTags.ConfirmRemove else ProviderCliTags.ConfirmSignOut),
                )
                ProviderKey(onClick = { form.closeConfirm() }, label = tr("Cancel"))
            }
        }
    }

    // `.rowError`: under the account it is about.
    controller.rowErrors[key]?.let {
        ErrorNote(
            SafeText.line(it),
            Modifier.fillMaxWidth().padding(start = 14.4.dp, end = 14.4.dp, bottom = 9.6.dp).testTag(ProviderCliTags.rowError(account.id)),
        )
        // W125 PROV r4 (web renderAccountError): the terminal command the refusal ended with, on its own wrapping line with Copy.
        controller.rowCommands[key]?.let { command ->
            FlowRow(
                modifier = Modifier.fillMaxWidth().padding(start = 14.4.dp, end = 14.4.dp, bottom = 9.6.dp),
                horizontalArrangement = Arrangement.spacedBy(9.6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    SafeText.exact(command), // shown exactly as it will paste (no look-alike spaces)
                    color = t.ink,
                    style = settingsText(type.mono, 11.52f, 400, lineHeight = 1.45f),
                    modifier = Modifier.testTag(ProviderCliTags.rowCommand(account.id)),
                )
                CopyKey(tr("Copy command"), command, onCopy)
            }
        }
    }

    if (form.editingKeyAccountId == account.id) {
        AccountBand {
            SubmitRow(
                field = {
                    ProviderInput(tr("New API key for {name}", "name" to name), form.editingKey, { form.editingKey = it }, tr("Enter new API key…"), secret = true, showLabel = false)
                },
            ) {
                ProviderKey(
                    onClick = {
                        controller.updateAccountApiKey(entry.id, account.id, form.editingKey.trim()) {
                            form.editingKeyAccountId = null
                            form.editingKey = ""
                        }
                    },
                    enabled = !busy && form.editingKey.isNotBlank(),
                    tone = KeyTone.Primary,
                    label = tr("Save key"),
                )
                ProviderKey(
                    onClick = {
                        form.editingKeyAccountId = null
                        form.editingKey = ""
                    },
                    label = tr("Cancel"),
                )
            }
        }
    }

    if (login != null && login.status != "idle") {
        AccountBand { LoginSteps(entry.id, entry.label, account.id, login, controller, form, opener, onCopy) }
    }
}

@Composable
internal fun LoginSteps(
    provider: String,
    providerLabel: String,
    accountId: String,
    login: ProviderCliLoginState,
    controller: ProviderCliController,
    form: ProviderCliForm,
    opener: LoginLinkOpener,
    onCopy: (String) -> Unit,
) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val multi = connectsServices(provider)
    val touch = Modifier.heightIn(min = 48.dp)
    val service = controller.loginServices["${provider}:${accountId}"].takeIf { multi }
    val open = login.status != "error" && login.status != "success"
    if (service != null) {
        Text(
            tr("Sign {provider} in to {service}", "provider" to SafeText.line(providerLabel), "service" to serviceName(provider, service, false)),
            color = t.ink,
            style = settingsText(type.ui, 13.44f, 650),
            modifier = Modifier.semantics { heading() },
        )
        if (login.status != "success") serviceNotes(provider, SafeText.line(providerLabel), service.id).forEach { InfoNote(it) }
    }
    if (login.status == "pending-url") {
        Row(
            modifier = Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(TetherIcons.Loader, contentDescription = null, tint = t.muted, modifier = Modifier.size(13.dp).spinning(true))
            InfoNote(LOGIN_STARTING)
        }
    }
    // The instruction first, then the code, then the link: on a phone the reader leaves this screen with the link.
    if (open && login.detail != null) {
        InfoNote(
            SafeText.line(signInLine(login)),
            Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
    }
    login.userCode?.takeIf { open }?.let { code ->
        val shape = RoundedCornerShape(8.dp)
        FlowRow(
            modifier = Modifier.clip(shape).background(t.graphite).border(1.dp, t.line, shape).padding(horizontal = 13.dp, vertical = 8.2.dp),
            horizontalArrangement = Arrangement.spacedBy(9.6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            Text(SafeText.line(code), color = t.white, style = settingsText(type.mono, 16f, 700, trackingEm = 0.08f))
            CopyKey(tr("Copy code"), code, onCopy, touch)
        }
    }
    // The repo's link rule (ClaudeLoginLink): only what a browser opens, its host drawn.
    val url = login.url.takeIf { open }
    val link = remember(url) { url?.let(ClaudeLoginLink::parse) }
    var unopened by remember(url) { mutableStateOf(false) }
    if (url != null && link == null) ErrorNote(ClaudeAccountsCopy.LINK_REFUSED)
    if (open) {
        KeyRow {
            if (url != null && link != null) {
                ProviderKey(
                    onClick = { unopened = !opener.open(link) },
                    tone = KeyTone.Primary,
                    label = tr("Open sign-in link"),
                    icon = TetherIcons.ExternalLink,
                    modifier = touch.testTag(ProviderCliTags.OpenLink),
                )
                if (link.web) {
                    Text(
                        buildAnnotatedString {
                            appendLinkHost { withStyle(SpanStyle(fontWeight = FontWeight(700))) { append(link.shownHost) } }
                        },
                        color = t.ink,
                        style = settingsText(type.ui, 12.48f, 400),
                        modifier = Modifier.testTag(ProviderCliTags.LinkHost),
                    )
                }
                CopyKey(tr("Copy link"), url, onCopy, touch)
            }
            ProviderKey(
                onClick = { controller.cancelLogin(provider, accountId) },
                label = tr("Cancel"),
                icon = TetherIcons.X,
                modifier = touch.testTag(ProviderCliTags.CancelLogin),
            )
        }
    }
    if (unopened && link != null) ErrorNote(if (link.web) ClaudeAccountsCopy.LINK_UNOPENED else ClaudeAccountsCopy.LINK_UNOPENED_APP)
    if (login.status == "awaiting-code") {
        val code = form.codes[accountId].orEmpty()
        SubmitRow(
            field = {
                ProviderInput(
                    tr("Authorization code"),
                    code,
                    { form.codes[accountId] = it },
                    if (multi) tr("Paste the code or address…") else tr("Paste authorization code…"),
                    autoCorrect = false,
                    showLabel = false,
                )
            },
        ) {
            ProviderKey(
                onClick = { controller.submitLoginCode(provider, accountId, code.trim()) },
                enabled = code.isNotBlank(),
                tone = KeyTone.Primary,
                label = tr("Submit code"),
                modifier = touch,
            )
        }
    }
    if (login.status == "success") {
        Row(
            modifier = Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(TetherIcons.Check, contentDescription = null, tint = t.css.run, modifier = Modifier.size(13.dp))
            Text(tr("Signed in successfully."), color = t.css.run, style = settingsText(type.ui, 12.16f, 400, lineHeight = 1.4f))
        }
    }
    login.error?.let { ErrorNote(SafeText.line(it)) }
    login.command?.let { TerminalCommand(null, it, onCopy, touch) }
    if (service != null && login.status == "error") {
        KeyRow {
            ProviderKey(
                onClick = { controller.cancelLogin(provider, accountId) { controller.openConnect(form, accountId) } },
                label = tr("Choose another service"),
                modifier = touch.testTag(ProviderCliTags.ChooseAnother),
            )
        }
    }
    val command = service?.linkCommand
    if (command != null && login.command == null && login.status != "success") {
        TerminalCommand(tr("Or run this in a terminal on the Tether computer"), command, onCopy, touch)
    }
}

/** A command to paste on the host, shown exactly as it will paste. */
@Composable
private fun TerminalCommand(title: String?, command: String, onCopy: (String) -> Unit, keyModifier: Modifier = Modifier) {
    title?.let { InfoNote(it) }
    Text(SafeText.exact(command), color = LocalTetherTokens.current.ink, style = settingsText(LocalTetherTypography.current.mono, 11.52f, 400, lineHeight = 1.45f))
    KeyRow { CopyKey(tr("Copy command"), command, onCopy, keyModifier) }
}

/** Says tr("Copied") for a moment, as the web's copy keys do. */
@Composable
internal fun CopyKey(label: String, text: String, onCopy: (String) -> Unit, modifier: Modifier = Modifier) {
    var copied by remember(text) { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(1_500)
            copied = false
        }
    }
    ProviderKey(
        onClick = {
            onCopy(text)
            copied = true
        },
        label = if (copied) tr("Copied") else label,
        modifier = modifier,
        icon = TetherIcons.Copy,
    )
}

/** `.codeSubmitRow`: the field takes what the keys leave, and its own line when that is under 12rem. */
@Composable
private fun SubmitRow(field: @Composable () -> Unit, keys: @Composable FlowRowScope.() -> Unit) = FlowRow(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.spacedBy(7.2.dp),
    verticalArrangement = Arrangement.spacedBy(7.2.dp),
    itemVerticalAlignment = Alignment.CenterVertically,
) {
    Box(Modifier.weight(1f).widthIn(min = 192.dp)) { field() }
    keys()
}

@Composable
private fun SectionHead(title: String, trailing: @Composable () -> Unit) = Box(Modifier.padding(horizontal = 2.4.dp)) {
    WrapPair(
        basis = null,
        gap = 8.dp,
        start = {
            Text(
                title,
                color = LocalTetherTokens.current.white,
                style = settingsText(LocalTetherTypography.current.ui, 13.12f, 680, trackingEm = -0.01f),
                modifier = Modifier.semantics { heading() },
            )
        },
        end = trailing,
    )
}

@Composable
private fun CompactGroupSection(
    title: String,
    trailing: String? = null,
    content: @Composable () -> Unit,
) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionHead(title) { if (trailing != null) Text(trailing, color = t.muted, style = settingsText(type.ui, 11.84f, 400)) }
        CompactCard(content)
    }
}

@Composable
internal fun CompactCard(content: @Composable () -> Unit) {
    val t = LocalTetherTokens.current
    val shape = RoundedCornerShape(12.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(t.graphite)
            .border(1.dp, t.line, shape)
            .padding(1.dp),
    ) {
        content()
    }
}

@Composable
private fun UtilityNavRow(
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    showDivider: Boolean,
) {
    val compact = compactWidth()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = if (compact) 56.dp else 53.6.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = if (compact) 12.dp else 14.4.dp, vertical = if (compact) 10.4.dp else 9.6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.6.dp)) {
            RowTitle(title)
            RowSub(subtitle, wrap = compact || LocalDensity.current.fontScale > 1.3f)
        }
        Chevron()
    }
    if (showDivider) Hairline()
}

@Composable
private fun ProviderSearchField(value: String, onValueChange: (String) -> Unit, modifier: Modifier = Modifier) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val shape = RoundedCornerShape(8.dp)
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    Row(
        modifier = modifier
            .focusRing(focused, shape, t.accent, offset = 1.dp)
            .heightIn(min = if (compactWidth()) 44.dp else 40.dp)
            .clip(shape)
            .background(t.graphite)
            .border(1.dp, t.line, shape)
            .padding(start = 11.2.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.4.dp),
    ) {
        Icon(TetherIcons.Search, contentDescription = null, tint = t.muted, modifier = Modifier.size(14.dp))
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) Text(tr("Search providers"), color = t.muted, style = settingsText(type.ui, 13.44f, 400), maxLines = 1)
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = settingsText(type.ui, 13.44f, 400).copy(color = t.ink),
                cursorBrush = SolidColor(t.accent),
                interactionSource = source,
                modifier = Modifier.fillMaxWidth().semantics { contentDescription = tr("Search providers") },
            )
        }
    }
}

@Composable
private fun FieldLabel(text: String) =
    Text(text, color = LocalTetherTokens.current.muted, style = settingsText(LocalTetherTypography.current.ui, 11.52f, 650))

@Composable
private fun ProviderInput(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    secret: Boolean = false,
    autoCorrect: Boolean = true,
    showLabel: Boolean = true,
    readOnly: Boolean = false,
    focus: FocusRequester? = null,
) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val shape = RoundedCornerShape(7.2.dp)
    val compact = compactWidth()
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    // `.input`'s `font: inherit` comes after `.mono`, so every field is in the UI face.
    val style = settingsText(type.ui, if (compact) 16f else 13.6f, 400)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (showLabel) FieldLabel(label)
        Box(
            modifier = Modifier
                .focusRing(focused, shape, t.accent)
                .fillMaxWidth()
                .heightIn(min = if (compact) 44.dp else 40.dp)
                .clip(shape)
                .background(t.graphite)
                .border(1.dp, t.line, shape)
                .padding(horizontal = 11.4.dp, vertical = 7.4.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            if (value.isEmpty()) Text(placeholder, color = t.muted, style = style, maxLines = 1, overflow = TextOverflow.Ellipsis)
            // A secret is a password field to the keyboard and to services, with no copy or cut (ta-coik.5).
            NoCopyScope(secret) { guard ->
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    readOnly = readOnly,
                    singleLine = true,
                    visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
                    keyboardOptions = when {
                        secret -> KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false)
                        !autoCorrect -> KeyboardOptions(autoCorrectEnabled = false)
                        else -> KeyboardOptions.Default
                    },
                    textStyle = style.copy(color = t.ink),
                    cursorBrush = SolidColor(t.accent),
                    interactionSource = source,
                    modifier = guard.fillMaxWidth().then(if (focus != null) Modifier.focusRequester(focus) else Modifier).semantics {
                        contentDescription = label
                        if (secret) password()
                    },
                )
            }
        }
    }
}

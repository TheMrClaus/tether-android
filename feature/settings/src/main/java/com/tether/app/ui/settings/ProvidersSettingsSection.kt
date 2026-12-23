package com.tether.app.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tether.app.client.EngineCard
import com.tether.app.client.ProviderCliAccount
import com.tether.app.client.ProviderCliEntry
import com.tether.app.client.ProviderCliLoginState
import com.tether.app.client.ServerSettingsPatch
import com.tether.app.ui.components.KeyClasses
import com.tether.app.ui.components.TetherKey
import com.tether.app.ui.icons.ProviderTile
import com.tether.app.ui.icons.TetherIcons
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.theme.LocalTetherTypography

internal const val LOGIN_STARTING = "Starting sign-in flow…"

object ProviderCliTags {
    const val List = "providers-settings-list"
    const val Search = "providers-search"
    const val Retry = "providers-retry"
    const val CheckAll = "providers-check-all"
    const val UpdateAll = "providers-update-all"
    const val RefreshModels = "providers-refresh-models"
    fun row(id: String) = "provider-row:$id"
    fun badge(id: String) = "provider-badge:$id"
    fun detail(id: String) = "provider-detail:$id"
    fun install(id: String) = "provider-install:$id"
    fun update(id: String) = "provider-update:$id"
    fun addAccount(id: String) = "provider-add-account:$id"
}

private fun formatRelativeAge(ts: Long?): String {
    if (ts == null) return "Not yet"
    val diffSec = ((System.currentTimeMillis() - ts) / 1000L).coerceAtLeast(0L)
    if (diffSec < 60L) return "just now"
    val mins = diffSec / 60L
    if (mins < 60L) return "${mins}m ago"
    val hrs = mins / 60L
    if (hrs < 24L) return "${hrs}h ago"
    return "${hrs / 24L}d ago"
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
) {
    val controller = binding.controller
    if (controller == null) {
        SettingsSection(
            title = "Providers",
            caption = AnnotatedString("Sign in to a server to manage installed CLIs, updates, and provider accounts."),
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
                onBackToList = onBackToList,
                narrow = narrow,
            )
            return
        }
    }

    ProvidersListView(
        controller = controller,
        onSelectProvider = onSelectProvider,
        onSelectUtility = onSelectUtility,
        narrow = narrow,
    )
}

@Composable
private fun ProvidersListView(
    controller: ProviderCliController,
    onSelectProvider: (String) -> Unit,
    onSelectUtility: (String) -> Unit,
    narrow: Boolean,
) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    var query by remember { mutableStateOf("") }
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

    val horizontalPad = if (narrow) 16.dp else 24.dp

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalPad, vertical = 18.dp)
            .testTag(ProviderCliTags.List),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Providers", color = t.white, style = settingsText(type.ui, 18f, 700, trackingEm = -0.02f))
            val refreshHint = overview?.lastModelRefreshAt?.let { " · Last refresh ${formatRelativeAge(it)}" }.orEmpty()
            Text(
                "Manage installed CLIs, updates, and accounts. Models auto-refresh every 6 hours$refreshHint.",
                color = t.muted,
                style = settingsText(type.ui, 12.5f, 400, lineHeight = 1.45f),
            )
        }

        // Compact search input
        CompactSearchField(
            value = query,
            onValueChange = { query = it },
            placeholder = "Search providers",
            modifier = Modifier.fillMaxWidth().testTag(ProviderCliTags.Search),
        )

        // Compact action row (Update all, Check updates, Refresh models)
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (updatableCount > 0) {
                TetherKey(
                    onClick = { controller.updateAll() },
                    enabled = !controller.updatingAll && !anyRunning,
                    classes = KeyClasses.ButtonPrimary,
                    label = "Update all ($updatableCount)",
                    icon = TetherIcons.ArrowUp,
                    modifier = Modifier.testTag(ProviderCliTags.UpdateAll),
                )
            }
            TetherKey(
                onClick = { controller.checkAll() },
                enabled = !controller.checkingAll,
                classes = KeyClasses.ButtonSecondary,
                label = if (controller.checkingAll) "Checking…" else "Check updates",
                icon = TetherIcons.RefreshCw,
                modifier = Modifier.testTag(ProviderCliTags.CheckAll),
            )
            TetherKey(
                onClick = { controller.refreshModels(null) },
                enabled = !controller.refreshingModels,
                classes = KeyClasses.ButtonSecondary,
                label = if (controller.refreshingModels) "Refreshing…" else "Refresh models",
                icon = TetherIcons.RefreshCw,
                modifier = Modifier.testTag(ProviderCliTags.RefreshModels),
            )
        }

        controller.error?.let { err ->
            Text(err, color = t.danger, style = settingsText(type.ui, 12.5f, 500))
        }

        if (controller.loading && overview == null) {
            Text("Detecting installed CLIs…", color = t.muted, style = settingsText(type.ui, 13f, 400))
            return
        }

        if (overview == null) {
            // Nothing was read: no "0 of 0 detected", only the error above and a way to ask again.
            TetherKey(
                onClick = { controller.load(false) },
                classes = KeyClasses.ButtonSecondary,
                label = "Retry",
                icon = TetherIcons.RefreshCw,
                modifier = Modifier.testTag(ProviderCliTags.Retry),
            )
            AdvancedLinks(onSelectUtility)
            return
        }

        // Installed group
        CompactGroupSection(
            title = "Installed",
            trailing = "${installed.size} of ${providers.size} detected",
        ) {
            if (installed.isEmpty()) {
                Box(Modifier.fillMaxWidth().padding(14.dp)) {
                    Text(
                        if (needle.isNotEmpty()) "No installed providers match \"${query.trim()}\"."
                        else "No provider CLIs detected yet. Install one below.",
                        color = t.muted,
                        style = settingsText(type.ui, 12.5f, 400),
                    )
                }
            } else {
                installed.forEachIndexed { idx, entry ->
                    ProviderCompactRow(
                        entry = entry,
                        onOpen = { onSelectProvider(entry.id) },
                        onQuickAction = if (entry.updatable && !entry.installJob.running) {
                            { controller.installOrUpdate(entry.id, "update") }
                        } else null,
                        quickActionLabel = if (entry.updatable) "Update" else null,
                        showDivider = idx < installed.lastIndex,
                    )
                }
            }
        }

        // Available to install group
        if (availableToInstall.isNotEmpty()) {
            CompactGroupSection(
                title = "Available to install",
                trailing = "Tap Install to set up on host",
            ) {
                availableToInstall.forEachIndexed { idx, entry ->
                    ProviderCompactRow(
                        entry = entry,
                        onOpen = { onSelectProvider(entry.id) },
                        onQuickAction = if (!entry.installJob.running) {
                            { controller.installOrUpdate(entry.id, "install") }
                        } else null,
                        quickActionLabel = if (entry.installJob.running) "Installing…" else "Install",
                        showDivider = idx < availableToInstall.lastIndex,
                    )
                }
            }
        }

        AdvancedLinks(onSelectUtility)
    }
}

@Composable
private fun AdvancedLinks(onSelectUtility: (String) -> Unit) {
    CompactGroupSection(title = "Advanced configuration") {
        UtilityNavRow(
            title = "Custom profiles & ACP agents",
            subtitle = "Alternate homes, commands, env overrides, and models",
            onClick = { onSelectUtility(RuntimeDeskEntities.CustomProfiles) },
            showDivider = true,
        )
        UtilityNavRow(
            title = "Host config",
            subtitle = "Share existing CLI configuration from this host",
            onClick = { onSelectUtility(RuntimeDeskEntities.HostConfig) },
            showDivider = true,
        )
        UtilityNavRow(
            title = "Claude CLI version pinning",
            subtitle = "Choose Auto, Bundled, or a specific Claude binary",
            onClick = { onSelectUtility(RuntimeDeskEntities.ClaudeCli) },
            showDivider = false,
        )
    }
}

@Composable
private fun ProviderCompactRow(
    entry: ProviderCliEntry,
    onOpen: () -> Unit,
    onQuickAction: (() -> Unit)?,
    quickActionLabel: String?,
    showDivider: Boolean,
) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val summary = remember(entry) {
        if (entry.installed) {
            buildList {
                add(entry.detected.version?.let { "v$it" } ?: "Installed")
                if (entry.accounts.isNotEmpty()) {
                    add("${entry.accounts.size} ${if (entry.accounts.size == 1) "account" else "accounts"}")
                }
                if (entry.modelCount > 0) add("${entry.modelCount} models")
                if (!entry.enabled && entry.id != "gemini") add("Disabled")
            }.joinToString(" · ")
        } else {
            "CLI (${entry.binaryName}) not detected"
        }
    }

    Column(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .clickable(role = Role.Button, onClick = onOpen)
                .padding(horizontal = 12.dp, vertical = 8.dp)
                .testTag(ProviderCliTags.row(entry.id)),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            ProviderTile(entry.id, modifier = Modifier.size(30.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    entry.label,
                    color = t.white,
                    style = settingsText(type.ui, 14f, 650),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    summary,
                    color = t.muted,
                    style = settingsText(type.ui, 12f, 400),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            ProviderStatusBadge(entry)
            if (onQuickAction != null && quickActionLabel != null) {
                TetherKey(
                    onClick = onQuickAction,
                    classes = if (entry.installed) KeyClasses.ButtonSecondary else KeyClasses.ButtonPrimary,
                    label = quickActionLabel,
                    modifier = Modifier.testTag(
                        if (entry.installed) ProviderCliTags.update(entry.id) else ProviderCliTags.install(entry.id),
                    ),
                )
            }
            Icon(
                TetherIcons.ChevronRight,
                contentDescription = null,
                tint = t.muted,
                modifier = Modifier.size(16.dp),
            )
        }
        if (showDivider) Box(Modifier.fillMaxWidth().height(1.dp).background(t.line))
    }
}

@Composable
private fun ProviderStatusBadge(entry: ProviderCliEntry) {
    val t = LocalTetherTokens.current
    val (bg, borderColor, fg, icon, text) = when {
        entry.installJob.running -> BadgeStyle(
            t.accent.copy(alpha = 0.14f),
            t.accent.copy(alpha = 0.35f),
            t.accent,
            TetherIcons.Loader,
            if (entry.installJob.action == "update") "Updating…" else "Installing…",
        )
        entry.installJob.phase == "failed" -> BadgeStyle(
            t.dangerWash,
            t.danger.copy(alpha = 0.35f),
            t.danger,
            TetherIcons.X,
            "Failed",
        )
        entry.updateStatus == "recently_updated" -> BadgeStyle(
            t.running.copy(alpha = 0.16f),
            t.running.copy(alpha = 0.42f),
            t.running,
            TetherIcons.Sparkles,
            "Recently updated",
        )
        entry.updateStatus == "update_available" -> BadgeStyle(
            t.amberWash,
            t.warning.copy(alpha = 0.42f),
            t.warning,
            TetherIcons.ArrowUp,
            entry.latestVersion?.let { "v$it" } ?: "Update",
        )
        entry.updateStatus == "up_to_date" -> BadgeStyle(
            t.running.copy(alpha = 0.11f),
            t.running.copy(alpha = 0.30f),
            t.running,
            TetherIcons.Check,
            "Up to date",
        )
        entry.updateStatus == "not_installed" -> BadgeStyle(
            t.graphiteRaised,
            t.line,
            t.muted,
            TetherIcons.Download,
            "Not installed",
        )
        else -> BadgeStyle(
            t.running.copy(alpha = 0.11f),
            t.running.copy(alpha = 0.30f),
            t.running,
            TetherIcons.Check,
            entry.detected.version?.let { "v$it" } ?: "Installed",
        )
    }

    val shape = RoundedCornerShape(999.dp)
    Row(
        modifier = Modifier
            .clip(shape)
            .background(bg)
            .border(1.dp, borderColor, shape)
            .padding(horizontal = 8.dp, vertical = 3.dp)
            .testTag(ProviderCliTags.badge(entry.id)),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(12.dp))
        Text(text, color = fg, style = settingsText(LocalTetherTypography.current.ui, 11f, 650), maxLines = 1)
    }
}

private data class BadgeStyle(
    val bg: Color,
    val border: Color,
    val fg: Color,
    val icon: ImageVector,
    val text: String,
)

@Composable
private fun ProviderDetailView(
    entry: ProviderCliEntry,
    controller: ProviderCliController,
    serverSettings: ServerSettingsBinding,
    claudeAccounts: ClaudeAccountsBinding,
    onBackToList: () -> Unit,
    narrow: Boolean,
) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val uriHandler = LocalUriHandler.current
    val clipboard = LocalClipboardManager.current
    val horizontalPad = if (narrow) 16.dp else 24.dp

    var addingAccount by remember(entry.id) { mutableStateOf(false) }
    var newLabel by remember(entry.id) { mutableStateOf("") }
    var newAuthKind by remember(entry.id) {
        mutableStateOf(if (entry.id == "claude") "api-key" else if (entry.supportsOAuth) "oauth" else "api-key")
    }
    var newApiKey by remember(entry.id) { mutableStateOf("") }
    var newApiKeyVar by remember(entry.id) { mutableStateOf(entry.defaultApiKeyVar.orEmpty()) }
    var newSubProvider by remember(entry.id) { mutableStateOf(entry.subProviders.firstOrNull()?.id.orEmpty()) }
    var runtimeExpanded by remember(entry.id) { mutableStateOf(false) }
    var editingKeyAccountId by remember(entry.id) { mutableStateOf<String?>(null) }
    var editingKeyValue by remember(entry.id) { mutableStateOf("") }

    val nonClaudeAccounts = remember(entry.id, entry.accounts) {
        if (entry.id == "claude") entry.accounts.filter { it.authKind == "api-key" } else entry.accounts
    }

    val engineCard = remember(entry.id) { EngineCard.entries.firstOrNull { it.id == entry.id } }
    val settingsView = serverSettings.settings
    val engineEnabled = remember(settingsView, engineCard) {
        engineCard != null && settingsView != null && engineCard.id in settingsView.headlessModes
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalPad, vertical = 16.dp)
            .testTag(ProviderCliTags.detail(entry.id)),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // Back button on tablet/wide layout (phone already has top bar Back chevron)
        if (!narrow) {
            TetherKey(
                onClick = onBackToList,
                classes = KeyClasses.ButtonSecondary,
                label = "Providers",
                icon = TetherIcons.ChevronLeft,
            )
        }

        // Identity header card
        CompactCard {
            Row(
                modifier = Modifier.fillMaxWidth().padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                ProviderTile(entry.id, modifier = Modifier.size(38.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(entry.label, color = t.white, style = settingsText(type.ui, 16f, 700))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        ProviderStatusBadge(entry)
                        if (entry.modelCount > 0) {
                            Text(
                                "${entry.modelCount} ${if (entry.modelCount == 1) "model" else "models"}",
                                color = t.muted,
                                style = settingsText(type.ui, 11.5f, 600),
                            )
                        }
                    }
                }
                if (engineCard != null && settingsView != null) {
                    TetherKey(
                        onClick = {
                            serverSettings.send(ServerSettingsPatch.headlessMode(settingsView, engineCard))
                        },
                        classes = if (engineEnabled) KeyClasses.ButtonPrimary else KeyClasses.ButtonSecondary,
                        label = if (engineEnabled) "Enabled" else "Disabled",
                    )
                }
            }
        }

        controller.error?.let { err ->
            Text(err, color = t.danger, style = settingsText(type.ui, 12.5f, 500))
        }

        // CLI & Updates section
        CompactGroupSection(
            title = "CLI & updates",
            trailing = entry.lastCheckedAt?.let { "Checked ${formatRelativeAge(it)}" } ?: "Auto-detected",
        ) {
            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    if (entry.installed) "${entry.binaryName} ${entry.detected.version?.let { "v$it" } ?: "(installed)"}"
                    else "${entry.binaryName} not found",
                    color = t.white,
                    style = settingsText(type.ui, 14f, 650),
                )
                Text(
                    if (entry.installed) {
                        listOfNotNull(entry.detected.source, entry.detected.binPath).joinToString(" · ")
                    } else {
                        "Install ${entry.label} on the host or run: ${entry.installHint}"
                    },
                    color = t.muted,
                    style = settingsText(type.mono, 11.5f, 400, lineHeight = 1.45f),
                )

                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (!entry.installed) {
                        TetherKey(
                            onClick = { controller.installOrUpdate(entry.id, "install") },
                            enabled = !entry.installJob.running,
                            classes = KeyClasses.ButtonPrimary,
                            label = if (entry.installJob.running) "Installing…" else "Install ${entry.label}",
                            icon = TetherIcons.Download,
                            modifier = Modifier.testTag(ProviderCliTags.install(entry.id)),
                        )
                    } else if (entry.updatable) {
                        TetherKey(
                            onClick = { controller.installOrUpdate(entry.id, "update") },
                            enabled = !entry.installJob.running,
                            classes = KeyClasses.ButtonPrimary,
                            label = if (entry.installJob.running) "Updating…" else "Update to v${entry.latestVersion}",
                            icon = TetherIcons.ArrowUp,
                            modifier = Modifier.testTag(ProviderCliTags.update(entry.id)),
                        )
                    }
                    TetherKey(
                        onClick = { controller.checkProvider(entry.id) },
                        enabled = controller.checkingProvider != entry.id && !entry.installJob.running,
                        classes = KeyClasses.ButtonSecondary,
                        label = if (controller.checkingProvider == entry.id) "Checking…" else "Check",
                        icon = TetherIcons.RefreshCw,
                    )
                    if (entry.installed) {
                        TetherKey(
                            onClick = { controller.refreshModels(entry.id) },
                            enabled = !controller.refreshingModels,
                            classes = KeyClasses.ButtonSecondary,
                            label = if (controller.refreshingModels) "Refreshing…" else "Refresh models",
                            icon = TetherIcons.RefreshCw,
                        )
                    }
                }

                entry.installJob.reason?.let { reason ->
                    Text(reason, color = t.danger, style = settingsText(type.ui, 12f, 500))
                }
                if (entry.installJob.output.isNotEmpty() && (entry.installJob.running || entry.installJob.phase == "failed")) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(t.graphiteRaised)
                            .border(1.dp, t.line, RoundedCornerShape(8.dp))
                            .padding(10.dp),
                    ) {
                        Text(
                            entry.installJob.output.takeLast(12).joinToString("\n"),
                            color = t.ink,
                            style = settingsText(type.mono, 11f, 400, lineHeight = 1.4f),
                        )
                    }
                }
            }
        }

        // Accounts section
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Accounts", color = t.white, style = settingsText(type.ui, 13.5f, 700))
            if (entry.id != "claude" || entry.supportsApiKey) {
                TetherKey(
                    onClick = { addingAccount = !addingAccount },
                    classes = KeyClasses.ButtonSecondary,
                    label = if (entry.id == "claude") "Add API key" else "Add account",
                    icon = TetherIcons.Plus,
                    modifier = Modifier.testTag(ProviderCliTags.addAccount(entry.id)),
                )
            }
        }

        if (entry.id == "claude" && claudeAccounts.origin != null) {
            ClaudeAccountsHost(claudeAccounts, narrow)
        }

        CompactCard {
            if (addingAccount) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(t.graphiteRaised)
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (entry.id != "claude" && entry.supportsOAuth && entry.supportsApiKey) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TetherKey(
                                onClick = { newAuthKind = "oauth" },
                                classes = if (newAuthKind == "oauth") KeyClasses.ButtonPrimary else KeyClasses.ButtonSecondary,
                                label = if (entry.oauthMode == "device") "Device code" else "OAuth sign-in",
                                icon = TetherIcons.LogIn,
                            )
                            TetherKey(
                                onClick = { newAuthKind = "api-key" },
                                classes = if (newAuthKind == "api-key") KeyClasses.ButtonPrimary else KeyClasses.ButtonSecondary,
                                label = "API key",
                                icon = TetherIcons.KeyRound,
                            )
                        }
                    }

                    CompactLabeledInput(
                        label = "Account name",
                        value = newLabel,
                        onValueChange = { newLabel = it },
                        placeholder = "e.g. Work ${entry.label}",
                    )

                    if (entry.subProviders.isNotEmpty()) {
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            entry.subProviders.forEach { sp ->
                                TetherKey(
                                    onClick = {
                                        newSubProvider = sp.id
                                        sp.apiKeyVar?.takeIf { it.isNotBlank() }?.let { newApiKeyVar = it }
                                    },
                                    classes = if (newSubProvider == sp.id) KeyClasses.ButtonPrimary else KeyClasses.ButtonSecondary,
                                    label = sp.label,
                                )
                            }
                        }
                    }

                    if (newAuthKind == "api-key") {
                        CompactLabeledInput(
                            label = "Environment variable",
                            value = newApiKeyVar,
                            onValueChange = { newApiKeyVar = it.uppercase() },
                            placeholder = entry.defaultApiKeyVar ?: "API_KEY",
                            mono = true,
                        )
                        CompactLabeledInput(
                            label = "API key",
                            value = newApiKey,
                            onValueChange = { newApiKey = it },
                            placeholder = "Paste API key…",
                            mono = true,
                            secret = true,
                        )
                    }

                    controller.accountError?.let { err ->
                        Text(err, color = t.danger, style = settingsText(type.ui, 12f, 500))
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TetherKey(
                            onClick = {
                                controller.addAccount(
                                    provider = entry.id,
                                    label = newLabel.trim(),
                                    authKind = newAuthKind,
                                    apiKey = if (newAuthKind == "api-key") newApiKey.trim() else null,
                                    apiKeyEnvVar = if (newAuthKind == "api-key") newApiKeyVar.trim().ifBlank { null } else null,
                                    subProvider = newSubProvider.ifBlank { null },
                                ) {
                                    addingAccount = false
                                    newLabel = ""
                                    newApiKey = ""
                                }
                            },
                            enabled = !controller.accountBusy && newLabel.isNotBlank() && (newAuthKind != "api-key" || newApiKey.isNotBlank()),
                            classes = KeyClasses.ButtonPrimary,
                            label = if (controller.accountBusy) "Saving…" else if (newAuthKind == "oauth") "Create & sign in" else "Save account",
                        )
                        TetherKey(
                            onClick = { addingAccount = false },
                            classes = KeyClasses.ButtonSecondary,
                            label = "Cancel",
                        )
                    }
                }
                Box(Modifier.fillMaxWidth().height(1.dp).background(t.line))
            }

            if (nonClaudeAccounts.isEmpty()) {
                Box(Modifier.fillMaxWidth().padding(14.dp)) {
                    Text(
                        if (entry.id == "claude") "No Claude API-key accounts configured."
                        else "No accounts configured yet. Tap Add account to sign in or attach an API key.",
                        color = t.muted,
                        style = settingsText(type.ui, 12.5f, 400),
                    )
                }
            } else {
                nonClaudeAccounts.forEachIndexed { idx, account ->
                    val key = "${entry.id}:${account.id}"
                    ProviderAccountItem(
                        entry = entry,
                        account = account,
                        status = controller.accountStatuses[key],
                        checking = controller.checkingAccountStatus[key] == true,
                        login = controller.logins[key],
                        editingKey = editingKeyAccountId == account.id,
                        editingKeyValue = editingKeyValue,
                        onEditKeyValue = { editingKeyValue = it },
                        onToggleEditKey = {
                            editingKeyAccountId = if (editingKeyAccountId == account.id) null else account.id
                            editingKeyValue = ""
                        },
                        onSaveKey = {
                            controller.updateAccountApiKey(entry.id, account.id, editingKeyValue.trim()) {
                                editingKeyAccountId = null
                                editingKeyValue = ""
                            }
                        },
                        onCheck = { controller.checkAccountStatus(entry.id, account.id) },
                        onSignIn = { controller.startLogin(entry.id, account.id, account.subProvider ?: entry.subProviders.firstOrNull()?.id) },
                        onSubmitCode = { code -> controller.submitLoginCode(entry.id, account.id, code) },
                        onCancelLogin = { controller.cancelLogin(entry.id, account.id) },
                        onLogout = { controller.logoutAccount(entry.id, account.id) },
                        onRemove = { controller.removeAccount(entry.id, account.id) },
                        onOpenUrl = { url -> runCatching { uriHandler.openUri(url) } },
                        onCopy = { text -> clipboard.setText(AnnotatedString(text)) },
                        showDivider = idx < nonClaudeAccounts.lastIndex,
                    )
                }
            }
        }

        // Collapsible Runtime & path settings
        if (engineCard != null) {
            CompactCard {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clickable { runtimeExpanded = !runtimeExpanded }
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Runtime & path settings", color = t.white, style = settingsText(type.ui, 13.5f, 650))
                    Icon(
                        if (runtimeExpanded) TetherIcons.ChevronDown else TetherIcons.ChevronRight,
                        contentDescription = null,
                        tint = t.muted,
                        modifier = Modifier.size(16.dp),
                    )
                }
                if (runtimeExpanded) {
                    Box(Modifier.fillMaxWidth().height(1.dp).background(t.line))
                    EngineDetails(serverSettings, engineCard.id, narrow)
                }
            }
        }
    }
}

@Composable
private fun ProviderAccountItem(
    entry: ProviderCliEntry,
    account: ProviderCliAccount,
    status: com.tether.app.client.ProviderCliAccountStatus?,
    checking: Boolean,
    login: ProviderCliLoginState?,
    editingKey: Boolean,
    editingKeyValue: String,
    onEditKeyValue: (String) -> Unit,
    onToggleEditKey: () -> Unit,
    onSaveKey: () -> Unit,
    onCheck: () -> Unit,
    onSignIn: () -> Unit,
    onSubmitCode: (String) -> Unit,
    onCancelLogin: () -> Unit,
    onLogout: () -> Unit,
    onRemove: () -> Unit,
    onOpenUrl: (String) -> Unit,
    onCopy: (String) -> Unit,
    showDivider: Boolean,
) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    var codeInput by remember(account.id, login?.status) { mutableStateOf("") }
    val liveLoggedIn = status?.loggedIn ?: account.loggedIn

    Column(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(account.label, color = t.white, style = settingsText(type.ui, 14f, 650))
                    val subtitle = when {
                        checking -> "Checking status…"
                        !status?.detail.isNullOrBlank() -> status.detail.orEmpty()
                        account.hasApiKey -> "${account.apiKeyEnvVar ?: "API key"} (${account.apiKeyHint ?: "••••"})"
                        !account.email.isNullOrBlank() -> account.email.orEmpty()
                        else -> account.configDir
                    }
                    Text(subtitle, color = t.muted, style = settingsText(type.ui, 12f, 400), maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                if (liveLoggedIn == true) {
                    Text("Connected", color = t.running, style = settingsText(type.ui, 11.5f, 650))
                } else if (liveLoggedIn == false) {
                    Text("Signed out", color = t.muted, style = settingsText(type.ui, 11.5f, 600))
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (entry.supportsOAuth && account.authKind != "api-key") {
                    TetherKey(
                        onClick = onSignIn,
                        enabled = entry.installed,
                        classes = KeyClasses.ButtonPrimary,
                        label = if (liveLoggedIn == true) "Re-sign in" else "Sign in",
                        icon = TetherIcons.LogIn,
                    )
                }
                if (account.authKind == "api-key") {
                    TetherKey(
                        onClick = onToggleEditKey,
                        classes = KeyClasses.ButtonSecondary,
                        label = "Update key",
                        icon = TetherIcons.KeyRound,
                    )
                }
                TetherKey(
                    onClick = onCheck,
                    classes = KeyClasses.ButtonSecondary,
                    label = "Check",
                    icon = TetherIcons.RefreshCw,
                )
                if (liveLoggedIn == true && account.authKind != "api-key") {
                    TetherKey(
                        onClick = onLogout,
                        classes = KeyClasses.ButtonSecondary,
                        label = "Sign out",
                        icon = TetherIcons.LogOut,
                    )
                }
                if (account.managed) {
                    TetherKey(
                        onClick = onRemove,
                        classes = KeyClasses.ButtonSecondary,
                        label = "Remove",
                        icon = TetherIcons.Trash2,
                    )
                }
            }

            if (editingKey) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    CompactLabeledInput(
                        label = "New API key",
                        value = editingKeyValue,
                        onValueChange = onEditKeyValue,
                        placeholder = "Paste API key…",
                        mono = true,
                        secret = true,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TetherKey(onClick = onSaveKey, enabled = editingKeyValue.isNotBlank(), classes = KeyClasses.ButtonPrimary, label = "Save key")
                        TetherKey(onClick = onToggleEditKey, classes = KeyClasses.ButtonSecondary, label = "Cancel")
                    }
                }
            }

            if (login != null && login.status != "idle") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(t.graphiteRaised)
                        .border(1.dp, t.line, RoundedCornerShape(8.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (login.status == "pending-url") Text(LOGIN_STARTING, color = t.muted, style = settingsText(type.ui, 12f, 400))
                    login.detail?.let { Text(it, color = t.muted, style = settingsText(type.ui, 12f, 400)) }
                    login.url?.let { url ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TetherKey(onClick = { onOpenUrl(url) }, classes = KeyClasses.ButtonPrimary, label = "Open sign-in link", icon = TetherIcons.ExternalLink)
                            TetherKey(onClick = { onCopy(url) }, classes = KeyClasses.ButtonSecondary, label = "Copy link", icon = TetherIcons.Copy)
                            TetherKey(onClick = onCancelLogin, classes = KeyClasses.ButtonSecondary, label = "Cancel", icon = TetherIcons.X)
                        }
                    }
                    login.userCode?.let { code ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(code, color = t.white, style = settingsText(type.mono, 16f, 700))
                            TetherKey(onClick = { onCopy(code) }, classes = KeyClasses.ButtonSecondary, label = "Copy code", icon = TetherIcons.Copy)
                        }
                    }
                    if (login.status == "awaiting-code") {
                        CompactLabeledInput(
                            label = "Authorization code",
                            value = codeInput,
                            onValueChange = { codeInput = it },
                            placeholder = "Paste authorization code…",
                            mono = true,
                        )
                        TetherKey(
                            onClick = {
                                onSubmitCode(codeInput.trim())
                                codeInput = ""
                            },
                            enabled = codeInput.isNotBlank(),
                            classes = KeyClasses.ButtonPrimary,
                            label = "Submit code",
                        )
                    }
                    if (login.status == "success") {
                        Text("Signed in successfully.", color = t.running, style = settingsText(type.ui, 12.5f, 600))
                    }
                    login.error?.let { err ->
                        Text(err, color = t.danger, style = settingsText(type.ui, 12f, 500))
                    }
                }
            }
        }
        if (showDivider) Box(Modifier.fillMaxWidth().height(1.dp).background(t.line))
    }
}

@Composable
private fun CompactGroupSection(
    title: String,
    trailing: String? = null,
    content: @Composable () -> Unit,
) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(title, color = t.white, style = settingsText(type.ui, 13f, 700))
            if (trailing != null) {
                Text(trailing, color = t.muted, style = settingsText(type.ui, 11.5f, 500))
            }
        }
        CompactCard(content)
    }
}

@Composable
private fun CompactCard(content: @Composable () -> Unit) {
    val t = LocalTetherTokens.current
    val shape = RoundedCornerShape(12.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(t.graphite)
            .border(1.dp, t.line, shape),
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
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    Column(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
                .clickable(role = Role.Button, onClick = onClick)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, color = t.white, style = settingsText(type.ui, 13.5f, 650))
                Text(subtitle, color = t.muted, style = settingsText(type.ui, 12f, 400), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Icon(TetherIcons.ChevronRight, contentDescription = null, tint = t.muted, modifier = Modifier.size(16.dp))
        }
        if (showDivider) Box(Modifier.fillMaxWidth().height(1.dp).background(t.line))
    }
}

@Composable
private fun CompactSearchField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val shape = RoundedCornerShape(10.dp)
    Row(
        modifier = modifier
            .heightIn(min = 44.dp)
            .clip(shape)
            .background(t.graphiteRaised)
            .border(1.dp, t.line, shape)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(TetherIcons.Search, contentDescription = null, tint = t.muted, modifier = Modifier.size(16.dp))
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) {
                Text(placeholder, color = t.muted, style = settingsText(type.ui, 14f, 400))
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = settingsText(type.ui, 14f, 400).copy(color = t.ink),
                cursorBrush = SolidColor(t.accent),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun CompactLabeledInput(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    mono: Boolean = false,
    secret: Boolean = false,
) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val shape = RoundedCornerShape(8.dp)
    val family = if (mono) type.mono else type.ui
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, color = t.muted, style = settingsText(type.ui, 11.5f, 650))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 44.dp)
                .clip(shape)
                .background(t.graphite)
                .border(1.dp, t.line, shape)
                .padding(horizontal = 10.dp, vertical = 10.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            if (value.isEmpty()) {
                Text(placeholder, color = t.muted, style = settingsText(family, 13.5f, 400))
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
                textStyle = settingsText(family, 13.5f, 400).copy(color = t.ink),
                cursorBrush = SolidColor(t.accent),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

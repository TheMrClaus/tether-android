package com.tether.app.ui.settings

import android.content.ClipData
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tether.app.client.ProviderCliEntry
import com.tether.app.client.TetherClient
import com.tether.app.protocol.i18n.tr
import com.tether.app.ui.components.KeyClasses
import com.tether.app.ui.components.TetherKey
import com.tether.app.ui.text.SafeText
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

/**
 * W149 (tth-ls5d): "who is signed in to this program, and sign in": Settings > Accounts, and any place next to a signed-out
 * account (web provider-account-access.tsx). The rows are Settings > Providers' own. Claude's sign-ins are not here.
 */
internal object AccountAccessTags {
    fun access(provider: String) = "account-access-$provider"
    fun choose(provider: String) = "account-choose-$provider"
    const val Chooser = "account-program-chooser"
    const val Retry = "account-access-retry"
    const val OpenProviders = "account-access-open-providers"
}

/** Signed in as soon as one account is; null when nothing is known. */
internal fun providerSignedIn(entry: ProviderCliEntry): Boolean? = when {
    entry.accounts.any { it.loggedIn == true } -> true
    entry.accounts.isNotEmpty() && entry.accounts.all { it.loggedIn == false } -> false
    else -> null
}

/**
 * The accounts of one program, [accountId] first (with [only], just that one). "default" names the program's host account.
 * [visible]: false for a page kept composed but not shown.
 */
@Composable
internal fun ProviderAccountAccessList(
    binding: ProviderCliBinding,
    provider: String,
    label: String,
    narrow: Boolean,
    accountId: String? = null,
    only: Boolean = false,
    visible: Boolean = true,
    onOpenProvider: (() -> Unit)? = null,
    onSignedIn: ((accountId: String) -> Unit)? = null,
) {
    val controller = binding.controller ?: return
    // A sign-in is only polled while a page that shows it is started.
    LifecycleStartEffect(controller) {
        controller.setVisible(true)
        onStopOrDispose { controller.setVisible(false) }
    }
    val signedIn by rememberUpdatedState(onSignedIn)
    LaunchedEffect(controller, provider) {
        snapshotFlow { controller.logins.filter { it.key.startsWith("$provider:") && it.value.status == "success" }.keys.toSet() }
            .distinctUntilChanged().drop(1)
            .collect { done -> done.forEach { signedIn?.invoke(it.removePrefix("$provider:")) } }
    }
    val overview = controller.overview
    val entry = overview?.providers?.firstOrNull { it.id == provider }
    val installed = entry?.installed == true
    val first = if (accountId == "default") "$provider-host-default" else accountId

    // Once per opening: OpenCode and Pi say which services are connected, and an account the overview knows nothing about is asked.
    LaunchedEffect(controller, provider, installed) {
        if (installed && visible) {
            entry?.accounts.orEmpty()
                .filter { it.authKind != "api-key" && (!only || it.id == first) && accountSignInSafe(it.imported, binding.serverProtocol) }
                .filter { connectsServices(provider) || it.loggedIn == null }
                .forEach { controller.checkAccountStatus(provider, it.id) }
        }
    }

    val clipboard = sensitiveClipboard(LocalClipboard.current)
    val scope = rememberCoroutineScope()
    val copy: (String) -> Unit = { text -> scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("Tether", text))) } }

    SettingsSection(
        tr("Access"),
        AnnotatedString(tr("Sign-in state, account actions, and keys for this program.")),
        narrow,
        Modifier.testTag(AccountAccessTags.access(provider)),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (overview == null) {
                OverviewMissing(controller)
                return@Column
            }
            val accounts = entry?.accounts.orEmpty().filter { !only || it.id == first }.sortedByDescending { it.id == first }
            if (entry != null && accounts.isNotEmpty()) {
                val form = controller.accessForm(entry)
                CompactCard {
                    accounts.forEachIndexed { index, account ->
                        ProviderAccountRow(
                            entry = entry,
                            account = account,
                            controller = controller,
                            form = form,
                            signInSafe = accountSignInSafe(account.imported, binding.serverProtocol),
                            opener = binding.opener,
                            onCopy = copy,
                            // A key makes an account of its own: its form is on the program's page.
                            onKeyPick = onOpenProvider?.let { open ->
                                { service ->
                                    controller.pickService(controller.formFor(entry), account.id, SafeText.line(account.label), service, true)
                                    open()
                                }
                            },
                        )
                        if (index < accounts.lastIndex) Hairline()
                    }
                }
            }
            controller.accountError?.let { ErrorNote(SafeText.line(it)) }
            val name = SafeText.line(entry?.label ?: label)
            val note = when {
                !installed -> tr("{program} is not installed on this computer. Install it under Providers, then sign in here.", "program" to name)
                entry?.supportsOAuth != true -> tr("{program} has no sign-in. It uses an API key: add an account with your key under Providers.", "program" to name)
                accounts.isEmpty() -> tr("No {program} account yet. Add one under Providers, then sign in here.", "program" to name)
                else -> null
            }
            if (note != null || onOpenProvider != null) {
                InfoNote(note ?: tr("To use another {program} account, add it under Providers.", "program" to name))
                if (onOpenProvider != null) {
                    TetherKey(
                        onClick = onOpenProvider,
                        classes = KeyClasses.ButtonSecondary,
                        label = if (!installed) tr("Open Providers") else tr("Add an account"),
                        modifier = Modifier.testTag(AccountAccessTags.OpenProviders),
                    )
                }
            }
        }
    }
}

@Composable
private fun OverviewMissing(controller: ProviderCliController) {
    val error = controller.error
    if (controller.loading || error == null) {
        InfoNote(tr("Loading accounts…"), Modifier.semantics { liveRegion = LiveRegionMode.Polite })
    } else {
        ErrorNote(SafeText.line(error))
        TetherKey(
            onClick = { controller.load() },
            classes = KeyClasses.ButtonSecondary,
            label = tr("Retry"),
            modifier = Modifier.testTag(AccountAccessTags.Retry),
        )
    }
}

/** "Connect accounts": choose the program, then sign in on its page. [claudeEntity]: Claude's first account, when it has one. */
@Composable
internal fun ProgramChooser(
    binding: ProviderCliBinding,
    claudeEntity: String?,
    narrow: Boolean,
    onChoose: (entity: String) -> Unit,
    onOpenProviders: () -> Unit,
) {
    val controller = binding.controller ?: return
    val overview = controller.overview
    SettingsSection(
        tr("Choose a program"),
        AnnotatedString(tr("Every program installed on this computer. Choose one, then sign in.")),
        narrow,
        Modifier.testTag(AccountAccessTags.Chooser),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (overview == null) {
                OverviewMissing(controller)
                return@Column
            }
            overview.providers.filter { it.installed && (it.id != "claude" || claudeEntity != null) }.forEach { entry ->
                val name = SafeText.line(entry.label)
                val signedIn = if (entry.id == "claude") null else providerSignedIn(entry)
                val signsIn = entry.id != "claude" && entry.supportsOAuth && signedIn != true
                SettingsRow(
                    kind = RowKind.Server,
                    narrow = narrow,
                    text = { modifier ->
                        val state = when {
                            signedIn != null -> if (signedIn) tr("Connected") else tr("Signed out")
                            entry.id != "claude" && !entry.supportsOAuth -> tr("API key")
                            else -> tr("Sign-in and accounts")
                        }
                        SettingsRowText(name, AnnotatedString(state), modifier)
                    },
                    control = { controlModifier ->
                    val spoken = if (signsIn) tr("Sign in to {program}", "program" to name) else tr("Open {program}", "program" to name)
                    TetherKey(
                        onClick = {
                            onChoose(if (entry.id == "claude") claudeEntity!! else RuntimeDeskEntities.account(accountEntityProvider(entry.id), "default"))
                        },
                        classes = KeyClasses.ButtonSecondary,
                        label = if (signsIn) tr("Sign in") else tr("Open", ctx = "program"),
                        modifier = controlModifier.testTag(AccountAccessTags.choose(entry.id)).semantics { contentDescription = spoken },
                    )
                    },
                )
            }
            InfoNote(tr("Not in this list? Install the program under Providers."))
            TetherKey(onClick = onOpenProviders, classes = KeyClasses.ButtonSecondary, label = tr("Open Providers"))
        }
    }
}

/** A Claude profile with no account of its own in Tether. */
@Composable
internal fun ClaudeProfileWithoutSignIn(narrow: Boolean, onConnect: () -> Unit) {
    SettingsSection(tr("Access"), null, narrow) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            InfoNote(tr("This profile has no account of its own in Tether. Add or sign in to a Claude account under Connect accounts."))
            TetherKey(onClick = onConnect, classes = KeyClasses.ButtonSecondary, label = tr("Connect accounts"))
        }
    }
}

/**
 * "Sign in to <provider>, <account>" for a place outside Settings (a chat's banner, W149 A2): that one account's row, with the
 * link, the code and Sign out, on the controller Settings uses. [provider] and [accountId] as the event's `signIn` names them.
 * Not for Claude. Call it from a composable of its own (a sheet or dialog), never inside the chat screen's body.
 */
@Composable
fun ProviderSignIn(
    client: TetherClient,
    provider: String,
    accountId: String,
    narrow: Boolean,
    onSignedIn: () -> Unit = {},
    onOpenProvider: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val opener = remember(context) { LoginLinkOpener.browser(context) }
    val vm = androidx.lifecycle.viewmodel.compose.viewModel(key = PROVIDER_CLI_VIEW_MODEL_KEY) {
        ProviderCliViewModel(client.providerCli, GitHubConnectionViewModel.identityOf(client), GitHubConnectionViewModel.identitiesOf(client))
    }
    val protocol by client.serverProtocolVersion.collectAsStateWithLifecycle()
    val controller = vm.controller
    LaunchedEffect(controller) { controller.load() }
    ProviderAccountAccessList(
        binding = ProviderCliBinding(controller, opener, protocol),
        provider = provider,
        label = provider,
        narrow = narrow,
        accountId = accountId,
        only = true,
        onOpenProvider = onOpenProvider,
        onSignedIn = { onSignedIn() },
    )
}

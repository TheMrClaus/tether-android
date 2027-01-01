package com.tether.app.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tether.app.client.ConnectionState
import com.tether.app.client.ProvidersList
import com.tether.app.client.ServerSettingsView
import com.tether.app.client.TetherClient
import com.tether.app.client.serverOrigin
import com.tether.app.protocol.i18n.tr
import com.tether.app.ui.components.CssBorder
import com.tether.app.ui.components.KeyClasses
import com.tether.app.ui.components.TetherKey
import com.tether.app.ui.components.TetherLayoutClass
import com.tether.app.ui.components.cssSurface
import com.tether.app.ui.components.currentLayoutClass
import com.tether.app.ui.icons.TetherIcons
import com.tether.app.ui.prefs.TetherPreferences
import com.tether.app.ui.prefs.UiPrefs
import com.tether.app.ui.components.windowWidthDp
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.theme.LocalTetherTypography
import com.tether.app.protocol.ClientMessage
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.JsonObject
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Test tags of the dialog's parts. */
object SettingsDialogTags {
    const val Dialog = "settings-dialog"
    const val Tabs = "settings-tabs"
    const val Body = "settings-body"
    const val RestartBanner = "settings-restart-banner"
    const val Save = "settings-save"
    const val Cancel = "settings-cancel"
    const val Close = "settings-close"
    fun tab(tab: SettingsTab) = "settings-tab-${tab.id}"
    fun panel(tab: SettingsTab) = "settings-panel-${tab.id}"
}

/** Tags of the shared parts in SettingsKit.kt. */
internal object SettingsTags {
    const val TipBubble = "settings-tip-bubble"
    const val EnvLock = "settings-env-lock"
    const val StatusTag = "settings-status-tag"
}

/**
 * The open dialog's own state: the tab on show and General's Save draft. Both survive a rotation;
 * neither outlives the dialog (a fresh open starts on General from the stored preferences, as the
 * web's `onClose` resets both). [draft] is null until the stored preferences have been read once.
 */
@Stable
class SettingsDialogState(
    tab: SettingsTab = SettingsTab.General,
    draft: GeneralDraft? = null,
    route: RuntimeDeskRoute = RuntimeDeskRoute.fromLegacyTab(tab),
) {
    var route by mutableStateOf(route)
    var draft by mutableStateOf(draft)

    /** Compatibility boundary for callers that still open a former tab directly. */
    var tab: SettingsTab
        get() = route.legacyTab()
        set(value) { route = RuntimeDeskRoute.fromLegacyTab(value) }

    /** False until the stored preferences have been read once: General cannot be edited or saved. */
    val ready: Boolean get() = draft != null

    /** The draft, or (before the first read lands) the live value it will be seeded from, shown only. */
    fun draftOr(live: TetherPreferences): GeneralDraft = draft ?: GeneralDraft.of(live)

    /**
     * An edit of the draft. Before the first read it does nothing: a draft started from the
     * defaults would make Save write defaults over the stored fields the operator never touched.
     */
    fun edit(change: (GeneralDraft) -> GeneralDraft) {
        draft = draft?.let(change)
    }

    companion object {
        val Saver: Saver<SettingsDialogState, Any> = listSaver(
            save = { s ->
                val d = s.draft
                val route = listOf(s.route.destination, s.route.entity.orEmpty(), s.route.level.name)
                if (d == null) route else route + listOf(d.defaultWorkspace, d.showEndedSessions, d.confirmBeforeEnd, d.showThinking)
            },
            restore = { v ->
                val route = RuntimeDeskRoute(
                    destination = v[0] as String,
                    entity = (v[1] as String).ifEmpty { null },
                    level = runCatching { RuntimeDeskLevel.valueOf(v[2] as String) }.getOrDefault(RuntimeDeskLevel.Destinations),
                )
                val draft = if (v.size == 7) GeneralDraft(v[3] as String, v[4] as Boolean, v[5] as Boolean, v[6] as Boolean) else null
                SettingsDialogState(draft = draft, route = route)
            },
        )
    }
}

/**
 * T10.1 (components/settings-dialog.tsx): Settings, opened by the top bar and the sidebar footer.
 * It fills the Activity content at every width. Hierarchical Back stays inside Runtime Desk; Back
 * at the root and Return reveal the workspace. General's draft is discarded only when the screen
 * leaves composition, while Save writes it.
 *
 * [currentWorkspace] is the sidebar's current workspace (use-tether.ts `currentWorkspace`), what
 * General's "Use current" takes. Opening asks for the server settings (dashboard.tsx:1332-1334
 * `openFullSettings`), whose `restartRequired` drives the banner.
 */
@Composable
fun SettingsScreen(
    client: TetherClient,
    prefs: UiPrefs,
    currentWorkspace: String,
    onReturn: () -> Unit,
    /** T8.4: the tab a fresh open shows (the GitHub dialog's "Set up GitHub connection" opens Advanced). */
    initialTab: SettingsTab = SettingsTab.General,
    initialRoute: RuntimeDeskRoute? = null,
    accountLimitEntities: List<RuntimeDeskNavItem> = emptyList(),
    accountsLimits: @Composable (RuntimeDeskUsageTarget) -> Unit = {},
    /** #258: raised by the Overview's "See how to fix it"; see [ServerSettingsBinding.clientIpFocus]. */
    clientIpFocus: Int = 0,
    /** Raised to move an already open Settings to [initialRoute] (a tapped sign-in notice). */
    routeRequest: Int = 0,
) {
    val serverSettings by client.serverSettings.collectAsStateWithLifecycle()
    val connection by client.connection.collectAsStateWithLifecycle()
    LaunchedEffect(connection) { if (connection == ConnectionState.Connected) client.requestServerSettings() }
    val state = rememberSaveable(saver = SettingsDialogState.Saver) {
        val route = initialRoute ?: if (initialTab == SettingsTab.General) RuntimeDeskRoute.Root else RuntimeDeskRoute.fromLegacyTab(initialTab)
        SettingsDialogState(initialTab, route = route)
    }
    var routeApplied by rememberSaveable { mutableIntStateOf(routeRequest) }
    LaunchedEffect(routeRequest) {
        if (routeRequest != routeApplied) {
            routeApplied = routeRequest
            initialRoute?.let { state.route = it }
        }
    }
    // ta-9q2: Claude accounts are read for the server signed in to, and only for it.
    val server by client.serverUrl.collectAsStateWithLifecycle()
    val configured by client.configured.collectAsStateWithLifecycle()
    // ta-7rh: and changed there (the app has the web's permissions, tether #236); a login link opens in the phone's browser.
    val linkContext = androidx.compose.ui.platform.LocalContext.current
    val loginOpener = remember(linkContext) { LoginLinkOpener.browser(linkContext) }
    val claudeAccounts = ClaudeAccountsBinding(
        client.claudeAccounts,
        if (configured) serverOrigin(server) else null,
        actions = client.claudeAccountActions,
        opener = loginOpener,
        yearTokens = client.claudeYearTokens,
        usage = client.usage,
    )
    // ta-t7l: Advanced and Metadata, read from the client's per-server frames and written back to
    // the server they were drawn from (the client refuses a write once the socket is another's).
    val advanced by client.advancedSettings.collectAsStateWithLifecycle()
    LaunchedEffect(connection) { if (connection == ConnectionState.Connected) client.requestAdvancedSettings() }
    val writer = remember(client) { ClientSettingsWriter(client) }
    val origin = if (configured) serverOrigin(server) else null
    val replies by client.serverSettingsReplies.collectAsStateWithLifecycle()
    // ta-dh1 (ta-cc5, the engines part): the frame is read once per frame, not per recomposition.
    val signedIn = origin != null
    val view = remember(serverSettings, signedIn) { serverSettings?.takeIf { signedIn }?.let(ServerSettingsView::of) }
    // v144: the credential rows' dialog and saved lines, kept above the tab level (the web keeps the section mounted);
    // a write runs on this scope so an answer after Back closed its dialog still lands.
    val secretsState = rememberServerSecretsState(origin)
    val secretsScope = androidx.compose.runtime.rememberCoroutineScope()
    val steerProtocol by client.serverProtocolVersion.collectAsStateWithLifecycle()
    val serverBinding = ServerSettingsBinding(
        // r2: signed out (no origin), no settings: the client also drops the frames then.
        settings = view,
        advanced = advanced,
        origin = origin,
        writer = writer,
        replies = replies,
        secrets = secretsState,
        scope = secretsScope,
        serverProtocol = steerProtocol,
        clientIpFocus = clientIpFocus,
    )
    // ta-q6p: the custom-providers registry, asked for on open (the web asks on connect); every
    // write goes through the client's set-providers check, built from its newest list.
    val profiles by client.providerProfiles.collectAsStateWithLifecycle()
    LaunchedEffect(connection) { if (connection == ConnectionState.Connected) client.requestProviders() }
    val providersWriter = remember(client) {
        object : ProvidersWriter {
            override fun setProviders(write: com.tether.app.client.ProvidersWrite, origin: String) = client.setProviders(write, origin)
            override fun status() = client.providersWriteStatus()
        }
    }
    val freshProfiles: () -> ProvidersList? = remember(client) { { client.providerProfiles.value } }
    val providersBinding = ProvidersBinding(
        list = profiles?.takeIf { signedIn },
        origin = origin,
        writer = providersWriter,
        fresh = freshProfiles,
    )
    // T10.3: the node registry (sent to every principal on hello, secret-free) and the requests
    // the Nodes panel makes, held here so a tab change neither cancels one nor loses its answer.
    val nodeList by client.nodes.collectAsStateWithLifecycle()
    val consoleProtocol by client.serverProtocolVersion.collectAsStateWithLifecycle()
    val nodesWriter = remember(client) { ClientNodesWriter(client) }
    val nodeActions = rememberNodesActions(nodesWriter)
    val nodesBinding = NodesBinding(
        list = if (signedIn) nodeList else emptyList(),
        origin = origin,
        actions = nodeActions,
        consoleProtocol = consoleProtocol,
    )
    // T10.4: one controller per server, held here (a tab change keeps a call and the code on
    // screen; closing Settings drops them; a copied code stays on the clipboard, as on the web).
    val context = androidx.compose.ui.platform.LocalContext.current
    val pairingClipboard = remember(context) { AndroidPairingClipboard(context) }
    // T10.5: passkey registration runs on this activity's Credential Manager prompt.
    val activity = context.findActivity()
    val passkeys = remember(activity) { com.tether.app.client.CredentialManagerPasskeys { activity } }
    val devicesController = rememberDevicesController(client.deviceSecurity, origin, clipboard = pairingClipboard, authenticator = passkeys, offers = prefs)
    val devicesBinding = DevicesBinding(devicesController)
    // ta-coik.21: the GitHub connection lives in an activity-scoped ViewModel bound to the signed-in
    // server and credential (r2) (the web's section stays mounted with the page); its device page opens
    // in the browser.
    val github = androidx.lifecycle.viewmodel.compose.viewModel(key = GITHUB_VIEW_MODEL_KEY) {
        GitHubConnectionViewModel(client.githubConnection, GitHubConnectionViewModel.identityOf(client), GitHubConnectionViewModel.identitiesOf(client))
    }
    val githubBinding = GitHubBinding(github.controller, opener = loginOpener)
    // The Browser section's status read, bound the same way (server and credential).
    val browser = androidx.lifecycle.viewmodel.compose.viewModel(key = BROWSER_VIEW_MODEL_KEY) {
        BrowserRuntimeViewModel(client.browserRuntime, GitHubConnectionViewModel.identityOf(client), GitHubConnectionViewModel.identitiesOf(client))
    }
    // Settings -> Providers (`/api/providers/*`), bound to server and credential.
    val providerCliVm = androidx.lifecycle.viewmodel.compose.viewModel(key = PROVIDER_CLI_VIEW_MODEL_KEY) {
        ProviderCliViewModel(client.providerCli, GitHubConnectionViewModel.identityOf(client), GitHubConnectionViewModel.identitiesOf(client))
    }
    // Settings > Accounts > Shared setup; the draft lives with the controller.
    val sharedSetupVm = androidx.lifecycle.viewmodel.compose.viewModel(key = SHARED_SETUP_VIEW_MODEL_KEY) {
        SharedSetupViewModel(client.claudeSetup, GitHubConnectionViewModel.identityOf(client), GitHubConnectionViewModel.identitiesOf(client))
    }
    val serverProtocol by client.serverProtocolVersion.collectAsStateWithLifecycle()
    val providerCliBinding = ProviderCliBinding(providerCliVm.controller, opener = loginOpener, serverProtocol = serverProtocol)
    val leaving = context.findActivity()
    androidx.compose.runtime.DisposableEffect(providerCliVm) {
        onDispose { if (leaving?.isChangingConfigurations != true) providerCliVm.controller.resetForm() }
    }
    // v171: the named browser profiles block, asked over the main socket; a fresh one per open Settings and per server.
    val profilesScope = androidx.compose.runtime.rememberCoroutineScope()
    val profilesController = remember(client, origin) { BrowserProfilesController({ client.browserProfiles(it) }, profilesScope) }
    val browserBinding = BrowserBinding(browser.controller, profilesController)
    // ta-09ca E1: the narrow settings metrics (header 76, padding 20/18, h2 20, tabs 12/10) are studio.css:957's
    // `(max-width: 640px)` block, not the shell's 48rem: they apply to a window of 640 dp or less, the
    // class is not what decides here.
    val layout = settingsLayout()
    // T8.2: the home "Browse folders" picker (settings-dialog.tsx 90fbb9f :2457-2480).
    val homePicker = remember(client) { HomeFolderPicker.of(client) }
    Box(Modifier.fillMaxSize()) {
        androidx.compose.runtime.CompositionLocalProvider(LocalHomeFolderPicker provides homePicker, LocalServerUpdate provides client.serverUpdate) {
            SettingsFrame(
                prefs = prefs,
                serverUrl = client.serverUrl,
                state = state,
                restartRequired = serverSettings?.restartRequired == true,
                currentWorkspace = currentWorkspace,
                onClose = onReturn,
                layout = layout,
                claudeAccounts = claudeAccounts,
                serverSettings = serverBinding.copy(onPasswordChanged = { devicesController?.refresh() }),
                providers = providersBinding,
                nodes = nodesBinding,
                devices = devicesBinding,
                github = githubBinding,
                browser = browserBinding,
                providerCli = providerCliBinding,
                sharedSetup = SharedSetupBinding(sharedSetupVm.controller),
                accountLimitEntities = accountLimitEntities,
                accountsLimits = accountsLimits,
            )
        }
        HomeFolderPickerHost(homePicker)
    }
}

/** Compatibility entry point for callers that still use the former host name. */
@Composable
fun SettingsDialog(
    client: TetherClient,
    prefs: UiPrefs,
    currentWorkspace: String,
    onDismiss: () -> Unit,
    initialTab: SettingsTab = SettingsTab.General,
    initialRoute: RuntimeDeskRoute? = null,
    accountLimitEntities: List<RuntimeDeskNavItem> = emptyList(),
    accountsLimits: @Composable (RuntimeDeskUsageTarget) -> Unit = {},
) = SettingsScreen(
    client = client,
    prefs = prefs,
    currentWorkspace = currentWorkspace,
    onReturn = onDismiss,
    initialTab = initialTab,
    initialRoute = initialRoute,
    accountLimitEntities = accountLimitEntities,
    accountsLimits = accountsLimits,
)

/** The settings dialog's own switch (studio.css 957 `(max-width: 640px)`), read from the one width source. */
@Composable
internal fun settingsLayout(): TetherLayoutClass = if (windowWidthDp() <= 640) TetherLayoutClass.Phone else TetherLayoutClass.Expanded

/**
 * globals.css 3217 / 8729 / 8785 `(max-width: 35rem)`: REM based (35 x the 16 px root = 560 dp), unlike the 640px
 * switch above. Same truncated window width as [settingsLayout]. No font-scale term here: ta-7njx (W23) owns how
 * rem thresholds scale.
 */
internal const val SETTINGS_ROWS_STACK_REM = 35
internal const val SETTINGS_ROWS_STACK_MAX_DP = SETTINGS_ROWS_STACK_REM * 16

@Composable
internal fun settingsRowsStack(): Boolean = windowWidthDp() <= SETTINGS_ROWS_STACK_MAX_DP

/**
 * The full-size Runtime Desk frame. Presentation and insets belong to [RuntimeDeskScaffold]; this
 * host owns the saveable route/draft and the long-lived controllers feeding its detail pane.
 */
@Composable
fun SettingsFrame(
    prefs: UiPrefs,
    state: SettingsDialogState,
    restartRequired: Boolean,
    currentWorkspace: String,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    layout: TetherLayoutClass = currentLayoutClass(),
    /** The 35rem row switch (globals.css 3217): the rows' own width source, apart from [layout]'s 640px terms. */
    rowsStack: Boolean = settingsRowsStack(),
    /**
     * The stored preferences when the caller has already read them (the screenshot harness, with
     * a [state] seeded from the same read): the first frame is then the loaded dialog. Null (the
     * app): the frame reads them itself and General waits for that read.
     */
    initialPreferences: TetherPreferences? = null,
    claudeAccounts: ClaudeAccountsBinding = ClaudeAccountsBinding.None,
    /** ta-t7l: the Advanced and Metadata tabs' server settings; its `restartRequired` also raises the banner. */
    serverSettings: ServerSettingsBinding = ServerSettingsBinding.None,
    /** ta-q6p: the Engines tab's Custom providers editor. */
    providers: ProvidersBinding = ProvidersBinding.None,
    /** T10.3: the Nodes tab. */
    nodes: NodesBinding = NodesBinding.None,
    /** T10.4: the Devices tab's sign-in security and paired devices. */
    devices: DevicesBinding = DevicesBinding.None,
    /** ta-coik.21: Advanced's GitHub connection. */
    github: GitHubBinding = GitHubBinding.None,
    browser: BrowserBinding = BrowserBinding.None,
    providerCli: ProviderCliBinding = ProviderCliBinding.None,
    /** Accounts > Shared setup. */
    sharedSetup: SharedSetupBinding = SharedSetupBinding.None,
    /** Shell-owned usage rows and body; settings never depends on feature:shell. */
    accountLimitEntities: List<RuntimeDeskNavItem> = emptyList(),
    accountsLimits: @Composable (RuntimeDeskUsageTarget) -> Unit = {},
    /**
     * ta-coik.52: the server whose preferences these are (the web's are per origin); null URL: no
     * server configured.
     */
    serverUrl: StateFlow<String?> = NoServerUrl,
) {
    val t = LocalTetherTokens.current
    // Asked on every open, so a server without the providers API gets the earlier Engines layout back.
    val offeredProviders = providerCli.controller
    LaunchedEffect(offeredProviders) { offeredProviders?.load(false) }
    val providersInUse = if (offeredProviders?.unsupported == true) ProviderCliBinding.None else providerCli
    val stored = remember(prefs, serverUrl) { prefs.preferencesFor(serverUrl) }
    val live by stored.collectAsStateWithLifecycle(initialValue = initialPreferences)
    // settings-dialog.tsx:1935: the draft starts as the stored preferences (read once, so a value
    // that lands later never overwrites an edit).
    LaunchedEffect(prefs) { if (state.draft == null) state.draft = GeneralDraft.of(stored.first()) }
    val scope = rememberCoroutineScope()
    var saving by remember { mutableStateOf(false) }
    val save: () -> Unit = save@{
        if (saving) return@save
        // Never before the first read (see [SettingsDialogState.edit]).
        val draft = state.draft ?: return@save
        saving = true
        // Written before the dialog closes. Storage that refuses the write closes the dialog all the
        // same (the web's localStorage save is best effort too); nothing is half-applied, the model
        // is written in one edit. ta-t7l r3: the write is NonCancellable, so the dialog leaving
        // composition while it is in flight (Back during a slow write) cannot drop it.
        scope.launch {
            withContext(NonCancellable) { runCatching { prefs.updatePreferencesFor(serverOrigin(serverUrl.value), draft::applyTo) } }
            state.draft = GeneralDraft.of(stored.first())
            saving = false
        }
    }
    val current = live ?: TetherPreferences.Default
    val narrow = layout == TetherLayoutClass.Phone
    var detailNarrow by remember { mutableStateOf(narrow) }
    val dirty = state.draft?.let { it != GeneralDraft.of(current) } == true
    val route = state.route
    var lastEngineEntity by rememberSaveable { mutableStateOf(route.entity?.takeIf { it in RuntimeDeskRoute.ENGINE_IDS } ?: RuntimeDeskRoute.ENGINE_IDS.first()) }
    var lastAccountEntity by rememberSaveable {
        mutableStateOf(
            route.entity?.takeIf {
                it == RuntimeDeskEntities.Credentials || it == RuntimeDeskEntities.SharedSetup || it == RuntimeDeskEntities.AccountSync ||
                    it == RuntimeDeskEntities.LimitsBalance ||
                    it.startsWith("credential:") || it.startsWith("account:") || it.startsWith("usage:")
            } ?: RuntimeDeskEntities.Credentials,
        )
    }
    LaunchedEffect(route.destination, route.entity) {
        when (route.destination) {
            RuntimeDeskDestinations.Engines -> route.entity?.takeIf { it in RuntimeDeskRoute.ENGINE_IDS }?.let { lastEngineEntity = it }
            RuntimeDeskDestinations.Accounts -> route.entity?.let { lastAccountEntity = it }
        }
    }
    // Asked each time Accounts opens: a server without the routes answers 404 and the row goes.
    val setup = sharedSetup.controller
    val inAccounts = route.destination == RuntimeDeskDestinations.Accounts
    LaunchedEffect(setup, inAccounts, route.entity) { if (inAccounts) setup?.refresh() }
    // Closing Settings keeps the unsaved editor; showing them again reads its version once.
    androidx.compose.runtime.DisposableEffect(setup) {
        setup?.returned()
        onDispose { setup?.closed() }
    }
    // Shared setup asks for a page change: from an account's page to one of its own, and back.
    LaunchedEffect(setup, setup?.route) {
        val to = setup?.route ?: return@LaunchedEffect
        val entity = when (to) {
            SetupRoute.Setup -> RuntimeDeskEntities.SharedSetup
            is SetupRoute.Account -> to.entity
        }
        lastAccountEntity = entity
        state.route = RuntimeDeskRoute(RuntimeDeskDestinations.Accounts, entity, RuntimeDeskLevel.Detail)
        setup.routed()
    }
    val engineEntities = com.tether.app.client.EngineCard.entries.map { engine ->
        RuntimeDeskNavItem(
            id = engine.id,
            label = engine.label,
            supporting = EngineRows.entityStatus(serverSettings.settings?.detection(engine)),
            state = serverSettings.settings?.let { if (engine.id in it.headlessModes) tr("Enabled") else tr("Disabled") },
            group = tr("Built-in engines"),
        )
    } + listOf(
        RuntimeDeskNavItem(RuntimeDeskEntities.CustomProfiles, tr("Custom profiles"), tr("Alternate homes, commands, and models"), group = tr("Engine settings")),
        RuntimeDeskNavItem(RuntimeDeskEntities.HostConfig, tr("Host config"), tr("Shared configuration from this host"), group = tr("Engine settings")),
        RuntimeDeskNavItem(RuntimeDeskEntities.ClaudeCli, "Claude CLI", tr("Version and binary selection"), group = tr("Engine settings")),
    )
    Box(
        modifier
            .fillMaxSize()
            .background(t.graphite)
            .testTag(SettingsDialogTags.Dialog)
            .semantics { paneTitle = tr("Settings") }
            .pointerInput(Unit) { detectTapGestures { } },
    ) {
        ClaudeAccountsHostContent(claudeAccounts, detailNarrow) { accountHost ->
            val accountProjection = SettingsAccountProjector.project(
                credentials = accountHost.accounts,
                usageItems = accountLimitEntities,
                providers = providers.list,
                programs = providersInUse.controller?.overview?.providers.orEmpty(),
            )
            val accountEntities = listOfNotNull(
                RuntimeDeskNavItem(RuntimeDeskEntities.Credentials, tr("Connect accounts"), tr("Choose a program, then sign in"), group = tr("Account tasks")),
                RuntimeDeskNavItem(RuntimeDeskEntities.SharedSetup, SetupText.navTitle, SetupText.navSub, group = tr("Account tasks"))
                    .takeIf { setup != null && !setup.hidden },
                RuntimeDeskNavItem(RuntimeDeskEntities.AccountSync, tr("Account sync"), tr("Sync configuration across accounts"), group = tr("Account tasks")),
                RuntimeDeskNavItem(RuntimeDeskEntities.LimitsBalance, tr("Limits & balance"), tr("Usage, quotas, and balances"), group = tr("Account tasks")),
            ) + accountProjection.entities
            val requestedAccountEntity = if (route.destination == RuntimeDeskDestinations.Accounts) {
                accountProjection.canonicalEntity(route.entity ?: lastAccountEntity)
            } else {
                accountProjection.canonicalEntity(lastAccountEntity)
            }
            val selectedAccountEntity = requestedAccountEntity?.takeIf { requested ->
                accountEntities.any { it.id == requested } ||
                    ((accountHost.loading || providersInUse.controller?.loading == true) && accountEntityParts(requested) != null)
            }
                ?: RuntimeDeskEntities.Credentials
            val entities = when (route.destination) {
                RuntimeDeskDestinations.Engines -> if (providersInUse.controller != null) emptyList() else engineEntities
                RuntimeDeskDestinations.Accounts -> accountEntities
                else -> emptyList()
            }
            // Every way of leaving a page is a route change, and a hidden page stays composed: the pasted token goes here.
            DisposableEffect(route) { onDispose { accountHost.closeDrafts() } }
            val preferenceOrigin = serverOrigin(serverUrl.collectAsStateWithLifecycle().value)
            val detailInputs: (Boolean) -> RuntimeDeskDetailInputs = { isNarrow ->
                RuntimeDeskDetailInputs(
                    route = route,
                    prefs = prefs,
                    preferenceOrigin = preferenceOrigin,
                    current = current,
                    state = state,
                    currentWorkspace = currentWorkspace,
                    narrow = isNarrow,
                    devices = devices,
                    nodes = nodes,
                    serverSettings = serverSettings,
                    providers = providers,
                    claudeAccounts = claudeAccounts,
                    providerCli = providersInUse,
                    accountHost = accountHost,
                    accountProjection = accountProjection,
                    engineEntity = if (route.destination == RuntimeDeskDestinations.Engines) route.entity ?: lastEngineEntity else lastEngineEntity,
                    accountEntity = selectedAccountEntity,
                    accountsLimits = accountsLimits,
                    github = github,
                    browser = browser,
                    sharedSetup = setup,
                )
            }
            val detailContent = remember {
                movableContentOf<RuntimeDeskDetailInputs> { input -> RuntimeDeskDetail(input) }
            }
            val drill = route.entity?.takeIf {
                providersInUse.controller != null && route.destination == RuntimeDeskDestinations.Engines &&
                    route.level == RuntimeDeskLevel.Detail
            }?.let { id ->
                // The server's name for a provider, else the utility page's own.
                val title = providersInUse.controller?.overview?.providers?.firstOrNull { it.id == id }?.label
                    ?: engineEntities.firstOrNull { it.id == id }?.label ?: id
                RuntimeDeskDrill(com.tether.app.ui.text.SafeText.line(title), tr("Providers"))
            }
            // A page inside Shared setup: it names the top bar, Back returns to the list, and a rule has a save bar.
            val setupInView = inAccounts && selectedAccountEntity == RuntimeDeskEntities.SharedSetup &&
                (route.level == RuntimeDeskLevel.Detail || windowWidthDp() >= 768)
            val setupPage = setup?.page?.takeIf { setupInView && it != SetupPage.Library }
            val setupDraft = (setupPage as? SetupPage.Editor)?.draft
            val setupDrill = setupPage?.let { page ->
                val title = when (page) {
                    is SetupPage.Editor -> when {
                        page.draft.kind == SetupKind.Own -> SetupText.accOwnIns
                        page.draft.kind == SetupKind.Instructions -> SetupText.libInstructions
                        page.draft.id == null -> if (page.draft.kind == SetupKind.Agent) SetupAgentText.ruleNew else SetupText.ruleNew
                        else -> com.tether.app.ui.text.SafeText.line(page.draft.name)
                    }
                    is SetupPage.Hand -> com.tether.app.ui.text.SafeText.line(page.group.file.removeSuffix(".md"))
                    SetupPage.Library -> SetupText.navTitle
                }
                // Opened from an account: Back returns there and says so.
                val back = setup.from?.let { from -> setup.view?.accounts?.firstOrNull { it.id == from.accountId } }?.let(::setupAccountName)
                RuntimeDeskDrill(title, back ?: SetupText.navTitle)
            }
            RuntimeDeskScaffold(
                drill = drill ?: setupDrill,
                items = RuntimeDeskDestinations.items,
                selected = route.destination,
                onSelect = { destination ->
                    if (destination != route.destination) setup?.moved()
                    val selected = state.route.selectDestination(destination)
                    state.route = when (destination) {
                        RuntimeDeskDestinations.Engines -> selected.copy(entity = lastEngineEntity)
                        RuntimeDeskDestinations.Accounts -> selected.copy(entity = lastAccountEntity)
                        else -> selected
                    }
                },
                entities = entities,
                selectedEntity = when (route.destination) {
                    RuntimeDeskDestinations.Accounts -> selectedAccountEntity
                    else -> route.entity
                },
                onEntity = { entity ->
                    when (route.destination) {
                        RuntimeDeskDestinations.Engines -> lastEngineEntity = entity
                        RuntimeDeskDestinations.Accounts -> lastAccountEntity = entity
                    }
                    // He picked a page himself.
                    if (route.destination == RuntimeDeskDestinations.Accounts) setup?.moved()
                    state.route = state.route.selectEntity(entity)
                },
                entityTrailing = { id ->
                    if (route.destination == RuntimeDeskDestinations.Engines && id in RuntimeDeskRoute.BUILT_IN_ENGINE_IDS) {
                        com.tether.app.client.EngineCard.entries.firstOrNull { it.id == id }?.let { EngineEntityToggle(it, serverSettings) }
                    }
                },
                level = route.level,
                onBack = {
                    // A page inside Shared setup goes back to its list first.
                    if (!(setupInView && setup?.back() == true)) {
                        setup?.left()
                        state.route = state.route.back()
                    }
                },
                onReturn = {
                    setup?.left()
                    onClose()
                },
                banner = if (restartRequired || serverSettings.settings?.restartRequired == true) {
                    { RestartBanner(detailNarrow) }
                } else null,
                footer = if (setup != null && setupDraft != null &&
                    !(setupDraft.kind == SetupKind.Own && setup.view?.own?.firstOrNull { it.accountId == setupDraft.id }?.editable == false) &&
                    !(setupDraft.kind == SetupKind.Skill && setup.skills?.readable == false)
                ) {
                    { SetupSaveBar(setup, setupDraft) }
                } else if (route.destination == RuntimeDeskDestinations.Preferences && (route.level == RuntimeDeskLevel.Detail || windowWidthDp() >= 768) && dirty) {
                    {
                        SettingsFooter(
                            narrow = detailNarrow,
                            saveBlocked = saving || !state.ready,
                            onDiscard = { state.draft = GeneralDraft.of(current) },
                            onSave = save,
                        )
                    }
                } else null,
            ) { detailWidth ->
                val measuredNarrow = detailWidth <= 640.dp
                SideEffect { detailNarrow = measuredNarrow }
                CompositionLocalProvider(LocalSettingsRowsStack provides (rowsStack || detailWidth <= SETTINGS_ROWS_STACK_MAX_DP.dp)) {
                    detailContent(detailInputs(measuredNarrow))
                }
            }
        }
    }
}

private class RuntimeDeskDetailInputs(
    val route: RuntimeDeskRoute,
    val prefs: UiPrefs,
    val preferenceOrigin: String?,
    val current: TetherPreferences,
    val state: SettingsDialogState,
    val currentWorkspace: String,
    val narrow: Boolean,
    val devices: DevicesBinding,
    val nodes: NodesBinding,
    val serverSettings: ServerSettingsBinding,
    val providers: ProvidersBinding,
    val claudeAccounts: ClaudeAccountsBinding,
    val providerCli: ProviderCliBinding,
    val accountHost: ClaudeAccountsHostScope,
    val accountProjection: SettingsAccountProjection,
    val engineEntity: String,
    val accountEntity: String,
    val accountsLimits: @Composable (RuntimeDeskUsageTarget) -> Unit,
    val github: GitHubBinding,
    val browser: BrowserBinding,
    val sharedSetup: SharedSetupController?,
)

@Composable
private fun RuntimeDeskDetail(input: RuntimeDeskDetailInputs) {
    val route = input.route
    // A destination is composed on its first visit and remains composed until Settings closes.
    // This retains transient forms/controllers without starting reads for destinations never opened.
    val mountedDestinations = remember { mutableSetOf<String>() }
    mountedDestinations += route.destination
    Box(Modifier.fillMaxWidth().testTag(SettingsDialogTags.Body)) {
        Box(Modifier.fillMaxWidth().testTag(SettingsDialogTags.panel(input.state.tab))) {
            if (RuntimeDeskDestinations.Preferences in mountedDestinations) {
                Box(Modifier.keepRuntimeDeskMounted(route.destination == RuntimeDeskDestinations.Preferences)) {
                    RuntimePreferencesPanel(input.prefs, input.preferenceOrigin, input.current, input.state, input.currentWorkspace, input.narrow)
                }
            }
            if (RuntimeDeskDestinations.AccessDevices in mountedDestinations) {
                Box(Modifier.keepRuntimeDeskMounted(route.destination == RuntimeDeskDestinations.AccessDevices)) {
                    RuntimeAccessDevicesPanel(
                        input.narrow,
                        input.devices,
                        active = route.destination == RuntimeDeskDestinations.AccessDevices,
                    )
                }
            }
            if (RuntimeDeskDestinations.HostsNodes in mountedDestinations) {
                Box(Modifier.keepRuntimeDeskMounted(route.destination == RuntimeDeskDestinations.HostsNodes)) {
                    RuntimeHostsNodesPanel(input.narrow, input.nodes)
                }
            }
            if (RuntimeDeskDestinations.Engines in mountedDestinations) {
                Box(Modifier.keepRuntimeDeskMounted(route.destination == RuntimeDeskDestinations.Engines)) {
                    RuntimeEnginesPanel(
                        selectedId = input.engineEntity,
                        level = route.level,
                        narrow = input.narrow,
                        serverSettings = input.serverSettings,
                        providers = input.providers,
                        claudeAccounts = input.claudeAccounts,
                        providerCli = input.providerCli,
                        accountHost = input.accountHost,
                        onSelectEntity = { entity ->
                            input.state.route = RuntimeDeskRoute(
                                RuntimeDeskDestinations.Engines,
                                entity,
                                RuntimeDeskLevel.Detail,
                            )
                        },
                        onBackToList = {
                            input.state.route = RuntimeDeskRoute(
                                RuntimeDeskDestinations.Engines,
                                RuntimeDeskRoute.BUILT_IN_ENGINE_IDS.first(),
                                RuntimeDeskLevel.Entities,
                            )
                        },
                        onOpenAccount = { accountId ->
                            input.state.route = RuntimeDeskRoute(
                                RuntimeDeskDestinations.Accounts,
                                RuntimeDeskEntities.account("claude", accountId),
                                RuntimeDeskLevel.Detail,
                            )
                        },
                    )
                }
            }
            if (RuntimeDeskDestinations.Accounts in mountedDestinations) {
                Box(Modifier.keepRuntimeDeskMounted(route.destination == RuntimeDeskDestinations.Accounts)) {
                    RuntimeAccountsPanel(
                        input.accountHost,
                        input.accountEntity,
                        input.accountProjection,
                        input.providers,
                        input.narrow,
                        input.accountsLimits,
                        input.sharedSetup,
                        input.providerCli,
                        onOpenEntity = { entity ->
                            input.state.route = RuntimeDeskRoute(RuntimeDeskDestinations.Accounts, entity, RuntimeDeskLevel.Detail)
                        },
                        onOpenProvider = { id ->
                            input.state.route = if (id == null) {
                                RuntimeDeskRoute(RuntimeDeskDestinations.Engines, RuntimeDeskRoute.BUILT_IN_ENGINE_IDS.first(), RuntimeDeskLevel.Entities)
                            } else {
                                RuntimeDeskRoute(RuntimeDeskDestinations.Engines, id, RuntimeDeskLevel.Detail)
                            }
                        },
                        onOpenSync = { input.state.route = input.state.route.selectEntity(RuntimeDeskEntities.AccountSync) },
                        onOpenCustomProfiles = {
                            input.state.route = RuntimeDeskRoute(
                                RuntimeDeskDestinations.Engines,
                                RuntimeDeskEntities.CustomProfiles,
                                RuntimeDeskLevel.Detail,
                            )
                        },
                    )
                }
            }
            if (RuntimeDeskDestinations.SessionsRouting in mountedDestinations) {
                Box(Modifier.keepRuntimeDeskMounted(route.destination == RuntimeDeskDestinations.SessionsRouting)) {
                    RuntimeSessionsRoutingPanel(input.narrow, input.serverSettings)
                }
            }
            if (RuntimeDeskDestinations.ServerIntegrations in mountedDestinations) {
                Box(Modifier.keepRuntimeDeskMounted(route.destination == RuntimeDeskDestinations.ServerIntegrations)) {
                    RuntimeServerIntegrationsPanel(input.narrow, input.serverSettings, input.github, input.browser, input.devices, route.destination == RuntimeDeskDestinations.ServerIntegrations)
                }
            }
        }
    }
}

@Composable
private fun RuntimeAccountsPanel(
    host: ClaudeAccountsHostScope,
    selected: String?,
    projection: SettingsAccountProjection,
    providers: ProvidersBinding,
    narrow: Boolean,
    accountsLimits: @Composable (RuntimeDeskUsageTarget) -> Unit,
    sharedSetup: SharedSetupController?,
    providerCli: ProviderCliBinding,
    onOpenEntity: (String) -> Unit,
    onOpenProvider: (String?) -> Unit,
    onOpenSync: () -> Unit,
    onOpenCustomProfiles: () -> Unit,
) {
    val canonical = projection.canonicalEntity(selected) ?: selected
    val account = accountEntityParts(canonical)
    val credentialsVisible = canonical == RuntimeDeskEntities.Credentials
    val setupVisible = canonical == RuntimeDeskEntities.SharedSetup
    val syncVisible = canonical == RuntimeDeskEntities.AccountSync
    val usageVisible = canonical == RuntimeDeskEntities.LimitsBalance
    val accountVisible = account != null
    val mountedEntities = remember { mutableSetOf<String>() }
    mountedEntities += when {
        credentialsVisible -> RuntimeDeskEntities.Credentials
        setupVisible -> RuntimeDeskEntities.SharedSetup
        syncVisible -> RuntimeDeskEntities.AccountSync
        usageVisible -> RuntimeDeskEntities.LimitsBalance
        else -> canonical.orEmpty()
    }
    if (RuntimeDeskEntities.Credentials in mountedEntities) {
        Column(Modifier.keepRuntimeDeskMounted(credentialsVisible)) {
            ProgramChooser(
                binding = providerCli,
                claudeEntity = projection.credentialAccounts.firstOrNull()?.let { RuntimeDeskEntities.account("claude", it.id) },
                narrow = narrow,
                onChoose = onOpenEntity,
                onOpenProviders = { onOpenProvider(null) },
            )
            host.Connect()
            SettingsSection(
                tr("Custom profiles"),
                androidx.compose.ui.text.AnnotatedString(
                    tr("Profiles without a provider account stay under Engines, where their commands, homes, environment values, and models can be edited safely."),
                ),
                narrow,
                last = true,
            ) {
                TetherKey(
                    onClick = onOpenCustomProfiles,
                    classes = KeyClasses.ButtonSecondary,
                    label = tr("Open Custom profiles"),
                )
            }
        }
    }
    if (RuntimeDeskEntities.SharedSetup in mountedEntities) {
        Box(Modifier.keepRuntimeDeskMounted(setupVisible)) { SharedSetupSection(sharedSetup, narrow, onOpenSync) }
    }
    if (RuntimeDeskEntities.AccountSync in mountedEntities) {
        Box(Modifier.keepRuntimeDeskMounted(syncVisible)) {
            androidx.compose.runtime.CompositionLocalProvider(LocalSkillsInSharedSetup provides (sharedSetup?.skills != null)) { host.Sync() }
        }
    }
    if (RuntimeDeskEntities.LimitsBalance in mountedEntities) {
        Box(Modifier.keepRuntimeDeskMounted(usageVisible)) {
            accountsLimits(RuntimeDeskUsageTarget(visibleClaudeAccountIds = projection.visibleClaudeUsageIds))
        }
    }
    mountedEntities.filter { accountEntityParts(it) != null }.forEach { mountedEntity ->
        androidx.compose.runtime.key(mountedEntity) {
            accountEntityParts(mountedEntity)?.let { mountedAccount ->
                Column(Modifier.keepRuntimeDeskMounted(accountVisible && mountedEntity == canonical)) {
                    val credential = if (mountedAccount.provider == "claude") projection.credential(mountedAccount.accountId) else null
                    val syntheticHostDefault = mountedAccount.provider == "claude" &&
                        mountedAccount.accountId == SettingsAccountProjector.SyntheticHostDefault
                    val accountProfile = if (mountedAccount.provider == "claude" && !syntheticHostDefault) {
                        projection.accountProfile(mountedAccount.accountId)
                    } else {
                        null
                    }
                    val program = accountEntityCli(mountedAccount.provider)
                    if (credential != null) {
                        host.Access(credential.id, sectionFollows = true, visible = accountVisible && mountedEntity == canonical)
                    } else if (host.loading && mountedAccount.provider == "claude") {
                        host.Access(mountedAccount.accountId, sectionFollows = true, visible = accountVisible && mountedEntity == canonical)
                    } else if (program != null && providerCli.controller != null) {
                        ProviderAccountAccessList(
                            binding = providerCli,
                            provider = program,
                            label = projection.entities.firstOrNull { it.id == mountedEntity }?.label ?: program,
                            narrow = narrow,
                            accountId = mountedAccount.accountId,
                            visible = accountVisible && mountedEntity == canonical,
                            onOpenProvider = { onOpenProvider(program) },
                        )
                    } else if (mountedAccount.provider == "claude" && providerCli.controller != null) {
                        ClaudeProfileWithoutSignIn(narrow) { onOpenEntity(RuntimeDeskEntities.Credentials) }
                    } else {
                        AccountAccessUnavailable(narrow, mountedAccount.provider, accountProfile != null)
                    }
                    if (mountedAccount.provider == "claude" && (credential != null || syntheticHostDefault)) {
                        SharedSetupAccountSection(sharedSetup, credential?.id ?: mountedAccount.accountId, syntheticHostDefault, mountedEntity, narrow)
                    }
                    if (accountEntityReadsUsage(mountedAccount.provider)) SettingsSection(
                        tr("Usage"),
                        androidx.compose.ui.text.AnnotatedString(tr("Limits, reset times, grants, balances, and freshness for this account.")),
                        narrow,
                    ) {
                        accountsLimits(
                            RuntimeDeskUsageTarget(
                                activeEntity = projection.usageEntity(mountedEntity),
                                visibleClaudeAccountIds = projection.visibleClaudeUsageIds,
                                accountDetail = true,
                            ),
                        )
                    }
                    accountProfile?.let { profile ->
                        ProfilesSection(
                            binding = providers,
                            narrow = narrow,
                            last = credential == null,
                            profileIds = setOf(profile.id),
                            mode = ProfilesSectionMode.AccountOverrides,
                        )
                    }
                    if (credential != null && !syntheticHostDefault) {
                        val keeps = sharedSetup?.view?.let { onlyHereCount(it, credential.id) } ?: 0
                        val agents = sharedSetup?.agentView?.let { onlyHereCount(it, credential.id) } ?: 0
                        val said = listOfNotNull(
                            SetupText.removeKeeps(keeps).takeIf { keeps > 0 },
                            SetupAgentText.removeKeeps(agents).takeIf { agents > 0 },
                        ).joinToString(" ")
                        host.Remove(credential.id, said.ifEmpty { null })
                    }
                }
            }
        }
    }
}

data class RuntimeDeskUsageTarget(
    val activeEntity: String? = null,
    val visibleClaudeAccountIds: Set<String> = emptySet(),
    val accountDetail: Boolean = false,
)

@Composable
private fun AccountAccessUnavailable(narrow: Boolean, provider: String, hasProfile: Boolean) {
    SettingsSection(
        tr("Access"),
        androidx.compose.ui.text.AnnotatedString(tr("Sign-in state, credential home, account actions, and terminal access for this provider account.")),
        narrow,
    ) {
        SettingsRow(
            kind = RowKind.Server,
            narrow = narrow,
            text = { modifier ->
                SettingsRowText(
                    if (hasProfile) tr("Credentials unavailable") else tr("Usage only"),
                    androidx.compose.ui.text.AnnotatedString(
                        if (provider == "claude") tr("No credential counterpart is available for this provider reading.")
                        else tr("This provider exposes usage here but does not have account access controls."),
                    ),
                    modifier,
                )
            },
        )
    }
}

internal fun Modifier.keepRuntimeDeskMounted(visible: Boolean): Modifier = if (visible) {
    this
} else {
    this
        .layout { measurable, _ ->
            measurable.measure(Constraints.fixed(0, 0))
            layout(0, 0) {}
        }
        .clearAndSetSemantics { }
}

/** `.settings-dialog > header` (studio.css 522-537, 960-964): "Settings" and Close over a rule. */
@Composable
private fun SettingsHeader(narrow: Boolean, onClose: () -> Unit) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    Column {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = if (narrow) 76.dp else 88.dp)
                .padding(horizontal = if (narrow) 20.dp else 28.dp, vertical = if (narrow) 18.dp else 22.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                tr("Settings"),
                color = t.white,
                style = settingsText(type.ui, if (narrow) 20f else 22f, 700, lineHeight = 1.3f, trackingEm = -0.025f),
                modifier = Modifier.weight(1f).semantics { heading() },
            )
            TetherKey(
                onClick = onClose,
                classes = KeyClasses.IconButton,
                icon = TetherIcons.X,
                iconSize = 19.dp,
                contentDescription = tr("Close"),
                modifier = Modifier.testTag(SettingsDialogTags.Close),
            )
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(t.line))
    }
}

/**
 * `.settings-tabs` (settings-dialog.tsx:1980-1996; globals.css 3002-3035 and 10769-10797 under
 * studio.css 557-565, 968): an inset strip (12dp above, 24dp in from the case, 12dp on a phone)
 * in a 1px `--line-strong` edge at `--radius-key`; one row that never wraps. Each tab is a 44dp pill
 * (`flex: 1 0 auto`: its own width plus an equal share of what is left), the selected one in the
 * violet wash; when they do not fit (a phone) the row scrolls sideways. Tabs announce as tabs
 * with their selection.
 */
@Composable
private fun SettingsTabStrip(selected: SettingsTab, narrow: Boolean, inset: Dp, onSelect: (SettingsTab) -> Unit) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val shape = RoundedCornerShape(t.radiusKey)
    val padH = if (narrow) 12.dp else 24.dp
    val padV = if (narrow) 10.dp else 12.dp
    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .padding(start = inset, end = inset, top = 12.dp),
    ) {
        val inner = maxWidth - 2.dp - padH * 2
        Layout(
            modifier = Modifier
                .testTag(SettingsDialogTags.Tabs)
                .fillMaxWidth()
                .cssSurface(shape, t.graphite, CssBorder(1.dp, t.lineStrong), emptyList())
                .clip(shape)
                .horizontalScroll(rememberScrollState())
                .selectableGroup()
                .padding(horizontal = padH, vertical = padV),
            content = {
                SettingsTab.entries.forEach { tab ->
                    val active = tab == selected
                    Box(
                        Modifier
                            .testTag(SettingsDialogTags.tab(tab))
                            .heightIn(min = 44.dp)
                            .background(if (active) t.violetWash else Color.Transparent, RoundedCornerShape(8.dp))
                            .selectable(
                                selected = active,
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                role = Role.Tab,
                                onClick = { onSelect(tab) },
                            )
                            .padding(horizontal = if (narrow) 12.dp else 14.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            tab.label,
                            color = if (active) t.violetStrong else t.muted,
                            maxLines = 1,
                            style = settingsText(type.ui, 13f, 650),
                        )
                    }
                }
            },
        ) { measurables, constraints ->
            val gap = 4.dp.roundToPx()
            val natural = measurables.map { it.maxIntrinsicWidth(constraints.maxHeight) }
            val used = natural.sum() + gap * (measurables.size - 1)
            val extra = ((inner.roundToPx() - used).coerceAtLeast(0)) / measurables.size.coerceAtLeast(1)
            val placeables = measurables.mapIndexed { i, m -> m.measure(Constraints.fixedWidth(natural[i] + extra)) }
            val height = placeables.maxOf { it.height }
            val width = placeables.sumOf { it.width } + gap * (placeables.size - 1)
            layout(width, height) {
                var x = 0
                placeables.forEach { p ->
                    p.place(x, (height - p.height) / 2)
                    x += p.width + gap
                }
            }
        }
    }
}

/**
 * `.settings-restart-banner` (settings-dialog.tsx:1998-2002; globals.css 3071-3078, studio.css
 * 612-621): the attention wash with its ink, a RefreshCw glyph and the web's sentence. A status
 * region, so it is announced when it appears.
 */
@Composable
private fun RestartBanner(narrow: Boolean) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    Row(
        Modifier
            .testTag(SettingsDialogTags.RestartBanner)
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }
            .padding(start = if (narrow) 20.dp else 24.dp, end = if (narrow) 20.dp else 24.dp, top = 16.dp)
            .fillMaxWidth()
            .background(t.attentionBg, RoundedCornerShape(8.dp))
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(TetherIcons.RefreshCw, contentDescription = null, tint = t.attentionInk, modifier = Modifier.size(14.dp))
        Text(
            RESTART_REQUIRED,
            color = t.attentionInk,
            style = settingsText(type.ui, 13f, 600, lineHeight = 1.6f),
        )
    }
}

/** `.settings-dialog > footer` (settings-dialog.tsx:2456; studio.css 538-545, 965-967). */
@Composable
private fun SettingsFooter(narrow: Boolean, saveBlocked: Boolean, onDiscard: () -> Unit, onSave: () -> Unit) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TetherKey(
            onClick = onDiscard,
            classes = KeyClasses.ButtonSecondary,
            label = tr("Discard"),
            modifier = Modifier.testTag(SettingsDialogTags.Cancel),
        )
        TetherKey(
            onClick = onSave,
            classes = KeyClasses.ButtonPrimary,
            label = tr("Save"),
            icon = TetherIcons.Check,
            iconSize = 17.dp,
            enabled = !saveBlocked,
            modifier = Modifier.testTag(SettingsDialogTags.Save),
        )
    }
}

/** ta-coik.21: the GitHub connection's ViewModel in the activity's store. */
private const val GITHUB_VIEW_MODEL_KEY = "settings-github-connection"
private const val BROWSER_VIEW_MODEL_KEY = "settings-browser-runtime"
internal const val PROVIDER_CLI_VIEW_MODEL_KEY = "settings-provider-cli"
private const val SHARED_SETUP_VIEW_MODEL_KEY = "settings-shared-setup"

/** settings-dialog.tsx:2000, the banner's words. */
val RESTART_REQUIRED: String get() = tr("Some changes need a server restart to take effect.")

/** T10.3: the app's [NodesWriter]: the client's origin-bound, requestId-matched node requests. */
private class ClientNodesWriter(private val client: TetherClient) : NodesWriter {
    override suspend fun add(origin: String, credential: com.tether.app.client.NodeCredential, label: String?, baseUrl: String?) =
        client.addNode(origin, credential, label, baseUrl)
    override suspend fun probe(origin: String, nodeId: String) = client.probeNode(origin, nodeId)
    override suspend fun remove(origin: String, nodeId: String) = client.removeNode(origin, nodeId)
}

/** The app's [ServerSettingsWriter]: the client's origin-bound settings writes. */
private class ClientSettingsWriter(private val client: TetherClient) : ServerSettingsWriter {
    override fun patch(patch: JsonObject, origin: String) = client.setServerSettings(patch, origin)
    override fun cliVersion(message: ClientMessage.SetAdvancedSettings, origin: String) = client.setAdvancedSettings(message, origin)
    override fun detectEngines(origin: String) = client.detectEngines(origin)
    override suspend fun changeSecret(patch: JsonObject, currentPassword: String, origin: String) = client.changeServerSecret(patch, currentPassword, origin)
}

/** ta-coik.52: a [SettingsFrame] with no server configured (the screenshot harness). */
private val NoServerUrl: StateFlow<String?> = MutableStateFlow(null)

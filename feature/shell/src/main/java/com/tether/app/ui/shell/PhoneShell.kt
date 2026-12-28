package com.tether.app.ui.shell

import com.tether.app.protocol.helpers.SessionListHome
import com.tether.app.protocol.i18n.tr
import com.tether.app.ui.util.RecompositionProbe
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.Modifier
import androidx.compose.ui.zIndex
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import com.tether.app.protocol.model.AgentSession
import com.tether.app.ui.components.FreshnessChip
import com.tether.app.ui.components.TetherLayoutClass
import com.tether.app.ui.components.layoutClassFor
import com.tether.app.ui.components.windowWidthDp
import com.tether.app.ui.theme.LocalLiquidGlassPalette
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.theme.LocalVisualStyle
import com.tether.app.ui.theme.VisualStyle
import com.tether.app.ui.theme.ProvideLiquidGlassLensRegistry
import com.tether.app.ui.theme.liquidGlassBackdropHost
import com.tether.app.ui.theme.rememberLiquidGlassLensRegistry

/** Test tags of the shell chrome (stable hooks for behaviour tests and screenshots). */
object ShellTags {
    const val Shell = "shell"
    const val Topbar = "shell-topbar"
    const val PhoneSlot = "shell-topbar-phone-slot"
    const val LinkBanner = "shell-link-banner"
    const val FreshnessChip = "shell-freshness"
    const val StatusPill = "shell-status-pill"
    const val MenuKey = "shell-menu"
    const val FilesKey = "shell-files"
    const val LogKey = "shell-log"
    const val LockKey = "shell-lock"
    const val WorkspaceHeader = "shell-workspace-header"
    const val RenameKey = "shell-rename"
    const val TelemetryHandle = "shell-telemetry-handle"
    const val LinksKey = "shell-links"
    const val ResumeCommandKey = "shell-resume-command"
    const val LinksPopover = "shell-links-popover"
    const val PinKey = "shell-pin"
    const val HandoverRow = "handover-row"
    const val HandoverReason = "handover-reason"
    const val RestartRow = "restart-row"
    const val RestartReason = "restart-reason"
    const val RestartButton = "restart-button"
    const val HandoverEffect = "handover-effect"
    const val EndSessionKey = "shell-end-session"
    const val TelemetrySheet = "shell-telemetry-sheet"
    const val TelemetryClose = "shell-telemetry-close"
    const val Stage = "shell-stage"
    const val EmptyWorkspace = "shell-empty"
    const val StartSessionKey = "shell-start-session"
    const val Drawer = "shell-drawer"
    /** The always-composed drawer host: it carries [DrawerOpenKey], the positive open/closed signal. */
    const val DrawerHost = "shell-drawer-host"

    // The expanded (desktop) layout, T4.2.
    const val Sidebar = "shell-sidebar"
    const val Workspace = "shell-workspace"
    const val InspectorColumn = "shell-inspector-column"
    const val BrowserDock = "shell-browser-dock"
    const val BrowserFullscreen = "shell-browser-fullscreen"
    const val RailHandle = "shell-rail-handle"
    const val InspectorHandle = "shell-inspector-handle"
    const val ExpandDock = "shell-expand-dock"
    const val ConnectionReadout = "shell-connection"
    const val Dial = "shell-dial"
    const val NewSession = "shell-new-session"
    const val SessionBar = "shell-session-bar"
    const val SessionMenu = "shell-session-menu"
    const val SessionTitle = "shell-session-title"
    const val SessionStatusLine = "shell-session-status-line"
    const val SessionMenuAction = "shell-session-menu-action"
    const val BrowserChip = "shell-browser-chip"

    // T15.4: the redesigned top bar and its utility menu.
    const val Brand = "shell-brand"
    const val SettingsKey = "shell-settings"
    const val AccountsKey = "shell-accounts"
    const val ToolsMenuKey = "shell-tools"
    const val ToolsMenu = "shell-tools-menu"
    const val MenuFiles = "shell-menu-files"
    const val MenuVersion = "shell-menu-version"
    const val UpdateDot = "shell-update-dot"
    const val MenuAccounts = "shell-menu-accounts"
    const val WarningBadge = "shell-warning-badge"
    fun nav(destination: TopBarDestination) = "shell-nav:${destination.name.lowercase()}"
    fun menuNav(destination: TopBarDestination) = "shell-menu-nav:${destination.name.lowercase()}"
}

/**
 * Which shell a window gets (PLAN D10, ta-09ca): below the web's 48rem breakpoint (768dp) the web's
 * MOBILE layout; at or above it the desktop layout (T4.2).
 */
fun shellLayoutFor(widthDp: Int): TetherLayoutClass = layoutClassFor(widthDp)

/**
 * Everything the shell hosts but does not own — each one is another task's surface. The phone
 * layout ([PhoneShell]) and the expanded one ([ExpandedShell]) take the same slots: the drawer's
 * list is the expanded layout's sidebar column, and the inspector is both the telemetry panel's
 * body and the third column.
 */
class PhoneShellSlots(
    /** The drawer's session list (T5.1; today's SessionDrawer); the expanded layout's rail. */
    val drawer: @Composable () -> Unit,
    /** The chat stage — transcript + composer (T6.x / T7.x; today's ChatScreen). */
    val chat: @Composable () -> Unit,
    /** The telemetry panel body and the expanded layout's third column: the inspector (T9.1). */
    val inspector: @Composable ColumnScope.() -> Unit,
    /** The header's context gauge, the panel's handle (T4.3). */
    val gauge: GaugeSlot = { host ->
        if (host.pill) com.tether.app.ui.statusline.ContextGauge(null, pressed = host.open, onClick = host.onToggle, pill = true, modifier = Modifier.testTag(ShellTags.TelemetryHandle))
        else TelemetryHandlePlaceholder(host.open == true, host.onToggle ?: {})
    },
    /** The header's elapsed dial, shown from 48rem only, so only the expanded layout hosts it (T4.3). */
    val dial: DialSlot = { session ->
        com.tether.app.ui.statusline.SessionDial(session.startedAt, session.endedAt, active = session.status != "exited")
    },
    /** The statusline in the "Session links" popover (T4.3). */
    val statusline: StatuslineSlot = {},
    /** Studio's empty stage, [StudioWelcome] (T8.1, ta-3e7); the argument is the expanded layout. */
    val studioWelcome: (@Composable (expanded: Boolean) -> Unit)? = null,
    /**
     * T15.2: the Overview (feature:overview), or T9.3's Scheduled (feature:scheduled). Non-null while it is showing: it replaces the
     * workspace's header, stage and empty stage (the host passes no session meanwhile).
     */
    val overview: (@Composable () -> Unit)? = null,
    /**
     * ta-abm (dashboard.tsx `draftLaunching`): the new session's hand-off stage. Non-null while the
     * draft's create is in flight: it takes the workspace column ahead of the Overview and the empty
     * stage (the host passes no session meanwhile).
     */
    val launching: (@Composable () -> Unit)? = null,
    /**
     * T9.2 (workspace-header.tsx:108-113): what the session header shows after the status pill —
     * the DeepSeek peak-hours badge, which renders nothing for a session the DeepSeek API does not bill.
     */
    val headerBadge: (@Composable (AgentSession) -> Unit)? = null,
)

/**
 * The web's MOBILE layout (components/dashboard.tsx below 48rem): a topbar row over the workspace
 * column, the session list as an off-canvas drawer, and — once a session is open — the workspace
 * header, the collapsible telemetry panel and the chat stage stacked in that column.
 *
 * The compact shell rows are the 48dp topbar plus safe-top, then `minmax(0, 1fr)`; `.workspace` is `--mineral`
 * on a phone (globals.css 11721; Studio `--graphite`, studio.css 350). While the telemetry panel
 * is open the chat stage stays composed (its scroll and composer state survive, like the web's
 * `display: none` stage) but is neither placed, drawn, touchable nor announced.
 *
 * Back closes the topmost open surface ([PhoneShellState.handleBack]); otherwise it falls
 * through to the system.
 */
@Composable
fun PhoneShell(
    state: PhoneShellState,
    session: AgentSession?,
    workspaceRoot: String?,
    emptyStage: EmptyStage,
    topbar: TopbarActions,
    header: WorkspaceHeaderActions,
    slots: PhoneShellSlots,
    modifier: Modifier = Modifier,
    unseenWarnings: Int = 0,
    copiedPath: Boolean = false,
    copiedTetherId: Boolean = false,
    copiedResumeCommand: Boolean = false,
    onStartSession: () -> Unit = {},
    /** T15.4: the top bar's current destination (null while the console resolves its view). */
    current: TopBarDestination? = TopBarDestination.Sessions,
    /** T15.4: the link state the bar prints (on every width since the redesign). */
    link: LinkReadout = LinkReadout.Connected,
    /** The sidebar-resolved workspace name shown by the Overview action. */
    workspaceLabel: String = tr("Workspace", ctx = "title"),
    /** T15.4: the Sessions rail exists (dashboard.tsx `showRail`): false on the Overview, so no drawer. */
    showRail: Boolean = true,
    /** The workspace name the session bar's status line prints (dashboard.tsx: `projectName(workspaceGroupFor(cwd) ?? cwd)`). */
    sessionWorkspace: (AgentSession) -> String = { com.tether.app.ui.util.projectName(SessionListHome.homeOf(it)) },
    /** The bar's page slot (topbar.tsx `phoneSlot`): the Usage range switch. */
    phoneSlot: (@Composable () -> Unit)? = null,
) {
    RecompositionProbe("PhoneShell")
    val t = LocalTetherTokens.current
    BackHandler(enabled = state.canHandleBack) { state.handleBack() }
    LaunchedEffect(showRail) { if (!showRail) state.closeDrawer() }
    // ta-coik.30: opening the drawer, by whichever path (the top bar's key, the chat's "Sessions"
    // key, any other openDrawer), takes focus and the keyboard away from the composer, as the web's
    // sidebar blurs the input. The draft stays; closing the drawer does not bring the keyboard back.
    PutKeyboardAwayWhile(state.drawerOpen)
    // ta-coik.31: so does opening the top bar's right-hand tools menu (tapping the key moves the
    // browser's focus off the textarea, which closes its keyboard).
    PutKeyboardAwayWhile(state.menuOpen)
    // dashboard.tsx:2403: the restart dry-run check runs once per opening of the `⋯` menu.
    LaunchedEffect(state.menuOpen) { if (state.menuOpen) header.onMenuOpen() }
    val windowWidth = windowWidthDp()
    val topbarState = TopbarState(
        current = current,
        link = link,
        wide = false,
        workspaceLabel = workspaceLabel,
        drawerKey = showRail,
        menuOpen = state.menuOpen,
        viewportWidth = windowWidth,
        unseenWarnings = unseenWarnings,
        fileBrowserDisabled = session == null,
        sessionBar = session != null,
    )
    val barActions = topbar.copy(onOpenDrawer = {
        state.openDrawer()
        topbar.onOpenDrawer()
    })

    val glassPalette = LocalLiquidGlassPalette.current
    // LG:62-66 / GL:46: the classic canvas is flat --bg-canvas, without the ambient ground.
    val ground = if (LocalVisualStyle.current == VisualStyle.Classic) LocalTetherTokens.current.mineral else glassPalette.ground
    val lensRegistry = rememberLiquidGlassLensRegistry()
    // Owner 12-19: the browser pane's flag lives here so the session `⋯` menu's Browser row and the chat share it.
    val browserControl = com.tether.app.ui.chat.LocalBrowserPaneControl.current ?: androidx.compose.runtime.remember { com.tether.app.ui.chat.BrowserPaneControl() }
    // browser-pane.module.css :57-66: from 33rem the pane is an overlay (no Dialog) and its Full screen fills the whole window, over the bar.
    val browserFullscreen = com.tether.app.ui.chat.LocalBrowserFullscreen.current ?: androidx.compose.runtime.remember { com.tether.app.ui.chat.BrowserFullscreen() }

    Box(modifier.fillMaxSize().background(ground).testTag(ShellTags.Shell)) {
        // ta-1jj7 (owner-directed design): the open drawer is an opaque full-window panel, so the topbar and
        // the chat behind it leave the accessibility tree while it is open (TalkBack never reaches them).
        Column(
            Modifier
                .fillMaxSize()
                .background(ground)
                .then(if (showRail && state.drawerOpen) Modifier.clearAndSetSemantics { } else Modifier),
        ) {
            // D1-01 (dashboard.tsx:2354, topbar.tsx:186): with a session open the phone has ONE 54px bar (title over the status
            // line, the gauge pill, the `⋯` menu); the desktop WorkspaceHeader row is not mounted here.
            val freshness = LocalShellFreshness.current
            val sessionBar = session?.let { open ->
                val (label, tone) = com.tether.app.ui.chat.sessionStatusPill(open, freshness.listLive, freshness.now.takeIf { it > 0 } ?: System.currentTimeMillis())
                PhoneSessionBar(
                    title = open.name,
                    statusLabel = label,
                    statusTone = tone,
                    workspace = sessionWorkspace(open),
                    branch = open.metrics?.gitBranch?.takeIf { it.isNotEmpty() } ?: open.worktree?.branch?.takeIf { it.isNotEmpty() },
                    gauge = { slots.gauge(GaugeHost(open = state.telemetryOpen, onToggle = state::toggleTelemetry, showLabel = false, pill = true)) },
                )
            }
            ProvideLiquidGlassLensRegistry(lensRegistry) {
                TetherTopbar(actions = barActions, state = topbarState, onToggleMenu = state::toggleMenu, session = sessionBar, linksFocus = state.linksKeyFocus, phoneSlot = phoneSlot)
            }
            // T13.2: the link banner, under the topbar (never a modal).
            LocalShellFreshness.current.banner?.let { com.tether.app.ui.components.ConnectionBanner(it, Modifier.testTag(ShellTags.LinkBanner)) }
            Column(Modifier.weight(1f).fillMaxWidth().liquidGlassBackdropHost(lensRegistry)) {
                if (session != null) {
                    // T13.2: how current this session's copy is (nothing while Live), under the bar.
                    FreshnessChip(freshness.syncStates[session.id], freshness.now, Modifier.padding(start = LocalTetherTokens.current.css.spaceMd, end = LocalTetherTokens.current.css.spaceMd, top = LocalTetherTokens.current.css.spaceXs).testTag(ShellTags.FreshnessChip))
                    Box(Modifier.weight(1f).fillMaxWidth()) {
                        val collapsed = state.telemetryOpen
                        Box(
                            Modifier
                                .fillMaxSize()
                                .layout { measurable, constraints ->
                                    val placeable = measurable.measure(constraints)
                                    layout(placeable.width, placeable.height) {
                                        if (!collapsed) placeable.place(0, 0)
                                    }
                                }
                                // Collapsed: the stage stays composed but leaves the semantics tree.
                                .then(if (collapsed) Modifier.clearAndSetSemantics { } else Modifier)
                                .testTag(ShellTags.Stage),
                        ) { androidx.compose.runtime.CompositionLocalProvider(com.tether.app.ui.chat.LocalBrowserPaneControl provides browserControl, com.tether.app.ui.chat.LocalBrowserFullscreen provides browserFullscreen, com.tether.app.ui.chat.LocalStageCovered provides state.canHandleBack) { slots.chat() } }
                        if (collapsed) {
                            TelemetrySheet(
                                onClose = state::closeTelemetry,
                                modifier = Modifier.fillMaxSize(),
                                body = slots.inspector,
                            )
                        }
                    }
                } else {
                    // T15.2: the Overview takes the workspace column when it is showing (no session is).
                    val overview = slots.overview
                    val launching = slots.launching
                    if (launching != null) {
                        Box(Modifier.weight(1f).fillMaxWidth()) { launching() }
                    } else if (overview != null) {
                        Box(Modifier.weight(1f).fillMaxWidth()) { overview() }
                    } else {
                        EmptyWorkspace(
                            stage = emptyStage,
                            onStartSession = onStartSession,
                            studioWelcome = slots.studioWelcome,
                        )
                    }
                }
            }
        }

        if (showRail) SessionDrawerHost(open = state.drawerOpen) { slots.drawer() }

        if (state.menuOpen) {
            // D1-02 (topbar.tsx:466-531): ONE menu: the readouts, the Session rows, then navigation and tools.
            val sessionMenu = session?.let { open ->
                SessionMenuContent(
                    readouts = {
                        slots.dial(open)
                        slots.headerBadge?.invoke(open)
                        slots.statusline(false)
                    },
                    rows = sessionMenuRows(open, header, copiedPath, copiedTetherId, copiedResumeCommand, onToggleBrowser = { browserControl.open = !browserControl.open }, browserOpen = browserControl.open),
                )
            }
            TopbarMenu(actions = barActions, state = topbarState, onDismiss = state::closeMenu, session = sessionMenu)
        }
        val fullPane = browserFullscreen.pane
        if (browserFullscreen.maximized && fullPane != null) Box(Modifier.fillMaxSize().zIndex(10f).testTag(ShellTags.BrowserFullscreen)) { fullPane(Modifier.fillMaxSize()) }
    }
}

/**
 * ta-coik.30 / ta-coik.31: while [open] turns true, focus leaves whatever holds it (the composer) and
 * the soft keyboard is hidden, as a browser's does when a top bar key takes the tap. The draft stays,
 * and closing the surface does not bring the keyboard back (the effect acts only when [open]).
 */
@Composable
internal fun PutKeyboardAwayWhile(open: Boolean) {
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(open) {
        if (open) {
            focusManager.clearFocus(force = true)
            keyboard?.hide()
        }
    }
}

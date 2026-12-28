package com.tether.app.ui.shell

import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.offset
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.Layout
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.tether.app.protocol.i18n.tr
import com.tether.app.protocol.i18n.trn
import com.tether.app.ui.components.CssBorder
import com.tether.app.ui.components.KeyState
import com.tether.app.ui.components.cssSurface
import com.tether.app.ui.components.swallowTaps
import androidx.compose.ui.focus.focusRequester
import com.tether.app.ui.components.focusRing
import com.tether.app.ui.components.hardShadow
import com.tether.app.ui.components.softShadow
import com.tether.app.ui.icons.TetherIcons
import com.tether.app.ui.theme.LiquidGlassShapes
import com.tether.app.ui.theme.LocalReducedMotion
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.theme.LocalTetherTypography
import com.tether.app.ui.theme.TetherTokens
import com.tether.app.ui.theme.VisualStyle
import com.tether.app.ui.theme.liquidGlassSurface
import com.tether.app.ui.text.proseDirection
import com.tether.app.ui.update.TopbarUpdate
import com.tether.app.ui.update.UpdateCircle
import com.tether.app.ui.update.updateRed

/** The phone bar's one row, topbar.module.css `min-height: 3.375rem` (54px), excluding the status-bar inset. */
val TopbarHeight: Dp = 54.dp

/** The expanded bar on a touch tablet, `min-height: 3rem` with its rule inside, in both looks (v0.2.40 topbar.module.css:14), excluding the status-bar inset. */
val WideTopbarHeight: Dp = 48.dp

/** The warning badge's state, and the tail it adds to the menu key's name. */
internal fun warningsState(warnings: Int): String = trn(warnings, "{n} warnings", "{n} warnings")
internal fun unseenWarningsTail(warnings: Int): String = trn(warnings, ", {n} unseen warnings", ", {n} unseen warnings")

/** The bar's row, excluding the status-bar inset. */
internal fun topbarHeight(wide: Boolean): Dp = if (wide) WideTopbarHeight else TopbarHeight

/** The topbar's link readout (`.connection-state`, topbar.tsx:36-39): its word and whether it spins. */
enum class LinkReadout {
    Connected,
    Connecting,
    Reconnecting,
    ;

    val word: String
        get() = when (this) {
            Connected -> tr("Secure link")
            Connecting -> tr("Connecting")
            Reconnecting -> tr("Reconnecting")
        }
}

/** The bar's inline padding (the web's 1rem; Liquid Glass adds its pill's 1px border); the utility menu ends on the same edge. */
internal fun topbarInset(wide: Boolean, t: TetherTokens): Dp =
    if (!wide) 10.dp else if (t.style == VisualStyle.Classic) 16.dp else 17.dp

/**
 * What the bar's row and its menu keep clear on each side: the larger of [topbarInset] and what the display cutout or a side navigation
 * bar covers (topbar.module.css:15 `max(1rem, env(safe-area-inset-left))`). Only the content moves; the bar's fill runs edge to edge.
 */
@Composable
private fun topbarSides(wide: Boolean, t: TetherTokens): WindowInsets {
    val own = topbarInset(wide, t)
    return WindowInsets.systemBars.union(WindowInsets.displayCutout).union(WindowInsets(left = own, right = own)).only(WindowInsetsSides.Horizontal)
}

/** Why a top-bar control is unavailable (topbar.tsx `fileBrowserDisabledReason` and the app's own gaps). */
object TopbarReasons {
    /** topbar.tsx's default `fileBrowserDisabledReason`. */
    val FILES: String get() = tr("Open a session to browse its files")

    /**
     * App-only: a destination the web has and this app does not yet (Usage and
     * Accounts T9.2). Shown the way the web shows an unavailable control: `aria-disabled`, dimmed,
     * with its reason.
     */
    val NOT_YET: String get() = tr("Not available in the app yet")
}

/**
 * The top bar's hosts (topbar.tsx props). A null host has nothing to open yet: its control is
 * shown unavailable with its reason, never hidden.
 */
data class TopbarActions(
    /** `onOpenDrawer`: the Sessions rail's drawer on the phone layout. */
    val onOpenDrawer: () -> Unit,
    /** `onOpenFiles`: the workspace file browser (unavailable without a session). */
    val onOpenFiles: (() -> Unit)? = null,
    /** `onOpenUsage`: the "Accounts" control (the web's usage accounts dialog, T9.2). */
    val onOpenUsage: (() -> Unit)? = null,
    /** The "Usage" destination (the web's `/usage` page, T9.2). */
    val onOpenUsageAnalytics: (() -> Unit)? = null,
    /** `onOpenLog`: Health & event log. */
    val onOpenLog: (() -> Unit)? = null,
    /** `onLogout`: Lock. */
    val onLogout: () -> Unit,
    /** `onOpenSettings`. */
    val onOpenSettings: (() -> Unit)? = null,
    /** `onNewSession` (topbar.tsx:421-423): the accent "+ New" key on the phone bar, "+ New session" on the wide one; null = no key. */
    val onNewSession: (() -> Unit)? = null,
    /** `onNavigate`: in-app navigation between the console's views. */
    val onNavigate: ((DashboardView) -> Unit)? = null,
    /** The views this host can show (the app's shell passes Scheduled too, T9.3): any other is shown unavailable. */
    val views: Set<DashboardView> = setOf(DashboardView.Overview, DashboardView.Sessions),
    /** The server's version row and the update dot (update-badge.tsx `UpdateUi`); null = no version known, nothing drawn. */
    val update: TopbarUpdate? = null,
    /** The version row opens the update window (`update.openFrom`). */
    val onOpenUpdate: (() -> Unit)? = null,
) {
    /** The bar's items in order: Office only when [OfficeSwitch] is on and this host shows it (a server at protocol 174 or later). */
    internal val barItems: List<BarItem> get() = BarItem.entries.filter { it != BarItem.Office || (OfficeSwitch.enabled && DashboardView.Office in views) }

    internal fun hostOf(destination: TopBarDestination): (() -> Unit)? {
        val view = destination.view ?: return onOpenUsageAnalytics
        val navigate = onNavigate ?: return null
        return if (view in views) ({ navigate(view) }) else null
    }
}

/**
 * The bar's inputs besides its hosts: the destination on screen ([current], null while the
 * console has not resolved its view), the link state, the layout ([wide] = the expanded shell,
 * the web's ≥ 48rem), whether the rail's drawer key shows ([drawerKey]: narrow, where the rail
 * exists), whether the utility menu is open, and the window width for the web's finer breakpoints.
 */
data class TopbarState(
    val current: TopBarDestination?,
    val link: LinkReadout,
    val wide: Boolean,
    val workspaceLabel: String = "Workspace",
    val drawerKey: Boolean = !wide,
    val menuOpen: Boolean = false,
    val viewportWidth: Int = if (wide) 1280 else 412,
    val unseenWarnings: Int = 0,
    val fileBrowserDisabled: Boolean = false,
    /** D1-01: the phone's open session; the bar then shows its title block, gauge pill and the one `⋯` menu. */
    val sessionBar: Boolean = false,
)

/** The open session as the phone bar shows it (topbar.tsx `TopBarSession`, m01). */
class PhoneSessionBar(
    val title: String,
    val statusLabel: String,
    val statusTone: com.tether.app.ui.components.StatusTone,
    val workspace: String,
    val branch: String?,
    /** The context gauge pill, the telemetry sheet's handle. */
    val gauge: @Composable () -> Unit,
)

/** What the `⋯` menu holds above Navigate when a session is open: readouts, then the Session heading and its rows. */
class SessionMenuContent(
    val readouts: @Composable () -> Unit,
    val rows: List<SessionMenuRow>,
)

/** topbar.module.css `@media (max-width: 74rem)`: the brand's margin and the nav's gap tighten. */
internal const val TOPBAR_TIGHT_MAX = 1184

/** The expanded bar's own items, in order: the four destinations, then Files and Accounts. */
enum class BarItem(val destination: TopBarDestination?) {
    Overview(TopBarDestination.Overview),
    Sessions(TopBarDestination.Sessions),
    Scheduled(TopBarDestination.Scheduled),
    Usage(TopBarDestination.Usage),
    Files(null),
    Accounts(null),
    /** judge #2 (L8): Office after Accounts, as topbar.tsx:386-402 `navLinks(false, "office")`; last, so the fold takes it first. Present only when [TopbarActions.views] holds the Office. */
    Office(TopBarDestination.Office),
}

/**
 * T15.4 r2: which of the expanded bar's items did not fit on it, measured, not guessed from the
 * width: the room between the brand and the actions depends on the window AND the font scale. The
 * bar keeps the longest prefix of [BarItem] that fits whole and folds the rest (from the end:
 * Accounts first) into the utility menu, which lists exactly [folded]. So every destination and
 * tool is always either fully on the bar or in the menu, never clipped or hidden. (The web keeps
 * them all on its bar from 48rem; this layout starts at 768dp, where the web does and honours the system font scale.)
 * The phone bar folds everything, so it does not use this.
 */
@androidx.compose.runtime.Stable
class TopbarFold {
    var folded: Set<BarItem> by androidx.compose.runtime.mutableStateOf(emptySet())
        internal set
}

/** topbar.module.css `@media (max-width: 26rem)` (D1-07): the link word is visually hidden (still read). */
internal const val TOPBAR_LINK_WORD_MIN = 416

/**
 * T15.4: the console's shared top bar (components/topbar.tsx, topbar.module.css; the approved
 * Studio concept, OVERVIEW_STUDIO_PLAN.md §4): brand · Overview / Sessions / Scheduled / Usage ·
 * Files / Accounts · link state · Settings · the utility menu (Health, Lock). On the phone layout
 * the navigation, Files and Accounts fold into the same menu; the drawer key (where the rail
 * exists), the brand, the link state and Settings stay on the bar.
 *
 * `--graphite` bar, `1px --line` bottom edge, the status-bar inset as its top padding. The
 * redesign is Studio's; the skins T15.5 retires draw the same bar in their own tokens.
 */
@Composable
fun TetherTopbar(
    actions: TopbarActions,
    state: TopbarState,
    onToggleMenu: () -> Unit,
    modifier: Modifier = Modifier,
    /** r2: shared with [TopbarMenu], which lists what the bar folded. */
    fold: TopbarFold = remember { TopbarFold() },
    session: PhoneSessionBar? = null,
    /** dashboard.tsx:1734-1737: focus returns to the phone `⋯` key after the Hand over dialog closes. */
    linksFocus: androidx.compose.ui.focus.FocusRequester? = null,
    /** topbar.tsx:383 `phoneSlot`: a page's own control (the Usage range switch) between the brand and the actions, on the phone bar only. */
    phoneSlot: (@Composable () -> Unit)? = null,
) {
    val t = LocalTetherTokens.current
    val wide = state.wide
    val tight = state.viewportWidth <= TOPBAR_TIGHT_MAX
    val classic = t.style == VisualStyle.Classic
    Box(
        modifier
            .fillMaxWidth()
            .zIndex(2f) // z-sticky
            // FLAT-BAR (owner 12-19): on the phone the bar is one straight bar, edge to edge, its
            // glass filling the status-bar inset, a 1dp `--line` rule under it (topbar.module.css
            // `.bar`: `border-bottom: 1px solid var(--line)`). The expanded shell keeps its pill, as wide
            // as the window (liquid-glass.css:225-228, a coarse pointer: no margin; the web's rect is 0,0 1024x48).
            .then(
                if (wide && !classic) Modifier else Modifier
                    // Classic: one flat bar edge to edge, the rail's colour when wide, the panel's on the phone (v0.2.40 topbar.module.css:6-20, :549).
                    .then(
                        if (classic) Modifier.background(if (wide) t.css.bgRail else t.graphite)
                        else Modifier.liquidGlassSurface(shape = RectangleShape, elevated = true, refractBackdrop = true, rim = false),
                    )
                    .drawBehind { drawRect(t.line, topLeft = Offset(0f, size.height - 1.dp.toPx()), size = Size(size.width, 1.dp.toPx())) },
            )
            .windowInsetsPadding(WindowInsets.statusBars)
            .height(topbarHeight(wide))
            .testTag(ShellTags.Topbar),
        contentAlignment = Alignment.Center,
    ) {
        val slotted = !wide && session == null && phoneSlot != null
        val barModifier = Modifier
                .fillMaxSize()
                .then(
                    if (wide && !classic) Modifier
                        .liquidGlassSurface(shape = LiquidGlassShapes.pill, elevated = true, refractBackdrop = true)
                    else Modifier,
                )
                // `padding-inline: 1rem`; narrow `0.625rem`; more where a cutout reaches further in.
                .windowInsetsPadding(topbarSides(wide, t))
        val lead: @Composable (Modifier) -> Unit = { leadModifier ->
            // `.drawerButton { margin-right: -0.25rem }`: it sits 0.15rem from the brand.
            Row(
                modifier = leadModifier,
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.4.dp),
            ) {
                if (state.drawerKey) {
                    TopbarIconKey(
                        onClick = actions.onOpenDrawer,
                        icon = TetherIcons.PanelLeft,
                        iconSize = 19.dp,
                        contentDescription = tr("Open sessions"),
                        modifier = Modifier.testTag(ShellTags.MenuKey),
                    )
                }
                if (session != null) {
                    SessionBlock(session, Modifier.weight(1f))
                } else BrandLink(
                    wide = wide,
                    workspaceLabel = state.workspaceLabel,
                    onClick = actions.onNavigate?.let { navigate -> { navigate(DashboardView.Overview) } },
                    // `.brand { margin-right: 2.5rem }` (1rem at ≤ 74rem, 0 narrow); the Row's gap is added.
                    modifier = Modifier.padding(end = if (!wide) 0.dp else if (tight) 16.dp else 40.dp),
                )
            }
        }
        val keys: @Composable () -> Unit = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                // `.actions { gap: 0.5rem }`; narrow `0.15rem`.
                horizontalArrangement = Arrangement.spacedBy(if (wide) 8.dp else 2.4.dp),
            ) {
                session?.gauge?.invoke()
                // topbar.tsx:410 + topbar.module.css 551-559: the phone bar shows the link pill only while the link is NOT up when it carries
                // the session bar or a page's slot (`data-link-ok`); a healthy link is then a visually hidden status.
                if ((session == null && (wide || phoneSlot == null)) || state.link != LinkReadout.Connected) {
                    ConnectionReadout(state.link, showWord = wide || state.viewportWidth >= TOPBAR_LINK_WORD_MIN)
                }
                // D1-06 (topbar.tsx:421-423, topbar.module.css 160-177, 544): the one filled control on the bar.
                // Beside a slot the key is measured after its neighbours, so it is its word that gives way to them.
                if (session == null) actions.onNewSession?.let { NewSessionKey(wide = wide, onClick = it, modifier = if (slotted) Modifier.weight(1f, fill = false) else Modifier) } // topbar.tsx:421 `onNewSession && !sessionBar`
                if (wide) {
                    // `.divider`: 1px × 1.75rem `--line`, `margin: 0 0.25rem`; hidden narrow.
                    Box(Modifier.padding(horizontal = 4.dp).width(1.dp).height(28.dp).drawBehind { drawRect(t.line) })
                }
                // topbar.tsx:442: no gear on the phone session bar (Settings is a row of the `⋯` menu).
                if (session == null) TopbarIconKey(
                    onClick = { actions.onOpenSettings?.invoke() },
                    icon = TetherIcons.Settings,
                    iconSize = 18.dp,
                    contentDescription = tr("Settings"),
                    enabled = actions.onOpenSettings != null,
                    modifier = Modifier.testTag(ShellTags.SettingsKey),
                )
                val warnings = state.unseenWarnings
                TopbarIconKey(
                    onClick = onToggleMenu,
                    icon = if (wide || session != null) TetherIcons.Ellipsis else TetherIcons.Menu,
                    iconSize = 19.dp,
                    // aria-label, plus the visually hidden ", N unseen warnings".
                    contentDescription = (if (session != null) tr("Menu: navigation and tools, and session actions") else if (wide) tr("More tools") else tr("Menu: navigation and tools")) +
                        (if (warnings > 0) unseenWarningsTail(warnings) else "") +
                        (actions.update?.takeIf { it.visible }?.let { ", ${it.menuNote}" } ?: ""),
                    stateDescription = if (state.menuOpen) tr("Expanded") else tr("Collapsed"),
                    lit = state.menuOpen,
                    modifier = Modifier
                        .then(if (session != null && linksFocus != null) Modifier.focusRequester(linksFocus) else Modifier)
                        .testTag(if (session != null) ShellTags.LinksKey else ShellTags.ToolsMenuKey),
                    overlay = if (warnings > 0 || actions.update?.visible == true) {
                        {
                            if (warnings > 0) WarningBadge(warnings, Modifier.align(Alignment.TopEnd))
                            actions.update?.takeIf { it.visible }?.let { UpdateDot(it, warnings > 0, Modifier.align(Alignment.TopEnd)) }
                        }
                    } else {
                        null
                    },
                )
            }
        }
        if (slotted) {
            SlotBar(barModifier, drawerKey = state.drawerKey, lead = { lead(Modifier) }, slot = {
                // topbar.tsx:383 + topbar.module.css:539-541: the slot sits right after the brand (the actions' own margin takes
                // the space after it); it keeps its size, the brand yields first. ta-bah1.
                Box(Modifier.testTag(ShellTags.PhoneSlot), contentAlignment = Alignment.Center) { phoneSlot?.invoke() }
            }, keys = keys)
        } else {
            Row(
                barModifier,
                verticalAlignment = Alignment.CenterVertically,
                // `gap: 1rem`; narrow `0.4rem`.
                horizontalArrangement = Arrangement.spacedBy(if (wide) 16.dp else 6.4.dp),
            ) {
                lead(if (wide) Modifier else Modifier.weight(1f))
                if (wide) {
                    // `<nav aria-label="Primary">`: takes the room left between the brand and the
                    // actions (never more), so a tight window cannot push Settings off the bar.
                    FoldingNav(
                        // `.nav { gap: 0.25rem }`, 0 up to 74rem (topbar.module.css:62, :452-454).
                        gap = if (tight) 0.dp else 4.dp,
                        fold = fold,
                        items = actions.barItems,
                        modifier = Modifier.weight(1f).fillMaxHeight().clipToBounds().semantics { paneTitle = tr("Primary") },
                    ) { item, probe ->
                        val destination = item.destination
                        val files = actions.onOpenFiles.takeIf { !state.fileBrowserDisabled }
                        val (label, host, reason, tag) = when {
                            destination != null -> Quad(destination.label, actions.hostOf(destination), TopbarReasons.NOT_YET, ShellTags.nav(destination))
                            item == BarItem.Files -> Quad(tr("Files"), files, TopbarReasons.FILES, ShellTags.FilesKey)
                            else -> Quad(tr("Accounts"), actions.onOpenUsage, TopbarReasons.NOT_YET, ShellTags.AccountsKey)
                        }
                        NavLink(
                            label = label,
                            active = destination != null && destination == state.current,
                            host = host,
                            reason = reason,
                            viewportWidth = state.viewportWidth,
                            // A measuring probe is never placed; it carries no tag and no semantics.
                            modifier = if (probe) Modifier.clearAndSetSemantics { } else Modifier.testTag(tag),
                        )
                    }
                }
                keys()
            }
        }
    }
}

/**
 * The utility menu (topbar.tsx `role="menu"`, `.menu`): under the bar at its end edge
 * (`top: calc(100% + 0.4rem); right: 0` of the trigger's root, which ends at the bar's inline
 * padding), `min-width: 15rem`, `max-width: calc(100vw - 1.5rem)`, `0.4rem` padding, a
 * `--graphite` card with `1px --line`, `--radius-md` and `--shadow-menu`. Light dismiss: a tap
 * outside closes it (the web's outside `pointerdown`); an item closes it and then acts.
 *
 * Narrow: "Navigate" and the four destinations, a separator, Files and Accounts; then, on every
 * width, Health & event log (with the warning count) and, after a separator, Lock. An unavailable
 * item stays in the menu, dimmed, with its reason under its label (`aria-disabled`, focusable).
 */
@Composable
fun TopbarMenu(
    actions: TopbarActions,
    state: TopbarState,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    /** r2: what the bar folded ([TetherTopbar]'s); the phone bar folds everything. */
    fold: TopbarFold = remember { TopbarFold() },
    session: SessionMenuContent? = null,
) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val wide = state.wide
    val inMenu: (BarItem) -> Boolean = { !wide || it in fold.folded }
    val menuDestinations = actions.barItems.filter { it.destination != null && inMenu(it) }.mapNotNull { it.destination }
    BoxWithConstraints(modifier.fillMaxSize()) {
        Box(
            Modifier
                .fillMaxSize()
                .clickable(remember { MutableInteractionSource() }, indication = null, onClickLabel = tr("Close menu"), onClick = onDismiss),
        )
        val run: ((() -> Unit)?) -> (() -> Unit)? = { host -> host?.let { { onDismiss(); it() } } }
        Column(
            Modifier
                .align(Alignment.TopEnd)
                .windowInsetsPadding(WindowInsets.statusBars)
                .windowInsetsPadding(topbarSides(wide, t).only(WindowInsetsSides.End))
                .offset(y = topbarHeight(wide) + 6.4.dp)
                .widthIn(min = 240.dp, max = (maxWidth - 24.dp).coerceAtLeast(0.dp))
                .width(androidx.compose.foundation.layout.IntrinsicSize.Max)
                .cssSurface(RoundedCornerShape(t.radiusMd), t.graphite, CssBorder(1.dp, t.line), t.css.shadowMenu)
                .swallowTaps() // T14.2: pointer-only, so the menu items stay separate nodes
                .semantics { paneTitle = if (session != null) tr("Session, navigation and tools") else if (wide) tr("Tools") else tr("Navigation and tools") }
                .testTag(ShellTags.ToolsMenu)
                .heightIn(max = (maxHeight - topbarHeight(wide) - 16.dp).coerceAtLeast(120.dp))
                .padding(1.dp)
                // r2: at a large font the menu scrolls rather than run off the screen.
                .verticalScroll(rememberScrollState())
                .padding(6.4.dp),
        ) {
            if (session != null) SessionMenuHead(session, onDismiss)
            if (menuDestinations.isNotEmpty()) {
                Text(
                    tr("NAVIGATE"),
                    color = t.faint,
                    maxLines = 1,
                    style = cssText(type.ui, 0.68f, 650, trackingEm = 0.06f),
                    modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 4.dp).clearAndSetSemantics { },
                )
                menuDestinations.forEach { destination ->
                    MenuItem(
                        label = destination.label,
                        icon = null,
                        host = run(actions.hostOf(destination)),
                        reason = TopbarReasons.NOT_YET,
                        active = destination == state.current,
                        modifier = Modifier.testTag(ShellTags.menuNav(destination)),
                    )
                }
                MenuSeparator()
            }
            // topbar.tsx:497: the session bar has no gear, so Settings is the first tools row.
            if (session != null) {
                MenuItem(
                    label = tr("Settings"),
                    icon = TetherIcons.Settings,
                    host = run(actions.onOpenSettings),
                    reason = TopbarReasons.NOT_YET,
                    modifier = Modifier.testTag(ShellTags.SettingsKey),
                )
            }
            if (inMenu(BarItem.Files)) {
                MenuItem(
                    label = tr("Files"),
                    icon = TetherIcons.FolderOpen,
                    host = run(actions.onOpenFiles.takeIf { !state.fileBrowserDisabled }),
                    reason = TopbarReasons.FILES,
                    modifier = Modifier.testTag(ShellTags.MenuFiles),
                )
            }
            if (inMenu(BarItem.Accounts)) {
                MenuItem(
                    label = tr("Accounts"),
                    icon = TetherIcons.Gauge,
                    host = run(actions.onOpenUsage),
                    reason = TopbarReasons.NOT_YET,
                    modifier = Modifier.testTag(ShellTags.MenuAccounts),
                )
            }
            val warnings = state.unseenWarnings
            MenuItem(
                label = tr("Health & event log"),
                icon = TetherIcons.Activity,
                host = run(actions.onOpenLog),
                reason = TopbarReasons.NOT_YET,
                stateDescription = if (warnings > 0) warningsState(warnings) else null,
                trailing = if (warnings > 0) {
                    { ItemBadge(warnings) }
                } else {
                    null
                },
                modifier = Modifier.testTag(ShellTags.LogKey),
            )
            MenuSeparator()
            MenuItem(
                label = tr("Lock"),
                icon = TetherIcons.LogOut,
                host = run(actions.onLogout),
                reason = null,
                modifier = Modifier.testTag(ShellTags.LockKey),
            )
            // topbar.tsx:530-540: a separator, then the server's version (the circle while an update waits); it opens the update window.
            actions.update?.let { update ->
                MenuSeparator()
                VersionRow(update, host = run(actions.onOpenUpdate), modifier = Modifier.testTag(ShellTags.MenuVersion))
            }
        }
    }
}

/** `.dot` (update-badge.module.css:100-122): 9px, `--update` (accent while running or done), a 2px ring of the bar's colour, 0.5rem from the corner; left when warnings own the corner. */
@Composable
private fun UpdateDot(update: TopbarUpdate, withWarnings: Boolean, modifier: Modifier) {
    val t = LocalTetherTokens.current
    val fill = if (update.tone == TopbarUpdate.Tone.Pending) updateRed() else t.accent
    Box(
        modifier
            .then(if (withWarnings) Modifier.offset(x = (-25).dp, y = 6.dp) else Modifier.offset(x = (-6).dp, y = 6.dp))
            .size(9.dp + 4.dp)
            .background(if (t.style == VisualStyle.Classic) t.css.bgRail else t.graphite, CircleShape) // update-badge.module.css:108 `0 0 0 2px var(--bg-rail)`
            .padding(2.dp)
            .background(fill, CircleShape)
            .testTag(ShellTags.UpdateDot)
            .clearAndSetSemantics { },
    )
}

/** The menu's version row (topbar.tsx `versionMenuLink`, update-badge.module.css `.menuVersionRow`): tag glyph, the version in mono over its hint, the circle at the end. */
@Composable
private fun VersionRow(update: TopbarUpdate, host: (() -> Unit)?, modifier: Modifier = Modifier) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val focused by interaction.collectIsFocusedAsState()
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .cssSurface(RoundedCornerShape(t.radiusSm), if (pressed || focused) t.graphiteRaised else Color.Transparent)
            .clickable(interaction, indication = null, role = Role.Button) { host?.invoke() }
            .semantics { contentDescription = update.label }
            .padding(horizontal = 12.dp, vertical = 7.2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(11.2.dp),
    ) {
        Icon(TetherIcons.Tag, contentDescription = null, tint = t.muted, modifier = Modifier.size(16.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.6.dp)) {
            Text(update.version, color = if (pressed || focused) t.white else t.ink, maxLines = 1, style = cssText(type.mono, 0.8f, 550))
            Text(update.hint, color = t.muted, style = cssText(type.ui, 0.7f, 500))
        }
        if (update.visible) UpdateCircle(update.tone, update.ringPct)
    }
}

// ── Bar parts ────────────────────────────────────────────────────────────────

/**
 * The workspace label as the Overview link. It keeps the incumbent wordmark typography and focus
 * treatment, but replaces the mark and wordmark with the resolved workspace name.
 */
@Composable
private fun BrandLink(wide: Boolean, workspaceLabel: String, onClick: (() -> Unit)?, modifier: Modifier = Modifier) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Box(
        modifier
            .heightIn(min = 44.dp)
            .widthIn(min = 44.dp, max = if (wide) 180.dp else 144.dp)
            .testTag(ShellTags.Brand)
            .clickable(interaction, indication = null, enabled = onClick != null, role = Role.Button) { onClick?.invoke() }
            .clearAndSetSemantics {
                // topbar.tsx:374-376: the wide bar carries the product brand, the phone bar the workspace's name.
                contentDescription = if (wide) tr("Tether — Overview") else tr("{workspace} workspace — Overview", "workspace" to workspaceLabel)
                role = Role.Button
            }
            .focusRing(focused, RoundedCornerShape(t.radiusSm), t.violet),
        contentAlignment = Alignment.Center,
    ) {
        val name = if (wide) "tether" else workspaceLabel
        val nameStyle = when {
            wide -> cssText(type.ui, 1.24f, 770, trackingEm = -0.04f)
            else -> cssText(type.ui, 1.1f, 770, trackingEm = -0.04f)
        }.copy(textDirection = proseDirection)
        // Less than one letter and the "…" says nothing: the name then goes altogether.
        val measurer = rememberTextMeasurer()
        val least = remember(name, nameStyle, measurer) {
            if (name.isEmpty()) 0 else measurer.measure(name.substring(0, name.offsetByCodePoints(0, 1)) + "…", nameStyle, maxLines = 1).size.width
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            // D1-05 (topbar.tsx:378-380, topbar.module.css 530-538): the phone's brand tile before the workspace name.
            BrandMark(t, studioSize = if (wide) 29.6.dp else 25.6.dp)
            Droppable(gap = if (wide) 11.2.dp else 8.dp, least = least, modifier = Modifier.weight(1f, fill = false)) {
                Text(name, color = t.white, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis, style = nameStyle)
            }
        }
    }
}

/** [content] with its [gap] before it, cut to no less than [least] px (or its own width, if smaller); short of that, nothing at all. */
@Composable
private fun Droppable(gap: Dp, least: Int, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Layout(content, modifier, remember(gap, least) { DroppablePolicy(gap, least) })
}

private class DroppablePolicy(val gap: Dp, val least: Int) : MeasurePolicy {
    override fun MeasureScope.measure(measurables: List<Measurable>, constraints: Constraints): MeasureResult {
        val child = measurables.single()
        val before = gap.roundToPx()
        if (constraints.maxWidth - before < minOf(least, child.maxIntrinsicWidth(constraints.maxHeight))) return layout(0, 0) {}
        val placeable = child.measure(constraints.copy(minWidth = 0).offset(horizontal = -before))
        return layout(before + placeable.width, placeable.height) { placeable.placeRelative(before, 0) }
    }

    /** It can always go, so no parent has to make room for it. */
    override fun IntrinsicMeasureScope.minIntrinsicWidth(measurables: List<IntrinsicMeasurable>, height: Int): Int = 0

    override fun IntrinsicMeasureScope.maxIntrinsicWidth(measurables: List<IntrinsicMeasurable>, height: Int): Int =
        gap.roundToPx() + measurables.single().maxIntrinsicWidth(height)
}

/**
 * The phone bar while it carries a page's slot: [keys] at the end, never narrower than with their words dropped; then the
 * [slot] at its own width; [lead] (drawer key and brand) takes what is left, at least its keys' 44dp each.
 */
@Composable
private fun SlotBar(
    modifier: Modifier,
    drawerKey: Boolean,
    lead: @Composable () -> Unit,
    slot: @Composable () -> Unit,
    keys: @Composable () -> Unit,
) {
    Layout(listOf(lead, slot, keys), modifier) { (leads, slots, ends), constraints ->
        val gap = 6.4.dp.roundToPx()
        // The bar's 2.4dp plus the slot's own 2.8dp; the first thing to close up when the slot is short of room.
        val before = 2.4.dp.roundToPx() + 2.8.dp.roundToPx()
        val leadLeast = 44.dp.roundToPx() + if (drawerKey) 44.dp.roundToPx() + 2.4.dp.roundToPx() else 0
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        fun upTo(width: Int) = loose.copy(maxWidth = width.coerceAtLeast(0))
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val slotWish = slots.single().maxIntrinsicWidth(height)
        val end = ends.single()
        val endRoom = maxOf(width - gap - leadLeast - before - slotWish, end.minIntrinsicWidth(height))
        val placedEnd = end.measure(upTo(endRoom.coerceAtMost(width)))
        val slotRoom = width - gap - leadLeast - placedEnd.width
        val between = before.coerceAtMost((slotRoom - slotWish).coerceAtLeast(0))
        val placedSlot = slots.single().measure(upTo(slotRoom - between))
        val placedLead = leads.single().measure(upTo(width - gap - between - placedEnd.width - placedSlot.width))
        layout(width, height) {
            fun Placeable.at(x: Int) = placeRelative(x, (height - this.height) / 2)
            placedLead.at(0)
            placedSlot.at(placedLead.width + between)
            placedEnd.at(width - placedEnd.width)
        }
    }
}

/** `.navLink { padding-inline }` on a touch tablet: 0.2rem, 0.5rem from 64rem, 0.85rem from 80rem (topbar.module.css:74, :470, :485-488). */
internal fun navLinkPadding(viewportWidth: Int): Dp = when {
    viewportWidth < 1024 -> 3.2.dp
    viewportWidth < 1280 -> 8.dp
    else -> 13.6.dp
}

/** `.navLink { font-size }`: 0.8125rem up to 77rem on a touch tablet, else 0.875rem (topbar.module.css:75, :470). */
internal fun navLinkFontRem(viewportWidth: Int): Float = if (viewportWidth <= 1232) 0.8125f else 0.875f

/**
 * `.navLink`: the bar's height, [navLinkPadding], `--muted` 600. The current destination is `--ink-strong`. In Liquid Glass it
 * is a filled pill inside the bar's 1px border (`--glass-active-fill`, 1px `--glass-active-border`, no underline;
 * liquid-glass.css:230-240); Classic draws a 2px underline seated on the bar's bottom edge (`bottom: -1px`, inset by the
 * padding, top corners 2px; topbar.module.css:106-115). `aria-current` is its selected state, so colour is not the only cue.
 * An unavailable one (`aria-disabled`) is at 0.5 opacity and says why.
 */
@Composable
private fun RowScope.NavLink(
    label: String,
    active: Boolean,
    host: (() -> Unit)?,
    reason: String,
    viewportWidth: Int,
    modifier: Modifier = Modifier,
) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val focused by interaction.collectIsFocusedAsState()
    val enabled = host != null
    val classic = t.style == VisualStyle.Classic
    val pill = active && !classic
    val padding = navLinkPadding(viewportWidth)
    val ink = when {
        active || (enabled && pressed) -> t.css.inkStrong
        else -> t.muted
    }
    Box(
        modifier
            .fillMaxHeight()
            .clickable(interaction, indication = null, enabled = enabled, role = Role.Button) { host?.invoke() }
            .semantics {
                if (active) selected = true
                if (!enabled) stateDescription = reason
            }
            .focusRing(focused, if (pill) LiquidGlassShapes.pill else RoundedCornerShape(t.radiusSm), t.violet)
            .drawBehind {
                if (!active) return@drawBehind
                if (pill) {
                    val edge = 1.dp.toPx()
                    val box = Size(size.width, size.height - 2 * edge)
                    drawRoundRect(t.css.glassActiveFill, Offset(0f, edge), box, CornerRadius(box.height / 2))
                    drawRoundRect(
                        t.css.glassActiveBorder,
                        Offset(edge / 2, edge * 1.5f),
                        Size(box.width - edge, box.height - edge),
                        CornerRadius((box.height - edge) / 2),
                        style = Stroke(edge),
                    )
                    return@drawBehind
                }
                val inset = padding.toPx()
                val h = 2.dp.toPx()
                val r = CornerRadius(2.dp.toPx())
                // Classic: the whole 2px shows, on the bar's own rule (`bottom: -1px`).
                val rect = RoundRect(inset, size.height - h, size.width - inset, size.height, r, r, CornerRadius.Zero, CornerRadius.Zero)
                drawPath(Path().apply { addRoundRect(rect) }, t.violet)
            }
            .padding(horizontal = padding),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            color = ink,
            maxLines = 1,
            style = cssText(type.ui, navLinkFontRem(viewportWidth), 600),
            modifier = if (enabled) Modifier else Modifier.alpha(0.5f),
        )
    }
}

/**
 * `.iconButton`: a 2.75rem square, `--radius-sm`, transparent with `--muted` ink; held (the web's
 * hover) or [lit] (the open menu's trigger, `aria-expanded`) it takes `--graphite-raised` and
 * `--white`.
 */
@Composable
internal fun TopbarIconKey(
    onClick: () -> Unit,
    icon: ImageVector,
    iconSize: Dp,
    contentDescription: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    lit: Boolean = false,
    stateDescription: String? = null,
    overlay: (@Composable androidx.compose.foundation.layout.BoxScope.() -> Unit)? = null,
) {
    val t = LocalTetherTokens.current
    val look: (KeyState) -> ChromeLook = { state ->
        when {
            state == KeyState.Disabled -> ChromeLook(Color.Transparent, Color.Transparent, t.muted, emptyList(), t.radiusSm, alpha = 0.5f)
            state == KeyState.Pressed || lit -> ChromeLook(t.graphiteRaised, Color.Transparent, t.white, emptyList(), t.radiusSm)
            else -> ChromeLook(Color.Transparent, Color.Transparent, t.muted, emptyList(), t.radiusSm)
        }
    }
    ChromeIconKey(
        onClick = onClick,
        icon = icon,
        contentDescription = contentDescription,
        look = look,
        width = 44.dp,
        height = 44.dp,
        iconSize = iconSize,
        enabled = enabled,
        stateDescription = stateDescription,
        modifier = modifier,
        overlay = overlay,
    )
}

/**
 * `.connection` (role="status"): ShieldCheck while connected, else RotateCcw turning once per
 * 1.2s (static under reduced motion), and the word at 600 0.8rem; `--running` while connected,
 * else `--muted`. Below 23rem the word is visually hidden but still read ([showWord]). The words
 * are the app's own constants: no server text reaches the bar.
 */
@Composable
internal fun ConnectionReadout(link: LinkReadout, showWord: Boolean) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val ink = if (link == LinkReadout.Connected) t.css.running else t.muted
    val reduced = LocalReducedMotion.current
    val angle by if (link == LinkReadout.Connected || reduced) {
        remember { mutableFloatStateOf(0f) }
    } else {
        rememberInfiniteTransition(label = "link").animateFloat(
            0f,
            360f,
            infiniteRepeatable(tween(1_200, easing = LinearEasing), RepeatMode.Restart),
            label = "linkSpin",
        )
    }
    Row(
        Modifier
            .heightIn(min = 44.dp)
            .widthIn(min = if (showWord) 0.dp else 36.dp)
            .padding(horizontal = 4.dp)
            .semantics {
                contentDescription = link.word
                liveRegion = LiveRegionMode.Polite
            }
            .testTag(ShellTags.ConnectionReadout),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.2.dp, Alignment.CenterHorizontally),
    ) {
        Icon(
            if (link == LinkReadout.Connected) TetherIcons.ShieldCheck else TetherIcons.RotateCcw,
            contentDescription = null,
            tint = ink,
            modifier = Modifier.size(15.dp).rotate(angle),
        )
        if (showWord) {
            Text(
                link.word,
                color = ink,
                maxLines = 1,
                modifier = Modifier.clearAndSetSemantics { },
                style = cssText(type.ui, 0.8f, 600),
            )
        }
    }
}

// ── Menu parts ───────────────────────────────────────────────────────────────

/**
 * `.menuItem`: 2.75rem, `0.45rem 0.75rem`, gap 0.7rem, `--radius-sm`, `--ink` 600 0.84rem, the
 * glyph 16px `--muted`; held (hover) `--graphite-raised` / `--white`. The current destination is
 * `--violet` behind a 3px × 1.1rem bar (`.menuItemActive::before`). Unavailable: `--faint`, the
 * reason in a 0.7rem / 500 hint under the label (`.menuHint`).
 */
@Composable
internal fun MenuItem(
    label: String,
    icon: ImageVector?,
    host: (() -> Unit)?,
    reason: String?,
    modifier: Modifier = Modifier,
    active: Boolean = false,
    stateDescription: String? = null,
    trailing: (@Composable () -> Unit)? = null,
    /** A second line under the label whether or not the row is available (topbar.tsx `action.hint`). */
    hint: String? = null,
    /** `.menuItemDanger`: End session (faint once unavailable). */
    danger: Boolean = false,
    /** The glyph for a copied row: `--muted` still, the row decides. */
    iconTint: Color? = null,
    /** The web's chip hides its visible word from the name (`aria-hidden` span + aria-label): the row's own description is then the whole name, never read twice. */
    labelOutOfName: Boolean = false,
) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val focused by interaction.collectIsFocusedAsState()
    val enabled = host != null
    val shape = RoundedCornerShape(t.radiusSm)
    val ink = when {
        !enabled -> t.faint
        danger -> t.danger
        active -> t.violet
        pressed || focused -> t.white
        else -> t.ink
    }
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .cssSurface(shape, if (enabled && (pressed || focused)) t.graphiteRaised else Color.Transparent)
            // aria-disabled rather than disabled: the item stays reachable so its reason is read.
            .clickable(interaction, indication = null, role = Role.Button) { host?.invoke() }
            .semantics {
                if (active) selected = true
                if (!enabled) disabled()
                stateDescription?.let { this.stateDescription = it }
            }
            .padding(horizontal = 12.dp, vertical = 7.2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(11.2.dp),
    ) {
        if (active) {
            // `::before`: 3px × 1.1rem, radius 2px, `margin-right: -0.2rem` (0.5rem from the label).
            Box(Modifier.width(3.dp).height(17.6.dp).cssSurface(RoundedCornerShape(2.dp), t.violet))
        }
        if (icon != null) Icon(icon, contentDescription = null, tint = if (!enabled) t.faint else if (danger) t.danger else iconTint ?: t.muted, modifier = Modifier.size(16.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.6.dp)) {
            Text(label, color = ink, maxLines = 1, style = cssText(type.ui, 0.84f, 600), modifier = if (labelOutOfName) Modifier.clearAndSetSemantics { } else Modifier)
            val line = hint ?: reason.takeIf { !enabled }
            if (line != null) {
                Text(line, color = t.faint, style = cssText(type.ui, 0.7f, 500))
            }
        }
        trailing?.invoke()
    }
}

/** `.menuSeparator`: 1px `--line`, `margin: 0.3rem 0.4rem`. */
@Composable
internal fun MenuSeparator() {
    val t = LocalTetherTokens.current
    Box(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 6.4.dp, vertical = 4.8.dp)
            .height(1.dp)
            .drawBehind { drawRect(t.line) },
    )
}

/**
 * `.itemBadge`: the warning count at the item's end, a 1.1rem pill, `--brick` with `--accent-ink`
 * 700 0.62rem tabular figures ("9+" past nine). Its count is also the item's state description.
 */
@Composable
internal fun ItemBadge(count: Int) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    Box(
        Modifier
            .heightIn(min = 17.6.dp)
            .widthIn(min = 17.6.dp)
            .cssSurface(RoundedCornerShape(percent = 50), t.brick)
            .padding(horizontal = 4.8.dp)
            .clearAndSetSemantics { },
        contentAlignment = Alignment.Center,
    ) {
        Text(if (count > 9) "9+" else "$count", color = t.accentInk, textAlign = TextAlign.Center, style = cssText(type.ui, 0.62f, 700, lineHeight = 1f))
    }
}

// ── Brand ────────────────────────────────────────────────────────────────────

/**
 * `.brand`: the molded round cap with the violet needle and the etched TETHER wordmark
 * (globals.css 10877-10886); Studio: the accent tile with a white slash and a lower-cased
 * "tether" (studio.css 250, 282-285, 437-438). The accessible name is "Tether" (`aria-label`).
 */
@Composable
internal fun TopbarBrand(
    modifier: Modifier = Modifier,
    /** Studio from 48rem: the 1.24rem wordmark and 1.85rem tile (studio.css 282-283), not the phone's. */
    studioDesktop: Boolean = false,
    ink: Color? = null,
) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    Row(
        modifier.clearAndSetSemantics {
            contentDescription = "Tether"
            heading()
        },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (!studioDesktop) 8.dp else 11.2.dp),
    ) {
        BrandMark(t, if (studioDesktop) 29.6.dp else 25.6.dp)
        Text(
            "tether",
            color = ink ?: t.white,
            maxLines = 1,
            style = when {
                // r2: each skin its own wordmark; only Studio has a desktop size.
                studioDesktop -> cssText(type.ui, 1.24f, 770, trackingEm = -0.04f)
                else -> cssText(type.ui, 1.1f, 770, trackingEm = -0.04f)
            },
        )
    }
}

@Composable
internal fun BrandMark(t: TetherTokens, studioSize: Dp = 25.6.dp) {
    // 1.6rem tile (1.85rem from 48rem), 0.58rem radius, --accent; bars 0.19×0.72rem, 3px radius, white, both opaque.
    val shape = RoundedCornerShape(9.28.dp)
    Canvas(Modifier.size(studioSize).cssSurface(shape, t.accent)) {
        drawNeedle(Color.White, 3.04.dp.toPx(), 11.52.dp.toPx(), 3.dp.toPx(), -3.52.dp.toPx(), 5.12.dp.toPx(), 1f)
    }
}

/**
 * The two `<i>` bars: centred, `transform: rotate(32deg) translateY(d)` — the translation runs
 * along the rotated axis, so the bars are drawn in the rotated frame.
 */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawNeedle(
    color: Color,
    w: Float,
    h: Float,
    r: Float,
    d1: Float,
    d2: Float,
    secondAlpha: Float,
) {
    val c = center
    val radius = CornerRadius(minOf(r, w / 2f))
    rotate(32f, c) {
        drawRoundRect(color, Offset(c.x - w / 2f, c.y - h / 2f + d1), Size(w, h), radius)
        drawRoundRect(color.copy(alpha = color.alpha * secondAlpha), Offset(c.x - w / 2f, c.y - h / 2f + d2), Size(w, h), radius)
    }
}

/**
 * `.badge` on the menu trigger: a 1.1rem pill at `top: 0.35rem; right: 0.3rem`, `--brick` with
 * `--accent-ink` 700 0.62rem ("9+" past nine). The count is also in the trigger's name, so it is
 * never carried by the red dot alone. r2: drawn at its 1× size at every font scale (its legend in
 * dp, not scaled sp), so at a large font it cannot grow over the trigger's glyph; the scaled
 * count is read in the trigger's name and printed in the menu's Health item.
 */
@Composable
internal fun WarningBadge(count: Int, modifier: Modifier) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val legend = with(androidx.compose.ui.platform.LocalDensity.current) { (0.62f * 16f).dp.toSp() }
    Box(
        modifier
            .testTag(ShellTags.WarningBadge)
            .offset(x = (-4.8).dp, y = 5.6.dp)
            .heightIn(min = 17.6.dp)
            .widthIn(min = 17.6.dp)
            .cssSurface(RoundedCornerShape(percent = 50), t.brick)
            .padding(horizontal = 4.8.dp)
            .clearAndSetSemantics { },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            if (count > 9) "9+" else "$count",
            color = t.accentInk,
            textAlign = TextAlign.Center,
            style = cssText(type.ui, 0.62f, 700, lineHeight = 1f).copy(fontSize = legend),
        )
    }
}

private data class Quad(val label: String, val host: (() -> Unit)?, val reason: String, val tag: String)

/**
 * T15.4 r2: the expanded bar's `<nav>`: every [BarItem] is first measured as an unplaced probe at
 * its natural width; the longest prefix that fits whole in the room given (with [gap] between)
 * is composed and placed; the rest is reported to [fold] for the menu. Nothing is ever drawn cut.
 */
@Composable
private fun FoldingNav(
    gap: Dp,
    fold: TopbarFold,
    items: List<BarItem>,
    modifier: Modifier = Modifier,
    item: @Composable (BarItem, probe: Boolean) -> Unit,
) {
    androidx.compose.ui.layout.SubcomposeLayout(modifier) { constraints ->
        val gapPx = gap.roundToPx()
        val height = constraints.maxHeight
        val probe = androidx.compose.ui.unit.Constraints(minHeight = height, maxHeight = height)
        val widths = items.map { entry ->
            subcompose("probe-${entry.name}") { item(entry, true) }.sumOf { it.measure(probe).width }
        }
        var used = 0
        var fits = 0
        for (w in widths) {
            val next = used + (if (fits == 0) 0 else gapPx) + w
            if (next > constraints.maxWidth) break
            used = next
            fits++
        }
        val folded = items.drop(fits).toSet()
        if (fold.folded != folded) fold.folded = folded
        val placeables = items.take(fits).mapIndexed { index, entry ->
            subcompose("item-${entry.name}") { item(entry, false) }
                .map { it.measure(androidx.compose.ui.unit.Constraints.fixed(widths[index], height)) }
        }
        layout(constraints.maxWidth, height) {
            var x = 0
            placeables.forEach { parts ->
                parts.forEach { it.placeRelative(x, 0) }
                x += (parts.maxOfOrNull { it.width } ?: 0) + gapPx
            }
        }
    }
}

/**
 * `.newSession` (topbar.module.css 160-177, 544): `--accent` fill, `--accent-ink` 650 0.8125rem, `--radius-sm`, 2.75rem tall,
 * the plus 15px; phone: "New" (min 2.75rem wide, `0 0.75rem`), wide: "New session" (`0 0.85rem`). Its name is "New session".
 */
@Composable
internal fun NewSessionKey(wide: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(t.radiusSm)
    Row(
        modifier
            .heightIn(min = 44.dp)
            .widthIn(min = 44.dp)
            .focusRing(focused, shape, t.violet)
            .cssSurface(shape, if (pressed) t.css.accentHover else t.css.accent)
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
            .clearAndSetSemantics {
                contentDescription = tr("New session")
                role = Role.Button
                testTag = ShellTags.NewSession
            }
            .padding(horizontal = if (wide) 13.6.dp else 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Icon(TetherIcons.Plus, contentDescription = null, tint = t.css.accentInk, modifier = Modifier.size(15.dp))
        // Whole or not there: a key short of room is the plus alone.
        Droppable(gap = 5.6.dp, least = Int.MAX_VALUE) {
            Text(if (wide) tr("New session") else tr("New"), color = t.css.accentInk, maxLines = 1, style = cssText(type.ui, 0.8125f, 650))
        }
    }
}

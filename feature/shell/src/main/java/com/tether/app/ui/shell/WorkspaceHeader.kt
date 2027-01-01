package com.tether.app.ui.shell

import androidx.compose.foundation.clickable
import com.tether.app.protocol.i18n.tr
import com.tether.app.ui.components.focusRing
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.background
import com.tether.app.ui.components.softShadow
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.semantics.invisibleToUser
import androidx.compose.ui.semantics.text
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import com.tether.app.client.LabelText
import com.tether.app.ui.text.SafeText
import com.tether.app.ui.text.codeDirection
import com.tether.app.ui.text.codeLabel
import com.tether.app.ui.text.proseDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.tether.app.protocol.model.AgentSession
import com.tether.app.ui.components.CssBorder
import com.tether.app.ui.components.KeyClasses
import com.tether.app.ui.components.KeyState
import com.tether.app.ui.components.TetherKey
import com.tether.app.ui.components.SpinnerRing
import com.tether.app.ui.components.FreshnessChip
import com.tether.app.ui.components.TetherStatusPill
import com.tether.app.ui.components.cssSurface
import com.tether.app.ui.components.hardShadow
import com.tether.app.ui.components.statusToneOf
import com.tether.app.ui.components.swallowTaps
import com.tether.app.ui.icons.TetherIcons
import com.tether.app.ui.theme.CssShadow
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.theme.LocalTetherTypography
import com.tether.app.ui.util.compactPath
import com.tether.app.ui.util.statusCopy

/**
 * What the header asks of its context gauge. Below 100rem the gauge is the telemetry panel's
 * handle: [open] is its pressed state (`aria-pressed`) and [onToggle] opens / collapses the panel.
 * Where the inspector column owns the readings (≥ 100rem) both are null: the gauge is a quiet,
 * tooltip-only indicator (dashboard.tsx:74-82). [showLabel] prints "NN% ctx" from 48rem ([ctxPill]: the expanded header's hairline pill, studio.css:1935).
 */
data class GaugeHost(val open: Boolean?, val onToggle: (() -> Unit)?, val showLabel: Boolean, val pill: Boolean = false, val ctxPill: Boolean = false)

/** The context-gauge slot in the header's action cluster (T4.3's `ContextGauge`). */
typealias GaugeSlot = @Composable (host: GaugeHost) -> Unit

/**
 * ta-7njx (W23, B1-B3) as amended by W8-AND0 and W9-H0 (design-director APPROVE; owner ruling 2026-11-29): how far the
 * expanded header's action cluster has yielded so that the cluster stays whole in the window and the status pill stays
 * whole and uncovered. Reach keys on the one variable that makes the app's text wider than the web's (font scale above 1.0)
 * and is inert at 1.0. Identity applies at every font scale: the app's cluster at 1.0 is wider than the web's, which at 48rem and
 * up yields by its own container width. End session is the links menu's last row at every width (workspace-header.tsx:249-261), never a key here. Each state is one the web's CSS names.
 *
 * Two constraints, in this order:
 *  1. Reach (B2, font scale above 1.0 only): [step] is the first of these whose cluster, dial included, fits [room]; the
 *     order gives up the least reach first.
 *     * [STEP_FULL] (0): the web's desktop cluster.
 *     * [STEP_TELEMETRY_WORDLESS] (1): the ctx pill stops printing "NN% ctx" (studio.css:1952-1961, the container rule); the gauge stays the handle.
 *     * [STEP_PIN_IN_MENU] (2): Pin moves into the "Session links" menu (globals.css 11068-11070).
 *  2. Identity (W8-AND0; every font scale since W9-H0): the cluster starts at least space-lg right of the identity floor
 *     (the pencil, the status pill and the badge, with the leading name at its minimum width: its first grapheme and "…", or
 *     the whole name if that is narrower). The leading name is the workspace's, with its "/" (GH #327; owner ruling 2026-12-23
 *     "same as the web": the session name has no minimum); without a workspace name it is the session's (2026-11-29 18:45, W10a-A). If it does not, the dial leaves the bar first
 *     ([dialOnBar] false, the web's `.session-elapsed { display: none }`; it costs no reach). Then [step] continues up the same
 *     ladder until the dial-less cluster clears the floor, ending at [STEP_PIN_IN_MENU]. The pill never shrinks, truncates or
 *     wraps, and without a badge it always clears.
 *
 * The header measures the states in that order and keeps the first that meets both; the title takes what is left. The
 * menu ([SessionLinksPopover]) reads [pinInMenu] from the same hoisted state.
 */
@Stable
class HeaderFit {
    var step: Int by mutableIntStateOf(STEP_FULL)
        internal set

    /** Whether the elapsed dial is on the bar (false: it left first so the status pill stays uncovered). */
    var dialOnBar: Boolean by mutableStateOf(true)
        internal set

    /** Whether the bar's Pin has moved into the "Session links" menu. */
    val pinInMenu: Boolean get() = step >= STEP_PIN_IN_MENU

    companion object {
        const val STEP_FULL = 0
        const val STEP_TELEMETRY_WORDLESS = 1
        const val STEP_PIN_IN_MENU = 2
    }
}

/** The elapsed-dial slot, first in the expanded header's rail (T4.3's `SessionDial`). */
typealias DialSlot = @Composable (session: AgentSession) -> Unit

/**
 * The statusline slot inside the "Session links" popover (T4.3's `SessionStatusline`): right-aligned
 * on phones, left-aligned from 48rem ([expanded]).
 */
typealias StatuslineSlot = @Composable (expanded: Boolean) -> Unit

/** The header's host actions (workspace-header.tsx props). */
data class WorkspaceHeaderActions(
    val onRename: () -> Unit,
    val onEndSession: () -> Unit,
    val onTogglePinned: () -> Unit,
    val onCopyPath: () -> Unit,
    val onCopyTetherId: () -> Unit,
    /** workspace-header.tsx `onCopyResumeCommand` (v52): copies [AgentSession.resumeCommand]. */
    val onCopyResumeCommand: () -> Unit = {},
    /** #273: the menu's Hand over row (null / Hidden: not drawn). Enabled opens the host's confirmation; Blocked says why. */
    val handover: com.tether.app.client.Handover.MenuState? = null,
    val onHandOver: () -> Unit = {},
    /** W34 (v151): the Stop handover row (no confirm). */
    val onStopHandover: () -> Unit = {},
    /** GH #287 (dashboard.tsx:2378): the menu's "Restart engine…" row (null = no row); disabled while the dry run blocks it. */
    val restart: com.tether.app.protocol.helpers.RestartEngineUi.MenuRow? = null,
    /** dashboard.tsx:2363 `openRestartPanel`: the press opens the chat's confirm panel. */
    val onRestartEngine: () -> Unit = {},
    /** dashboard.tsx:2403 `onMenuOpen`: the dry-run check, once per opening of the `⋯` menu. */
    val onMenuOpen: () -> Unit = {},
)

/**
 * `<header className="workspace-header">` (components/workspace-header.tsx): one identity row —
 * name, rename pencil, status pill — and the action cluster.
 *
 * Phone ([expanded] false): the context gauge ([gauge], T4.3), the "Session links" trigger and
 * End session. Below 48rem the elapsed dial is hidden (`.session-elapsed { display: none }`), the
 * pin key moves into the links popover; the meta strip only lives
 * in the popover ([SessionLinksPopover]).
 *
 * Expanded (≥ 48rem, T4.2): the rail gains the dial ([dial]), the gauge is the "NN% ctx" pill (and sits before the dial, workspace-header.tsx:160-168), the
 * pin key returns with its word (globals.css 4019-4021,
 * 4117-4121, 11882). The title is 1.05rem / 720 / -0.022em (11157 + 11859); the bar keeps
 * `space-sm space-lg` (11858 outranks 11156 by source order) and adds the nameplate's soft shade
 * into the bay (11142-11145; the phone override 11720 drops it). The ta-4l2e compact geometry
 * paints the bottom rule inside the 44dp action row, with no generic vertical padding.
 * [workspaceName] and "/" stand before the session name (GH #327, workspace-header.tsx:138); the phone never draws them (its
 * bar carries the workspace on the status line).
 *
 * Material: flat `--graphite`, `1px --line`, `padding: space-sm space-md` (studio.css 351, 450).
 */
@Composable
fun WorkspaceHeader(
    session: AgentSession,
    /** workspace-header.tsx `workspaceName`: the session's folder name (MainShell's `sessionWorkspaceName`), expanded only; null or blank draws no "/" either. */
    workspaceName: String?,
    telemetryOpen: Boolean,
    linksOpen: Boolean,
    onToggleTelemetry: () -> Unit,
    onToggleLinks: () -> Unit,
    actions: WorkspaceHeaderActions,
    modifier: Modifier = Modifier,
    gauge: GaugeSlot = { host -> TelemetryHandlePlaceholder(host.open == true, host.onToggle ?: {}) },
    expanded: Boolean = false,
    /** Expanded only: whether the gauge is the panel's handle (false where the inspector column shows). */
    gaugeIsHandle: Boolean = true,
    dial: DialSlot? = null,
    /** T9.2 (workspace-header.tsx:113): the DeepSeek peak badge after the status pill (nothing when it does not apply). */
    badge: (@Composable () -> Unit)? = null,
    /** ta-7njx: the cluster's yield state, shared with the "Session links" menu (the shell hoists it). */
    fit: HeaderFit = remember { HeaderFit() },
    /** #273: the "Session links" trigger's focus handle (a closed Hand over dialog returns focus to it). */
    linksFocus: androidx.compose.ui.focus.FocusRequester? = null,
) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val edge = t.line
    val shadows = emptyList<CssShadow>()
    val padH = when {
        expanded -> 28.dp
        else -> t.css.spaceMd
    }
    val freshness = LocalShellFreshness.current
    val sync = freshness.syncStates[session.id]
    Column(
        modifier
            .fillMaxWidth()
            .zIndex(1f) // `position: relative; z-index: 1` — the shade paints over the stage
            .cssSurface(RectangleShape, t.graphite, shadows = shadows)
            .drawBehind { drawRect(edge, Offset(0f, size.height - 1.dp.toPx()), Size(size.width, 1.dp.toPx())) }
            // The side padding is the row's own (below): the action cluster may run over it, as on the web,
            // and a touch there must still reach the cluster.
            .testTag(ShellTags.WorkspaceHeader),
    ) {
    // `.workspace-header` is a flex COLUMN: under Studio's 5rem min-height the row sits at the top.
    // `.workspace-header-main`: space-between, gap space-lg (Studio phone 0.5rem).
    // `.workspace-title-row`: gap space-md (Studio phone 0.4rem); the pencil pulls in by
    // `calc(var(--space-md) * -0.5)`.
    val titleGap = if (!expanded) 6.4.dp else t.css.spaceMd
    // The title as drawn (ta-28i label rule, its content's direction); the row measures it for the minimum title.
    val titleName = LabelText.title(session.name)
    // GH #327 (studio.css:1964-2012): from 48rem the workspace leads, big and bold, and the session name is smaller and regular.
    val crumb = if (expanded) LabelText.title(workspaceName.orEmpty()) else ""
    val crumbStyle = cssText(type.ui, 1f, 740, trackingEm = -0.025f, lineHeight = 1.45f).copy(textDirection = codeDirection)
    val titleStyle = when {
        crumb.isNotEmpty() -> cssText(type.ui, 0.85f, 400, trackingEm = 0f, lineHeight = 1.45f)
        expanded -> cssText(type.ui, 1.12f, 740, trackingEm = -0.025f, lineHeight = 1.45f)
        else -> cssText(type.ui, 0.925f, 740, trackingEm = -0.025f, lineHeight = 1.45f)
    }.copy(textDirection = proseDirection)
    HeaderMainRow(
        sidePadding = padH,
        mainGap = if (!expanded) 8.dp else t.css.spaceLg,
        titleGap = titleGap,
        hasBadge = badge != null,
        reachYields = expanded && LocalDensity.current.fontScale > 1.0f,
        identityYields = expanded,
        titleName = titleName,
        titleStyle = titleStyle,
        crumbName = crumb,
        crumbStyle = crumbStyle,
        fit = fit,
        crumb = { SessionTitle(name = crumb, color = t.white, style = crumbStyle, textTag = HeaderWorkspaceTextTag, isHeading = false) },
        // `aria-hidden="true"`: the "/" is drawn, never read.
        separator = { Text("/", color = t.muted, maxLines = 1, style = cssText(type.mono, 0.85f, 400), modifier = Modifier.clearAndSetSemantics { testTag = HeaderWorkspaceSepTag }) },
        title = {
            // ta-28i: the session's title by the label rule, in its content's direction.
            SessionTitle(name = titleName, color = t.white, style = titleStyle)
        },
        rename = { RenameKey(actions.onRename) },
        pill = {
            // T13.2: from a list that is not live the pill says "Was running" on a faint still dot,
            // never the spinner or the violet waiting ping (SYNC_DESIGN §4.2). The age is the
            // freshness chip's, under the row: here it would crowd out the name at a large font.
            val (pillLabel, pillTone) = com.tether.app.ui.chat.sessionStatusPill(session, freshness.listLive, freshness.now.takeIf { it > 0 } ?: System.currentTimeMillis())
            TetherStatusPill(label = pillLabel, tone = pillTone, modifier = Modifier.testTag(ShellTags.StatusPill))
        },
        badge = badge,
        cluster = { step, dialOnBar ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(t.css.spaceSm),
            ) {
                val handle = !expanded || gaugeIsHandle
                gauge(
                    GaugeHost(
                        open = if (handle) telemetryOpen else null,
                        onToggle = if (handle) onToggleTelemetry else null,
                        showLabel = expanded && step < HeaderFit.STEP_TELEMETRY_WORDLESS,
                        ctxPill = expanded,
                    ),
                )
                // workspace-header.tsx:168-171: gauge, dial, Pin, then the Session links key LAST.
                if (expanded && dial != null && dialOnBar) Box(Modifier.testTag(ShellTags.Dial)) { dial(session) }
                if (expanded && step < HeaderFit.STEP_PIN_IN_MENU) PinKey(session.pinned, actions.onTogglePinned)
                ChromeIconKey(
                    onClick = onToggleLinks,
                    icon = TetherIcons.Ellipsis,
                    contentDescription = tr("Session links"),
                    stateDescription = if (linksOpen) tr("Open", ctx = "state") else null,
                    look = rememberIconLook(t.ink, t.radiusSm),
                    width = 44.dp,
                    height = 44.dp,
                    iconSize = 18.dp,
                    modifier = (if (linksFocus != null) Modifier.focusRequester(linksFocus) else Modifier).testTag(ShellTags.LinksKey),
                )
            }
        },
    )
    // T13.2: how current this session's copy is (nothing while Live).
    FreshnessChip(sync, freshness.now, Modifier.padding(start = padH, end = padH, top = t.css.spaceXs).testTag(ShellTags.FreshnessChip))
    }
}

/**
 * `.workspace-header-main` with the web's flex (ta-0af6; globals.css 1107-1149, 2635; the web at 29537e0, measured):
 * the session title is the only thing that shrinks, down to 0 (`h1 { min-width: 0; overflow: hidden }`). The pencil, the
 * status pill and the badge are `flex: 0 0 auto` and keep their size. The action cluster
 * (`.workspace-actions`, `flex: 0 0 auto`, intrinsic width) is later in the DOM and starts at
 * `max(contentLeft + gap, contentRight - clusterWidth)`. On the expanded header, at every font scale, the cluster never starts
 * left of the identity floor (pencil, pill, badge) plus the gap, so the pill is never under it. The dial leaves first, then
 * the [HeaderFit] ladder (W8-AND0, W9-H0). Above 1.0 the cluster also yields so that the cluster stays whole inside the
 * window (ta-7njx B2); at 1.0 reach never yields, and once the floor clears the cluster also sits inside the right padding.
 * The phone header never yields: there the pill can still run under the cluster.
 * The identity floor includes the minimum title (the first grapheme + "…" as drawn, or the whole name if narrower; 0 for an
 * empty name): something else yields first. If even [HeaderFit.STEP_PIN_IN_MENU] cannot give it, the title takes what is left.
 *
 * With a [crumbName] (GH #327, studio.css:1958-1986, 2012) the row starts with the workspace and "/". The session name then
 * yields first and entirely (the web's shrink weight 1000000 against 1), and only then the workspace, so the minimum in the
 * floor is the workspace's and its "/", not the session's. Where even the last step leaves the workspace nothing, its "/" goes
 * with it. The web keeps the text of a name drawn at zero width in the accessibility tree; Compose drops a zero-width node
 * from it, so such a name is carried by a [HeaderSlot.Spoken] node over the "/" (or, when that is
 * gone too, over the row's start padding and the pencil's gap: a node in the 6 dp gap alone is under the pencil's 48 dp touch area).
 * The row spans the header's full width and applies [sidePadding] itself so that any overrun stays inside its bounds
 * (a touch there still reaches the cluster).
 */
@Composable
private fun HeaderMainRow(
    sidePadding: Dp,
    mainGap: Dp,
    titleGap: Dp,
    hasBadge: Boolean,
    reachYields: Boolean,
    identityYields: Boolean,
    titleName: String,
    titleStyle: TextStyle,
    crumbName: String,
    crumbStyle: TextStyle,
    fit: HeaderFit,
    crumb: @Composable () -> Unit,
    separator: @Composable () -> Unit,
    title: @Composable () -> Unit,
    rename: @Composable () -> Unit,
    pill: @Composable () -> Unit,
    badge: (@Composable () -> Unit)?,
    cluster: @Composable (step: Int, dialOnBar: Boolean) -> Unit,
) {
    val measurer = rememberTextMeasurer()
    val hasCrumb = crumbName.isNotEmpty()
    var titleGone by remember { mutableStateOf(false) }
    var crumbGone by remember { mutableStateOf(false) }
    SubcomposeLayout(modifier = Modifier.fillMaxWidth()) { constraints ->
        val unbounded = Constraints(0, Constraints.Infinity, 0, Constraints.Infinity)
        val padPx = sidePadding.roundToPx()
        val gapPx = mainGap.roundToPx()
        val titleGapPx = titleGap.roundToPx()
        // The pencil pulls in by half a space-md: the gap before it is titleGap - 6.
        val renameGapPx = (titleGap - 6.dp).roundToPx()
        val width = constraints.maxWidth
        val contentL = padPx
        val contentR = width - padPx
        // ta-7njx: the cluster at the first step whose width fits `room`, from its own floor to 8 dp inside the edge. Only
        // above font scale 1.0 (reachYields, see [HeaderFit]); the identity floor below runs at every scale (W9-H0).
        val room = width - 8.dp.roundToPx() - (contentL + gapPx)
        fun naturalWidth(text: String, style: TextStyle) = if (text.isEmpty()) 0 else measurer.measure(text, style, softWrap = false, maxLines = 1).size.width
        // The narrower of the whole name and its first grapheme + "…" as drawn (the two widths SessionTitle itself compares).
        fun minWidth(text: String, style: TextStyle) = if (text.isEmpty()) 0 else minOf(naturalWidth(text, style), naturalWidth(firstGrapheme(text) + "…", style))
        // The slots compose in DOM order (workspace, "/", title, pencil, pill, badge, cluster), so reading and draw order match the web's.
        val crumbM = if (hasCrumb) subcompose(HeaderSlot.Crumb) { Box(Modifier.layoutId(HeaderSlot.Crumb).then(if (crumbGone) Modifier.clearAndSetSemantics {} else Modifier)) { crumb() } }.first() else null
        val sepP = if (hasCrumb) subcompose(HeaderSlot.Separator) { Box(Modifier.layoutId(HeaderSlot.Separator)) { separator() } }.first().measure(unbounded) else null
        val spokenM = if (hasCrumb) subcompose(HeaderSlot.Spoken) {
            val lost = listOfNotNull(crumbName.takeIf { crumbGone }, titleName.takeIf { titleGone }).joinToString(", ")
            Box(if (lost.isEmpty()) Modifier else Modifier.semantics { if (titleGone) heading(); text = AnnotatedString(lost) })
        }.first() else null
        val titleM = subcompose(HeaderSlot.Title) { Box(Modifier.layoutId(HeaderSlot.Title).then(if (hasCrumb && titleGone) Modifier.clearAndSetSemantics {} else Modifier)) { title() } }.first()
        val renameM = subcompose(HeaderSlot.Rename) { Box(Modifier.layoutId(HeaderSlot.Rename)) { rename() } }.first()
        val pillM = subcompose(HeaderSlot.Pill) { Box(Modifier.layoutId(HeaderSlot.Pill)) { pill() } }.first()
        val badgeM = if (badge != null) subcompose(HeaderSlot.Badge) { Box(Modifier.layoutId(HeaderSlot.Badge)) { badge() } }.first() else null
        // A step measured on the way to the kept one stays composed (never placed) until the next pass drops it; its
        // semantics are cleared meanwhile, so the tree only ever carries the kept step's keys.
        fun measureCluster(s: Int, dialOn: Boolean) = subcompose(s * 2 + (if (dialOn) 1 else 0)) {
            val kept = fit.step == s && fit.dialOnBar == dialOn
            Box(Modifier.layoutId(HeaderSlot.Cluster).then(if (kept) Modifier else Modifier.clearAndSetSemantics {})) { cluster(s, dialOn) }
        }.first().measure(unbounded)
        val renameP = renameM.measure(unbounded)
        val pillP = pillM.measure(unbounded)
        val badgeP = badgeM?.measure(unbounded)
        // `.workspace-title-sep { margin-inline: -0.15rem }`: 2.4 dp less than the row's gap on each side.
        val sepGapPx = (titleGap - 2.4.dp).roundToPx()
        val sepSpan = if (sepP != null) sepGapPx + sepP.width + sepGapPx else 0
        // The minimum name in the floor wherever the identity ladder runs: the workspace's with its "/" (the session name has
        // none then), else the session's (W10a-A, owner ruling 2026-11-29 18:45).
        val minNamePx = when {
            !identityYields -> 0
            hasCrumb -> minWidth(crumbName, crumbStyle) + sepSpan
            else -> minWidth(titleName, titleStyle)
        }
        // W8-AND0: the identity floor, the leading name at its minimum width, plus the gap to the cluster.
        val floorX = contentL + minNamePx + renameGapPx + renameP.width + titleGapPx + pillP.width +
            (if (badgeP != null) titleGapPx + badgeP.width else 0) + gapPx
        fun clusterLeft(w: Int) = maxOf(contentL + gapPx, contentR - w)
        var step = HeaderFit.STEP_FULL
        var dialOn = true
        var clusterP = measureCluster(step, dialOn)
        while (reachYields && clusterP.width > room && step < HeaderFit.STEP_PIN_IN_MENU) {
            step++
            clusterP = measureCluster(step, dialOn)
        }
        if (identityYields && clusterLeft(clusterP.width) < floorX) {
            dialOn = false
            clusterP = measureCluster(step, dialOn)
            while (clusterLeft(clusterP.width) < floorX && step < HeaderFit.STEP_PIN_IN_MENU) {
                step++
                clusterP = measureCluster(step, dialOn)
            }
        }
        if (fit.step != step) fit.step = step
        if (fit.dialOnBar != dialOn) fit.dialOnBar = dialOn
        val clusterX = maxOf(contentL + gapPx, contentR - clusterP.width)
        val rowW = maxOf(0, clusterX - gapPx - contentL)
        val kids = renameGapPx + renameP.width + titleGapPx + pillP.width + (if (badgeP != null) titleGapPx + badgeP.width else 0)
        val namesW = maxOf(0, rowW - kids)
        // The session name shrinks first, to 0, and only then the workspace name.
        val crumbNatural = naturalWidth(crumbName, crumbStyle)
        val crumbW = minOf(crumbNatural, maxOf(0, namesW - sepSpan))
        val crumbShown = crumbW > 0
        val titleW = if (hasCrumb) maxOf(0, namesW - sepSpan - crumbNatural) else namesW
        val crumbP = crumbM?.measure(Constraints(crumbW, crumbW, 0, Constraints.Infinity))
        val titleP = titleM.measure(Constraints(0, titleW, 0, Constraints.Infinity))
        val lostTitle = hasCrumb && titleP.width == 0 && titleName.isNotEmpty()
        val lostCrumb = hasCrumb && !crumbShown
        if (titleGone != lostTitle) titleGone = lostTitle
        if (crumbGone != lostCrumb) crumbGone = lostCrumb
        // Two-level centring, as the web's nested flex rows: the title row inside the main row, its items inside it.
        val titleRowH = maxOf(maxOf(titleP.height, crumbP?.height ?: 0), renameP.height, pillP.height, badgeP?.height ?: 0)
        val spokenP = if (lostTitle || lostCrumb) spokenM?.measure(Constraints.fixed(if (crumbShown) sepSpan else contentL + renameGapPx, titleRowH)) else null
        val height = maxOf(titleRowH, clusterP.height)
        val rowY = Alignment.CenterVertically.align(titleRowH, height)
        layout(width, height) {
            var x = contentL
            if (crumbP != null && sepP != null && crumbShown) {
                crumbP.placeRelative(x, rowY + Alignment.CenterVertically.align(crumbP.height, titleRowH))
                x += crumbP.width
                sepP.placeRelative(x + sepGapPx, rowY + Alignment.CenterVertically.align(sepP.height, titleRowH))
                spokenP?.placeRelative(x, rowY)
                x += sepSpan
            } else {
                spokenP?.placeRelative(0, rowY)
            }
            titleP.placeRelative(x, rowY + Alignment.CenterVertically.align(titleP.height, titleRowH))
            x += titleP.width + renameGapPx
            renameP.placeRelative(x, rowY + Alignment.CenterVertically.align(renameP.height, titleRowH))
            x += renameP.width + titleGapPx
            pillP.placeRelative(x, rowY + Alignment.CenterVertically.align(pillP.height, titleRowH))
            x += pillP.width
            if (badgeP != null) badgeP.placeRelative(x + titleGapPx, rowY + Alignment.CenterVertically.align(badgeP.height, titleRowH))
            clusterP.placeRelative(clusterX, Alignment.CenterVertically.align(clusterP.height, height))
        }
    }
}

/**
 * `h1 { overflow: hidden; text-overflow: ellipsis }` (ta-m5sy): CSS Overflow 3 never ellipses away the first character of a
 * line ("the first character or atomic inline-level element on a line must be clipped rather than ellipsed"), so a box
 * narrower than "A…" shows the first letter and a clipped "…", never a bare "…" (the web at 914 x 411 draws "A" and the
 * start of "…" in 19.75 px). Wider boxes keep the ordinary end ellipsis. The heading's text stays the full name, as the
 * h1's textContent does; the first grapheme is a grapheme cluster (a decomposed "é" or a ZWJ emoji is one), from the
 * start edge, so right-to-left names follow the same rule.
 */
@Composable
internal fun SessionTitle(
    name: String,
    color: Color,
    style: TextStyle,
    modifier: Modifier = Modifier,
    textTag: String = HeaderTitleTextTag,
    /** The h1; false for the workspace name before it, a plain span on the web. */
    isHeading: Boolean = true,
) {
    val measurer = rememberTextMeasurer()
    BoxWithConstraints(modifier) {
        val available = constraints.maxWidth
        val lead = remember(name) { firstGrapheme(name) }
        val clipped = remember(name, style) { lead + "…" }
        val needsClip = available in 1 until Constraints.Infinity && lead.length < name.length &&
            measurer.measure(name, style, softWrap = false, maxLines = 1).size.width > available &&
            measurer.measure(clipped, style, softWrap = false, maxLines = 1).size.width > available
        if (needsClip) {
            Box(Modifier.semantics { if (isHeading) heading(); text = AnnotatedString(name) }) {
                Text(
                    clipped,
                    color = color,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Clip,
                    style = style,
                    modifier = Modifier.semantics { invisibleToUser() }.testTag(textTag),
                )
            }
        } else {
            Text(
                name,
                color = color,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = style,
                modifier = Modifier.semantics { if (isHeading) heading() }.testTag(textTag),
            )
        }
    }
}

/** The title's drawn text (ta-m5sy), apart from its full-name heading. */
internal const val HeaderTitleTextTag = "shell-header-title-text"

/** The workspace name's drawn text before the session name, and the "/" after it (GH #327). */
internal const val HeaderWorkspaceTextTag = "shell-header-workspace-text"
internal const val HeaderWorkspaceSepTag = "shell-header-workspace-sep"

/** The name's first extended grapheme cluster (UAX #29), so a combining mark or a ZWJ sequence stays whole. */
internal fun firstGrapheme(name: String): String {
    if (name.isEmpty()) return name
    val it = android.icu.text.BreakIterator.getCharacterInstance()
    it.setText(name)
    val end = it.next()
    return if (end == android.icu.text.BreakIterator.DONE) name else name.substring(0, end)
}

private enum class HeaderSlot { Crumb, Separator, Spoken, Title, Rename, Pill, Badge, Cluster }

/**
 * `.pin-session` in the expanded header rail (hidden below 48rem, globals.css 11882): 2.75rem,
 * `--radius-key`, `--muted` glyph + word at 0.74rem, gap `space-sm` (1930-1945, 11193); pinned
 * takes the `--violet-wash` plate and `--violet` ink (8991-8995). Studio flattens the rail's
 * controls (studio.css 364-365), so pinned keeps only the violet ink. `aria-pressed` = pinned.
 */
@Composable
private fun PinKey(pinned: Boolean, onToggle: () -> Unit) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val ink = if (pinned) t.violet else t.muted
    val face = Color.Transparent
    Row(
        Modifier
            .heightIn(min = 44.dp)
            .widthIn(min = 44.dp)
            .cssSurface(RoundedCornerShape(t.radiusKey), face)
            .toggleable(value = pinned, interactionSource = remember { MutableInteractionSource() }, indication = null, role = Role.Button) { onToggle() }
            .semantics { contentDescription = if (pinned) tr("Pinned") else tr("Pin") }
            .testTag(ShellTags.PinKey),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(t.css.spaceSm, Alignment.CenterHorizontally),
    ) {
        Icon(TetherIcons.Pin, contentDescription = null, tint = ink, modifier = Modifier.size(16.dp))
        Text(if (pinned) tr("Pinned") else tr("Pin"), color = ink, maxLines = 1, style = cssText(type.ui, 0.74f, 400))
    }
}

/**
 * `.rename-session`: a 15px pencil in 0.28rem of padding, `--muted`, always visible on touch
 * (`@media (hover: none)`). It has no pressed material on the web (hover/focus only).
 */
@Composable
private fun RenameKey(onRename: () -> Unit) {
    val t = LocalTetherTokens.current
    val look: (KeyState) -> ChromeLook = remember(t) {
        { ChromeLook(Color.Transparent, Color.Transparent, t.muted, emptyList(), t.radiusSm) }
    }
    ChromeIconKey(
        onClick = onRename,
        icon = TetherIcons.Pencil,
        contentDescription = tr("Rename session"),
        look = look,
        width = 23.96.dp,
        height = 23.96.dp,
        iconSize = 15.dp,
        modifier = Modifier.testTag(ShellTags.RenameKey),
    )
}

/**
 * Stand-in for T4.3's `ContextGauge` until it lands: the `.telemetry-button` it renders into
 * (2.75rem square, `--radius-key`, `--muted`; open = `.context-gauge.is-open` violet wash, which
 * Studio's flat rail overrides back to transparent, studio.css 364) around the static lucide
 * gauge the live arc replaced. Name and pressed state follow the web (`aria-pressed`).
 */
@Composable
fun TelemetryHandlePlaceholder(open: Boolean, onToggle: () -> Unit) {
    val t = LocalTetherTokens.current
    val base = rememberIconLook(t.muted, t.radiusKey)
    val look: (KeyState) -> ChromeLook = { state ->
        val l = base(state)
        l.copy(face = Color.Transparent, shadows = emptyList(), ink = if (open) t.violet else t.muted)
    }
    ChromeIconKey(
        onClick = onToggle,
        icon = TetherIcons.Gauge,
        contentDescription = tr("Session telemetry"),
        look = look,
        width = 44.dp,
        height = 44.dp,
        iconSize = 18.dp,
        modifier = Modifier
            .testTag(ShellTags.TelemetryHandle)
            .semantics { toggleableState = ToggleableState(open) },
    )
}

/**
 * `.workspace-links-popover` (`popover="auto"`): fixed at `inset: 6.5rem space-lg auto auto`,
 * `min(24rem, 100vw - 2rem)` wide and at most `calc(100dvh - 8rem)` tall, scrolling past that
 * (`overflow-y: auto`), a `--graphite` card with `1px --line-strong`, `--radius-md` and
 * `--shadow-floating` (globals.css 11861-11885). Light-dismiss: a tap outside closes it. Holds the
 * session's copy controls (the directory, the terminal resume command when the session carries one
 * (v52, between the two as on the web) and the Tether id), the statusline ([statusline], T4.3) and, on phones, the pin key.
 *
 * Expanded (≥ 48rem): the Tether id reads "Copy Tether id" (4123-4131), the pin key stays in the
 * header (11880), and where the inspector column exists the card clears it
 * (`right: calc(var(--inspector-width) + var(--space-lg))`, 11886-11888: pass [endInset]) and the
 * statusline is left out, as the column shows the readings ([showStatusline]).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SessionLinksPopover(
    session: AgentSession,
    workspaceRoot: String?,
    copiedPath: Boolean,
    copiedTetherId: Boolean,
    actions: WorkspaceHeaderActions,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    statusline: StatuslineSlot = {},
    expanded: Boolean = false,
    endInset: Dp? = null,
    showStatusline: Boolean = true,
    /** The resume-command control's confirmation: "Copied resume command" for 1.5 s after a copy. */
    copiedResumeCommand: Boolean = false,
    /** ta-7njx: the expanded header's bar Pin has yielded into this menu ([HeaderFit.pinInMenu]). */
    pinInMenu: Boolean = false,
) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val density = LocalDensity.current
    // dashboard.tsx:2403: the Restart row's dry run is checked once per opening of this menu (the phone's `⋯` does the same).
    LaunchedEffect(Unit) { actions.onMenuOpen() }
    // The web's viewport is the window without the system bars.
    val bars = WindowInsets.systemBars
    val barsTop = with(density) { bars.getTop(this).toDp() }
    val barsBottom = with(density) { bars.getBottom(this).toDp() }
    BoxWithConstraints(modifier.fillMaxSize()) {
        // Light dismiss: no scrim, the whole viewport outside the card closes it.
        Box(
            Modifier
                .fillMaxSize()
                .clickable(remember { MutableInteractionSource() }, indication = null, onClickLabel = tr("Close session links"), onClick = onDismiss),
        )
        val width: Dp = minOf(384.dp, maxWidth - 32.dp)
        val maxCardHeight: Dp = (maxHeight - barsTop - barsBottom - 128.dp).coerceAtLeast(0.dp)
        Column(
            Modifier
                .align(Alignment.TopEnd)
                .offset(x = -(endInset ?: t.css.spaceLg), y = 104.dp)
                .windowInsetsPadding(WindowInsets.statusBars.only(WindowInsetsSides.Top))
                .width(width)
                .heightIn(max = maxCardHeight)
                .cssSurface(RoundedCornerShape(t.radiusMd), t.graphite, CssBorder(1.dp, t.lineStrong), t.css.shadowFloating)
                .swallowTaps() // T14.2: pointer-only, so the menu items stay separate nodes
                .semantics { paneTitle = tr("Session links") }
                .testTag(ShellTags.LinksPopover)
                .padding(1.dp) // the border
                .verticalScroll(rememberScrollState())
                .padding(t.css.spaceLg - 1.dp),
        ) {
            Text(tr("Session links"), color = t.ink, style = cssText(type.ui, 0.8f, 700))
            Spacer(Modifier.height(t.css.spaceSm))
            Column(verticalArrangement = Arrangement.spacedBy(t.css.spaceSm)) {
                // ta-28i: the working directory is a path: code (every control a token), LTR.
                LinkRow(
                    text = codeLabel(compactPath(session.cwd, workspaceRoot)),
                    leading = null,
                    trailing = if (copiedPath) TetherIcons.Check else TetherIcons.Copy,
                    trailingSize = 14.dp,
                    description = if (copiedPath) tr("Copied working directory") else tr("Copy working directory"),
                    onClick = actions.onCopyPath,
                    mono = true,
                    studioSize = true,
                )
                // workspace-header.tsx:56-70 (v52): the terminal resume command, only when the server built
                // one (the fake engine and a fresh chat have none). Same keys at both widths; only the
                // legend differs ("Tap to copy" on phones, "Copy" from 48rem). The web's `title` (the exact
                // command and the end-the-session-first note) is a long-press tooltip here.
                val resumeCommand = session.resumeCommand
                if (resumeCommand != null) {
                    TooltipBox(
                        positionProvider = TooltipDefaults.rememberPlainTooltipPositionProvider(),
                        tooltip = { PlainTooltip { Text(resumeCommandTitle(resumeCommand)) } },
                        state = rememberTooltipState(),
                        modifier = Modifier.testTag(ShellTags.ResumeCommandKey),
                    ) {
                        LinkRow(
                            text = AnnotatedString(
                                when {
                                    copiedResumeCommand -> tr("Copied resume command")
                                    expanded -> tr("Copy resume command")
                                    else -> tr("Tap to copy resume command")
                                },
                            ),
                            leading = TetherIcons.Terminal,
                            trailing = if (copiedResumeCommand) TetherIcons.Check else TetherIcons.Copy,
                            trailingSize = 13.dp,
                            description = if (copiedResumeCommand) tr("Copied resume command") else tr("Copy the command to resume this session in a terminal"),
                            onClick = actions.onCopyResumeCommand,
                            mono = true,
                            studioSize = false,
                        )
                    }
                }
                LinkRow(
                    text = AnnotatedString(
                        when {
                            copiedTetherId -> tr("Copied Tether id")
                            expanded -> tr("Copy Tether id")
                            else -> tr("Tap to copy Tether id")
                        },
                    ),
                    leading = TetherIcons.Hash,
                    trailing = if (copiedTetherId) TetherIcons.Check else TetherIcons.Copy,
                    trailingSize = 13.dp,
                    description = if (copiedTetherId) tr("Copied Tether id") else tr("Copy this session's Tether id"),
                    onClick = actions.onCopyTetherId,
                    mono = true,
                    studioSize = false,
                )
                if (showStatusline) statusline(expanded)
            }
            if (!expanded || pinInMenu) {
                // `.workspace-pin-mobile`: flex, 2.75rem, margin-top space-sm; pinned = violet wash.
                val pinned = session.pinned
                Row(
                    Modifier
                        .padding(top = t.css.spaceSm)
                        .heightIn(min = 44.dp)
                        .cssSurface(RoundedCornerShape(t.radiusKey), if (pinned) t.violetWash else Color.Transparent)
                        .clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Button, onClick = actions.onTogglePinned)
                        .clearAndSetSemantics {
                            contentDescription = if (pinned) tr("Unpin session") else tr("Pin session")
                            role = Role.Button
                            stateDescription = if (pinned) tr("Pinned") else tr("Not pinned")
                        }
                        .testTag(ShellTags.PinKey),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(t.css.spaceSm),
                ) {
                    val ink = if (pinned) t.violet else t.muted
                    Icon(TetherIcons.Pin, contentDescription = null, tint = ink, modifier = Modifier.size(16.dp))
                    Text(if (pinned) tr("Unpin session") else tr("Pin session"), color = ink, style = cssText(type.ui, 0.74f, 400))
                }
            }
            // ta-ajzc (workspace-header.tsx:182-201, globals.css:11114 .workspace-restart): Restart engine..., after Pin and
            // before Hand over; blocked it stays focusable, muted, with the line under it (the web's aria-disabled row).
            val restart = actions.restart
            if (restart != null) {
                Spacer(Modifier.height(t.css.spaceSm))
                Box(Modifier.fillMaxWidth().height(1.dp).background(t.line))
                Spacer(Modifier.height(t.css.spaceSm))
                RestartMenuRow(
                    restart,
                    onOpen = {
                        onDismiss()
                        actions.onRestartEngine()
                    },
                )
            }
            // #273: the rare one-way action is the menu's last row, after a divider.
            val handover = actions.handover
            if (handover != null && handover !is com.tether.app.client.Handover.MenuState.Hidden) {
                Spacer(Modifier.height(t.css.spaceSm))
                Box(Modifier.fillMaxWidth().height(1.dp).background(t.line))
                Spacer(Modifier.height(t.css.spaceSm))
                HandoverMenuRow(
                    handover,
                    onOpen = {
                        onDismiss()
                        actions.onHandOver()
                    },
                    onStop = {
                        onDismiss()
                        actions.onStopHandover()
                    },
                )
            }
            // P3B-1 (workspace-header.tsx:249-261): End session is the menu's LAST row at every width, not a key on the bar.
            EndSessionMenuRow(
                enabled = session.status != "exited",
                onEnd = {
                    onDismiss()
                    actions.onEndSession()
                },
            )
        }
    }
}

/**
 * `.workspace-end-session` (globals.css:11142-11144, workspace-header.tsx:249-261): the links menu's last row. Full width,
 * 2.75rem, margin-top space-sm, a 1px `--line` rule above, padding 0 space-sm, gap space-sm; the stop glyph (16) and
 * "End session" at 0.82rem / 650 in `--danger`; pressed fills `--brick-wash`. Exited, the web's `disabled` button: muted
 * and out of the focus order. The press dismisses the menu, then ends (the host's confirm-before-end path).
 */
@Composable
internal fun EndSessionMenuRow(enabled: Boolean, onEnd: () -> Unit) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val shape = RoundedCornerShape(t.radiusSm)
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val focused by interaction.collectIsFocusedAsState()
    val ink = if (enabled) t.danger else t.muted
    Row(
        Modifier
            .padding(top = t.css.spaceSm)
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .drawBehind { drawRect(t.line, Offset.Zero, Size(size.width, 1.dp.toPx())) }
            .focusRing(focused, shape, t.violet)
            .cssSurface(shape, if (pressed && enabled) t.brickWash else Color.Transparent)
            .clickable(interaction, indication = null, enabled = enabled, role = Role.Button, onClick = onEnd)
            .semantics(mergeDescendants = true) { contentDescription = tr("End session") }
            .padding(horizontal = t.css.spaceSm)
            .testTag(ShellTags.EndSessionKey),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(t.css.spaceSm),
    ) {
        Icon(TetherIcons.CircleStop, contentDescription = null, tint = ink, modifier = Modifier.size(16.dp))
        Text(tr("End session"), color = ink, style = cssText(type.ui, 0.82f, 650), maxLines = 1)
    }
}

/**
 * ta-ajzc: the links menu's "Restart engine..." row (workspace-header.tsx:182-201); a disabled row does nothing and says why.
 * As the web, the hover/press fill and the focus ring sit on the button (icon + label) only, the reason line is outside it
 * (aria-describedby; here the merged node still reads it), always laid out, 4px below the button (globals.css:11140).
 */
@Composable
internal fun RestartMenuRow(state: com.tether.app.protocol.helpers.RestartEngineUi.MenuRow, onOpen: () -> Unit) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val shape = RoundedCornerShape(t.radiusSm)
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val focused by interaction.collectIsFocusedAsState()
    val inert = !state.enabled
    // One accessibility node for the row (workspace-header.tsx:184-197: one button, aria-disabled, aria-describedby -> the
    // line): the clickable sits on the whole column (button role; blocked it stays clickable-enabled so it keeps its focus stop, reads disabled and the
    // guard swallows the press, like aria-disabled: name + the line read in one stop); the press fill and focus ring are drawn on the inner button box from the same interaction source.
    Column(
        Modifier
            .fillMaxWidth()
            .clickable(interaction, indication = null, role = Role.Button) { if (!inert) onOpen() }
            .semantics { if (inert) disabled() }
            .testTag(ShellTags.RestartRow),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 44.dp)
                .focusRing(focused, shape, t.violet)
                .cssSurface(shape, if (pressed && !inert) t.graphiteRaised else Color.Transparent)
                .padding(horizontal = t.css.spaceSm)
                .testTag(ShellTags.RestartButton),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(t.css.spaceSm),
        ) {
            Icon(TetherIcons.RotateCcw, contentDescription = null, tint = if (inert) t.faint else t.ink, modifier = Modifier.size(16.dp))
            Text(
                com.tether.app.protocol.helpers.RestartEngineUi.RESTART_ROW_LABEL,
                color = if (inert) t.muted else t.ink,
                style = cssText(type.ui, 0.82f, 650),
                maxLines = 1,
            )
        }
        Text(
            state.line,
            color = t.muted,
            style = cssText(type.ui, 0.75f, 400),
            modifier = Modifier
                .padding(start = t.css.spaceSm + 16.dp + t.css.spaceSm, top = 4.dp, end = t.css.spaceSm, bottom = t.css.spaceXs)
                .testTag(ShellTags.RestartReason),
        )
    }
}

/**
 * #273 (U1-spec §3, A1 §1): "Hand over to a new session", the links menu's last row. Enabled it is plain ink and acts; blocked
 * it stays in the keyboard and TalkBack order (never removed, never a tooltip), muted, with the reason in words under the
 * label, and does nothing. One merged node: "Hand over to a new lead, <reason>, disabled".
 */
@Composable
internal fun HandoverMenuRow(state: com.tether.app.client.Handover.MenuState, onOpen: () -> Unit, onStop: () -> Unit = {}) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val blocked = state as? com.tether.app.client.Handover.MenuState.Blocked
    // W34 (workspace-header.tsx 62ceca46 :153-179): underway, the SAME last row is Stop handover (no confirm); once
    // pressed it reads Stopping handover... (muted, a spinner, focusable and disabled).
    val stop = state as? com.tether.app.client.Handover.MenuState.Stop
    val stopping = state is com.tether.app.client.Handover.MenuState.Stopping
    val inert = blocked != null || stopping
    val shape = RoundedCornerShape(t.radiusSm)
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val focused by interaction.collectIsFocusedAsState()
    Column(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .focusRing(focused, shape, t.violet)
            .cssSurface(shape, if (pressed && !inert) t.graphiteRaised else Color.Transparent)
            .clickable(interaction, indication = null, role = Role.Button) {
                when {
                    stop != null -> onStop()
                    !inert -> onOpen()
                }
            }
            .semantics(mergeDescendants = true) {
                role = Role.Button
                if (inert) disabled()
            }
            .testTag(ShellTags.HandoverRow),
        verticalArrangement = Arrangement.Center,
    ) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 44.dp).padding(horizontal = t.css.spaceSm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(t.css.spaceSm),
        ) {
            if (stopping) {
                Box(Modifier.size(16.dp), contentAlignment = Alignment.Center) { SpinnerRing(t.muted, 12.dp) }
            } else {
                Icon(
                    if (stop != null) TetherIcons.CircleX else TetherIcons.ArrowRightLeft,
                    contentDescription = null,
                    tint = if (blocked != null) t.faint else t.ink,
                    modifier = Modifier.size(16.dp),
                )
            }
            Text(
                when {
                    stop != null -> com.tether.app.client.Handover.STOP_LABEL
                    stopping -> com.tether.app.client.Handover.STOPPING_LABEL
                    else -> tr("Hand over to a new session")
                },
                color = if (inert) t.muted else t.ink,
                style = cssText(type.ui, 0.82f, 650),
                maxLines = 1,
            )
        }
        val start = t.css.spaceSm + 16.dp + t.css.spaceSm
        if (blocked != null) {
            Text(
                blocked.reason,
                color = t.muted,
                style = cssText(type.ui, 0.75f, 400),
                modifier = Modifier
                    .padding(start = start, end = t.css.spaceSm, bottom = t.css.spaceXs)
                    .testTag(ShellTags.HandoverReason),
            )
        }
        if (stop != null) {
            // Line 1 carries the stage (4.dp top: the director's focus-ring fix, gc:11247); line 2 the effect (2.dp top).
            Text(
                stop.stageLine,
                color = t.muted,
                style = cssText(type.ui, 0.75f, 400),
                modifier = Modifier.padding(start = start, end = t.css.spaceSm, top = 4.dp).testTag(ShellTags.HandoverReason),
            )
            Text(
                com.tether.app.client.Handover.STOP_EFFECT,
                color = t.muted,
                style = cssText(type.ui, 0.75f, 400),
                modifier = Modifier.padding(start = start, end = t.css.spaceSm, top = 2.dp, bottom = t.css.spaceXs).testTag(ShellTags.HandoverEffect),
            )
        }
    }
}

/**
 * workspace-header.tsx:66 `title`: the exact command (it differs per provider, so a paraphrase is the
 * one thing not worth trusting) and why to end the session first. The command is drawn the confirm-
 * before-run way ([SafeText.exact]: a lookalike space or a control character shows as a token).
 */
internal fun resumeCommandTitle(command: String): String =
    tr("Copies:\n{exact}\n\nEnd this session first — two live turns would share one transcript and working directory.", "exact" to SafeText.exact(command))

/**
 * One copy control of the popover's meta strip (`.workspace-path` / `.workspace-tether-id`):
 * 2.75rem row, `0 0.5rem` padding, transparent `1px` edge, `--radius-key - 2px`, mono `--faint`
 * legend at 0.66rem (globals.css 11200-11210, 11877-11878; Studio path: `--muted`, 0.68rem).
 */
@Composable
private fun LinkRow(
    text: AnnotatedString,
    leading: ImageVector?,
    trailing: ImageVector,
    trailingSize: Dp,
    description: String,
    onClick: () -> Unit,
    mono: Boolean,
    studioSize: Boolean,
) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val studioPath = studioSize
    val ink = if (studioPath) t.muted else t.faint
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Button, onClick = onClick)
            .clearAndSetSemantics {
                contentDescription = description
                role = Role.Button
            }
            .padding(horizontal = 9.dp), // 0.5rem + the 1px transparent edge
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(t.css.spaceSm),
    ) {
        if (leading != null) Icon(leading, contentDescription = null, tint = ink, modifier = Modifier.size(13.dp))
        Text(
            text,
            color = ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = cssText(if (mono) type.mono else type.ui, if (studioPath) 0.68f else 0.66f, 400),
            modifier = Modifier.weight(1f, fill = false),
        )
        Icon(trailing, contentDescription = null, tint = ink, modifier = Modifier.size(trailingSize))
    }
}

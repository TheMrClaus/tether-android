package com.tether.app.ui.sidebar

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.unit.dp
import com.tether.app.protocol.i18n.tr
import com.tether.app.ui.components.ClassicKeyRadius
import com.tether.app.ui.components.CssBorder
import com.tether.app.ui.components.KeyClasses
import com.tether.app.ui.components.KeyState
import com.tether.app.ui.components.StatusDot
import com.tether.app.ui.components.cssSurface
import com.tether.app.ui.components.resolveKey
import com.tether.app.ui.icons.TetherIcons
import com.tether.app.ui.prefs.SidebarSort
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.theme.LocalTetherTypography
import com.tether.app.protocol.helpers.SessionSidebar as Web
import com.tether.app.ui.theme.VisualStyle

/**
 * Vector m02 (P8C): the phone drawer's chrome, from the top: the labelled "+ New session" and "Scheduled" keys and Close,
 * the merged search bar with its scope pill, the quick-filter chips (Fira Code), and the footer's link line.
 * The list body below it is [SessionSidebar]'s; the tablet rail keeps its own chrome ([RailChrome]).
 */
/** The phone's gap under every workspace block: 0.625rem (studio.css:1638), no rule. */
internal object PhoneChromeRule {
    val BlockGap = 10.dp
}

internal object PhoneChromeTags {
    const val SearchScope = "sidebar-search-scope"
    const val ChipRow = "sidebar-chips"
    const val FooterStatus = "sidebar-footer-status"
    const val HeaderRule = "sidebar-header-rule"
    const val FooterRule = "sidebar-footer-rule"
    const val TitleRow = "sidebar-title-row"
    const val FooterSettings = "sidebar-footer-settings"
    const val BlockGap = "sidebar-block-gap"
    fun chip(id: String) = "sidebar-chip:$id"
    const val HiddenRuns = "sidebar-hidden-runs"
}

/** `.sidebar-drawer-close` / `.new-session-button` face height (studio.css:1577,1809: max(var(--sb-field) = 2.75rem, 2.25rem)). */
private val KeyFace = 44.dp

/** `@container rail (max-width: 21.9375rem)` (studio.css:1815-1818): below 22rem of content the Scheduled label is the short one. */
internal object PhoneScheduled {
    const val LongMinContentDp = 352f
    fun label(contentWidthDp: Float): String = if (contentWidthDp >= LongMinContentDp) tr("Scheduled actions") else tr("Scheduled")
}

/**
 * The phone drawer's top bar, the web's `.sidebar-primary-row` on a phone (session-sidebar.tsx:1215-1237, studio.css:1577-1587, 1802-1818):
 * the accent "+ New session" key at the start, then the ghost "Scheduled actions" key (CalendarClock, the short word when narrow, the count)
 * and Close at the end.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PhoneHeader(
    scheduledCount: Int,
    scheduledActive: Boolean,
    onNewSession: () -> Unit,
    onScheduled: (() -> Unit)?,
    onClose: () -> Unit,
) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    BoxWithConstraints(Modifier.fillMaxWidth().heightIn(min = PhoneLook.RowMinHeight).padding(top = 4.dp)) {
        val label = PhoneScheduled.label(maxWidth.value)
        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            // `.new-session-button` (Omnio Platinum CTA pill): radius 999, 0 0.875rem 0 0.75rem, gap 0.5rem, 0.8125rem/680. One node.
            // Classic (v0.2.40 studio.css:1651): the accent key at 0.625rem.
            val classic = t.style == VisualStyle.Classic
            val keyShape = RoundedCornerShape(if (classic) ClassicKeyRadius else 999.dp)
            val keyFace = if (classic) t.accent else t.css.ctaPlatinumBg
            val keyInk = if (classic) t.accentInk else t.css.ctaPlatinumInk
            Box(
                Modifier
                    .heightIn(min = PhoneDrawer.Floor)
                    .clickable(role = Role.Button, onClick = onNewSession)
                    .clearAndSetSemantics {
                        testTag = SidebarTags.NewSession
                        contentDescription = tr("New session")
                        role = Role.Button
                        onClick { onNewSession(); true }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Row(
                    Modifier
                        .height(KeyFace)
                        .background(keyFace, keyShape)
                        .padding(start = 12.dp, end = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SmallIcon(TetherIcons.Plus, keyInk, 16.dp)
                    Text(tr("New session"), style = css(type.ui, 0.8125f, 680), color = keyInk, maxLines = 1, softWrap = false)
                }
            }
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                // `.scheduled-actions-nav` (studio.css:1582-1583): ghost, radius 0.5rem, 0 0.375rem, gap 0.5rem, CalendarClock 16, 0.8125rem/600;
                // is-active = graphite-raised + white.
                val navShape = RoundedCornerShape(8.dp)
                val ink = if (scheduledActive) t.white else t.muted
                Row(
                    Modifier
                        .heightIn(min = PhoneDrawer.Floor)
                        .clip(navShape)
                        .then(if (scheduledActive) Modifier.background(t.graphiteRaised, navShape) else Modifier)
                        .semantics(mergeDescendants = true) {
                            role = Role.Button
                            contentDescription = if (scheduledCount > 0) tr("Scheduled actions, {scheduledCount}", "scheduledCount" to scheduledCount) else tr("Scheduled actions")
                            if (scheduledActive) selected = true
                        }
                        .clickable(enabled = onScheduled != null, role = Role.Button) { onScheduled?.invoke() }
                        .alpha(if (onScheduled == null) 0.48f else 1f)
                        .padding(horizontal = 6.dp)
                        .testTag(SidebarTags.Scheduled),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SmallIcon(TetherIcons.CalendarClock, ink, 16.dp)
                    Text(label, style = css(type.ui, 0.8125f, 600), color = ink, maxLines = 1, softWrap = false, modifier = Modifier.testTag(RailTags.ScheduledLabel))
                    if (scheduledCount > 0) CountPill(scheduledCount, if (scheduledActive) t.violetStrong else t.lineStrong, 0.64f, if (scheduledActive) t.violetDeep else t.faint)
                }
                // `.sidebar-drawer-close` (studio.css:1809): 44 face, radius 0.375rem, muted X 20.
                Box(
                    Modifier
                        .size(PhoneDrawer.Floor)
                        .clickable(role = Role.Button, onClickLabel = null, onClick = onClose)
                        .semantics { contentDescription = tr("Close sessions") },
                    contentAlignment = Alignment.Center,
                ) { SmallIcon(TetherIcons.X, t.muted, 20.dp) }
            }
        }
    }
}

/**
 * `.session-list-header` (session-sidebar.tsx:1244-1335, studio.css:1594-1612): "Workspaces" (0.8125rem/650 ink) and its count (0.75rem/500
 * faint), then the harness filter, the sort and the Hide runs switch as three icon keys (the sort's label is visually hidden).
 * [workspaceCount] is the web's `openCount`.
 */
@Composable
internal fun PhoneTitleRow(
    state: SidebarState,
    actions: SidebarActions,
    workspaceCount: Int,
    harnessOpen: Boolean,
    onHarnessOpen: (Boolean) -> Unit,
    sortOpen: Boolean,
    onSortOpen: (Boolean) -> Unit,
) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    Row(
        Modifier.fillMaxWidth().padding(bottom = 10.dp).heightIn(min = PhoneDrawer.Floor).padding(start = 2.dp).testTag(PhoneChromeTags.TitleRow),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            Modifier.weight(1f).semantics(mergeDescendants = true) { heading(); contentDescription = tr("Workspaces, {workspaceCount} open", "workspaceCount" to workspaceCount) },
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(0.4f.rem),
        ) {
            Text(tr("Workspaces"), style = css(type.ui, 0.8125f, 650), color = t.ink, maxLines = 1, softWrap = false)
            Text("$workspaceCount", style = css(type.ui, 0.75f, 500), color = t.faint, maxLines = 1, softWrap = false)
        }
        Box {
            val harnessLabel = state.harness?.let { id -> Web.SIDEBAR_HARNESSES.firstOrNull { it.first == id }?.second }
            PhoneToolKey(
                TetherIcons.Filter, state.harness != null, "harness",
                if (harnessLabel != null) tr("Filtered to {harnessLabel} — tap to change", "harnessLabel" to harnessLabel) else tr("Filter sessions by harness"),
                switchState = null, expanded = harnessOpen,
            ) { onHarnessOpen(!harnessOpen) }
            if (harnessOpen) {
                SidebarMenu(onDismiss = { onHarnessOpen(false) }, alignStart = false, label = tr("Filter by harness")) {
                    MenuItem(tr("All harnesses"), checked = state.harness == null) { actions.onHarnessFilterChange(null); onHarnessOpen(false) }
                    Web.SIDEBAR_HARNESSES.forEach { (id, label) ->
                        MenuItem(label, checked = state.harness == id, leading = { ProviderCap(id, 1.5f.rem, inRow = false, letterRem = 0.65f) }) {
                            actions.onHarnessFilterChange(id)
                            onHarnessOpen(false)
                        }
                    }
                }
            }
        }
        Box {
            val sortLabel = if (state.sort == SidebarSort.Created) tr("Created Date") else tr("Last Active")
            PhoneToolKey(TetherIcons.ArrowDownUp, false, "sort", tr("Sort sessions by {sortLabel}", "sortLabel" to sortLabel), switchState = null, expanded = sortOpen) { onSortOpen(!sortOpen) }
            if (sortOpen) {
                SidebarMenu(onDismiss = { onSortOpen(false) }, alignStart = false, label = tr("Sort sessions")) {
                    MenuItem(tr("Created Date"), checked = state.sort == SidebarSort.Created, trailingCheck = true) { actions.onSortModeChange(SidebarSort.Created); onSortOpen(false) }
                    MenuItem(tr("Last Active"), checked = state.sort == SidebarSort.LastActive, trailingCheck = true) { actions.onSortModeChange(SidebarSort.LastActive); onSortOpen(false) }
                }
            }
        }
        PhoneToolKey(
            TetherIcons.BotOff, state.hideAgentRuns, "hide-runs", tr("Hide runs"),
            switchState = if (state.hideAgentRuns) tr("Hiding background CLI runs launched by agents") else tr("Hide background CLI runs launched by agents"),
            onClick = actions.onToggleHideAgentRuns,
        )
    }
}

/** One icon key of the title row (studio.css:1598-1604): 44 face, radius 0.375rem, 0.9375rem glyph, muted; on = violet wash, 1 dp violet-strong ring, violet. */
@Composable
private fun PhoneToolKey(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    on: Boolean,
    id: String,
    description: String,
    switchState: String?,
    expanded: Boolean? = null,
    onClick: () -> Unit,
) {
    val t = LocalTetherTokens.current
    val shadows = if (on) listOf(
        com.tether.app.ui.theme.CssShadow(inset = true, offsetX = 0.dp, offsetY = 0.dp, blur = 0.dp, spread = 1.dp, color = t.violetStrong),
    ) else emptyList()
    Box(
        Modifier
            .size(PhoneDrawer.Floor)
            .semantics {
                contentDescription = description
                if (switchState != null) {
                    role = Role.Switch
                    stateDescription = (if (on) "On. " else "Off. ") + switchState
                } else {
                    role = Role.Button
                    if (expanded != null) stateDescription = if (expanded) tr("Menu open") else tr("Menu closed")
                }
                if (on) selected = true
            }
            .testTag(PhoneChromeTags.chip(id))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.size(KeyFace).cssSurface(RoundedCornerShape(6.dp), if (on) t.violetWash else Color.Transparent, null, shadows),
            contentAlignment = Alignment.Center,
        ) { SmallIcon(icon, if (on) t.violet else t.muted, 15.dp) }
    }
}

/**
 * The search field (web session-sidebar.tsx:1336-1375, studio.css:1612-1625): a magnifier, ONE field and the scope pill.
 * Scope "Filter" (the default) filters this list and reads "Filter sessions…"; scope "All · N ws" is a door to the global search
 * ([onOpenGlobal]) and reads "Search all conversations…".
 */
@Composable
internal fun PhoneSearchBar(
    query: String,
    allScope: Boolean,
    workspaceCount: Int,
    onQuery: (String) -> Unit,
    onOpenGlobal: (() -> Unit)?,
    onScope: () -> Unit,
) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val focus = remember { FocusRequester() }
    val fieldStyle = css(type.ui, 1f, 500).copy(color = t.ink)
    Row(
        Modifier
            .padding(bottom = 8.dp)
            .fillMaxWidth()
            .cssSurface(RoundedCornerShape(8.dp), t.mineralDeep, CssBorder(if (focused) 2.dp else 1.dp, if (focused) t.violet else t.line))
            .padding(start = 12.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        SmallIcon(TetherIcons.Search, t.faint, 15.dp)
        if (allScope) {
            Box(
                Modifier
                    .weight(1f)
                    .heightIn(min = PhoneDrawer.Floor)
                    .clickable(enabled = onOpenGlobal != null, role = Role.Button) { onOpenGlobal?.invoke() }
                    .semantics {
                        contentDescription = tr("Search all conversations")
                        if (onOpenGlobal == null) disabled()
                    },
                contentAlignment = Alignment.CenterStart,
            ) { Text(tr("Search all conversations…"), style = fieldStyle.ltrWords(), color = t.faint, maxLines = 1) }
        } else {
            BasicTextField(
                value = query,
                onValueChange = onQuery,
                singleLine = true,
                textStyle = fieldStyle,
                cursorBrush = SolidColor(t.violet),
                interactionSource = interaction,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = PhoneDrawer.Floor)
                    .focusRequester(focus)
                    .semantics { contentDescription = tr("Filter sessions") },
                decorationBox = { inner ->
                    Box(contentAlignment = Alignment.CenterStart) {
                        if (query.isEmpty()) Text(tr("Filter sessions…"), style = fieldStyle.ltrWords(), color = t.faint, maxLines = 1)
                        inner()
                    }
                },
            )
        }
        // `.session-search-scope` (studio.css:1620-1622): 0.6875rem/600, 0 0.5rem, 1 dp line-strong, r-sm, bg-raised, ink-muted;
        // the All scope is the accent-soft / accent pill.
        Box(
            Modifier
                .heightIn(min = PhoneDrawer.Floor)
                .widthIn(min = PhoneDrawer.Floor)
                .clickable(role = Role.Button) { onScope() }
                .clearAndSetSemantics {
                    testTag = PhoneChromeTags.SearchScope
                    role = Role.Button
                    // session-sidebar.tsx:1371: the visible prefix first, then the scope sentence.
                    contentDescription = if (allScope) tr("All · {workspaceCount} ws, search scope: all conversations — switch to filtering this list", "workspaceCount" to workspaceCount)
                    else tr("Filter, search scope: this list — switch to searching all conversations")
                },
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier
                    .heightIn(min = 36.dp)
                    .cssSurface(
                        RoundedCornerShape(t.css.rSm),
                        if (allScope) t.css.accentSoft else t.css.bgRaised,
                        CssBorder(1.dp, if (allScope) t.accent else t.lineStrong),
                    )
                    .padding(horizontal = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    if (allScope) tr("All · {workspaceCount} ws", "workspaceCount" to workspaceCount) else tr("Filter"),
                    style = css(type.ui, 0.6875f, 600).ltrWords(),
                    color = if (allScope) t.accent else t.css.inkMuted,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}

/**
 * One quick-filter chip (studio.css:1623-1627): 44 face (48 to touch), 1 dp line-strong, r-sm, UI font 0.75rem/600, ink-muted;
 * latched = accent-soft fill, accent border and ink. The count is a Fira Code 0.6875rem/600 numeral in the chip's own colour.
 */
@Composable
private fun PhoneChip(
    id: String,
    label: String,
    count: String?,
    on: Boolean,
    switchState: String?,
    onClick: () -> Unit,
) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val description = if (count != null) "$label $count" else label
    Box(
        Modifier
            .heightIn(min = PhoneDrawer.Floor)
            .widthIn(min = PhoneDrawer.Floor)
            .semantics {
                contentDescription = description
                if (switchState != null) {
                    role = Role.Switch
                    stateDescription = (if (on) "On. " else "Off. ") + switchState
                } else {
                    role = Role.Button
                }
                if (on) selected = true
            }
            .testTag(PhoneChromeTags.chip(id))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        val ink = if (on) t.accent else t.css.inkMuted
        Row(
            Modifier
                .height(KeyFace)
                .widthIn(min = KeyFace)
                .cssSurface(RoundedCornerShape(t.css.rSm), if (on) t.css.accentSoft else Color.Transparent, CssBorder(1.dp, if (on) t.accent else t.lineStrong), emptyList())
                .padding(horizontal = t.css.spaceMd),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(t.css.spaceXs, Alignment.CenterHorizontally),
        ) {
            Text(label, style = css(type.ui, 0.75f, 600), color = ink, maxLines = 1, softWrap = false, modifier = Modifier.clearAndSetSemantics { })
            if (count != null) Text(count, style = css(type.mono, 0.6875f, 600, trackingEm = 0.05f), color = ink, maxLines = 1, softWrap = false, modifier = Modifier.clearAndSetSemantics { })
        }
    }
}

/**
 * The quick filters (session-sidebar.tsx:1376-1414): All, Active N, Unread N and Hide ended, one scrolling row. The counts are
 * [runningCountText] / [unreadCountText] (lib/rail-chip-counts.ts); Hide ended latches while the ended sessions are hidden.
 */
@Composable
internal fun PhoneChipRow(
    state: SidebarState,
    actions: SidebarActions,
    runningCountText: String?,
    unreadCountText: String?,
) {
    val none = !state.activeOnly && !state.unreadOnly
    Row(
        Modifier
            .fillMaxWidth()
            .padding(bottom = 12.dp)
            .horizontalScroll(rememberScrollState())
            .testTag(PhoneChromeTags.ChipRow),
        horizontalArrangement = Arrangement.spacedBy(LocalTetherTokens.current.css.spaceSm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PhoneChip("all", tr("All"), null, none, null) {
            if (state.activeOnly) actions.onToggleActiveOnly()
            if (state.unreadOnly) actions.onToggleUnreadOnly()
        }
        PhoneChip(
            "running", tr("Active"), runningCountText, state.activeOnly,
            if (state.activeOnly) tr("Showing sessions that are running or waiting for you") else tr("Show sessions that are running or waiting for you"),
            onClick = actions.onToggleActiveOnly,
        )
        PhoneChip(
            "unread", tr("Unread"), unreadCountText, state.unreadOnly,
            if (state.unreadOnly) tr("Showing sessions with unread reports") else tr("Show sessions with unread reports"),
            onClick = actions.onToggleUnreadOnly,
        )
        PhoneChip("hide-ended", tr("Hide ended"), null, !state.showEndedSessions, null, onClick = actions.onToggleShowEnded)
    }
}

/**
 * The phone footer (session-sidebar.tsx:1691-1700, studio.css:1755-1762): a hairline, then "Settings" (gear + label) at the start and
 * "● Private runtime" (a running dot) at the end, on the rail's own background.
 */
@Composable
internal fun PhoneFooter(onOpenSettings: () -> Unit) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    Column(Modifier.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(t.line).testTag(PhoneChromeTags.FooterRule))
        Row(
            Modifier.fillMaxWidth().padding(top = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                Modifier
                    .heightIn(min = PhoneDrawer.Floor)
                    .semantics(mergeDescendants = true) { contentDescription = tr("Open settings") }
                    .clickable(role = Role.Button, onClick = onOpenSettings)
                    .padding(horizontal = 8.dp)
                    .testTag(PhoneChromeTags.FooterSettings),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SmallIcon(TetherIcons.Settings, t.muted, 17.dp)
                Text(tr("Settings"), style = css(type.ui, 0.8125f, 550), color = t.ink, maxLines = 1, modifier = Modifier.clearAndSetSemantics { })
            }
            Row(
                Modifier.padding(start = 8.dp, end = 4.dp).testTag(PhoneChromeTags.FooterStatus),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(t.css.spaceSm),
            ) {
                StatusDot(t.running, size = 0.4f.rem)
                Text(tr("Private runtime"), style = css(type.ui, 0.6875f, 500).ltrWords(), color = t.muted, maxLines = 2)
            }
        }
    }
}

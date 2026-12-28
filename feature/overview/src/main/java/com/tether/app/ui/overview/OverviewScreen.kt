package com.tether.app.ui.overview

import androidx.compose.ui.semantics.testTag
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.composables.icons.lucide.Inbox
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.MessageSquareText
import com.composables.icons.lucide.CirclePlay
import com.composables.icons.lucide.OctagonPause
import com.tether.app.protocol.i18n.tr
import com.tether.app.protocol.silentNoticeText
import com.tether.app.ui.theme.VisualStyle
import com.tether.app.protocol.model.OverviewActivity
import com.tether.app.protocol.model.OverviewCard
import com.tether.app.protocol.model.OverviewPending
import com.tether.app.protocol.model.OverviewPendingPanel
import com.tether.app.protocol.overview.OverviewClient
import com.tether.app.protocol.overview.OverviewClientState
import com.tether.app.protocol.overview.OverviewPhase
import com.tether.app.ui.components.CssBorder
import com.tether.app.ui.components.FreshnessCopy
import com.tether.app.ui.components.FreshnessPill
import com.tether.app.ui.components.KeyClasses
import com.tether.app.ui.components.TetherKey
import com.tether.app.ui.components.TetherSelect
import com.tether.app.ui.components.TetherSelectOption
import com.tether.app.ui.components.cssSurface
import com.tether.app.ui.icons.ProviderTile
import com.tether.app.ui.icons.TetherIcons
import com.tether.app.ui.text.SafeText
import com.tether.app.ui.text.codeLabel
import com.tether.app.ui.text.codeText
import com.tether.app.ui.theme.CssLineHeight
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.theme.LocalTetherTypography
import com.tether.app.ui.theme.TetherDimens
import com.tether.app.ui.theme.TetherTokens

/** Test tags (stable hooks for behaviour tests and screenshots). */
object OverviewTags {
    const val Root = "overview"
    const val NewSession = "overview-new-session"
    const val Stale = "overview-stale"
    const val Pending = "overview-pending"
    const val Activity = "overview-activity"
    const val Empty = "overview-empty"
    const val Loading = "overview-loading"
    const val HostUsage = "overview-host-usage"
    const val Announcement = "overview-announcement"
    /** m03: the one "Filters" control, the panel it opens (Workspace / Provider), the one-line status chip row, the 0-waiting strip, the activity header's "Event log" link. */
    const val Filters = "overview-filters"
    const val FilterPanel = "overview-filter-panel"
    const val StatusChips = "overview-status-chips"
    const val AllClear = "overview-all-clear"
    const val BannerPointer = "overview-banner-pointer"
    const val EventLog = "overview-event-log"
    const val StatusChip = "overview-status-chip"
    fun card(sessionId: String) = "overview-card:$sessionId"
    fun open(sessionId: String) = "overview-open:$sessionId"
    fun review(sessionId: String) = "overview-review:$sessionId"
    fun reviewPending(sessionId: String, requestId: String) = "overview-review-pending:$sessionId:$requestId"
    fun activityRow(id: String) = "overview-activity-row:$id"
    fun tab(tab: StatusTab) = "overview-tab:${tab.key}"
    fun waitChip(sessionId: String, requestId: String) = "overview-wait-chip:$sessionId:$requestId"
    fun pendingPreview(sessionId: String, requestId: String) = "overview-pending-preview:$sessionId:$requestId"
    fun tabCount(tab: StatusTab) = "overview-tab-count:${tab.key}"
    const val Title = "overview-title"
    const val Counts = "overview-counts"
    const val CountsSeparator = "overview-counts-separator"
    const val PendingHeading = "overview-pending-heading"
}

/**
 * Server/agent text as a single displayed line: bidi and invisible code points out, bounded (T6.4
 * L5); a title of invisibles spelled out (ta-28i). Workspace names and paths are the one-line code
 * rule instead ([codeLabel] / [SafeText.line]), as the sidebar draws them.
 */
private fun label(text: String?): String = OverviewPresentation.label(text)
private fun title(text: String?): String = OverviewPresentation.title(text)
private fun prose(text: String?): String = OverviewPresentation.prose(text)

internal fun css(family: FontFamily, rem: Float, weight: Int, trackingEm: Float = 0f, lineHeight: Float? = null) = TextStyle(
    fontFamily = family,
    fontSize = (rem * 16f).sp,
    fontWeight = FontWeight(weight),
    letterSpacing = if (trackingEm == 0f) androidx.compose.ui.unit.TextUnit.Unspecified else trackingEm.em,
    lineHeight = lineHeight?.em ?: androidx.compose.ui.unit.TextUnit.Unspecified,
    lineHeightStyle = CssLineHeight,
)

/**
 * T15.2: components/overview/overview.tsx — every managed session on this node at a glance,
 * attention first, with what needs the operator pulled out into its own panel. Stateless over
 * [state] (the T15.1 feed) and the filter [choice]; [OverviewHost] owns the subscription.
 *
 * READ-ONLY by construction: nothing here attaches a session, marks one seen, focuses a composer or
 * sends anything an agent would act on. The buttons hand off to [actions], the shell's existing
 * open / review / new-session / event-log handlers, which the operator triggers deliberately.
 *
 * Phone order (overview.module.css narrow screens): header + counts, filters, the stale note,
 * pending attention, session cards (1 / 2 / 4 columns at <40rem / <80rem / wider), pagination,
 * recent activity, then the host & usage slot (T15.3), then the footer.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OverviewScreen(
    state: OverviewClientState,
    connected: Boolean,
    choice: OverviewChoice,
    onChoice: (OverviewChoice) -> Unit,
    page: Int,
    onPage: (Int) -> Unit,
    now: Long,
    actions: OverviewActions,
    modifier: Modifier = Modifier,
    /** The polite announcement of requests that arrived while the operator watches (overview.tsx:349). */
    announcement: String = "",
    /** T15.3: the "Host & usage" tile (host readings and daily token usage): [HostUsageHost]. Null renders nothing. */
    hostUsage: (@Composable () -> Unit)? = null,
) {
    val t = LocalTetherTokens.current
    val data = state.data
    val counts = data?.counts
    val offline = OverviewPresentation.offline(state, connected)
    val live = OverviewPresentation.live(state, connected)
    val allCards = OverviewClient.stableCardOrder(null, data?.cards)
    // E8 (web overview.tsx): a waiting session is shown by the banner alone; its card stays only when the banner
    // does not list every one of its requests (the banner's item cap cut it).
    val cards = OverviewPresentation.cardsWithoutBannerCovered(allCards, data?.pending)
    val bannerCovered = allCards.size - cards.size
    val focusScope = rememberCoroutineScope()
    val focus = remember { OverviewFocus(focusScope) }

    // `.page` paints nothing: the `.workspace` behind it does (studio.css:449, `--ti-transcript`).
    BoxWithConstraints(modifier.fillMaxSize().background(t.css.tiTranscript).testTag(OverviewTags.Root)) {
        val narrow = maxWidth < 768.dp
        val columns = when {
            maxWidth >= 1280.dp -> 4
            maxWidth >= 640.dp -> 2
            else -> 1
        }
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = if (narrow) 14.dp else 32.dp, vertical = if (narrow) 17.6.dp else 28.dp),
            verticalArrangement = Arrangement.spacedBy(if (narrow) 16.dp else 20.dp),
        ) {
            var filtersOpen by rememberSaveable { mutableStateOf(false) }
            // `.head` (a 9.6dp gap on a phone): the title row, then the status strip, then (when open) the Filters panel;
            // the 16dp page gap only separates this block from the sections below it (overview.module.css:1023-1024, 1039).
            Column(verticalArrangement = Arrangement.spacedBy(9.6.dp)) {
                Header(
                    counts = counts,
                    offline = offline,
                    choice = choice,
                    narrow = narrow,
                    filtersOpen = filtersOpen,
                    onToggleFilters = { filtersOpen = !filtersOpen },
                    titleFocus = focus.title,
                )
                StatusChips(state, choice, onChoice)
                if (filtersOpen) FilterPanel(state, choice, onChoice, narrow)
            }
            if (offline && data != null) StaleNote(state.updatedAt, now)

            PendingPanel(
                panel = data?.pending,
                now = now,
                filtered = choice.filtered,
                onReview = actions.onReviewRequest,
                onShowOutside = { onChoice(choice.copy(workspace = null, provider = null)) },
                identityOf = { id -> allCards.firstOrNull { it.sessionId == id } },
                actions = actions,
                focus = focus,
            )

            // `.cardsArea` (its "Sessions" heading is visually hidden on the web; each card title is a heading here).
            when {
                data == null -> SkeletonGrid(columns)
                OverviewPresentation.noSessionsAtAll(data.facets) -> NoSessions(actions.onNewSession)
                cards.isEmpty() && bannerCovered > 0 -> BannerPointer(bannerCovered)
                cards.isEmpty() -> EmptyPage(OverviewPresentation.emptyPage(choice, counts), choice, onChoice)
                else -> CardGrid(cards, columns, now, offline, state.updatedAt, actions)
            }
            if (data != null && data.pageCount > 1) {
                Pagination(data.page, data.pageCount, cards.size, data.totalCards, onPage)
            }

            ActivityPanel(state.activity, data?.activitySince?.takeIf { it > 0 }, live, actions.onOpenSession, actions.onOpenEventLog)

            hostUsage?.let { slot -> Box(Modifier.fillMaxWidth().testTag(OverviewTags.HostUsage)) { slot() } }

            Footer(state, offline, now)
        }
        // overview.tsx:349 — polite, atomic, invisible.
        Box(
            Modifier
                .size(1.dp)
                .testTag(OverviewTags.Announcement)
                .semantics {
                    liveRegion = LiveRegionMode.Polite
                    contentDescription = announcement
                },
        )
    }
}

// ── Header ──────────────────────────────────────────────────────────────────

/**
 * overview.tsx:224-262 + overview.module.css:40-78: on a phone the title and its counts line are ONE column (the counts 4.8dp
 * under the title) beside the one "Filters" control. The counts are units that never break inside; the "waiting for you" unit is
 * amber and bold while it is above 0; "N active workspaces" shows from 768dp only. The Workspace / Provider selects live behind
 * Filters ([FilterPanel]); a filter in force says so on the control ("Filters · 1").
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Header(
    counts: com.tether.app.protocol.model.OverviewCounts?,
    offline: Boolean,
    choice: OverviewChoice,
    narrow: Boolean,
    filtersOpen: Boolean,
    onToggleFilters: () -> Unit,
    titleFocus: androidx.compose.ui.focus.FocusRequester,
) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val active = listOfNotNull(choice.workspace, choice.provider).size
    val parts = OverviewPresentation.countsParts(counts, offline, wide = !narrow)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(9.6.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.8.dp)) {
            Text(
                tr("Overview"),
                style = css(type.ui, if (narrow) 1.75f else 2.25f, 780, trackingEm = -0.04f, lineHeight = 1.1f),
                color = t.white,
                modifier = Modifier
                    .testTag(OverviewTags.Title)
                    .focusRequester(titleFocus)
                    .focusable()
                    .semantics { heading() },
            )
            FlowRow(
                Modifier.testTag(OverviewTags.Counts),
                verticalArrangement = Arrangement.spacedBy(7.2.dp),
            ) {
                val style = css(type.ui, if (narrow) 0.9f else 0.92f, 400).copy(fontFeatureSettings = "tnum")
                parts.forEachIndexed { index, part ->
                    // Each unit is unbreakable and carries the "·" after it, so a wrapped line never starts with one.
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(
                            part.text,
                            style = if (part.waiting) style.copy(fontWeight = FontWeight(700)) else style,
                            color = if (part.waiting) t.attentionInk else t.muted,
                            maxLines = 1,
                            softWrap = false,
                        )
                        if (index < parts.lastIndex && counts != null) {
                            Spacer(Modifier.width(3.2.dp))
                            Text("· ", style = style, color = t.faint, modifier = Modifier.clearAndSetSemantics { testTag = OverviewTags.CountsSeparator })
                        }
                    }
                }
                if (choice.filtered && counts != null) Text(tr("(filtered)"), style = css(type.ui, 0.85f, 400), color = t.faint, modifier = Modifier.padding(start = 3.2.dp))
            }
        }
        TetherKey(
            onClick = onToggleFilters,
            classes = KeyClasses.ButtonSecondary,
            label = if (active > 0) tr("Filters · {active}", "active" to active) else tr("Filters"),
            // v0.2.40 overview.module.css classic `.filterTrigger`: --radius-sm, not the classic secondary key's 10px.
            cornerRadius = if (t.style == VisualStyle.Classic) t.radiusSm else null,
            contentDescription = if (active > 0) tr("Filters, {active} in force", "active" to active) else tr("Filters"),
            modifier = Modifier
                .testTag(OverviewTags.Filters)
                .semantics { stateDescription = if (filtersOpen) tr("Expanded") else tr("Collapsed") },
            trailing = {
                Icon(
                    if (filtersOpen) TetherIcons.ChevronUp else TetherIcons.ChevronDown,
                    contentDescription = null,
                    tint = t.ink,
                    modifier = Modifier.size(15.dp),
                )
            },
        )
    }
}

// ── Filters (behind the one control) and the status chips ───────────────────

/** The existing Workspace / Provider selects, opened by "Filters" (both still work, same options). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FilterPanel(state: OverviewClientState, choice: OverviewChoice, onChoice: (OverviewChoice) -> Unit, narrow: Boolean) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val facets = state.data?.facets
    // overview.tsx:161-176 — the facet options, plus a remembered choice that has no sessions now.
    val workspaceOptions = buildList {
        add(TetherSelectOption("", tr("All workspaces")))
        facets?.workspaces?.forEach {
            val name = OverviewPresentation.capped(it.label, OverviewPresentation.LABEL_CHARS)
            add(TetherSelectOption(it.key, SafeText.line(name), description = SafeText.line(OverviewPresentation.capped(it.key, OverviewClient.FILTER_CHARS))))
        }
        choice.workspace?.takeIf { w -> facets?.workspaces?.none { it.key == w } != false }?.let { w ->
            add(TetherSelectOption(w, SafeText.line(w.split("/").lastOrNull { it.isNotEmpty() } ?: w), description = tr("{workspace} — no sessions now", "workspace" to SafeText.line(w))))
        }
    }
    val providerOptions = buildList {
        add(TetherSelectOption("", tr("All providers")))
        facets?.providers?.forEach { add(TetherSelectOption(it.key, label(it.label), tag = if (it.profileId != null) "profile" else null)) }
        choice.provider?.takeIf { p -> facets?.providers?.none { it.key == p } != false }?.let { p ->
            add(TetherSelectOption(p, label(p), description = tr("No sessions now")))
        }
    }
    FlowRow(
        Modifier.fillMaxWidth().testTag(OverviewTags.FilterPanel).semantics { contentDescription = tr("Filter sessions") },
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        TetherSelect(
            options = workspaceOptions,
            selectedValue = choice.workspace.orEmpty(),
            onSelect = { onChoice(choice.copy(workspace = it.value.ifEmpty { null })) },
            contentDescription = tr("Workspace"),
            modifier = if (narrow) Modifier.weight(1f) else Modifier,
        )
        TetherSelect(
            options = providerOptions,
            selectedValue = choice.provider.orEmpty(),
            onSelect = { onChoice(choice.copy(provider = it.value.ifEmpty { null })) },
            contentDescription = tr("Provider"),
            modifier = if (narrow) Modifier.weight(1f) else Modifier,
        )
        if (choice.filtered) {
            Row(
                Modifier
                    .heightIn(min = TetherDimens.touchTargetDp)
                    .clickable(role = Role.Button) { onChoice(choice.copy(workspace = null, provider = null)) }
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.6.dp),
            ) {
                Icon(TetherIcons.X, contentDescription = null, tint = t.muted, modifier = Modifier.size(14.dp))
                Text(tr("Clear"), style = css(type.ui, 0.8f, 600), color = t.muted)
            }
        }
    }
}

/**
 * overview.module.css:131-176 + overview.tsx:250-267: the status tabs are ONE bordered strip (1dp line, `radiusSm`, graphite,
 * 3.2dp padding, 2.4dp gaps) inside the page padding, on one line that scrolls sideways instead of wrapping. A tab is 44dp tall,
 * borderless, sans 600; the pressed one is violet on a violet wash (750). Its count is a separate mono pill, shown once counts exist.
 */
@Composable
private fun StatusChips(state: OverviewClientState, choice: OverviewChoice, onChoice: (OverviewChoice) -> Unit) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    Box(
        Modifier
            .fillMaxWidth()
            .cssSurface(RoundedCornerShape(t.radiusSm), t.graphite, CssBorder(1.dp, t.line))
            .testTag(OverviewTags.StatusChips)
            .semantics { contentDescription = tr("Status") },
    ) {
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(3.2.dp),
            horizontalArrangement = Arrangement.spacedBy(2.4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StatusTab.entries.forEach { tab ->
                val count = OverviewPresentation.tabCount(state.data?.counts, tab)
                val pressed = choice.status == tab
                val ink = if (pressed) t.violet else t.muted
                Row(
                    Modifier
                        .heightIn(min = TetherDimens.touchTargetDp)
                        .widthIn(min = TetherDimens.touchTargetDp)
                        .cssSurface(RoundedCornerShape(t.radiusSm - 2.4.dp), if (pressed) t.violetWash else Color.Transparent)
                        .clickable(role = Role.Button) { onChoice(choice.copy(status = tab)) }
                        .semantics(mergeDescendants = true) {
                            selected = pressed
                            stateDescription = if (pressed) tr("Selected") else tr("Not selected")
                            contentDescription = tab.label + (count?.let { ", $it" } ?: "")
                        }
                        .testTag(OverviewTags.tab(tab))
                        .padding(horizontal = 13.6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.4.dp),
                ) {
                    Text(tab.label, style = css(type.ui, 0.9f, if (pressed) 750 else 600), color = ink, maxLines = 1, softWrap = false)
                    if (count != null) {
                        Box(
                            Modifier
                                .testTag(OverviewTags.tabCount(tab))
                                .widthIn(min = 20.dp)
                                .cssSurface(CircleShape, t.tintMd)
                                .padding(horizontal = 4.8.dp),
                            contentAlignment = Alignment.Center,
                        ) { Text("$count", style = css(type.mono, 0.7f, 650), color = ink, maxLines = 1, softWrap = false) }
                    }
                }
            }
        }
    }
}

// ── Stale ───────────────────────────────────────────────────────────────────

/**
 * overview.tsx:259-264 in the T13.2 idiom (SYNC_DESIGN §4.2): the neutral `history` pill with the
 * saved copy's age, and the web's sentence. Never violet or red: stale is not an error.
 */
@Composable
private fun StaleNote(updatedAt: Long?, now: Long) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val age = FreshnessCopy.age(updatedAt, now)
    Column(
        Modifier
            .fillMaxWidth()
            .cssSurface(RoundedCornerShape(t.radiusSm), t.graphiteRaised, CssBorder(1.dp, t.line))
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .testTag(OverviewTags.Stale),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        FreshnessPill(TetherIcons.History, age?.let { tr("{saved} · updated {age}", "saved" to FreshnessCopy.SAVED, "age" to it) } ?: FreshnessCopy.SAVED)
        Text(
            OverviewPhrases.reconnecting(updatedAt?.let { OverviewFormat.clock(it) }),
            style = css(type.ui, 0.84f, 400, lineHeight = 1.45f),
            color = t.ink,
        )
    }
}

// ── Panels ──────────────────────────────────────────────────────────────────

@Composable
internal fun Panel(
    tag: String,
    attention: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    val t = LocalTetherTokens.current
    Column(
        modifier
            .fillMaxWidth()
            .cssSurface(
                RoundedCornerShape(t.radiusMd),
                if (attention) t.attentionBg else t.graphite,
                CssBorder(1.dp, if (attention) t.attentionBorder else t.line),
                t.css.shadowRaised,
            )
            .padding(horizontal = 20.dp, vertical = 17.6.dp)
            .testTag(tag),
        content = content,
    )
}

@Composable
internal fun PanelTitle(text: String, badge: Int? = null, trailing: @Composable RowScope.() -> Unit = {}) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.6.dp)) {
        Row(
            Modifier.semantics(mergeDescendants = true) {
                heading()
                contentDescription = if (badge != null && badge > 0) OverviewPhrases.panelRequests(text, badge) else text
            },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(9.6.dp),
        ) {
            Text(text, style = css(type.ui, 1.15f, 720, trackingEm = -0.02f), color = t.white)
            if (badge != null && badge > 0) {
                Box(
                    Modifier.heightIn(min = 24.dp).widthIn(min = 24.dp).cssSurface(CircleShape, t.attentionBorder).padding(horizontal = 6.4.dp),
                    contentAlignment = Alignment.Center,
                ) { Text("$badge", style = css(type.ui, 0.78f, 700), color = t.attentionInk) }
            }
        }
        trailing()
    }
}

/**
 * overview-panels.tsx:19-107 PendingPanel — the one amber banner ("Needs your attention"): nothing until the panel arrives,
 * the all-clear strip when nothing waits (and nothing waits outside the filters), else ONE amber box with an invisible
 * heading, the session requests oldest first, then the console items (Client IP), the overflow note and the outside link.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PendingPanel(
    panel: OverviewPendingPanel?,
    now: Long,
    filtered: Boolean,
    onReview: (String, String) -> Unit,
    onShowOutside: () -> Unit,
    identityOf: (String) -> OverviewCard?,
    actions: OverviewActions,
    focus: OverviewFocus,
) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    if (panel == null) return
    val items = panel.items
    val consoleItems = panel.consoleItems
    // `total` counts session requests only; the console items add to the heading and the tint.
    val sessionTotal = panel.total
    val total = sessionTotal + consoleItems.size
    val outside = panel.outsideFilters
    if (total == 0 && outside == 0) {
        AllClearStrip(filtered)
        return
    }
    Column(
        Modifier
            .fillMaxWidth()
            .cssSurface(RoundedCornerShape(t.radiusMd), t.attentionBg, CssBorder(1.dp, t.attentionBorder))
            .padding(horizontal = 17.6.dp, vertical = 14.4.dp)
            .testTag(OverviewTags.Pending),
    ) {
        DisposableEffect(focus) {
            focus.headingShown = true
            onDispose { focus.headingShown = false }
        }
        // `<h2 class="visually-hidden" tabIndex=-1>`: the banner's name, and where focus lands after an answered console item leaves.
        Box(
            Modifier
                .size(1.dp)
                .testTag(OverviewTags.PendingHeading)
                .focusRequester(focus.heading)
                .focusable()
                .semantics {
                    heading()
                    contentDescription = OverviewPhrases.needsAttention(total)
                },
        )
        if (total == 0) {
            Text(
                if (filtered) tr("Nothing is waiting for you in these filters.") else tr("Nothing is waiting for you."),
                style = css(type.ui, 0.88f, 400),
                color = t.muted,
            )
        }
        if (items.isNotEmpty() || consoleItems.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(14.4.dp)) {
                var first = true
                items.forEach { item ->
                    if (!first) AttentionDivider()
                    first = false
                    PendingItem(item, now, onReview, identityOf(item.sessionId))
                }
                consoleItems.forEach { item ->
                    androidx.compose.runtime.key(item.id) {
                        if (!first) AttentionDivider()
                        first = false
                        if (item.kind == "client_ip_ask") {
                            ClientIpAskItem(item, actions.onUpdateServerSettings, focus)
                        } else {
                            ClientIpWarningItem(item, now, actions.onOpenClientIpSettings)
                        }
                    }
                }
            }
        }
        if (sessionTotal > items.size) {
            Text(
                OverviewPhrases.moreRequests(sessionTotal - items.size),
                style = css(type.ui, 0.75f, 400),
                color = t.faint,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
        if (outside > 0) {
            Row(
                Modifier
                    .padding(top = 8.dp)
                    .heightIn(min = TetherDimens.touchTargetDp)
                    .clickable(role = Role.Button, onClick = onShowOutside),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.4.dp),
            ) {
                Icon(TetherIcons.TriangleAlert, contentDescription = null, tint = t.attentionInk, modifier = Modifier.size(14.dp))
                Text(OverviewPhrases.outsideRequests(outside), style = css(type.ui, 0.86f, 650), color = t.attentionInk)
            }
        }
    }
}

@Composable
private fun PanelEmpty(icon: ImageVector?, text: String) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        icon?.let { Icon(it, contentDescription = null, tint = t.muted, modifier = Modifier.size(16.dp)) }
        Text(text, style = css(type.ui, 0.88f, 400), color = t.muted)
    }
}

/** Between two entries of the banner: a 1dp attention line (the list's 14.4dp gap follows it). */
@Composable
private fun AttentionDivider() {
    val t = LocalTetherTokens.current
    Box(Modifier.fillMaxWidth().height(1.dp).cssSurface(RoundedCornerShape(0.dp), t.attentionBorder))
}

/** overview-panels.tsx:39-47 + overview.module.css:500-516: the 0-waiting strip (`role="status"`): the check, the web's sentence (no full stop), and "All clear" in mono. */
@Composable
private fun AllClearStrip(filtered: Boolean) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    Row(
        Modifier
            .fillMaxWidth()
            .cssSurface(RoundedCornerShape(t.radiusMd), t.running.copy(alpha = 0.10f), CssBorder(1.dp, t.running.copy(alpha = 0.45f)))
            .padding(horizontal = 14.4.dp, vertical = 11.2.dp)
            .testTag(OverviewTags.AllClear)
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.4.dp)) {
            Icon(TetherIcons.CircleCheck, contentDescription = null, tint = t.running, modifier = Modifier.size(16.dp))
            Text(
                if (filtered) tr("Nothing is waiting for you in these filters") else tr("Nothing is waiting for you"),
                style = css(type.ui, 0.95f, 650),
                color = t.running,
                modifier = Modifier.weight(1f),
            )
        }
        Text(tr("All clear"), style = css(type.mono, 0.8f, 600), color = t.running, maxLines = 1, softWrap = false)
    }
}

/**
 * overview-panels.tsx:55-90 — one session request: the wait chip ("Waiting for you" / "Question" + its age), the provider mark,
 * the session's title, its workspace and branch when its card is on this page, one line of preview (an approval's command as
 * a code chip, else the summary) and a full-width "Review in session".
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PendingItem(item: OverviewPending, now: Long, onReview: (String, String) -> Unit, card: OverviewCard?) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val age = OverviewPresentation.requestAge(item.createdAt, now)
    val approval = item.kind == "approval"
    val sessionTitle = title(item.title)
    // Server text, bounded like the card draws it.
    val workspace = card?.workspace?.label?.takeIf { it.isNotEmpty() }?.let { OverviewPresentation.capped(it, OverviewPresentation.LABEL_CHARS) }
    val branch = card?.branch?.takeIf { it.isNotEmpty() }?.let { OverviewPresentation.capped(it, OverviewPresentation.LABEL_CHARS) }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(7.2.dp),
                verticalArrangement = Arrangement.spacedBy(3.2.dp),
            ) {
                Text(
                    (if (approval) tr("Waiting for you") else tr("Question")) + (age?.let { " · ${OverviewFormat.duration(it)}" } ?: ""),
                    style = css(type.ui, 0.78f, 650),
                    color = t.attentionInk,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier
                        .testTag(OverviewTags.waitChip(item.sessionId, item.requestId))
                        .cssSurface(RoundedCornerShape(t.radiusSm), androidx.compose.ui.graphics.Color.Transparent, CssBorder(1.dp, t.attentionBorder))
                        .padding(horizontal = 8.8.dp, vertical = 2.4.dp)
                        .semantics { if (age != null) contentDescription = OverviewPhrases.waitSpoken(approval, OverviewFormat.describeDuration(age)) },
                )
                Box(Modifier.clearAndSetSemantics { }) { ProviderMark(item.provider) }
                Text(sessionTitle, style = css(type.ui, 1.05f, 700, trackingEm = -0.015f, lineHeight = 1.3f), color = t.white)
                if (workspace != null || branch != null) {
                    Row(Modifier.semantics(mergeDescendants = true) { }, verticalAlignment = Alignment.CenterVertically) {
                        val mono = css(type.mono, 0.8f, 500)
                        workspace?.let { Text(codeText(it, breakAnywhere = true), style = mono, color = t.muted) }
                        if (workspace != null && branch != null) Text(" · ", style = mono, color = t.faint, modifier = Modifier.clearAndSetSemantics { })
                        branch?.let { Text(codeText(it, breakAnywhere = true), style = mono, color = t.muted, modifier = Modifier.semantics { contentDescription = OverviewPhrases.branch(it) }) }
                    }
                }
            }
            val detail = item.detail?.takeIf { approval && it.isNotEmpty() }?.let { OverviewPresentation.capped(it, OverviewPresentation.DETAIL_CHARS) }
            if (detail != null) {
                // A command or path: the code rule (every hidden code point shown as a token), one line.
                Text(
                    codeText("\$ $detail"),
                    style = css(type.mono, 0.82f, 500),
                    color = t.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .testTag(OverviewTags.pendingPreview(item.sessionId, item.requestId))
                        .cssSurface(RoundedCornerShape(t.radiusSm), t.graphite, CssBorder(1.dp, t.line))
                        .padding(horizontal = 9.6.dp, vertical = 5.6.dp),
                )
            } else {
                Text(
                    OverviewPresentation.requestSummary(item),
                    style = css(type.ui, 0.9f, 400),
                    color = t.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag(OverviewTags.pendingPreview(item.sessionId, item.requestId)),
                )
            }
        }
        TetherKey(
            onClick = { onReview(item.sessionId, item.requestId) },
            classes = KeyClasses.ButtonSecondary,
            label = tr("Review in session"),
            contentDescription = tr("Review in session: {sessionTitle}", "sessionTitle" to sessionTitle),
            modifier = Modifier.fillMaxWidth().testTag(OverviewTags.reviewPending(item.sessionId, item.requestId)),
        )
    }
}

// ── Cards ───────────────────────────────────────────────────────────────────

/** overview.tsx `.bannerPointer`: the filter emptied the list, so say where the waiting sessions went. */
@Composable
private fun BannerPointer(count: Int) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    Row(
        Modifier.fillMaxWidth().testTag(OverviewTags.BannerPointer),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.4.dp),
    ) {
        Icon(TetherIcons.TriangleAlert, contentDescription = null, tint = t.attentionInk, modifier = Modifier.size(14.dp))
        Text(
            OverviewPhrases.waitingInBanner(count),
            style = css(type.ui, 0.86f, 500),
            color = t.muted,
        )
    }
}

@Composable
private fun CardGrid(cards: List<OverviewCard>, columns: Int, now: Long, offline: Boolean, updatedAt: Long?, actions: OverviewActions) {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        cards.chunked(columns).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                row.forEach { card -> SessionCard(card, now, offline, updatedAt, actions, Modifier.weight(1f)) }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

private fun statusInk(t: TetherTokens, tone: CardTone): Color = toneColor(t, tone)

private fun toneColor(t: TetherTokens, tone: CardTone): Color = when (tone) {
    CardTone.Running -> t.running
    CardTone.Waiting, CardTone.Attention -> t.attentionInk
    CardTone.Danger -> t.danger
    CardTone.Ready, CardTone.Ended -> t.muted
}

private fun glyph(g: StatusGlyph): ImageVector = when (g) {
    StatusGlyph.Running -> TetherIcons.CircleDot
    StatusGlyph.Waiting -> TetherIcons.CircleAlert
    StatusGlyph.RateLimit -> TetherIcons.Clock
    StatusGlyph.Auth -> TetherIcons.KeyRound
    StatusGlyph.OutcomeUnknown -> TetherIcons.CircleHelp
    StatusGlyph.Interrupted -> Lucide.OctagonPause
    StatusGlyph.Failed, StatusGlyph.NeedsAttention -> TetherIcons.TriangleAlert
    StatusGlyph.Ready -> TetherIcons.CircleCheck
    StatusGlyph.Ended -> TetherIcons.Square
}

/** overview-card.tsx OverviewSessionCard. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SessionCard(card: OverviewCard, now: Long, offline: Boolean, updatedAt: Long?, actions: OverviewActions, modifier: Modifier) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val status = OverviewPresentation.cardStatus(card)
    val waiting = status.tone == CardTone.Waiting
    val since = OverviewPresentation.stateSince(card)
    val elapsed = since?.let { OverviewPresentation.elapsed(it, now) }
    val request = OverviewPresentation.reviewTarget(card)
    val excerpt = OverviewPresentation.shownExcerpt(card, status)
    val cardTitle = title(card.title)
    // SYNC_DESIGN §4.2: a saved copy never claims an agent is running or waiting on you NOW.
    val qualified = if (offline) {
        FreshnessCopy.qualifiedStatus(if (card.status == "running") "active" else card.status, updatedAt, now)
    } else {
        null
    }
    Column(
        modifier
            .cssSurface(
                RoundedCornerShape(t.radiusMd),
                if (waiting) t.attentionBg else t.graphite,
                CssBorder(1.dp, if (waiting) t.attentionBorder else t.line),
                t.css.shadowRaised,
            )
            // B2: the whole card is the open target (the web `.card`), so the "Open" label needs no padded hit area.
            // P8D-FIX3: the card itself is the button (merged semantics: title + "Open"), with no ripple as before.
            .then(
                if (request == null) {
                    Modifier
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClickLabel = tr("Open session"),
                            role = Role.Button,
                        ) { actions.onOpenSession(card.sessionId) }
                        .semantics { contentDescription = tr("Open session: {cardTitle}", "cardTitle" to cardTitle) }
                } else {
                    Modifier
                },
            )
            .padding(20.dp)
            .testTag(OverviewTags.card(card.sessionId)),
    ) {
        // m03 head: the provider mark and name on the left, the status chip on the right.
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.6.dp)) {
            ProviderMark(card.provider)
            Text(
                label(card.providerLabel),
                style = css(type.ui, 0.84f, 600),
                color = t.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            StatusChip(status, qualified, elapsed, card)
        }
        Text(
            cardTitle,
            style = css(type.ui, 1.05f, 700, trackingEm = -0.01f, lineHeight = 1.3f),
            color = t.white,
            modifier = Modifier.padding(top = 13.6.dp).semantics { heading() },
        )
        // Meta (workspace · branch) with the open link where the comp draws its "ctx →" link. The ctx
        // bar itself is omitted: OverviewCard carries no context figure (E4), and `progress` is a
        // different quantity, drawn below as the web draws it.
        Row(Modifier.fillMaxWidth().padding(top = 3.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FlowRow(
                Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(3.2.dp),
            ) {
                val meta = css(type.mono, 0.78f, 500)
                // ta-28i: a workspace's name is code, one line (the sidebar's rule), so a spoof shows.
                Text(
                    codeLabel(OverviewPresentation.capped(card.workspace.label, OverviewPresentation.LABEL_CHARS)),
                    style = meta,
                    color = t.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                card.branch?.takeIf { it.isNotEmpty() }?.let { OverviewPresentation.capped(it, OverviewPresentation.LABEL_CHARS) }?.let { branch ->
                    Text("·", style = meta, color = t.faint, modifier = Modifier.clearAndSetSemantics { })
                    Row(
                        Modifier.semantics(mergeDescendants = true) { contentDescription = OverviewPhrases.branch(SafeText.code(branch)) },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(TetherIcons.GitBranch, contentDescription = null, tint = t.muted, modifier = Modifier.size(12.dp))
                        Text(codeText(branch, breakAnywhere = true), style = meta, color = t.muted)
                    }
                }
            }
            if (request == null) {
                // Decorative: the whole card (above) carries the click, the role and the name.
                Row(
                    Modifier.testTag(OverviewTags.open(card.sessionId)),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Text(tr("Open"), style = css(type.ui, 0.86f, 650), color = t.violet)
                    Icon(TetherIcons.ArrowRight, contentDescription = null, tint = t.violet, modifier = Modifier.size(14.dp))
                }
            }
        }
        Column(Modifier.padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(5.6.dp)) {
            val bodyStyle = css(type.ui, 0.92f, 400, lineHeight = 1.5f)
            val detail = card.attention?.takeIf { card.status != "running" && status.detail != null }
                ?.let { prose(OverviewPhrases.attention(it.kind, it.label)) }?.takeIf { it.isNotEmpty() }
                // v199: a running turn silent for 30 minutes or more says so in the same place.
                ?: card.silentSince?.takeIf { card.status == "running" && !offline }?.let { silentNoticeText(it, now) }
            detail?.let { Text(it, style = bodyStyle, color = t.ink, maxLines = 3, overflow = TextOverflow.Ellipsis) }
            excerpt?.let { shown ->
                val e = shown.copy(text = OverviewPresentation.capped(OverviewPhrases.excerpt(card, shown), OverviewPresentation.EXCERPT_CHARS))
                val lines = if (detail != null) 2 else 3
                if (e.kind == "tool" || e.kind == "request") {
                    Text(codeText(e.text), style = css(type.mono, 0.8f, 500), color = t.muted, maxLines = lines, overflow = TextOverflow.Ellipsis)
                } else {
                    Text(prose(e.text), style = bodyStyle, color = t.ink, maxLines = lines, overflow = TextOverflow.Ellipsis)
                }
            }
            val note = css(type.mono, 0.8f, 500)
            card.progress?.let { p ->
                Text("${p.done} / ${p.total}" + (p.label?.let { " ${prose(it)}" } ?: ""), style = note, color = t.muted)
            }
            card.spawnedRunsActive?.takeIf { it > 0 }?.let { Text(OverviewPhrases.agentRuns(it), style = note, color = t.muted) }
        }
        if (request != null) {
            Spacer(Modifier.height(16.dp))
            TetherKey(
                onClick = { actions.onReviewRequest(card.sessionId, request.requestId) },
                classes = KeyClasses.ButtonPrimary,
                label = tr("Review request"),
                contentDescription = tr("Review request: {cardTitle}", "cardTitle" to cardTitle),
                modifier = Modifier.fillMaxWidth().testTag(OverviewTags.review(card.sessionId)),
                trailing = { Arrow(t.accentInk) },
            )
        }
    }
}

/** m03 status chip: the tone's outline and wash, the state word, then "· <elapsed>" (a saved copy qualifies the word and drops the elapsed). */
@Composable
private fun StatusChip(status: CardStatus, qualified: String?, elapsed: Long?, card: OverviewCard) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val tone = if (qualified != null) CardTone.Ready else status.tone
    val ink = statusInk(t, tone)
    val bg = when (tone) {
        CardTone.Running -> t.css.runBg
        CardTone.Waiting, CardTone.Attention -> t.attentionBg
        CardTone.Danger -> t.dangerWash
        else -> t.graphiteRaised
    }
    val edge = when (tone) {
        CardTone.Running -> t.css.runBorder
        CardTone.Waiting, CardTone.Attention -> t.attentionBorder
        CardTone.Danger -> t.dangerEdge
        else -> t.line
    }
    Row(
        Modifier
            .testTag(OverviewTags.StatusChip)
            .cssSurface(RoundedCornerShape(t.radiusSm), bg, CssBorder(1.dp, edge))
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Icon(if (qualified != null) TetherIcons.History else glyph(status.glyph), contentDescription = null, tint = ink, modifier = Modifier.size(13.dp))
        Text(qualified ?: status.label, style = css(type.ui, 0.8f, 650), color = ink, maxLines = 1, softWrap = false)
        if (elapsed != null && qualified == null) {
            Text("·", style = css(type.ui, 0.8f, 650), color = ink, modifier = Modifier.clearAndSetSemantics { })
            Text(
                OverviewFormat.duration(elapsed),
                style = css(type.mono, 0.78f, 600).copy(fontFeatureSettings = "tnum"),
                color = ink,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.semantics { contentDescription = OverviewPhrases.durationSpoken(card.status, OverviewFormat.describeDuration(elapsed)) },
            )
        }
    }
}

@Composable
internal fun RowScope.Arrow(tint: Color) {
    Icon(TetherIcons.ArrowRight, contentDescription = null, tint = tint, modifier = Modifier.size(15.dp))
}

/** `.providerMark` (overview.module.css 266-277): 1.4rem, the mark 1.15rem; a verified mark's brand tile (globals.css 11204-11224). */
@Composable
private fun ProviderMark(provider: String) {
    val t = LocalTetherTokens.current
    ProviderTile(provider, Modifier.size(22.4.dp), color = t.white, markSize = 18.4.dp, letterSize = 12.sp)
}

@Composable
private fun SkeletonGrid(columns: Int) {
    val t = LocalTetherTokens.current
    Column(
        Modifier.clearAndSetSemantics { contentDescription = tr("Loading sessions") }.testTag(OverviewTags.Loading),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        (0 until 4).chunked(columns).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                row.forEach { _ ->
                    Box(
                        Modifier.weight(1f).height(if (columns == 1) 120.dp else 272.dp)
                            .cssSurface(RoundedCornerShape(t.radiusMd), t.graphite, CssBorder(1.dp, t.line)),
                    )
                }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun EmptyBox(content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    val t = LocalTetherTokens.current
    Column(
        Modifier
            .fillMaxWidth()
            .cssSurface(RoundedCornerShape(t.radiusMd), t.graphite, CssBorder(1.dp, t.lineStrong))
            .padding(32.dp)
            .testTag(OverviewTags.Empty),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        content = content,
    )
}

@Composable
private fun EmptyHeading(text: String, hint: String) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    Icon(Lucide.Inbox, contentDescription = null, tint = t.muted, modifier = Modifier.size(26.dp))
    Text(text, style = css(type.ui, 1.1f, 700), color = t.white, modifier = Modifier.padding(top = 4.dp).semantics { heading() })
    if (hint.isNotEmpty()) Text(hint, style = css(type.ui, 0.9f, 400, lineHeight = 1.5f), color = t.muted)
}

/** overview.tsx:283-289. */
@Composable
private fun NoSessions(onNewSession: () -> Unit) = EmptyBox {
    EmptyHeading(tr("No sessions yet"), tr("Start a session and it appears here while it works, waits for you, or finishes."))
    TetherKey(onClick = onNewSession, classes = KeyClasses.ButtonPrimary, label = tr("New session"), icon = TetherIcons.Plus, iconSize = 16.dp)
}

/** overview.tsx:290-303. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EmptyPage(empty: OverviewPresentation.EmptyPage, choice: OverviewChoice, onChoice: (OverviewChoice) -> Unit) = EmptyBox {
    EmptyHeading(empty.title, empty.hint)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (empty.showAll) TetherKey(onClick = { onChoice(choice.copy(workspace = null, provider = null)) }, label = tr("Show all workspaces and providers"))
        if (empty.showReady) TetherKey(onClick = { onChoice(choice.copy(status = StatusTab.Ready)) }, label = tr("Show ready sessions"))
        if (empty.showActive) TetherKey(onClick = { onChoice(choice.copy(status = StatusTab.Active)) }, label = tr("Show active sessions"))
    }
}

/** overview.tsx:313-323. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Pagination(page: Int, pageCount: Int, shown: Int, total: Int, onPage: (Int) -> Unit) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val (first, last) = OverviewPresentation.pageRange(page, shown, total)
    FlowRow(
        Modifier.fillMaxWidth().semantics { contentDescription = tr("Session pages") },
        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        TetherKey(onClick = { onPage(maxOf(0, page - 1)) }, label = tr("Previous"), icon = TetherIcons.ChevronLeft, iconSize = 16.dp, enabled = page > 0)
        Text(
            OverviewPhrases.pageLine(first, last, total, page + 1, pageCount),
            style = css(type.mono, 0.8f, 500),
            color = t.muted,
            modifier = Modifier.align(Alignment.CenterVertically),
        )
        TetherKey(
            onClick = { onPage(minOf(pageCount - 1, page + 1)) },
            label = tr("Next"),
            enabled = page < pageCount - 1,
            trailing = { Icon(TetherIcons.ChevronRight, contentDescription = null, tint = t.ink, modifier = Modifier.size(16.dp)) },
        )
    }
}

// ── Recent activity ─────────────────────────────────────────────────────────

/** overview-panels.tsx:83-89 ACTIVITY_KIND. */
private fun activityKind(kind: String): Pair<String, ImageVector> = when (kind) {
    "request" -> tr("Request") to TetherIcons.ShieldAlert
    "turn_completed" -> tr("Turn completed") to TetherIcons.CircleCheck
    "tool_result" -> tr("Tool finished") to TetherIcons.Wrench
    "failure" -> tr("Failure") to TetherIcons.TriangleAlert
    else -> tr("Tool started") to Lucide.CirclePlay
}

/** overview-panels.tsx ActivityPanel — the narrow-screen row (mark | title+workspace, time | text). */
@Composable
private fun ActivityPanel(
    activity: List<OverviewActivity>,
    activitySince: Long?,
    live: Boolean,
    onOpen: (String) -> Unit,
    onOpenEventLog: () -> Unit,
) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    Panel(OverviewTags.Activity, attention = false) {
        PanelTitle(tr("Recent activity")) {
            val ink = if (live) t.running else t.muted
            Row(
                Modifier.semantics(mergeDescendants = true) { },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.6.dp),
            ) {
                Box(
                    Modifier.size(8.dp).cssSurface(CircleShape, if (live) ink else Color.Transparent, CssBorder(1.5.dp, ink)),
                )
                Text(if (live) tr("Live") else tr("Paused"), style = css(type.ui, 0.82f, 600), color = ink)
            }
        }
        if (activity.isEmpty()) {
            PanelEmpty(Lucide.MessageSquareText, activitySince?.let { tr("No activity since {clock}.", "clock" to OverviewFormat.clock(it)) } ?: tr("No activity yet."))
        } else {
            Column {
                activity.forEachIndexed { index, record ->
                    if (index > 0) Box(Modifier.fillMaxWidth().height(1.dp).cssSurface(RoundedCornerShape(0.dp), t.line))
                    ActivityRow(record, onOpen)
                }
            }
        }
        // overview-panels.tsx:165-170 `.activityFoot` (overview.module.css:838-849): a 1px --line top rule, 0.5rem above and 0.25rem
        // padding, the link at the start and the note at the end, wrapping on a 0.5rem gap.
        FlowRow(
            Modifier
                .fillMaxWidth()
                .padding(top = 8.dp)
                .drawBehind { drawRect(t.line, Offset.Zero, Size(size.width, 1.dp.toPx())) }
                .padding(top = 1.dp + 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(8.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                Modifier
                    .heightIn(min = TetherDimens.touchTargetDp)
                    .widthIn(min = TetherDimens.touchTargetDp)
                    .clickable(role = Role.Button, onClick = onOpenEventLog)
                    .testTag(OverviewTags.EventLog),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.4.dp),
            ) {
                Text(tr("Open event log"), style = css(type.ui, 0.86f, 650), color = t.violet)
                Icon(TetherIcons.ArrowRight, contentDescription = null, tint = t.violet, modifier = Modifier.size(14.dp))
            }
            activitySince?.let {
                Text(
                    tr("Activity since {clock} (server start)", "clock" to OverviewFormat.clock(it)),
                    style = css(type.ui, 0.75f, 400),
                    color = t.faint,
                )
            }
        }
    }
}

@Composable
private fun ActivityRow(record: OverviewActivity, onOpen: (String) -> Unit) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val (kindLabel, kindIcon) = activityKind(record.kind)
    val failure = record.kind == "failure"
    val rowTitle = title(record.title)
    val workspace = record.workspace?.takeIf { it.isNotEmpty() }?.let { OverviewPresentation.capped(it, OverviewPresentation.LABEL_CHARS) }
    val text = prose(OverviewPhrases.activity(record))
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = TetherDimens.touchTargetDp)
            .clickable(role = Role.Button) { onOpen(record.sessionId) }
            .semantics(mergeDescendants = true) {
                contentDescription = "${OverviewFormat.clock(record.ts)}, $rowTitle" + (workspace?.let { tr(", in workspace {line}", "line" to SafeText.line(it)) } ?: "") + ", $kindLabel: $text"
            }
            .testTag(OverviewTags.activityRow(record.id))
            .padding(horizontal = 4.dp, vertical = 8.8.dp),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.padding(top = 1.dp)) { ProviderMark(record.provider) }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(rowTitle, style = css(type.ui, 0.86f, 620, lineHeight = 1.25f), color = t.white, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    workspace?.let { Text(codeLabel(it), style = css(type.mono, 0.72f, 400, lineHeight = 1.25f), color = t.muted, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                }
                Text(OverviewFormat.clock(record.ts), style = css(type.mono, 0.8f, 500).copy(fontFeatureSettings = "tnum"), color = t.muted)
            }
            Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(6.4.dp)) {
                val ink = if (failure) t.danger else t.muted
                Icon(kindIcon, contentDescription = null, tint = ink, modifier = Modifier.padding(top = 2.dp).size(13.dp))
                Text(text, style = css(type.ui, 0.86f, 500), color = ink)
            }
        }
    }
}

// ── Footer ──────────────────────────────────────────────────────────────────

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Footer(state: OverviewClientState, offline: Boolean, now: Long) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val style = css(type.ui, 0.75f, 400)
    FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(tr("This Tether node · usage and resources are node-wide, never filtered"), style = style, color = t.faint)
        val updated = when {
            state.phase == OverviewPhase.Resyncing -> tr("Updating…")
            state.updatedAt != null -> tr("Updated {ago}", "ago" to OverviewFormat.ago(state.updatedAt, now))
            else -> ""
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            if (updated.isNotEmpty()) Text(updated, style = style, color = t.faint)
            if (offline && state.data != null) {
                Icon(TetherIcons.TriangleAlert, contentDescription = null, tint = t.faint, modifier = Modifier.size(12.dp))
                Text("stale", style = style, color = t.faint)
            }
        }
    }
}


package com.tether.app.ui.usage

import com.tether.app.protocol.i18n.axisDay
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Density
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.tether.app.client.LabelText
import com.tether.app.client.UsageAnalytics
import com.tether.app.client.UsageDay
import com.tether.app.client.UsageSource
import com.tether.app.protocol.i18n.I18n
import com.tether.app.protocol.i18n.perLanguage
import com.tether.app.protocol.i18n.trn
import com.tether.app.protocol.i18n.tr
import com.tether.app.ui.components.CssBorder
import com.tether.app.ui.components.cssSurface
import com.tether.app.ui.components.focusRing
import com.tether.app.ui.icons.TetherIcons
import com.tether.app.ui.shell.cssText
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.theme.LocalTetherTypography
import com.tether.app.ui.theme.TetherTokens
import com.tether.app.ui.theme.VisualStyle
import com.tether.app.ui.theme.tabularNums
import kotlinx.coroutines.delay

/*
 * T9.2: the Usage page — components/usage-dashboard.tsx + usage-dashboard.module.css (the Studio
 * analytics rules at its end win over the structural ones by source order, as on the web). The page
 * is the console's `/usage` route; here it takes the workspace column under the shared top bar,
 * full width, without the rail. The media queries are the page's own width (the web's viewport):
 * ≤ 1100 and ≤ 700 (with the structural 64rem / 44rem ones folded in where Studio does not override).
 */

internal object UsageTags {
    const val Page = "usage-page"
    const val Range = "usage-range"
    fun range(r: UsageRange) = "usage-range-${r.key}"
    const val Refresh = "usage-refresh"
    const val SyncState = "usage-sync-state"
    const val Skeleton = "usage-skeleton"
    const val Error = "usage-error"
    const val TryAgain = "usage-try-again"
    const val Empty = "usage-empty"
    const val OpenConsole = "usage-open-console"
    const val Readings = "usage-readings"
    const val Tiles = "usage-tiles"
    const val Leaders = "usage-leaders"
    const val Chart = "usage-chart"
    const val Heatmap = "usage-heatmap"
    const val Legend = "usage-legend"
    const val Strip = "usage-composition-strip"
    fun heatRow(row: Int) = "usage-heat-row-$row"
    const val Table = "usage-top-sessions"
    const val Footnote = "usage-footnote"
    const val Subtitle = "usage-subtitle"
    const val Tabs = "usage-tabs"
    const val TabPanel = "usage-tabpanel"
    fun tab(t: UsageTab) = "usage-tab-${t.key}"
    fun card(id: String) = "usage-card-$id"
    fun showMore(title: String) = "usage-show-more-$title"
}

/** The stable part of each card's test tag, independent of its title. */
object UsageCardIds {
    val TokensPerDay: String get() = tr("Tokens per day")
    val TokensByHarness: String get() = tr("Tokens by harness")
    val SessionsByHarness: String get() = tr("Sessions by harness")
    val TurnsByHarness: String get() = tr("Turns by harness")
    val TokensByProvider: String get() = tr("Tokens by provider")
    val TokensByModel: String get() = tr("Tokens by model")
    const val TokensByAccount = "tokens-by-account"
    val MostUsedAgents: String get() = tr("Most-used agents")
    val TokenComposition: String get() = tr("Token composition")
    val MostUsedTools: String get() = tr("Most-used tools")
    val TopProjects: String get() = tr("Top projects")
    val EffortMix: String get() = tr("Effort mix")
    val TopSessions: String get() = tr("Top sessions")
    val ActivityByHourUTC: String get() = tr("Activity by hour (UTC)")
}

/** The dataviz palette and ramps (usage-dashboard.module.css:11-58): light steps, dark under Studio dark. */
internal class VizPalette(val series: List<Color>, val seq: List<Color>, val grid: Color) {
    companion object {
        fun of(t: TetherTokens): VizPalette = if (t.skin.isDark) {
            VizPalette(
                // `--s1: var(--accent)` (usage-dashboard.module.css:21, :66): the primary series is the skin's accent.
                listOf(t.accent) + listOf(0xd95926, 0x199e70, 0xc98500, 0xd55181, 0x008300, 0x9085e9, 0xe66767).map(::rgb),
                listOf(Color.White.copy(alpha = 0.05f)) + ramp(t.accent, t.css.bgPanel),
                t.line,
            )
        } else {
            VizPalette(
                listOf(t.accent) + listOf(0xeb6834, 0x1baf7a, 0xeda100, 0xe87ba4, 0x008300, 0x4a3aa7, 0xe34948).map(::rgb),
                listOf(Color.Black.copy(alpha = 0.05f)) + ramp(t.accent, t.css.bgPanel),
                Color.Black.copy(alpha = 0.08f),
            )
        }

        private fun rgb(hex: Int) = Color(0xFF000000 or hex.toLong())

        /** `--seq-1..5` (usage-dashboard.module.css:30-36): `color-mix(in srgb, var(--accent) 20/40/60/80%, var(--bg-panel))`, then the accent itself (a plain sRGB mix; Compose's own lerp mixes in Oklab). */
        internal fun ramp(accent: Color, panel: Color): List<Color> =
            listOf(0.2f, 0.4f, 0.6f, 0.8f).map { f -> Color(panel.red + (accent.red - panel.red) * f, panel.green + (accent.green - panel.green) * f, panel.blue + (accent.blue - panel.blue) * f) } + accent
    }

    /** `var(--sN)`, 1-based. */
    fun s(n: Int): Color = series[(n - 1) % series.size]
}

/** The page's own breakpoints (the web's media queries on the viewport). */
internal data class UsageLayout(val compact: Boolean, val medium: Boolean) {
    companion object {
        fun of(width: Dp) = UsageLayout(compact = width <= 700.dp, medium = width <= 1100.dp)
    }
}

/** A CSS px size as this file's text role. */
private fun px(family: androidx.compose.ui.text.font.FontFamily, size: Float, weight: Int, trackingEm: Float = 0f, lineHeight: Float? = null): TextStyle =
    cssText(family, size / 16f, weight, trackingEm, lineHeight)

/**
 * The Usage page wired to [source]: it fetches the selected range at once, then every
 * [UsageDashboardModel.POLL_MS] while the app is started (the web's visible tab), and again on every
 * return to the foreground (the web's `visibilitychange` / `focus`). [origin] is the server it is
 * drawn for; another server's answer is never shown.
 */
@Composable
fun UsagePage(
    source: UsageSource,
    origin: String?,
    onOpenConsole: () -> Unit,
    modifier: Modifier = Modifier,
    state: UsageDashboardState = rememberUsageDashboardState(origin),
    /** The phone: the range switch rides in the app bar (usage-dashboard.tsx:155 `phoneSlot`), not the page header (:187 `!phone`). */
    rangeInBar: Boolean = false,
) {
    val env = LocalUsageEnv.current
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val started = lifecycle.isAtLeast(Lifecycle.State.STARTED)
    val range = state.range
    LaunchedEffect(source, origin, range, state.refresh, started) {
        if (!started) return@LaunchedEffect
        while (true) {
            val since = UsageDashboardModel.sinceParam(range.days, env.now())
            state.onResult(range, source.analytics(origin, since.ifEmpty { null }))
            delay(UsageDashboardModel.POLL_MS)
        }
    }
    UsageDashboard(state = state, onOpenConsole = onOpenConsole, modifier = modifier, rangeInBar = rangeInBar)
}

/** The page over [state] (stateless but for each breakdown's "Show all"). */
@Composable
fun UsageDashboard(state: UsageDashboardState, onOpenConsole: () -> Unit, modifier: Modifier = Modifier, rangeInBar: Boolean = false) {
    val t = LocalTetherTokens.current
    val env = LocalUsageEnv.current
    BoxWithConstraints(modifier.fillMaxSize().cssSurface(androidx.compose.ui.graphics.RectangleShape, t.mineral).testTag(UsageTags.Page)) {
        val layout = UsageLayout.of(maxWidth)
        val padH = when {
            layout.compact -> 20.dp
            layout.medium -> 28.dp
            else -> (maxWidth * 0.05f).coerceIn(24.dp, 80.dp)
        }
        val padV = when {
            layout.compact -> 24.dp
            layout.medium -> 28.dp
            else -> 40.dp
        }
        val gap = if (layout.compact) 24.dp else 28.dp
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = padH, vertical = padV),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(Modifier.widthIn(max = 1560.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(gap)) {
                Header(state, layout, rangeInBar)
                if (!layout.compact) Text(
                    UsageDashboardModel.syncState(state, env),
                    color = t.muted,
                    style = px(LocalTetherTypography.current.ui, 12f, 400),
                    modifier = Modifier.heightIn(min = 18.dp).semantics { liveRegion = LiveRegionMode.Polite }.testTag(UsageTags.SyncState),
                )
                val data = state.data
                if (state.loading && data == null) Skeleton(layout)
                state.error?.let { ErrorBanner(it, data != null, layout, onTryAgain = state::refreshNow) }
                if (data != null && data.totals.sessions == 0.0) {
                    EmptyRange(layout, onOpenConsole)
                } else if (data != null) {
                    Column(
                        Modifier.fillMaxWidth().semantics { if (state.loading) stateDescription = tr("Updating") }.testTag(UsageTags.Readings),
                        verticalArrangement = Arrangement.spacedBy(if (layout.compact) 24.dp else 28.dp),
                    ) { Readings(state, data, layout, env) }
                }
            }
        }
    }
}

@Composable
private fun Header(state: UsageDashboardState, layout: UsageLayout, rangeInBar: Boolean) {
    val env = LocalUsageEnv.current
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    if (layout.compact) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
            CompactHeading(state, Modifier.weight(1f))
            HeaderActions(state, layout, rangeInBar)
        }
        return
    }
    // `.header`: wraps; Studio aligns flex-start; ≤ 1100 the actions take a full row of their own.
    FlowRow(
        Modifier
            .fillMaxWidth()
            .drawBehind { drawRect(t.line, Offset(0f, size.height - 1.dp.toPx()), Size(size.width, 1.dp.toPx())) }
            .padding(bottom = 1.dp + 28.dp),
        horizontalArrangement = Arrangement.spacedBy(24.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        Column(Modifier.weight(1f, fill = layout.medium).widthIn(min = 0.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.4.dp)) {
                Icon(TetherIcons.ChartColumn, contentDescription = null, tint = t.violetStrong, modifier = Modifier.size(22.dp))
                Text(
                    tr("Usage analytics"),
                    color = t.white,
                    style = px(type.ui, 32f, 700, trackingEm = -0.03f, lineHeight = 1.3f),
                    modifier = Modifier.semantics { heading() },
                )
            }
            Text(
                UsageDashboardModel.subtitle(state.data),
                color = t.muted,
                style = px(type.ui, 13f, 400, lineHeight = 1.7f).tabularNums(),
                modifier = Modifier.padding(top = 10.dp).widthIn(max = 520.dp),
            )
        }
        HeaderActions(state, layout, rangeInBar)
    }
}

/** The phone heading (usage-dashboard.module.css:226-233): `.header` is nowrap, this column (flex 1) holds the 1.5rem title and the mono 0.75rem subtitle; the refresh key sits at its right. */
@Composable
private fun CompactHeading(state: UsageDashboardState, modifier: Modifier) {
    val env = LocalUsageEnv.current
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    Column(modifier.widthIn(min = 0.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            tr("Usage analytics"),
            color = t.white,
            style = px(type.ui, 24f, 700, trackingEm = -0.03f, lineHeight = 1.3f),
            modifier = Modifier.semantics { heading() },
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                UsageDashboardModel.subtitle(state.data),
                color = t.muted,
                style = px(type.mono, 12f, 400, lineHeight = 1.7f).tabularNums(),
                modifier = Modifier.testTag(UsageTags.Subtitle),
            )
            val sync = UsageDashboardModel.syncState(state, env)
            if (sync.isNotEmpty()) Text(
                sync,
                color = t.muted,
                style = px(type.mono, 12f, 400, lineHeight = 1.7f).tabularNums(),
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }.testTag(UsageTags.SyncState),
            )
        }
    }
}

@Composable
private fun HeaderActions(state: UsageDashboardState, layout: UsageLayout, rangeInBar: Boolean) {
    Row(
        Modifier.then(if (layout.medium && !layout.compact) Modifier.fillMaxWidth() else Modifier),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (layout.compact) 8.dp else 10.dp),
    ) {
        if (!rangeInBar) RangeGroup(state.range, layout, onSelect = state::selectRange)
        PageKey(
            onClick = state::refreshNow,
            icon = TetherIcons.RefreshCw,
            contentDescription = tr("Refresh usage"),
            modifier = Modifier.testTag(UsageTags.Refresh),
        )
    }
}

/** The range switch as the phone bar's slot (usage-dashboard.tsx:128-135 `rangeSwitch`, the compact keys). */
@Composable
fun UsageRangeSwitch(state: UsageDashboardState) {
    RangeGroup(state.range, UsageLayout(compact = true, medium = true), onSelect = state::selectRange)
}

/**
 * `.range` (role="group" "Time range"; usage-dashboard.module.css:88-91, phone :238-239): an outlined `--border-control` box on
 * `--bg-raised` (8px corners, 2px gap), the keys 600 13px, the active one `--accent-soft` with `--accent-border` and `--accent` ink.
 */
@Composable
internal fun RangeGroup(current: UsageRange, layout: UsageLayout, onSelect: (UsageRange) -> Unit) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    Row(
        Modifier
            .cssSurface(RoundedCornerShape(8.dp), t.css.bgRaised, CssBorder(1.dp, t.css.borderControl))
            .padding(1.dp)
            .padding(if (layout.compact) 1.dp else 2.dp)
            .semantics { paneTitle = tr("Time range") }
            .testTag(UsageTags.Range),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        UsageRange.entries.forEach { r ->
            val active = r == current
            val interaction = remember { MutableInteractionSource() }
            val focused by interaction.collectIsFocusedAsState()
            val pressed by interaction.collectIsPressedAsState()
            Box(
                Modifier
                    .widthIn(min = 44.dp)
                    .heightIn(min = if (layout.compact) 44.dp else 36.dp)
                    .cssSurface(
                        RoundedCornerShape(6.dp),
                        if (active) t.css.accentSoft else Color.Transparent,
                        CssBorder(1.dp, if (active) t.css.accentBorder else Color.Transparent),
                    )
                    .clickable(interaction, indication = null, role = Role.Button) { onSelect(r) }
                    .focusRing(focused, RoundedCornerShape(6.dp), t.violetStrong)
                    .testTag(UsageTags.range(r))
                    .clearAndSetSemantics {
                        contentDescription = r.description
                        selected = active
                        stateDescription = if (active) tr("Selected") else tr("Not selected")
                    }
                    .padding(horizontal = if (layout.compact) 10.6.dp else 12.2.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    r.label,
                    color = when {
                        active -> t.css.accent
                        pressed -> t.css.inkStrong
                        else -> t.css.inkMuted
                    },
                    maxLines = 1,
                    style = px(type.ui, 13f, 600),
                )
            }
        }
    }
}

/**
 * `.back` / `.refresh` (Studio): 44px tall, `1px --line`, 8px corners on `--graphite`, 13px / 600
 * `--ink`; held (the web's hover) `--violet-wash` with `--violet-strong` ink.
 */
@Composable
internal fun PageKey(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    icon: ImageVector? = null,
    trailingIcon: ImageVector? = null,
    contentDescription: String? = null,
) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(8.dp)
    // Classic (v0.2.40 usage-dashboard.module.css:92-94, :281-289): --bg-raised in a --border-control edge, held --bg-subtle with --ink-strong.
    val classic = t.style == VisualStyle.Classic
    val ink = if (pressed) (if (classic) t.white else t.violetStrong) else t.ink
    val face = if (classic) (if (pressed) t.css.bgSubtle else t.css.bgRaised) else if (pressed) t.violetWash else t.graphite
    Row(
        modifier
            .heightIn(min = 44.dp)
            .widthIn(min = 44.dp)
            .cssSurface(shape, face, CssBorder(1.dp, if (classic) t.css.borderControl else t.line))
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
            .focusRing(focused, shape, t.violetStrong)
            .then(if (contentDescription != null) Modifier.clearAndSetSemantics { this.contentDescription = contentDescription; this.role = Role.Button } else Modifier)
            .padding(horizontal = if (label == null) 0.dp else if (classic) 14.4.dp else 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.4.dp, Alignment.CenterHorizontally),
    ) {
        icon?.let { Icon(it, contentDescription = null, tint = ink, modifier = Modifier.size(15.dp)) }
        label?.let { Text(it, color = ink, maxLines = 1, style = px(type.ui, 13f, 600)) }
        trailingIcon?.let { Icon(it, contentDescription = null, tint = ink, modifier = Modifier.size(14.dp)) }
    }
}

/** `.skeleton`: four (two narrow) 9rem cells on `--tint-sm`, 1px apart. */
@Composable
private fun Skeleton(layout: UsageLayout) {
    val t = LocalTetherTokens.current
    val columns = if (layout.compact) 2 else 4
    Column(
        Modifier
            .fillMaxWidth()
            .cssSurface(RoundedCornerShape(12.dp), Color.Transparent, CssBorder(1.dp, t.line))
            .padding(1.dp)
            .clip(RoundedCornerShape(11.dp))
            .testTag(UsageTags.Skeleton)
            .clearAndSetSemantics { },
        verticalArrangement = Arrangement.spacedBy(1.dp),
    ) {
        (0 until 4).chunked(columns).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(1.dp)) {
                row.forEach { _ -> Box(Modifier.weight(1f).height(144.dp).cssSurface(androidx.compose.ui.graphics.RectangleShape, t.tintSm)) }
            }
        }
    }
}

/** `.error` (role="alert"): the danger wash, the glyph, the sentence and "Try again". */
@Composable
private fun ErrorBanner(error: String, hasData: Boolean, layout: UsageLayout, onTryAgain: () -> Unit) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val text = UsageDashboardModel.errorBanner(error, hasData)
    FlowRow(
        Modifier
            .fillMaxWidth()
            .cssSurface(RoundedCornerShape(8.dp), t.dangerWash)
            .padding(18.dp)
            .semantics { liveRegion = LiveRegionMode.Assertive }
            .testTag(UsageTags.Error),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        Row(Modifier.weight(1f, fill = true).widthIn(min = 160.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(TetherIcons.TriangleAlert, contentDescription = null, tint = t.danger, modifier = Modifier.size(18.dp))
            // The error may carry a server's words (prose rule).
            Text(com.tether.app.ui.text.proseText(text), color = t.danger, style = px(type.ui, 13f, 400, lineHeight = 1.6f), modifier = Modifier.weight(1f))
        }
        PageKey(onClick = onTryAgain, label = tr("Try again"), modifier = Modifier.testTag(UsageTags.TryAgain))
    }
}

/** `.state`: no sessions in the range. */
@Composable
private fun EmptyRange(layout: UsageLayout, onOpenConsole: () -> Unit) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    Column(
        Modifier.fillMaxWidth().padding(horizontal = if (layout.compact) 16.dp else 24.dp, vertical = if (layout.compact) 48.dp else 80.dp).testTag(UsageTags.Empty),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Icon(TetherIcons.ChartColumn, contentDescription = null, tint = t.muted, modifier = Modifier.size(32.dp))
        Text(tr("No usage in this range"), color = t.white, textAlign = TextAlign.Center, style = px(type.ui, 26f, 700, trackingEm = -0.025f), modifier = Modifier.semantics { heading() })
        Text(
            tr("Choose a wider range, or start a session to see its activity here."),
            color = t.muted,
            textAlign = TextAlign.Center,
            style = px(type.ui, 14f, 400, lineHeight = 1.75f),
            modifier = Modifier.widthIn(max = 360.dp),
        )
        PageKey(onClick = onOpenConsole, label = tr("Open console"), trailingIcon = TetherIcons.ArrowLeft, modifier = Modifier.testTag(UsageTags.OpenConsole))
    }
}

// ── The readings ─────────────────────────────────────────────────────────────

@Composable
private fun ColumnScope.Readings(state: UsageDashboardState, data: UsageAnalytics, layout: UsageLayout, env: UsageEnv) {
    val t = LocalTetherTokens.current
    val palette = VizPalette.of(t)
    val tt = data.totals

    if (layout.compact) {
        PhoneReadings(state, data, layout, palette)
    } else DesktopReadings(state, data, layout, palette)

    val unpriced = if (data.unpricedModels.isNotEmpty()) {
        val names = data.unpricedModels.take(3).joinToString(", ") { it.key }
        val extra = if (data.unpricedModels.size > 3) " +${data.unpricedModels.size - 3}" else ""
        UsageFormat.js(tt.costCoveragePct) to names + extra
    } else null

    Text(
        usageFootnote(UsageFormat.dateTime(data.generatedAt, env), tt.costPartial, unpriced),
        color = t.muted,
        style = px(LocalTetherTypography.current.ui, 12f, 400, lineHeight = 1.7f),
        modifier = Modifier.testTag(UsageTags.Footnote),
    )
}

internal enum class TrendMode(val key: String) {
    Tokens("tokens"), Cost("cost"), Activity("activity"),
    ;

    val label: String
        get() = when (this) {
            Tokens -> tr("Tokens")
            Cost -> tr("Cost")
            Activity -> tr("Activity")
        }
}

/** The trend card's head, by what it charts. The phone's Activity title is the short one. */
internal fun trendTitle(mode: TrendMode, phone: Boolean): String = when (mode) {
    TrendMode.Tokens -> tr("Tokens per day")
    TrendMode.Cost -> tr("Est. cost per day")
    TrendMode.Activity -> if (phone) tr("Turns per day") else tr("Turns & sessions per day")
}

internal fun trendNote(mode: TrendMode, days: Int): String = when (mode) {
    TrendMode.Tokens -> daysStacked(days)
    TrendMode.Cost -> trn(days, "{n} days · with 7d avg", "{n} days · with 7d avg")
    TrendMode.Activity -> trn(days, "{n} days · turns & sessions", "{n} days · turns & sessions")
}

internal fun chartDescription(mode: TrendMode): String = when (mode) {
    TrendMode.Tokens -> tr("Tokens per day by component")
    TrendMode.Cost -> tr("Estimated cost per day")
    TrendMode.Activity -> tr("Turns and sessions per day")
}

internal fun activityTitle(local: Boolean): String = if (local) tr("Activity by hour (Local)") else tr("Activity by hour (UTC)")

internal fun heatDescription(local: Boolean): String =
    if (local) tr("Hourly token activity, Sunday through Saturday, local time") else tr("Hourly token activity, Sunday through Saturday, UTC")

private fun zoneItems(): List<Pair<String, String>> = listOf("utc" to "UTC", "local" to tr("Local"))

internal fun cacheSavedSub(savingsUSD: Double): String =
    if (savingsUSD >= 1.0) tr("saved ~{cost}", "cost" to UsageFormat.money(savingsUSD)) else tr("cache reads ÷ all input")

internal fun cacheSub(savingsUSD: Double): String =
    if (savingsUSD >= 1.0) tr("cache reads ÷ all input · saved ~{cost}", "cost" to UsageFormat.money(savingsUSD)) else tr("cache reads ÷ all input")

internal fun averageSub(subagentTokens: String, outPerTurn: Double): String =
    if (outPerTurn > 0.0) {
        tr("{tokens} via subagents · {out} out/turn", "tokens" to subagentTokens, "out" to UsageFormat.compact(outPerTurn))
    } else {
        tr("{tokens} via subagents", "tokens" to subagentTokens)
    }

/** The server's stand-in for a sub-agent run with no type, said in the page's language; any other name stays. */
internal fun agentName(key: String): String = if (key == "(unspecified)") tr("(unspecified)") else key

/** Servers up to v0.2.45 send no per-day cost: a total with every day at zero would draw a flat line, so Cost is left out. */
internal fun trendModes(data: UsageAnalytics): List<TrendMode> =
    if (data.totals.costUSD > 0 && data.byDay.all { it.costUSD == 0.0 }) TrendMode.entries - TrendMode.Cost else TrendMode.entries

/** The local zone's offset in whole hours, rounded as the web's `Math.round` (+5:30 is 6). */
internal fun heatOffsetHours(zone: java.time.ZoneId, nowMs: Long): Int =
    kotlin.math.floor(zone.rules.getOffset(java.time.Instant.ofEpochMilli(nowMs)).totalSeconds / 3600.0 + 0.5).toInt()

/** An account key without its harness prefix; the default account is said in the page's language. */
internal fun accountName(key: String): String = key.removePrefix("claude:").let { if (it == "default") tr("default") else it }

/** An effort level as the web's glossary names it; English shows the server's own word, and so does an unknown level. */
internal fun effortName(key: String): String = when (key) {
    "off" -> tr("off", ctx = "effort level")
    "low" -> tr("low", ctx = "effort level")
    "medium" -> tr("medium", ctx = "effort level")
    "high" -> tr("high", ctx = "effort level")
    "extra" -> tr("extra", ctx = "effort level")
    "xhigh" -> tr("xhigh", ctx = "effort level")
    "max" -> tr("max", ctx = "effort level")
    "ultracode" -> tr("ultracode", ctx = "effort level")
    else -> key
}

/** The delta pill's spoken text (the web's `deltaTitle`): what the change is measured against. */
internal fun deltaTitle(delta: String, days: Double, previous: String): String =
    tr("{delta} vs prior {days}d ({previous})", "delta" to delta, "days" to UsageFormat.whole(days), "previous" to previous)

private fun pctDeltaLabel(current: Double, previous: Double?): String? {
    if (previous == null || previous <= 0.0) return null
    val pct = kotlin.math.round(((current - previous) / previous) * 100.0).toInt()
    if (kotlin.math.abs(pct) > 999) return null
    return if (pct > 0) "+$pct%" else "$pct%"
}

private fun fillCalendarDays(points: List<UsageDay>): List<UsageDay> {
    if (points.size <= 1) return points
    val first = runCatching { java.time.LocalDate.parse(points.first().day) }.getOrNull() ?: return points
    val last = runCatching { java.time.LocalDate.parse(points.last().day) }.getOrNull() ?: return points
    val span = java.time.temporal.ChronoUnit.DAYS.between(first, last).toInt()
    if (span <= 0 || span > 400 || span + 1 == points.size) return points
    val byDay = points.associateBy { it.day }
    return (0..span).map { offset ->
        val day = first.plusDays(offset.toLong()).toString()
        byDay[day] ?: UsageDay(day, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0)
    }
}

private fun shiftHeat(heat: List<Double>, offsetHours: Int): List<Double> {
    if (offsetHours == 0 || heat.isEmpty()) return heat
    val out = MutableList(168) { 0.0 }
    for (i in 0 until minOf(168, heat.size)) {
        val target = ((i + offsetHours) % 168 + 168) % 168
        out[target] = heat[i]
    }
    return out
}

@Composable
private fun CompactSeg(
    items: List<Pair<String, String>>,
    selectedKey: String,
    onSelect: (String) -> Unit,
) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    Row(
        Modifier
            .cssSurface(RoundedCornerShape(7.dp), t.slate, CssBorder(1.dp, t.line))
            .padding(2.dp)
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        items.forEach { (key, label) ->
            val active = key == selectedKey
            Box(
                Modifier
                    .heightIn(min = 28.dp)
                    .cssSurface(RoundedCornerShape(5.dp), if (active) t.accentWash else Color.Transparent)
                    .selectable(selected = active, role = Role.Button) { onSelect(key) }
                    .padding(horizontal = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(label, color = if (active) t.accent else t.muted, maxLines = 1, style = px(type.ui, 11f, if (active) 700 else 500))
            }
        }
    }
}

@Composable
private fun ColumnScope.DesktopReadings(view: UsageDashboardState, data: UsageAnalytics, layout: UsageLayout, palette: VizPalette) {
    val tt = data.totals
    val mu = data.mostUsed
    val fmt = UsageFormat::compact
    val int = UsageFormat::whole
    val tokDelta = pctDeltaLabel(tt.tokens, data.previousPeriod?.tokens)
    val costDelta = pctDeltaLabel(tt.costUSD, data.previousPeriod?.costUSD)
    val tokSpoken = data.previousPeriod?.let { p -> tokDelta?.let { deltaTitle(it, p.days, fmt(p.tokens)) } }
    val costSpoken = data.previousPeriod?.let { p -> costDelta?.let { deltaTitle(it, p.days, UsageFormat.money(p.costUSD)) } }
    val cacheSub = cacheSub(tt.cacheSavingsUSD)
    val avgSub = averageSub(fmt(tt.subagentTokens), tt.outputTokensPerTurn)
    val modes = trendModes(data)
    val trendMode = view.trendMode.takeIf { it in modes } ?: TrendMode.Tokens
    val heatLocal = view.heatLocal
    val env = LocalUsageEnv.current
    val heatOffset = if (heatLocal) heatOffsetHours(env.zone, env.now()) else 0
    val shiftedHeat = remember(data.heat, heatOffset) { shiftHeat(data.heat, heatOffset) }
    val filledDays = remember(data.byDay) { fillCalendarDays(data.byDay) }

    TileBank(
        layout,
        listOf(
            TileSpec(TetherIcons.Coins, tr("Total tokens"), fmt(tt.tokens), sub = { SplitSub(data) }, delta = tokDelta, deltaSpoken = tokSpoken),
            TileSpec(TetherIcons.Percent, tr("Cache efficiency"), "${UsageFormat.js(tt.cacheEfficiencyPct)}%", subText = cacheSub),
            TileSpec(TetherIcons.Coins, tr("Est. cost"), UsageFormat.money(tt.costUSD), subText = tr("known models only"), badge = if (tt.costPartial) tr("partial") else null, delta = costDelta, deltaSpoken = costSpoken),
            TileSpec(TetherIcons.Layers, tr("Avg / session"), fmt(tt.avgTokensPerSession), subText = avgSub),
        ),
    )
    Leaders(
        layout,
        listOf(
            TileSpec(TetherIcons.Server, tr("Top harness"), mu.harness?.key ?: "—", subText = mu.harness?.let { tr("{js}% of tokens", "js" to UsageFormat.js(it.sharePct)) }),
            TileSpec(TetherIcons.Cpu, tr("Top provider"), mu.provider?.key ?: "—", subText = mu.provider?.let { tr("{js}% of tokens", "js" to UsageFormat.js(it.sharePct)) }),
            TileSpec(TetherIcons.Bot, tr("Top agent"), mu.agent?.key?.let(::agentName) ?: "—", subText = mu.agent?.let { agentRuns(it.value, it.sharePct) }),
            TileSpec(TetherIcons.Boxes, tr("Top model"), mu.model?.key ?: "—", subText = mu.model?.let { tr("{js}% of tokens", "js" to UsageFormat.js(it.sharePct)) }),
        ),
    )

    val trendTitle = trendTitle(trendMode, phone = false)
    val trendNote = trendNote(trendMode, data.byDay.size)
    Card(
        UsageCardIds.TokensPerDay,
        trendTitle,
        trendNote,
        layout,
        icon = TetherIcons.Activity,
        aside = { CompactSeg(modes.map { it.key to it.label }, trendMode.key) { k -> view.trendMode = TrendMode.entries.first { it.key == k } } },
    ) { AreaChart(filledDays, palette, trendMode) }

    CardGrid(layout) {
        buildList<@Composable () -> Unit> {
            add { Card(UsageCardIds.TokensByHarness, tr("Tokens by harness"), null, layout) { BarList("Tokens by harness", data.byHarness.map { it.key to it.tokens }, palette, byIndex = true, fmt = fmt) } }
            add { Card(UsageCardIds.SessionsByHarness, tr("Sessions by harness"), null, layout) { BarList("Sessions by harness", data.byHarness.map { it.key to it.sessions }, palette, byIndex = true, fmt = int) } }
            add { Card(UsageCardIds.TurnsByHarness, tr("Turns by harness"), null, layout) { BarList("Turns by harness", data.byHarness.map { it.key to it.turns }, palette, byIndex = true, fmt = int) } }
            add { Card(UsageCardIds.TokensByProvider, tr("Tokens by provider"), null, layout) { BarList("Tokens by provider", data.byProvider.map { it.key to it.tokens }, palette, byIndex = true, fmt = fmt) } }
            add { Card(UsageCardIds.TokensByModel, tr("Tokens by model"), null, layout) { BarList("Tokens by model", data.byModel.map { it.key to it.tokens }, palette, byIndex = true, fmt = fmt, mono = true) } }
            if (data.byAccount.isNotEmpty()) {
                add { Card(UsageCardIds.TokensByAccount, tr("Tokens by account"), null, layout) { BarList(UsageCardIds.TokensByAccount, data.byAccount.map { accountName(it.key) to it.tokens }, palette, byIndex = true, fmt = fmt, mono = true) } }
            }
            add { Card(UsageCardIds.MostUsedAgents, tr("Most-used agents"), tr("subagent runs"), layout) { BarList("Most-used agents", data.byAgent.take(8).map { agentName(it.key) to it.count }, palette, color = palette.s(7), fmt = int) } }
        }
    }

    Card(UsageCardIds.TokenComposition, tr("Token composition"), tr("what the tokens were"), layout) { Composition(data, palette, layout.compact) }

    Card(
        UsageCardIds.ActivityByHourUTC,
        activityTitle(heatLocal),
        null,
        layout,
        aside = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CompactSeg(zoneItems(), if (heatLocal) "local" else "utc") { view.heatLocal = it == "local" }
                HeatLegend(palette)
            }
        },
    ) { Heatmap(shiftedHeat, palette, layout.compact, heatLocal) }

    CardGrid(layout) {
        listOf<@Composable () -> Unit>(
            { Card(UsageCardIds.MostUsedTools, tr("Most-used tools"), tr("tool calls"), layout) { BarList("Most-used tools", data.byTool.take(8).map { it.key to it.count }, palette, color = palette.s(3), fmt = int, mono = true) } },
            { Card(UsageCardIds.TopProjects, tr("Top projects"), tr("by tokens"), layout) { BarList("Top projects", data.byProject.take(8).map { UsageFormat.shortPath(it.key) to it.tokens }, palette, color = palette.s(1), fmt = fmt, mono = true) } },
            {
                Card(UsageCardIds.EffortMix, tr("Effort mix"), tr("assistant turns"), layout) {
                    BarList("Effort mix", data.effort.sortedByDescending { it.second }.map { effortName(it.first) to it.second }, palette, color = palette.s(4), fmt = int)
                }
            },
        )
    }

    Card(UsageCardIds.TopSessions, tr("Top sessions"), tr("tap column to sort"), layout) { TopSessionsTable(view, data, layout) }
}

/** The phone tabs (usage-dashboard.tsx PHONE_TABS): one breakdown panel shows at a time. */
internal enum class UsageTab(val key: String) {
    Harness("harness"), Agents("agents"), Heatmap("heatmap"), Sessions("sessions"),
    ;

    val label: String
        get() = when (this) {
            Harness -> tr("Harness")
            Agents -> tr("Agents")
            Heatmap -> tr("Heatmap", ctx = "tab")
            Sessions -> tr("Sessions")
        }
}

/** m04 on a phone (usage-dashboard.tsx PhoneBody): the leaders line inside the tile bank, the trend card, then the tabbed breakdown. */
@Composable
private fun ColumnScope.PhoneReadings(view: UsageDashboardState, data: UsageAnalytics, layout: UsageLayout, palette: VizPalette) {
    val tt = data.totals
    val fmt = UsageFormat::compact
    val tokDelta = pctDeltaLabel(tt.tokens, data.previousPeriod?.tokens)
    val costDelta = pctDeltaLabel(tt.costUSD, data.previousPeriod?.costUSD)
    val tokSpoken = data.previousPeriod?.let { p -> tokDelta?.let { deltaTitle(it, p.days, fmt(p.tokens)) } }
    val costSpoken = data.previousPeriod?.let { p -> costDelta?.let { deltaTitle(it, p.days, UsageFormat.money(p.costUSD)) } }
    val cacheSub = cacheSavedSub(tt.cacheSavingsUSD)
    val modes = trendModes(data)
    val trendMode = view.trendMode.takeIf { it in modes } ?: TrendMode.Tokens
    val filledDays = remember(data.byDay) { fillCalendarDays(data.byDay) }
    TileBank(
        layout,
        listOf(
            TileSpec(TetherIcons.Coins, tr("Total tokens"), fmt(tt.tokens), sub = { SplitSub(data) }, delta = tokDelta, deltaSpoken = tokSpoken),
            TileSpec(TetherIcons.Percent, tr("Cache efficiency"), "${UsageFormat.js(tt.cacheEfficiencyPct)}%", subText = cacheSub, compactLabel = tr("Cache eff.")),
            TileSpec(TetherIcons.Coins, tr("Est. cost"), UsageFormat.money(tt.costUSD), subText = tr("known models only"), badge = if (tt.costPartial) tr("partial") else null, delta = costDelta, deltaSpoken = costSpoken),
            TileSpec(TetherIcons.Layers, tr("Avg / session"), fmt(tt.avgTokensPerSession), subText = tr("{tokens} via subagents", "tokens" to fmt(tt.subagentTokens))),
        ),
        footer = { PhoneLeaders(data) },
    )
    val trendTitle = trendTitle(trendMode, phone = true)
    val trendNote = trendNote(trendMode, data.byDay.size)
    Card(
        UsageCardIds.TokensPerDay,
        trendTitle,
        trendNote,
        layout,
        icon = TetherIcons.Activity,
        aside = { CompactSeg(modes.map { it.key to it.label }, trendMode.key) { k -> view.trendMode = TrendMode.entries.first { it.key == k } } },
    ) {
        AreaChart(filledDays, palette, trendMode)
        Composition(data, palette, layout.compact)
    }
    TabbedBreakdown(view, data, layout, palette)
}

/** `Leader` (phone): "Harness: claude 75%" on one line each, the value in mono and cut with an ellipsis. */
@Composable
private fun PhoneLeaders(data: UsageAnalytics) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val mu = data.mostUsed
    val items = listOf(
        Triple(tr("Harness"), mu.harness?.key, mu.harness?.let { "${UsageFormat.js(it.sharePct)}%" }),
        Triple(tr("Model"), mu.model?.key?.removePrefix("claude-"), mu.model?.let { "${UsageFormat.js(it.sharePct)}%" }),
        Triple(tr("Agent"), mu.agent?.key?.let(::agentName), mu.agent?.let { "(${UsageFormat.whole(it.value)})" }),
        Triple(tr("Provider"), mu.provider?.key, mu.provider?.let { "${UsageFormat.js(it.sharePct)}%" }),
    )
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp).testTag(UsageTags.Leaders), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // Large text in Portuguese leaves half a row too narrow for the longer labels and the name: one leader per row.
        val perRow = if (I18n.locale(java.util.Locale.US) != java.util.Locale.US && LocalDensity.current.fontScale >= 1.15f) 1 else 2
        items.chunked(perRow).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { (label, value, detail) ->
                    Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("$label:", color = t.muted, maxLines = 1, style = px(type.ui, 12f, 400))
                        Text(
                            value ?: "—",
                            color = t.ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = px(type.mono, 12f, 700),
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        detail?.let { Text(it, color = t.ink, maxLines = 1, style = px(type.mono, 12f, 700)) }
                    }
                }
                if (row.size < perRow) Spacer(Modifier.weight(1f))
            }
        }
    }
}

/** `.tabs` + `.tabPanel`: Harness / Agents / Heatmap / Sessions as one tablist over one panel (roving selection, Role.Tab). */
@Composable
private fun TabbedBreakdown(view: UsageDashboardState, data: UsageAnalytics, layout: UsageLayout, palette: VizPalette) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    var tab by rememberSaveable { mutableStateOf(UsageTab.Harness) }
    val fmt = UsageFormat::compact
    val int = UsageFormat::whole
    Column(
        Modifier
            .fillMaxWidth()
            .cssSurface(RoundedCornerShape(12.dp), t.graphite, CssBorder(1.dp, t.line))
            .padding(1.dp)
            .padding(horizontal = 18.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        FlowRow(
            Modifier.fillMaxWidth().selectableGroup().semantics { paneTitle = tr("Breakdown") }.testTag(UsageTags.Tabs),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            UsageTab.entries.forEach { x ->
                val active = x == tab
                val interaction = remember { MutableInteractionSource() }
                val focused by interaction.collectIsFocusedAsState()
                val shape = RoundedCornerShape(8.dp)
                Box(
                    Modifier
                        // `.tabBtn { flex: 1 1 auto; min-width: 0 }` (usage-dashboard.module.css:245-246): the tabs fill the row.
                        .weight(1f, fill = true)
                        .heightIn(min = 44.dp)
                        .cssSurface(shape, if (active) t.accentWash else t.graphite, CssBorder(1.dp, if (active) t.accent else t.line))
                        .selectable(selected = active, interactionSource = interaction, indication = null, role = Role.Tab) { tab = x }
                        .focusRing(focused, shape, t.violetStrong)
                        .testTag(UsageTags.tab(x))
                        .padding(horizontal = 6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    // `.tabBtn` (usage-dashboard.module.css:246): `600 0.8125rem var(--font-ui)`, sans, one weight.
                    Text(x.label, color = if (active) t.violetStrong else t.muted, maxLines = 1, style = px(type.ui, 13f, 600))
                }
            }
        }
        Column(Modifier.fillMaxWidth().semantics { paneTitle = tab.label }.testTag(UsageTags.TabPanel), verticalArrangement = Arrangement.spacedBy(24.dp)) {
            when (tab) {
                UsageTab.Harness -> {
                    Cell(UsageCardIds.TokensByHarness, tr("Tokens by harness"), tr("tokens · sessions · turns")) {
                        BarList(
                            "Tokens by harness",
                            data.byHarness.map { it.key to it.tokens },
                            palette,
                            byIndex = true,
                            fmt = fmt,
                            texts = data.byHarness.map { "${fmt(it.tokens)} · ${UsageDashboardModel.sessionCount(it.sessions, short = true)} · ${UsageDashboardModel.turnCount(it.turns, short = false)}" },
                        )
                    }
                    Cell(UsageCardIds.TokensByProvider, tr("Tokens by provider"), null) { BarList("Tokens by provider", data.byProvider.map { it.key to it.tokens }, palette, byIndex = true, fmt = fmt) }
                    Cell(UsageCardIds.TokensByModel, tr("Tokens by model"), null) { BarList("Tokens by model", data.byModel.map { it.key to it.tokens }, palette, byIndex = true, fmt = fmt, mono = true) }
                    if (data.byAccount.isNotEmpty()) {
                        Cell(UsageCardIds.TokensByAccount, tr("Tokens by account"), null) { BarList(UsageCardIds.TokensByAccount, data.byAccount.map { accountName(it.key) to it.tokens }, palette, byIndex = true, fmt = fmt, mono = true) }
                    }
                }
                UsageTab.Agents -> {
                    Cell(UsageCardIds.MostUsedAgents, tr("Most-used agents"), tr("subagent runs")) { BarList("Most-used agents", data.byAgent.map { agentName(it.key) to it.count }, palette, color = palette.s(7), fmt = int) }
                    Cell(UsageCardIds.MostUsedTools, tr("Most-used tools"), tr("tool calls")) { BarList("Most-used tools", data.byTool.map { it.key to it.count }, palette, color = palette.s(3), fmt = int, mono = true) }
                    Cell(UsageCardIds.TopProjects, tr("Top projects"), tr("by tokens")) { BarList("Top projects", data.byProject.map { UsageFormat.shortPath(it.key) to it.tokens }, palette, color = palette.s(1), fmt = fmt, mono = true) }
                    Cell(UsageCardIds.EffortMix, tr("Effort mix"), tr("assistant turns")) { BarList("Effort mix", data.effort.sortedByDescending { it.second }.map { effortName(it.first) to it.second }, palette, color = palette.s(4), fmt = int) }
                }
                UsageTab.Heatmap -> {
                    val heatLocal = view.heatLocal
                    val env = LocalUsageEnv.current
                    val heatOffset = if (heatLocal) heatOffsetHours(env.zone, env.now()) else 0
                    val shiftedHeat = remember(data.heat, heatOffset) { shiftHeat(data.heat, heatOffset) }
                    Cell(
                        UsageCardIds.ActivityByHourUTC,
                        activityTitle(heatLocal),
                        null,
                        aside = {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                CompactSeg(zoneItems(), if (heatLocal) "local" else "utc") { view.heatLocal = it == "local" }
                                HeatLegend(palette)
                            }
                        },
                    ) { Heatmap(shiftedHeat, palette, layout.compact, heatLocal) }
                }
                UsageTab.Sessions -> {
                    Cell(UsageCardIds.TopSessions, tr("Top sessions"), tr("tap column to sort")) { TopSessionsTable(view, data, layout) }
                }
            }
        }
    }
}

/** `Cell`: a panel section's own small head (title, note, aside) over its body. */
@Composable
internal fun Cell(id: String, title: String, note: String?, aside: (@Composable () -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    Column(Modifier.fillMaxWidth().testTag(UsageTags.card(id)), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp), itemVerticalAlignment = Alignment.Bottom) {
            Text(title, color = t.white, style = px(type.ui, 14f, 700, trackingEm = -0.01f), modifier = Modifier.semantics { heading() })
            note?.let { Text(it, color = t.muted, style = px(type.ui, 11f, 400, lineHeight = 1.6f)) }
            aside?.invoke()
        }
        content()
    }
}


private data class TileSpec(
    val icon: ImageVector,
    val label: String,
    val value: String,
    val subText: String? = null,
    val badge: String? = null,
    val delta: String? = null,
    val deltaSpoken: String? = null,
    val sub: (@Composable () -> Unit)? = null,
    val compactLabel: String? = null,
)

/** The raw total never stands alone: the split right under it (usage-dashboard.tsx:247-253). */
@Composable
private fun SplitSub(data: UsageAnalytics) {
    val t = LocalTetherTokens.current
    val b = SpanStyle(color = t.ink, fontWeight = FontWeight(650))
    val tt = data.totals
    Text(
        buildAnnotatedString {
            append(tr("output "))
            withStyle(b) { append(UsageFormat.compact(tt.output)) }
            append(tr(" · cache read "))
            withStyle(b) { append(UsageFormat.compact(tt.cacheRead)) }
            append(tr(" · cache write "))
            withStyle(b) { append(UsageFormat.compact(tt.cacheCreation)) }
        },
        color = t.muted,
        style = tileSubStyle(),
    )
}

@Composable
private fun tileSubStyle(): TextStyle {
    val compact = LocalUsageCompact.current
    return px(LocalTetherTypography.current.ui, if (compact) 11f else 12f, 400, lineHeight = 1.6f).tabularNums()
}

private val LocalUsageCompact = androidx.compose.runtime.compositionLocalOf { false }

/** `.tiles`: one bordered bank, four across (two from ≤ 700, the third starting a new row). */
@Composable
private fun TileBank(layout: UsageLayout, tiles: List<TileSpec>, footer: (@Composable () -> Unit)? = null) {
    val t = LocalTetherTokens.current
    val columns = if (layout.compact) 2 else 4
    val pad = when {
        layout.compact -> Pair(16.dp, 20.dp)
        layout.medium -> Pair(22.dp, 22.dp)
        else -> Pair(26.dp, 26.dp)
    }
    androidx.compose.runtime.CompositionLocalProvider(LocalUsageCompact provides layout.compact) {
        Column(
            Modifier
                .fillMaxWidth()
                .cssSurface(RoundedCornerShape(12.dp), t.graphite, CssBorder(1.dp, t.line))
                .padding(1.dp)
                .testTag(UsageTags.Tiles),
        ) {
            // The minimum-intrinsic height comes out short when a tile's delta pill wraps, and cuts the line under it
            // (seen in Portuguese at 1.3x). There the row takes its measured height and draws the dividers itself.
            val english = I18n.locale(java.util.Locale.US) == java.util.Locale.US
            tiles.chunked(columns).forEachIndexed { r, row ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .then(if (english) Modifier.height(IntrinsicSize.Min) else Modifier)
                        .then(if (r > 0) Modifier.drawBehind { drawRect(t.line, Offset.Zero, Size(size.width, 1.dp.toPx())) }.padding(top = 1.dp) else Modifier)
                        .then(
                            if (english) Modifier else Modifier.drawBehind {
                                for (c in 1 until row.size) drawRect(t.line, Offset(size.width * c / row.size, 0f), Size(1.dp.toPx(), size.height))
                            },
                        ),
                ) {
                    row.forEachIndexed { c, tile ->
                        Box(
                            Modifier
                                .weight(1f)
                                .then(if (english) Modifier.fillMaxHeight() else Modifier)
                                .then(if (c > 0 && english) Modifier.drawBehind { drawRect(t.line, Offset.Zero, Size(1.dp.toPx(), size.height)) } else Modifier)
                                .then(if (c > 0) Modifier.padding(start = 1.dp) else Modifier),
                        ) {
                            Tile(tile, Modifier.padding(horizontal = pad.first, vertical = pad.second), big = true, layout = layout)
                        }
                    }
                }
            }
            footer?.let { f ->
                Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(bottomStart = 11.dp, bottomEnd = 11.dp)).drawBehind { drawRect(t.line, Offset.Zero, Size(size.width, 1.dp.toPx())) }.cssSurface(androidx.compose.ui.graphics.RectangleShape, t.mineral).padding(top = 1.dp)) { f() }
            }
        }
    }
}

/** `.leaders`: the quieter strip, no frame but its bottom rule, 16px (14px narrow) values. */
@Composable
private fun Leaders(layout: UsageLayout, tiles: List<TileSpec>) {
    val t = LocalTetherTokens.current
    val columns = if (layout.compact) 2 else 4
    val inset = if (layout.compact) 16.dp else 26.dp
    androidx.compose.runtime.CompositionLocalProvider(LocalUsageCompact provides layout.compact) {
        Column(
            Modifier
                .fillMaxWidth()
                .drawBehind { drawRect(t.line, Offset(0f, size.height - 1.dp.toPx()), Size(size.width, 1.dp.toPx())) }
                .padding(top = 2.dp, bottom = 26.dp + 1.dp)
                .testTag(UsageTags.Leaders),
            verticalArrangement = Arrangement.spacedBy(if (layout.compact) 20.dp else 0.dp),
        ) {
            tiles.chunked(columns).forEach { row ->
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                    row.forEachIndexed { c, tile ->
                        Box(
                            Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .then(if (c > 0) Modifier.drawBehind { drawRect(t.line, Offset.Zero, Size(1.dp.toPx(), size.height)) }.padding(start = 1.dp) else Modifier),
                        ) {
                            Tile(tile, Modifier.padding(start = if (c == 0) 0.dp else inset, end = inset), big = false, layout = layout)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Tile(tile: TileSpec, modifier: Modifier, big: Boolean, layout: UsageLayout) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    Column(modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(if (big) 12.dp else 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.4.dp)) {
            Icon(tile.icon, contentDescription = null, tint = t.muted, modifier = Modifier.size(14.dp))
            Text(if (layout.compact && tile.compactLabel != null) tile.compactLabel else tile.label, color = t.muted, style = px(type.ui, if (layout.compact) 11f else 12f, 600))
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
            val valueStyle = if (big && layout.compact) {
                // Numeric telemetry is mono (DESIGN.md Honest-Mono; web `.tileValue` on the phone): Fira Code bold.
                px(type.mono, 26f, 700, lineHeight = 1.25f)
            } else if (big) {
                px(type.ui, if (layout.medium) 28f else 34f, 650, trackingEm = -0.035f, lineHeight = 1.25f)
            } else {
                px(type.ui, if (layout.compact) 14f else 16f, 650, trackingEm = -0.01f, lineHeight = 1.5f)
            }
            // A leader's value is server text (a harness, provider, agent or model name): the label rule.
            // A number too wide for its tile breaks between figure and unit (Portuguese joins them with a no-break space), never inside a word.
            Text(if (big) tile.value.replace('\u00a0', ' ') else LabelText.label(tile.value).ifEmpty { tile.value }, color = t.white, style = valueStyle.tabularNums())
            tile.badge?.let { Badge(it) }
            tile.delta?.let { DeltaChip(it, tile.deltaSpoken) }
        }
        tile.sub?.invoke() ?: tile.subText?.let { Text(it, color = t.muted, style = tileSubStyle()) }
    }
}

/** Period-over-period delta pill on KPI tiles. */
@Composable
private fun DeltaChip(text: String, spoken: String?) {
    val t = LocalTetherTokens.current
    val positive = text.startsWith("+")
    Text(
        text,
        color = if (positive) t.accent else t.muted,
        style = px(LocalTetherTypography.current.mono, 10f, 650).tabularNums(),
        modifier = Modifier
            .then(if (spoken != null) Modifier.semantics { contentDescription = spoken } else Modifier)
            .cssSurface(RoundedCornerShape(4.dp), if (positive) t.accentWash else t.mineral, CssBorder(1.dp, if (positive) t.accent else t.line))
            .padding(horizontal = 5.dp, vertical = 2.dp),
    )
}

/** `.badge` (Studio): the amber wash, `--warning` ink, 10px / 650. */
@Composable
private fun Badge(text: String) {
    val t = LocalTetherTokens.current
    Text(
        text,
        color = t.warning,
        style = px(LocalTetherTypography.current.ui, 10f, 650),
        modifier = Modifier.cssSurface(RoundedCornerShape(4.dp), t.amberWash).padding(horizontal = 6.dp, vertical = 3.dp),
    )
}

/** `.grid2`: three across, two from ≤ 1100, one from ≤ 700; rows align at the top. */
@Composable
private fun CardGrid(layout: UsageLayout, cards: () -> List<@Composable () -> Unit>) {
    val columns = when {
        layout.compact -> 1
        layout.medium -> 2
        else -> 3
    }
    Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
        cards().chunked(columns).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.Top) {
                row.forEach { card -> Box(Modifier.weight(1f)) { card() } }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** `.card`: `--graphite`, `1px --line`, 12px; its head (title, note) then the body. */
@Composable
private fun Card(
    id: String,
    title: String,
    note: String?,
    layout: UsageLayout,
    icon: ImageVector? = null,
    aside: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    Column(
        Modifier
            .fillMaxWidth()
            .cssSurface(RoundedCornerShape(12.dp), t.graphite, CssBorder(1.dp, t.line))
            .padding(1.dp)
            .padding(horizontal = if (layout.compact) 18.dp else 26.dp, vertical = if (layout.compact) 22.dp else 26.dp)
            .testTag(UsageTags.card(id)),
        verticalArrangement = Arrangement.spacedBy(if (layout.compact) 20.dp else 24.dp),
    ) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.Start), verticalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.Bottom) {
            val titleStyle = px(type.ui, if (layout.compact) 15f else 16f, 700, trackingEm = -0.015f)
            val measurer = rememberTextMeasurer()
            // Only for longer languages: English keeps the web's own wrapping.
            val titleWidth = if (I18n.locale(java.util.Locale.US) == java.util.Locale.US) 0.dp else
                with(LocalDensity.current) { measurer.measure(title, titleStyle).size.width.toDp() } + if (icon != null) 18.dp else 0.dp
            Row(Modifier.weight(1f, fill = true).widthIn(min = titleWidth), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                icon?.let { Icon(it, contentDescription = null, tint = t.white, modifier = Modifier.size(14.dp)) }
                Text(title, color = t.white, style = titleStyle, modifier = Modifier.semantics { heading() })
            }
            note?.let { Text(it, color = t.muted, style = px(type.ui, if (layout.compact) 11f else 12f, 400, lineHeight = 1.6f)) }
            aside?.invoke()
        }
        content()
    }
}

/**
 * `BarList`: label and value on one line, the meter under them (zero is zero: no minimum fill), at
 * most eight rows until "Show all N". [byIndex] colours each row by its rank (`colorByIndex`).
 */
@Composable
private fun BarList(
    id: String,
    rows: List<Pair<String, Double>>,
    palette: VizPalette,
    fmt: (Double) -> String,
    byIndex: Boolean = false,
    color: Color = palette.s(1),
    mono: Boolean = false,
    texts: List<String>? = null,
) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    if (rows.isEmpty()) {
        Text(tr("No data"), color = t.muted, style = px(type.ui, 12f, 400, lineHeight = 1.6f))
        return
    }
    var expanded by rememberSaveable(id) { mutableStateOf(false) }
    val max = maxOf(1.0, rows.maxOf { it.second })
    val visible = if (expanded) rows else rows.take(8)
    Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
        visible.forEachIndexed { i, (key, value) ->
            val fill = if (byIndex) palette.series[i % palette.series.size] else color
            Column(
                Modifier.fillMaxWidth().semantics(mergeDescendants = true) { contentDescription = "$key: ${fmt(value)}" },
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), itemVerticalAlignment = Alignment.Bottom) {
                    // Every key is server text (a harness, model, tool, path…): the code rule for ids, the label rule otherwise.
                    Text(
                        if (mono) com.tether.app.ui.text.codeLabel(key) else AnnotatedString(LabelText.label(key).ifEmpty { key }),
                        color = t.ink,
                        style = if (mono) px(type.mono, 11.84f, 400, lineHeight = 1.6f) else px(type.ui, 13f, 400, lineHeight = 1.6f),
                        modifier = Modifier.weight(1f),
                    )
                    Text(texts?.getOrNull(i) ?: fmt(value), color = t.muted, maxLines = 1, style = px(type.mono, 12f, 400).tabularNums())
                }
                Box(Modifier.fillMaxWidth().height(6.dp).cssSurface(RoundedCornerShape(4.dp), t.mineral)) {
                    val fraction = (value / max).toFloat().coerceIn(0f, 1f)
                    if (fraction > 0f) Box(Modifier.fillMaxWidth(fraction).fillMaxHeight().cssSurface(RoundedCornerShape(4.dp), fill))
                }
            }
        }
        if (rows.size > 8) {
            val interaction = remember { MutableInteractionSource() }
            Box(
                Modifier
                    .padding(top = 4.dp)
                    .fillMaxWidth()
                    .heightIn(min = 44.dp)
                    .cssSurface(RoundedCornerShape(7.dp), t.mineral)
                    .clickable(interaction, indication = null, role = Role.Button) { expanded = !expanded }
                    .semantics { stateDescription = if (expanded) tr("Expanded") else tr("Collapsed") }
                    .testTag(UsageTags.showMore(id)),
                contentAlignment = Alignment.Center,
            ) {
                Text(if (expanded) tr("Show fewer") else tr("Show all {size}", "size" to rows.size), color = t.ink, style = px(type.ui, 12f, 400))
            }
        }
    }
}

/** `space-between` that wraps before two entries come closer than 4dp (the English legend sits just over that). */
private val SpreadApart = object : Arrangement.Horizontal {
    override val spacing = 4.dp
    override fun Density.arrange(totalSize: Int, sizes: IntArray, layoutDirection: LayoutDirection, outPositions: IntArray) =
        with(Arrangement.SpaceBetween) { arrange(totalSize, sizes, layoutDirection, outPositions) }
}

/** `.legend` (usage-dashboard.module.css:158-161, phone :242): wrapped swatches with their words, 0.15rem / 1rem gaps, spread on the phone. */
@Composable
private fun Legend(items: List<Pair<String, Color>>, values: List<String>? = null, compact: Boolean = false) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    FlowRow(
        Modifier.fillMaxWidth().testTag(UsageTags.Legend),
        horizontalArrangement = if (compact) SpreadApart else Arrangement.spacedBy(16.dp),
        verticalArrangement = Arrangement.spacedBy(2.4.dp),
    ) {
        items.forEachIndexed { i, (label, color) ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.6.dp)) {
                Box(Modifier.size(8.dp).cssSurface(RoundedCornerShape(2.dp), color))
                Text(
                    buildAnnotatedString {
                        append(label)
                        values?.getOrNull(i)?.let { v ->
                            append(" · ")
                            withStyle(SpanStyle(color = t.ink, fontWeight = FontWeight(650))) { append(v) }
                        }
                    },
                    color = t.muted,
                    style = px(type.ui, 12f, 400).tabularNums(),
                )
            }
        }
    }
}

/** `Composition`: one 10px stacked bar (module.css:156), 5.6px above the legend (:155) (only the non-zero parts), then the legend with each total. */
@Composable
private fun Composition(data: UsageAnalytics, palette: VizPalette, compact: Boolean) {
    val t = LocalTetherTokens.current
    val c = data.tokenComposition
    val parts = listOf(
        Triple(tr("Cache read"), c.cacheRead, palette.s(1)),
        Triple(tr("Cache write"), c.cacheCreation, palette.s(2)),
        Triple(tr("Output"), c.output, palette.s(3)),
        Triple(tr("Input"), c.input, palette.s(4)),
    )
    val total = maxOf(1.0, parts.sumOf { it.second })
    Column(verticalArrangement = Arrangement.spacedBy(5.6.dp)) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(10.dp)
                .testTag(UsageTags.Strip)
                .cssSurface(RoundedCornerShape(5.dp), t.slate)
                // usage-dashboard.module.css:156 `.stack` border-radius 5px + overflow hidden: the end segments clip round.
                .clip(RoundedCornerShape(5.dp))
                .clearAndSetSemantics {
                    contentDescription = parts.joinToString(", ") { (k, v, _) -> "$k ${UsageFormat.compact(v)} (${String.format(I18n.locale(java.util.Locale.US), "%.1f", v / total * 100)}%)" }
                },
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            parts.filter { it.second > 0 }.forEach { (_, v, color) ->
                Box(Modifier.weight((v / total).toFloat().coerceAtLeast(0.0001f)).widthIn(min = 1.dp).fillMaxHeight().cssSurface(androidx.compose.ui.graphics.RectangleShape, color))
            }
            val rest = 1f - parts.filter { it.second > 0 }.sumOf { it.second / total }.toFloat()
            if (rest > 0.0001f) Spacer(Modifier.weight(rest))
        }
        Legend(parts.map { it.first to it.third }, parts.map { UsageFormat.compact(it.second) }, compact = compact)
    }
}

/** Stacking order, bottom → top (usage-dashboard.tsx:322-327): cache read at the base. */
private val COMP_SERIES by perLanguage { listOf(tr("Cache read"), tr("Cache write"), tr("Output"), tr("Input")) }

private fun UsageDay.component(i: Int): Double = when (i) {
    0 -> cacheRead
    1 -> cacheCreation
    2 -> output
    else -> input
}

/**
 * `AreaChart`: the web's 900 × 210 SVG (40 padding) drawn at the card's width (never under 720, so a
 * phone scrolls it sideways, `.chartViewport`): three gridlines with their values, the four stacked
 * layers at 0.85, a dot on each day's total, and day labels (every ⌈n/8⌉-th and the last).
 */
@Composable
private fun AreaChart(points: List<UsageDay>, palette: VizPalette, mode: TrendMode = TrendMode.Tokens) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    if (points.isEmpty()) {
        Text(tr("No data"), color = t.muted, style = px(type.ui, 12f, 400, lineHeight = 1.6f))
        return
    }
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val english = I18n.locale(java.util.Locale.US) == java.util.Locale.US
    Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val width = maxOf(maxWidth, 720.dp)
            val height = width * (210f / 900f)
            Box(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
                Canvas(
                    Modifier
                        .width(width)
                        .height(height)
                        .semantics {
                            contentDescription = chartDescription(mode)
                            stateDescription = chartSpoken(points.size, points.maxOf { it.tokens })
                        }
                        .testTag(UsageTags.Chart),
                ) {
                    val w = 900f
                    val h = 210f
                    val pad = 44f
                    val s = size.width / w
                    val n = points.size
                    val axis = TextStyle(fontFamily = type.ui, fontSize = with(density) { (12f * s).toSp() }, color = t.muted).tabularNums()

                    val max = when (mode) {
                        TrendMode.Tokens -> maxOf(1.0, points.maxOf { it.tokens })
                        TrendMode.Cost -> maxOf(0.01, points.maxOf { it.costUSD })
                        TrendMode.Activity -> maxOf(1.0, points.maxOf { it.turns })
                    }
                    fun tickText(v: Double) = when (mode) {
                        TrendMode.Tokens -> UsageFormat.compact(v)
                        TrendMode.Cost -> UsageFormat.money2(v)
                        TrendMode.Activity -> UsageFormat.whole(v)
                    }
                    // Money labels, and Portuguese's longer "708,2 mil", can be wider than the web's fixed margin.
                    val left = if (mode == TrendMode.Cost || !english) {
                        maxOf(pad, listOf(0f, 0.5f, 1f).maxOf { measurer.measure(tickText(max * it), axis).size.width } / s + 14f)
                    } else {
                        pad
                    }
                    fun x(i: Int) = (left + if (n == 1) (w - left - pad) / 2 else (i.toFloat() / (n - 1)) * (w - left - pad)) * s
                    fun y(v: Double) = (h - pad - (v / max).toFloat() * (h - 2 * pad)) * s
                    for (f in listOf(0f, 0.5f, 1f)) {
                        val ty = (h - pad - f * (h - 2 * pad)) * s
                        drawLine(palette.grid, Offset(left * s, ty), Offset((w - pad) * s, ty), strokeWidth = 1f * s)
                        val label = measurer.measure(tickText(max * f), axis)
                        drawText(label, topLeft = Offset(4f * s, ty + 3f * s - label.firstBaseline))
                    }

                    when (mode) {
                        TrendMode.Tokens -> {
                            val stacks = points.map { p -> var sum = 0.0; List(4) { i -> sum += p.component(i); sum } }
                            for (si in 0 until 4) {
                                val path = Path()
                                points.indices.forEach { i -> if (i == 0) path.moveTo(x(i), y(stacks[i][si])) else path.lineTo(x(i), y(stacks[i][si])) }
                                points.indices.reversed().forEach { i -> path.lineTo(x(i), y(if (si == 0) 0.0 else stacks[i][si - 1])) }
                                path.close()
                                drawPath(path, palette.s(si + 1).copy(alpha = 0.85f))
                            }
                            points.forEachIndexed { i, p -> drawCircle(t.white.copy(alpha = 0.9f), radius = 2.5f * s, center = Offset(x(i), y(p.tokens))) }
                        }
                        TrendMode.Cost -> {
                            val area = Path()
                            val line = Path()
                            val maLine = Path()
                            points.forEachIndexed { i, p ->
                                val px = x(i); val py = y(p.costUSD)
                                if (i == 0) { area.moveTo(px, py); line.moveTo(px, py) } else { area.lineTo(px, py); line.lineTo(px, py) }
                                val from = maxOf(0, i - 6)
                                var sum = 0.0
                                for (k in from..i) sum += points[k].costUSD
                                val my = y(sum / (i - from + 1))
                                if (i == 0) maLine.moveTo(px, my) else maLine.lineTo(px, my)
                            }
                            area.lineTo(x(n - 1), y(0.0)); area.lineTo(x(0), y(0.0)); area.close()
                            drawPath(area, palette.s(3).copy(alpha = 0.35f))
                            drawPath(line, palette.s(3), style = Stroke(width = 2f * s))
                            drawPath(maLine, palette.s(4), style = Stroke(width = 1.5f * s, pathEffect = PathEffect.dashPathEffect(floatArrayOf(5f * s, 4f * s))))
                            points.forEachIndexed { i, p -> drawCircle(t.white.copy(alpha = 0.9f), radius = 2.5f * s, center = Offset(x(i), y(p.costUSD))) }
                        }
                        TrendMode.Activity -> {
                            val maxSess = maxOf(1.0, points.maxOf { it.sessions })
                            fun ySess(v: Double) = (h - pad - (v / maxSess).toFloat() * (h - 2 * pad)) * s
                            val area = Path()
                            val turnsLine = Path()
                            val sessLine = Path()
                            points.forEachIndexed { i, p ->
                                val px = x(i); val py = y(p.turns); val sy = ySess(p.sessions)
                                if (i == 0) { area.moveTo(px, py); turnsLine.moveTo(px, py); sessLine.moveTo(px, sy) }
                                else { area.lineTo(px, py); turnsLine.lineTo(px, py); sessLine.lineTo(px, sy) }
                            }
                            area.lineTo(x(n - 1), y(0.0)); area.lineTo(x(0), y(0.0)); area.close()
                            drawPath(area, palette.s(1).copy(alpha = 0.35f))
                            drawPath(turnsLine, palette.s(1), style = Stroke(width = 2f * s))
                            drawPath(sessLine, palette.s(2), style = Stroke(width = 1.6f * s))
                            points.forEachIndexed { i, p -> drawCircle(t.white.copy(alpha = 0.9f), radius = 2.5f * s, center = Offset(x(i), y(p.turns))) }
                        }
                    }

                    val every = kotlin.math.ceil(n / 8.0).toInt().coerceAtLeast(1)
                    points.forEachIndexed { i, p ->
                        if (i % every == 0 || i == n - 1) {
                            val label = measurer.measure(axisDay(p.day), axis)
                            drawText(label, topLeft = Offset(x(i) - label.size.width / 2f, (h - 8f) * s - label.firstBaseline))
                        }
                    }
                }
            }
        }
        when (mode) {
            TrendMode.Tokens -> Unit
            TrendMode.Cost -> Legend(listOf(tr("Daily cost") to palette.s(3), tr("7d moving avg") to palette.s(4)))
            TrendMode.Activity -> Legend(listOf(tr("Turns") to palette.s(1), tr("Active sessions") to palette.s(2)))
        }
    }
}

private val DOW by perLanguage { listOf(tr("Sun"), tr("Mon"), tr("Tue"), tr("Wed"), tr("Thu"), tr("Fri"), tr("Sat")) }

/** `.heatLegend`: Less ▢▢▢ More. */
@Composable
private fun HeatLegend(palette: VizPalette) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.clearAndSetSemantics { }) {
        Text(tr("Less"), color = t.muted, style = px(type.ui, 11f, 400))
        listOf(0, 2, 5).forEach { Box(Modifier.size(10.4.dp).cssSurface(RoundedCornerShape(2.dp), palette.seq[it])) }
        Text(tr("More"), color = t.muted, style = px(type.ui, 11f, 400))
    }
}

/** `Heatmap`: 7 rows × 24 hours (UTC), six buckets of the busiest hour; scrolls sideways under 480. */
@Composable
private fun Heatmap(heat: List<Double>, palette: VizPalette, compact: Boolean, local: Boolean) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val max = maxOf(1.0, heat.maxOrNull() ?: 0.0)
    fun bucket(v: Double): Color {
        if (v <= 0) return palette.seq[0]
        val f = v / max
        return when {
            f < 0.2 -> palette.seq[1]
            f < 0.4 -> palette.seq[2]
            f < 0.6 -> palette.seq[3]
            f < 0.8 -> palette.seq[4]
            else -> palette.seq[5]
        }
    }
    // `.heatGrid` (module.css:164-172): 2rem label column + 24 columns, 3px gaps; the phone drops the 30rem minimum and the scroll
    // (:255-258: all 24 columns fit, 2px column gap, a label as wide as its own text), cells 1.1rem tall (:219).
    val gap = if (compact) 2.dp else 3.dp
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val width = if (compact) maxWidth else maxOf(maxWidth, 480.dp)
        Box(
            Modifier
                .fillMaxWidth()
                .let { if (compact) it else it.horizontalScroll(rememberScrollState()) }
                .semantics { contentDescription = heatDescription(local) }
                .testTag(UsageTags.Heatmap),
        ) {
            Column(Modifier.width(width).padding(bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                DOW.forEachIndexed { row, day ->
                    Row(Modifier.testTag(UsageTags.heatRow(row)).clearAndSetSemantics { }, horizontalArrangement = Arrangement.spacedBy(gap), verticalAlignment = Alignment.CenterVertically) {
                        Text(day, color = t.muted, style = px(type.ui, 11f, 400), modifier = Modifier.width(32.dp))
                        repeat(24) { h ->
                            Box(
                                Modifier
                                    .weight(1f)
                                    .height(if (compact) 17.6.dp else 24.dp)
                                    .cssSurface(RoundedCornerShape(3.dp), bucket(heat.getOrElse(row * 24 + h) { 0.0 })),
                            )
                        }
                    }
                }
                Row(Modifier.clearAndSetSemantics { }, horizontalArrangement = Arrangement.spacedBy(gap)) {
                    Spacer(Modifier.width(32.dp))
                    repeat(24) { h ->
                        Box(Modifier.weight(1f), contentAlignment = Alignment.TopStart) {
                            if (h % 6 == 0) Text(
                                "$h", color = t.muted, softWrap = false, style = px(type.mono, 10f, 400),
                                modifier = Modifier.wrapContentWidth(align = Alignment.Start, unbounded = true),
                            )
                            else Spacer(Modifier.height(1.dp))
                        }
                    }
                }
            }
        }
    }
}

/**
 * The top-sessions table (`.tableScroll` / `.table`): nine columns sized to their widest cell
 * (`white-space: nowrap`; the three mono columns stop at 16rem with an ellipsis), stretched to the
 * card when narrower; it scrolls sideways, and down past 36rem under a header that stays put.
 */
@Composable
private fun TopSessionsTable(view: UsageDashboardState, data: UsageAnalytics, layout: UsageLayout) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val headStyle = px(type.ui, 12f, 600)
    val cellStyle = px(type.ui, 13f, 400)
    val monoStyle = px(type.mono, 12f, 400)
    val numStyle = px(type.mono, 13f, 400).tabularNums()
    val heads = listOf(tr("Session"), tr("Model"), tr("Project"), tr("Turns"), tr("Output"), tr("Cache read", ctx = "column"), tr("Cache write", ctx = "column"), tr("Tokens"), tr("Est. cost"))
    val numeric = setOf(3, 4, 5, 6, 7, 8)
    val sortCol = view.sortCol
    val sortDesc = view.sortDesc
    val sorted = remember(data.topSessions, sortCol, sortDesc) {
        val cmp: (com.tether.app.client.UsageSession) -> Double = { s ->
            when (sortCol) {
                3 -> s.turns
                4 -> s.output
                5 -> s.cacheRead
                6 -> s.cacheCreation
                8 -> s.costUSD
                else -> s.tokens
            }
        }
        if (sortDesc) data.topSessions.sortedByDescending(cmp) else data.topSessions.sortedBy(cmp)
    }
    val rows = sorted.map { s ->
        val costText = when {
            s.costUSD > 0 -> UsageFormat.money2(s.costUSD) + if (s.costPartial) "*" else ""
            s.costPartial && s.tokens > 0 -> tr("estimate unavailable")
            else -> "—"
        }
        listOf(
            s.sessionId.take(8),
            s.model ?: "—",
            UsageFormat.shortPath(s.cwd),
            UsageFormat.whole(s.turns),
            UsageFormat.compact(s.output),
            UsageFormat.compact(s.cacheRead),
            UsageFormat.compact(s.cacheCreation),
            UsageFormat.compact(s.tokens),
            costText,
        )
    }
    val padH = if (layout.compact) 12.dp else 16.dp
    val padHead = 14.dp
    val padCell = if (layout.compact) 14.dp else 16.dp
    val maxMono = 256.dp
    val widths = remember(rows, layout, type) {
        heads.indices.map { c ->
            val head = measurer.measure(heads[c], headStyle).size.width
            val cells = rows.maxOfOrNull { r -> measurer.measure(r[c], if (c in numeric) numStyle else if (c < 3) monoStyle else cellStyle).size.width } ?: 0
            // The cell's padding rounds each side to whole pixels: add it the same way, or the widest text loses a pixel.
            with(density) { (maxOf(head, cells) + padH.roundToPx() * 2).toDp().let { if (c < 3) minOf(it, maxMono + padH * 2) else it } }
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth().semantics { contentDescription = tr("Top sessions by token usage") }.testTag(UsageTags.Table)) {
        val natural = widths.fold(0.dp) { a, b -> a + b }
        val stretch = if (natural < maxWidth) maxWidth / natural else 1f
        val cols = widths.map { it * stretch }
        Box(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
            Column(Modifier.width(cols.fold(0.dp) { a, b -> a + b })) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .cssSurface(androidx.compose.ui.graphics.RectangleShape, t.mineral)
                        .drawBehind { drawRect(t.line, Offset(0f, size.height - 1.dp.toPx()), Size(size.width, 1.dp.toPx())) }
                        .semantics(mergeDescendants = true) { heading() },
                ) {
                    heads.forEachIndexed { c, head ->
                        val active = c in numeric && c == sortCol
                        Text(
                            head,
                            color = if (active) t.white else t.muted,
                            maxLines = 1,
                            textAlign = if (c in numeric) TextAlign.End else TextAlign.Start,
                            style = headStyle,
                            modifier = Modifier
                                .width(cols[c])
                                .then(
                                    if (c in numeric) {
                                        Modifier.clickable(role = Role.Button) {
                                            if (view.sortCol == c) view.sortDesc = !view.sortDesc else { view.sortCol = c; view.sortDesc = true }
                                        }
                                    } else Modifier
                                )
                                .padding(horizontal = padH, vertical = padHead),
                        )
                    }
                }
                Column(Modifier.heightIn(max = 576.dp - 44.dp).verticalScroll(rememberScrollState())) {
                    rows.forEachIndexed { r, cells ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .then(if (r < rows.lastIndex) Modifier.drawBehind { drawRect(t.line, Offset(0f, size.height - 1.dp.toPx()), Size(size.width, 1.dp.toPx())) } else Modifier)
                                .semantics(mergeDescendants = true) {},
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            cells.forEachIndexed { c, cell ->
                                Text(
                                    if (c == 1 || c == 2 || c == 0) com.tether.app.ui.text.codeLabel(cell) else AnnotatedString(cell),
                                    color = t.ink,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = if (c in numeric) TextAlign.End else TextAlign.Start,
                                    style = if (c in numeric) numStyle else if (c < 3) monoStyle else cellStyle,
                                    modifier = Modifier.width(cols[c]).padding(horizontal = padH, vertical = padCell),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

internal fun chartSpoken(days: Int, peakTokens: Double): String =
    trn(days, "{size} days, peak {compact} tokens", "{size} days, peak {compact} tokens", "size" to days, "compact" to UsageFormat.compact(peakTokens))

internal fun daysStacked(days: Int): String = trn(days, "{n} days · stacked by component", "{n} days · stacked by component")

internal fun agentRuns(runs: Double, sharePct: Double): String =
    trn(pluralOf(runs), "{count} runs · {share}%", "{count} runs · {share}%", "count" to UsageFormat.whole(runs), "share" to UsageFormat.js(sharePct))

/** [unpriced] is (share of tokens priced, the unpriced models' names); it is said only when the cost is partial. */
internal fun usageFootnote(time: String, partial: Boolean, unpriced: Pair<String, String>? = null): String = when {
    !partial -> tr("Generated {time} · Cost estimates cover known models. ", "time" to time)
    unpriced == null -> tr("Generated {time} · Cost estimates cover known models. Some models are unpriced.", "time" to time)
    else -> tr(
        "Generated {time} · Cost estimates cover known models. Some models are unpriced. ({pct}% of tokens priced; unpriced: {names})",
        "time" to time, "pct" to unpriced.first, "names" to unpriced.second,
    )
}

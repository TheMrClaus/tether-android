package com.tether.app.ui.inspector

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tether.app.protocol.helpers.BackgroundWorkGlyph
import com.tether.app.protocol.helpers.BackgroundWorkRow
import com.tether.app.protocol.helpers.BgStopState
import com.tether.app.protocol.i18n.tr
import com.tether.app.ui.chat.BackgroundWorkUi
import com.tether.app.ui.components.SpinningIcon
import com.tether.app.ui.icons.TetherIcons
import com.tether.app.ui.shell.cssText
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.theme.LocalTetherTypography

/*
 * R1 (inspector.tsx:442-536, background-work.tsx:251-288, telemetry-panel.css:133-145/291-330/363-373/378-411): the "Background & sub-agents"
 * band's work rows, Stop keys and state lines.
 */

internal val STOP_STATE_STOPPING: String get() = tr("stopping…")
internal val STOP_STATE_FAILED: String get() = tr("could not be stopped")

/** H.1.9: where focus goes when the focused Stop's row leaves: the next row's Stop, else the previous, else the band heading. */
@Stable
internal class StopFocus {
    val requesters = HashMap<String, FocusRequester>()
    var focusedKey: String? = null
    var previous: List<String> = emptyList()
    fun requesterFor(key: String): FocusRequester = requesters.getOrPut(key) { FocusRequester() }
}

/** Run [rescue] logic when [keys] change: pure ordering so it is unit-testable. */
internal fun rescueTarget(previous: List<String>, keys: List<String>, lost: String?): String? {
    if (lost == null || lost in keys) return null
    val at = previous.indexOf(lost)
    val after = previous.drop(at + 1).firstOrNull { it in keys }
    val before = previous.take(maxOf(at, 0)).reversed().firstOrNull { it in keys }
    return after ?: before
}

@Composable
internal fun StopFocusEffect(focus: StopFocus, keys: List<String>, heading: FocusRequester) {
    val id = keys.joinToString("\u0000")
    LaunchedEffect(id) {
        val prev = focus.previous
        focus.previous = keys
        val lost = focus.focusedKey
        if (lost == null || lost in keys) return@LaunchedEffect
        focus.focusedKey = null
        val target = rescueTarget(prev, keys, lost)
        if (target != null) runCatching { focus.requesterFor(target).requestFocus() } else runCatching { heading.requestFocus() }
    }
}

/** One non-clickable `ti-run-row ti-bg-work-row`: glyph, name and the "running" line. */
@Composable
internal fun BgWorkRowView(row: BackgroundWorkRow) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val glyph = when (row.glyph) {
        BackgroundWorkGlyph.Terminal -> TetherIcons.Terminal
        BackgroundWorkGlyph.Bot -> TetherIcons.Bot
        BackgroundWorkGlyph.Activity -> TetherIcons.Activity
    }
    val name = if (row.noun.isEmpty()) row.fullLabel else "${row.noun}: ${row.fullLabel}"
    Column(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .padding(start = 8.dp, end = 8.dp, top = 7.2.dp, bottom = 7.2.dp)
            .semantics(mergeDescendants = true) { contentDescription = tr("{name}, running", "name" to name) }
            .testTag(InspectorTags.BgWorkRow),
        verticalArrangement = Arrangement.spacedBy(3.2.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.4.dp)) {
            Icon(glyph, contentDescription = null, tint = t.muted, modifier = Modifier.size(12.dp))
            Text(
                row.label,
                style = cssText(if (row.labelIsCode) type.mono else type.ui, 0.82f, 620),
                color = t.white,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(tr("running"), style = cssText(type.ui, 0.66f, 400), color = t.muted, modifier = Modifier.padding(start = 18.4.dp))
    }
}

/** `.ti-bg-stop`: a sibling of the row button, never inside it. A Stopping key keeps focus and does nothing. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BgStopKey(row: BackgroundWorkRow, state: BgStopState?, work: BackgroundWorkUi, focus: StopFocus, keys: androidx.compose.runtime.State<List<String>>, modifier: Modifier = Modifier) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val stopping = state?.phase == BgStopState.Phase.Stopping
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val focused by source.collectIsFocusedAsState()
    val hot = pressed || focused
    val shape = RoundedCornerShape(t.radiusSm)
    TooltipBox(
        positionProvider = TooltipDefaults.rememberPlainTooltipPositionProvider(),
        tooltip = { PlainTooltip { Text(row.nextWords) } },
        state = rememberTooltipState(),
        modifier = modifier,
    ) {
        Row(
            Modifier
                .heightIn(min = 44.dp)
                .alpha(if (stopping) 0.55f else 1f)
                .background(if (hot) t.dangerWash else androidx.compose.ui.graphics.Color.Transparent, shape)
                .border(1.dp, if (hot) t.dangerEdge else t.line, shape)
                .focusRequester(focus.requesterFor(row.key))
                .onFocusChanged {
                    if (it.isFocused) focus.focusedKey = row.key else if (focus.focusedKey == row.key && row.key in keys.value) focus.focusedKey = null
                }
                .clickable(interactionSource = source, indication = null, role = Role.Button) { work.tap(row) }
                .semantics {
                    contentDescription = row.stopName
                    stateDescription = if (stopping) tr("stopping") else row.nextWords
                }
                .padding(horizontal = 10.dp)
                .testTag(InspectorTags.BgStop),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Icon(TetherIcons.CircleStop, contentDescription = null, tint = t.danger, modifier = Modifier.size(11.dp))
            Text(tr("Stop"), style = cssText(type.ui, 0.72f, 600), color = t.danger, modifier = Modifier.padding(start = 4.dp), maxLines = 1)
        }
    }
}

/** `.ti-bg-state`: empty at rest (a polite live region), "stopping…" with a spinner, or "could not be stopped" with the server's error as its tooltip. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BgStateLine(state: BgStopState?) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val phase = state?.phase
    val live = Modifier.fillMaxWidth().padding(start = 26.4.dp, end = 8.dp, bottom = 5.6.dp).semantics { liveRegion = LiveRegionMode.Polite }.testTag(InspectorTags.BgState)
    if (phase != BgStopState.Phase.Stopping && phase != BgStopState.Phase.Failed) {
        Box(live)
        return
    }
    val failed = phase == BgStopState.Phase.Failed
    val line: @Composable () -> Unit = {
        Row(live, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            if (failed) Icon(TetherIcons.TriangleAlert, contentDescription = null, tint = t.danger, modifier = Modifier.size(11.dp))
            else SpinningIcon(TetherIcons.Loader, t.muted, 11.dp)
            Text(if (failed) STOP_STATE_FAILED else STOP_STATE_STOPPING, style = cssText(type.ui, 0.66f, 400), color = if (failed) t.danger else t.muted)
        }
    }
    val error = state?.error
    if (failed && error != null) {
        TooltipBox(
            positionProvider = TooltipDefaults.rememberPlainTooltipPositionProvider(),
            tooltip = { PlainTooltip { Text(error) } },
            state = rememberTooltipState(),
            content = line,
        )
    } else {
        line()
    }
}

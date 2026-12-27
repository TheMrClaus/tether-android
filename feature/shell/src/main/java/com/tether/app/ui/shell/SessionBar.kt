package com.tether.app.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tether.app.client.Handover
import com.tether.app.protocol.i18n.tr
import com.tether.app.protocol.model.AgentSession
import com.tether.app.ui.components.StatusTone
import com.tether.app.ui.components.cssSurface
import com.tether.app.ui.icons.TetherIcons
import com.tether.app.client.LabelText
import com.tether.app.ui.text.proseDirection
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.theme.LocalTetherTypography
import androidx.compose.material3.Text

/**
 * One row of the phone session bar's `⋯` menu (topbar.tsx `TopBarSessionAction`, built by dashboard.tsx:2367-2400):
 * a label with an optional second line, an icon, and whether it stays open after the press (the copy rows swap their
 * label to confirm), is unavailable (the row stays focusable and does nothing; [hint] is the reason) or is the one
 * destructive row.
 */
class SessionMenuRow(
    val key: String,
    val label: String,
    val icon: ImageVector,
    val hint: String? = null,
    val enabled: Boolean = true,
    val keepOpen: Boolean = false,
    val danger: Boolean = false,
    /** The accessible name when the web's differs from the visible label (subagent-swimlane.tsx:33 `aria-label`); null: the label. */
    val description: String? = null,
    /** The web's `aria-pressed` (subagent-swimlane.tsx:32): null for a plain action. */
    val toggled: Boolean? = null,
    val onPress: () -> Unit,
)

/**
 * The `Session` section in the web's order (dashboard.tsx:2370-2390): Rename, Pin, Copy working directory, Copy resume
 * command (only with a server-built command), Copy Tether id, Restart engine (GH #287, dashboard.tsx:2378; only with a row), Hand over / Stop handover (not
 * with the Hidden state), End session. Pure: the labels, their order and what is enabled are the contract.
 */
fun sessionMenuRows(
    session: AgentSession,
    actions: WorkspaceHeaderActions,
    copiedPath: Boolean,
    copiedTetherId: Boolean,
    copiedResumeCommand: Boolean,
    /** Owner 12-19: the in-console browser pane's toggle, a row here instead of a key on the band (null: no row). */
    onToggleBrowser: (() -> Unit)? = null,
    /** The pane's state, the chip's `aria-pressed`. */
    browserOpen: Boolean = false,
): List<SessionMenuRow> = buildList {
    add(SessionMenuRow("rename", tr("Rename session"), TetherIcons.Pencil, onPress = actions.onRename))
    add(SessionMenuRow("pin", if (session.pinned) tr("Unpin session") else tr("Pin session"), TetherIcons.Pin, onPress = actions.onTogglePinned))
    add(SessionMenuRow("copy-path", if (copiedPath) tr("Copied working directory") else tr("Copy working directory"), if (copiedPath) TetherIcons.Check else TetherIcons.Copy, keepOpen = true, onPress = actions.onCopyPath))
    if (session.resumeCommand != null) {
        add(SessionMenuRow("copy-resume", if (copiedResumeCommand) tr("Copied resume command") else tr("Copy resume command"), if (copiedResumeCommand) TetherIcons.Check else TetherIcons.Copy, keepOpen = true, onPress = actions.onCopyResumeCommand))
    }
    add(SessionMenuRow("copy-id", if (copiedTetherId) tr("Copied Tether id") else tr("Copy Tether id"), if (copiedTetherId) TetherIcons.Check else TetherIcons.Hash, keepOpen = true, onPress = actions.onCopyTetherId))
    onToggleBrowser?.let { toggle -> // Copy as the web's chip (subagent-swimlane.tsx:26-38): the visible word "Browser", the name "Open the in-console browser", pressed while open; no open-state wording.
        add(SessionMenuRow("browser", tr("Browser"), TetherIcons.AppWindow, description = tr("Open the in-console browser"), toggled = browserOpen, onPress = toggle)) }
    actions.restart?.let { restart ->
        add(SessionMenuRow("restart", com.tether.app.protocol.helpers.RestartEngineUi.RESTART_ROW_LABEL, TetherIcons.RotateCcw, hint = restart.line, enabled = restart.enabled, onPress = actions.onRestartEngine))
    }
    when (val handover = actions.handover) {
        null, Handover.MenuState.Hidden -> Unit
        Handover.MenuState.Stopping -> add(SessionMenuRow("handover", Handover.STOPPING_LABEL, TetherIcons.CircleX, enabled = false, onPress = {}))
        is Handover.MenuState.Stop -> add(SessionMenuRow("handover", Handover.STOP_LABEL, TetherIcons.CircleX, hint = handover.stageLine, onPress = actions.onStopHandover))
        is Handover.MenuState.Blocked -> add(SessionMenuRow("handover", tr("Hand over to a new session"), TetherIcons.ArrowRightLeft, hint = handover.reason, enabled = false, onPress = {}))
        Handover.MenuState.Enabled -> add(SessionMenuRow("handover", tr("Hand over to a new session"), TetherIcons.ArrowRightLeft, onPress = actions.onHandOver))
    }
    add(SessionMenuRow("end", tr("End session"), TetherIcons.CircleStop, danger = true, enabled = session.status != "exited", onPress = actions.onEndSession))
}

/** The tag a row carries: the keys the header's own controls carried, so a flow keeps its hook. */
internal fun sessionRowTag(key: String): String = when (key) {
    "rename" -> ShellTags.RenameKey
    "pin" -> ShellTags.PinKey
    "copy-resume" -> ShellTags.ResumeCommandKey
    "handover" -> ShellTags.HandoverRow
    "end" -> ShellTags.EndSessionKey
    else -> "${ShellTags.SessionMenuAction}:$key"
}

/**
 * `.sessionBlock` (topbar.module.css 181-206): title over the status line. The title is 700 1rem/1.25, -0.01em, `--ink-strong`;
 * the line is mono 500 0.75rem `--ink-muted` with a 0.5rem status dot (ready `--run`, active `--accent`, waiting `--wait`,
 * else `--ink-muted`), the status word, then " · workspace / branch", which alone ellipsizes.
 */
@Composable
internal fun SessionBlock(session: PhoneSessionBar, modifier: Modifier = Modifier) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val dot = when (session.statusTone) {
        StatusTone.Ready -> t.css.run
        StatusTone.Active -> t.css.accent
        StatusTone.Waiting, StatusTone.Failed -> t.css.wait
        StatusTone.Danger -> t.danger
        else -> t.css.inkMuted
    }
    val place = session.workspace + (session.branch?.takeIf { it.isNotEmpty() }?.let { " / $it" } ?: "")
    Column(modifier.padding(horizontal = 4.dp).testTag(ShellTags.SessionBar), verticalArrangement = Arrangement.Center) {
        SessionTitle(
            name = LabelText.title(session.title),
            color = t.white,
            style = cssText(type.ui, 1f, 700, trackingEm = -0.01f, lineHeight = 1.25f).copy(textDirection = proseDirection),
            modifier = Modifier.testTag(ShellTags.SessionTitle),
        )
        Row(
            Modifier
                .padding(top = 1.6.dp)
                .semantics(mergeDescendants = true) { contentDescription = "${session.statusLabel}, $place" }
                .testTag(ShellTags.SessionStatusLine),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.4.dp),
        ) {
            if (session.statusTone == StatusTone.Failed || session.statusTone == StatusTone.Danger) {
                androidx.compose.material3.Icon(TetherIcons.TriangleAlert, contentDescription = null, tint = dot, modifier = Modifier.size(12.dp))
            } else {
                Box(Modifier.size(8.dp).cssSurface(CircleShape, dot))
            }
            val style = cssText(type.mono, 0.75f, 500, lineHeight = 1.2f)
            Text(session.statusLabel, color = t.css.inkMuted, maxLines = 1, softWrap = false, style = style)
            Text(
                "· $place",
                color = t.css.inkMuted,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                style = style,
                modifier = Modifier.weight(1f, fill = false),
            )
        }
    }
}

/** The session part of the `⋯` menu: the readouts header (`.menuReadouts`), the "Session" heading, the rows, a separator. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SessionMenuHead(content: SessionMenuContent, onDismiss: () -> Unit) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    NoIntrinsics {
    FlowRow(
        Modifier
            .fillMaxWidth()
            .drawBehind { drawRect(t.line, Offset(0f, size.height - 1.dp.toPx()), Size(size.width, 1.dp.toPx())) }
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .semantics { contentDescription = tr("Session readouts") },
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.4.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) { content.readouts() }
    }
    Text(
        tr("SESSION"),
        color = t.faint,
        maxLines = 1,
        style = cssText(type.ui, 0.68f, 650, trackingEm = 0.06f),
        modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 4.dp).clearAndSetSemantics { },
    )
    content.rows.forEach { row ->
        MenuItem(
            label = row.label,
            icon = row.icon,
            host = if (row.enabled) ({ if (!row.keepOpen) onDismiss(); row.onPress() }) else null,
            reason = null,
            hint = row.hint,
            danger = row.danger,
            labelOutOfName = row.description != null,
            modifier = Modifier
                .semantics {
                    row.description?.let { contentDescription = it }
                    row.toggled?.let { toggleableState = if (it) androidx.compose.ui.state.ToggleableState.On else androidx.compose.ui.state.ToggleableState.Off }
                }
                .testTag(sessionRowTag(row.key)),
        )
    }
    MenuSeparator()
}

/**
 * The menu's column is sized `IntrinsicSize.Max`, and the real readouts hold the statusline, a BoxWithConstraints
 * (a SubcomposeLayout), which throws IllegalStateException on any intrinsic measurement: that crashed the `⋯` key on
 * every session with a reading. The readouts take no part in the width the rows decide (0 intrinsic), then fill it.
 */
@Composable
private fun NoIntrinsics(content: @Composable () -> Unit) {
    androidx.compose.ui.layout.Layout(content = content, measurePolicy = NoIntrinsicsPolicy)
}

private object NoIntrinsicsPolicy : androidx.compose.ui.layout.MeasurePolicy {
    override fun androidx.compose.ui.layout.MeasureScope.measure(
        measurables: List<androidx.compose.ui.layout.Measurable>,
        constraints: androidx.compose.ui.unit.Constraints,
    ): androidx.compose.ui.layout.MeasureResult {
        val placeables = measurables.map { it.measure(constraints) }
        val w = placeables.maxOfOrNull { it.width } ?: constraints.minWidth
        val h = placeables.sumOf { it.height }
        return layout(w.coerceIn(constraints.minWidth, constraints.maxWidth), h.coerceIn(constraints.minHeight, constraints.maxHeight)) {
            var y = 0
            placeables.forEach { it.placeRelative(0, y); y += it.height }
        }
    }
    override fun androidx.compose.ui.layout.IntrinsicMeasureScope.minIntrinsicWidth(m: List<androidx.compose.ui.layout.IntrinsicMeasurable>, height: Int) = 0
    override fun androidx.compose.ui.layout.IntrinsicMeasureScope.maxIntrinsicWidth(m: List<androidx.compose.ui.layout.IntrinsicMeasurable>, height: Int) = 0
    override fun androidx.compose.ui.layout.IntrinsicMeasureScope.minIntrinsicHeight(m: List<androidx.compose.ui.layout.IntrinsicMeasurable>, width: Int) = 0
    override fun androidx.compose.ui.layout.IntrinsicMeasureScope.maxIntrinsicHeight(m: List<androidx.compose.ui.layout.IntrinsicMeasurable>, width: Int) = 0
}

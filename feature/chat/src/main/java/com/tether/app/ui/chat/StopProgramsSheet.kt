package com.tether.app.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tether.app.protocol.StopProgram
import com.tether.app.protocol.helpers.StopProgramsUi
import com.tether.app.protocol.helpers.StopProgramsUi.Turn
import com.tether.app.protocol.helpers.StopProgramsUi.View
import com.tether.app.protocol.i18n.tr
import com.tether.app.ui.StopProgramsController
import com.tether.app.ui.components.KeyClasses
import com.tether.app.ui.components.SpinnerRing
import com.tether.app.ui.components.TetherDialogText
import com.tether.app.ui.components.TetherKey
import com.tether.app.ui.components.TetherLayoutClass
import com.tether.app.ui.components.TetherSheet
import com.tether.app.ui.components.currentLayoutClass
import com.tether.app.ui.icons.TetherIcons
import com.tether.app.ui.text.SafeText
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.theme.LocalTetherTypography
import com.tether.app.ui.theme.VisualStyle

/** Hooks for the confirm's behaviour tests and goldens. */
object StopProgramsTags {
    const val Sheet = "stop-programs"
    const val List = "stop-programs-list"
    const val Item = "stop-programs-item"
    const val More = "stop-programs-more"
    const val Turn = "stop-programs-turn"
    const val Engine = "stop-programs-engine"
    const val NewSince = "stop-programs-new-since"
    const val Status = "stop-programs-status"
    fun key(name: String) = "stop-programs-key-$name"
}

/** The shell's mount (dashboard.tsx:3065): the confirm while a target is open; it lives outside the drawer, which closes on the press. */
@Composable
fun StopProgramsHost(controller: StopProgramsController, cancelsPrompt: (sessionId: String) -> Boolean = { false }) {
    val target by controller.target.collectAsStateWithLifecycle()
    val view by controller.view.collectAsStateWithLifecycle()
    val now by controller.now.collectAsStateWithLifecycle()
    val open = target ?: return
    StopProgramsSheet(
        view = view,
        name = open.name,
        restartAvailable = open.restartAvailable,
        identity = open.sessionId to open.nonce,
        now = now,
        onCommit = { controller.commit() },
        onCheck = controller::check,
        onClose = { controller.close() },
        extensionPrompt = cancelsPrompt(open.sessionId),
    )
}

/**
 * W122 DMN-4A (tether components/stop-programs-dialog.tsx + receipts/w122-dmn-4-design.md "Android DMN-4A"): the confirm's states, copy
 * and keys. Docked to the bottom on a phone (the web's bottom sheet), a centred 560dp card from 48rem. No stop key without a list;
 * Check again / Try again only re-run the dry run; Back, the scrim and the close key do nothing while stopping.
 */
@Composable
fun StopProgramsSheet(
    view: View,
    name: String,
    restartAvailable: Boolean,
    identity: Any,
    now: Long,
    onCommit: () -> Unit,
    onCheck: () -> Unit,
    onClose: () -> Unit,
    extensionPrompt: Boolean = false,
) {
    val stopping = view is View.Stopping
    val dismiss = { if (!stopping) onClose() }
    TetherSheet(onDismiss = dismiss, title = StopProgramsUi.title(view), cardWidth = 560.dp, dialogFamily = true) {
        Column(Modifier.fillMaxWidth().testTag(StopProgramsTags.Sheet)) {
            Body(view, name, restartAvailable, now)
            if (extensionPrompt) TetherDialogText(EXTENSION_PROMPT_CANCEL_LINE)
            Spacer(Modifier.height(20.dp))
            Footer(view, identity, onCommit, onCheck, dismiss)
        }
    }
}

@Composable
private fun ColumnScope.Body(view: View, name: String, restartAvailable: Boolean, now: Long) {
    val t = LocalTetherTokens.current
    val lead = StopProgramsUi.lead(view, name, restartAvailable)
    if (lead != null) TetherDialogText(lead)
    val shown = when (view) {
        is View.Listed -> Shown(view.programs, view.total, view.engineWarm, view.turn, dimmed = false)
        is View.Stopping -> Shown(view.programs, view.total, view.engineWarm, view.turn, dimmed = true)
        else -> null
    }
    if (shown != null && shown.turn != Turn.None) TurnRow(if (shown.turn == Turn.Started) StopProgramsUi.TURN_STARTED_LINE else StopProgramsUi.TURN_LINE)
    if (shown?.engineWarm == true) {
        Text(
            StopProgramsUi.ENGINE_LINE,
            color = t.muted,
            style = LocalTetherTypography.current.body.copy(fontSize = 13.sp, lineHeight = 1.5.em),
            modifier = Modifier.padding(top = 8.dp).testTag(StopProgramsTags.Engine),
        )
    }
    when {
        view is View.Checking -> Well(StopProgramsUi.listLabel(0), skeleton = true) {
            repeat(3) { index -> SkeletonRow(first = index == 0) }
        }
        shown != null -> Well(StopProgramsUi.listLabel(shown.total), modifier = Modifier.graphicsLayer { alpha = if (shown.dimmed) 0.6f else 1f }) {
            shown.programs.forEachIndexed { index, program -> ProgramRow(program, now, reason = null, first = index == 0) }
            if (shown.total > shown.programs.size) {
                // The web's `.stop-programs-more` rule above the row (globals.css:11472, border-top 1px var(--line); --line = t.line).
                RowRule(first = false)
                Text(
                    StopProgramsUi.moreRow(shown.total - shown.programs.size),
                    color = t.css.inkMuted,
                    style = LocalTetherTypography.current.body.copy(fontSize = 12.sp),
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp).testTag(StopProgramsTags.More),
                )
            }
        }
        view is View.Partial -> Well(StopProgramsUi.listLabel(view.stillRunning.size)) {
            view.stillRunning.forEachIndexed { index, program -> ProgramRow(program, now, reason = StopProgramsUi.failReasonLine(program.failReason), first = index == 0) }
        }
    }
    val newSince = StopProgramsUi.newSinceOf(view)
    if (newSince > 0) {
        Text(
            StopProgramsUi.newSinceLine(newSince),
            color = t.muted,
            style = LocalTetherTypography.current.body.copy(fontSize = 13.sp, lineHeight = 1.5.em),
            modifier = Modifier.padding(top = 10.dp).testTag(StopProgramsTags.NewSince),
        )
    }
    // The one polite status region (checking, the count, the in-flight status, the result).
    val status = StopProgramsUi.status(view, name, restartAvailable)
    Box(Modifier.size(1.dp).testTag(StopProgramsTags.Status).clearAndSetSemantics { liveRegion = LiveRegionMode.Polite; contentDescription = status })
}

private class Shown(val programs: List<StopProgram>, val total: Int, val engineWarm: Boolean, val turn: Turn, val dimmed: Boolean)

/** Warm Amber attention row: the alert glyph and the words on the attention fill, a 2dp warning rule at the start (never colour alone). */
@Composable
private fun TurnRow(text: String) {
    val t = LocalTetherTokens.current
    Row(
        Modifier
            .padding(top = 10.dp)
            .fillMaxWidth()
            .background(t.attentionBg, RoundedCornerShape(t.radiusSm))
            .testTag(StopProgramsTags.Turn)
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(2.dp).height(36.dp).background(t.warning))
        Icon(TetherIcons.TriangleAlert, contentDescription = null, tint = t.warning, modifier = Modifier.padding(start = 8.dp).size(14.dp))
        Text(
            text,
            color = t.warning,
            style = LocalTetherTypography.current.body.copy(fontSize = 13.sp, fontWeight = FontWeight(600), lineHeight = 1.4.em),
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
        )
    }
}

/** The list well: a scroll region at most 40% of the window tall, on the raised fill with a 1dp line edge. */
@Composable
private fun Well(label: String, skeleton: Boolean = false, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val t = LocalTetherTokens.current
    val maxHeight = (LocalConfiguration.current.screenHeightDp * 0.4f).dp
    // `.stop-programs-list` (v0.2.40 globals.css:11450): `--r-md`, 8px in classic.
    val shape = RoundedCornerShape(if (t.style == VisualStyle.Classic) t.css.rMd else t.radiusMd)
    Column(
        modifier
            .padding(top = 12.dp)
            .fillMaxWidth()
            .heightIn(max = maxHeight)
            .background(t.graphiteRaised, shape)
            .border(1.dp, t.line, shape)
            .verticalScroll(rememberScrollState())
            .padding(4.dp)
            .testTag(StopProgramsTags.List)
            .then(if (skeleton) Modifier.clearAndSetSemantics { } else Modifier.semantics { contentDescription = label }),
        content = content,
    )
}

@Composable
private fun RowRule(first: Boolean) {
    if (!first) Box(Modifier.fillMaxWidth().height(1.dp).background(LocalTetherTokens.current.line))
}

@Composable
private fun SkeletonRow(first: Boolean) {
    val t = LocalTetherTokens.current
    RowRule(first)
    Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.fillMaxWidth(0.7f).height(12.dp).background(t.line.copy(alpha = 0.4f), RoundedCornerShape(3.dp)))
        Box(Modifier.fillMaxWidth(0.35f).height(9.dp).background(t.line.copy(alpha = 0.4f), RoundedCornerShape(3.dp)))
    }
}

/**
 * One program: the command in the mono face (2 lines, ellipsis; hidden or reordering characters revealed as tokens, [SafeText.exact])
 * with the program name (its first word) heavier, then `pid 48213 · started 2 h ago`, and on a still-running row its reason.
 */
@Composable
private fun ProgramRow(program: StopProgram, now: Long, reason: String?, first: Boolean) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    RowRule(first)
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 6.dp)
            .testTag(StopProgramsTags.Item)
            .clearAndSetSemantics { contentDescription = tr("{command}, process {pid}", "command" to program.command, "pid" to program.pid) + (reason?.let { ". $it" } ?: "") },
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            commandText(program.command),
            color = t.ink,
            style = type.body.copy(fontFamily = type.mono, fontSize = 13.sp, fontWeight = FontWeight(450), lineHeight = 1.4.em),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(StopProgramsUi.meta(program, now), color = t.css.inkMuted, style = type.body.copy(fontFamily = type.mono, fontSize = 11.sp, lineHeight = 1.2.em))
        if (reason != null) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Icon(TetherIcons.CircleX, contentDescription = null, tint = t.danger, modifier = Modifier.size(12.dp))
                Text(reason, color = t.danger, style = type.body.copy(fontSize = 12.sp, fontWeight = FontWeight(600)))
            }
        }
    }
}

/**
 * The command as shown: [SafeText.exact] (a title chosen by whoever started the program never hides or reorders text in a destructive
 * confirm). The first word gets its own 650 span only when it holds no hidden character (stop-programs-dialog.tsx `Command`).
 */
internal fun commandText(command: String): AnnotatedString {
    val split = StopProgramsUi.splitCommand(command)
    if (split == null || SafeText.exact(split.first) != split.first) return AnnotatedString(SafeText.exact(command))
    return buildAnnotatedString {
        withStyle(SpanStyle(fontWeight = FontWeight(650))) { append(split.first) }
        append(SafeText.exact(split.second))
    }
}

/**
 * The keys per state (the design table): checking/list/stopping = Cancel + the danger key; empty/done = Done; partial = Check again + Done;
 * no reply = Check again + Close; busy/stop-failed = Close + Check again; error = Close + Try again; refused = Close. On a phone the keys
 * stack full width with the primary on top (column-reverse).
 */
@Composable
private fun Footer(view: View, identity: Any, onCommit: () -> Unit, onCheck: () -> Unit, onClose: () -> Unit) {
    val phone = currentLayoutClass() == TetherLayoutClass.Phone
    val focus = rememberEntryFocus(view)
    val keys: List<@Composable (Modifier) -> Unit> = when (view) {
        View.Checking, is View.Listed, is View.Stopping -> listOf(
            { m -> TetherKey(onClick = onClose, classes = KeyClasses.ButtonSecondary, label = StopProgramsUi.CANCEL, enabled = view !is View.Stopping, showFocusRing = focus.ring, modifier = focus.on("cancel", m).testTag(StopProgramsTags.key("cancel"))) },
            { m -> CommitKey(view, identity, onCommit, focus.on("commit", m), focus.ring) },
        )
        is View.Empty, is View.Done -> listOf({ m -> Key("done", StopProgramsUi.DONE_KEY, primary = false, onClose, focus.on("done", m), focus.ring) })
        is View.Partial -> listOf(
            { m -> Key("recheck", StopProgramsUi.RECHECK_KEY, primary = false, onCheck, focus.on("recheck", m), focus.ring) },
            { m -> Key("done", StopProgramsUi.DONE_KEY, primary = true, onClose, focus.on("done", m), focus.ring) },
        )
        View.NoReply -> listOf(
            { m -> Key("recheck", StopProgramsUi.RECHECK_KEY, primary = false, onCheck, focus.on("recheck", m), focus.ring) },
            { m -> Key("close", StopProgramsUi.CLOSE, primary = false, onClose, focus.on("close", m), focus.ring) },
        )
        View.Busy, is View.StopFailed -> listOf(
            { m -> Key("close", StopProgramsUi.CLOSE, primary = false, onClose, focus.on("close", m), focus.ring) },
            { m -> Key("recheck", StopProgramsUi.RECHECK_KEY, primary = true, onCheck, focus.on("recheck", m), focus.ring) },
        )
        is View.Error -> listOf(
            { m -> Key("close", StopProgramsUi.CLOSE, primary = false, onClose, focus.on("close", m), focus.ring) },
            { m -> Key("retry", StopProgramsUi.RETRY_KEY, primary = true, onCheck, focus.on("retry", m), focus.ring) },
        )
        is View.Refused -> listOf({ m -> Key("close", StopProgramsUi.CLOSE, primary = false, onClose, focus.on("close", m), focus.ring) })
    }
    if (phone) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            keys.asReversed().forEach { it(Modifier.fillMaxWidth()) }
        }
    } else {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End), verticalAlignment = Alignment.CenterVertically) {
            keys.forEach { it(Modifier) }
        }
    }
}

@Composable
private fun Key(name: String, label: String, primary: Boolean, onClick: () -> Unit, modifier: Modifier, ring: Boolean) {
    TetherKey(onClick = onClick, showFocusRing = ring, classes = if (primary) KeyClasses.ButtonPrimary else KeyClasses.ButtonSecondary, label = label, modifier = modifier.testTag(StopProgramsTags.key(name)))
}

/**
 * The danger key: live only in the list state (its label names the count and the turn); "checking" and "stopping" keep it on screen and
 * inert. A press across a change of what it would stop (another list, another open) is dropped ([StaleTapGuard]).
 */
@Composable
private fun CommitKey(view: View, identity: Any, onCommit: () -> Unit, modifier: Modifier, ring: Boolean) {
    val t = LocalTetherTokens.current
    val label = when (view) {
        is View.Listed -> StopProgramsUi.commitLabel(view.total, view.turn)
        is View.Stopping -> StopProgramsUi.COMMIT_LIVE
        else -> StopProgramsUi.COMMIT_IDLE
    }
    // The list that is stopped is the list that was shown: Listed -> Stopping keeps the node (and a focus ring on it); another list re-keys.
    val listIdentity = when (view) {
        is View.Listed -> view.programs.map { it.id } to view.turn
        is View.Stopping -> view.programs.map { it.id } to view.turn
        else -> null
    }
    StaleTapGuard(identity to listIdentity) { guard ->
        Box(contentAlignment = Alignment.Center) {
            TetherKey(
                onClick = { if (view is View.Listed) onCommit() },
                classes = KeyClasses.ButtonDanger,
                label = label,
                icon = if (view is View.Stopping) null else TetherIcons.OctagonX,
                softDisabled = view !is View.Listed, // aria-disabled, not disabled: focusable while checking and stopping (web :187-200)
                showFocusRing = ring,
                modifier = modifier.then(guard).testTag(StopProgramsTags.key("commit")),
            )
            if (view is View.Stopping) SpinnerRing(t.white, 14.dp, modifier = Modifier.align(Alignment.CenterStart).padding(start = 14.dp))
        }
    }
}

/**
 * Focus on entry per state (web stop-programs-dialog.tsx:101-113, the design table): a list whose turn started -> the stop key; a
 * stopping view moves nothing; empty/done/partial -> Done; no reply/busy/stop-failed -> Check again; error -> Try again; refused -> Close;
 * checking and a plain list -> Cancel. Runs on every new view, like the web's layout effect over `[view]`.
 */
internal fun stopProgramsEntryKey(view: View): String? = when (view) {
    is View.Stopping -> null
    is View.Listed -> if (view.turn == Turn.Started) "commit" else "cancel"
    is View.Empty, is View.Done, is View.Partial -> "done"
    View.NoReply, View.Busy, is View.StopFailed -> "recheck"
    is View.Error -> "retry"
    is View.Refused -> "close"
    View.Checking -> "cancel"
}

private class EntryFocus(val requesters: Map<String, FocusRequester>, val ring: Boolean, private val onKey: () -> Unit) {
    fun on(name: String, m: Modifier): Modifier = m.onPreviewKeyEvent { onKey(); false }.focusRequester(requesters.getValue(name))
}

@Composable
private fun rememberEntryFocus(view: View): EntryFocus {
    val requesters = remember { listOf("cancel", "commit", "done", "recheck", "close", "retry").associateWith { FocusRequester() } }
    val input = LocalInputModeManager.current
    // The ring follows `:focus-visible`: a keyboard open or a real key event shows it, a touch open does not (as the hand-over dialog).
    var keyed by remember { mutableStateOf(input.inputMode == InputMode.Keyboard) }
    LaunchedEffect(view) {
        val key = stopProgramsEntryKey(view) ?: return@LaunchedEffect
        withFrameNanos { } // the keys are placed and attached before focus is asked for
        val prior = input.inputMode
        input.requestInputMode(InputMode.Keyboard)
        runCatching { requesters.getValue(key).requestFocus() }
        if (prior != InputMode.Keyboard) input.requestInputMode(prior)
    }
    return EntryFocus(requesters, keyed) { keyed = true }
}

package com.tether.app.ui.chat

import androidx.compose.animation.core.animateFloat
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import com.tether.app.protocol.i18n.tr
import com.tether.app.protocol.i18n.trn
import com.tether.app.protocol.tree.str
import com.tether.app.protocol.tree.obj
import com.tether.app.protocol.tree.arr
import com.tether.app.protocol.tree.JsArr
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.graphics.graphicsLayer
import com.tether.app.protocol.helpers.RestartEngineUi
import androidx.compose.foundation.border
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import com.tether.app.ui.components.SpinningIcon
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreInterceptKeyBeforeSoftKeyboard
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tether.app.protocol.helpers.QueueWait
import com.tether.app.protocol.model.QueuedMessage
import com.tether.app.ui.components.CssBorder
import com.tether.app.ui.components.TetherLayoutClass
import com.tether.app.ui.components.cssSurface
import com.tether.app.ui.components.currentLayoutClass
import com.tether.app.ui.components.softShadow
import com.tether.app.ui.components.tetherWell
import com.tether.app.ui.icons.TetherIcons
import com.tether.app.ui.theme.LiquidGlassShapes
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.theme.TetherTokens
import com.tether.app.ui.theme.VisualStyle
import com.tether.app.ui.theme.liquidGlassSurface
import com.tether.app.ui.theme.LocalTetherTypography
import com.tether.app.ui.theme.Manrope
import kotlin.math.max

/**
 * T7.1: the session composer's writing surface, ported from tether components/chat-view.tsx
 * (the `.chat-composer-well` at :4144-4516, the `QueuedMessageRow` at :1402-1489) and its CSS
 * (globals.css 7696-7758 queue, 11319-11477 well + toolbar, 11930-11950 phone; studio.css
 * 383-396, 457-460).
 */

/** The web's media/container queries that shape the composer, resolved once per composition. */
@Immutable
internal data class ComposerMetrics(
    /** Below 48rem: the web's mobile composer (one row of keys, icon-only actions). */
    val phone: Boolean,
    /** Below 64rem (`max-width: 63.99rem`): 44dp attach / Send keys (touch sizing). */
    val touchKeys: Boolean,
)

@Composable
internal fun composerMetrics(): ComposerMetrics {
    val t = LocalTetherTokens.current
    val phone = currentLayoutClass() == TetherLayoutClass.Phone
    return ComposerMetrics(
        phone = phone,
        touchKeys = phone || LocalConfiguration.current.screenWidthDp < 1024,
    )
}

/** Placeholders for a touch pointer (chat-view.tsx:4187-4193, `finePointer` false). */
internal val PLACEHOLDER_IDLE: String get() = tr("Message the agent…")
internal val PLACEHOLDER_BUSY: String get() = tr("Agent is working — message queues")
/** Spec §3.1 (coarse pointer), when the engine can steer ([QueueWait.QUEUED_STEER_COPY]). */
internal val PLACEHOLDER_BUSY_STEER: String get() = tr("Agent is working — message goes into this turn")
/** v165 (coarse pointer), the setting is "Hold until I press Steer": the message waits for its row's Steer or the turn end. */
internal val PLACEHOLDER_BUSY_HOLD: String get() = tr("Agent is working — message waits for Steer")

/**
 * chat-view.tsx:3244 onKeyDown: Enter without Shift submits, Shift+Enter is a newline. An IME
 * composition in progress keeps its Enter: the browser reports that keystroke as key "Process"
 * (keyCode 229), never "Enter", so the web cannot send half-composed text either.
 */
internal fun isSubmitKey(event: KeyEvent, value: TextFieldValue): Boolean =
    event.type == KeyEventType.KeyDown &&
        (event.key == Key.Enter || event.key == Key.NumPadEnter) &&
        !event.isShiftPressed &&
        value.composition == null

/** ta-y3dw: what an Enter key event does in a message box (see [composerEnter]). */
enum class ComposerEnter { Ignore, Submit, Newline, Swallow }

/**
 * ta-y3dw: the keyboard model shared by the chat composer and the new-session draft composer.
 * The soft keyboard's Enter is the native multi-line return (a newline; the Send key sends), so a
 * key event flagged FLAG_SOFT_KEYBOARD inserts a newline. A hardware Enter sends (a held key's
 * auto-repeat is swallowed, never a second send) and Shift+Enter inserts a newline; Ctrl/Alt/Meta
 * are ignored, as before. Any Enter during an IME composition is left to the IME.
 */
fun composerEnter(event: KeyEvent, value: TextFieldValue): ComposerEnter {
    if (event.type != KeyEventType.KeyDown || (event.key != Key.Enter && event.key != Key.NumPadEnter)) return ComposerEnter.Ignore
    if (value.composition != null) return ComposerEnter.Ignore
    val native = event.nativeKeyEvent
    if (native.flags and android.view.KeyEvent.FLAG_SOFT_KEYBOARD != 0 || event.isShiftPressed) return ComposerEnter.Newline
    return if (native.repeatCount > 0) ComposerEnter.Swallow else ComposerEnter.Submit
}

/**
 * ta-y3dw: one key seam for both composers. A hardware Enter must be seen BEFORE the soft keyboard
 * (Gboard turns it into a software newline under ImeAction.Default), so [onKey] runs at
 * dispatchKeyEventPreIme first; `onPreviewKeyEvent` stays as the fallback for events that path does
 * not carry. A consumed event stops at the first seam, so nothing is handled twice.
 */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
fun Modifier.composerKeys(onKey: (KeyEvent) -> Boolean): Modifier =
    onPreInterceptKeyBeforeSoftKeyboard(onKey).onPreviewKeyEvent(onKey)

/** ta-y3dw: "\n" at the selection (replacing any selected text), the caret after it. */
fun TextFieldValue.insertNewline(): TextFieldValue {
    val s = selection
    return TextFieldValue(text.replaceRange(s.min, s.max, "\n"), TextRange(s.min + 1))
}

/** `.chat-input` inside the well: the type and padding each layout gives it. */
internal fun composerTextStyle(base: TextStyle, m: ComposerMetrics): TextStyle = when {
    m.phone -> base.copy(fontSize = 16.sp, lineHeight = 25.6.sp)
    else -> base.copy(fontSize = 14.8.sp, lineHeight = 23.68.sp)
}

/**
 * The composer's text field (`textarea.chat-input`, rows=1, auto-growing to its CSS max-height:
 * 30dvh on a phone, 60vh otherwise). ta-y3dw: the soft keyboard's Enter is a newline (the Send key
 * sends); a hardware Enter submits and Shift+Enter breaks the line ([onKey] sees every key first,
 * for the slash menu; see [composerEnter]). The accessible name is the web's
 * `aria-label="Message the agent"`.
 */
@Composable
internal fun ComposerInput(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    placeholder: String,
    enabled: Boolean,
    metrics: ComposerMetrics,
    onKey: (KeyEvent) -> Boolean,
    interactionSource: MutableInteractionSource,
    modifier: Modifier = Modifier,
    /** T7.3 `.chat-input--command`: the draft is a `!` command — drawn in the mono face. */
    command: Boolean = false,
) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val base = composerTextStyle(type.body, metrics)
    val style = if (command) base.copy(fontFamily = type.mono) else base
    val screenHeight = LocalConfiguration.current.screenHeightDp.dp
    val maxHeight = screenHeight * (if (metrics.phone) 0.3f else 0.6f)
    val (minHeight, padding) = when {
        metrics.phone -> 52.8.dp to Pad(14.dp, 14.dp, 14.dp, 8.dp)
        else -> 67.2.dp to Pad(16.dp, 16.dp, 16.dp, 8.dp)
    }
    // Studio sets the placeholder to `--faint` (studio.css:481-482).
    val placeholderColor = t.faint
    val fieldFocus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    // tth-jlci.14: the padding sits on this wrapper, not in decorationBox, so the field's own scroll and the selection handle
    // share one coordinate space. The wrapper turns a tap in the padding band into focus, so the whole former area still focuses.
    Box(
        Modifier
            .fillMaxWidth()
            .heightIn(min = minHeight, max = maxHeight)
            .pointerInput(enabled) {
                detectTapGestures {
                    if (enabled) {
                        fieldFocus.requestFocus()
                        keyboard?.show()
                    }
                }
            }
            .padding(start = padding.start, top = padding.top, end = padding.end, bottom = padding.bottom),
    ) {
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = modifier
                .fillMaxWidth()
                .focusRequester(fieldFocus)
                .composerKeys(onKey)
                .semantics { contentDescription = tr("Message the agent") },
            enabled = enabled,
            textStyle = style.copy(color = t.ink),
            cursorBrush = SolidColor(t.violet),
            // ta-y3dw: a multi-line field's native return key (a newline); the on-screen Send key sends.
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Default),
            interactionSource = interactionSource,
            decorationBox = { inner ->
                Box {
                    if (value.text.isEmpty()) {
                        Text(placeholder, style = style, color = placeholderColor, maxLines = 1)
                    }
                    inner()
                }
            },
        )
    }
}

private data class Pad(val start: Dp, val top: Dp, val end: Dp, val bottom: Dp)

/** The well's border (`.chat-composer-well`, 1px `--line-strong`): the web's toolbar container sits inside it ([composerToolbarContentWidth]). */
internal val COMPOSER_WELL_BORDER = 1.dp

/** `.chat-composer-toolbar { padding: 0.25rem 0.65rem 0.65rem }` (studio.css:394), the side padding: 0.65rem. */
internal val COMPOSER_TOOLBAR_SIDE = 10.4.dp

/**
 * ta-9mcp: the toolbar's CONTENT width, the box its container query (`@container (max-width: 28rem)`, globals.css:10650-10652,
 * on `.chat-composer-toolbar { container-type: inline-size }`, :10554) reads: the well less its border and the toolbar's side
 * padding, both sides. 441.2 at the 800 pane, 486.2 at 845 (the served captures).
 */
internal fun composerToolbarContentWidth(well: androidx.compose.ui.unit.Dp): androidx.compose.ui.unit.Dp =
    well - COMPOSER_WELL_BORDER * 2 - COMPOSER_TOOLBAR_SIDE * 2

/**
 * What lies behind the composer. Classic paints the strip `--graphite` (studio.css:571). In Liquid Glass `.chat-composer` is transparent
 * (liquid-glass.css:310), so the transcript's canvas runs on to the bottom edge: `--ti-transcript`, or the side chat's `--bg-panel`.
 */
internal fun composerStripColor(t: TetherTokens, sideChat: Boolean): Color = when {
    t.style == VisualStyle.Classic -> t.graphite
    sideChat -> t.css.bgPanel
    else -> chatWellColor(t)
}

/**
 * `.chat-composer-well`: ONE recessed well holding the text field on top and the key bank
 * seated at its foot. Focus belongs to the well, but only for the text field
 * (`:has(> .chat-input:focus)`): violet-strong border + focus-glow ring. Studio draws a raised
 * graphite card instead (studio.css:384-385).
 */
@Composable
internal fun ComposerWell(
    metrics: ComposerMetrics,
    inputFocused: Boolean,
    modifier: Modifier = Modifier,
    /**
     * T7.3 (globals.css 11353-11360): `!` command mode turns the whole well into the red-edged command
     * line — `--danger-edge` over `--danger-wash`; focused, `--danger` and a 3px `--danger-edge` ring.
     * The rule outranks Studio's own well (0,3,0 over 0,2,0), so every skin draws it.
     */
    command: Boolean = false,
    content: @Composable () -> Unit,
) {
    val t = LocalTetherTokens.current
    val classic = t.style == VisualStyle.Classic
    // `--r-md`; in Liquid Glass 22 below 48rem (liquid-glass.css:327, :355-358). Command mode keeps the well's own corner.
    val corner = if (classic || !metrics.phone) RoundedCornerShape(t.css.rMd) else LiquidGlassShapes.dialog
    val surface = if (command) {
        val ring = if (inputFocused) listOf(com.tether.app.ui.theme.CssShadow(false, 0.dp, 0.dp, 0.dp, 3.dp, t.dangerEdge)) else emptyList()
        Modifier.cssSurface(
            corner,
            t.dangerWash,
            CssBorder(COMPOSER_WELL_BORDER, if (inputFocused) t.danger else t.dangerEdge),
            ring, // `--well` (transparent in Studio) was retired at tether 887c222
        )
    } else if (classic) {
        // v0.2.40 studio.css:572-573: a flat graphite card, `--r-md`.
        val shadow = if (inputFocused) {
            softShadow(5.dp, 22.dp, Color(20, 35, 65).copy(alpha = 0.2f), spread = (-9).dp)
        } else {
            softShadow(4.dp, 18.dp, Color(20, 35, 65).copy(alpha = 0.14f), spread = (-8).dp)
        }
        Modifier.cssSurface(
            corner,
            t.graphite,
            CssBorder(COMPOSER_WELL_BORDER, if (inputFocused) t.violet else t.lineStrong),
            listOf(shadow),
        )
    } else {
        Modifier.liquidGlassSurface(
            shape = corner,
            elevated = true,
            borderWidth = COMPOSER_WELL_BORDER,
            refractBackdrop = true,
            // liquid-glass.css:326, :350-353: one even 1px line, `--glass-control-border`, `--accent` while focused.
            rimColor = if (inputFocused) t.css.accent else t.css.glassControlBorder,
        )
    }
    Column(
        Modifier
            // ta-4vun: the well's top edge, for the host that lays the transcript over the strip above it.
            .layout { measurable, constraints ->
                val placeable = measurable.measure(constraints)
                layout(placeable.width, placeable.height, mapOf(ComposerWellTop to 0)) { placeable.place(0, 0) }
            }
            .then(modifier)
            .fillMaxWidth()
            .testTag(CHAT_COMPOSER_WELL_TAG)
            .then(surface)
            // ta-ttud: the web's border takes room (border-box) on all four sides: the rows start 1dp inside the well, so Send ends
            // 11.4 inside it (0.65rem + 1; metrics.json `send` / `well`). The surface only draws it.
            .padding(COMPOSER_WELL_BORDER),
    ) { content() }
}

/** ta-4vun: the composer's well (its box starts where the transcript's overflow stops). */
internal const val CHAT_COMPOSER_WELL_TAG = "chat-composer-well"

/**
 * ta-4vun: where the composer's well begins (its top edge), as an alignment line: everything above it in the composer
 * (the deck's top padding, the waiting or question line, the rows above the well) is the `.chat-composer`'s static
 * strip, which the web paints UNDER the transcript's overflow, while the well (`.chat-composer-shell`, positioned) paints
 * over it. The nearest line wins when several wells are present.
 */
internal val ComposerWellTop = androidx.compose.ui.layout.HorizontalAlignmentLine(merger = { a, b -> minOf(a, b) })

/** Spec §4.2: a queued row's "Interrupt and send", its confirmation's commit, and its safe button. */
internal const val QUEUE_INTERRUPT_TAG = "queue-interrupt-and-send"
internal const val QUEUE_INTERRUPT_COMMIT_TAG = "queue-interrupt-and-send-commit"
internal const val QUEUE_KEEP_QUEUED_TAG = "queue-keep-queued"
internal const val QUEUE_HELD_TAG = "queue-held-row"
internal const val QUEUE_STATE_STEER_TAG = "queue-state-steer"
internal const val QUEUE_STATE_TURN_END_TAG = "queue-state-turn-end"
internal val QUEUE_INTERRUPT_HEADING: String get() = tr("Interrupt and send now?")
internal val QUEUE_INTERRUPT_THEN_SENT: String get() = tr("Then this message is sent.")
internal val QUEUE_INTERRUPT_LABEL: String get() = tr("Interrupt and send")

/** #273: Tether's handover instruction row (lib/queued-message.ts isHandoverRequestQueuedMessage), read-only and removable. */
internal const val HANDOVER_QUEUE_ROW_TAG = "handover-queue-row"
internal val HANDOVER_QUEUE_ROW_DESCRIPTION: String get() = tr("Tether's handover instruction (read-only)")
internal val HANDOVER_QUEUE_REMOVE_DESCRIPTION: String get() = tr("Remove the handover instruction to cancel the handover")
internal val HANDOVER_QUEUE_WAIT_COPY: String get() = tr("Queued — Tether's handover instruction, sent after the current turn. Remove it to cancel the handover.")

/** E.2 (tth-4idu, lib/delivery-state.ts queueRegionLabel): the strip's region name, what the container is, never a state. n = rows rendered. */
internal fun queueRegionLabel(n: Int): String = trn(n, "Message queue, {n} message", "Message queue, {n} messages")

/** tth-y1hv (chat-view.tsx:1455): a queued row another session sent; visible and withdrawable, never editable. */
internal val PEER_QUEUE_WAIT_COPY: String get() = tr("Queued — from another session, not you. It sends after the current turn; remove it to withdraw it.")
internal val PEER_QUEUE_ROW_DESCRIPTION: String get() = tr("Queued message from another session (read-only)")
internal val PEER_QUEUE_REMOVE_DESCRIPTION: String get() = tr("Withdraw queued message from another session")
internal val OPERATOR_READ_ONLY_ROW_DESCRIPTION: String get() = tr("Queued message (read-only)")
internal const val QUEUE_READONLY_TEXT_TAG = "queue-readonly-text"
internal const val QUEUE_PREVIEW_TAG = "queue-preview"

/** tth-2zt (spec §4.1b J, lib/delivery-state.ts handedOffRowLabel): the label of a row that stayed on a handed-off source. */
internal val HANDED_OFF_ROW_LABEL: String get() = tr("Not sent: this session was handed off.")
internal fun handedOffRowLabel(message: QueuedMessage): String =
    if (message.isHandoverRequest || message.isPeer) tr("Not sent: this session was handed off. Remove it.")
    else tr("Not sent: this session was handed off. Send it again in the new session, then remove it here.")

/**
 * `.chat-queue` (tth-5u90, D-GH-8): every queued message is ONE compact line (glyph, lead in words, a one-line preview, the
 * X); a tap opens the whole message in [QueuedMessageSheet]. The strip caps at `min(176 dp, 34% of the window)` and scrolls
 * inside itself. Named [queueRegionLabel] for TalkBack, as the web's `aria-label`. [handedOff] (tth-2zt, spec §4.1b J): the
 * strip a handed-off source keeps while it holds rows: every row held and read-only, Remove only.
 */
@Composable
internal fun QueuedMessages(
    queued: List<QueuedMessage>,
    onSave: (queueId: String, text: String) -> Unit,
    onRemove: (queueId: String) -> Unit,
    sessionId: String?,
    /** T6.7: the turn "Interrupt and send" is drawn for (the active turn); null = none runs. */
    interruptTurnId: String?,
    onInterruptNow: (turnId: String) -> Unit,
    /** T13.2 r2: why "Interrupt and send" cannot send (a copy that is not live); null = it can. */
    interruptLock: String?,
    /** What a Stop would destroy right now (chat-view.tsx:1974), off the projection: the confirmation's cost sentence. */
    liveWork: QueueWait.LiveWork = QueueWait.LiveWork.None,
    /** Spec §4.2: the ONE row that may offer "Interrupt and send" ([QueueWait.interruptAndSendRowId]); null = none. */
    interruptSendId: String? = null,
    /** Spec §1 V5: the session's engine can take a message into the running turn (`capabilities.steer`). */
    steerCapable: Boolean = false,
    /** The session's engine, for the confirmation's per-engine sentences (spec §4.1, §4.1a A). */
    provider: String? = null,
    /** Spec §4.1a A: messages already sent INTO the running turn (n of them). */
    steeredInTurn: Int = 0,
    /** Spec §4.1f F.1 / F.3: the per-engine facts of the cost sentence ([QueueWait.stopFactsFor]); the row's confirmation reads the same words as Stop. */
    stopFacts: QueueWait.StopFacts = QueueWait.stopFactsFor(provider),
    /** Spec §4.3 condition 2: the ONE open confirmation of the composer; the row whose "Interrupt and send" is open (null = none). */
    confirmingRowId: String? = null,
    onConfirmRow: (queueId: String?) -> Unit = {},
    /** W34 (v151): the handover stage underway; rows then say where they go and the instruction row has no X. */
    handoverStage: com.tether.app.client.Handover.StageView? = null,
    /** W34: v151: the instruction row has no X, whatever the stage (chat-view.tsx:1632 `!handoverRequest`). */
    handoverV151: Boolean = false,
    handedOff: Boolean = false,
    /** A handover is pending on this session (a stage, or the row's `handoverPending`): no queued row gets an action. */
    handoverPending: Boolean = false,
    /** v165: the connected server speaks Steer: every waiting row gets the action, not only the next one. */
    steerEnabled: Boolean = false,
    /** v165: the setting is "Hold until I press Steer": a row that would go in on its own waits for Steer or the turn end. */
    steerHold: Boolean = false,
    /** v165: what a Steer press on each row is doing (pending, or refused by the agent), by queue id. */
    steerStates: Map<String, com.tether.app.client.QueueRowSteer> = emptyMap(),
    onSteer: (queueId: String) -> Unit = {},
    /** v165: "Interrupt and send" on one row: that row is the next turn. Defaults to a plain interrupt. */
    onInterruptRow: ((queueId: String, turnId: String) -> Unit)? = null,
    drafts: QueueDrafts = queueDrafts(),
    linkDown: Boolean = false,
) {
    val t = LocalTetherTokens.current
    val instructionIndex = queued.indexOfFirst { it.isHandoverRequest }
    val confirmation = listOf(
        QueueWait.interruptCostCopy(liveWork, stopFacts.foregroundCertain, stopFacts.backgroundVisible, stopFacts.backgroundSpared, stopFacts.backgroundTail),
        QueueWait.steeredStopCopy(provider, steeredInTurn),
        QUEUE_INTERRUPT_THEN_SENT,
    ).filter { it.isNotEmpty() }.joinToString(" ")
    // Spec §3 Android 3: the open sheet's row, per session; it closes itself when the row leaves (flushed, withdrawn elsewhere).
    var openId by rememberSaveable(sessionId) { mutableStateOf<String?>(null) }
    val open = queued.withIndex().firstOrNull { it.value.queueId == openId }
    // The row left: the sheet closes. What was typed for it stays in [QueueDrafts] (GH #350).
    LaunchedEffect(open == null, openId) {
        if (openId != null && open == null) openId = null
    }
    val focusers = remember { mutableMapOf<String, FocusRequester>() }
    var focusAfter by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(focusAfter) {
        val id = focusAfter ?: return@LaunchedEffect
        focusAfter = null
        // One frame later: the sheet's window is going away and the row's focus target must be attached.
        androidx.compose.runtime.withFrameNanos { }
        runCatching { focusers[id]?.requestFocus() }
    }
    val capDp = minOf(176f, LocalConfiguration.current.screenHeightDp * 0.34f).dp
    fun refusedOf(message: QueuedMessage) = steerEnabled && !message.held && steerStates[message.queueId] == com.tether.app.client.QueueRowSteer.Refused
    fun holdOf(message: QueuedMessage) = steerHold && !message.held && !message.isPeer && !message.isHandoverRequest && QueueWait.isSteered(steerCapable, message)
    fun offerOf(message: QueuedMessage) = !handedOff && QueueWait.rowOffersAction(message, steerEnabled, interruptSendId, handoverPending)
    fun actionOf(message: QueuedMessage) = if (steerEnabled) QueueWait.rowAction(steerCapable, message, refusedOf(message)) else QueueWait.RowAction.InterruptAndSend
    fun rowInterrupt(message: QueuedMessage): (String) -> Unit = { turnId -> if (onInterruptRow != null) onInterruptRow(message.queueId, turnId) else onInterruptNow(turnId) }
    fun summaryOf(message: QueuedMessage, index: Int): QueueWait.QueueRowSummary {
        val move = com.tether.app.client.Handover.queueRowLabel(
            handoverStage, instruction = message.isHandoverRequest, peer = message.isPeer, held = message.held,
            index = index, instructionIndex = instructionIndex,
        ).takeIf { !handedOff }
        val operatorRow = !message.isPeer && !message.isHandoverRequest
        val summary = QueueWait.queueRowSummary(
            message,
            steer = !message.held && operatorRow && QueueWait.isSteered(steerCapable, message) && !holdOf(message) && !refusedOf(message),
            movesToNewSession = move != null && operatorRow && !message.held,
            handedOff = handedOff,
            holdByMode = holdOf(message),
            steerRefused = refusedOf(message) && operatorRow,
        )
        // Tether's own row, listed only while a reopen holds it: never "your message" (the web's kind "system").
        return if (operatorRow && !message.isOperatorMessage) {
            summary.copy(kindName = tr("Automatic note, not sent"), sheetTitle = tr("Automatic note"))
        } else {
            summary
        }
    }
    Column(
        Modifier
            .fillMaxWidth()
            .semantics { contentDescription = queueRegionLabel(queued.size) }
            .heightIn(max = capDp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(t.css.spaceXs),
    ) {
        for ((index, message) in queued.withIndex()) {
            androidx.compose.runtime.key(message.queueId) {
                QueuedMessageRow(
                    message = message,
                    summary = summaryOf(message, index),
                    handoverWaitLabel = com.tether.app.client.Handover.queueRowLabel(
                        handoverStage, instruction = message.isHandoverRequest, peer = message.isPeer, held = message.held,
                        index = index, instructionIndex = instructionIndex,
                    ).takeIf { !handedOff },
                    handedOff = handedOff,
                    steerCapable = steerCapable,
                    steerHold = holdOf(message),
                    steerRefused = refusedOf(message),
                    steerEnabled = steerEnabled,
                    rowAction = actionOf(message),
                    steerPending = steerStates[message.queueId] == com.tether.app.client.QueueRowSteer.Pending,
                    onSteer = { onSteer(message.queueId) },
                    handoverV151 = handoverV151,
                    onOpen = { openId = message.queueId },
                    focusRegistry = focusers,
                    onRemove = { onRemove(message.queueId) },
                    onInterruptNow = rowInterrupt(message),
                    interruptLock = interruptLock,
                    interruptIdentity = Triple(sessionId, message.queueId, interruptTurnId),
                    interruptTurnId = interruptTurnId,
                    offerInterruptAndSend = offerOf(message),
                    confirmationCopy = confirmation,
                    confirming = confirmingRowId == message.queueId && openId != message.queueId,
                    onConfirmingChange = { open -> onConfirmRow(if (open) message.queueId else null) },
                )
            }
        }
    }
    if (open != null) {
        val message = open.value
        val offer = offerOf(message)
        val handoverWait = com.tether.app.client.Handover.queueRowLabel(
            handoverStage, instruction = message.isHandoverRequest, peer = message.isPeer, held = message.held,
            index = open.index, instructionIndex = instructionIndex,
        ).takeIf { !handedOff }
        androidx.compose.runtime.CompositionLocalProvider(LocalQueueDrafts provides drafts) { QueuedMessageSheet(
            linkDown = linkDown,
            sessionId = sessionId,
            message = message,
            summary = summaryOf(message, open.index),
            waitLabel = queueWaitLabel(message, handedOff, handoverWait, steerCapable, holdOf(message), refusedOf(message)),
            handedOff = handedOff,
            removable = !(message.isHandoverRequest && handoverV151 && !handedOff),
            offerInterruptAndSend = offer,
            rowAction = actionOf(message),
            steerPending = steerStates[message.queueId] == com.tether.app.client.QueueRowSteer.Pending,
            onSteer = { onSteer(message.queueId) },
            confirmationCopy = confirmation,
            confirming = confirmingRowId == message.queueId && offer && interruptLock == null,
            onConfirmingChange = { o -> onConfirmRow(if (o) message.queueId else null) },
            interruptLock = interruptLock,
            interruptTurnId = interruptTurnId,
            interruptIdentity = Triple(sessionId, message.queueId, interruptTurnId),
            onInterruptNow = rowInterrupt(message),
            onSave = { text -> onSave(message.queueId, text) },
            onRemove = {
                // Focus moves to the next row's open area, else the previous one (spec §2.8); the composer otherwise.
                focusAfter = queued.getOrNull(open.index + 1)?.queueId ?: queued.getOrNull(open.index - 1)?.queueId
                onRemove(message.queueId)
            },
            onClose = {
                focusAfter = message.queueId
                if (confirmingRowId == message.queueId) onConfirmRow(null)
                openId = null
            },
        ) }
    }
}

/** The row's full wait label (spec §3.2 / §4.1a C / tth-y1hv / tth-2zt / #273): the words of `stateDescription` and the sheet's wait paragraph. */
internal fun queueWaitLabel(message: QueuedMessage, handedOff: Boolean, handoverWaitLabel: String?, steerCapable: Boolean, steerHold: Boolean = false, steerRefused: Boolean = false): String = when {
    handedOff -> handedOffRowLabel(message)
    isSendOnly(message, handedOff) -> QueueWait.heldReasonLead(message.heldReason) + " " + tr("Send it again, or remove it.")
    message.held -> QueueWait.heldLabel(message)
    handoverWaitLabel != null -> handoverWaitLabel
    message.isHandoverRequest -> HANDOVER_QUEUE_WAIT_COPY
    message.isPeer -> PEER_QUEUE_WAIT_COPY
    else -> QueueWait.queuedLabel(steerCapable, message, hold = steerHold, refused = steerRefused)
}

/** GH #350: another session's row or Tether's own, held by a reopen: sent as it is, never edited. */
internal fun isSendOnly(message: QueuedMessage, handedOff: Boolean): Boolean =
    !handedOff && message.isReopenHeld && !message.isOperatorMessage && !message.isHandoverRequest

/** What committing a queued row's edit does (chat-view.tsx:1433-1441). */
internal sealed interface QueueCommit {
    data object Nothing : QueueCommit
    data object Remove : QueueCommit
    data class Save(val text: String) : QueueCommit
}

/** An untouched text does nothing, blank or not (a message of only files has none); blank removes; a changed one saves trimmed. */
internal fun queueCommit(edited: String, serverText: String): QueueCommit {
    // As in the composer: leading space is part of the message, only the end is trimmed.
    val trimmed = edited.trimEnd()
    return when {
        !draftChanged(edited, serverText) -> QueueCommit.Nothing
        trimmed.isEmpty() -> QueueCommit.Remove
        else -> QueueCommit.Save(trimmed)
    }
}

internal const val QUEUE_LEAD_TAG = "queue-lead"
internal val QUEUE_OPEN_LABEL: String get() = tr("Open message")

/**
 * One queued message as ONE compact line (spec §2.1, tth-5u90): a state glyph, a short lead in words, the text on one line
 * (ellipsis), and the X. The open area (everything left of the X) is one merged node: `Role.Button`, click label "Open message",
 * the kind name + preview as its name, and the row's full wait label as `stateDescription` + the ONE polite live region (so the X
 * stays its own node and a label change is announced once). Edit, Send again, Interrupt and send (below the Medium layout
 * class) and the rest live in [QueuedMessageSheet].
 *
 * Delivery states (spec §1, §3.2): the glyph and words carry the state, never colour; static, never a spinner (issue #135); a held
 * row has `TriangleAlert` + the danger edge, and an unconfirmed (`steer_uncertain`) row says "Unconfirmed" in the danger tone.
 */
@Composable
internal fun QueuedMessageRow(
    message: QueuedMessage,
    summary: QueueWait.QueueRowSummary,
    onOpen: () -> Unit,
    onRemove: () -> Unit,
    onInterruptNow: (turnId: String) -> Unit,
    interruptLock: String?,
    /** T6.7: what "Interrupt and send" is drawn for (session, queued message, turn): a press across a change is dropped. */
    interruptIdentity: Any = Unit,
    /** T6.7: the turn it is drawn for; null = none runs, so it cannot send. */
    interruptTurnId: String? = null,
    steerCapable: Boolean = false,
    /** v165: the setting holds this row (it would go in on its own): the turn-end row with the hold words. */
    steerHold: Boolean = false,
    /** v165: the agent could not take this row into the turn: "Not steered"; it sends when the turn ends. */
    steerRefused: Boolean = false,
    /** v165: the server speaks Steer: the action is on the row at every width. */
    steerEnabled: Boolean = false,
    /** v165: what pressing the action does to THIS row (Steer, or Interrupt and send). */
    rowAction: QueueWait.RowAction = QueueWait.RowAction.InterruptAndSend,
    /** v165: a Steer on this row is waiting for the server's answer. */
    steerPending: Boolean = false,
    onSteer: () -> Unit = {},
    /** Spec §4.2: this row may offer its action (the next row; at v165 every waiting operator row). */
    offerInterruptAndSend: Boolean = false,
    /** Spec §4.2: `{cost} {steer line} Then this message is sent.` */
    confirmationCopy: String = QUEUE_INTERRUPT_THEN_SENT,
    /** W34 (v151): the wait line this row reads while a handover is underway (null = its own). #273: the instruction row is read-only and removable. */
    handoverWaitLabel: String? = null,
    handoverV151: Boolean = false,
    /** tth-2zt: the row stayed on a handed-off source: held, read-only, Remove only. */
    handedOff: Boolean = false,
    /** Spec §4.3 condition 2: whether this row's confirmation is the composer's open one (hoisted: it and the Stop panel never both show). */
    confirming: Boolean = false,
    onConfirmingChange: (Boolean) -> Unit = {},
    /** The strip's registry of open-area focus targets (keyed by queue id), so a sheet's close or Remove can return focus to a row. */
    focusRegistry: MutableMap<String, FocusRequester>? = null,
) {
    val t = LocalTetherTokens.current
    val focusRequester = remember { FocusRequester() }
    if (focusRegistry != null) {
        androidx.compose.runtime.DisposableEffect(message.queueId) {
            focusRegistry[message.queueId] = focusRequester
            onDispose { focusRegistry.remove(message.queueId) }
        }
    }
    val handoverRequest = message.isHandoverRequest
    val peer = message.isPeer
    val held = handedOff || message.held
    val waitLabel = queueWaitLabel(message, handedOff, handoverWaitLabel, steerCapable, steerHold, steerRefused)
    val steerRow = offerInterruptAndSend && rowAction == QueueWait.RowAction.Steer
    val confirmingNow = confirming && offerInterruptAndSend && !steerRow && interruptLock == null
    // Spec §2.5: below the Medium layout class the button is sheet-only on a server older than v165 (a 130 dp button would leave the preview ~70 dp).
    // At v165 the action is on the row at every width (it is the owner's phone layout): the lead and the preview give way.
    val buttonOnRow = offerInterruptAndSend && !confirmingNow && (steerEnabled || currentLayoutClass() != TetherLayoutClass.Phone)
    val steered = summary.glyph == QueueWait.QueueRowGlyph.CornerDownRight
    val shape = RoundedCornerShape(t.radiusMd)
    val kindDescription = "${summary.kindName}: ${summary.preview.take(120)}"
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .tetherWell(t, shape)
            .queueEdge(if (held) t.brick else t.lineStrong)
            .then(if (held) Modifier.testTag(QUEUE_HELD_TAG) else Modifier),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            BoxWithConstraints(Modifier.weight(1f)) {
                val leadMax = maxWidth * 0.45f
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 44.dp)
                        .focusRequester(focusRequester)
                        .then(if (handoverRequest) Modifier.testTag(HANDOVER_QUEUE_ROW_TAG) else Modifier)
                        .semantics(mergeDescendants = true) {
                            contentDescription = kindDescription
                            stateDescription = waitLabel
                            liveRegion = LiveRegionMode.Polite
                        }
                        .clickable(onClickLabel = QUEUE_OPEN_LABEL, role = Role.Button, onClick = onOpen)
                        .padding(start = t.css.spaceSm, end = t.css.spaceXs),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(t.css.spaceSm),
                ) {
                    // The glyph and the words carry the state, never colour (spec R2); static, never a spinner (issue #135).
                    Icon(
                        when (summary.glyph) {
                            QueueWait.QueueRowGlyph.AlertTriangle -> TetherIcons.TriangleAlert
                            QueueWait.QueueRowGlyph.CornerDownRight -> TetherIcons.CornerDownRight
                            QueueWait.QueueRowGlyph.ArrowRightLeft -> TetherIcons.ArrowRightLeft
                            QueueWait.QueueRowGlyph.Clock -> TetherIcons.Clock
                        },
                        contentDescription = null,
                        tint = if (summary.glyph == QueueWait.QueueRowGlyph.AlertTriangle) t.brick else t.muted,
                        modifier = Modifier.size(13.dp).testTag(if (held) QUEUE_HELD_TAG + "-glyph" else if (steered) QUEUE_STATE_STEER_TAG else QUEUE_STATE_TURN_END_TAG),
                    )
                    if (summary.lead.isNotEmpty()) {
                        Text(
                            summary.lead,
                            style = LocalTetherTypography.current.body.copy(
                                color = when (summary.leadTone) {
                                    QueueWait.QueueLeadTone.Danger -> t.brick
                                    QueueWait.QueueLeadTone.Ink -> t.ink
                                    QueueWait.QueueLeadTone.Muted -> t.muted
                                },
                                fontSize = 11.84.sp,
                                fontWeight = FontWeight(650),
                            ),
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = leadMax).testTag(QUEUE_LEAD_TAG),
                        )
                    }
                    if (summary.attachments.isNotEmpty() && summary.preview != summary.attachments) {
                        Icon(TetherIcons.Paperclip, contentDescription = null, tint = t.muted, modifier = Modifier.size(12.dp))
                        Text(
                            summary.attachments.substringBefore(' '),
                            style = LocalTetherTypography.current.body.copy(color = t.muted, fontSize = 11.84.sp),
                            maxLines = 1,
                        )
                    }
                    Text(
                        summary.preview,
                        style = LocalTetherTypography.current.body.copy(color = if (held) t.muted else t.ink, fontSize = 13.6.sp, lineHeight = 20.4.sp),
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).testTag(QUEUE_PREVIEW_TAG),
                    )
                }
            }
            if (buttonOnRow) {
                if (steerEnabled) {
                    QueueRowActionPill(
                        action = rowAction,
                        preview = summary.preview,
                        pending = steerPending,
                        onSteer = onSteer,
                        onInterrupt = { onConfirmingChange(true) },
                        lock = interruptLock,
                        identity = interruptIdentity,
                        turnId = interruptTurnId,
                    )
                } else {
                    QueueInterruptButton(
                        onClick = { onConfirmingChange(true) },
                        lock = interruptLock,
                        identity = interruptIdentity,
                        turnId = interruptTurnId,
                    )
                }
            }
            // v151: Stop handover (the Session links menu) is the one stop, so Tether's instruction row has no X.
            if (!(handoverRequest && handoverV151 && !handedOff)) Box(
                Modifier
                    .clickable(onClick = onRemove)
                    .semantics { contentDescription = if (handoverRequest) HANDOVER_QUEUE_REMOVE_DESCRIPTION else if (peer) PEER_QUEUE_REMOVE_DESCRIPTION else tr("Remove queued message") }
                    .size(44.dp),
                contentAlignment = Alignment.Center,
            ) {
                Icon(TetherIcons.X, contentDescription = null, tint = t.muted, modifier = Modifier.size(15.dp))
            }
        }
        if (confirmingNow) {
            Box(Modifier.padding(horizontal = t.css.spaceSm, vertical = t.css.spaceXs)) {
                QueueInterruptConfirmation(
                    copy = confirmationCopy,
                    onKeepQueued = { onConfirmingChange(false) },
                    onCommit = { turnId ->
                        onConfirmingChange(false)
                        onInterruptNow(turnId)
                    },
                    lock = interruptLock,
                    identity = interruptIdentity,
                    turnId = interruptTurnId,
                )
            }
        }
    }
}

/**
 * Spec §4.2: the confirmation opens under the status line inside the row — heading, `{cost} Then this message
 * is sent.`, then [Keep queued] (the safe key) and the commit in the danger recipe (`--danger` on `--danger-wash`
 * with the danger edge). It is announced politely as it opens.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun QueueInterruptConfirmation(
    copy: String,
    onKeepQueued: () -> Unit,
    onCommit: (turnId: String) -> Unit,
    lock: String?,
    identity: Any,
    turnId: String?,
) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    Column(
        Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
        verticalArrangement = Arrangement.spacedBy(t.css.spaceXs),
    ) {
        Text(
            QUEUE_INTERRUPT_HEADING,
            style = type.body.copy(color = t.ink, fontSize = 11.84.sp, lineHeight = 16.576.sp, fontWeight = FontWeight(650)),
        )
        Text(copy, style = type.body.copy(color = t.muted, fontSize = 11.84.sp, lineHeight = 16.576.sp))
        androidx.compose.foundation.layout.FlowRow(
            horizontalArrangement = Arrangement.spacedBy(t.css.spaceSm),
            verticalArrangement = Arrangement.spacedBy(t.css.spaceXs),
        ) {
            Box(
                Modifier
                    .heightIn(min = 44.dp)
                    .cssSurface(RoundedCornerShape(t.radiusSm), Color.Transparent, CssBorder(1.dp, t.lineStrong))
                    .clickable(onClick = onKeepQueued)
                    .semantics(mergeDescendants = true) { contentDescription = tr("Keep queued") }
                    .testTag(QUEUE_KEEP_QUEUED_TAG)
                    .padding(horizontal = t.css.spaceSm),
                contentAlignment = Alignment.Center,
            ) {
                Text(tr("Keep queued"), color = t.ink, fontFamily = Manrope, fontSize = 11.84.sp, maxLines = 1)
            }
            QueueInterruptButton(
                onClick = onCommit,
                lock = lock,
                identity = "commit" to identity,
                turnId = turnId,
                danger = true,
                tag = QUEUE_INTERRUPT_COMMIT_TAG,
            )
        }
    }
}

/** Enter (no Shift) commits by leaving the field; Escape reverts first (web :1460-1468). */
internal fun queueRowKey(event: KeyEvent, focusManager: FocusManager, revert: () -> Unit): Boolean {
    if (event.type != KeyEventType.KeyDown) return false
    return when {
        (event.key == Key.Enter || event.key == Key.NumPadEnter) && !event.isShiftPressed -> {
            focusManager.clearFocus()
            true
        }
        event.key == Key.Escape -> {
            revert()
            focusManager.clearFocus()
            true
        }
        else -> false
    }
}

/** Spec §3.2: `.chat-queue-row { border-left: 2px solid var(--line-strong) }` (danger for a held row) over the well's 1px line. */
internal fun Modifier.queueEdge(color: Color): Modifier = drawWithContent {
    drawContent()
    drawRect(color, size = Size(2.dp.toPx(), size.height))
}

internal const val QUEUE_STEER_TAG = "queue-steer"
internal val QUEUE_STEER_LABEL: String get() = tr("Steer")
internal const val QUEUE_ROW_ACTION_TAG = "queue-row-action"

/**
 * v165: the ONE action on a waiting row, at every width, between the row's open area and its X. Its label follows what pressing it
 * does to THIS row: [QueueWait.RowAction.Steer] reads "Steer" with the glyph for "goes into this turn" (one tap, no confirm),
 * [QueueWait.RowAction.InterruptAndSend] reads "Interrupt and send" and opens the row's confirmation. A neutral outline pill 32 dp
 * tall with a 44 dp touch target; while a Steer waits for its answer the glyph spins and the label stays. Both ways act on the first
 * tap and drop a press that began before the turn or the row changed ([StaleTapGuard]); a copy that is not live is dimmed and inert.
 */
@Composable
internal fun QueueRowActionPill(
    action: QueueWait.RowAction,
    preview: String,
    pending: Boolean,
    onSteer: () -> Unit,
    onInterrupt: () -> Unit,
    lock: String?,
    identity: Any,
    turnId: String?,
    modifier: Modifier = Modifier,
    /** 32 dp on the row; the sheet's footer draws the same pill at 44 dp. */
    pillHeight: Dp = 32.dp,
) {
    val t = LocalTetherTokens.current
    val steer = action == QueueWait.RowAction.Steer
    val label = if (steer) QUEUE_STEER_LABEL else QUEUE_INTERRUPT_LABEL
    val named = "$label: ${preview.take(60)}"
    val live = lock == null && turnId != null && !pending
    StaleTapGuard(identity) { guard ->
        Box(
            modifier
                .heightIn(min = 44.dp)
                .then(guard)
                .alpha(if (lock == null) 1f else 0.55f)
                .clickable(enabled = live, role = Role.Button, onClick = { if (live) { if (steer) onSteer() else onInterrupt() } })
                .semantics(mergeDescendants = true) {
                    contentDescription = if (lock == null) named else tr("{description}, unavailable: {lock}", "description" to named, "lock" to lock)
                    if (pending) stateDescription = tr("Waiting for the agent")
                }
                .testTag(if (steer) QUEUE_STEER_TAG else QUEUE_INTERRUPT_TAG)
                .padding(horizontal = 2.dp),
            contentAlignment = Alignment.Center,
        ) {
            Row(
                Modifier
                    .height(pillHeight)
                    .cssSurface(RoundedCornerShape(10.dp), Color.Transparent, CssBorder(1.dp, t.lineStrong))
                    .padding(horizontal = t.css.spaceSm),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.8.dp),
            ) {
                val ink = t.muted
                if (pending) SpinningIcon(TetherIcons.Loader, tint = ink, size = 13.dp)
                else Icon(if (steer) TetherIcons.CornerDownRight else TetherIcons.CircleStop, contentDescription = null, tint = ink, modifier = Modifier.size(13.dp))
                Text(label, color = if (steer) t.ink else t.muted, fontFamily = Manrope, fontSize = 11.84.sp, maxLines = 1)
            }
        }
    }
}

/** `.chat-queue-interrupt--confirm` ink: `--danger` (globals.css:7580), `--muted` otherwise. */
internal fun queueInterruptInk(t: com.tether.app.ui.theme.TetherTokens, danger: Boolean): Color = if (danger) t.danger else t.muted

/**
 * Spec §4.2 `button.chat-queue-interrupt`: `CircleStop` + "Interrupt and send", a neutral outline, 44dp. [danger] draws the
 * confirmation's commit in the danger recipe. It acts on its first tap (ta-coik.13); a press that began before the turn or
 * the row changed is dropped ([StaleTapGuard]); a copy that is not live shows it dimmed and inert (T13.2 r2).
 */
@Composable
internal fun QueueInterruptButton(
    onClick: (turnId: String) -> Unit,
    lock: String?,
    identity: Any,
    turnId: String?,
    danger: Boolean = false,
    tag: String = QUEUE_INTERRUPT_TAG,
    /** The Stop panel's commit reuses this recipe under its own words (AW.3.2): `Stop`, named by its label. */
    label: String = QUEUE_INTERRUPT_LABEL,
    description: String = tr("Interrupt and send — stops the current turn, then sends this message"),
    focusRequester: FocusRequester? = null,
    /** globals.css:7579 `.chat-cost-actions .chat-queue-interrupt` (the Stop panel's keys): padding-inline --space-md, 0.78rem (ta-qem2). */
    panelKey: Boolean = false,
) {
    val t = LocalTetherTokens.current
    val shape = RoundedCornerShape(t.radiusSm)
    // globals.css:7580 `.chat-queue-interrupt--confirm { color: var(--danger) }` (ta-yw2k).
    val ink = queueInterruptInk(t, danger)
    val live = lock == null && turnId != null
    StaleTapGuard(identity) { guard ->
        Row(
            Modifier
                .heightIn(min = 44.dp)
                .then(guard)
                .alpha(if (lock == null) 1f else 0.55f)
                .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
                .cssSurface(shape, if (danger) t.dangerWash else Color.Transparent, CssBorder(1.dp, if (danger) t.dangerEdge else t.lineStrong))
                .clickable(enabled = live, onClick = { if (live && turnId != null) onClick(turnId) })
                .semantics(mergeDescendants = true) {
                    contentDescription = if (lock == null) description else tr("{description}, unavailable: {lock}", "description" to description, "lock" to lock)
                }
                .testTag(tag)
                .padding(horizontal = if (panelKey) t.css.spaceMd else t.css.spaceSm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.8.dp),
        ) {
            Icon(TetherIcons.CircleStop, contentDescription = null, tint = ink, modifier = Modifier.size(13.dp))
            Text(label, color = ink, fontFamily = Manrope, fontSize = if (panelKey) STOP_PANEL_KEY_SP else 11.84.sp, maxLines = 1)
        }
    }
}

/** 0.78rem: the Stop panel's key text (globals.css:7579). */
internal val STOP_PANEL_KEY_SP = 12.48.sp

// ---- spec AW.3 (twin of web §4.3 / §4.1f Part B): the Stop panel ----------------------------------------------------

/** AW.3.4: the panel's heading and its pane title. */
internal val STOP_PANEL_HEADING: String get() = tr("Stop this turn?")
internal const val STOP_PANEL_TAG = "stop-panel"
internal const val STOP_BOX_TAG = "stop-box"

/** AW.3.4: the panel's two keys, each named by its label. */
internal val STOP_KEEP_RUNNING_LABEL: String get() = tr("Keep running")
internal val STOP_COMMIT_LABEL: String get() = tr("Stop")

/** AW.3.3: the composer's ONE open confirmation: a stop for a turn id (with its box value), or a row for a queue id (and its turn). */
internal sealed interface OpenConfirm {
    data class Stop(val turnId: String?, val stopBackground: Boolean) : OpenConfirm
    data class Row(val queueId: String, val turnId: String?) : OpenConfirm
}

/**
 * AW.3.2: the Stop panel, above the well. Heading, the `{cost} {line}` sentence, the opt-in "Also stop" box (only when
 * [boxLabel] is non-null), and `Keep running` + `Stop`. Hardware Escape acts as Keep running ([onKeepRunning]). Nothing in it
 * is a live region: the platform announces the pane title once as it opens (AW.3.5).
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun StopPanel(
    sentence: String,
    boxLabel: String?,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    onKeepRunning: () -> Unit,
    onStop: (turnId: String) -> Unit,
    lock: String?,
    identity: Any,
    turnId: String?,
    boxFocus: FocusRequester,
    keepFocus: FocusRequester,
    onBoxFocusChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val shape = RoundedCornerShape(t.radiusMd)
    val body = type.body.copy(color = t.ink, fontSize = 12.48.sp, lineHeight = 18.096.sp) // 0.78rem, 1.45
    Column(
        modifier
            .fillMaxWidth()
            .padding(bottom = t.css.spaceSm)
            .cssSurface(shape, t.mineralDeep, CssBorder(1.dp, t.lineStrong))
            .stopEdge(t.danger)
            .padding(horizontal = t.css.spaceSm, vertical = t.css.spaceXs)
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown && event.key == Key.Escape) {
                    onKeepRunning()
                    true
                } else {
                    false
                }
            }
            .semantics { paneTitle = STOP_PANEL_HEADING }
            .testTag(STOP_PANEL_TAG),
        verticalArrangement = Arrangement.spacedBy(t.css.spaceXs),
    ) {
        Text(STOP_PANEL_HEADING, style = body.copy(color = t.white, fontWeight = FontWeight(700)), modifier = Modifier.semantics { heading() })
        Text(sentence, style = body)
        if (boxLabel != null) {
            // The box is drawn exactly as GrantCheckbox draws its box (ApprovalCards.kt; copied, not shared, while lane A-tabs owns that file).
            val boxShape = RoundedCornerShape(3.dp)
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .focusRequester(boxFocus)
                    .onFocusChanged { onBoxFocusChange(it.isFocused) }
                    .toggleable(value = checked, role = Role.Checkbox, onValueChange = onCheckedChange)
                    .semantics { contentDescription = boxLabel }
                    .testTag(STOP_BOX_TAG),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(t.css.spaceSm),
            ) {
                Box(
                    Modifier
                        .size(16.dp)
                        .background(if (checked) t.accent else t.mineralDeep, boxShape)
                        .border(1.dp, if (checked) t.accentSide else t.lineStrong, boxShape),
                    contentAlignment = Alignment.Center,
                ) {
                    if (checked) Icon(TetherIcons.Check, contentDescription = null, tint = t.accentInk, modifier = Modifier.size(12.dp))
                }
                Box(Modifier.weight(1f).clearAndSetSemantics { }) {
                    Text(boxLabel, style = body.copy(fontWeight = FontWeight(610)))
                }
            }
        }
        androidx.compose.foundation.layout.FlowRow(
            modifier = Modifier.fillMaxWidth().padding(top = t.css.spaceXs),
            horizontalArrangement = Arrangement.spacedBy(t.css.spaceSm, Alignment.End),
            verticalArrangement = Arrangement.spacedBy(t.css.spaceXs),
        ) {
            Box(
                Modifier
                    .heightIn(min = 44.dp)
                    .focusRequester(keepFocus)
                    .cssSurface(RoundedCornerShape(t.radiusSm), Color.Transparent, CssBorder(1.dp, t.lineStrong))
                    .clickable(onClick = onKeepRunning)
                    .semantics(mergeDescendants = true) { contentDescription = STOP_KEEP_RUNNING_LABEL }
                    .testTag(KEEP_RUNNING_KEY_TAG)
                    .padding(horizontal = t.css.spaceMd),
                contentAlignment = Alignment.Center,
            ) {
                Text(STOP_KEEP_RUNNING_LABEL, color = t.ink, fontFamily = Manrope, fontSize = STOP_PANEL_KEY_SP, maxLines = 1)
            }
            QueueInterruptButton(
                onClick = onStop,
                lock = lock,
                identity = "stop-panel" to identity,
                turnId = turnId,
                danger = true,
                tag = STOP_ANYWAY_KEY_TAG,
                label = STOP_COMMIT_LABEL,
                description = STOP_COMMIT_LABEL,
                panelKey = true,
            )
        }
    }
}

/** AW.3.2: a 2dp `t.danger` left edge, drawn like [queueEdge] over the 1dp line. */
private fun Modifier.stopEdge(color: Color): Modifier = queueEdge(color)


// ---- R5 (chat-view.tsx:5192-5236, globals.css:7526-7613): the Restart engine confirm panel ---------------------------------

internal const val RESTART_PANEL_TAG = "restart-panel"
internal const val RESTART_CANCEL_TAG = "restart-cancel"
internal const val RESTART_COMMIT_TAG = "restart-commit"
internal const val RESTART_REFUSAL_TAG = "restart-refusal"

/**
 * The Stop panel's slot, same frame: border `lineStrong`, a 2dp start edge (`danger` when [loses], else `lineStrong`), `mineralDeep`.
 * The refusal slot is a polite live region. Commit is disabled (alpha .55, focusable, press does nothing) while [commitEnabled] is false.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun RestartPanel(
    sentence: String,
    commitLabel: String,
    loses: Boolean,
    refused: Boolean,
    commitEnabled: Boolean,
    cancelFocus: FocusRequester,
    onCancel: () -> Unit,
    onCommit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val shape = RoundedCornerShape(t.radiusMd)
    val body = type.body.copy(color = t.ink, fontSize = 12.48.sp, lineHeight = 18.096.sp)
    val keyText = type.body.copy(fontSize = 12.48.sp)
    Column(
        modifier
            .fillMaxWidth()
            .padding(bottom = t.css.spaceSm)
            .cssSurface(shape, t.mineralDeep, CssBorder(1.dp, t.lineStrong))
            .queueEdge(if (loses) t.danger else t.lineStrong)
            .padding(horizontal = t.css.spaceSm, vertical = t.css.spaceXs)
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown && event.key == Key.Escape) {
                    onCancel()
                    true
                } else {
                    false
                }
            }
            .semantics { paneTitle = RestartEngineUi.RESTART_PANEL_HEADING }
            .testTag(RESTART_PANEL_TAG),
        verticalArrangement = Arrangement.spacedBy(t.css.spaceXs),
    ) {
        Text(RestartEngineUi.RESTART_PANEL_HEADING, style = body.copy(color = t.white, fontWeight = FontWeight(700)), modifier = Modifier.semantics { heading() })
        Text(sentence, style = body)
        Box(Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }.testTag(RESTART_REFUSAL_TAG)) {
            if (refused) Text(RestartEngineUi.RESTART_REFUSAL_LINE, style = body.copy(color = t.warning))
        }
        androidx.compose.foundation.layout.FlowRow(
            modifier = Modifier.fillMaxWidth().padding(top = t.css.spaceXs),
            horizontalArrangement = Arrangement.spacedBy(t.css.spaceSm, Alignment.End),
            verticalArrangement = Arrangement.spacedBy(t.css.spaceXs),
        ) {
            val keyShape = RoundedCornerShape(t.radiusSm)
            val cancelSource = remember { MutableInteractionSource() }
            val cancelHot by cancelSource.collectIsPressedAsState()
            Box(
                Modifier
                    .heightIn(min = 44.dp)
                    .focusRequester(cancelFocus)
                    .background(if (cancelHot) t.mineral else Color.Transparent, keyShape)
                    .cssSurface(keyShape, Color.Transparent, CssBorder(1.dp, t.lineStrong))
                    .clickable(interactionSource = cancelSource, indication = null, onClick = onCancel)
                    .semantics(mergeDescendants = true) { contentDescription = RestartEngineUi.RESTART_CANCEL_LABEL }
                    .testTag(RESTART_CANCEL_TAG)
                    .padding(horizontal = t.css.spaceMd),
                contentAlignment = Alignment.Center,
            ) {
                Text(RestartEngineUi.RESTART_CANCEL_LABEL, style = keyText.copy(color = t.ink, fontWeight = FontWeight(400)), maxLines = 1)
            }
            val commitSource = remember { MutableInteractionSource() }
            val commitHot by commitSource.collectIsPressedAsState()
            val ink = if (loses) t.danger else t.ink
            Row(
                Modifier
                    .heightIn(min = 44.dp)
                    .alpha(if (commitEnabled) 1f else 0.55f)
                    .background(
                        when {
                            commitHot && loses -> t.brickWash
                            commitHot -> t.mineral
                            loses -> t.dangerWash
                            else -> Color.Transparent
                        },
                        keyShape,
                    )
                    .cssSurface(keyShape, Color.Transparent, CssBorder(1.dp, if (loses) t.dangerEdge else t.lineStrong))
                    .focusable()
                    .clickable(interactionSource = commitSource, indication = null) { if (commitEnabled) onCommit() }
                    .semantics(mergeDescendants = true) {
                        contentDescription = commitLabel
                        if (!commitEnabled) disabled()
                    }
                    .testTag(RESTART_COMMIT_TAG)
                    .padding(horizontal = t.css.spaceMd),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.8.dp, Alignment.CenterHorizontally),
            ) {
                Icon(TetherIcons.RotateCcw, contentDescription = null, tint = ink, modifier = Modifier.size(13.dp))
                Text(commitLabel, style = keyText.copy(color = ink, fontWeight = FontWeight(if (loses) 400 else 700)), maxLines = 1)
            }
        }
    }
}

/** R9 (chat-view.tsx:4591-4597, globals.css:6056-6078): the pinned live row of a restart this client asked for. */
@Composable
internal fun RestartLiveRow(force: Boolean, modifier: Modifier = Modifier) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val shape = RoundedCornerShape(t.radiusSm)
    val text = if (force) RestartEngineUi.RESTART_LIVE_FORCE_LABEL else RestartEngineUi.RESTART_LIVE_LABEL
    Row(
        modifier
            .fillMaxWidth()
            .cssSurface(shape, t.tintXs, CssBorder(1.dp, t.line))
            .padding(horizontal = t.css.spaceSm, vertical = t.css.spaceXs)
            .semantics { liveRegion = LiveRegionMode.Polite }
            .testTag(RESTART_LIVE_TAG),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(t.css.spaceSm),
    ) {
        SpinningRing(t.muted, 9.6.dp)
        Text(text, style = type.body.copy(color = t.muted, fontSize = 12.48.sp))
    }
}

internal const val RESTART_LIVE_TAG = "restart-live"

/** `.chat-activity-spinner`: a 1.5dp ring, open top, one turn per 720 ms (static under reduced motion). */
@Composable
internal fun SpinningRing(color: Color, size: androidx.compose.ui.unit.Dp) {
    val reduced = com.tether.app.ui.theme.LocalReducedMotion.current
    val angle = if (reduced) 0f else {
        val transition = androidx.compose.animation.core.rememberInfiniteTransition(label = "restart-ring")
        transition.animateFloat(0f, 360f, androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween(720, easing = androidx.compose.animation.core.LinearEasing)), label = "angle").value
    }
    androidx.compose.foundation.Canvas(Modifier.size(size).graphicsLayer { rotationZ = angle }) {
        val w = 1.5.dp.toPx()
        drawArc(color, startAngle = -45f, sweepAngle = 270f, useCenter = false, topLeft = androidx.compose.ui.geometry.Offset(w / 2, w / 2), size = Size(this.size.width - w, this.size.height - w), style = androidx.compose.ui.graphics.drawscope.Stroke(w))
    }
}

/** R5/R7/R9: what the composer's Restart panel reads and does, wired by the screen from [com.tether.app.ui.RestartEngineController]. */
class ComposerRestart(
    val dry: RestartEngineUi.DryView?,
    /** The nonce a menu press bumps (a value seen at first composition is not a request). */
    val request: Int,
    /** `check(keep)`: one dry-run frame. */
    val check: (keep: Boolean) -> Unit,
    /** The commit frame: true = sent (the live row shows). */
    val commit: (force: Boolean) -> Boolean,
    val outcomes: kotlinx.coroutines.flow.Flow<com.tether.app.ui.RestartEngineController.Outcome>,
    /** Cancel / Escape: focus back to the trigger (the drawer row's kebab if still on screen, else the `⋯` key). */
    val restoreFocus: () -> Unit = {},
)

/**
 * R5 (chat-view.tsx:2737-2766, 3237-3301): the Restart panel's state and slot, kept OUT of [Composer]'s body (the compiler's heap).
 * One confirmation at a time: opening it calls [onOpened] (the Stop panel closes), and another confirmation opening closes it.
 */
@Composable
internal fun RestartPanelSlot(
    restart: ComposerRestart?,
    session: com.tether.app.protocol.model.AgentSession?,
    persistentSessions: Boolean,
    busy: Boolean,
    tree: com.tether.app.protocol.tree.JsObj?,
    queued: List<com.tether.app.protocol.model.QueuedMessage>,
    outstandingBackground: Int,
    otherConfirmOpen: Boolean,
    onOpened: () -> Unit,
    flash: (String, androidx.compose.ui.graphics.vector.ImageVector) -> Unit,
    onFocusComposer: () -> Unit,
) {
    val eligible = restart != null && persistentSessions && session != null && !session.readOnly && !session.runtimeArchived && session.handedOffTo.isNullOrEmpty()
    val blocked = RestartEngineUi.dryBlocked(restart?.dry)
    var open by remember(session?.id) { mutableStateOf(false) }
    val panelOpen = open && eligible && blocked == null
    // A3 (chat-view.tsx:2758-2760, 3299): set only by a non-dry "turn active" reply; cleared when a request nonce opens the panel and on commit.
    var refused by remember(session?.id) { mutableStateOf(false) }
    val force = refused || RestartEngineUi.needsForce(restart?.dry, busy)
    val cancelFocus = remember { FocusRequester() }
    val spawnedRunning = remember(tree) {
        (tree?.get("spawnedRuns").arr ?: JsArr.EMPTY).count { it.obj?.get("status").str == "running" && it.obj?.get("origin").str == "spawned" }
    }
    val commands = remember(tree) { runningBackgroundCommands(tree).size }
    val restarted = RestartEngineUi.panelSentence(restart?.dry, force, spawnedRunning, backgroundCommands = commands, queuedRows = if (force) queued.count { !it.held } else 0)
    val sentence = if (cancelsExtensionPrompt(session)) "$restarted $EXTENSION_PROMPT_CANCEL_LINE" else restarted
    val request = restart?.request ?: 0
    var handled by remember(session?.id) { mutableIntStateOf(request) }
    LaunchedEffect(request) {
        if (request != handled) {
            handled = request
            if (eligible) {
                refused = false
                open = true
                onOpened()
            }
        }
    }
    // Another confirmation opening, or the session losing eligibility, closes it; it never reopens by itself.
    LaunchedEffect(eligible, otherConfirmOpen) { if (open && (!eligible || otherConfirmOpen)) open = false }
    val inputModes = androidx.compose.ui.platform.LocalInputModeManager.current
    LaunchedEffect(panelOpen) { if (panelOpen && inputModes.inputMode == androidx.compose.ui.input.InputMode.Keyboard) runCatching { cancelFocus.requestFocus() } }
    androidx.activity.compose.BackHandler(enabled = panelOpen && !LocalStageCovered.current) {
        open = false
        restart?.restoreFocus?.invoke()
    }
    // A re-check that says "not running" / "busy" closes the panel and says why.
    LaunchedEffect(blocked, open) {
        if (open && blocked != null) {
            open = false
            flash(if (blocked == "busy") RestartEngineUi.RESTART_BUSY_FLASH else RestartEngineUi.RESTART_NOT_RUNNING_FLASH, TetherIcons.Terminal)
            onFocusComposer()
        }
    }
    // Live re-check while open: ONE debounced dry run (keep) when what a restart would stop changes.
    val watch = "${tree?.get("activeTurnId").str ?: ""}|$outstandingBackground|${com.tether.app.protocol.fold.backgroundTerminalCount(tree)}|$spawnedRunning"
    val seen = remember { arrayOfNulls<String>(1) }
    LaunchedEffect(panelOpen, watch) {
        if (!panelOpen) { seen[0] = null; return@LaunchedEffect }
        if (seen[0] == null) { seen[0] = watch; return@LaunchedEffect }
        if (seen[0] == watch) return@LaunchedEffect
        seen[0] = watch
        kotlinx.coroutines.delay(RestartEngineUi.RESTART_RECHECK_DEBOUNCE_MS)
        restart?.check?.invoke(true)
    }
    // The outcome of THIS client's commit: a refusal reopens the panel with the line; a stop/failure flashes.
    LaunchedEffect(restart?.outcomes, session?.id) {
        restart?.outcomes?.collect { outcome ->
            when (outcome) {
                com.tether.app.ui.RestartEngineController.Outcome.Refused -> {
                    refused = true
                    open = true
                    onOpened()
                }
                is com.tether.app.ui.RestartEngineController.Outcome.Flash -> flash(outcome.text, TetherIcons.RotateCcw)
            }
        }
    }
    if (panelOpen) {
        RestartPanel(
            sentence = sentence,
            commitLabel = RestartEngineUi.commitLabel(force),
            loses = RestartEngineUi.loses(restart?.dry, force),
            refused = refused,
            commitEnabled = restart?.dry != null && restart.dry !is RestartEngineUi.DryView.Checking,
            cancelFocus = cancelFocus,
            onCancel = {
                open = false
                restart?.restoreFocus?.invoke()
            },
            onCommit = {
                val f = force
                open = false
                refused = false
                restart?.commit?.invoke(f)
                onFocusComposer()
            },
        )
    }
}

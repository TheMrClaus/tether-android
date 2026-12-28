package com.tether.app.ui.chat

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.contextmenu.builder.TextContextMenuBuilderScope
import androidx.compose.foundation.text.contextmenu.builder.item
import androidx.compose.foundation.text.contextmenu.modifier.appendTextContextMenuComponents
import androidx.compose.foundation.text.contextmenu.provider.TextContextMenuDataProvider
import androidx.compose.foundation.text.contextmenu.provider.TextContextMenuProvider
import androidx.compose.foundation.text.selection.SelectionState
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tether.app.client.ChipKind
import com.tether.app.client.ForkActions
import com.tether.app.client.ReplyChip
import com.tether.app.client.forkSupported
import com.tether.app.protocol.i18n.tr
import com.tether.app.protocol.model.AgentSession
import com.tether.app.protocol.model.ProviderInfo
import com.tether.app.protocol.model.SessionProjection
import com.tether.app.ui.components.CssBorder
import com.tether.app.ui.components.cssSurface
import com.tether.app.ui.icons.TetherIcons
import com.tether.app.ui.text.MSG_TEXT_TAG
import com.tether.app.ui.text.SafeText
import com.tether.app.ui.theme.LocalReducedMotion
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.theme.LocalTetherTypography
import kotlinx.coroutines.delay
import kotlin.math.max
import kotlin.math.roundToInt

// R8 (selection-menu.tsx:17-271, globals.css:11627-11640, chat-view.tsx:4751-4756): "Ask in side chat" for a text selection on touch.
// tth-4gb4 (web 72615fa5): on a phone nothing floats over the selection any more, the web joins one plain button to the message's own row.
// The app's counterpart is its own item in the OS selection toolbar, after Copy and Select all ([askMenuItem]). While Ask only waits for
// the running turn, the toolbar cannot show a disabled item, so the waiting chip still sits under the selection with the reason: a
// wrapping LocalTextContextMenuToolbarProvider tells the transcript while the callout is up, and the chip shows 300 ms later. Kept out
// of ChatScreen's body (its flow analysis is at the compiler's limit): the wiring is a field of MessageActions ([SelectionAsk]) and a
// CompositionLocal.

/** chat-view.tsx:4755 / fork-actions.ts FORK_WAIT_TEXT: Ask while the running turn must end first. */
internal val FORK_WAIT_TEXT: String get() = tr("Available when this turn ends")

/** selection-menu.tsx: the action's words. */
internal val ASK_IN_SIDE_CHAT: String get() = tr("Ask in side chat")

/** What the chip does and says: [waitText] non-null = shown disabled with that text; [onAsk] = the R7 Ask for this session. */
@Stable
internal class SelectionAsk(val waitText: String?, val onAsk: (ReplyChip) -> Unit)

/** fork-actions.ts forkWaitTurnId (:53-61): the latest ended turn with no fork anchor while a turn runs, on a session that could fork. */
internal fun forkWaitTurnId(projection: SessionProjection?, facts: ForkActions.Facts): String? {
    if (projection == null || !facts.capable || facts.readOnly || facts.unkeptSideChat || facts.archived || !facts.hasConversation) return null
    if (projection.activeTurnId == null) return null
    for (id in projection.turnOrder.asReversed()) {
        val turn = projection.turnsById[id]
        if (turn?.status == "done") return if (!turn.forkAnchor.isNullOrEmpty()) null else id
    }
    return null
}

/**
 * chat-view.tsx:4755-4756: Ask is offered at protocol >= 183, outside the side variant, on a fork-capable provider, when some turn can
 * be forked or one is waiting for its turn to end. Null = no chip at all; else the chip, with its wait text when only waiting.
 */
internal fun askOffer(
    session: AgentSession?,
    projection: SessionProjection?,
    providers: List<ProviderInfo>,
    serverProtocol: Int?,
    sideVariant: Boolean,
    onAsk: (ReplyChip) -> Unit,
): SelectionAsk? {
    if (session == null || sideVariant || !forkSupported(serverProtocol)) return null
    val capable = providers.firstOrNull { it.id == session.provider }?.capabilities?.fork == true
    if (!capable) return null
    val facts = ForkActions.factsOf(session, projection, capable)
    val turns = projection?.let { p -> p.turnOrder.map { id -> p.turnsById[id].let { ForkActions.Turn(id, it?.status, it?.forkAnchor) } } }.orEmpty()
    val forkTurns = ForkActions.forkableTurnIds(turns, projection?.activeTurnId, facts)
    val waiting = forkWaitTurnId(projection, facts) != null
    if (forkTurns.isEmpty() && !waiting) return null
    return SelectionAsk(if (forkTurns.isEmpty()) FORK_WAIT_TEXT else null, onAsk)
}

/** Where the selection is: the agent message's ids, or none (a user message): selection-menu.tsx:63-66. */
internal class AskTarget(val turnId: String?, val blockId: String?)

/**
 * selection-menu.tsx readSelection: the selected words when EVERY non-blank selected piece is message text (carries [MSG_TEXT_TAG]:
 * never a code block, the head, the stub or the time) and some text remains; the drawn tokens decoded back to the source characters
 * (the copy's rule). Null = no chip.
 */
internal fun selectionAskText(pieces: List<AnnotatedString>): String? {
    val shown = pieces.filter { it.text.isNotBlank() }
    if (shown.isEmpty()) return null
    if (!shown.all { it.getStringAnnotations(MSG_TEXT_TAG, 0, it.length).isNotEmpty() }) return null
    return shown.joinToString("\n") { SafeText.original(it.text) }.trim().takeIf { it.isNotEmpty() }
}

/** The one live toolbar of the transcript's rows: which row's callout is up, and its selection. */
@Stable
internal class SelectionAskLayer {
    var active by mutableStateOf<ActiveAsk?>(null)
}

internal class ActiveAsk(val data: TextContextMenuDataProvider, val selection: SelectionState, val target: AskTarget)

/** Provided by the transcript while Ask is offered; null = rows keep the plain selection. */
internal val LocalSelectionAskLayer = staticCompositionLocalOf<SelectionAskLayer?> { null }

/** The original callout, shown as before; the layer learns of it while it is up and when it ends. */
@OptIn(ExperimentalFoundationApi::class)
internal class AskToolbarProvider(
    private val base: TextContextMenuProvider,
    private val layer: SelectionAskLayer,
    private val selection: SelectionState,
    private val target: AskTarget,
) : TextContextMenuProvider {
    override suspend fun showTextContextMenu(dataProvider: TextContextMenuDataProvider) {
        val mine = ActiveAsk(dataProvider, selection, target)
        layer.active = mine
        try {
            base.showTextContextMenu(dataProvider)
        } finally {
            if (layer.active === mine) layer.active = null
        }
    }
}

private const val SHOW_AFTER_TOUCH_MS = 300L

/**
 * How far below the last selected line [TextContextMenuData.contentBounds] reaches (the selection handles). Compose foundation's
 * SelectionManager adds `HandleHeight(25.dp).value * 4` to the bottom as raw PIXELS (no density), so the extent is a fixed 100 px
 * at every density (ta-rk9b; the earlier 38.dp equalled it only at 2.625).
 */
internal const val SELECTION_HANDLE_EXTENT_PX = 100

/**
 * ta-vcf2: the selection's bounds in [box], or null while none of the selected text is in view. Foundation's handler then hands out
 * the LAST bounds it had (TextContextMenuToolbarHandlerNode.previousContentBounds) instead of saying so, and those are clipped to
 * what was still visible, so they read as "in view" for ever. Bounds computed now follow the coordinates they are asked in; the
 * remembered ones do not: asking in two places ([other] sits off [box]'s origin) tells them apart. [box] is asked last.
 */
@OptIn(ExperimentalFoundationApi::class)
private fun selectionBounds(data: TextContextMenuDataProvider, box: LayoutCoordinates, other: LayoutCoordinates): Rect? {
    val elsewhere = data.contentBounds(other)
    val here = data.contentBounds(box)
    return if (elsewhere.topLeft == here.topLeft) null else here
}

/** AOSP res/values/dimens.xml: floating_toolbar_height and floating_toolbar_vertical_margin. */
private val TOOLBAR_HEIGHT = 48.dp
private val TOOLBAR_MARGIN = 8.dp

/** The platform toolbar with its two margins, in the whole pixels Android's getDimensionPixelSize gives. */
internal fun Density.selectionToolbarHeight(): Int = TOOLBAR_HEIGHT.roundToPx() + 2 * TOOLBAR_MARGIN.roundToPx()

/**
 * Where the chip's top goes, in the transcript box's px, or null while none of the selected text is in view.
 * [top]/[bottom] are the content bounds (bottom reaches [SELECTION_HANDLE_EXTENT_PX] under the text).
 *
 * Usually 28dp under the text, flipped above it when that does not fit (selection-menu.tsx:142-149). ta-dhvk: the platform toolbar
 * sits above the selection only with [toolbar] px of room under the status bar (AOSP LocalFloatingToolbarPopup
 * .refreshCoordinatesAndOverflowDirection, `availableHeightAboveContent`, on the content rect it was handed); without it the toolbar
 * starts at the content rect's bottom, so the chip goes under the toolbar, if that still fits in the transcript.
 */
internal fun askChipTop(
    top: Float,
    bottom: Float,
    boxTopInWindow: Float,
    statusBar: Int,
    chipHeight: Int,
    boxHeight: Int,
    gap: Int,
    clear: Int,
    toolbar: Int,
): Int? {
    val textBottom = bottom - SELECTION_HANDLE_EXTENT_PX
    if (textBottom <= 0f || top >= boxHeight) return null // selection-menu.tsx:142: the TEXT rect against the transcript's bounds
    if (top + boxTopInWindow - statusBar < toolbar) {
        val underToolbar = bottom.roundToInt() + toolbar
        if (underToolbar + chipHeight <= boxHeight) return underToolbar
    }
    val under = textBottom.roundToInt() + gap
    return if (under + chipHeight <= boxHeight) under else top.roundToInt() - clear - chipHeight
}

/**
 * The chip, drawn over the transcript's box: 300 ms after the callout shows, below the selection (selection-menu.tsx:155-167), hidden
 * while the selection is out of view; gone the moment the callout ends. [scroll] is any value that changes when the list scrolls (read
 * in the layout phase, so the chip follows without recomposing).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun SelectionAskChipLayer(layer: SelectionAskLayer, ask: SelectionAsk, scroll: () -> Int, modifier: Modifier = Modifier) {
    // tth-4gb4: a ready Ask is the toolbar's own item; only the waiting chip floats.
    if (ask.waitText == null) return
    var box by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var offOrigin by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val active = layer.active
    Box(modifier.fillMaxSize().onGloballyPositioned { box = it }) {
        // An empty point 1dp off the box's origin, for [selectionBounds].
        Box(Modifier.padding(start = 1.dp, top = 1.dp).onGloballyPositioned { offOrigin = it })
        if (active != null && box != null && offOrigin != null && selectionAskText(active.selection.selectedTexts) != null) {
            key(active) { AskChipPlaced(active, ask, box!!, offOrigin!!, scroll) }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AskChipPlaced(active: ActiveAsk, ask: SelectionAsk, box: LayoutCoordinates, offOrigin: LayoutCoordinates, scroll: () -> Int) {
    val reduced = LocalReducedMotion.current
    val fade = remember { Animatable(0f) }
    var ready by remember { mutableStateOf(false) }
    val duration = LocalTetherTokens.current.css.durationFast
    LaunchedEffect(Unit) {
        delay(SHOW_AFTER_TOUCH_MS)
        ready = true
        // globals.css:11639-11640: in over --duration-fast, 2px up; none with reduced motion.
        if (reduced) fade.snapTo(1f) else fade.animateTo(1f, tween(duration))
    }
    if (!ready) return
    val density = androidx.compose.ui.platform.LocalDensity.current
    val gap = with(density) { 28.dp.roundToPx() }
    val clear = with(density) { 56.dp.roundToPx() }
    val toolbar = density.selectionToolbarHeight()
    val statusBar = WindowInsets.statusBars.getTop(density)
    val edge = with(density) { 8.dp.roundToPx() }
    val rise = with(density) { 2.dp.toPx() }
    Box(
        Modifier
            .layout { measurable, constraints ->
                val p = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
                layout(constraints.maxWidth, constraints.maxHeight) {
                    scroll() // subscribes this placement to the list's scrolling
                    val r = runCatching { selectionBounds(active.data, box, offOrigin) }.getOrNull()
                    val top = r?.let {
                        askChipTop(it.top, it.bottom, box.positionInWindow().y, statusBar, p.height, constraints.maxHeight, gap, clear, toolbar)
                    }
                    if (r != null && top != null) {
                        val left = (r.center.x.roundToInt() - p.width / 2)
                            .coerceIn(edge, max(edge, constraints.maxWidth - edge - p.width))
                        p.place(IntOffset(left, top))
                    }
                }
            }
            .graphicsLayer { alpha = fade.value; translationY = (1f - fade.value) * rise },
    ) {
        SelectionAskChip(ask.waitText) {
            val text = selectionAskText(active.selection.selectedTexts) ?: return@SelectionAskChip
            active.selection.clear()
            ask.onAsk(ReplyChip(active.target.turnId.orEmpty(), active.target.blockId.orEmpty(), text, ChipKind.Selection))
        }
    }
}

/**
 * globals.css:11627-11640, touch layout: a pill on the panel colour, 1dp line, the menu shadow; 44dp tall, 14dp start / 16dp end, 8dp
 * gap; MessagesSquare 16dp in the accent, the label 14sp 600 white. Waiting: the text is [waitText], muted 500, the icon faint, no press.
 */
@Composable
internal fun SelectionAskChip(waitText: String?, onPress: () -> Unit) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val label = ASK_IN_SIDE_CHAT
    val base = Modifier
        .testTag("selection-ask-chip")
        .cssSurface(RoundedCornerShape(999.dp), background = t.css.bgPanel, border = CssBorder(1.dp, t.line), shadows = t.css.shadowMenu)
        .height(44.dp)
    val modifier = if (waitText != null) {
        // A press on the waiting chip does nothing, and must not fall through to the text under it (that would end the selection).
        base.pointerInput(Unit) { detectTapGestures { } }
            .semantics(mergeDescendants = true) { contentDescription = "$label: $waitText"; role = Role.Button; disabled() }
    } else {
        base.clickable(role = Role.Button, onClick = onPress)
    }
    Row(modifier.padding(start = 14.dp, end = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(TetherIcons.MessagesSquare, contentDescription = null, tint = if (waitText != null) t.faint else t.accent, modifier = Modifier.size(16.dp))
        Text(
            waitText ?: label,
            color = if (waitText != null) t.muted else t.white,
            style = type.body.copy(fontSize = 14.sp, fontWeight = FontWeight(if (waitText != null) 500 else 600)),
            maxLines = 1,
        )
    }
}

/**
 * [SelectableRow] for an eligible message row: its own [SelectionState], the callout wrapped (the system callout shows as ever).
 *
 * The wrapper needs the platform toolbar provider as its base, and foundation only installs that one INSIDE a SelectionContainer (and
 * only when none is provided yet). So an outer container, which holds no text of its own (the inner one is the registrar of the
 * words), is there to install it; it is kept out of the focus order. No base (foundation's internals changed): the plain selection,
 * so the OS toolbar still shows and only the chip is missing.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun AskSelectableRow(layer: SelectionAskLayer, target: AskTarget, clipboard: androidx.compose.ui.platform.Clipboard, content: @Composable () -> Unit) {
    val selection = remember { SelectionState() }
    val ask by androidx.compose.runtime.rememberUpdatedState(LocalMessageActions.current?.ask)
    // The inner container's toolbar collects its items from its ancestors, so the item is appended on this outer one.
    val items = Modifier.appendTextContextMenuComponents { askMenuItem(ask, selection, target) }
    androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalClipboard provides clipboard) {
        androidx.compose.foundation.text.selection.SelectionContainer(Modifier.focusProperties { canFocus = false }.then(items)) {
            val base = androidx.compose.foundation.text.contextmenu.provider.LocalTextContextMenuToolbarProvider.current
            if (base == null) {
                androidx.compose.foundation.text.selection.SelectionContainer(selection) { content() }
            } else {
                val provider = remember(base, layer, selection, target.turnId, target.blockId) { AskToolbarProvider(base, layer, selection, target) }
                androidx.compose.runtime.CompositionLocalProvider(
                    androidx.compose.foundation.text.contextmenu.provider.LocalTextContextMenuToolbarProvider provides provider,
                ) {
                    androidx.compose.foundation.text.selection.SelectionContainer(selection) { content() }
                }
            }
        }
    }
}

/** The toolbar item's key (one per menu). */
private object AskMenuItemKey

/**
 * tth-4gb4: "Ask in side chat" as the selection toolbar's own item, the web's words, when Ask is ready and the selection is message
 * text ([selectionAskText]: no code block). Built each time the toolbar is, so it follows the selection. A press closes the toolbar,
 * ends the selection and asks with the row's ids, as the chip did.
 */
@OptIn(ExperimentalFoundationApi::class)
internal fun TextContextMenuBuilderScope.askMenuItem(ask: SelectionAsk?, selection: SelectionState, target: AskTarget) {
    if (ask == null || ask.waitText != null || selectionAskText(selection.selectedTexts) == null) return
    item(AskMenuItemKey, ASK_IN_SIDE_CHAT) {
        val text = selectionAskText(selection.selectedTexts)
        close()
        if (text != null) {
            selection.clear()
            ask.onAsk(ReplyChip(target.turnId.orEmpty(), target.blockId.orEmpty(), text, ChipKind.Selection))
        }
    }
}

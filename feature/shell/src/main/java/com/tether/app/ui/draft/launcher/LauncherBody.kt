package com.tether.app.ui.draft.launcher

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tether.app.client.DraftComposerState
import com.tether.app.protocol.i18n.tr
import com.tether.app.ui.chat.ComposerEnter
import com.tether.app.ui.chat.composerEnter
import com.tether.app.ui.chat.composerKeys
import com.tether.app.ui.chat.insertNewline
import com.tether.app.ui.components.CssBorder
import com.tether.app.ui.components.KeyClasses
import com.tether.app.ui.components.TetherKey
import com.tether.app.ui.components.cssSurface
import com.tether.app.ui.components.focusRing
import com.tether.app.ui.draft.DRAFT_INPUT_LABEL
import com.tether.app.ui.draft.DRAFT_PLACEHOLDER
import com.tether.app.ui.draft.DraftComposerTags
import com.tether.app.ui.icons.TetherIcons
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.theme.LocalTetherTypography
import kotlin.math.floor

/*
 * The launcher's body: the options in their own scroll and, below them, the prompt box (spec §2, §7).
 * The prompt box is measured first at its natural height, the options get what is left, and the box takes
 * the rest, so the prompt and the footer are always on screen and, with the keyboard up, the options scroll
 * in what remains.
 */

/** Test tags of the launcher body. */
object LauncherBodyTags {
    const val Options = "launcher-options"
}

/** The prompt box's own chrome around its field: padding 12 + gap 8 + the 44dp attach row + padding 12. */
internal val PROMPT_CHROME = 76.dp

/** Lines the field shows empty (spec §7: 48dp at fontScale 1.0, honest at 1.3). */
internal const val PROMPT_MIN_LINES = 2

/** The field's text line height (16sp text on 24sp lines). */
internal val PROMPT_LINE_HEIGHT = 24.sp

/** The prompt box's height cap on a phone or with the keyboard up: 32% of what is above the keyboard. */
internal const val PROMPT_CAP_KEYBOARD = 0.32f

/** The expanded card's cap with the keyboard down: min(40% of the window, 352dp). */
internal const val PROMPT_CAP_EXPANDED = 0.40f
internal val PROMPT_CAP_EXPANDED_MAX = 352.dp

/**
 * The cap on the prompt box's height (spec §7): phone, or any window with the keyboard up,
 * floor(0.32 × (window height - keyboard)); the expanded card with the keyboard down, floor(min(0.40 × height, 352)).
 * Never below the box's own minimum ([PROMPT_CHROME] + [fieldMin]).
 */
internal fun promptBoxCap(windowHeight: Dp, keyboard: Dp, expanded: Boolean, fieldMin: Dp): Dp {
    val raw = if (expanded && keyboard <= 0.dp) minOf(windowHeight.value * PROMPT_CAP_EXPANDED, PROMPT_CAP_EXPANDED_MAX.value)
    else (windowHeight - keyboard).value * PROMPT_CAP_KEYBOARD
    return maxOf(floor(raw).dp, PROMPT_CHROME + fieldMin)
}

/** The prompt box in three parts the body lays out itself (a Measurable can be measured once): the field, the attach deck, the chrome. */
internal class LauncherPromptSlots(
    val field: @Composable () -> Unit,
    val deck: @Composable () -> Unit,
    /** The box itself: `graphite`, border, focus ring, and the tap target that focuses the field. Takes all the free room. */
    val chrome: @Composable () -> Unit,
)

/** The prompt box's padding on every side and the attach deck's height and its gap under the field. */
private val PROMPT_PAD = 12.dp
private val PROMPT_DECK_H = 44.dp
private val PROMPT_GAP = 8.dp

/** The fixed gap between the options' viewport and what is under it: with the 4dp ring room inside the scroll it makes the 12dp block gap (the Expanded card passes 12dp for its 16dp). */
internal val OPTIONS_GAP = 8.dp

/** "No limit" for the options in the one scroll: their own (idle) scroll refuses an infinite height. In pixels, far above any list. */
private const val OPTIONS_UNCUT_PX = 60_000

/**
 * Three slots: [options] in their own vertical scroll with the ring room inside (so a focus ring on the
 * last row is never cut by the scroll's edge), the one-line [status] lines pinned under the viewport (an
 * [OPTIONS_GAP] below it, so a cut list still shows a gap), and the optional [prompt] box under them. A null [prompt]
 * (handover) gives the options the whole body. The prompt's field and deck are measured once at their natural
 * size, the options get what is left, and the box (its chrome) then fills all the room the options leave.
 *
 * [oneScroll] (a low window, [prompt] set, the modifier fixing the height): the web's own body, the options at their full
 * height, the status lines and the prompt box in one scroll. The nodes stay the same, so a field keeps its focus.
 */
@Composable
internal fun LauncherBody(
    side: Dp,
    top: Dp,
    bottom: Dp,
    optionsGap: Dp = OPTIONS_GAP,
    modifier: Modifier = Modifier,
    prompt: LauncherPromptSlots?,
    status: (@Composable () -> Unit)? = null,
    oneScroll: Boolean = false,
    options: @Composable () -> Unit,
) {
    val whole = rememberScrollState()
    Layout(
        content = {
            Column(
                Modifier
                    .fillMaxWidth()
                    // The tag sits OUTSIDE the scroll so its bounds are the viewport the ring-room test measures against.
                    .testTag(LauncherBodyTags.Options)
                    .verticalScroll(rememberScrollState(), enabled = !oneScroll)
                    .padding(start = side, end = side, top = top, bottom = RING_ROOM),
            ) { options() }
            // Under the viewport, always in view: the web's order (the status lines sit directly above the prompt box).
            Column(Modifier.fillMaxWidth().padding(start = side, end = side)) { status?.invoke() }
            if (prompt != null) {
                Box { prompt.field() }
                Box { prompt.deck() }
                Box { prompt.chrome() }
            }
        },
        // The scroll lifts the maximum height and keeps the minimum (the viewport): the box still fills the room that is left.
        modifier = if (oneScroll) modifier.verticalScroll(whole) else modifier,
    ) { measurables, constraints ->
        val w = constraints.maxWidth
        val bounded = constraints.hasBoundedHeight
        val maxH = if (bounded) constraints.maxHeight else Constraints.Infinity
        val options = measurables[0]
        val statusM = measurables[1]
        val gapPx = optionsGap.roundToPx()
        if (measurables.size == 2) {
            val st = statusM.measure(Constraints(minWidth = w, maxWidth = w))
            val gapAbove = gapPx
            val o = options.measure(Constraints(minWidth = w, maxWidth = w, maxHeight = if (bounded) (maxH - st.height - gapAbove).coerceAtLeast(0) else maxH))
            val h = minOf(maxOf(o.height + gapAbove + st.height, constraints.minHeight), if (bounded) constraints.maxHeight else Int.MAX_VALUE)
            layout(w, h) {
                o.placeRelative(0, 0)
                st.placeRelative(0, o.height + gapAbove)
            }
        } else {
            val sidePx = side.roundToPx()
            val bottomPx = bottom.roundToPx()
            val pad = PROMPT_PAD.roundToPx()
            val gap = PROMPT_GAP.roundToPx()
            val deckH = PROMPT_DECK_H.roundToPx()
            val boxW = (w - 2 * sidePx).coerceAtLeast(0)
            val innerW = (boxW - 2 * pad).coerceAtLeast(0)
            val field = measurables[2].measure(Constraints(minWidth = innerW, maxWidth = innerW))
            val deck = measurables[3].measure(Constraints(minWidth = innerW, maxWidth = innerW, minHeight = deckH, maxHeight = deckH))
            val natural = 2 * pad + field.height + gap + deckH
            val st = statusM.measure(Constraints(minWidth = w, maxWidth = w))
            // The fixed gap sits under the viewport whatever follows (the status lines or the prompt box).
            val below = gapPx + st.height
            val room = if (bounded) (maxH - natural - bottomPx - below).coerceAtLeast(0) else OPTIONS_UNCUT_PX
            val o = options.measure(Constraints(minWidth = w, maxWidth = w, maxHeight = room))
            val top = o.height + below
            val total = minOf(maxOf(top + natural + bottomPx, constraints.minHeight), if (bounded) constraints.maxHeight else Int.MAX_VALUE)
            val boxH = maxOf(natural, total - top - bottomPx)
            val chrome = measurables[4].measure(Constraints.fixed(boxW, boxH))
            layout(w, top + boxH + bottomPx) {
                o.placeRelative(0, 0)
                st.placeRelative(0, o.height + gapPx)
                chrome.placeRelative(sidePx, top)
                field.placeRelative(sidePx + pad, top + pad)
                deck.placeRelative(sidePx + pad, top + boxH - pad - deckH)
            }
        }
    }
}

/**
 * The prompt box (spec §7): `graphite`, 1dp `lineStrong` (focus: `accent` and a 2dp ring), radius md, padding 12.
 * The field sits at the top: two lines when empty, growing with its text to [fieldMax], then scrolling inside;
 * the attach row sits at the bottom whatever the box's height, and a tap on the spare room focuses the field.
 * The keyboard model is [composerEnter]'s: a hardware Enter sends and Shift+Enter breaks the line; the soft
 * keyboard's return key is a newline.
 */
@Composable
internal fun rememberLauncherPrompt(
    draft: DraftComposerState,
    hint: String?,
    fieldMax: Dp,
    onText: (String) -> Unit,
    onSubmit: () -> Unit,
    onAttach: () -> Unit,
): LauncherPromptSlots {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val requester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    // The engine owns the text; the field keeps its own selection while the two agree.
    var field by remember { mutableStateOf(TextFieldValue(draft.text, TextRange(draft.text.length))) }
    if (field.text != draft.text) field = TextFieldValue(draft.text, TextRange(draft.text.length))
    // `.launcher-prompt-box`: `--r-md` (launcher-frame.css:159-166).
    val shape = RoundedCornerShape(t.css.rMd)
    val style = type.body.copy(fontSize = 16.sp, lineHeight = PROMPT_LINE_HEIGHT)
    return LauncherPromptSlots(
        field = {
            BasicTextField(
                value = field,
                onValueChange = { next ->
                    field = next
                    if (next.text != draft.text) onText(next.text)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = fieldMax)
                    .focusRequester(requester)
                    .composerKeys { event ->
                        when (composerEnter(event, field)) {
                            ComposerEnter.Submit -> {
                                onSubmit()
                                true
                            }
                            ComposerEnter.Newline -> {
                                field = field.insertNewline()
                                onText(field.text)
                                true
                            }
                            ComposerEnter.Swallow -> true
                            ComposerEnter.Ignore -> false
                        }
                    }
                    .semantics { contentDescription = DRAFT_INPUT_LABEL }
                    .testTag(DraftComposerTags.Input),
                textStyle = style.copy(color = t.ink),
                cursorBrush = SolidColor(t.accent),
                // A multi-line field's native return key (a newline); the Launch key beside it sends.
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Default),
                interactionSource = interaction,
                minLines = PROMPT_MIN_LINES,
                decorationBox = { inner ->
                    Box {
                        if (field.text.isEmpty()) Text(DRAFT_PLACEHOLDER, style = style, color = t.faint, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        inner()
                    }
                },
            )
        },
        deck = {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterStart) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(t.css.spaceSm)) {
                    // draft-composer.tsx:700-710 `.launcher-attach`: a labelled key (paperclip + "Attach file", 44dp tall), then the "Paste image" hint (0.8125rem, --ink-muted).
                    LauncherAttachKey(onAttach)
                    Text(tr("Paste image"), color = t.css.inkMuted, style = type.body.copy(fontSize = 13.sp), modifier = Modifier.testTag(DraftComposerTags.PasteHint))
                    // `.draft-message-hint` (clears its own semantics: it is a hint): only where a hardware keyboard is likely (Expanded).
                    if (hint != null) {
                        Text(
                            hint,
                            color = t.muted,
                            style = type.body.copy(fontSize = 10.88.sp),
                            modifier = Modifier.widthIn(min = 0.dp).clearAndSetSemantics { testTag = DraftComposerTags.Hint },
                        )
                    }
                }
            }
        },
        chrome = {
            Box(
                Modifier
                    .fillMaxSize()
                    .focusRing(focused, shape, t.accent)
                    .cssSurface(shape, t.graphite, CssBorder(1.dp, if (focused) t.accent else t.lineStrong), emptyList())
                    // The box's spare room is a target that focuses the field (a gesture sink: no semantics node of its own).
                    .pointerInput(Unit) {
                        detectTapGestures {
                            requester.requestFocus()
                            keyboard?.show()
                        }
                    }
                    .testTag(DraftComposerTags.PromptBox),
            )
        },
    )
}

/** A 1dp rule of [color] across the width (the header's and the footer's hairline). */
@Composable
internal fun LauncherHairline(color: androidx.compose.ui.graphics.Color, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(1.dp).background(color))
}

/**
 * `.launcher-attach` (app/launcher-frame.css:190-203): a 1px --border key on --bg-raised, radius sm, --ink-strong at 0.8125rem and
 * regular weight, paperclip 16 + "Attach file" 4dp apart, 0 / 8dp padding. The target stays 44dp tall.
 */
@Composable
internal fun LauncherAttachKey(onAttach: () -> Unit) {
    val t = com.tether.app.ui.theme.LocalTetherTokens.current
    val type = com.tether.app.ui.theme.LocalTetherTypography.current
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(t.radiusSm)
    androidx.compose.foundation.layout.Row(
        Modifier
            .defaultMinSize(minHeight = 44.dp)
            .clip(shape)
            .background(t.css.bgRaised)
            .border(1.dp, t.css.border, shape)
            .clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onAttach)
            .semantics { contentDescription = tr("Attach a file or image") }
            .padding(horizontal = t.css.spaceSm)
            .testTag(DraftComposerTags.Attach),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(t.css.spaceXs),
    ) {
        androidx.compose.material3.Icon(TetherIcons.Paperclip, contentDescription = null, tint = t.css.inkStrong, modifier = Modifier.size(16.dp))
        Text(tr("Attach file"), color = t.css.inkStrong, style = type.body.copy(fontSize = 13.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Normal), maxLines = 1, modifier = Modifier.testTag(DraftComposerTags.AttachLabel))
    }
}

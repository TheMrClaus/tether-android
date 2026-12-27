package com.tether.app.ui.chat

import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tether.app.client.ConsentGuard
import com.tether.app.protocol.serverSentence
import com.tether.app.protocol.i18n.tr
import com.tether.app.protocol.i18n.trn
import com.tether.app.protocol.model.AgentSession
import com.tether.app.protocol.tree.JsArr
import com.tether.app.protocol.tree.JsBool
import com.tether.app.protocol.tree.JsObj
import com.tether.app.protocol.tree.JsStr
import com.tether.app.ui.components.CssBorder
import com.tether.app.ui.components.KeyClasses
import com.tether.app.ui.components.TetherInputWell
import com.tether.app.ui.components.TetherKey
import com.tether.app.ui.components.TetherLayoutClass
import com.tether.app.ui.components.cssSurface
import com.tether.app.ui.components.currentLayoutClass
import com.tether.app.ui.icons.TetherIcons
import com.tether.app.ui.text.proseText
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.theme.LocalTetherTypography
import com.tether.app.ui.theme.TetherTypography
import kotlin.math.roundToInt

/*
 * v194 (tether tth-npv; chat-view.tsx "chat-extension-prompts", lib/session-requests.ts): the requests a Pi extension raises
 * between turns. No turn owns them; they sit in a strip above the composer while the session is idle or working, oldest first,
 * and close only on `session_request_closed`. Nothing is answered without a tap.
 */

internal val EXTENSION_PROMPT_LABEL: String get() = tr("Extension prompt, outside a turn")
internal val PREFILL_CUT_NOTE: String get() = tr("This text was cut to its first 8,000 characters. Sending returns the shortened text, not the original.")
internal val EXTENSION_UNANSWERED: String get() = tr("Answer the question, or choose Dismiss.")
val EXTENSION_PROMPT_CANCEL_LINE: String get() = tr("A waiting extension prompt will be cancelled.")

/** lib/session-requests.ts cancelsExtensionPrompt: restarting or ending this session would cancel an unanswered prompt. */
fun cancelsExtensionPrompt(session: AgentSession?): Boolean = session?.provider == "pi" && session.status == "waiting"

@Immutable
internal data class DialogPrompt(
    val slot: Int,
    val question: String,
    val header: String?,
    val options: List<QuestionOptionView>,
    val multiline: Boolean,
    val prefill: String,
    val prefillCut: Boolean,
)

/** One `pendingSessionRequests[requestId]`: an approval ([prompts] empty, [name]) or a question. */
@Immutable
internal data class SessionPromptView(
    val requestId: String,
    val contentFp: String,
    val request: JsObj,
    val approval: Boolean,
    val name: String,
    val message: String?,
    val prompts: List<DialogPrompt>,
)

private fun JsObj.text(key: String): String? = (this[key] as? JsStr)?.value

/** The open requests of [tree], oldest first. */
internal fun sessionPrompts(tree: JsObj?, sessionId: String): List<SessionPromptView> {
    val pending = tree?.get("pendingSessionRequests") as? JsObj ?: return emptyList()
    return pending.entries.mapNotNull { (id, value) ->
        val request = value as? JsObj ?: return@mapNotNull null
        val kind = request.text("kind")
        if (kind != "approval" && kind != "question") return@mapNotNull null
        val prompts = (request["questions"] as? JsArr)?.mapIndexedNotNull { slot, q ->
            val obj = q as? JsObj ?: return@mapIndexedNotNull null
            val question = obj.text("question") ?: return@mapIndexedNotNull null
            DialogPrompt(
                slot = slot,
                question = question,
                header = obj.text("header")?.takeIf { it.isNotEmpty() },
                options = (obj["options"] as? JsArr).orEmpty().mapNotNull { o ->
                    val label = (o as? JsObj)?.text("label") ?: return@mapNotNull null
                    QuestionOptionView(label, o.text("description")?.takeIf { it.isNotEmpty() })
                },
                multiline = obj["multiline"] === JsBool.TRUE,
                prefill = obj.text("prefill").orEmpty(),
                prefillCut = obj["prefillCut"] === JsBool.TRUE,
            )
        }.orEmpty()
        SessionPromptView(
            requestId = id,
            contentFp = ContentFingerprints.of(sessionId, ConsentGuard.SESSION_TURN, request),
            request = request,
            approval = kind == "approval",
            name = request.text("name")?.takeIf { it.isNotEmpty() } ?: tr("Extension prompt"),
            message = (request["input"] as? JsObj)?.text("message")?.takeIf { it.isNotEmpty() },
            prompts = prompts,
        )
    }
}

private fun JsArr?.orEmpty(): List<com.tether.app.protocol.tree.JsValue> = this ?: emptyList()

/** An answered dialog no turn owns, after turn [afterTurnId] (null: before the first turn). */
@Immutable
internal data class AnsweredSession(val afterTurnId: String?, val view: AnsweredView)

internal fun answeredSessionQuestions(tree: JsObj?): List<AnsweredSession> =
    (tree?.get("answeredSessionQuestions") as? JsArr).orEmpty().mapNotNull { value ->
        val entry = value as? JsObj ?: return@mapNotNull null
        AnsweredSession(entry.text("afterTurnId"), answeredView(entry).copy(answeredEmpty = true))
    }

/**
 * The strip: the label, then each open request's card. Capped at the web's share of the window (40dvh on a phone, 45 wider) and
 * scrolling; in a shorter region (the keyboard) it shrinks before the composer is pushed out. [focusRequestId] is a "Review
 * request" landing on one of these cards.
 */
@Composable
internal fun ExtensionPromptStrip(
    prompts: List<SessionPromptView>,
    consent: ConsentActions,
    focusRequestId: String?,
    onFocusShown: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (prompts.isEmpty()) return
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val phone = currentLayoutClass() == TetherLayoutClass.Phone
    val window = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() }
    val target = focusRequestId?.takeIf { id -> prompts.any { it.requestId == id } }
    val requester = remember(target) { FocusRequester() }
    val review = remember(target, requester) { target?.let { ReviewFocus(it, requester) } }
    val shown by rememberUpdatedState(onFocusShown)
    // tth-6oil: where the strip's visible box ends (root px), read at placement by each question card's actions row.
    val stripBottom = remember { mutableFloatStateOf(Float.MAX_VALUE) }
    LaunchedEffect(target) {
        if (target == null) return@LaunchedEffect
        repeat(5) {
            withFrameNanos { }
            if (runCatching { requester.requestFocus() }.getOrDefault(false)) {
                shown()
                return@LaunchedEffect
            }
        }
    }
    CompositionLocalProvider(LocalConsent provides consent) {
        ProvideReviewFocus(review) {
            Column(
                modifier
                    .heightIn(max = window * (if (phone) 0.40f else 0.45f))
                    .fillMaxWidth()
                    .onGloballyPositioned { stripBottom.floatValue = it.positionInRoot().y + it.size.height }
                    .verticalScroll(rememberScrollState())
                    .padding(start = t.css.spaceMd, end = t.css.spaceMd, top = t.css.spaceSm, bottom = t.css.spaceXs)
                    .testTag("extension-prompts"),
                verticalArrangement = Arrangement.spacedBy(t.css.spaceSm),
            ) {
                Text(
                    if (prompts.size > 1) extensionPromptsWaiting(prompts.size) else EXTENSION_PROMPT_LABEL,
                    style = TextStyle(fontFamily = type.body.fontFamily, fontSize = rem(0.75f), fontWeight = FontWeight(600)),
                    color = t.muted,
                    modifier = Modifier.semantics { heading(); liveRegion = LiveRegionMode.Polite },
                )
                prompts.forEach { prompt ->
                    androidx.compose.runtime.key(prompt.contentFp) {
                        if (prompt.approval) ExtensionApprovalCard(prompt) else ExtensionQuestionCard(prompt) { stripBottom.floatValue }
                    }
                }
            }
        }
    }
}

/**
 * How far up (px, 0 or negative) a question card's actions row is drawn so it stays inside the strip: by what its bottom
 * overflows [stripBottom], but not above the card's own top.
 */
internal fun stickyShift(stripBottom: Float, top: Float, height: Int, cardTop: Float): Int =
    (stripBottom - (top + height)).coerceAtMost(0f).coerceAtLeast(minOf(cardTop - top, 0f)).roundToInt()

private fun rem(r: Float): TextUnit = (r * TetherTypography.SP_PER_REM).sp

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ExtensionApprovalCard(prompt: SessionPromptView) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val consent = LocalConsent.current
    val fp = remember(prompt.request, consent.origin) { wireFingerprint(consent.origin, ConsentGuard.SESSION_TURN, prompt.request) }
    // No latch of its own: the client's ledger claims before the call returns (a second tap is AlreadyDecided, nothing sent), and
    // releases the claim when the server refuses, which opens the card again.
    val sent = consent.isDecided(prompt.requestId, fp)
    val armed = !sent && consent.lock == null
    var blockedByOverlay by remember(prompt.contentFp) { mutableStateOf(false) }
    val blocked = { blockedByOverlay = true }
    val ring = remember { ReviewRing() }
    CardSegment(
        top = true, bottom = true, ring = ring,
        modifier = Modifier.reviewFocusTarget(prompt.requestId, ring).semantics { paneTitle = tr("A Pi extension is asking for approval") }.testTag("extension-approval"),
    ) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(t.css.spaceSm)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(t.css.spaceSm)) {
                Icon(TetherIcons.TriangleAlert, contentDescription = null, tint = t.attentionInk, modifier = Modifier.size(15.dp))
                Text(tr("Approval needed"), style = TextStyle(fontFamily = type.body.fontFamily, fontSize = rem(0.98f), fontWeight = FontWeight(700)), color = t.white)
            }
            Text(proseText(serverSentence(prompt.name)), style = TextStyle(fontFamily = type.body.fontFamily, fontSize = rem(0.85f)), color = t.ink)
            prompt.message?.let { Text(proseText(it), style = TextStyle(fontFamily = type.body.fontFamily, fontSize = rem(0.8f)), color = t.muted) }
            when {
                consent.lock != null && !sent -> StatusLine(consent.lock.copy, t.muted, "consent-lock")
                blockedByOverlay && !sent -> StatusLine(OVERLAY_COPY, t.ink, "consent-overlay")
                sent && consent.isUnconfirmed(prompt.requestId, fp) -> StatusLine(UNCONFIRMED_COPY, t.muted, "consent-unconfirmed")
                sent -> StatusLine(tr("Decision sent. Waiting for the agent."), t.muted, "consent-sent")
            }
            val keys: @Composable () -> Unit = {
                TetherKey(
                    onClick = { if (armed) consent.onApproval(prompt.requestId, fp, null, "allow", null) },
                    classes = KeyClasses.ApprovalAllow,
                    label = tr("Allow once"),
                    icon = TetherIcons.Check,
                    enabled = armed,
                    minHeight = 48.dp,
                    modifier = Modifier.refuseObscuredTouches(blocked).clearsReviewRing().testTag("extension-allow"),
                )
                TetherKey(
                    onClick = { if (armed) consent.onApproval(prompt.requestId, fp, null, "deny", null) },
                    classes = KeyClasses.ApprovalDeny,
                    label = tr("Deny"),
                    icon = TetherIcons.Ban,
                    enabled = armed,
                    minHeight = 48.dp,
                    modifier = Modifier.refuseObscuredTouches(blocked).clearsReviewRing().testTag("extension-deny"),
                )
            }
            // The web's `flex: 1 1 auto`: on a phone the two keys share the row's width, as the turn's approval card does.
            val row = Modifier.fillMaxWidth()
            if (currentLayoutClass() == TetherLayoutClass.Phone) {
                GrowRow(t.css.spaceSm, row, keys)
            } else {
                FlowRow(row, horizontalArrangement = Arrangement.spacedBy(t.css.spaceSm), verticalArrangement = Arrangement.spacedBy(t.css.spaceSm)) { keys() }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ExtensionQuestionCard(prompt: SessionPromptView, stripBottom: () -> Float) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val consent = LocalConsent.current
    val store = rememberCardStates()
    val cfp = prompt.contentFp
    val id = prompt.requestId
    val fp = remember(prompt.request, consent.origin) { wireFingerprint(consent.origin, ConsentGuard.SESSION_TURN, prompt.request) }
    val sent = consent.isDecided(id, fp)
    val armed = !sent && consent.lock == null
    val sel = store.question(cfp)
    var blockedByOverlay by remember(cfp) { mutableStateOf(false) }
    val blocked = { blockedByOverlay = true }
    val ring = remember { ReviewRing() }
    var cardTop by remember { mutableFloatStateOf(0f) }
    var actionsTop by remember { mutableFloatStateOf(0f) }
    var actionsHeight by remember { mutableIntStateOf(0) }
    val slots = remember(prompt.request) { ConsentGuard.questionSlots(prompt.request) }
    fun textKey(slot: Int) = "$cfp/$slot"
    fun typed(p: DialogPrompt): String = store.dialogText(textKey(p.slot)) ?: p.prefill
    // A list dialog needs one listed option; a text dialog is settled even when empty (plain pi returns "").
    fun settled(p: DialogPrompt): Boolean = p.options.isEmpty() || !store.question(cfp).picks[slots.slotOf[p.slot]].isNullOrEmpty()

    fun submit() {
        if (!armed || consent.isDecided(id, fp)) return
        store.setQuestion(cfp, store.question(cfp).copy(attempted = true))
        if (!prompt.prompts.all(::settled)) return
        val picks = prompt.prompts.distinctBy { slots.slotOf[it.slot] }.map { p ->
            val slot = slots.slotOf[p.slot]
            if (p.options.isEmpty()) ConsentGuard.QuestionPick(slot, emptyList(), typed(p))
            else ConsentGuard.QuestionPick(slot, store.question(cfp).picks[slot].orEmpty(), "")
        }
        consent.onAnswer(id, fp, picks, emptySet())
    }

    // Dismiss cancels the whole dialog and marks nothing: one that was not sent, or was refused, keeps the text and both keys.
    fun dismiss() {
        if (armed) consent.onAnswer(id, fp, emptyList(), setOf(0))
    }

    CompositionLocalProvider(LocalReviewRing provides ring) {
        Column(
            Modifier
                .reviewFocusTarget(id, ring)
                .fillMaxWidth()
                .onGloballyPositioned { cardTop = it.positionInRoot().y }
                .cssSurface(RoundedCornerShape(t.css.rMd), background = t.css.bgPanel, border = CssBorder(1.dp, t.css.border), shadows = emptyList())
                .padding(20.dp)
                .semantics { paneTitle = tr("A Pi extension is asking a question") }
                .testTag("extension-question"),
            verticalArrangement = Arrangement.spacedBy(t.css.spaceSm),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(t.css.spaceSm)) {
                Icon(TetherIcons.CircleHelp, contentDescription = null, tint = t.muted, modifier = Modifier.size(15.dp))
                Text(tr("The extension needs your input"), style = TextStyle(fontFamily = type.body.fontFamily, fontSize = rem(0.92f), fontWeight = FontWeight(700)), color = t.white)
            }
            prompt.prompts.forEach { p ->
                p.header?.let { Text(proseText(it.uppercase()), style = TextStyle(fontFamily = type.body.fontFamily, fontSize = rem(0.72f)), color = t.muted) }
                Text(proseText(p.question), style = TextStyle(fontFamily = type.body.fontFamily, fontSize = rem(0.9f)), color = t.ink)
                val slot = slots.slotOf[p.slot]
                p.options.forEach { option ->
                    val at = slots.labels[slot].orEmpty().indexOf(option.label)
                    QuestionOption(
                        option = option,
                        active = at in sel.picks[slot].orEmpty(),
                        multi = false,
                        enabled = armed,
                        onToggle = { store.setQuestion(cfp, store.question(cfp).let { it.copy(picks = it.picks + (slot to listOf(at))) }) },
                        onBlocked = blocked,
                    )
                }
                if (p.options.isEmpty()) {
                    TetherInputWell(
                        value = typed(p),
                        onValueChange = { text -> store.setDialogText(textKey(p.slot), if (p.multiline) text else text.replace("\r", "").replace("\n", "")) },
                        modifier = Modifier.fillMaxWidth().testTag("extension-text"),
                        placeholder = if (p.multiline) "" else tr("Type your answer…"),
                        singleLine = !p.multiline,
                        enabled = armed,
                        keyboardOptions = if (p.multiline) KeyboardOptions.Default else KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = if (p.multiline) KeyboardActions.Default else KeyboardActions(onSend = { submit() }),
                        radius = t.css.rMd, // `.chat-question-other`, as the question card's own field
                    )
                }
                if (p.prefillCut) Text(PREFILL_CUT_NOTE, style = TextStyle(fontFamily = type.body.fontFamily, fontSize = rem(0.74f)), color = t.muted)
            }
            when {
                consent.lock != null && !sent -> StatusLine(consent.lock.copy, t.ink, "consent-lock")
                blockedByOverlay && !sent -> StatusLine(OVERLAY_COPY, t.ink, "consent-overlay")
                sent && consent.isUnconfirmed(id, fp) -> StatusLine(UNCONFIRMED_COPY, t.muted, "consent-unconfirmed")
                sent -> StatusLine(tr("Answer sent. Waiting for the agent."), t.muted, "consent-sent")
                sel.attempted && !prompt.prompts.all(::settled) -> StatusLine(EXTENSION_UNANSWERED, t.ink, "question-validation")
            }
            Box(
                Modifier.fillMaxWidth().onGloballyPositioned {
                    actionsTop = it.positionInRoot().y
                    actionsHeight = it.size.height
                },
            ) {
                FlowRow(
                    // tth-6oil (`position: sticky; bottom: 0`): on a card taller than the strip the row is drawn at the strip's
                    // bottom edge, on the card's own background, never above the card's top; else it rests in place.
                    Modifier
                        .fillMaxWidth()
                        .offset { IntOffset(0, stickyShift(stripBottom(), actionsTop, actionsHeight, cardTop)) }
                        .background(t.css.bgPanel)
                        // Drawn over the options: a tap on its empty part stops here, as on the web's sticky div.
                        .pointerInput(Unit) { detectTapGestures { } }
                        .padding(vertical = t.css.spaceXs)
                        .testTag("extension-actions"),
                    horizontalArrangement = Arrangement.spacedBy(t.css.spaceSm, Alignment.End),
                    verticalArrangement = Arrangement.spacedBy(t.css.spaceSm),
                ) {
                    TetherKey(
                        onClick = ::dismiss,
                        classes = KeyClasses.ButtonSecondary,
                        label = tr("Dismiss"),
                        enabled = armed,
                        minHeight = 44.dp,
                        modifier = Modifier.refuseObscuredTouches(blocked).clearsReviewRing().testTag("extension-dismiss"),
                    )
                    TetherKey(
                        onClick = ::submit,
                        classes = KeyClasses.ButtonPrimary,
                        label = if (sent) tr("Answer sent") else tr("Submit answer"),
                        icon = TetherIcons.Check,
                        enabled = armed,
                        minHeight = 44.dp,
                        modifier = Modifier.refuseObscuredTouches(blocked).clearsReviewRing().testTag("extension-submit"),
                    )
                }
            }
        }
    }
}

/** The strip's header when more than one extension prompt waits. */
internal fun extensionPromptsWaiting(count: Int): String =
    trn(count, "{label} · {n} waiting", "{label} · {n} waiting", "label" to EXTENSION_PROMPT_LABEL)

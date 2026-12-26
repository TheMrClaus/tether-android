package com.tether.app.ui.chat

import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import com.tether.app.client.ConsentGuard
import com.tether.app.client.ConsentResult
import com.tether.app.client.consentKey
import com.tether.app.protocol.reduce.ev
import com.tether.app.protocol.reduce.evNullTurn
import com.tether.app.protocol.tree.JsObj
import com.tether.app.ui.theme.TetherSkin
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

internal fun stubConsent(
    decided: Set<String> = emptySet(),
    approvals: MutableList<Pair<String, String?>> = mutableListOf(),
    answers: MutableList<Triple<String, List<ConsentGuard.QuestionPick>, Set<Int>>> = mutableListOf(),
) = ConsentActions(
    sessionId = "s1", origin = "https://tether.test", lock = null, decided = decided, questionUnavailable = null,
    onApproval = { id, _, _, decision, _ -> approvals.add(id to decision); ConsentResult.Sent },
    onAnswer = { id, _, picks, skipped -> answers.add(Triple(id, picks, skipped)); ConsentResult.Sent },
    onOpenRun = {},
)

/** v194: the "Extension prompt, outside a turn" cards: what each control sends. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class ExtensionPromptStripTest {
    @get:Rule val rule = createComposeRule()

    private val approvals = mutableListOf<Pair<String, String?>>()
    private val answers = mutableListOf<Triple<String, List<ConsentGuard.QuestionPick>, Set<Int>>>()

    private fun show(tree: JsObj, decided: Set<String> = emptySet()) {
        val consent = stubConsent(decided, approvals, answers)
        rule.setContent { ChatHost(TetherSkin.Studio) { ExtensionPromptStrip(sessionPrompts(tree, "s1"), consent, null, {}) } }
        rule.waitForIdle()
    }

    private fun press(tag: String) {
        rule.onNodeWithTag(tag).performScrollTo().performClick()
        rule.waitForIdle()
    }

    /** tth-6oil (the web's extension-prompt.spec `submitInView`): unscrolled, a card taller than the strip still shows its keys. */
    @Test @Config(qualifiers = "w390dp-h500dp-420dpi") fun aQuestionTallerThanTheStripKeepsItsKeysInView() {
        show(ExtensionPromptFixtures.tree(ExtensionPromptFixtures.longList))
        fun bounds(tag: String) = rule.onNodeWithTag(tag).fetchSemanticsNode().let { androidx.compose.ui.geometry.Rect(it.positionInRoot, androidx.compose.ui.geometry.Size(it.size.width.toFloat(), it.size.height.toFloat())) }
        val strip = rule.onNodeWithTag("extension-prompts").fetchSemanticsNode().boundsInRoot // the visible box
        assertTrue("the card ${bounds("extension-question")} is taller than the strip $strip", bounds("extension-question").height > strip.height)
        for (tag in listOf("extension-submit", "extension-dismiss")) {
            val key = bounds(tag)
            assertTrue("$tag $key is inside the strip $strip", key.top >= strip.top - 0.5f && key.bottom <= strip.bottom + 0.5f)
        }
        rule.onNodeWithTag("extension-dismiss").performClick()
        rule.waitForIdle()
        assertEquals("the tap lands on the key drawn there", setOf(0), answers.single().third)
    }

    /** Review 2: the row is drawn over the options; its empty part takes the tap, so no hidden answer is picked. */
    @Test @Config(qualifiers = "w390dp-h500dp-420dpi") fun aTapOnTheEmptyPartOfTheKeysRowPicksNothing() {
        show(ExtensionPromptFixtures.tree(ExtensionPromptFixtures.longList))
        val row = rule.onNodeWithTag("extension-actions")
        val height = row.fetchSemanticsNode().size.height
        for (y in 1 until height step 8) row.performTouchInput { click(androidx.compose.ui.geometry.Offset(2f, y.toFloat())) }
        rule.waitForIdle()
        rule.onNodeWithTag("extension-submit").performClick()
        rule.waitForIdle()
        assertTrue("nothing was picked, so nothing is sent: $answers", answers.isEmpty())
    }

    @Test fun theActionsRowRisesByItsOverflowAndStopsAtTheCardTop() {
        assertEquals(0, stickyShift(stripBottom = 500f, top = 300f, height = 100, cardTop = 100f))
        assertEquals(-150, stickyShift(stripBottom = 250f, top = 300f, height = 100, cardTop = 100f))
        assertEquals(-200, stickyShift(stripBottom = 50f, top = 300f, height = 100, cardTop = 100f))
    }

    /** tth-6oil part 2 (the web's extension-prompt.spec: three lines or more): the record reads a multi-line answer as sent. */
    @Test fun theAnsweredRecordKeepsTheAnswersLineBreaks() {
        val view = AnsweredView("x-text", "", listOf(AnsweredItemView(null, "Edit the commit message", "chore: tidy up\n\nmove the fixtures")), null)
        rule.setContent { ChatHost(TetherSkin.Studio) { AnsweredQuestionCard(view) } }
        rule.waitForIdle()
        val layouts = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
        rule.onNodeWithText("chore: tidy up", substring = true)
            .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult) { it(layouts) }
        assertEquals(3, layouts.single().lineCount)
    }

    @Test fun denyAnswersTheApprovalAndTwoPromptsAreCounted() {
        show(ExtensionPromptFixtures.tree(ExtensionPromptFixtures.approval, ExtensionPromptFixtures.list))
        rule.onNodeWithText("Extension prompt, outside a turn · 2 waiting").assertExists()
        press("extension-deny")
        assertEquals(listOf<Pair<String, String?>>("x-ok" to "deny"), approvals.toList())
    }

    @Test @Config(qualifiers = "w390dp-h844dp-420dpi") fun onAPhoneTheTwoApprovalKeysFillTheRow() {
        show(ExtensionPromptFixtures.tree(ExtensionPromptFixtures.approval))
        fun bounds(tag: String) = rule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
        val card = bounds("extension-approval")
        val allow = bounds("extension-allow")
        val deny = bounds("extension-deny")
        assertEquals("one line", allow.top, deny.top, 0.5f)
        assertTrue("the keys $allow and $deny span the card $card", deny.right - allow.left >= card.width * 0.85f)
    }

    @Test fun endingAPiSessionWithAPromptSaysItWillBeCancelled() {
        rule.setContent { ChatHost(TetherSkin.Studio) { EndSessionDialog("demo", identity = "s1", endable = true, onConfirm = {}, onCancel = {}, extensionPrompt = true) } }
        rule.waitForIdle()
        rule.onNodeWithText(EXTENSION_PROMPT_CANCEL_LINE).assertExists()
    }

    @Test fun aListDialogNeedsAPickThenSendsItsIndex() {
        show(ExtensionPromptFixtures.tree(ExtensionPromptFixtures.list))
        press("extension-submit")
        assertEquals(0, answers.size)
        rule.onNodeWithText(EXTENSION_UNANSWERED).assertExists()
        rule.onNodeWithText("release/1.7").performScrollTo().performClick()
        press("extension-submit")
        assertEquals(listOf(ConsentGuard.QuestionPick(0, listOf(1), "")), answers.single().second)
    }

    @Test fun anEditorSendsThePrefillUntrimmedAndSaysItWasCut() {
        show(ExtensionPromptFixtures.tree(ExtensionPromptFixtures.editor))
        rule.onNodeWithText(PREFILL_CUT_NOTE).assertExists()
        press("extension-submit")
        assertEquals("  Keep the parser entry point\n\nMove the fixtures. ", answers.single().second.single().other)
    }

    @Test fun aClearedEditorSendsAnEmptyAnswer() {
        show(ExtensionPromptFixtures.tree(ExtensionPromptFixtures.editor))
        rule.onNodeWithTag("extension-text", useUnmergedTree = false).performScrollTo()
        rule.onNodeWithText("Keep the parser entry point", substring = true).performTextClearance()
        press("extension-submit")
        assertEquals("", answers.single().second.single().other)
    }

    @Test fun dismissSendsNoAnswer() {
        show(ExtensionPromptFixtures.tree(ExtensionPromptFixtures.editor))
        press("extension-dismiss")
        assertEquals(setOf(0), answers.single().third)
    }

    @Test fun aDecidedRequestKeepsNoLiveKey() {
        val tree = ExtensionPromptFixtures.tree(ExtensionPromptFixtures.approval)
        val request = sessionPrompts(tree, "s1").single().request
        val fp = ConsentGuard.fingerprint("https://tether.test", ConsentGuard.SESSION_TURN, request)
        show(tree, decided = setOf(consentKey("s1", "x-ok", fp)))
        rule.onNodeWithTag("extension-allow").assertIsNotEnabled()
    }

    @Test fun anEmptyAnswerReadsEmptyAfterItsTurnAndAClosedPromptLeaves() {
        val f = ChatFixtures.fold(
            ExtensionPromptFixtures.editor,
            evNullTurn("session_request_closed", seq = 4, ts = 4) { put("requestId", "x-text"); put("outcome", "answered") },
            evNullTurn("session_question_answered", seq = 5, ts = 5) {
                put("requestId", "x-text")
                put("items", kotlinx.serialization.json.buildJsonArray { add(kotlinx.serialization.json.buildJsonObject { put("question", "Edit the commit message"); put("answer", "") }) })
            },
        )
        assertEquals(0, sessionPrompts(f.tree, "s1").size)
        val record = buildChatItems(f.projection, f.tree, showThinking = false, zone = ChatFixtures.zone).filterIsInstance<ChatItem.Answered>().single()
        assertEquals("(empty)", record.answered.emptyText)
        assertEquals(true, chatHasHistory(f.projection, f.tree))
    }

    @Test fun anEmptyAnswerSitsBetweenTheTurnItFollowedAndTheNextOne() {
        val f = ChatFixtures.fold(
            ev("turn_started", "t1") { put("idempotencyKey", "k1") },
            ev("user_message_accepted", "t1") { put("text", "First") },
            ev("turn_end", "t1") { put("outcome", "ok") },
            ExtensionPromptFixtures.editor,
            evNullTurn("session_request_closed", seq = 4, ts = 4) { put("requestId", "x-text"); put("outcome", "answered") },
            evNullTurn("session_question_answered", seq = 5, ts = 5) {
                put("requestId", "x-text")
                put("items", kotlinx.serialization.json.buildJsonArray { add(kotlinx.serialization.json.buildJsonObject { put("question", "Edit the commit message"); put("answer", "") }) })
            },
            ev("turn_started", "t2") { put("idempotencyKey", "k2") },
            ev("user_message_accepted", "t2") { put("text", "Second") },
        )
        val items = buildChatItems(f.projection, f.tree, showThinking = false, zone = ChatFixtures.zone)
        val at = items.indexOfFirst { it is ChatItem.Answered }
        val before = items.indexOfLast { it.key.startsWith("t1/") }
        val after = items.indexOfFirst { it.key.startsWith("t2/") }
        assertTrue("t1 ends at $before, the answer is at $at, t2 starts at $after: ${items.map { it.key }}", before >= 0 && before < at && at < after)
    }
}

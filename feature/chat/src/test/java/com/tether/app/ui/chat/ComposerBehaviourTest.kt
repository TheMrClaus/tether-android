package com.tether.app.ui.chat

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.withKeyDown
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.tether.app.protocol.model.QueuedMessage
import com.tether.app.protocol.model.SessionProjection
import com.tether.app.ui.theme.TetherSkin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * T7.1 behaviour of the composer, against tether components/chat-view.tsx: Enter sends and
 * Shift+Enter breaks the line (:3244-3247), never mid-IME-composition; the soft keyboard's Send
 * action sends; an idle session sends and a busy one goes the queue path with the busy
 * placeholder; the phone hides an empty Queue key; a send clears the draft (and the stored copy
 * through onDraftChange). The queue rows (:1402-1489): Enter or leaving the field commits, a
 * blank row is removed, Escape restores the server text, the remove key, "Interrupt and send" only on
 * a next-call row, and the row follows the server's text while it is not being edited.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class ComposerBehaviourTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val sends = mutableListOf<String>()
    private val edits = mutableListOf<Pair<String, String>>()
    private val removes = mutableListOf<String>()
    private val drafts = mutableListOf<String>()
    /** T6.7: the turn each Interrupt tap was drawn for. */
    private val interrupts = mutableListOf<String>()
    private var projection by mutableStateOf<SessionProjection?>(null)

    private fun show(fixture: ChatFixtures.Folded, initialDraft: String = "", accept: Boolean = true) {
        projection = fixture.projection
        rule.setContent {
            ComposerHost(TetherSkin.StudioDark) {
                Composer(
                    session = ComposerFixtures.session,
                    projection = projection,
                    controls = null,
                    serverNow = { ComposerFixtures.BUSY_NOW },
                    onSend = { text, _ ->
                        sends += text
                        accept
                    },
                    onInterrupt = { turnId -> interrupts += turnId; com.tether.app.client.InterruptResult.Sent },
                    onQueueEdit = { id, text -> edits += id to text },
                    onQueueRemove = { removes += it },
                    onRequestControls = {},
                    liveness = ComposerLiveness.Live,
                    initialDraft = initialDraft,
                    onDraftChange = { drafts += it },
                )
            }
        }
        rule.waitForIdle()
    }

    private fun input() = rule.onNodeWithContentDescription("Message the agent")

    private fun inputText(): String =
        input().fetchSemanticsNode().config.getOrNull(SemanticsProperties.EditableText)?.text.orEmpty()

    @Test
    fun hardwareEnterSendsTheTextWithoutItsTrailingSpaceAndClearsTheDraft() {
        show(ComposerFixtures.idle)
        input().performTextInput("  hello there  ")
        input().performKeyInput { pressKey(Key.Enter) }
        rule.waitForIdle()
        assertEquals(listOf("  hello there"), sends)
        assertEquals("", inputText())
        assertEquals("the stored draft is removed", "", drafts.last())
    }

    @Test
    fun shiftEnterBreaksTheLineAndDoesNotSend() {
        show(ComposerFixtures.idle)
        input().performTextInput("first line")
        input().performKeyInput { withKeyDown(Key.ShiftLeft) { pressKey(Key.Enter) } }
        input().performTextInput("second line")
        rule.waitForIdle()
        assertEquals(emptyList<String>(), sends)
        assertEquals("first line\nsecond line", inputText())
        input().performKeyInput { pressKey(Key.Enter) }
        rule.waitForIdle()
        assertEquals(listOf("first line\nsecond line"), sends)
    }

    @Test
    fun theSoftKeyboardEnterIsANewlineAndTheSendKeySends() {
        show(ComposerFixtures.idle)
        input().performTextInput("from the soft keyboard")
        // ta-y3dw: the field is multi-line with the default IME action: Gboard's return key is a newline, never Send.
        val action = input().fetchSemanticsNode().config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.ImeAction)
        assertEquals(androidx.compose.ui.text.input.ImeAction.Default, action)
        rule.onNodeWithContentDescription("Send message").performClick()
        rule.waitForIdle()
        assertEquals(listOf("from the soft keyboard"), sends)
        assertEquals("", inputText())
    }

    @Test
    fun theKeyboardModelNewlineSendsAndHeldEnter() {
        val soft = KeyEvent(android.view.KeyEvent(0, 0, android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_ENTER, 0, 0, 0, 0, android.view.KeyEvent.FLAG_SOFT_KEYBOARD))
        val held = KeyEvent(android.view.KeyEvent(0, 0, android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_ENTER, 1))
        val shifted = KeyEvent(android.view.KeyEvent(0, 0, android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_ENTER, 0, android.view.KeyEvent.META_SHIFT_ON))
        val plain = KeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_ENTER))
        val v = TextFieldValue("abcd", TextRange(1, 3))
        assertEquals(ComposerEnter.Newline, composerEnter(soft, v))
        assertEquals(ComposerEnter.Newline, composerEnter(shifted, v))
        assertEquals(ComposerEnter.Swallow, composerEnter(held, v))
        assertEquals(ComposerEnter.Submit, composerEnter(plain, v))
        assertEquals(ComposerEnter.Ignore, composerEnter(soft, v.copy(composition = TextRange(0, 2))))
        // the selection is replaced and the caret lands after the break
        val next = v.insertNewline()
        assertEquals("a\nd", next.text)
        assertEquals(TextRange(2), next.selection)
    }

    @Test
    fun anEmptyOrBlankDraftSendsNothing() {
        show(ComposerFixtures.idle)
        rule.onNodeWithContentDescription("Send message").assertIsNotEnabled()
        input().performTextInput("   ")
        input().performKeyInput { pressKey(Key.Enter) }
        rule.waitForIdle()
        assertEquals(emptyList<String>(), sends)
        rule.onNodeWithContentDescription("Send message").assertIsNotEnabled()
    }

    /** A refused send (§5.6 rollback, e.g. attachments while disconnected) keeps the draft. */
    @Test
    fun aRefusedSendKeepsTheDraft() {
        show(ComposerFixtures.idle, accept = false)
        input().performTextInput("keep me")
        input().performKeyInput { pressKey(Key.Enter) }
        rule.waitForIdle()
        assertEquals(listOf("keep me"), sends)
        assertEquals("keep me", inputText())
    }

    @Test
    fun whileBusyTheComposerQueuesAndSaysSo() {
        show(ComposerFixtures.busy)
        rule.onNodeWithText(PLACEHOLDER_BUSY).assertExists()
        // Phone: an empty Queue key is hidden (globals.css:11944), Interrupt stays.
        rule.onAllNodesWithContentDescription("Queue message").assertCountEquals(0)
        // T6.7: bound to the turn it is drawn for; ta-coik.13: the first tap interrupts.
        rule.onNodeWithContentDescription("Stop the current turn").performClick()
        assertEquals(listOf("t1"), interrupts)
        input().performTextInput("after this turn")
        rule.onNodeWithContentDescription("Queue message").assertIsEnabled()
        input().performKeyInput { pressKey(Key.Enter) }
        rule.waitForIdle()
        assertEquals(listOf("after this turn"), sends)
        assertEquals("", inputText())
    }

    @Test
    fun theDraftIsWhatTheComposerOpensOn() {
        show(ComposerFixtures.idle, initialDraft = "half a thought")
        assertEquals("half a thought", inputText())
        input().performTextInput(" more")
        rule.waitForIdle()
        assertEquals("half a thought more", drafts.last())
    }

    /** The browser reports a keystroke that belongs to an IME composition as "Process", not Enter. */
    @Test
    fun enterNeverSubmitsMidComposition() {
        val down = KeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_ENTER))
        val up = KeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_UP, android.view.KeyEvent.KEYCODE_ENTER))
        val shifted = KeyEvent(
            android.view.KeyEvent(0, 0, android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_ENTER, 0, android.view.KeyEvent.META_SHIFT_ON),
        )
        val numpad = KeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_NUMPAD_ENTER))
        val plain = TextFieldValue("ni", TextRange(2))
        val composing = TextFieldValue("ni", TextRange(2), composition = TextRange(0, 2))
        assertTrue(isSubmitKey(down, plain))
        assertTrue(isSubmitKey(numpad, plain))
        assertFalse(isSubmitKey(up, plain))
        assertFalse(isSubmitKey(shifted, plain))
        assertFalse(isSubmitKey(down, composing))
    }

    // ── queue rows ───────────────────────────────────────────────────────────────────────────

    private fun queueRows() = rule.onAllNodesWithContentDescription("Edit queued message")

    @Test
    fun enterCommitsAnEditWithoutItsTrailingSpaceOnce() {
        show(ComposerFixtures.queued)
        rule.openRowSheet(0) // D-GH-8 (tth-5u90): the edit field lives in the row's sheet
        queueRows().onFirst().requestFocus()
        queueRows().onFirst().performTextReplacement("  Then fix only the snapshot test.  ")
        queueRows().onFirst().performKeyInput { pressKey(Key.Enter) }
        rule.waitForIdle()
        assertEquals(listOf("parity-queue-1" to "  Then fix only the snapshot test."), edits)
        assertEquals(emptyList<String>(), removes)
        assertEquals("the main composer never sent it", emptyList<String>(), sends)
    }

    @Test
    fun closingTheSheetCommitsAndAnUnchangedRowSendsNothing() {
        // D-GH-8 (tth-5u90): was "leaving the field"; closing the row's sheet is the commit now.
        show(ComposerFixtures.queued)
        rule.openRowSheet(0)
        rule.onNodeWithContentDescription("Close").performClick() // close without a change
        rule.waitForIdle()
        assertEquals(emptyList<Pair<String, String>>(), edits)
        rule.openRowSheet(1)
        queueRows().onFirst().performTextReplacement("Also bump the changelog and the version.")
        rule.onNodeWithContentDescription("Close").performClick()
        rule.waitForIdle()
        assertEquals(listOf("parity-queue-2" to "Also bump the changelog and the version."), edits)
    }

    @Test
    fun blankingARowRemovesIt() {
        show(ComposerFixtures.queued)
        rule.openRowSheet(0)
        queueRows().onFirst().requestFocus()
        queueRows().onFirst().performTextReplacement("   ")
        queueRows().onFirst().performKeyInput { pressKey(Key.Enter) }
        rule.waitForIdle()
        assertEquals(listOf("parity-queue-1"), removes)
        assertEquals(emptyList<Pair<String, String>>(), edits)
    }

    @Test
    fun escapeRestoresTheServerTextWithoutSaving() {
        show(ComposerFixtures.queued)
        rule.openRowSheet(0)
        queueRows().onFirst().requestFocus()
        queueRows().onFirst().performTextReplacement("something else")
        queueRows().onFirst().performKeyInput { pressKey(Key.Escape) }
        rule.waitForIdle()
        assertEquals(emptyList<Pair<String, String>>(), edits)
        queueRows().onFirst().assertTextContains("Then fix the snapshot test and rerun only that suite.")
    }

    @Test
    @org.robolectric.annotation.Config(qualifiers = "w840dp-h915dp-420dpi") // the row button is on the row from the Medium class (sheet-only on a phone)
    fun theRemoveKeyAndInterruptNow() {
        show(ComposerFixtures.queued)
        // Both rows say when they send (V4; the second is a legacy next-call row and reads the same), and only the FIRST
        // row (the next to deliver) offers "Interrupt and send", which always asks first.
        rule.onAllNodes(hasWait("Queued on the server · sends when this turn ends")).assertCountEquals(2)
        val interruptAndSend = "Interrupt and send — stops the current turn, then sends this message"
        rule.onAllNodesWithContentDescription(interruptAndSend).assertCountEquals(1)
        rule.onNodeWithContentDescription(interruptAndSend).performClick()
        rule.waitForIdle()
        assertEquals(emptyList<String>(), interrupts)
        rule.onNodeWithTag(QUEUE_INTERRUPT_COMMIT_TAG).performClick()
        assertEquals(listOf("t1"), interrupts)
        rule.onAllNodesWithContentDescription("Remove queued message").onLast().performClick()
        assertEquals(listOf("parity-queue-2"), removes)
        rule.onNodeWithContentDescription("Message queue, 2 messages").assertExists()
    }

    /**
     * T15.6 (v133): the composer lists only the operator's own drafts, as chat-view.tsx:1914
     * operatorQueuedMessages — an origin-less (legacy) one and an origin "user" one, in order. Tether's
     * system notices (spawn, command, continuation) are not his to edit or remove and never show.
     */
    @Test
    fun onlyTheOperatorsQueuedDraftsAreListed() {
        show(ComposerFixtures.mixedOrigins)
        assertEquals(5, projection!!.queuedMessages.size)
        rule.onAllNodesWithContentDescription("Remove queued message").assertCountEquals(2)
        rule.onNodeWithText("Then fix the snapshot test and rerun only that suite.").assertExists()
        rule.onNodeWithText("Also bump the changelog.").assertExists()
        rule.onAllNodesWithText("SYSTEM", substring = true).assertCountEquals(0)
        rule.onAllNodesWithContentDescription("Remove queued message").onLast().performClick()
        assertEquals("the remove key maps to the operator's row, not a hidden notice", listOf("user"), removes)
    }

    /** T15.6: a queue of Tether notices alone draws no queue panel at all (the web's `length > 0`). */
    @Test
    fun aQueueOfSystemNoticesAloneDrawsNoPanel() {
        show(ComposerFixtures.systemOnly)
        assertEquals(3, projection!!.queuedMessages.size)
        rule.onAllNodes(androidx.compose.ui.test.hasContentDescription("Message queue", substring = true)).assertCountEquals(0)
        rule.onAllNodesWithContentDescription("Remove queued message").assertCountEquals(0)
        rule.onAllNodesWithText("SYSTEM", substring = true).assertCountEquals(0)
    }

    /** Another device edited the message: the row follows while nobody is editing it here. */
    @Test
    fun aRowMirrorsTheServerTextWhenNotEditing() {
        show(ComposerFixtures.queued)
        val base = projection!!
        projection = base.copy(
            queuedMessages = listOf(QueuedMessage("parity-queue-1", "Edited on the laptop.")) + base.queuedMessages.drop(1),
        )
        rule.waitForIdle()
        rule.onNodeWithText("Edited on the laptop.").assertExists()
        // While editing (in the row's sheet), the operator's buffer wins until they commit.
        rule.openRowSheet(0)
        queueRows().onFirst().requestFocus()
        queueRows().onFirst().performTextReplacement("mine")
        projection = projection!!.copy(
            queuedMessages = listOf(QueuedMessage("parity-queue-1", "Edited again elsewhere.")) + base.queuedMessages.drop(1),
        )
        rule.waitForIdle()
        rule.onNodeWithText("mine").assertExists()
    }
}

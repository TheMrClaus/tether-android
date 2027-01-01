package com.tether.app.ui.chat

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import com.tether.app.protocol.model.AttachmentMeta
import com.tether.app.protocol.model.QueuedMessage
import com.tether.app.protocol.model.SessionProjection
import com.tether.app.ui.theme.TetherSkin
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import com.tether.app.client.ArchivedPage
import com.tether.app.client.ArchivedSource
import com.tether.app.client.ReopenOutcome
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** GH #350: when a waiting message's sheet sends or removes, and how long the typed text is kept. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class QueueDraftsSheetTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val saves = mutableListOf<Pair<String, String>>()
    private val removes = mutableListOf<String>()
    /** Saves and Steers in the order they left. */
    private val wire = mutableListOf<String>()
    private val drafts = QueueDrafts()
    private var linkDown by mutableStateOf(false)
    private var rows by mutableStateOf(listOf(QueuedMessage(queueId = "o1", text = "Original")))
    private var projection by mutableStateOf<SessionProjection?>(null)

    private val reopened = QueuedMessage(queueId = "o1", text = "Original", held = true, heldReason = "reopened")

    private fun show(initial: QueuedMessage? = null, steer: Boolean = false) {
        if (initial != null) rows = listOf(initial)
        rule.setContent {
            ComposerHost(TetherSkin.StudioDark) {
                PruneQueueDrafts(drafts, "s1", projection)
                QueuedMessages(
                    queued = rows,
                    onSave = { id, text -> saves += id to text; wire += "save $text" },
                    onRemove = { removes += it },
                    sessionId = "s1",
                    interruptTurnId = "t1",
                    onInterruptNow = {},
                    interruptLock = null,
                    steerCapable = steer,
                    steerEnabled = steer,
                    onSteer = { wire += "steer $it" },
                    drafts = drafts,
                    linkDown = linkDown,
                )
            }
        }
        rule.waitForIdle()
    }

    private fun type(text: String) {
        rule.onNodeWithTag(QUEUE_SHEET_EDIT_TAG).performTextReplacement(text)
        rule.waitForIdle()
    }

    private fun press(description: String) {
        rule.onNodeWithContentDescription(description).performClick()
        rule.waitForIdle()
    }

    private fun close() = press("Close")

    private fun text(queueId: String = "o1") = drafts.text("s1", queueId)

    @Test fun anOrdinaryRowStillSavesOnCloseAndKeepsTheTextUntilTheRowsShowIt() {
        show()
        rule.openRowSheet(0)
        type("Changed")
        close()
        assertEquals(listOf("o1" to "Changed"), saves)
        assertEquals("Changed", text())
    }

    @Test fun closingARowAReopenHeldOnlyKeepsTheText() {
        show(reopened)
        rule.openRowSheet(0)
        type("Changed")
        close()
        assertEquals(emptyList<Pair<String, String>>(), saves)
        assertEquals("Changed", text())
        rule.openRowSheet(0)
        type("")
        close()
        assertEquals(emptyList<String>(), removes)
    }

    @Test fun aRowThatKeptItsEarlierHoldReasonIsPressOnlyOnceTheChatWasSeenArchived() {
        drafts.sawArchived("s1")
        show(QueuedMessage(queueId = "o1", text = "Original", held = true, heldReason = "open_failed"))
        rule.openRowSheet(0)
        type("Changed")
        close()
        assertEquals(emptyList<Pair<String, String>>(), saves)
        assertEquals("Changed", text())
    }

    @Test fun aRowThatLeftDoesNotTakeTheTypedText() {
        show(reopened)
        rule.openRowSheet(0)
        type("Typed, never sent")
        rows = listOf(QueuedMessage(queueId = "o2", text = "Another"))
        rule.waitForIdle()
        assertEquals("Typed, never sent", text())
    }

    @Test fun removingTheMessageDoesNotDiscardTheTypedText() {
        show(reopened)
        rule.openRowSheet(0)
        type("Changed")
        press(QUEUE_SHEET_REMOVE_LABEL)
        assertEquals(listOf("o1"), removes)
        assertEquals("Changed", text())
    }

    @Test fun textKeptFromAnArchiveIsNotSentByClosing() {
        drafts.keep("s1", "o1", "typed before the archive")
        show()
        rule.openRowSheet(0)
        close()
        assertEquals(emptyList<Pair<String, String>>(), saves)
        assertEquals("typed before the archive", text())
    }

    @Test fun aBlankedKeptTextDoesNotRemoveTheMessageByClosing() {
        drafts.keep("s1", "o1", "  ")
        show()
        rule.openRowSheet(0)
        close()
        assertEquals(emptyList<String>(), removes)
    }

    @Test fun aSheetThatLostTheConnectionDoesNotSendByClosing() {
        show()
        rule.openRowSheet(0)
        type("Changed")
        linkDown = true
        rule.waitForIdle()
        linkDown = false
        rule.waitForIdle()
        close()
        assertEquals(emptyList<Pair<String, String>>(), saves)
        assertEquals("Changed", text())
        rule.onAllNodesWithTag(QUEUE_SHEET_EDIT_TAG).assertCountEquals(0)
    }

    @Test fun steerSendsTheTypedTextFirst() {
        show(steer = true)
        rule.openRowSheet(0)
        type("Changed")
        rule.onNode(hasTestTag(QUEUE_STEER_TAG) and hasAnyAncestor(isDialog()), useUnmergedTree = true).performClick()
        rule.waitForIdle()
        assertEquals(listOf("save Changed", "steer o1"), wire)
    }

    @Test fun aMessageOfOnlyFilesShowsTheNamesIsNeverRemovedByClosingAndCanBeSentAsItIs() {
        show(reopened.copy(text = "", attachments = listOf(AttachmentMeta(name = "photo.png", mediaType = "image/png")), attachmentIds = listOf("att-1")))
        rule.openRowSheet(0)
        rule.onNode(androidx.compose.ui.test.hasText("photo.png") and hasAnyAncestor(isDialog())).assertIsDisplayed()
        close()
        assertEquals(emptyList<String>(), removes)
        assertEquals(emptyList<Pair<String, String>>(), saves)
        rule.openRowSheet(0)
        press(QUEUE_SHEET_SEND_AGAIN_LABEL)
        assertEquals(listOf("o1" to ""), saves)
    }

    @Test fun aReopenedPeerRowIsSentAsItIsAndNeverEdited() {
        show(
            reopened.copy(
                text = "Message from session other (s-2): hello",
                origin = JsonPrimitive("system"),
                noticeKind = JsonPrimitive("peer"),
                fromSessionId = "s-2",
                fromSessionName = "other",
            ),
        )
        rule.openRowSheet(0)
        rule.onAllNodesWithTag(QUEUE_SHEET_EDIT_TAG).assertCountEquals(0)
        press(QUEUE_SHEET_SEND_AGAIN_LABEL)
        assertEquals(listOf("o1" to "Message from session other (s-2): hello"), saves)
    }

    @Test fun aReopenedSystemRowIsSentAsItIsAndNeverEdited() {
        show(reopened.copy(origin = JsonPrimitive("system"), noticeKind = JsonPrimitive("command")))
        rule.openRowSheet(0)
        rule.onNodeWithText("Automatic note").assertIsDisplayed()
        rule.onAllNodesWithTag(QUEUE_SHEET_EDIT_TAG).assertCountEquals(0)
        press(QUEUE_SHEET_SEND_AGAIN_LABEL)
        assertEquals(listOf("o1" to "Original"), saves)
    }

    @Test fun typedTextIsKeyedByServerChatAndQueueId() {
        drafts.onServer("https://one")
        drafts.keep("s1", "o1", "first")
        assertNull(drafts.text("s2", "o1"))
        drafts.onServer("https://two")
        assertNull(text())
        drafts.keep("s1", "o1", "second")
        drafts.onServer(null)
        assertEquals("second", text())
        drafts.onServer("https://one")
        assertEquals("first", text())
    }

    @Test fun aTextOverTheFrameCapOffersNoSteer() {
        show(steer = true)
        rule.openRowSheet(0)
        val steer = hasTestTag(QUEUE_STEER_TAG) and hasAnyAncestor(isDialog())
        rule.onAllNodes(steer, useUnmergedTree = true).assertCountEquals(1)
        type("a".repeat(64 * 1024 + 1))
        rule.onAllNodes(steer, useUnmergedTree = true).assertCountEquals(0)
        assertEquals(emptyList<String>(), wire)
    }

    @Test fun aReopenFromElsewhereMakesAHeldRowPressOnly() {
        val source = drafts.recording(object : ArchivedSource {
            override suspend fun page(query: String, before: String?): ArchivedPage = ArchivedPage.Ok(emptyList(), null)
            override suspend fun reopen(sessionId: String): ReopenOutcome = ReopenOutcome.Opened(sessionId)
        })
        runBlocking { source.reopen("s1") }
        show(reopened.copy(heldReason = "open_failed"))
        rule.openRowSheet(0)
        type("Changed")
        close()
        assertEquals(emptyList<Pair<String, String>>(), saves)
        assertEquals("Changed", text())
    }

    @Test fun nothingKnownBeforeAServerOrOnAnotherOneMatches() {
        drafts.keep("s1", "o1", "typed with no server")
        drafts.onServer("https://one")
        assertNull(text())
        drafts.sawArchived("s1")
        drafts.onServer("https://two")
        assertEquals(false, drafts.wasArchived("s1"))
    }

    @Test fun aSentTextIsForgottenOnlyWhenTheRowsShowIt() {
        drafts.sent("s1", "o1", "Changed")
        show()
        assertEquals("not acknowledged yet", "Changed", text())
        projection = SessionProjection(
            tetherSessionId = "s1", provider = "claude", cwd = "/w",
            queuedMessages = listOf(QueuedMessage(queueId = "o1~2", text = "Changed")),
        )
        rule.waitForIdle()
        assertNull(text())
    }

    @Test fun whatCountsAsShownByTheServer() {
        val shown = SessionProjection(
            tetherSessionId = "s1", provider = "claude", cwd = "/w",
            queuedMessages = listOf(QueuedMessage(queueId = "o1~2", text = "Changed")),
        )
        assertEquals(true, savedByServer(shown, "o1", "Changed"))
        assertEquals(false, savedByServer(shown, "o1", "Other"))
        assertEquals(false, savedByServer(shown, "o", "Changed"))
        assertEquals(false, savedByServer(null, "o1", "Changed"))
    }
}

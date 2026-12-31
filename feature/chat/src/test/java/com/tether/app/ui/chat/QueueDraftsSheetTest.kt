package com.tether.app.ui.chat

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import com.tether.app.protocol.model.QueuedMessage
import com.tether.app.ui.theme.TetherSkin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** GH #350: when closing a waiting message's sheet sends, and how long the typed text is kept. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class QueueDraftsSheetTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val saves = mutableListOf<Pair<String, String>>()
    private val removes = mutableListOf<String>()
    private val drafts = QueueDrafts()
    private var linkDown by mutableStateOf(false)

    private fun show() {
        rule.setContent {
            ComposerHost(TetherSkin.StudioDark) {
                QueuedMessages(
                    queued = listOf(QueuedMessage(queueId = "o1", text = "Original")),
                    onSave = { id, text -> saves += id to text },
                    onRemove = { removes += it },
                    sessionId = "s1",
                    interruptTurnId = "t1",
                    onInterruptNow = {},
                    interruptLock = null,
                    drafts = drafts,
                    linkDown = linkDown,
                )
            }
        }
        rule.waitForIdle()
    }

    private fun close() {
        rule.onNodeWithContentDescription("Close").performClick()
        rule.waitForIdle()
    }

    @Test fun aSentTextIsKeptWhileTheRowsDoNotShowIt() {
        show()
        rule.openRowSheet(0)
        rule.onNodeWithTag(QUEUE_SHEET_EDIT_TAG).performTextReplacement("Changed")
        close()
        assertEquals(listOf("o1" to "Changed"), saves)
        assertEquals("Changed", drafts.text("o1"))
    }

    @Test fun textKeptFromAnArchiveIsNotSentByClosing() {
        drafts.keep("s1", "o1", "typed before the archive")
        show()
        rule.openRowSheet(0)
        close()
        assertEquals(emptyList<Pair<String, String>>(), saves)
        assertEquals("typed before the archive", drafts.text("o1"))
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
        rule.onNodeWithTag(QUEUE_SHEET_EDIT_TAG).performTextReplacement("Changed")
        linkDown = true
        rule.waitForIdle()
        linkDown = false
        rule.waitForIdle()
        close()
        assertEquals(emptyList<Pair<String, String>>(), saves)
        assertEquals("Changed", drafts.text("o1"))
        rule.onAllNodesWithTag(QUEUE_SHEET_EDIT_TAG).assertCountEquals(0)
    }

    @Test fun theRowsShowingTheTextIsWhatForgetsIt() {
        assertNull(drafts.text("o1"))
        val shown = com.tether.app.protocol.model.SessionProjection(
            tetherSessionId = "s1", provider = "claude", cwd = "/w",
            queuedMessages = listOf(QueuedMessage(queueId = "o1~2", text = "Changed")),
        )
        assertEquals(true, savedByServer(shown, "o1", "Changed"))
        assertEquals(false, savedByServer(shown, "o1", "Other"))
        assertEquals(false, savedByServer(shown, "o", "Changed"))
        assertEquals(false, savedByServer(null, "o1", "Changed"))
    }
}

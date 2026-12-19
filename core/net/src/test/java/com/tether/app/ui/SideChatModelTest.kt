package com.tether.app.ui

import com.tether.app.client.ChipKind
import com.tether.app.client.ReplyChip
import com.tether.app.client.SIDE_CHAT_LINK_DOWN
import com.tether.app.client.SideChatReply
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** L4a R7 (dashboard.tsx :1043-1097): the side chat's lifecycle in memory, over a scripted client. */
class SideChatModelTest {
    private class Client : StubClient() {
        var next = 0
        var send = true
        val opens = mutableListOf<String>()
        val keeps = mutableListOf<String>()
        val closes = mutableListOf<String>()
        override fun openSideChat(sourceId: String): String? {
            if (!send) return null
            opens += sourceId
            return "r${++next}"
        }
        override fun keepSideChat(sessionId: String): Boolean { keeps += sessionId; return true }
        override fun closeSideChat(sessionId: String): Boolean { closes += sessionId; return true }
    }

    private val client = Client()
    private val model = SideChatModel(client)
    private fun chip(text: String = "sel") = ReplyChip("t1", "b1", text, ChipKind.Selection)

    @Test fun askOpensAndStartsWithNoSessionAndACountingSeed() {
        model.ask("s1", chip())
        val ui = model.state.value!!
        assertEquals(listOf("s1"), client.opens)
        assertEquals("r1", ui.requestId)
        assertNull(model.shownSessionId())
        assertEquals(1L, ui.seed.seq)
        assertEquals("s1", ui.seed.chip.sourceSessionId)
        model.ask("s1", chip("again"))
        assertEquals(2L, model.state.value!!.seed.seq)
    }

    @Test fun anAnswerNamesTheSessionAndAskingAgainOnTheSameSourceKeepsItOnScreen() {
        model.ask("s1", chip())
        model.onReply(SideChatReply("r1", "s1", "side-1", null))
        assertEquals("side-1", model.shownSessionId())
        model.ask("s1", chip("two"))
        assertEquals("a reopened side chat stays on screen", "side-1", model.shownSessionId())
        assertEquals("r2", model.state.value!!.requestId)
        model.ask("s2", chip("other source"))
        assertNull("another source starts empty", model.shownSessionId())
    }

    @Test fun anUnsentAskShowsTheLinkDownSentence() {
        client.send = false
        model.ask("s1", chip())
        assertEquals(SIDE_CHAT_LINK_DOWN, model.shownError())
        client.send = true
        model.retry()
        assertNull(model.shownError())
        assertEquals("r1", model.state.value!!.requestId)
    }

    @Test fun anErrorAnswerShowsAndRetryClearsItAndTheSession() {
        model.ask("s1", chip())
        model.onReply(SideChatReply("r1", "s1", null, "Could not start the side chat: x"))
        assertEquals("Could not start the side chat: x", model.shownError())
        model.retry()
        assertNull(model.shownError())
        assertNull(model.shownSessionId())
        assertEquals(listOf("s1", "s1"), client.opens)
    }

    @Test fun visibleOnlyOnItsSourceWithNoSettingsPageOrBrowser() {
        assertFalse(model.visible("s1", false, false))
        model.ask("s1", chip())
        assertTrue(model.visible("s1", false, false))
        assertFalse(model.visible("s2", false, false))
        assertFalse(model.visible("s1", true, false))
        assertFalse(model.visible("s1", false, true))
        assertTrue("coming back shows it again", model.visible("s1", false, false))
    }

    @Test fun keepNeedsTheSessionThenSendsKeepClearsAndAnnouncesOnce() {
        model.ask("s1", chip())
        model.keep()
        assertTrue("nothing to keep yet", client.keeps.isEmpty())
        model.onReply(SideChatReply("r1", "s1", "side-1", null))
        model.keep()
        assertEquals(listOf("side-1"), client.keeps)
        assertNull(model.state.value)
        assertEquals(1, model.keptAnnouncementSeq.value)
        assertEquals(1, model.mainComposerFocusSeq.value)
    }

    @Test fun closeArchivesAnExistingSideChat() {
        model.ask("s1", chip())
        model.onReply(SideChatReply("r1", "s1", "side-1", null))
        model.close()
        assertEquals(listOf("side-1"), client.closes)
        assertNull(model.state.value)
        assertEquals(1, model.mainComposerFocusSeq.value)
    }

    @Test fun closeWhileStartingThenALateAnswerArchivesIt() {
        model.ask("s1", chip())
        model.close()
        assertTrue(client.closes.isEmpty())
        model.onReply(SideChatReply("r1", "s1", "side-1", null))
        assertEquals(listOf("side-1"), client.closes)
    }

    @Test fun aLateAnswerAfterANewerAskOnTheSameSourceIsNotArchived() {
        model.ask("s1", chip())
        model.close()
        model.ask("s1", chip("newer"))
        model.onReply(SideChatReply("r1", "s1", "side-1", null))
        assertTrue("the newer Ask owns the one unkept side chat", client.closes.isEmpty())
    }

    @Test fun closeAfterAnErrorRemembersNothing() {
        model.ask("s1", chip())
        model.onReply(SideChatReply("r1", "s1", null, "Could not start the side chat: x"))
        model.close()
        model.onReply(SideChatReply("r1", "s1", "side-1", null))
        assertTrue(client.closes.isEmpty())
    }
}

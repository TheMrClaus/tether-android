package com.tether.app.ui.chat

import com.tether.app.protocol.AgentEvent
import com.tether.app.protocol.helpers.NewSinceDivider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** chat-view.tsx:2343, 4560-4565: where the "New since you left" divider sits in the transcript rows. */
class NewSinceItemsTest {
    private val folded = ChatFixtures.fold(
        *(ChatFixtures.turn("t1", "first", "reply one", 100L).toList<AgentEvent>() +
            ChatFixtures.turn("t2", "second", "reply two", 200L).toList<AgentEvent>() +
            ChatFixtures.turn("t3", "third", "reply three", 300L).toList<AgentEvent>()).toTypedArray(),
    )

    private fun items(mark: NewSinceDivider.Mark?) =
        buildChatItems(folded.projection, folded.tree, showThinking = false, zone = ChatFixtures.zone, newSince = mark)

    @Test fun theDividerGoesBeforeTheFirstTurnThatStartedAfterTheMarkAndItsPrompt() {
        val list = items(NewSinceDivider.Mark("h", 150, 300.0))
        val at = list.indexOfFirst { it is ChatItem.NewSince }
        assertTrue(at > 0)
        val next = list[at + 1] as ChatItem.Block
        assertEquals("t2", next.turnId)
        assertEquals("the prompt of the turn, not its reply", "second", next.block.text)
        assertEquals(1, list.count { it is ChatItem.NewSince })
        assertTrue(list[at].startsGroup)
    }

    @Test fun noMarkNoDivider() {
        assertFalse(items(null).any { it is ChatItem.NewSince })
    }

    @Test fun aTurnPastTheCeilingNeverTakesTheDivider() {
        assertFalse(items(NewSinceDivider.Mark("h", 300, 300.0)).any { it is ChatItem.NewSince })
    }

    @Test fun everythingNewMeansNothingToDivide() {
        assertFalse(items(NewSinceDivider.Mark("h", 0, 300.0)).any { it is ChatItem.NewSince })
    }

    @Test fun theDividerRowReadsTheWebLabelAndKey() {
        assertEquals("New since you left", NewSinceDivider.LABEL)
        assertEquals("new-since", ChatItem.NewSince.key)
    }
}

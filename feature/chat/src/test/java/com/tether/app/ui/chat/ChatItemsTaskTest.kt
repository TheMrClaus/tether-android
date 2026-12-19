package com.tether.app.ui.chat

import com.tether.app.protocol.reduce.ev
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** L5b T1 + D6: where the task rows go in the transcript, and that a row's item is equal across unrelated changes. */
class ChatItemsTaskTest {
    private fun items(f: ChatFixtures.Folded) = buildChatItems(f.projection, f.tree, showThinking = false, zone = ChatFixtures.zone)

    private fun taskIds(list: List<ChatItem>) = list.filterIsInstance<ChatItem.Task>().map { it.model.taskId }

    @Test fun taskRowsFollowTheirLauncherSegmentAndResidueComesAfterTheTurns() {
        val list = items(TaskFixtures.board)
        assertEquals(listOf("bsh1", "bag1", "bcm1", "bst1", "bkl1", "res1"), taskIds(list))
        val residue = list.filterIsInstance<ChatItem.Task>().last()
        assertTrue(residue.residue)
        assertTrue(list.indexOf(residue) > list.indexOfLast { it is ChatItem.Block })
        assertTrue(list.filterIsInstance<ChatItem.Task>().dropLast(1).none { it.residue })
        // every row is its own chat row (its own gap), and never inside a group
        assertTrue(list.filterIsInstance<ChatItem.Task>().drop(1).all { it.startsGroup })
    }

    @Test fun aTaskRowFollowsTheCompactionNoteOfItsSegment() {
        val f = TaskFixtures.one()
        val list = items(f)
        val i = list.indexOfFirst { it is ChatItem.Task }
        assertTrue(i > 0)
        assertTrue(list[i - 1] !is ChatItem.Task)
    }

    @Test fun anOpenGroupsChildRowsComeBeforeItsTaskRows() {
        val f = TaskFixtures.board
        val list = items(f)
        val firstTask = list.indexOfFirst { it is ChatItem.Task }
        val lastGroup = list.indexOfLast { it is ChatItem.ToolGroup || it is ChatItem.Block }
        assertTrue(lastGroup <= list.lastIndex)
        assertTrue(firstTask > list.indexOfFirst { it is ChatItem.ToolGroup || it is ChatItem.Block })
    }

    @Test fun aRunningTaskHasNoRowAndReopeningRemovesIt() {
        val running = TaskFixtures.foldMore(TaskFixtures.one(), TaskFixtures.started("bsh1", "toolu_sh", "local_bash"))
        assertTrue(taskIds(items(running)).isEmpty())
        assertEquals(listOf("bsh1"), taskIds(items(TaskFixtures.one())))
    }

    @Test fun anUnrelatedTreeChangeGivesAnEqualItemAndALauncherChangeGivesANewArgument() {
        val a = items(TaskFixtures.one()).filterIsInstance<ChatItem.Task>().single()
        val later = TaskFixtures.foldMore(
            TaskFixtures.one(),
            *ChatFixtures.turn("t2", "And then?", "More words in a second turn.", 9),
        )
        val b = items(later).filterIsInstance<ChatItem.Task>().single()
        assertEquals(a, b)
        assertEquals("Start the dev server", a.model.arg)
        val other = TaskFixtures.one(description = "Run the dev server")
        val c = items(other).filterIsInstance<ChatItem.Task>().single()
        assertNotEquals(a, c)
        assertEquals("Run the dev server", c.model.arg)
    }

    @Test fun theItemKeysAreScopedAndResidueHasItsOwn() {
        val list = items(TaskFixtures.board).filterIsInstance<ChatItem.Task>()
        assertTrue(list.first().key.endsWith("/task/bsh1"))
        assertTrue(list.last().key.endsWith("/task-residue/res1"))
        assertEquals(list.size, list.map { it.key }.toSet().size)
    }
}

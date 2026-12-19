package com.tether.app.client

import com.tether.app.protocol.model.AgentSession
import com.tether.app.protocol.model.ForkOrigin
import com.tether.app.protocol.model.SessionProjection
import com.tether.app.protocol.model.TurnBlock
import com.tether.app.protocol.model.TurnProjection
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * W110 (components/fork-actions.ts + chat-view.tsx f9ac19b4 :1734-1764): where the footer's Fork shows. An anchored ended turn shows
 * it; on an older chat (no anchors) only the latest ended turn, and only while idle; it rides the turn's LAST finished agent message;
 * a fork's own facts; and the "Forked here" divider before the fork's first turn of its own.
 */
class ForkActionsTest {
    private fun turn(id: String, status: String = "done", anchor: String? = null, vararg messages: Pair<String, Boolean>) = TurnProjection(
        turnId = id,
        status = status,
        forkAnchor = anchor,
        blocks = listOf("user:$id") + messages.map { it.first },
        blocksById = mapOf("user:$id" to TurnBlock("user:$id", "user_message", text = "hi", done = true)) +
            messages.associate { (blockId, done) -> blockId to TurnBlock(blockId, "message", text = "reply $blockId", done = done) },
    )

    private fun projection(vararg turns: TurnProjection, active: String? = null) = SessionProjection(
        tetherSessionId = "s1",
        provider = "claude",
        cwd = "/w",
        turnOrder = turns.map { it.turnId },
        turnsById = turns.associateBy { it.turnId },
        activeTurnId = active,
    )

    private val capable = ForkActions.Facts(capable = true, readOnly = false, hasConversation = true)

    @Test fun anOlderChatShowsForkOnTheLatestEndedTurnOnly() {
        val p = projection(turn("t1", messages = arrayOf("m1" to true)), turn("t2", messages = arrayOf("m2a" to true, "m2b" to true)))
        assertEquals(mapOf("t2" to "m2b"), ForkActions.forkBlocks(p, capable))
    }

    @Test fun anchoredTurnsAllShowForkAndARunningTurnHidesTheLatestFallback() {
        val p = projection(
            turn("t1", anchor = "a1", messages = arrayOf("m1" to true)),
            turn("t2", messages = arrayOf("m2" to true)),
            turn("t3", status = "running", messages = arrayOf("m3" to false)),
            active = "t3",
        )
        assertEquals(mapOf("t1" to "m1"), ForkActions.forkBlocks(p, capable))
    }

    @Test fun anUnfinishedMessageNeverCarriesFork() {
        val p = projection(turn("t1", messages = arrayOf("m1" to true, "m2" to false)))
        assertEquals(mapOf("t1" to "m1"), ForkActions.forkBlocks(p, capable))
    }

    @Test fun noCapabilityNoFork() {
        val p = projection(turn("t1", anchor = "a1", messages = arrayOf("m1" to true)))
        assertTrue(ForkActions.forkBlocks(p, capable.copy(capable = false)).isEmpty())
        assertTrue(ForkActions.forkBlocks(p, capable.copy(readOnly = true)).isEmpty())
        assertTrue(ForkActions.forkBlocks(p, capable.copy(archived = true)).isEmpty())
    }

    @Test fun aForkHasAConversationOnlyAfterATurnOfItsOwnAndTheDividerSitsBeforeIt() {
        val origin = buildJsonObject { put("sessionId", "src"); put("name", "release-notes"); put("throughTurnId", "t1"); put("at", 1) }
        val fork = AgentSession(id = "s2", provider = "claude", name = "n", cwd = "/w", status = "ready", startedAt = 1, updatedAt = 1, forkedFrom = origin)
        val copied = projection(turn("t1", messages = arrayOf("m1" to true)))
        assertFalse(ForkActions.factsOf(fork, copied, capable = true).hasConversation)
        assertNull(ForkActions.dividerTurnId(ForkOrigin.of(origin), copied))
        val own = projection(turn("t1", messages = arrayOf("m1" to true)), turn("t2", messages = arrayOf("m2" to true)))
        assertTrue(ForkActions.factsOf(fork, own, capable = true).hasConversation)
        assertEquals("t2", ForkActions.dividerTurnId(ForkOrigin.of(origin), own))
        val failed = fork.copy(forkFailed = buildJsonObject { put("reason", "no") })
        assertFalse(ForkActions.factsOf(failed, own, capable = true).hasConversation)
    }

    @Test fun everyRefusalCodeReadsItsSentence() {
        assertEquals(
            "Could not fork: on an older chat only the latest turn can be forked, while the session is idle.",
            ForkActions.errorText("fork_turn_unavailable", "x"),
        )
        assertEquals("Could not fork: the server words.", ForkActions.errorText("other", "  the server\\nwords. ".replace("\\n", "\n")))
        assertEquals("Could not fork: the fork could not be created.", ForkActions.errorText(null, null))
    }

    // L4a R1 (fork-actions.ts :84): the fork_failed refusal names Fork again, the key that now exists.
    @Test fun forkFailedNamesForkAgain() {
        assertEquals(
            "Could not fork: the engine refused to make this fork. Use Fork again to retry it, or start a new session.",
            ForkActions.errorText("fork_failed", null),
        )
    }

    @Test fun theSideChatAndFailedForkSentences() {
        assertEquals("Could not start the side chat: this engine cannot fork a conversation.", ForkActions.sideChatErrorText("fork_unsupported", null))
        assertEquals("Could not start the side chat: boom.", ForkActions.sideChatErrorText(null, "boom."))
        assertEquals("This fork could not be made: a b", ForkActions.forkFailedText(" a \n b "))
        assertEquals("This fork could not be made.", ForkActions.forkFailedText(""))
    }

    // L4a S2 (chat-view.tsx :3939-3942): a Selection chip names the session it was selected in; ids ride only when BOTH are set.
    @Test fun aSelectionChipsContextCarriesTheSourceSessionAndIdsOnlyWhenBoth() {
        val both = ReplyChip("t1", "b1", "pick", ChipKind.Selection, sourceSessionId = "src").context("side")
        assertEquals(com.tether.app.protocol.MessageContext("selection", "pick", "src", "t1", "b1"), both)
        val none = ReplyChip("", "b1", "pick", ChipKind.Selection).context("side")
        assertEquals(com.tether.app.protocol.MessageContext("selection", "pick", "side", null, null), none)
        assertEquals("reply", ReplyChip("t1", "b1", "x").context("s").kind)
    }
}

package com.tether.app.ui.settings

import com.tether.app.client.ClaudeSetupApi
import com.tether.app.client.SetupAccount
import com.tether.app.client.SetupAgentAccount
import com.tether.app.client.SetupAgentList
import com.tether.app.client.SetupAnswer
import com.tether.app.client.SetupHand
import com.tether.app.client.SetupInstructions
import com.tether.app.client.SetupInstructionsSaved
import com.tether.app.client.SetupInstructionsReply
import com.tether.app.client.SetupRule
import com.tether.app.client.SetupTarget
import com.tether.app.client.SetupView
import com.tether.app.client.SetupWho
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers

class SharedSetupAgentTest {
    private val view = SetupView(
        version = 1, maxTextBytes = 65536,
        accounts = listOf(SetupAccount("a", "A"), SetupAccount("b", "B", skipped = "linked")),
        rules = listOf(SetupRule("r", "rule", who = SetupWho.everyone())),
        instructions = SetupInstructions(who = SetupWho.everyone()),
    )
    private val list = SetupAgentList(
        accounts = listOf(SetupAgentAccount("a", "external"), SetupAgentAccount("b")),
        agents = listOf(SetupRule("g", "reviewer", who = SetupWho.everyone(), description = "Reviews code")),
        hand = listOf(SetupHand("a", "mine.md", "first", sha256 = "1", description = "Writes tests")),
    )

    @Test fun theAgentsPageReadsItsOwnListAndSkips() {
        val shelf = agentShelf(view, list)
        assertEquals(listOf("g"), shelf.rules.map { it.id })
        assertEquals(listOf("external", null), shelf.accounts.map { it.skipped })
        assertEquals(listOf("Writes tests"), handGroups(shelf).map { it.firstLine })
    }

    @Test fun anOlderServerHidesTheAgentsAndAFailureDoesNot() {
        assertEquals(SetupAgentsRead.Absent, agentsRead(view, SetupAnswer.Failed(404)))
        assertTrue(agentsRead(view, SetupAnswer.Failed(503, "library_unreadable")) is SetupAgentsRead.Failed)
        assertTrue(agentsRead(view, SetupAnswer.Ok(list)) is SetupAgentsRead.Listed)
    }

    @Test fun aNewAgentsFileNameFollowsItsNameLine() {
        assertEquals("code-reviewer", draftName(true, "---\ndescription: x\nname: Code Reviewer\n---\nSay it."))
        assertEquals("", draftName(true, "---\ndescription: x\n---\nname: body\n"))
        assertEquals("", draftName(true, "name: no header"))
        assertEquals("say-it", draftName(false, "Say it."))
    }

    @Test fun aRowShowsTheDescription() {
        assertEquals("Reviews code", about(list.agents.single()))
        assertEquals("first", about(SetupHand("a", "x.md", "first")))
    }

    @Test fun aNameHeldByAnotherFileAsksWithoutAChoice() {
        val clash = SetupTarget("a", "own", reason = "same_name", file = "team/review.md")
        assertTrue(sameName(clash))
        assertFalse(needsChoice(clash))
        assertTrue(needsChoice(SetupTarget("a", "own")))
        assertTrue(needsChoice(SetupTarget("a", "changed")))
        val agent = SetupRule("g", "reviewer", who = SetupWho.everyone(), targets = listOf(clash))
        val state = accountState(agent, "a")
        assertEquals(SetupAccountState.SameName("team/review.md"), state)
        assertTrue(state!!.asks)
    }

    @Test fun eachAgentRefusalIsShownWhereItBelongs() {
        fun said(code: String, file: String? = null) = refusal(SetupAnswer.Failed(400, code, file = file))
        assertEquals(SetupRefusal.Text(SetupKey.HeaderInvalid), said("header_invalid"))
        assertEquals(SetupRefusal.Text(SetupKey.AgentNameMissing), said("agent_name_missing"))
        assertEquals(SetupRefusal.Text(SetupKey.AgentNameInvalid), said("agent_name_invalid"))
        assertEquals(SetupRefusal.Text(SetupKey.DescriptionMissing), said("description_missing"))
        assertEquals(SetupRefusal.Bar(SetupKey.NameInAccount, "team/review.md"), said("name_in_account", "team/review.md"))
        assertEquals("Another agent with this name already goes to one of these accounts.", setupKeyText(SetupKey.NameTaken, agent = true))
    }
}

/** The rules never wait for the agents, and an agents answer that is no longer the latest is dropped. */
class SharedSetupAgentReadTest {
    private val gates = mutableListOf<CompletableDeferred<SetupAnswer<SetupAgentList>>>()
    private var viewFails = false
    private val ins = SetupInstructions(exists = true, sha256 = "s1", who = SetupWho.everyone())
    private val api = object : ClaudeSetupApi by ClaudeSetupApi.Unavailable {
        override suspend fun view(origin: String): SetupAnswer<SetupView> = if (viewFails) SetupAnswer.Failed(500) else SetupAnswer.Ok(
            SetupView(1, 65536, listOf(SetupAccount("a", "A")), listOf(SetupRule("r", "rule", who = SetupWho.everyone())), instructions = ins),
        )

        // Like the transport: a cancelled call can come back as unreachable instead of throwing.
        override suspend fun agents(origin: String): SetupAnswer<SetupAgentList> {
            val gate = CompletableDeferred<SetupAnswer<SetupAgentList>>().also { gates += it }
            return try {
                gate.await()
            } catch (_: CancellationException) {
                SetupAnswer.Failed(0)
            }
        }

        override suspend fun instructions(origin: String) = SetupAnswer.Ok(SetupInstructionsReply(ins, "Be brief."))

        override suspend fun saveInstructions(origin: String, base: String?, text: String?, who: SetupWho?) =
            SetupAnswer.Ok(SetupInstructionsSaved(ins, emptyList()))
    }

    private fun listed(name: String) =
        SetupAnswer.Ok(SetupAgentList(listOf(SetupAgentAccount("a")), listOf(SetupRule(name, name, who = SetupWho.everyone()))))

    @Test fun theRulesShowWhileTheAgentsHangAndOnlyTheLatestAnswerCounts() {
        val c = SharedSetupController(api, "https://tether.example", CoroutineScope(Dispatchers.Unconfined))
        c.refresh()
        assertEquals(listOf("r"), c.view?.rules?.map { it.id })
        assertNull(c.agentView)

        c.refresh()
        gates[1].complete(listed("new"))
        gates[0].complete(listed("old"))
        assertEquals(listOf("new"), c.agentView?.rules?.map { it.id })

        c.refresh()
        c.close()
        gates[2].complete(listed("after"))
        assertEquals(listOf("new"), c.agentView?.rules?.map { it.id })
    }

    private fun controller() =
        SharedSetupController(api, "https://tether.example", CoroutineScope(Dispatchers.Unconfined)).also { it.refresh() }

    @Test fun aFailedRulesReadKeepsTheAgentsOnTheirWayWhileTheRulesAreShown() {
        val c = controller()
        viewFails = true
        c.refresh()
        gates.last().complete(listed("late"))
        assertEquals(listOf("late"), c.agentView?.rules?.map { it.id })
    }

    @Test fun aCancelledAgentsReadIsNotSaidAsAFailure() {
        val c = controller()
        c.openInstructions()
        c.edit { it.copy(text = "mine") }
        c.save()
        c.refresh()
        assertNull(c.agentFailure)
    }
}

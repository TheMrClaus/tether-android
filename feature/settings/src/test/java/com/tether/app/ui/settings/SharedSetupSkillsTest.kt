package com.tether.app.ui.settings

import com.tether.app.client.ClaudeSetupApi
import com.tether.app.client.SetupAccount
import com.tether.app.client.SetupAnswer
import com.tether.app.client.SetupInstructions
import com.tether.app.client.SetupSkill
import com.tether.app.client.SetupSkillAccount
import com.tether.app.client.SetupSkillHand
import com.tether.app.client.SetupSkillProblem
import com.tether.app.client.SetupSkills
import com.tether.app.client.SetupView
import com.tether.app.client.SetupWho
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

private const val ORIGIN = "https://tether.example"
private const val HOME = "claude-default"
private const val WORK = "claude-work"

private val ACCOUNTS = listOf(SetupAccount(HOME, "Home", isDefault = true), SetupAccount(WORK, "Work"))
private val VIEW = SetupView(1, 65536, ACCOUNTS, emptyList(), instructions = SetupInstructions(who = SetupWho.everyone()))

private fun reply(
    skills: List<SetupSkill> = listOf(SetupSkill("alpha", SetupWho.everyone())),
    work: SetupSkillAccount = SetupSkillAccount(WORK, "converted", listOf("alpha"), has = listOf("alpha")),
) = SetupSkills(true, skills, listOf(SetupSkillAccount(HOME, "whole", skills.map { it.name }, has = skills.map { it.name }), work))

private data class Held(val state: String, val has: Boolean, val problems: List<SetupSkillProblem>, val ticked: Boolean, val expected: SetupSkillHold)

/** The skill routes: what was asked, and the answers a test lines up. */
private class SkillSetup(var list: SetupAnswer<SetupSkills>) : ClaudeSetupApi by ClaudeSetupApi.Unavailable {
    val calls = mutableListOf<String>()
    val answers = ArrayDeque<SetupAnswer<SetupSkills>>()
    override suspend fun view(origin: String) = SetupAnswer.Ok(VIEW)
    override suspend fun skills(origin: String) = list
    override suspend fun saveSkill(origin: String, name: String, rev: Int, who: SetupWho): SetupAnswer<SetupSkills> {
        calls += "save $name $rev ${who.all} ${who.except.orEmpty()}"
        return answers.removeFirst()
    }
    override suspend fun shareSkill(origin: String, name: String, accountId: String, rev: Int): SetupAnswer<SetupSkills> {
        calls += "share $name $accountId $rev"
        return answers.removeFirst()
    }
}

private fun controllerOf(api: ClaudeSetupApi) = SharedSetupController(api, ORIGIN, CoroutineScope(Dispatchers.Unconfined)).also { it.refresh() }

class SharedSetupSkillsTest {
    // The web's table (tests/shared-setup-ui.test.mjs), row for row.
    @Test fun whoReallyHasASkillOverEveryStateAnAccountCanBeIn() {
        val taken = listOf(SetupSkillProblem("taken", "alpha"))
        val blocked = listOf(SetupSkillProblem("blocked"))
        val table = listOf(
            Held("whole", true, emptyList(), true, SetupSkillHold.Has),
            Held("converted", true, emptyList(), true, SetupSkillHold.Has),
            Held("own", true, emptyList(), true, SetupSkillHold.Has),
            Held("foreign", true, emptyList(), true, SetupSkillHold.Has),
            Held("whole", true, blocked, true, SetupSkillHold.Has),
            Held("converted", true, blocked, true, SetupSkillHold.Has),
            Held("converted", false, blocked, true, SetupSkillHold.Missed),
            Held("converted", false, listOf(SetupSkillProblem("failed", "alpha")), true, SetupSkillHold.Missed),
            Held("none", false, emptyList(), true, SetupSkillHold.Missed),
            Held("own", false, emptyList(), true, SetupSkillHold.Own),
            Held("foreign", false, emptyList(), true, SetupSkillHold.Own),
            Held("own", false, taken, true, SetupSkillHold.Choose),
            Held("converted", false, taken, true, SetupSkillHold.Choose),
            Held("whole", true, listOf(SetupSkillProblem("same-name", "alpha")), true, SetupSkillHold.Choose),
            Held("converted", true, listOf(SetupSkillProblem("taken", "beta")), true, SetupSkillHold.Has),
            Held("whole", true, emptyList(), false, SetupSkillHold.Not),
            Held("own", false, taken, false, SetupSkillHold.Not),
        )
        val account = ACCOUNTS.first()
        for (row in table) {
            val held = SetupSkillAccount(account.id, row.state, has = if (row.has) listOf("alpha") else emptyList(), problems = row.problems)
            val list = SetupSkills(true, emptyList(), listOf(held))
            val who = if (row.ticked) SetupWho.everyone() else SetupWho.everyone(listOf(account.id))
            val said = row.toString()
            assertEquals(said, row.expected, skillHold("alpha", who, account.id, list))
            val count = SetupStatus.Saved(if (row.expected == SetupSkillHold.Has) 1 else 0, if (row.ticked) 1 else 0)
            assertEquals(said, count, skillCount("alpha", who, listOf(account), list))
            val end = when (row.expected) {
                SetupSkillHold.Choose -> SetupWhoEnd.Choose(1)
                SetupSkillHold.Missed -> SetupWhoEnd.Problem(1)
                SetupSkillHold.Own -> SetupWhoEnd.Own(1)
                else -> null
            }
            assertEquals(said, end, skillEnd("alpha", who, listOf(account), list))
        }
    }

    @Test fun theTickNoteSaysTheFolderFirstThenWhatDidNotArrive() {
        fun note(work: SetupSkillAccount) = skillTickNote("alpha", SetupWho.everyone(), WORK, reply(work = work))
        assertNull(note(SetupSkillAccount(WORK, "converted", has = listOf("alpha"))))
        assertEquals("This account has no skills folder, so no shared skill reaches it.", note(SetupSkillAccount(WORK, "none")))
        assertEquals("A shared skill has the same name.", note(SetupSkillAccount(WORK, "converted", problems = listOf(SetupSkillProblem("taken", "alpha")))))
        assertEquals("Tether could not finish a step in this account's skills folder.", note(SetupSkillAccount(WORK, "converted")))
    }

    @Test fun aShareThatLeavesAnAccountOutIsNotSaidToBeForAll() {
        val api = SkillSetup(SetupAnswer.Ok(reply()))
        api.answers += SetupAnswer.Ok(
            reply(
                listOf(SetupSkill("alpha", SetupWho.everyone()), SetupSkill("mine", SetupWho.everyone())),
                work = SetupSkillAccount(WORK, "none"),
            ),
        )
        val setup = controllerOf(api)
        setup.shareSkill(WORK, "mine")
        assertEquals(SetupStatus.SkillShared("mine", true), setup.notice)
    }

    @Test fun theWhoLineNamesTheAccounts() {
        assertEquals("All accounts", skillWhoText(SetupWho.everyone(), ACCOUNTS))
        assertEquals("All except Work", skillWhoText(SetupWho.everyone(listOf(WORK)), ACCOUNTS))
        assertEquals("Work", skillWhoText(SetupWho.only(listOf(WORK)), ACCOUNTS))
    }

    @Test fun anAccountPageSortsQuestionsFaultsAndItsOwnSkills() {
        val setup = skillSetup(
            reply(
                work = SetupSkillAccount(
                    WORK, "converted", listOf("alpha"),
                    hand = listOf(SetupSkillHand("alpha", "folder"), SetupSkillHand("mine", "folder"), SetupSkillHand(".x", "folder"), SetupSkillHand("ours", "ours")),
                    problems = listOf(SetupSkillProblem("taken", "alpha"), SetupSkillProblem("taken", "README.md")),
                ),
            ),
            WORK,
        )!!
        assertEquals(listOf("alpha"), setup.questions.map { it.name })
        assertEquals(listOf("README.md"), setup.faults.map { it.name })
        assertEquals(emptyList<SetupSkill>(), setup.shared)
        assertEquals(listOf("mine"), setup.only.filter { it.share }.map { it.name })
    }

    @Test fun aServerWithoutSkillsShowsNothingAndSaysNothing() {
        val setup = controllerOf(SkillSetup(SetupAnswer.Failed(404)))
        assertNull(setup.skills)
        assertNull(setup.skillsFailure)
    }

    @Test fun aShareOverLeftoverTicksThenSendsAllAccounts() {
        val api = SkillSetup(SetupAnswer.Ok(reply()))
        val left = reply(listOf(SetupSkill("alpha", SetupWho.everyone()), SetupSkill("mine", SetupWho.only(listOf(WORK)), 3)))
        api.answers += SetupAnswer.Failed(409, "stale", rev = 3)
        api.answers += SetupAnswer.Ok(left)
        api.answers += SetupAnswer.Failed(500, "write_failed")
        val setup = controllerOf(api)
        setup.shareSkill(WORK, "mine")
        assertEquals(listOf("share mine $WORK 0", "share mine $WORK 3", "save mine 3 true []"), api.calls)
        assertEquals(SetupStatus.SkillShared("mine", true), setup.notice)
    }

    @Test fun theNewerVersionOfAStaleSkillTakesTheServersTicks() {
        val api = SkillSetup(SetupAnswer.Ok(reply()))
        val setup = controllerOf(api)
        setup.openSkill("alpha")
        setup.edit { it.copy(listOpen = true, who = SetupWho.everyone(listOf(WORK))) }
        api.list = SetupAnswer.Ok(reply(listOf(SetupSkill("alpha", SetupWho.only(listOf(HOME)), 2))))
        api.answers += SetupAnswer.Failed(409, "stale")
        setup.save()
        setup.useTheirs()
        val draft = (setup.page as SetupPage.Editor).draft
        assertEquals(SetupWho.only(listOf(HOME)), draft.who)
        assertEquals(false, draft.dirty)
    }
}

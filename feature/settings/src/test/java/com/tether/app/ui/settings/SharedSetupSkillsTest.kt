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
    work: SetupSkillAccount = SetupSkillAccount(WORK, "converted", listOf("alpha")),
) = SetupSkills(true, skills, listOf(SetupSkillAccount(HOME, "whole", skills.map { it.name }), work))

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
    @Test fun aSkillThatDidNotArriveIsNeverSaidToBeForAll() {
        val everyone = SetupWho.everyone()
        fun end(work: SetupSkillAccount) = skillEnd("alpha", everyone, ACCOUNTS, reply(work = work))
        assertNull(end(SetupSkillAccount(WORK, "converted", listOf("alpha"))))
        assertEquals(SetupWhoEnd.Choose(1), end(SetupSkillAccount(WORK, "converted", problems = listOf(SetupSkillProblem("taken", "alpha")))))
        assertEquals(SetupWhoEnd.Problem(1), end(SetupSkillAccount(WORK, "converted", problems = listOf(SetupSkillProblem("blocked")))))
        assertEquals(SetupWhoEnd.Own(1), end(SetupSkillAccount(WORK, "own")))
        assertNull(end(SetupSkillAccount(WORK, "own", left = listOf("alpha"))))
        assertEquals(SetupStatus.Saved(1, 2), skillCount("alpha", everyone, ACCOUNTS, reply(work = SetupSkillAccount(WORK, "converted", problems = listOf(SetupSkillProblem("failed", "alpha"))))))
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

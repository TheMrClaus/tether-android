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
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

private const val ORIGIN = "https://tether.example"
private const val HOME = "claude-default"
private const val WORK = "claude-work"

private val ACCOUNTS = listOf(SetupAccount(HOME, "Home", isDefault = true), SetupAccount(WORK, "Work"))
private val VIEW = SetupView(1, 65536, ACCOUNTS, emptyList(), instructions = SetupInstructions(who = SetupWho.everyone()))

private fun reply(
    skills: List<SetupSkill> = listOf(SetupSkill("alpha", SetupWho.everyone())),
    work: SetupSkillAccount = SetupSkillAccount(WORK, "converted", listOf("alpha"), has = listOf("alpha")),
) = SetupSkills(true, skills, listOf(SetupSkillAccount(HOME, "whole", skills.map { it.name }, has = skills.map { it.name }), work))

/** One cell of the web's table: the tick, what the folder leads to and the row's end. */
private data class Cell(val wish: Boolean, val has: Boolean, val row: SetupWhoEnd?)

private val CELLS = mapOf(
    "A" to Cell(true, true, null),
    "M" to Cell(true, false, SetupWhoEnd.Problem(1)),
    "O" to Cell(true, false, SetupWhoEnd.Own(1)),
    "X" to Cell(false, true, SetupWhoEnd.Differs(1)),
    "N" to Cell(false, false, null),
)

/** [cells]: ticked has, ticked lacks, unticked has, unticked lacks; null is a cell no account can be in. */
private data class Reason(
    val name: String,
    val view: SetupSkillAccount,
    val cells: List<String?>,
    val notes: List<String> = emptyList(),
    val questions: List<String> = emptyList(),
    val faults: List<String> = emptyList(),
)

/** The skill routes: what was asked, and the answers a test lines up. */
private class SkillSetup(var list: SetupAnswer<SetupSkills>) : ClaudeSetupApi by ClaudeSetupApi.Unavailable {
    val calls = mutableListOf<String>()
    val answers = ArrayDeque<SetupAnswer<SetupSkills>>()
    var reads = 0
    override suspend fun view(origin: String) = SetupAnswer.Ok(VIEW)
    override suspend fun skills(origin: String) = list.also { reads++ }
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

private fun SharedSetupController.skillDraft() = (page as SetupPage.Editor).draft

/** Robolectric: the who line joins names with android.icu. */
@RunWith(org.robolectric.RobolectricTestRunner::class)
class SharedSetupSkillsTest {
    // The web's table (tests/shared-setup-ui.test.mjs), row for row.
    @Test fun everyReachableCellSaysTheSameOnTheRowTheWhoPageTheAccountPageSaveAndShare() {
        fun view(state: String, problems: List<SetupSkillProblem> = emptyList(), dangling: List<String> = emptyList()) =
            SetupSkillAccount(WORK, state, problems = problems, dangling = dangling)
        val waits = SetupSkillProblem("same-name", "alpha", kept = "skills.pre-sync-1/alpha")
        val failed = SetupSkillProblem("failed", kept = "skills.pre-sync-1", undone = false)
        val table = listOf(
            Reason("clean whole link", view("whole"), listOf("A", null, null, null)),
            Reason("converted", view("converted"), listOf("A", "M", "X", "N")),
            Reason("own folder", view("own"), listOf("A", "O", "X", "N"), listOf(SetupSkillText.ownFolder)),
            Reason("foreign", view("foreign"), listOf("A", "O", "X", "N"), listOf(SetupSkillText.foreign)),
            Reason("taken", view("converted", listOf(SetupSkillProblem("taken", "alpha"))), listOf("A", "M", null, null), listOf(SetupSkillText.accTakenName), questions = listOf("taken")),
            Reason("same name", view("converted", listOf(waits)), listOf("A", "M", "X", "N"), listOf(SetupSkillText.accTakenName), questions = listOf("same-name")),
            Reason("blocked", view("whole", listOf(SetupSkillProblem("blocked", kept = "skills.tether-old"))), listOf("A", "M", "X", "N"), listOf(SetupSkillText.accBlocked), faults = listOf("blocked")),
            Reason("blocked, own folder", view("own", listOf(SetupSkillProblem("blocked"))), listOf("A", "M", "X", "N"), listOf(SetupSkillText.ownFolder, SetupSkillText.accBlocked), faults = listOf("blocked")),
            Reason("dangling link", view("converted", dangling = listOf("alpha")), listOf(null, "M", null, "N"), listOf(SetupSkillText.dangling)),
            Reason("folder absent", view("none"), listOf(null, "M", null, "N"), listOf(SetupSkillText.accNone)),
            Reason("failed step", view("converted", listOf(failed)), listOf("A", "M", "X", "N"), listOf(SetupSkillText.accFailed), faults = listOf("failed")),
            Reason("failed step, own folder", view("own", listOf(failed)), listOf("A", "M", "X", "N"), listOf(SetupSkillText.ownFolder, SetupSkillText.accFailed), faults = listOf("failed")),
        )
        for (reason in table) {
            reason.cells.forEachIndexed { index, key ->
                if (key == null) return@forEachIndexed
                val cell = CELLS.getValue(key)
                assertEquals("${reason.name} $key: the table itself", (index < 2) to (index % 2 == 0), cell.wish to cell.has)
                val said = "${reason.name}: $cell"
                val held = reason.view.copy(has = if (cell.has) listOf("alpha") else emptyList())
                val who = if (cell.wish) SetupWho.everyone() else SetupWho.everyone(listOf(WORK))
                val list = SetupSkills(true, listOf(SetupSkill("alpha", who)), listOf(held))
                val asked = reason.questions.isNotEmpty()
                assertEquals(said, if (asked) SetupWhoEnd.Choose(1) else cell.row, skillEnd("alpha", who, list))
                assertEquals(said, reason.notes, skillNotes(skillFacts("alpha", who, held)))
                val page = skillSetup(list, WORK)!!
                assertEquals(said, if (cell.has) listOf("alpha") else emptyList<String>(), page.shared.map { it.name })
                assertEquals(said, reason.questions, page.questions.map { it.kind })
                assertEquals(said, reason.faults, page.faults.map { it.kind })
                assertEquals(said, reason.view.dangling, page.dangling)
                assertEquals(said, reason.view.state, page.state)
                val counts = SetupSkillSaved(
                    done = if (cell.wish && cell.has) 1 else 0,
                    total = if (cell.wish) 1 else 0,
                    extra = if (!cell.wish && cell.has) 1 else 0,
                    wrong = if (cell.wish != cell.has) listOf(WORK) else emptyList(),
                )
                assertEquals(said, counts, skillSaved("alpha", who, list))
                assertEquals(said, if (cell.has) SetupShareWord.Done else SetupShareWord.Some, shareWord("alpha", list, false))
                assertEquals(said, if (cell.has) SetupShareWord.Unsaved else SetupShareWord.Some, shareWord("alpha", list, true))
            }
        }
    }

    @Test fun twoAccountsWrongTheOppositeWayDoNotAddUpToRight() {
        val list = SetupSkills(
            true, listOf(SetupSkill("alpha", SetupWho.only(listOf(HOME)))),
            listOf(SetupSkillAccount(WORK, "whole", has = listOf("alpha")), SetupSkillAccount(HOME, "converted")),
        )
        val who = SetupWho.only(listOf(HOME))
        assertEquals(SetupSkillSaved(0, 1, 1, listOf(WORK, HOME)), skillSaved("alpha", who, list))
        assertEquals(SetupWhoEnd.Differs(1), skillEnd("alpha", who, list))
        assertEquals(SetupShareWord.Some, shareWord("alpha", list, false))
        assertEquals(listOf("alpha"), skillSetup(list, WORK)!!.shared.map { it.name })
        assertEquals(emptyList<SetupSkill>(), skillSetup(list, HOME)!!.shared)
    }

    @Test fun aDeadLinkInHisOwnFolderIsNotHisChoice() {
        val held = SetupSkillAccount(WORK, "own", dangling = listOf("alpha"))
        assertEquals(SetupSkillOutcome.Missed, skillOutcome(skillFacts("alpha", SetupWho.everyone(), held)))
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
        assertEquals(SetupStatus.SkillShared("mine", SetupShareWord.Some), setup.notice)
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
        assertEquals(false, setup.waiting)
        assertEquals(listOf("README.md"), setup.faults.map { it.name })
        assertEquals(emptyList<SetupSkill>(), setup.shared)
        assertEquals(listOf("mine"), setup.only.filter { it.share }.map { it.name })
    }

    @Test fun aServerWithoutSkillsShowsNothingAndSaysNothing() {
        val setup = controllerOf(SkillSetup(SetupAnswer.Failed(404)))
        assertNull(setup.skills)
        assertNull(setup.skillsFailure)
    }

    @Test fun oneQuestionPerNameNamesEveryWaitingCopyAndWhatStillLeadsThere() {
        val setup = skillSetup(
            reply(
                work = SetupSkillAccount(
                    WORK, "converted", has = listOf("alpha"),
                    hand = listOf(SetupSkillHand("alpha", "foreign-link")),
                    problems = listOf(
                        SetupSkillProblem("taken", "alpha"),
                        SetupSkillProblem("same-name", "alpha", kept = "skills.pre-sync-1/alpha"),
                        SetupSkillProblem("same-name", "alpha", kept = "skills.pre-sync-2/alpha"),
                    ),
                ),
            ),
            WORK,
        )!!
        val question = SetupSkillQuestion("same-name", "alpha", listOf("skills.pre-sync-1/alpha", "skills.pre-sync-2/alpha"), reaches = true)
        assertEquals(listOf(question), setup.questions)
        // Listed once, among what it gets.
        assertEquals(emptyList<SetupSkillOnly>(), setup.only)
        assertEquals(true, setup.waiting)
    }

    /** A share of "mine" that met ticks left over for Work and could not then be saved for all; [stands] is read next. */
    private fun leftover(stands: SetupSkills): SetupStatus? {
        val api = SkillSetup(SetupAnswer.Ok(reply()))
        api.answers += SetupAnswer.Failed(409, "stale", rev = 3)
        api.answers += SetupAnswer.Ok(sharedMine(SetupWho.only(listOf(WORK)), listOf("alpha")))
        api.answers += SetupAnswer.Failed(500, "write_failed")
        val setup = controllerOf(api)
        api.list = SetupAnswer.Ok(stands)
        setup.shareSkill(WORK, "mine")
        assertEquals(listOf("share mine $WORK 0", "share mine $WORK 3", "save mine 3 true []"), api.calls)
        return setup.notice
    }

    private fun sharedMine(who: SetupWho, workHas: List<String>) = reply(
        listOf(SetupSkill("alpha", SetupWho.everyone()), SetupSkill("mine", who, 3)),
        work = SetupSkillAccount(WORK, "converted", has = workHas),
    )

    @Test fun aShareOverLeftoverTicksThenSendsAllAccountsAndSaysWhatStands() {
        val some = SetupStatus.SkillShared("mine", SetupShareWord.Some)
        assertEquals(some, leftover(sharedMine(SetupWho.only(listOf(WORK)), listOf("alpha"))))
        val unsaved = SetupStatus.SkillShared("mine", SetupShareWord.Unsaved)
        assertEquals(unsaved, leftover(sharedMine(SetupWho.only(listOf(WORK)), listOf("alpha", "mine"))))
        // Only the answer was lost: the choice of all stands.
        val done = SetupStatus.SkillShared("mine", SetupShareWord.Done)
        assertEquals(done, leftover(sharedMine(SetupWho.everyone(), listOf("alpha", "mine"))))
    }

    @Test fun aShareWithNoAnswerIsSaidFromTheListThatIsReadNext() {
        val api = SkillSetup(SetupAnswer.Ok(reply()))
        api.answers += SetupAnswer.Failed(0)
        val setup = controllerOf(api)
        api.list = SetupAnswer.Ok(sharedMine(SetupWho.everyone(), listOf("alpha", "mine")))
        setup.shareSkill(WORK, "mine")
        assertEquals(SetupStatus.SkillShared("mine", SetupShareWord.Done), setup.notice)

        val unread = SkillSetup(SetupAnswer.Ok(reply()))
        unread.answers += SetupAnswer.Failed(0)
        val other = controllerOf(unread)
        other.shareSkill(WORK, "mine")
        assertTrue("${other.notice}", other.notice is SetupStatus.SkillRefused)
    }

    @Test fun movingToAnotherPageDropsWhatASkillAnswered() {
        val api = SkillSetup(SetupAnswer.Ok(reply()))
        api.answers += SetupAnswer.Failed(500, "write_failed")
        val setup = controllerOf(api)
        setup.shareSkill(WORK, "mine")
        assertTrue("${setup.notice}", setup.notice is SetupStatus.SkillRefused)
        setup.moved()
        assertNull(setup.notice)
    }

    @Test fun aSkillDeletedDuringAStaleSaveLeavesNoBandAndKeepsTheDraft() {
        val api = SkillSetup(SetupAnswer.Ok(reply()))
        val setup = controllerOf(api)
        setup.openSkill("alpha")
        val mine = SetupWho.everyone(listOf(WORK))
        setup.edit { it.copy(listOpen = true, who = mine) }
        api.list = SetupAnswer.Ok(reply(emptyList()))
        api.answers += SetupAnswer.Failed(409, "stale")
        setup.save()
        val draft = setup.skillDraft()
        assertNull(draft.theirs)
        assertEquals(mine, draft.who)
        assertEquals(false, draft.saving)
        assertEquals(SetupSkillText.gone, removedReason(draft, VIEW, setup.skillNames))
        assertEquals(false, setup.canSave())
    }

    @Test fun aSaveSaysWhoStillHasItAfterTheCount() {
        val api = SkillSetup(SetupAnswer.Ok(reply()))
        val setup = controllerOf(api)
        setup.openSkill("alpha")
        val without = SetupWho.everyone(listOf(WORK))
        setup.edit { it.copy(listOpen = true, who = without) }
        api.answers += SetupAnswer.Ok(reply(listOf(SetupSkill("alpha", without, 1))))
        setup.save()
        val status = setup.skillDraft().status as SetupStatus.Saved
        assertEquals(SetupStatus.Saved(1, 1, extra = 1), status)
        assertEquals("Saved for 1 account. 1 unticked account has it.", savedText(status))
    }

    @Test fun aKeptSkillDraftIsReadAgainWhenSettingsComeBack() {
        val api = SkillSetup(SetupAnswer.Ok(reply()))
        val setup = controllerOf(api)
        setup.openSkill("alpha")
        val mine = SetupWho.everyone(listOf(WORK))
        setup.edit { it.copy(listOpen = true, who = mine) }
        val before = api.reads
        setup.closed()
        setup.returned()
        assertTrue(api.reads > before)
        assertEquals(mine, setup.skillDraft().who)
        assertNull(setup.skillDraft().theirs)
        assertTrue(setup.canSave())

        // Saved elsewhere meanwhile: his ticks stay and he picks a side first.
        api.list = SetupAnswer.Ok(reply(listOf(SetupSkill("alpha", SetupWho.everyone(), 4))))
        setup.closed()
        setup.returned()
        assertEquals(mine, setup.skillDraft().who)
        assertEquals(4, setup.skillDraft().theirs?.rev)
        assertEquals(false, setup.canSave())
        assertEquals(emptyList<String>(), api.calls)
    }

    @Test fun aKeptSkillDraftWaitsWhileTheSharedFolderCannotBeRead() {
        val api = SkillSetup(SetupAnswer.Ok(reply()))
        val setup = controllerOf(api)
        setup.openSkill("alpha")
        setup.edit { it.copy(listOpen = true, who = SetupWho.everyone(listOf(WORK))) }
        setup.closed()
        api.list = SetupAnswer.Ok(SetupSkills(false, emptyList(), reply().accounts))
        setup.returned()
        assertEquals(SetupWho.everyone(listOf(WORK)), setup.skillDraft().who)
        assertEquals(false, setup.canSave())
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

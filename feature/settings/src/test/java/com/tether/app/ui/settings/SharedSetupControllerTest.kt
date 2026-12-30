package com.tether.app.ui.settings

import com.tether.app.client.ClaudeSetupApi
import com.tether.app.client.SetupAccount
import com.tether.app.client.SetupAdoptFile
import com.tether.app.client.SetupAnswer
import com.tether.app.client.SetupFailedAccount
import com.tether.app.client.SetupFile
import com.tether.app.client.SetupInstructionsReply
import com.tether.app.client.SetupInstructionsSaved
import com.tether.app.client.SetupInstructions
import com.tether.app.client.SetupRule
import com.tether.app.client.SetupRuleChosen
import com.tether.app.client.SetupRuleDeleted
import com.tether.app.client.SetupRuleReply
import com.tether.app.client.SetupRuleSaved
import com.tether.app.client.SetupTarget
import com.tether.app.client.SetupView
import com.tether.app.client.SetupWho
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private val HAND = SetupHandGroup("mine.md", "h1", listOf("a", "b"), "first", null)

private class FakeSetup : ClaudeSetupApi by ClaudeSetupApi.Unavailable {
    val accounts = listOf(SetupAccount("a", "Work"), SetupAccount("b", "Home"), SetupAccount("s", "Linked", skipped = "linked"))
    var rule = SetupRule("r1", "short-answers", "short-answers.md", who = SetupWho.everyone(), rev = 3)
    var text = "Keep answers short."
    var listFailure: SetupAnswer.Failed? = null
    var failure: SetupAnswer.Failed? = null
    var gate: CompletableDeferred<Unit>? = null
    val calls = mutableListOf<String>()

    override suspend fun view(origin: String): SetupAnswer<SetupView> = listFailure ?: SetupAnswer.Ok(
        SetupView(1, 64, accounts, listOf(rule), instructions = ins),
    )

    override suspend fun rule(origin: String, id: String) = SetupAnswer.Ok(SetupRuleReply(rule, text))

    var ins = SetupInstructions(exists = true, sha256 = "s1", who = SetupWho.everyone(), path = "/h/CLAUDE.md")
    var insText = "Be brief."
    var insFailed = emptyList<SetupFailedAccount>()

    override suspend fun instructions(origin: String) = SetupAnswer.Ok(SetupInstructionsReply(ins, insText))

    override suspend fun saveInstructions(origin: String, base: String?, text: String?, who: SetupWho?) =
        answer("ins $base $text ${who?.except}") {
            ins = ins.copy(sha256 = "s2", who = who ?: ins.who)
            text?.let { insText = it }
            SetupInstructionsSaved(ins, insFailed)
        }

    override suspend fun file(origin: String, accountId: String, file: String) = SetupAnswer.Ok(SetupFile("hand $accountId $file"))

    private suspend fun <T> answer(call: String, body: () -> T): SetupAnswer<T> {
        calls += call
        gate?.await()
        return failure ?: SetupAnswer.Ok(body())
    }

    override suspend fun create(origin: String, name: String, text: String, paths: List<String>?, who: SetupWho) =
        answer("create $name $paths") {
            rule = SetupRule("r2", name, "$name.md", paths = paths, who = who, rev = 1)
            this.text = text
            SetupRuleSaved(rule)
        }

    override suspend fun save(origin: String, id: String, rev: Int, text: String?, setPaths: Boolean, paths: List<String>?, who: SetupWho?) =
        answer("save $rev $text ${who != null}") {
            rule = rule.copy(rev = rev + 1, who = who ?: rule.who)
            this.text = text!!
            SetupRuleSaved(rule)
        }

    override suspend fun delete(origin: String, id: String, rev: Int) = answer("delete $id $rev") { SetupRuleDeleted(listOf("a")) }

    override suspend fun choose(origin: String, id: String, rev: Int, accountId: String, choice: String, sha256: String) =
        answer("choose $accountId $choice $sha256") {
            rule = rule.copy(targets = emptyList(), rev = rev + 1)
            SetupRuleChosen(rule, saved = rule.copy(id = "r9", name = "short-answers-own"))
        }

    override suspend fun adopt(origin: String, files: List<SetupAdoptFile>, who: SetupWho) =
        answer("adopt ${files.size} ${who.all}") {
            rule = rule.copy(who = who)
            SetupRuleSaved(rule)
        }
}

@OptIn(ExperimentalCoroutinesApi::class)
class SharedSetupControllerTest {
    private val api = FakeSetup()

    private fun run(body: suspend TestScope.(SharedSetupController) -> Unit) = runTest(UnconfinedTestDispatcher()) {
        val controller = SharedSetupController(api, "https://tether.example.test", backgroundScope)
        controller.refresh()
        body(controller)
    }

    private fun SharedSetupController.draft() = (page as SetupPage.Editor).draft
    private fun SharedSetupController.type(text: String) = edit { it.copy(text = text) }

    @Test fun aNewRuleTakesItsNameFromTheTextAndSavesForAll() = run { c ->
        c.openNew()
        assertFalse(c.canSave())
        c.type("Sempre responda em português, por favor. More.")
        assertEquals("sempre-responda-em-portugues-por", c.draft().name)
        c.save()
        assertEquals(listOf("create sempre-responda-em-portugues-por null"), api.calls)
        assertEquals("r2", c.draft().id)
        assertEquals(SetupStatus.Saved(2, 2), c.draft().status)
        assertFalse(c.draft().dirty)
    }

    @Test fun textTypedWhileASaveRunsIsKept() = run { c ->
        c.openRule("r1")
        c.type("first")
        api.gate = CompletableDeferred()
        c.save()
        assertTrue(c.draft().saving)
        c.type("first and more")
        api.gate!!.complete(Unit)
        assertEquals("first and more", c.draft().text)
        assertEquals("first", c.draft().base.text)
        assertEquals(4, c.draft().base.rev)
        assertNull(c.draft().status)
        assertTrue(c.draft().dirty && c.canSave())
    }

    @Test fun aConflictKeepsHisTextUntilHeChooses() = run { c ->
        c.openRule("r1")
        c.type("mine")
        api.failure = SetupAnswer.Failed(409, "stale", rev = 7, text = "theirs")
        api.rule = api.rule.copy(rev = 7)
        api.text = "theirs"
        c.save()
        assertEquals("mine", c.draft().text)
        assertEquals("theirs" to 7, c.draft().theirs?.let { it.text to it.rev })
        assertFalse(c.canSave())
        api.failure = null
        c.saveMine()
        assertEquals("save 7 mine false", api.calls.last())
        assertNull(c.draft().theirs)
    }

    @Test fun offlineKeepsTheTextAndSaysNotSaved() = run { c ->
        c.openRule("r1")
        c.type("mine")
        api.failure = SetupAnswer.Failed(0)
        c.save()
        assertEquals("mine", c.draft().text)
        assertEquals(SetupRefusal.Failed(null), c.draft().refused)
        assertTrue(c.canSave())
    }

    @Test fun leavingWithUnsavedTextAsksFirst() = run { c ->
        c.openRule("r1")
        c.type("mine")
        assertTrue(c.back())
        assertTrue(c.asking)
        c.keepEditing()
        assertEquals("mine", c.draft().text)
        c.back()
        c.discard()
        assertEquals(SetupPage.Library, c.page)
        assertFalse(c.back())
    }

    @Test fun backFromAPageWithNoDraftReturnsToTheList() = run { c ->
        c.openHand(HAND)
        assertTrue(c.back())
        assertEquals(SetupPage.Library, c.page)
        assertFalse(c.back())
    }

    @Test fun saveAndCloseStaysWhenTheSaveFails() = run { c ->
        c.openRule("r1")
        c.type("mine")
        api.failure = SetupAnswer.Failed(500, "write_failed")
        c.back()
        c.saveAndLeave()
        assertEquals("mine", c.draft().text)
        api.failure = null
        c.back()
        c.saveAndLeave()
        assertEquals(SetupPage.Library, c.page)
    }

    @Test fun choosingSendsWhatHeWasShownAndSaysWhereItWent() = run { c ->
        api.rule = api.rule.copy(targets = listOf(SetupTarget("b", "own", sha256 = "abc")))
        c.openRule("r1")
        c.choose("b", "shared", "abc")
        assertEquals("choose b shared abc", api.calls.last())
        assertEquals(SetupStatus.UsedShared("b", "short-answers-own"), c.draft().status)
    }

    @Test fun deleteGoesBackToTheListAndARefusedOneStays() = run { c ->
        c.openRule("r1")
        api.failure = SetupAnswer.Failed(500, "write_failed")
        c.delete()
        assertEquals(SetupRefusal.Failed(SetupKey.Write), c.draft().refused)
        api.failure = null
        c.delete()
        assertEquals("delete r1 3", api.calls.last())
        assertEquals(SetupPage.Library, c.page)
    }

    @Test fun anOlderServerHidesTheRow() {
        api.listFailure = SetupAnswer.Failed(404)
        run { c ->
            assertTrue(c.hidden)
            assertNull(c.view)
        }
    }

    @Test fun acceptingAnOfferOfEveryAccountSharesWithAll() = run { c ->
        c.accept(com.tether.app.client.SetupOffer("x.md", "s1", listOf("a", "b")))
        assertEquals("adopt 2 true", api.calls.last())
        assertEquals(SetupStatus.OfferDone("short-answers"), c.notice)
    }

    @Test fun sharedInstructionsSaveOnWhatWasReadAndNameTheAccountsMissed() = run { c ->
        api.insFailed = listOf(SetupFailedAccount("b", "unreadable"))
        c.openInstructions()
        assertEquals("Be brief.", c.draft().text)
        assertFalse(c.canSave())
        c.edit { it.copy(who = SetupWho.everyone(listOf("b")), listOpen = true) }
        c.save()
        assertEquals("ins s1 null [b]", api.calls.last())
        assertEquals("s2", c.draft().base.sha256)
        assertEquals(api.insFailed, c.draft().failed)
        assertFalse(c.draft().dirty)
        assertTrue(c.canSave())
        c.type("Be briefer.")
        c.save()
        assertEquals("ins s2 Be briefer. [b]", api.calls.last())
    }

    @Test fun instructionsWithNoFileCanBeSavedAndKeepWhatIsTypedMeanwhile() = run { c ->
        api.ins = api.ins.copy(exists = false, sha256 = null)
        api.insText = ""
        c.openInstructions()
        assertTrue(c.canSave())
        api.gate = CompletableDeferred()
        c.type("one")
        c.save()
        c.type("one two")
        api.gate!!.complete(Unit)
        // He ticked nothing: no ticks are sent.
        assertEquals("ins null one null", api.calls.last())
        assertEquals("one two", c.draft().text)
        assertTrue(c.draft().dirty)
        assertNull(c.draft().status)
    }

    @Test fun staleInstructionsSaveMineOnTheNewerFile() = run { c ->
        c.openInstructions()
        c.type("mine")
        api.failure = SetupAnswer.Failed(409, "stale", sha256 = "s9", text = "theirs")
        api.ins = api.ins.copy(sha256 = "s9")
        api.insText = "theirs"
        c.save()
        assertEquals("mine", c.draft().text)
        assertFalse(c.canSave())
        api.failure = null
        c.saveMine()
        assertEquals("ins s9 mine null", api.calls.last())
    }

    @Test fun aLockedLineComesBackTicked() = run { c ->
        c.openInstructions()
        c.edit { it.copy(who = SetupWho.everyone(listOf("b"))) }
        api.failure = SetupAnswer.Failed(409, "line_inline")
        c.save()
        assertEquals(SetupWho.everyone(), c.draft().who)
        assertEquals(SetupRefusal.Bar(SetupKey.LineInline), c.draft().refused)
    }

    @Test fun aHandMadeFileIsReadAndTakenOnlyWhenHeSays() = run { c ->
        c.openHand(HAND)
        assertEquals("hand a mine.md", (c.page as SetupPage.Hand).text)
        c.askShare(true)
        assertTrue((c.page as SetupPage.Hand).asking)
        assertTrue(api.calls.isEmpty())
        c.takeHand(SetupTake.All)
        assertEquals("adopt 2 true", api.calls.last())
        assertEquals(SetupStatus.Saved(2, 2), c.draft().status)
    }

    @Test fun choosingWhoGetsAHandMadeFileOpensTheTicks() = run { c ->
        c.openHand(HAND)
        c.takeHand(SetupTake.Choose)
        assertEquals("adopt 2 false", api.calls.last())
        assertTrue(c.draft().listOpen)
        assertNull(c.draft().status)
    }

    @Test fun editHereTakesOneCopyAndARefusalGoesBackToTheList() = run { c ->
        c.openHand(HAND)
        c.takeHand(SetupTake.Here)
        assertEquals("adopt 1 false", api.calls.last())
        assertEquals(SetupStatus.Managed, c.draft().status)
        c.back()
        c.openHand(HAND)
        api.failure = SetupAnswer.Failed(409, "file_changed")
        c.takeHand(SetupTake.Here)
        assertEquals(SetupPage.Library, c.page)
        assertEquals(SetupStatus.Refused(SetupRefusal.Bar(SetupKey.FileChanged)), c.notice)
    }

    @Test fun aLineThatCannotChangeLocksTheTick() {
        val work = api.accounts[0]
        assertEquals(SetupTick(true, true, listOf(SetupTickNote.Always)), tickRow(SetupWho.only(emptyList()), work, null, line = "always"))
        assertEquals(SetupTick(true, true, listOf(SetupTickNote.Inline)), tickRow(SetupWho.only(emptyList()), work, null, line = "inline"))
        assertEquals(SetupTick(true, true, listOf(SetupTickNote.Unreadable)), tickRow(SetupWho.everyone(), work, null, line = "unreadable"))
        assertEquals(SetupTick(true, false, listOf(SetupTickNote.Failed("link"))), tickRow(SetupWho.everyone(), work, null, line = "yes", failed = "link"))
    }

    @Test fun ticksAndLabelsAreTheWebs() {
        val accounts = api.accounts
        assertEquals(SetupWho.everyone(listOf("b")), tick(SetupWho.everyone(), "b", false))
        assertEquals(SetupWho.only(listOf("a", "b", "s")), tickLater(SetupWho.everyone(), false, accounts))
        assertEquals(SetupSaveLabel.Only(accounts[0]), saveLabel(SetupWho.only(listOf("a")), accounts))
        assertEquals(SetupGroup.Unused, groupOf(SetupWho.only(emptyList()), accounts))
        assertEquals(listOf("**/*.ts", "src/{a,b}/*"), typesPaths(".ts, src/{a,b}/*"))
    }
}

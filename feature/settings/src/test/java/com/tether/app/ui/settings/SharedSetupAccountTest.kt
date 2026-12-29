package com.tether.app.ui.settings

import com.tether.app.client.ClaudeSetupApi
import com.tether.app.client.SetupAccount
import com.tether.app.client.SetupAdoptFile
import com.tether.app.client.SetupAnswer
import com.tether.app.client.SetupHand
import com.tether.app.client.SetupInstructions
import com.tether.app.client.SetupLine
import com.tether.app.client.SetupOwn
import com.tether.app.client.SetupOwnReply
import com.tether.app.client.SetupRule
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

private val FROM = SetupFrom("credential:claude:a", "a")
private val ACCOUNTS = listOf(SetupAccount("a", "Work"), SetupAccount("b", "Home"))

private fun rule(id: String, who: SetupWho, vararg targets: SetupTarget) = SetupRule(id, id, "$id.md", who = who, rev = 3, targets = targets.toList())

private val HAND = SetupHand("a", "mine.md", "first", sha256 = "h1", adoptable = true)

private val VIEW = SetupView(
    1, 64, ACCOUNTS,
    listOf(
        rule("alpha", SetupWho.everyone()),
        rule("beta", SetupWho.everyone(), SetupTarget("a", "own", "x")),
        rule("gamma", SetupWho.everyone(), SetupTarget("a", "pending")),
        rule("delta", SetupWho.everyone(), SetupTarget("b", "error")),
        rule("solo", SetupWho.only(listOf("a"))),
    ),
    hand = listOf(HAND, HAND.copy(accountId = "b")),
    instructions = SetupInstructions(exists = true, sha256 = "s1", who = SetupWho.everyone(), accounts = listOf(SetupLine("a", "yes"))),
    own = listOf(SetupOwn("a", exists = true, lines = 1, sha256 = "o1")),
)

private class AccountSetupApi : ClaudeSetupApi by ClaudeSetupApi.Unavailable {
    var ownText = "Use the glossary."
    var editable = true
    var ownSha = VIEW.own[0].sha256
    var failure: SetupAnswer.Failed? = null
    var gate: CompletableDeferred<Unit>? = null
    val calls = mutableListOf<String>()

    private suspend fun <T> answer(call: String, body: () -> T): SetupAnswer<T> {
        calls += call
        gate?.await()
        return failure ?: SetupAnswer.Ok(body())
    }

    override suspend fun view(origin: String): SetupAnswer<SetupView> =
        SetupAnswer.Ok(VIEW.copy(own = listOf(VIEW.own[0].copy(editable = editable))))

    override suspend fun rule(origin: String, id: String) = SetupAnswer.Ok(SetupRuleReply(VIEW.rules.first { it.id == id }, "text"))

    override suspend fun own(origin: String, accountId: String) =
        SetupAnswer.Ok(SetupOwnReply(VIEW.own[0].copy(editable = editable, sha256 = ownSha), ownText))

    override suspend fun saveOwn(origin: String, accountId: String, base: String?, text: String) = answer("own $accountId $base $text") {
        ownText = text
        SetupOwnReply(VIEW.own[0].copy(sha256 = "o2"), text)
    }

    override suspend fun save(origin: String, id: String, rev: Int, text: String?, setPaths: Boolean, paths: List<String>?, who: SetupWho?) =
        answer("save $id $rev $text ${who?.all}") { SetupRuleSaved(VIEW.rules.first { it.id == id }) }

    override suspend fun adopt(origin: String, files: List<SetupAdoptFile>, who: SetupWho) =
        answer("adopt ${files.map { it.accountId }} ${who.all}") { SetupRuleSaved(VIEW.rules.first { it.id == "solo" }) }
}

@OptIn(ExperimentalCoroutinesApi::class)
class SharedSetupAccountTest {
    private val api = AccountSetupApi()

    private fun run(body: suspend TestScope.(SharedSetupController) -> Unit) = runTest(UnconfinedTestDispatcher()) {
        val controller = SharedSetupController(api, "https://tether.example.test", backgroundScope)
        controller.refresh()
        body(controller)
    }

    private fun SharedSetupController.draft() = (page as SetupPage.Editor).draft
    private fun SharedSetupController.type(text: String) = edit { it.copy(text = text) }
    private fun SharedSetupController.own() = fromAccount(FROM) { openOwn("a") }

    @Test
    fun `an account gets the shared rules that wait for it first`() {
        val setup = accountSetup(VIEW, "a")!!
        assertEquals(listOf("beta", "gamma", "alpha", "delta"), setup.shared.map { it.rule.id })
        assertEquals(listOf(SetupAccountState.Choose, SetupAccountState.Pending, null, null), setup.shared.map { it.state })
        assertEquals(listOf("solo"), setup.only.map { it.rule.id })
        assertEquals(listOf("mine.md"), setup.hand.map { it.file })
        assertTrue(setup.instructions)
        assertEquals(1, onlyHereCount(VIEW, "a"))
        assertEquals(0, onlyHereCount(VIEW, "b"))
        assertEquals(listOf("b", "a"), handCopies(VIEW, VIEW.hand[1]).accountIds)
    }

    @Test
    fun `own instructions open from the account, save from their sha256, and Back returns there`() = run { c ->
        c.own()
        assertEquals(SetupRoute.Setup, c.route)
        c.routed()
        assertEquals(SetupKind.Own, c.draft().kind)
        assertEquals("Use the glossary.", c.draft().text)
        assertFalse(c.canSave())
        c.type("Be formal.")
        c.save()
        assertEquals("own a o1 Be formal.", api.calls.last())
        assertEquals(SetupStatus.Saved(1, 1), c.draft().status)
        assertTrue(c.back())
        assertEquals(SetupRoute.Account(FROM.entity), c.route)
        assertEquals("own", c.cameBack)
        assertNull(c.from)
    }

    @Test
    fun `text typed while own instructions save is kept`() = run { c ->
        c.own()
        c.type("One.")
        api.gate = CompletableDeferred()
        c.save()
        c.type("One. Two.")
        api.gate!!.complete(Unit)
        assertEquals("One. Two.", c.draft().text)
        assertNull(c.draft().status)
        assertTrue(c.draft().dirty)
        assertEquals("o2", c.draft().base.sha256)
    }

    @Test
    fun `a stale own save offers the newer text and saves mine over its sha256`() = run { c ->
        c.own()
        c.type("Mine.")
        api.failure = SetupAnswer.Failed(409, "stale", sha256 = "o9", text = "Theirs.")
        api.ownText = "Theirs."
        api.ownSha = "o9"
        c.save()
        assertEquals("Theirs." to "o9", c.draft().theirs?.let { it.text to it.sha256 })
        api.failure = null
        c.saveMine()
        assertEquals("own a o9 Mine.", api.calls.last())
    }

    @Test
    fun `a read-only own file cannot be saved`() = run { c ->
        api.editable = false
        c.refresh()
        c.own()
        c.type("x")
        assertFalse(c.canSave())
    }

    @Test
    fun `a new rule from an account is for it alone and leaving asks nothing`() = run { c ->
        c.fromAccount(FROM) { c.openNew(SetupWho.only(listOf("a"))) }
        assertFalse(c.draft().dirty)
        c.back()
        assertFalse(c.asking)
        assertEquals(SetupRoute.Account(FROM.entity), c.route)
    }

    @Test
    fun `picking another page forgets where Back goes`() = run { c ->
        c.own()
        c.routed()
        c.moved()
        c.back()
        assertNull(c.route)
    }

    @Test
    fun `opening from an account over unsaved text asks first`() = run { c ->
        c.openNew()
        c.type("unsaved")
        c.own()
        assertTrue(c.asking)
        assertEquals("unsaved", c.draft().text)
        c.discard()
        assertEquals(SetupKind.Own, c.draft().kind)
        assertEquals(FROM, c.from)
    }

    @Test
    fun `Share with all accounts saves only the ticks and opens the rule as saved`() = run { c ->
        c.ask("solo")
        assertEquals("solo", c.sharing)
        c.shareRule(FROM, VIEW.rules.last())
        assertNull(c.sharing)
        assertEquals("save solo 3 null true", api.calls.last())
        assertEquals(SetupRoute.Setup, c.route)
        assertTrue(c.draft().status is SetupStatus.Saved)
        assertEquals(FROM, c.from)
    }

    @Test
    fun `a refused share stays on the account page with the reason`() = run { c ->
        api.failure = SetupAnswer.Failed(403)
        c.shareRule(FROM, VIEW.rules.last())
        assertNull(c.route)
        assertEquals(SetupPage.Library, c.page)
        assertEquals(SetupStatus.Refused(SetupRefusal.Bar(SetupKey.SignIn)), c.notice)
    }

    @Test
    fun `a share that lands after he moved on does not take the page`() = run { c ->
        api.gate = CompletableDeferred()
        c.shareHand(FROM, HAND, SetupTake.Here)
        c.moved()
        api.gate!!.complete(Unit)
        assertNull(c.route)
        assertEquals(SetupPage.Library, c.page)
    }

    @Test
    fun `Edit here takes only this account's copy`() = run { c ->
        c.shareHand(FROM, HAND, SetupTake.Here)
        assertEquals("adopt [a] false", api.calls.last())
        assertEquals(SetupStatus.Managed, c.draft().status)
    }
}

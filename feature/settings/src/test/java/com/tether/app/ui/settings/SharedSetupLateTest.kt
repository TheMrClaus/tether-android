package com.tether.app.ui.settings

import com.tether.app.client.ClaudeSetupApi
import com.tether.app.client.SetupAccount
import com.tether.app.client.SetupAdoptFile
import com.tether.app.client.SetupAnswer
import com.tether.app.client.SetupDone
import com.tether.app.client.SetupFile
import com.tether.app.client.SetupHand
import com.tether.app.client.SetupInstructions
import com.tether.app.client.SetupInstructionsReply
import com.tether.app.client.SetupInstructionsSaved
import com.tether.app.client.SetupOffer
import com.tether.app.client.SetupOwn
import com.tether.app.client.SetupOwnReply
import com.tether.app.client.SetupRule
import com.tether.app.client.SetupRuleChosen
import com.tether.app.client.SetupRuleDeleted
import com.tether.app.client.SetupRuleReply
import com.tether.app.client.SetupRuleSaved
import com.tether.app.client.SetupTarget
import com.tether.app.client.SetupView
import com.tether.app.client.SetupWho
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private val LATE_ACCOUNTS = listOf(SetupAccount("a", "Work"), SetupAccount("b", "Old"), SetupAccount("c", "Home"))
private val LATE_HAND = SetupHand("a", "mine.md", "first", sha256 = "h1", adoptable = true)
private val LATE_GROUP = SetupHandGroup("mine.md", "h1", listOf("a"), "first", null)
private val LATE_FROM = SetupFrom("credential:a", "a")
private val LATE_OFFER = SetupOffer("mine.md", "h1", listOf("a", "b"))

/** A server whose answer for one call can be held and, then, made to fail. A write happens when it is pressed. */
private class LateSetup : ClaudeSetupApi by ClaudeSetupApi.Unavailable {
    var rules = mapOf(
        "r1" to SetupRule("r1", "short", "short.md", who = SetupWho.everyone(), rev = 3),
        "r2" to SetupRule("r2", "other", "other.md", who = SetupWho.everyone(), rev = 1),
    )
    var texts = mapOf("r1" to "Keep answers short.", "r2" to "Second.")
    var ins = SetupInstructions(exists = true, sha256 = "s1", who = SetupWho.everyone())
    var insText = "Be brief."
    var ownText = "Own."

    /** What the chosen account's own file says, for "share-this". */
    var theirFile = "Work's own words."
    private var held: String? = null
    private var fails = false
    private var gate = CompletableDeferred<Unit>()
    val calls = mutableListOf<String>()
    var accounts = LATE_ACCOUNTS

    /** The ticks each write carried. */
    val sentWho = mutableListOf<SetupWho?>()

    fun hold(call: String, fail: Boolean = false) {
        held = call
        fails = fail
        gate = CompletableDeferred()
    }

    var failNext: SetupAnswer.Failed? = null
    var failCall: String? = null

    fun release() = gate.complete(Unit)

    /** The held call's own gate, to let it go after another is held. */
    fun listGate() = gate

    private suspend fun <T> reply(call: String, body: () -> T): SetupAnswer<T> {
        calls += call
        if (call == failCall) {
            failCall = null
            return failNext!!
        }
        val mine = call == held
        if (mine) held = null
        val failed = mine && fails
        val answer: SetupAnswer<T> = if (failed) SetupAnswer.Failed(500, "write_failed") else SetupAnswer.Ok(body())
        if (mine) gate.await()
        return answer
    }

    override suspend fun view(origin: String) = reply("view") {
        SetupView(
            1, 64 * 1024, accounts, rules.values.toList(), hand = listOf(LATE_HAND), instructions = ins,
            own = listOf(SetupOwn("a", exists = true, lines = 1, sha256 = "o1")),
        )
    }

    override suspend fun rule(origin: String, id: String) = reply("rule $id") { SetupRuleReply(rules.getValue(id), texts.getValue(id)) }

    override suspend fun instructions(origin: String) = reply("instructions") { SetupInstructionsReply(ins, insText) }

    override suspend fun own(origin: String, accountId: String) =
        reply("own") { SetupOwnReply(SetupOwn("a", exists = true, sha256 = "o1"), ownText) }

    override suspend fun file(origin: String, accountId: String, file: String) = reply("file") { SetupFile("file text") }

    override suspend fun create(origin: String, name: String, text: String, paths: List<String>?, who: SetupWho) = reply("create") {
        val rule = SetupRule("r9", name, "$name.md", paths = paths, who = who, rev = 1)
        rules = rules + ("r9" to rule)
        texts = texts + ("r9" to text)
        SetupRuleSaved(rule)
    }

    override suspend fun save(origin: String, id: String, rev: Int, text: String?, setPaths: Boolean, paths: List<String>?, who: SetupWho?) =
        reply("save".also { sentWho += who }) {
            val now = rules.getValue(id)
            val rule = now.copy(rev = now.rev + 1, who = who ?: now.who, paths = if (setPaths) paths else now.paths)
            rules = rules + (id to rule)
            text?.let { texts = texts + (id to it) }
            SetupRuleSaved(rule)
        }

    override suspend fun saveInstructions(origin: String, base: String?, text: String?, who: SetupWho?) = reply("saveInstructions".also { sentWho += who }) {
        ins = ins.copy(sha256 = "s2", who = who ?: ins.who)
        text?.let { insText = it }
        SetupInstructionsSaved(ins, emptyList())
    }

    override suspend fun saveOwn(origin: String, accountId: String, base: String?, text: String) = reply("saveOwn") {
        ownText = text
        SetupOwnReply(SetupOwn("a", exists = true, sha256 = "o2"), text)
    }

    override suspend fun delete(origin: String, id: String, rev: Int) = reply("delete") { SetupRuleDeleted(listOf("a")) }

    override suspend fun choose(origin: String, id: String, rev: Int, accountId: String, choice: String, sha256: String) = reply("choose") {
        var rule = rules.getValue(id).copy(rev = rev + 1, targets = emptyList())
        if (choice == "share-this") texts = texts + (id to theirFile)
        if (choice == "keep") rule = rule.copy(who = SetupWho.everyone(rule.who.except.orEmpty() + accountId))
        rules = rules + (id to rule)
        SetupRuleChosen(rule)
    }

    override suspend fun adopt(origin: String, files: List<SetupAdoptFile>, who: SetupWho) = reply("adopt") { SetupRuleSaved(rules.getValue("r2")) }

    override suspend fun dismiss(origin: String, file: String, sha256: String) = reply("dismiss") { SetupDone(true) }
}

@OptIn(ExperimentalCoroutinesApi::class)
class SharedSetupLateTest {
    private fun run(body: suspend (SharedSetupController, LateSetup) -> Unit) = runTest(UnconfinedTestDispatcher()) {
        val api = LateSetup()
        val controller = SharedSetupController(api, "https://tether.example.test", backgroundScope)
        controller.refresh()
        body(controller, api)
    }

    private fun SharedSetupController.draft() = (page as SetupPage.Editor).draft
    private fun SharedSetupController.type(text: String) = edit { it.copy(text = text) }

    private class Late(
        val name: String,
        val call: String,
        val before: (SharedSetupController, LateSetup) -> Unit = { _, _ -> },
        val press: (SharedSetupController) -> Unit,
    )

    private val dirtyRule: (SharedSetupController, LateSetup) -> Unit = { c, _ ->
        c.openRule("r1")
        c.edit { it.copy(text = "mine") }
    }

    private val table = listOf(
        Late("open a rule", "rule r1") { it.openRule("r1") },
        Late("open the list read of a rule", "view") { it.openRule("r1") },
        Late("open instructions", "instructions") { it.openInstructions() },
        Late("open own", "own") { it.openOwn("a") },
        Late("open a hand file", "file") { it.openHand(LATE_GROUP) },
        Late("create", "create", { c, _ ->
            c.openNew()
            c.edit { it.copy(text = "brand new") }
        }) { it.save() },
        Late("save a rule", "save", dirtyRule) { it.save() },
        Late("list read after a save", "view", dirtyRule) { it.save() },
        Late("save instructions", "saveInstructions", { c, _ ->
            c.openInstructions()
            c.edit { it.copy(text = "mine") }
        }) { it.save() },
        Late("save own", "saveOwn", { c, _ ->
            c.openOwn("a")
            c.edit { it.copy(text = "mine") }
        }) { it.save() },
        Late("stale reread", "rule r1", { c, api ->
            dirtyRule(c, api)
            api.failCall = "save"
            api.failNext = SetupAnswer.Failed(409, "stale", rev = 4, text = "theirs")
        }) { it.save() },
        Late("choose", "choose", dirtyRule) { it.choose("a", "shared", "x") },
        Late("choose reread", "rule r1", dirtyRule) { it.choose("a", "shared", "x") },
        Late("delete", "delete", dirtyRule) { it.delete() },
        Late("save and close", "save", dirtyRule) {
            it.back()
            it.saveAndLeave()
        },
        Late("open the other rule", "rule r2", dirtyRule) {
            it.openOther("r2")
            it.discard()
        },
        Late("share a rule", "save") { it.shareRule(LATE_FROM, SetupRule("r1", "short", "short.md", who = SetupWho.everyone(), rev = 3)) },
        Late("share a rule, then open it", "rule r1") { it.shareRule(LATE_FROM, SetupRule("r1", "short", "short.md", who = SetupWho.everyone(), rev = 3)) },
        Late("share a hand file", "adopt") { it.shareHand(LATE_FROM, LATE_HAND, SetupTake.All) },
        Late("edit here from an account", "adopt") { it.shareHand(LATE_FROM, LATE_HAND, SetupTake.Here) },
        Late("take a hand file on its page", "adopt", { c, _ -> c.openHand(LATE_GROUP) }) { it.takeHand(SetupTake.All) },
        Late("accept an offer", "adopt") { it.accept(LATE_OFFER) },
        Late("dismiss an offer", "dismiss") { it.dismiss(LATE_OFFER) },
        Late("show own text", "file", { c, api ->
            api.rules = api.rules + ("r1" to api.rules.getValue("r1").copy(targets = listOf(SetupTarget("a", "own", "x"))))
            c.openRule("r1")
        }) { it.showOwn("a") { _, said -> said } },
    )

    /** Every row: press, he goes on to a new draft and types, then the answer lands (and again with a failure). */
    @Test
    fun `a late answer never touches a newer draft`() {
        val broken = mutableListOf<String>()
        for (row in table) {
            for (fail in listOf(false, true)) {
                run { c, api ->
                    row.before(c, api)
                    api.hold(row.call, fail)
                    row.press(c)
                    c.routed()
                    c.openNew()
                    c.type("newer draft")
                    val serial = c.draft().serial
                    api.release()
                    val now = (c.page as? SetupPage.Editor)?.draft
                    val wrong = buildList {
                        if (now?.serial != serial || now.text != "newer draft") add("draft replaced: ${c.page}")
                        if (now?.saving == true) add("stuck saving")
                        if (c.route != null) add("moved to ${c.route}")
                        if (c.notice != null) add("notice ${c.notice}")
                        if (c.busy) add("busy")
                        if (c.asking) add("asking")
                    }
                    if (wrong.isNotEmpty()) broken += "${row.name}${if (fail) " (failed)" else ""}: $wrong"
                }
            }
        }
        assertEquals(emptyList<String>(), broken)
    }

    @Test
    fun `the row he picked last wins`() = run { c, api ->
        api.hold("rule r1")
        c.openRule("r1")
        c.openRule("r2")
        api.release()
        assertEquals("r2", c.draft().id)
    }

    @Test
    fun `an older list never replaces a newer one`() = run { c, api ->
        api.hold("view")
        c.refresh()
        api.rules = api.rules - "r2"
        c.refresh()
        api.release()
        assertEquals(listOf("r1"), c.view!!.rules.map { it.id })
    }

    @Test
    fun `a failed list read never hides an open draft`() = run { c, api ->
        c.openRule("r1")
        c.type("mine")
        api.failCall = "view"
        api.failNext = SetupAnswer.Failed(404)
        c.refresh()
        assertTrue(c.view != null && !c.hidden)
        assertEquals("mine", c.draft().text)
    }

    /** Review 2, first reproduction: the hand-made text he just shared must survive his Save. */
    @Test
    fun `after Share this version a Save keeps the shared text and his tick`() = run { c, api ->
        api.rules = api.rules + ("r1" to api.rules.getValue("r1").copy(who = SetupWho.everyone(listOf("b")), targets = listOf(SetupTarget("a", "own", "x"))))
        c.openRule("r1")
        c.edit { it.copy(who = SetupWho.everyone()) }
        c.choose("a", "share-this", "x")
        assertEquals("Work's own words.", c.draft().text)
        c.save()
        assertEquals("Work's own words.", api.texts.getValue("r1"))
        assertTrue(api.rules.getValue("r1").who.includes("b"))
    }

    @Test
    fun `after Keep mine a Save does not put that account back`() = run { c, api ->
        api.rules = api.rules + ("r1" to api.rules.getValue("r1").copy(who = SetupWho.everyone(listOf("b")), targets = listOf(SetupTarget("a", "own", "x"))))
        c.openRule("r1")
        c.edit { it.copy(who = SetupWho.everyone()) }
        c.choose("a", "keep", "x")
        c.save()
        assertEquals(SetupWho.everyone(listOf("a")).includes("a"), api.rules.getValue("r1").who.includes("a"))
        assertTrue(api.rules.getValue("r1").who.includes("b"))
    }

    /** Review 2, second reproduction: Share with all, then Add and type before the answer. */
    @Test
    fun `a late share never replaces the rule he started meanwhile`() = run { c, api ->
        api.hold("save")
        c.shareRule(LATE_FROM, api.rules.getValue("r1"))
        c.fromAccount(LATE_FROM) { c.openNew(SetupWho.only(listOf("a"))) }
        c.type("only here")
        c.routed()
        api.release()
        assertNull(c.draft().id)
        assertEquals("only here", c.draft().text)
    }

    /** Review 3: he left a draft without the question (another page), then opens something from the account. */
    @Test
    fun `every open from an account asks before it drops unsaved text`() {
        val opens = listOf<Pair<String, (SharedSetupController) -> Unit>>(
            "add only here" to { c -> c.fromAccount(LATE_FROM) { c.openNew(SetupWho.only(listOf("a"))) } },
            "a row" to { c -> c.fromAccount(LATE_FROM) { c.openRule("r2") } },
            "own instructions" to { c -> c.fromAccount(LATE_FROM) { c.openOwn("a") } },
            "edit here" to { c -> c.shareHand(LATE_FROM, LATE_HAND, SetupTake.Here) },
            "share a file" to { c -> c.shareHand(LATE_FROM, LATE_HAND, SetupTake.All) },
            "share a rule" to { c -> c.shareRule(LATE_FROM, SetupRule("r2", "other", "other.md", who = SetupWho.everyone(), rev = 1)) },
        )
        val broken = mutableListOf<String>()
        for ((name, open) in opens) {
            run { c, api ->
                c.openRule("r1")
                c.type("unsaved")
                c.moved()
                open(c)
                if (!c.asking || c.draft().text != "unsaved" || "adopt" in api.calls || "save" in api.calls) {
                    broken += "$name: asking=${c.asking} ${api.calls}"
                } else {
                    c.discard()
                    if (c.page is SetupPage.Editor && (c.draft().text == "unsaved")) broken += "$name: discard did nothing"
                }
            }
        }
        assertEquals(emptyList<String>(), broken)
    }

    @Test
    fun `use the new version keeps what only he changed`() = run { c, api ->
        c.openRule("r1")
        c.type("mine")
        c.edit { it.copy(who = SetupWho.everyone(listOf("b"))) }
        api.texts = api.texts + ("r1" to "theirs")
        api.rules = api.rules + ("r1" to api.rules.getValue("r1").copy(rev = 7))
        api.failCall = "save"
        api.failNext = SetupAnswer.Failed(409, "stale", rev = 7, text = "theirs")
        c.save()
        assertEquals("mine", c.draft().text)
        c.useTheirs()
        assertEquals("theirs", c.draft().text)
        assertEquals(SetupWho.everyone(listOf("b")), c.draft().who)
        assertEquals(7, c.draft().base.rev)
        assertNull(c.draft().theirs)
    }

    @Test
    fun `an unread newer version blocks writes until it is read`() = run { c, api ->
        c.openRule("r1")
        c.type("mine")
        api.hold("rule r1", fail = true)
        api.failCall = "save"
        api.failNext = SetupAnswer.Failed(409, "stale", rev = 7, text = "theirs")
        c.save()
        api.release()
        assertTrue(c.draft().theirs != null && !c.canSave() && !c.draft().saving)
        c.delete()
        c.choose("a", "keep", "x")
        assertTrue("delete" !in api.calls && "choose" !in api.calls)
        api.texts = api.texts + ("r1" to "theirs, unseen")
        api.rules = api.rules + ("r1" to api.rules.getValue("r1").copy(rev = 7))
        // The first press reads the version he has not seen and asks again.
        c.saveMine()
        assertEquals("theirs, unseen", api.texts.getValue("r1"))
        assertEquals("theirs, unseen", c.draft().theirs?.text)
        assertEquals("mine", c.draft().text)
        c.saveMine()
        assertEquals("mine", api.texts.getValue("r1"))
    }

    @Test
    fun `nothing can be typed while a rule is deleted, and a new rule keeps its name while it is made`() = run { c, api ->
        c.openRule("r1")
        api.hold("delete", fail = true)
        c.delete()
        c.type("typed during delete")
        api.release()
        assertEquals("Keep answers short.", c.draft().text)
        c.openNew()
        c.type("first words")
        val name = c.draft().name
        api.hold("create")
        c.save()
        c.edit { it.copy(name = "renamed", nameTouched = true) }
        c.type("different words")
        assertEquals(name, c.draft().name)
        api.release()
        assertEquals("different words", c.draft().text)
        assertEquals("r9", c.draft().id)
    }

    @Test
    fun `Cancel during Save and close leaves no question behind`() = run { c, api ->
        for (other in listOf(false, true)) {
            c.openRule("r1")
            c.type("mine $other")
            api.hold("save")
            if (other) c.openOther("r2") else c.back()
            c.saveAndLeave()
            c.back()
            assertTrue(c.asking)
            api.release()
            assertTrue("other=$other", !c.asking)
        }
    }

    @Test
    fun `the list read after a save never releases the next write`() = run { c, api ->
        c.openRule("r1")
        c.type("first")
        api.hold("view")
        c.save()
        val listRead = api.listGate()
        api.hold("delete")
        c.delete()
        listRead.complete(Unit)
        assertTrue(c.draft().saving && c.draft().deleting)
        api.release()
    }

    @Test
    fun `instructions that cannot be opened from an account show why and forget the way back`() = run { c, api ->
        c.openRule("r1")
        api.failCall = "instructions"
        api.failNext = SetupAnswer.Failed(500, "read_failed")
        c.fromAccount(LATE_FROM) { c.openInstructions() }
        assertEquals(SetupPage.Library, c.page)
        assertNull(c.from)
        assertTrue(c.notice != null)
    }

    @Test
    fun `the shared instructions send their ticks only when one changed`() = run { c, api ->
        c.openInstructions()
        c.type("Be very brief.")
        c.save()
        c.edit { it.copy(who = SetupWho.everyone(listOf("b"))) }
        c.save()
        assertEquals(listOf(null, SetupWho.everyone(listOf("b"))), api.sentWho)
    }

    @Test
    fun `a write refused for a removed account goes once more without it`() = run { c, api ->
        c.openRule("r1")
        c.edit { it.copy(text = "mine", who = SetupWho.only(listOf("a", "b"))) }
        api.accounts = LATE_ACCOUNTS.filterNot { it.id == "b" }
        api.failCall = "save"
        api.failNext = SetupAnswer.Failed(400, "unknown_account")
        c.save()
        assertEquals(listOf(SetupWho.only(listOf("a", "b")), SetupWho.only(listOf("a"))), api.sentWho)
        assertNull(c.draft().refused)
        assertEquals(false, c.draft().dirty)
    }

    @Test
    fun `an account the list no longer has leaves the ticks, and no write is repeated without cause`() = run { c, api ->
        c.openRule("r1")
        c.edit { it.copy(text = "mine", who = SetupWho.everyone(listOf("b"))) }
        api.accounts = LATE_ACCOUNTS.filterNot { it.id == "b" }
        c.refresh()
        assertEquals(SetupWho.everyone(), c.draft().who)
        api.failCall = "save"
        api.failNext = SetupAnswer.Failed(400, "unknown_account")
        c.save()
        assertEquals(1, api.calls.count { it == "save" })
        assertTrue(c.draft().refused != null)
        assertEquals(false, c.draft().saving)
    }

    @Test
    fun `a rule whose only account was removed is not saved for nobody, he ticks again first`() = run { c, api ->
        c.openRule("r1")
        c.edit { it.copy(text = "mine", who = SetupWho.only(listOf("b"))) }
        api.accounts = LATE_ACCOUNTS.filterNot { it.id == "b" }
        c.refresh()
        assertEquals(false, c.canSave())
        c.save()
        assertTrue(api.sentWho.isEmpty())
        assertEquals("mine", c.draft().text)
        c.edit { it.copy(who = SetupWho.only(listOf("a"))) }
        c.save()
        assertEquals(listOf(SetupWho.only(listOf("a"))), api.sentWho)
    }

    @Test
    fun `a write refused because its only account was removed is not sent again for nobody`() = run { c, api ->
        c.openRule("r1")
        c.edit { it.copy(text = "mine", who = SetupWho.only(listOf("b"))) }
        api.accounts = LATE_ACCOUNTS.filterNot { it.id == "b" }
        api.failCall = "save"
        api.failNext = SetupAnswer.Failed(400, "unknown_account")
        c.save()
        assertEquals(listOf(SetupWho.only(listOf("b"))), api.sentWho)
        assertEquals("mine", c.draft().text)
        assertEquals(false, c.draft().saving)
        assertEquals(false, c.canSave())
    }

    @Test
    fun `own text of a removed account is not saved`() = run { c, api ->
        c.openOwn("a")
        c.type("mine")
        api.accounts = LATE_ACCOUNTS.filterNot { it.id == "a" }
        c.refresh()
        assertEquals(false, c.canSave())
        c.save()
        assertEquals(0, api.calls.count { it == "saveOwn" })
        assertEquals("mine", c.draft().text)
    }

    @Test
    fun `own text of a removed account held while Settings were closed is gone, not unread`() = run { c, api ->
        c.openOwn("a")
        c.type("mine")
        api.accounts = LATE_ACCOUNTS.filterNot { it.id == "a" }
        api.failCall = "own"
        api.failNext = SetupAnswer.Failed(400, "unknown_account")
        c.closed()
        c.returned()
        assertNull(c.draft().theirs)
        assertEquals("mine", c.draft().text)
        assertEquals(false, c.canSave())
    }

    @Test
    fun `a draft held while Settings were closed is read against the server once`() = run { c, api ->
        c.openRule("r1")
        c.type("mine")
        c.returned()
        c.closed()
        c.returned()
        assertNull(c.draft().theirs)
        api.rules = api.rules + ("r1" to api.rules.getValue("r1").copy(rev = 4))
        api.texts = api.texts + ("r1" to "Changed elsewhere.")
        c.closed()
        c.returned()
        c.returned()
        assertEquals("mine", c.draft().text)
        assertEquals("Changed elsewhere.", c.draft().theirs?.text)
        assertEquals(false, c.canSave())
        assertEquals(3, api.calls.count { it == "rule r1" })
        assertTrue(api.sentWho.isEmpty())
    }

    @Test
    fun `a draft outlives the sign-in and only another server drops it`() {
        val main = StandardTestDispatcher()
        Dispatchers.setMain(main)
        try {
            val identities = MutableStateFlow(GitHubIdentity("https://tether.example.test", 1))
            val vm = SharedSetupViewModel(LateSetup(), identities.value, identities)
            fun sign(origin: String?, credential: Long) {
                identities.value = GitHubIdentity(origin, credential)
                main.scheduler.runCurrent()
            }
            val first = vm.controller!!
            first.refresh()
            main.scheduler.runCurrent()
            first.openNew()
            first.type("half written")
            sign(null, 2)
            sign("https://tether.example.test", 3)
            assertSame(first, vm.controller)
            assertEquals("half written", first.draft().text)
            sign(null, 4)
            sign("https://other.example.test", 5)
            assertNotSame(first, vm.controller)
            assertEquals(SetupPage.Library, vm.controller!!.page)
        } finally {
            Dispatchers.resetMain()
        }
    }
}

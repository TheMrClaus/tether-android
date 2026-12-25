package com.tether.app.ui.settings

import kotlinx.coroutines.awaitCancellation
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.ExperimentalComposeUiApi
import android.view.inputmethod.EditorInfo
import android.text.InputType
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.width
import com.tether.app.client.ClaudeLoginLink
import com.tether.app.client.EngineCard
import com.tether.app.client.ProviderCliAccountStatus
import com.tether.app.client.ProviderCliActionAck
import com.tether.app.client.ProviderCliJson
import com.tether.app.client.ProviderCliLoginState
import com.tether.app.client.ProviderCliOverview
import com.tether.app.client.ProviderCliSource
import com.tether.app.client.SecurityResult
import com.tether.app.ui.theme.ThemeMode
import com.tether.app.ui.theme.TetherTheme
import com.tether.app.ui.theme.VisualStyle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

private const val ORIGIN = ServerFixtures.ORIGIN

private fun overviewOf(extra: String = "", accounts: String = "", installed: Boolean = true, id: String = "codex"): ProviderCliOverview =
    ProviderCliJson.overview(
        Json.parseToJsonElement(
            """{"providers":[{"id":"$id","label":"Codex CLI","binaryName":"$id","supportsOAuth":true,"supportsApiKey":true,
            "defaultApiKeyVar":"OPENAI_API_KEY","lastCheckedAt":1,"detected":{"found":$installed,"source":"${if (installed) "path" else "not found"}"},
            "accounts":[$accounts]$extra}]}""",
        ).jsonObject,
    )!!

private fun account(imported: Boolean = false, folder: String = "") =
    """{"id":"work","label":"Work","authKind":"oauth","managed":true,"imported":$imported,"loggedIn":true,"configDir":"$folder"}"""

private val ACK = SecurityResult.Ok(ProviderCliActionAck(true, null), ORIGIN, null)

private class FakeCli(var answer: SecurityResult<ProviderCliOverview>) : ProviderCliSource by ProviderCliSource.Unavailable {
    var start = ProviderCliLoginState(true, "awaiting-code", null, null, null, null)
    var poll = ProviderCliLoginState(true, "awaiting-code", null, null, null, null)
    var reads = 0
    var installs = 0
    override suspend fun overview(origin: String, forceRefresh: Boolean) = answer.also { reads++ }
    override suspend fun installOrUpdate(origin: String, provider: String, action: String): SecurityResult<ProviderCliActionAck> {
        installs++
        kotlinx.coroutines.delay(1_000)
        return SecurityResult.Ok(ProviderCliActionAck(true, null), ORIGIN, null)
    }
    override suspend fun startLogin(origin: String, provider: String, accountId: String, subProvider: String?): SecurityResult<ProviderCliLoginState> =
        SecurityResult.Ok(start, ORIGIN, null)
    var polls = 0
    override suspend fun pollLogin(origin: String, provider: String, accountId: String): SecurityResult<ProviderCliLoginState> =
        SecurityResult.Ok(poll, ORIGIN, null).also { polls++ }
    var logouts = 0
    var hangAdd = false
    var logout: SecurityResult<ProviderCliActionAck> = ACK
    var removes = 0
    var remove: SecurityResult<ProviderCliActionAck> = ACK
    var hangRemove = false
    var statuses = 0
    val logoutTargets = mutableListOf<String?>()
    override suspend fun logoutAccount(origin: String, provider: String, accountId: String, subProvider: String?) =
        logout.also { logouts++; logoutTargets += subProvider }
    override suspend fun removeAccount(origin: String, provider: String, accountId: String): SecurityResult<ProviderCliActionAck> {
        removes++
        return if (hangRemove) awaitCancellation() else remove
    }
    override suspend fun accountStatus(origin: String, provider: String, accountId: String): SecurityResult<ProviderCliAccountStatus> =
        SecurityResult.Ok(ProviderCliAccountStatus(true, true, null, null, null, null), ORIGIN, null).also { statuses++ }
    override suspend fun addAccount(
        origin: String, provider: String, label: String, authKind: String, apiKey: String?, apiKeyEnvVar: String?, subProvider: String?,
    ) = if (hangAdd) awaitCancellation() else ProviderCliSource.Unavailable.addAccount(origin, provider, label, authKind, apiKey, apiKeyEnvVar, subProvider)
    override suspend fun submitLoginCode(origin: String, provider: String, accountId: String, code: String): SecurityResult<ProviderCliActionAck> =
        SecurityResult.Ok(ProviderCliActionAck(false, "Bad code."), ORIGIN, null)
}

private fun ok(o: ProviderCliOverview) = FakeCli(SecurityResult.Ok(o, ORIGIN, null))

private fun controllerFor(source: ProviderCliSource) =
    ProviderCliController(source, ORIGIN, CoroutineScope(Dispatchers.Unconfined)).also { it.load() }

@OptIn(ExperimentalCoroutinesApi::class)
class ProvidersLoginControllerTest {
    private val source = ok(overviewOf(accounts = account()))

    @Test fun anInstallScansTheHost() = runTest {
        val c = ProviderCliController(source, ORIGIN, backgroundScope)
        var scans = 0
        c.onHostChanged = { scans++ }
        c.installOrUpdate("codex", "install")
        advanceTimeBy(2_000)
        runCurrent()
        assertTrue(scans >= 1)
    }

    @Test fun aDoublePressSendsOneInstall() = runTest {
        val c = ProviderCliController(source, ORIGIN, backgroundScope)
        c.installOrUpdate("codex", "install")
        c.installOrUpdate("codex", "install")
        runCurrent()
        assertEquals(1, source.installs)
    }

    @Test fun anInstallIsOnlyFollowedWhileTheSectionIsStartedAndBacksOff() = runTest {
        source.answer = SecurityResult.Ok(overviewOf(extra = ""","installJob":{"phase":"running"}"""), ORIGIN, null)
        val c = ProviderCliController(source, ORIGIN, backgroundScope)
        c.setVisible(true)
        c.load()
        runCurrent()
        c.setVisible(false)
        advanceTimeBy(60_000)
        assertEquals(1, source.reads)
        c.setVisible(true)
        runCurrent()
        source.answer = SecurityResult.Unavailable(null, ORIGIN)
        advanceTimeBy(60_000)
        assertTrue("reads ${source.reads}", source.reads in 3..10)
    }

    @Test fun aControllerNeverShownDoesNotFollowAnInstall() = runTest {
        source.answer = SecurityResult.Ok(overviewOf(extra = ""","installJob":{"phase":"running"}"""), ORIGIN, null)
        val c = ProviderCliController(source, ORIGIN, backgroundScope)
        c.load()
        runCurrent()
        advanceTimeBy(60_000)
        runCurrent()
        assertEquals(1, source.reads)
    }

    /** Web a5258c3b `runAccountAction`: the server's sentence, else its status, else that it did not answer. */
    @Test fun aFailedSignOutSaysTheWebsWordsAndReloadsNothing() = runTest {
        val c = ProviderCliController(source, ORIGIN, backgroundScope)
        c.load()
        runCurrent()
        val owner = SecurityResult.OwnerSignInNeeded(ORIGIN).also { it.message = "This needs an owner sign-in here." }
        mapOf(
            SecurityResult.Refused(409, "In use.", ORIGIN) to "In use.",
            SecurityResult.Refused(500, "", ORIGIN) to "(500)",
            owner to "This needs an owner sign-in here.",
            SecurityResult.SignedOut(ORIGIN) to "(401)",
            SecurityResult.Unavailable(502, ORIGIN) to "(502)",
            SecurityResult.Unavailable(null, ORIGIN) to "The server did not answer.",
            SecurityResult.Ok(ProviderCliActionAck(false, "Not that one."), ORIGIN, null) to "Not that one.",
        ).forEach { (answer, words) ->
            source.logout = answer
            c.logoutAccount("codex", "work")
            runCurrent()
            assertEquals("Could not sign out. $words", c.rowErrors["codex:work"])
        }
        assertEquals("the overview was read again", 1, source.reads)
        assertEquals("the account was checked", 0, source.statuses)
        assertEquals(null, c.error)
        assertEquals(null, c.accountError)
        source.logout = ACK
        c.logoutAccount("codex", "work")
        runCurrent()
        assertEquals(2, source.reads)
        assertEquals(1, source.statuses)
    }

    @Test fun theNextTryClearsTheRowsErrorBeforeItIsAnswered() = runTest {
        val c = ProviderCliController(source, ORIGIN, backgroundScope)
        source.remove = SecurityResult.Refused(409, "In use.", ORIGIN)
        c.removeAccount("codex", "work")
        runCurrent()
        assertEquals("Could not remove the account. In use.", c.rowErrors["codex:work"])
        assertEquals(0, source.reads)
        source.hangRemove = true
        c.removeAccount("codex", "work")
        runCurrent()
        assertEquals(null, c.rowErrors["codex:work"])
    }

    @Test fun aRefusedStartStaysOnScreen() = runTest {
        source.start = ProviderCliLoginState(false, "error", null, null, null, "Install the codex CLI first.")
        source.poll = ProviderCliLoginState(true, "idle", null, null, null, null)
        val c = ProviderCliController(source, ORIGIN, backgroundScope)
        c.startLogin("codex", "work")
        advanceTimeBy(5_000)
        runCurrent()
        assertEquals("Install the codex CLI first.", c.logins["codex:work"]?.error)
    }

    @Test fun aSubmitErrorAndTheCodeSurviveThePoll() = runTest {
        val c = ProviderCliController(source, ORIGIN, backgroundScope)
        c.setVisible(true)
        c.load()
        runCurrent()
        val form = c.formFor(c.overview!!.providers.single())
        c.startLogin("codex", "work")
        runCurrent()
        form.codes["work"] = "abc"
        c.submitLoginCode("codex", "work", "abc")
        advanceTimeBy(5_000)
        runCurrent()
        assertEquals("Bad code.", c.logins["codex:work"]?.error)
        assertEquals("abc", form.codes["work"])
        source.poll = ProviderCliLoginState(true, "idle", null, null, null, null)
        advanceTimeBy(2_000)
        runCurrent()
        assertEquals("error", c.logins["codex:work"]?.status)
    }
}

/** Web providers-settings.tsx:588-625: the sign-in poll is cleared when the section unmounts. */
@OptIn(ExperimentalCoroutinesApi::class)
class ProvidersLoginPollTest {
    private val source = ok(overviewOf(accounts = account()))

    private suspend fun kotlinx.coroutines.test.TestScope.signingIn(): Pair<ProviderCliController, ProviderCliForm> {
        val c = ProviderCliController(source, ORIGIN, backgroundScope)
        c.setVisible(true)
        c.load()
        runCurrent()
        val form = c.formFor(c.overview!!.providers.single())
        c.startLogin("codex", "work")
        advanceTimeBy(5_000)
        runCurrent()
        return c to form
    }

    @Test fun aStoppedSectionPollsNothingAndReadsAtOnceWhenItIsBack() = runTest {
        val (c, form) = signingIn()
        form.codes["work"] = "abc"
        val shown = source.polls
        assertTrue("polled while shown: $shown", shown >= 1)
        c.setVisible(false)
        advanceTimeBy(60_000)
        runCurrent()
        assertEquals("polls while stopped", shown, source.polls)
        c.setVisible(true)
        runCurrent()
        assertEquals("one read at once on return", shown + 1, source.polls)
        assertEquals("awaiting-code", c.logins["codex:work"]?.status)
        assertEquals("abc", form.codes["work"])
        source.poll = ProviderCliLoginState(false, "success", null, null, null, null)
        advanceTimeBy(1_500)
        runCurrent()
        assertEquals("success", c.logins["codex:work"]?.status)
    }

    @Test fun leavingAndComingBackSeveralTimesKeepsOneLoop() = runTest {
        val (c, _) = signingIn()
        repeat(4) {
            c.setVisible(false)
            advanceTimeBy(10_000)
            runCurrent()
            c.setVisible(true)
            runCurrent()
        }
        val start = source.polls
        advanceTimeBy(15_000)
        runCurrent()
        assertEquals("one poll every 1.5 s", 10, source.polls - start)
    }

    @Test fun cancelWhileStoppedEndsThePoll() = runTest {
        val (c, _) = signingIn()
        c.setVisible(false)
        advanceTimeBy(10_000)
        runCurrent()
        c.cancelLogin("codex", "work")
        runCurrent()
        val before = source.polls
        c.setVisible(true)
        advanceTimeBy(15_000)
        runCurrent()
        assertEquals(before, source.polls)
        assertEquals(null, c.logins["codex:work"])
    }

    @Test fun aServerSwitchWhileStoppedEndsThePoll() = runTest {
        val (c, _) = signingIn()
        c.setVisible(false)
        advanceTimeBy(10_000)
        runCurrent()
        c.close()
        val before = source.polls
        c.setVisible(true)
        advanceTimeBy(15_000)
        runCurrent()
        assertEquals(before, source.polls)
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp-mdpi")
class ProvidersSettingsSectionTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private var binding by mutableStateOf(ProviderCliBinding.None)
    private var selected by mutableStateOf<String?>(null)
    private var shown by mutableStateOf(true)
    private var server by mutableStateOf(ServerSettingsBinding.None)
    private val opened = mutableListOf<ClaudeLoginLink>()
    /** What the focused field asked of the keyboard. */
    @Volatile private var editor: EditorInfo? = null

    /** Whether the phone opens the sign-in link. */
    private var opens = true

    private fun show(source: ProviderCliSource, provider: String? = "codex", protocol: Int? = 194): ProviderCliController {
        val c = controllerFor(source)
        binding = ProviderCliBinding(c, { opened += it; opens }, protocol)
        selected = provider
        rule.setContent {
            InterceptPlatformTextInput({ request, _ ->
                editor = EditorInfo().also { request.createInputConnection(it) }
                awaitCancellation()
            }) {
            TetherTheme(ThemeMode.Light, VisualStyle.LiquidGlass) {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    if (shown) {
                        ProvidersSettingsSection(binding, selected, {}, {}, {}, server, ClaudeAccountsBinding.None, narrow = true)
                    }
                }
            }
            }
        }
        rule.waitForIdle()
        return c
    }

    private fun tag(t: String) = rule.onNodeWithTag(t, useUnmergedTree = true)
    private fun count(t: String) = rule.onAllNodesWithTag(t, useUnmergedTree = true).fetchSemanticsNodes().size
    private fun countText(t: String) = rule.onAllNodes(androidx.compose.ui.test.hasText(t, substring = true), useUnmergedTree = true).fetchSemanticsNodes().size
    private fun countNamed(t: String) = rule.onAllNodes(hasContentDescription(t), useUnmergedTree = true).fetchSemanticsNodes().size

    @Test fun aLoadFailureOffersRetryAndNoEmptyGroups() {
        val source = FakeCli(SecurityResult.Unavailable(null, ORIGIN))
        show(source, provider = null)
        assertEquals(1, count(ProviderCliTags.Retry))
        assertEquals(0, countText("detected"))
        source.answer = SecurityResult.Unavailable(500, ORIGIN)
        tag(ProviderCliTags.Retry).performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals("the web's line names the status", 1, countText("Could not load providers (500)."))
        source.answer = SecurityResult.Ok(overviewOf(), ORIGIN, null)
        tag(ProviderCliTags.Retry).performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals(1, count(ProviderCliTags.row("codex")))
    }

    private fun signIn(c: ProviderCliController) {
        rule.runOnUiThread { c.startLogin("codex", "work") }
        rule.waitForIdle()
    }

    @Test fun aStartingSignInSaysSoAndCanBeCancelled() {
        val source = ok(overviewOf(accounts = account()))
        source.start = ProviderCliLoginState(true, "pending-url", null, null, null, null)
        source.poll = source.start
        signIn(show(source))
        assertEquals(1, countText(LOGIN_STARTING))
        assertEquals(1, count(ProviderCliTags.CancelLogin))
    }

    @Test fun aLookAlikeHostIsShownBesideTheLinkAndCancelKeepsItsWidth() {
        val source = ok(overviewOf(accounts = account()))
        source.start = ProviderCliLoginState(true, "awaiting-code", "https://claude.ai.evil.example/x", null, null, null)
        signIn(show(source))
        assertEquals(1, count(ProviderCliTags.LinkHost))
        assertEquals(1, countText("claude.ai.evil.example"))
        assertTrue(tag(ProviderCliTags.CancelLogin).getBoundsInRoot().width >= 44.dp)
        tag(ProviderCliTags.OpenLink).performScrollTo().performClick()
        assertEquals("claude.ai.evil.example", opened.single().host)
    }

    @Test fun aLinkABrowserWillNotOpenHasNoOpenKey() {
        val source = ok(overviewOf(accounts = account()))
        source.start = ProviderCliLoginState(true, "awaiting-code", "javascript:alert(1)", null, null, null)
        signIn(show(source))
        assertEquals(0, count(ProviderCliTags.OpenLink))
        assertEquals(1, countText(ClaudeAccountsCopy.LINK_REFUSED))
    }

    @Test fun aLinkThePhoneWillNotOpenSaysSo() {
        opens = false
        val source = ok(overviewOf(accounts = account()))
        source.start = ProviderCliLoginState(true, "awaiting-code", "https://auth.openai.com/x", null, null, null)
        source.poll = source.start
        signIn(show(source))
        assertEquals(0, countText(ClaudeAccountsCopy.LINK_UNOPENED))
        tag(ProviderCliTags.OpenLink).performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals(1, countText(ClaudeAccountsCopy.LINK_UNOPENED))
    }

    @Test fun copiedCodesAndLinksAreMarkedSensitive() {
        val source = ok(overviewOf(accounts = account()))
        source.start = ProviderCliLoginState(true, "awaiting-device", "https://auth.openai.com/device", "ABCD-1234", null, null)
        source.poll = source.start
        signIn(show(source))
        val clipboard = rule.activity.getSystemService(android.content.ClipboardManager::class.java)
        mapOf("Copy code" to "ABCD-1234", "Copy link" to "https://auth.openai.com/device").forEach { (key, text) ->
            rule.onNode(androidx.compose.ui.test.hasText(key) and androidx.compose.ui.test.hasClickAction()).performScrollTo().performClick()
            rule.waitForIdle()
            val clip = clipboard.primaryClip!!
            assertEquals(text, clip.getItemAt(0).text.toString())
            assertTrue(key, clip.description.extras?.getBoolean(android.content.ClipDescription.EXTRA_IS_SENSITIVE) == true)
        }
    }

    @Test fun anImportedAccountHasNoSignInOrOutBelowProtocol194() {
        show(ok(overviewOf(accounts = account(imported = true))), protocol = 193)
        assertEquals(0, countText("Re-sign in"))
        assertEquals(0, countText("Sign out"))
        rule.runOnUiThread { binding = ProviderCliBinding(binding.controller, serverProtocol = 194) }
        rule.waitForIdle()
        assertEquals(1, countText("Re-sign in"))
        assertEquals(1, countText("Sign out"))
    }

    @Test fun installOutputShowsBidiControlsAsText() {
        val job = ""","installJob":{"phase":"failed","output":["safe \u202Egnp.exe"],"reason":"r\u202Ex"}"""
        show(ok(overviewOf(extra = job)))
        val text = tag(ProviderCliTags.InstallOutput).fetchSemanticsNode().config[SemanticsProperties.Text].joinToString("") { it.text }
        assertTrue(text.contains("safe"))
        assertFalse(text.contains('\u202E'))
    }

    private fun key(label: String) = rule.onNode(androidx.compose.ui.test.hasText(label) and androidx.compose.ui.test.hasClickAction())

    @Test fun signOutAsksFirstAndNamesTheAccount() {
        val source = ok(overviewOf(accounts = account()))
        show(source)
        key("Sign out").performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals(0, source.logouts)
        assertEquals(1, countText("Sign out of Work (Codex CLI), folder the host default?"))
        tag(ProviderCliTags.ConfirmSignOut).performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals(1, source.logouts)
        assertEquals(0, count(ProviderCliTags.ConfirmSignOut))
    }

    /** PROV-125: Pi and OpenCode sign out of one named sign-in; the question asks which, as the web's does. */
    @Test fun aPiSignOutAsksWhichSignInAndSendsIt() {
        val subs = ""","subProviders":[{"id":"anthropic","label":"Anthropic"},{"id":"openai","label":"OpenAI"}]"""
        val pi = """{"id":"work","label":"Work","authKind":"oauth","managed":true,"imported":false,"loggedIn":true,"configDir":"","subProvider":"openai"}"""
        val source = ok(overviewOf(extra = subs, accounts = pi, id = "pi"))
        show(source, provider = "pi")
        tag(ProviderCliTags.signOut("work")).performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals(1, countText("Sign-in to remove"))
        // The trigger clears its Text's semantics (Select.kt), so the picked sign-in is read from the trigger's name.
        assertEquals("the account's own sign-in is picked first and named", 1, countNamed("Sign-in to remove: OpenAI"))
        tag(ProviderCliTags.signOutTarget("work")).performScrollTo()
        rule.onNode(androidx.compose.ui.test.hasClickAction() and androidx.compose.ui.test.hasAnyAncestor(androidx.compose.ui.test.hasTestTag(ProviderCliTags.signOutTarget("work"))), useUnmergedTree = true).performClick()
        rule.waitForIdle()
        rule.onNode(hasContentDescription("Anthropic") and androidx.compose.ui.test.hasAnyAncestor(androidx.compose.ui.test.isPopup())).performClick()
        rule.waitForIdle()
        assertEquals("the new pick is named", 1, countNamed("Sign-in to remove: Anthropic"))
        assertEquals(0, source.logouts)
        tag(ProviderCliTags.ConfirmSignOut).performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals(listOf<String?>("anthropic"), source.logoutTargets)
    }

    /** W125 PROV r4 (web renderAccountError): a refusal's terminal command is its own line under the row's error, with Copy. */
    @Test fun aSignOutRefusalShowsItsCommandOnItsOwnLineWithCopy() {
        val command = "HOME=/srv/tether/gemini gemini"
        val source = ok(overviewOf(accounts = account()))
        source.logout = SecurityResult.Ok(ProviderCliActionAck(false, "To sign out, run this in a terminal on the Tether host, then type /auth signout:", command = command), ORIGIN, null)
        show(source)
        key("Sign out").performScrollTo().performClick()
        rule.waitForIdle()
        tag(ProviderCliTags.ConfirmSignOut).performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals(1, count(ProviderCliTags.rowError("work")))
        val line = tag(ProviderCliTags.rowCommand("work")).fetchSemanticsNode().config[SemanticsProperties.Text].joinToString("") { it.text }
        assertEquals(command, line)
        key("Copy command").performScrollTo().performClick()
        rule.waitForIdle()
        val clipboard = rule.activity.getSystemService(android.content.ClipboardManager::class.java)
        assertEquals(command, clipboard.primaryClip!!.getItemAt(0).text.toString())
    }

    @Test fun aProviderWithoutSignInsToPickAsksNoneAndSendsNone() {
        val source = ok(overviewOf(accounts = account()))
        show(source)
        key("Sign out").performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals(0, countText("Sign-in to remove"))
        tag(ProviderCliTags.ConfirmSignOut).performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals(listOf<String?>(null), source.logoutTargets)
    }

    @Test fun removeAsksFirstAndNamesTheAccountAndItsFolder() {
        val source = ok(overviewOf(accounts = account(folder = "/srv/work")))
        show(source)
        val words = "Remove Work (Codex CLI), folder /srv/work? Its stored login is deleted."
        fun press() { tag(ProviderCliTags.remove("work")).performScrollTo().performClick(); rule.waitForIdle() }
        press()
        assertEquals("sent before Confirm", 0, source.removes)
        assertEquals(1, countText(words))
        press()
        assertEquals("the key again closes it", 0, countText(words))
        press()
        key("Cancel").performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals(0, countText(words))
        assertEquals(0, source.removes)
        press()
        key("Confirm removal").performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals(1, source.removes)
        assertEquals(0, countText(words))
    }

    @Test fun oneQuestionIsOpenAtATimeAndAnotherProviderClosesIt() {
        show(ok(ProvidersLook.overview("overview")))
        tag(ProviderCliTags.signOut("default")).performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals(1, count(ProviderCliTags.ConfirmSignOut))
        tag(ProviderCliTags.remove("work")).performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals(0, count(ProviderCliTags.ConfirmSignOut))
        assertEquals(1, count(ProviderCliTags.ConfirmRemove))
        open("antigravity")
        open("codex")
        assertEquals(0, count(ProviderCliTags.ConfirmRemove))
    }

    private fun open(provider: String) {
        rule.runOnUiThread { selected = provider }
        rule.waitForIdle()
    }

    @Test fun aRefusedRemovalIsAnnouncedOnItsRowAndGoesWithTheProvider() {
        val source = ok(ProvidersLook.overview("overview"))
        source.remove = SecurityResult.Refused(409, "In use \u202E by a session.", ORIGIN)
        val c = show(source)
        val error = ProviderCliTags.rowError("work")
        tag(ProviderCliTags.remove("work")).performScrollTo().performClick()
        rule.waitForIdle()
        tag(ProviderCliTags.ConfirmRemove).performScrollTo().performClick()
        rule.waitForIdle()
        val node = tag(error).fetchSemanticsNode()
        val text = node.config[SemanticsProperties.Text].joinToString("") { it.text }
        assertTrue(text, text.startsWith("Could not remove the account. In use") && text.endsWith("by a session."))
        assertFalse("raw server text", text.contains('\u202E'))
        assertTrue("not announced", node.config.contains(SemanticsProperties.LiveRegion))
        assertEquals("also elsewhere", 1, countText("Could not remove the account."))
        assertEquals(0, count(ProviderCliTags.AccountError))
        assertEquals(0, count(ProviderCliTags.rowError("default")))
        // Under its own account, above the next one.
        assertTrue(tag(error).getBoundsInRoot().top >= tag(ProviderCliTags.remove("work")).getBoundsInRoot().bottom)
        assertTrue(tag(error).getBoundsInRoot().bottom <= tag(ProviderCliTags.remove("ci")).getBoundsInRoot().top)
        rule.runOnUiThread { c.load() }
        rule.waitForIdle()
        assertEquals("the overview poll dropped it", 1, count(error))
        open("antigravity")
        open("codex")
        assertEquals(0, count(error))
    }

    /**
     * A typed key can be neither copied nor cut with the hardware keys. Two layers hold it, each enough alone: the password
     * transformation and [NoCopyScope]. This is red only with both gone; the scope itself is tested in NoCopyGuardTest.
     */
    @Test @Config(shadows = [DeviceKeyCharacterMap::class]) fun theTypedKeyCannotBeCopiedOrCut() {
        val c = show(ok(overviewOf()))
        typeKey()
        val field = rule.onNode(hasContentDescription("API key") and androidx.compose.ui.test.hasSetTextAction())
        field.performClick()
        rule.waitForIdle()
        NoCopyProbe.seed()
        for (keys in ClipKeys.entries) {
            field.selectAllAndPress(keys)
            rule.waitForIdle()
            assertEquals("$keys reached the clipboard", NoCopyProbe.MARKER, NoCopyProbe.clip())
            assertEquals("$keys deleted the key", "sk-secret", c.formFor(c.overview!!.providers.single()).apiKey)
        }
    }

    @Test fun aGeminiWithoutAProfileNeedsSetup() {
        val setup = { extra: String -> overviewOf(id = "gemini", extra = ""","statusLabel":"Installed"$extra""") }
        assertTrue(needsSetup(setup(""","enabled":false""").providers.single()))
        assertFalse(needsSetup(setup(""","enabled":true""").providers.single()))
        assertFalse(needsSetup(setup(""","enabled":false,"updatable":true""").providers.single()))
        show(ok(setup(""","enabled":false""")), provider = "gemini")
        assertEquals(1, countText("Needs setup"))
        assertEquals(1, countText("Tether runs Gemini through a profile"))
    }

    @Test fun removeWaitsForTheAccountRequestInFlight() {
        val source = ok(overviewOf(accounts = account()))
        val c = show(source)
        rule.onNode(hasContentDescription("Remove Work")).assert(androidx.compose.ui.test.isEnabled())
        source.hangAdd = true
        rule.runOnUiThread { c.addAccount("codex", "x", "api-key", "k") }
        rule.waitForIdle()
        rule.onNode(hasContentDescription("Remove Work")).assertIsNotEnabled()
    }

    @Test fun theSearchTextIsKeptWhileAProviderIsOpen() {
        show(ok(overviewOf()), provider = null)
        rule.onNode(hasContentDescription("Search providers")).performScrollTo().performTextInput("zzz")
        rule.runOnUiThread { selected = "codex" }
        rule.waitForIdle()
        rule.runOnUiThread { selected = null }
        rule.waitForIdle()
        assertEquals(1, countText("No installed providers match \"zzz\"."))
    }

    @Test fun accountKeysWrapInsideThePhone() {
        show(ok(overviewOf(accounts = account())))
        val window = rule.onAllNodes(androidx.compose.ui.test.isRoot()).fetchSemanticsNodes().first().boundsInRoot.width
        listOf(rule.onNode(hasContentDescription("Remove Work")), key("Sign out")).forEach {
            assertTrue(it.fetchSemanticsNode().boundsInRoot.right <= window)
            assertTrue(it.getBoundsInRoot().run { bottom - top } >= 44.dp)
        }
    }

    @Test fun theSectionTitlesAreHeadings() {
        show(ok(overviewOf()))
        listOf("Codex CLI", "CLI & updates", "Accounts").forEach {
            rule.onNode(androidx.compose.ui.test.hasText(it) and SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)).assertExists()
        }
    }

    @Test fun theVersionCheckNoteIsOnScreen() {
        show(ok(overviewOf(extra = ""","checkError":"registry timed out"""")))
        assertEquals(1, countText("Version check note: registry timed out"))
    }

    @Test fun anAccountErrorIsOnScreenWithoutTheAddForm() {
        val c = show(ok(overviewOf()))
        rule.runOnUiThread { c.addAccount("codex", "x", "api-key", "k") }
        rule.waitForIdle()
        assertEquals(1, count(ProviderCliTags.AccountError))
    }

    @Test fun theKeyFieldIsANamedPasswordField() {
        show(ok(overviewOf()))
        tag(ProviderCliTags.addAccount("codex")).performScrollTo().performClick()
        rule.onNode(androidx.compose.ui.test.hasText("API key") and androidx.compose.ui.test.hasClickAction()).performScrollTo().performClick()
        rule.onNode(hasContentDescription("API key") and androidx.compose.ui.test.hasSetTextAction())
            .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Password))
            .performScrollTo().performClick()
        rule.waitForIdle()
        // The keyboard is told it is a password, so it neither suggests nor learns the key.
        val type = editor!!.inputType
        assertEquals(InputType.TYPE_TEXT_VARIATION_PASSWORD, type and InputType.TYPE_MASK_VARIATION)
        assertEquals(0, type and InputType.TYPE_TEXT_FLAG_AUTO_CORRECT)
        assertEquals(1, countNamed("Account name"))
    }

    private fun typeKey() {
        tag(ProviderCliTags.addAccount("codex")).performScrollTo().performClick()
        rule.onNode(hasContentDescription("Account name")).performScrollTo().performTextInput("Work")
        tag(ProviderCliTags.addAccount("codex")).performScrollTo()
        rule.onNode(androidx.compose.ui.test.hasText("API key") and androidx.compose.ui.test.hasClickAction()).performScrollTo().performClick()
        rule.onNode(hasContentDescription("API key") and androidx.compose.ui.test.hasSetTextAction()).performScrollTo().performTextInput("sk-secret")
        rule.waitForIdle()
    }

    @Test fun theFormOutlivesItsCompositionAndTheKeyGoesWithTheServer() {
        val source = ok(overviewOf())
        val c = show(source)
        typeKey()
        rule.runOnUiThread { shown = false }
        rule.waitForIdle()
        rule.runOnUiThread { shown = true }
        rule.waitForIdle()
        assertEquals("sk-secret", c.formFor(c.overview!!.providers.single()).apiKey)
        assertEquals(1, countNamed("Account name"))
        assertEquals(1, countText("Work"))
        // Another server or sign-in: another controller, nothing typed is carried over.
        rule.runOnUiThread { c.close(); binding = ProviderCliBinding(controllerFor(source)) }
        rule.waitForIdle()
        assertEquals(0, countNamed("API key"))
        assertEquals("", binding.controller!!.formFor(c.overview!!.providers.single()).apiKey)
    }

    @Test fun aForcedSwitchIsALockedSwitch() {
        server = ServerFixtures.binding(view = ServerFixtures.view(envForced = mapOf("headlessModes" to true)))
        show(ok(overviewOf()))
        rule.onNode(hasContentDescription(EngineRows.switchLabel(EngineCard.Codex)), useUnmergedTree = false)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch))
            .assertIsNotEnabled()
    }

    private fun checkNameAndKeyFit() {
        show(ok(overviewOf(installed = false)), provider = null)
        assertTrue(tag(ProviderCliTags.name("codex")).getBoundsInRoot().width > 60.dp)
        assertEquals(1, countNamed("Install Codex CLI"))
    }

    @Test fun theNameIsReadableAt360() = checkNameAndKeyFit()

    @Test fun theNameIsReadableAtLargeText() {
        RuntimeEnvironment.setFontScale(1.8f)
        checkNameAndKeyFit()
    }
}

/** look52 B-1: a field that is typed in carries the accent ring the web's fields carry (providers-settings.module.css:79). */
@RunWith(RobolectricTestRunner::class)
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w390dp-h1600dp-xhdpi")
class ProvidersFocusRingTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private var accent = androidx.compose.ui.graphics.Color.Unspecified
    private var selected by mutableStateOf<String?>(null)
    private lateinit var controller: ProviderCliController
    private lateinit var focus: androidx.compose.ui.focus.FocusManager

    private fun accentPixels(): Int {
        val px = rule.onAllNodes(androidx.compose.ui.test.isRoot())[0].captureToImage().toPixelMap()
        val want = accent.toArgb()
        return (0 until px.width).sumOf { x -> (0 until px.height).count { y -> px[x, y].toArgb() == want } }
    }

    private fun assertRing(name: String) {
        val field = rule.onNode(hasContentDescription(name) and androidx.compose.ui.test.hasSetTextAction())
        val before = accentPixels()
        field.performSemanticsAction(SemanticsActions.RequestFocus)
        rule.waitForIdle()
        val size = field.fetchSemanticsNode().size
        // Two pixels a dp, a 2dp line: more than one pixel for each of the field's own outline; the cursor alone is far less.
        val more = accentPixels() - before
        assertTrue("$name: $more accent pixels more", more > 2 * (size.width + size.height))
        rule.runOnUiThread { focus.clearFocus(force = true) }
        rule.waitForIdle()
    }

    @Test fun theSearchAndTheTextFieldsShowTheirFocus() {
        controller = controllerFor(ok(overviewOf()))
        rule.setContent {
            TetherTheme(ThemeMode.Light, VisualStyle.LiquidGlass) {
                focus = androidx.compose.ui.platform.LocalFocusManager.current
                accent = com.tether.app.ui.theme.LocalTetherTokens.current.accent
                Column {
                    ProvidersSettingsSection(ProviderCliBinding(controller, serverProtocol = 194), selected, {}, {}, {}, ServerSettingsBinding.None, ClaudeAccountsBinding.None, narrow = true)
                }
            }
        }
        rule.waitForIdle()
        assertRing("Search providers")
        rule.runOnUiThread {
            selected = "codex"
            controller.formFor(controller.overview!!.providers.single()).run { adding = true; authKind = "api-key" }
        }
        rule.waitForIdle()
        assertRing("Account name")
        assertRing("API key")
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w1024dp-h768dp-mdpi")
class ProvidersSettingsFrameTest {
    private val tmp = TemporaryFolder()
    private val store = PrefsStore(tmp)
    private val compose = createAndroidComposeRule<ComponentActivity>()

    @get:Rule val chain: RuleChain = RuleChain.outerRule(tmp).around(store).around(compose)

    private val state = SettingsDialogState(SettingsTab.Engines)
    private var closed = 0
    private var open by mutableStateOf(true)

    private fun show(
        source: ProviderCliSource,
        entity: String,
        claude: ClaudeAccountsBinding = ClaudeAccountsBinding.None,
        route: RuntimeDeskRoute = RuntimeDeskRoute(RuntimeDeskDestinations.Engines, entity, RuntimeDeskLevel.Detail),
    ) {
        state.route = route
        val binding = ProviderCliBinding(ProviderCliController(source, ORIGIN, CoroutineScope(Dispatchers.Unconfined)))
        compose.setContent {
            if (open) SettingsUnderTest(
                store.prefs,
                state,
                onClose = { closed++ },
                serverSettings = ServerFixtures.binding(serverProtocol = 194),
                claudeAccounts = claude,
                providerCli = binding,
            )
        }
        compose.waitUntil(5_000) { state.draft != null }
        compose.waitForIdle()
    }

    private fun count(t: String) = compose.onAllNodesWithTag(t, useUnmergedTree = true).fetchSemanticsNodes().size

    @Test fun aServerWithoutTheApiGetsTheEngineCardsBack() {
        show(FakeCli(SecurityResult.Unavailable(404, ORIGIN)), "codex")
        assertEquals(0, count(ProviderCliTags.List))
        assertEquals(0, count(ProviderCliTags.Retry))
        assertTrue(count(EngineTags.switch(EngineCard.Codex)) >= 1)
        assertTrue(count(EngineTags.Scan) >= 1)
    }

    @Test fun anInstallIsNotFollowedOnAnotherPageNorAfterSettingsCloses() {
        val source = FakeCli(SecurityResult.Ok(overviewOf(extra = ""","installJob":{"phase":"running"}"""), ORIGIN, null))
        show(source, "codex", route = RuntimeDeskRoute.Root.selectDestination(RuntimeDeskDestinations.Preferences))
        Thread.sleep(4_000)
        compose.waitForIdle()
        assertTrue("reads ${source.reads}", source.reads in 1..2)
        compose.runOnUiThread { open = false }
        compose.waitForIdle()
        val atClose = source.reads
        Thread.sleep(4_000)
        assertEquals(atClose, source.reads)
    }

    @Test fun aTabletsProviderPageHasItsOwnBackKey() {
        show(ok(overviewOf()), "codex")
        compose.onNodeWithTag(ProviderCliTags.Back).performClick()
        compose.waitForIdle()
        assertEquals(1, count(ProviderCliTags.List))
    }

    @Test fun backOnATabletReturnsToTheProviderList() {
        show(ok(overviewOf()), "codex")
        assertEquals(1, count(ProviderCliTags.detail("codex")))
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
        assertEquals(0, closed)
        assertEquals(1, count(ProviderCliTags.List))
    }

    @Test fun backOnAnotherTabletDestinationStillClosesSettings() {
        show(ok(overviewOf()), "codex")
        compose.runOnUiThread { state.route = state.route.selectDestination(RuntimeDeskDestinations.Preferences) }
        compose.waitForIdle()
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
        assertEquals(1, closed)
    }

    @Test @Config(qualifiers = "w400dp-h800dp-mdpi") fun thePhoneBarNamesTheProviderAndGoesBackToProviders() {
        show(ok(overviewOf()), "codex")
        assertEquals(1, compose.onAllNodes(hasContentDescription("Back to Providers"), useUnmergedTree = true).fetchSemanticsNodes().size)
        assertTrue(compose.onAllNodes(androidx.compose.ui.test.hasText("Codex CLI"), useUnmergedTree = true).fetchSemanticsNodes().size >= 2)
    }

    /** The pane that scrolls [tag], and how far it is scrolled. */
    private fun scrolled(tag: String) = compose.onNode(
        SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange) and androidx.compose.ui.test.hasAnyDescendant(androidx.compose.ui.test.hasTestTag(tag)),
    )
    private fun offset(tag: String) = scrolled(tag).fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value()
    private fun scrollDown(tag: String) {
        scrolled(tag).performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 120f) }
        compose.waitForIdle()
        assertTrue("the pane does not scroll", offset(tag) > 0f)
    }
    private fun assertTitleFocused(title: String) =
        compose.onNode(androidx.compose.ui.test.isFocused() and androidx.compose.ui.test.hasText(title)).assertExists()

    /**
     * P3 2: opening a provider and going back both start at the top with the page's title focused. Claude is the entity the list
     * already names, so only the drill-in itself changes here.
     */
    @Test @Config(qualifiers = "w400dp-h400dp-mdpi") fun openingAProviderAndGoingBackStartAtTheTopOnTheTitle() {
        val source = ok(ProvidersLook.overview("overview"))
        show(source, "claude", FakeAccounts().binding(), RuntimeDeskRoute(RuntimeDeskDestinations.Engines, "claude", RuntimeDeskLevel.Entities))
        scrollDown(ProviderCliTags.List)
        compose.onNodeWithTag(ProviderCliTags.row("claude")).performScrollTo().performSemanticsAction(SemanticsActions.RequestFocus)
        compose.waitForIdle()
        assertTrue("the list is not scrolled", offset(ProviderCliTags.List) > 0f)
        compose.onNodeWithTag(ProviderCliTags.row("claude")).performClick()
        compose.waitForIdle()
        assertEquals(0f, offset(ProviderCliTags.detail("claude")))
        assertTitleFocused(source.title("claude"))
        // Under the page's own "Accounts" heading, not a second one.
        assertEquals(1, count(ClaudeAccountsTags.Section))
        assertEquals(0, compose.onAllNodes(androidx.compose.ui.test.hasText(ClaudeAccountsPresentation.TITLE)).fetchSemanticsNodes().size)
        scrollDown(ProviderCliTags.detail("claude"))
        compose.onNode(hasContentDescription("Back to Providers")).performSemanticsAction(SemanticsActions.RequestFocus)
        compose.onNode(hasContentDescription("Back to Providers")).performClick()
        compose.waitForIdle()
        assertEquals(0f, offset(ProviderCliTags.List))
        assertTitleFocused("Providers")
    }

    private fun FakeCli.title(id: String) = (answer as SecurityResult.Ok).value.providers.first { it.id == id }.label

    @Test fun claudeAccountsAreReadByOneController() {
        val accounts = FakeAccounts()
        show(ok(overviewOf(id = "claude")), "claude", accounts.binding())
        compose.runOnUiThread { state.route = state.route.selectDestination(RuntimeDeskDestinations.Accounts) }
        compose.waitForIdle()
        assertEquals(1, accounts.calls.count { it == "list" })
    }
}

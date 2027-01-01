package com.tether.app.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CompletableDeferred
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.tether.app.client.ProviderCliAccountStatus
import com.tether.app.client.ProviderCliActionAck
import com.tether.app.client.ProviderCliJson
import com.tether.app.client.ProviderCliLoginState
import com.tether.app.client.ProviderCliSource
import com.tether.app.client.SecurityResult
import com.tether.app.protocol.i18n.I18n
import com.tether.app.ui.theme.ThemeMode
import com.tether.app.ui.theme.TetherTheme
import com.tether.app.ui.theme.VisualStyle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private const val ORIGIN = ServerFixtures.ORIGIN

/** The day the pictures were drawn (2026-12-29): "Checked 20816d ago" must not move with the calendar. */
private const val PICTURE_NOW = 20_816L * 86_400_000L + 1
private fun obj(json: String) = Json.parseToJsonElement(json).jsonObject
private fun <T> ok(value: T) = SecurityResult.Ok(value, ORIGIN, null)

private const val COMMAND = "env XDG_DATA_HOME=/srv/tether/opencode/work opencode auth login --standalone"

private fun service(id: String, label: String, extra: String) = """{"id":"$id","label":"$label",$extra}"""

private val SERVICES = listOf(
    service("openai", "OpenAI", """"link":true,"key":true,"connected":true,"saved":true,"apiKeyVar":"OPENAI_API_KEY""""),
    service("anthropic", "Anthropic", """"link":false,"key":true,"connected":true,"saved":false,"envVar":"ANTHROPIC_API_KEY""""),
    service("github-copilot", "GitHub Copilot", """"link":true,"key":false,"connected":false,"linkCommand":"$COMMAND github-copilot""""),
    service("deepseek", "DeepSeek", """"link":false,"key":true,"connected":false,"apiKeyVar":"DEEPSEEK_API_KEY","keyCommand":"$COMMAND deepseek""""),
)

private fun overview(old: Boolean) = ProviderCliJson.overview(
    obj(
        """{"providers":[{"id":"opencode","label":"OpenCode","binaryName":"opencode","supportsOAuth":true,"supportsApiKey":true,
        "lastCheckedAt":1,"detected":{"found":true,"source":"path"},"subProviders":[
        {"id":"openai","label":"OpenAI","apiKeyVar":"OPENAI_API_KEY"${if (old) "" else ""","link":true,"key":true"""}},
        {"id":"deepseek","label":"DeepSeek","apiKeyVar":"DEEPSEEK_API_KEY"${if (old) "" else ""","key":true"""}}],
        "accounts":[{"id":"work","label":"Work","authKind":"oauth","managed":true,"loggedIn":true,"subProvider":"openai"}]}]}""",
    ),
)!!

private fun piOverview() = ProviderCliJson.overview(
    obj(
        """{"providers":[{"id":"pi","label":"Pi","binaryName":"pi","supportsOAuth":true,"supportsApiKey":true,
        "lastCheckedAt":1,"detected":{"found":true,"source":"path"},"subProviders":[
        {"id":"openai","label":"OpenAI","apiKeyVar":"OPENAI_API_KEY","link":true,"key":true}],
        "accounts":[{"id":"work","label":"Work","authKind":"oauth","managed":true,"loggedIn":true}]}]}""",
    ),
)!!

private val PI_SERVICES = listOf(
    service("openai", "OpenAI", """"link":true,"key":false,"connected":false"""),
    service("openai-codex", "OpenAI Codex", """"link":true,"key":false,"connected":false"""),
)

private class ConnectCli(
    val old: Boolean = false,
    val pi: Boolean = false,
    var status: String = """{"ok":true,"loggedIn":true,"services":[${SERVICES.joinToString(",")}]}""",
) : ProviderCliSource by ProviderCliSource.Unavailable {
    val logins = mutableListOf<String?>()
    val logouts = mutableListOf<String?>()
    val added = mutableListOf<List<String?>>()
    var cancels = 0
    val codes = mutableListOf<String>()
    /** Set: the DELETE is not answered until it completes. */
    var cancelAnswer: CompletableDeferred<Unit>? = null
    var start = """{"ok":true,"status":"awaiting-device","url":"https://github.com/login/device","userCode":"AB12-CD34",
        "detail":"Open the sign-in link and enter code AB12-CD34."}"""
    override suspend fun overview(origin: String, forceRefresh: Boolean) = ok(if (pi) piOverview() else overview(old))
    override suspend fun accountStatus(origin: String, provider: String, accountId: String): SecurityResult<ProviderCliAccountStatus> =
        ok(ProviderCliJson.accountStatus(obj(status)))
    override suspend fun startLogin(origin: String, provider: String, accountId: String, subProvider: String?): SecurityResult<ProviderCliLoginState> =
        ok(ProviderCliJson.loginState(obj(start))).also { logins += subProvider }
    override suspend fun pollLogin(origin: String, provider: String, accountId: String): SecurityResult<ProviderCliLoginState> =
        ok(ProviderCliJson.loginState(obj(start)))
    override suspend fun cancelLogin(origin: String, provider: String, accountId: String) =
        ok(ProviderCliActionAck(true, null)).also { cancels++; cancelAnswer?.await() }
    override suspend fun submitLoginCode(origin: String, provider: String, accountId: String, code: String) =
        ok(ProviderCliActionAck(true, null)).also { codes += code }
    override suspend fun logoutAccount(origin: String, provider: String, accountId: String, subProvider: String?) =
        ok(ProviderCliActionAck(true, null)).also { logouts += subProvider }
    override suspend fun addAccount(
        origin: String, provider: String, label: String, authKind: String, apiKey: String?, apiKeyEnvVar: String?, subProvider: String?,
    ) = ok(ProviderCliActionAck(true, null, accountId = "work")).also { added += listOf(label, authKind, apiKey, apiKeyEnvVar, subProvider) }
}

/** OpenCode and Pi: "Connect a service" (web providers-connect-w129). */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w390dp-h1420dp-xhdpi")
class ProvidersConnectTest {
    @get:Rule val rule = createComposeRule()

    /** A new value draws the section again from nothing, as a rotation does; the controller stays. */
    private var drawing by mutableStateOf(0)

    private fun show(source: ConnectCli): ProviderCliController {
        val c = ProviderCliController(source, ORIGIN, CoroutineScope(Dispatchers.Unconfined), now = { PICTURE_NOW }).also { it.load() }
        val binding = ProviderCliBinding(c, { true }, 194)
        rule.setContent {
            TetherTheme(ThemeMode.Light, VisualStyle.LiquidGlass) {
                key(drawing) {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        ProvidersSettingsSection(binding, if (source.pi) "pi" else "opencode", {}, {}, {}, ServerSettingsBinding.None, ClaudeAccountsBinding.None, narrow = true)
                    }
                }
            }
        }
        rule.waitForIdle()
        return c
    }

    private fun tag(t: String): SemanticsNodeInteraction = rule.onNodeWithTag(t, useUnmergedTree = true)
    private fun count(t: String) = rule.onAllNodesWithTag(t, useUnmergedTree = true).fetchSemanticsNodes().size
    private fun text(t: String) = rule.onAllNodes(hasText(t, substring = true), useUnmergedTree = true).fetchSemanticsNodes().size
    private fun press(t: String) {
        rule.onNodeWithTag(t).performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
    }
    private fun pressText(t: String) {
        rule.onAllNodes(hasText(t))[0].performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
    }

    @Test fun theListNamesEachServiceAndStartsNothing() {
        val source = ConnectCli()
        show(source)
        assertEquals(1, text("Connected: OpenAI, Anthropic"))
        assertEquals(0, text("Re-sign in"))
        press("connect-open:work")
        assertEquals(1, count("connect-list"))
        assertEquals(1, count("connect-connected-openai"))
        assertEquals(1, count("connect-connected-anthropic"))
        assertEquals("an environment key cannot be signed out", 0, count("connect-signout-anthropic"))
        assertEquals(1, text("Uses a key set on the Tether computer"))
        assertEquals(1, count("connect-link-github-copilot"))
        assertEquals(1, count("connect-key-deepseek"))
        assertEquals("connected ones are not listed twice", 0, count("connect-key-openai"))
        press("connect-close")
        assertEquals(0, count("connect-list"))
        assertEquals(emptyList<String?>(), source.logins)
    }

    @Test fun aLinkPickSignsInToThatServiceByNameAndCancelStopsIt() {
        val source = ConnectCli()
        show(source)
        press("connect-open:work")
        press("connect-link-github-copilot")
        assertEquals(listOf<String?>("github-copilot"), source.logins)
        assertEquals(1, text("Sign OpenCode in to GitHub Copilot"))
        assertEquals(1, text("$COMMAND github-copilot"))
        press(ProviderCliTags.CancelLogin)
        assertEquals(1, source.cancels)
        assertEquals(0, text("AB12-CD34"))
    }

    @Test fun aRefusedSignInShowsNoCodeAndOffersAnotherService() {
        val source = ConnectCli()
        source.start = """{"ok":false,"status":"error","userCode":"AB12-CD34","error":"The service refused the sign-in."}"""
        show(source)
        press("connect-open:work")
        press("connect-link-github-copilot")
        assertEquals(1, text("The service refused the sign-in."))
        assertEquals(0, text("AB12-CD34"))
        press("provider-login-choose-another")
        assertEquals(1, count("connect-list"))
        assertEquals(0, text("The service refused the sign-in."))
    }

    @Test fun aKeyPickOpensTheFormSetToThatService() {
        val source = ConnectCli()
        val c = show(source)
        press("connect-open:work")
        press("connect-key-deepseek")
        assertEquals(1, text("This saves a new account for DeepSeek."))
        assertEquals(1, text("Or add the key to Work in a terminal on the Tether computer:"))
        val form = c.formFor(c.overview!!.providers.single())
        assertEquals("deepseek", form.subProvider)
        assertEquals("DEEPSEEK_API_KEY", form.apiKeyVar)
        rule.runOnUiThread { form.label = "Deep"; form.apiKey = "sk-test" }
        rule.waitForIdle()
        pressText("Save account")
        assertEquals(listOf<List<String?>>(listOf("Deep", "api-key", "sk-test", "DEEPSEEK_API_KEY", "deepseek")), source.added)
        assertEquals(emptyList<String?>(), source.logins)
    }

    @Test fun aNewSignInAccountOpensTheListInsteadOfSigningIn() {
        val source = ConnectCli()
        val c = show(source)
        press(ProviderCliTags.addAccount("opencode"))
        val form = c.formFor(c.overview!!.providers.single())
        assertEquals("", form.subProvider)
        assertEquals(0, count(ProviderCliTags.Integration))
        rule.runOnUiThread { form.label = "New" }
        rule.waitForIdle()
        pressText("Create & connect a service")
        assertEquals(listOf<List<String?>>(listOf("New", "oauth", null, null, null)), source.added)
        assertEquals(emptyList<String?>(), source.logins)
        assertEquals(1, count("connect-list"))
    }

    @Test fun signOutListsTheSavedSignInsOnly() {
        val source = ConnectCli()
        show(source)
        press(ProviderCliTags.signOut("work"))
        press(ProviderCliTags.ConfirmSignOut)
        assertEquals(listOf<String?>("openai"), source.logouts)
    }

    @Test fun aCheckThatFailedNeverReadsSignedOut() {
        show(ConnectCli(status = """{"ok":true,"loggedIn":false,"unverified":true,"detail":"Pi CLI not installed"}"""))
        assertEquals(1, text("Could not check this account. Pi is not installed on the Tether computer."))
        assertEquals(0, text("Signed out"))
    }

    @Test fun anOlderServerStillAsksWhichService() {
        val source = ConnectCli(old = true, status = """{"ok":true,"loggedIn":true,"detail":"1 connected integration"}""")
        show(source)
        press("connect-open:work")
        assertEquals(1, count("connect-unknown"))
        assertEquals(1, count("connect-all-openai"))
        assertEquals(emptyList<String?>(), source.logins)
        press("connect-all-deepseek")
        assertEquals(listOf<String?>("deepseek"), source.logins)
    }

    @Test fun anotherSignInsLinkIsNeverShownUnderThisHeading() {
        val source = ConnectCli()
        val c = show(source)
        press("connect-open:work")
        press("connect-link-github-copilot")
        source.start = """{"ok":true,"status":"awaiting-code","url":"https://claude.ai/oauth"}"""
        rule.waitUntil(5_000) { Thread.sleep(50); c.logins["opencode:work"]?.status == "error" }
        rule.waitForIdle()
        assertEquals(0, count(ProviderCliTags.OpenLink))
        assertEquals(0, count(ProviderCliTags.CancelLogin))
        assertEquals("no code goes to the other sign-in", 0, text("Submit code"))
        press("provider-login-choose-another")
        assertEquals("the other sign-in is left running", 0, source.cancels)
        assertEquals(1, count("connect-list"))
        assertEquals(0, text("Sign-in is no longer running."))
        // A sign-in started here afterwards is this phone's to stop again.
        source.start = """{"ok":true,"status":"awaiting-device","url":"https://github.com/login/device","userCode":"ZZ99-ZZ99"}"""
        press("connect-link-github-copilot")
        press(ProviderCliTags.CancelLogin)
        assertEquals(1, source.cancels)
    }

    @Test fun aSlowCancelNeverReopensTheListOverANewerSignIn() {
        val source = ConnectCli()
        source.start = """{"ok":false,"status":"error","error":"The service refused the sign-in."}"""
        val c = show(source)
        press("connect-open:work")
        press("connect-link-github-copilot")
        val answer = CompletableDeferred<Unit>()
        source.cancelAnswer = answer
        press("provider-login-choose-another")
        assertEquals(1, source.cancels)
        source.start = """{"ok":true,"status":"awaiting-device","url":"https://github.com/login/device","userCode":"AB12-CD34"}"""
        rule.runOnUiThread { c.startLogin("opencode", "work", "github-copilot") }
        rule.runOnUiThread { answer.complete(Unit) }
        rule.waitForIdle()
        assertEquals(0, count("connect-list"))
    }

    @Test fun addAccountAfterACancelledKeyPickStartsClean() {
        val source = ConnectCli()
        val c = show(source)
        press("connect-open:work")
        press("connect-key-deepseek")
        pressText("Cancel")
        press(ProviderCliTags.addAccount("opencode"))
        val form = c.formFor(c.overview!!.providers.single())
        assertEquals("oauth", form.authKind)
        assertEquals("", form.apiKeyVar)
    }

    @Test fun piNamesItsTwoOpenAiSignInsAndSaysWhatToExpect() {
        show(ConnectCli(pi = true, status = """{"ok":true,"loggedIn":false,"services":[${PI_SERVICES.joinToString(",")}]}"""))
        press("connect-open:work")
        assertEquals(1, text("OpenAI (ChatGPT plan, paste the address)"))
        assertEquals(1, text("OpenAI (ChatGPT plan, short code)"))
        assertEquals(1, text("copy the full address of the last page"))
        assertEquals(1, text("You type a short code on OpenAI's page."))
        assertEquals(1, text("This connects Pi only; your Codex account is not touched."))
    }

    @Test fun theGoogleRowSaysItNeedsThePersonalPlan() {
        val google = service("google-ai-plan", "Google AI Ultra", """"link":true,"key":false,"connected":false""")
        show(ConnectCli(status = """{"ok":true,"loggedIn":false,"services":[$google]}"""))
        press("connect-open:work")
        assertEquals(1, count("connect-link-google-ai-plan"))
        assertEquals(1, text("Gemini models only. Needs a personal Google AI Ultra plan."))
    }

    @Test fun aSignInThatWaitsForACodeTakesItAndSendsIt() {
        val source = ConnectCli()
        source.start = """{"ok":true,"status":"awaiting-code","url":"https://claude.ai/oauth",
            "detail":"Open the sign-in link, authorize, then paste the code."}"""
        val c = show(source)
        press("connect-open:work")
        press("connect-link-github-copilot")
        assertEquals(1, text("paste the code or the page address below"))
        rule.runOnUiThread { c.formFor(c.overview!!.providers.single()).codes["work"] = " abc123 " }
        rule.waitForIdle()
        pressText("Submit code")
        assertEquals(listOf("abc123"), source.codes)
    }

    @Test fun aRotationKeepsTheSignInAndStartsNoSecondOne() {
        val source = ConnectCli()
        show(source)
        press("connect-open:work")
        press("connect-link-github-copilot")
        rule.runOnUiThread { drawing++ }
        rule.waitForIdle()
        assertEquals(1, text("Sign OpenCode in to GitHub Copilot"))
        assertEquals(1, count(ProviderCliTags.OpenLink))
        assertEquals(listOf<String?>("github-copilot"), source.logins)
        assertEquals(0, source.cancels)
    }

    private fun picture(name: String) = captureScreenRoboImage("src/test/screenshots/providers-connect/$name.png")

    private fun pictures(language: String, size: String) = I18n.use(language) {
        show(ConnectCli())
        press("connect-open:work")
        picture("list-$language-$size")
        press("connect-link-github-copilot")
        picture("sign-in-$language-$size")
        // The account's keys are hidden while its sign-in is open.
        press(ProviderCliTags.CancelLogin)
        press("connect-open:work")
        press("connect-key-deepseek")
        picture("key-$language-$size")
    }

    @Test fun picturesPhone() = pictures(I18n.ENGLISH, "phone")
    @Test fun picturesPhonePt() = pictures(I18n.PT_BR, "phone")
    @Config(qualifiers = "w800dp-h1100dp-xhdpi")
    @Test fun picturesTablet() = pictures(I18n.ENGLISH, "tablet")
    @Config(qualifiers = "w800dp-h1100dp-xhdpi")
    @Test fun picturesTabletPt() = pictures(I18n.PT_BR, "tablet")
}

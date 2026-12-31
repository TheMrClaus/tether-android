package com.tether.app.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performSemanticsAction
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import com.tether.app.client.ProviderCliAccountStatus
import com.tether.app.client.ProviderCliActionAck
import com.tether.app.client.ProviderCliJson
import com.tether.app.client.ProviderCliLoginState
import com.tether.app.client.ProviderCliSource
import com.tether.app.client.SecurityResult
import com.tether.app.protocol.i18n.I18n
import com.tether.app.ui.components.TetherLayoutClass
import com.tether.app.ui.prefs.PreferenceKeys
import com.tether.app.ui.theme.TetherSkin
import com.tether.app.ui.theme.TetherTheme
import com.tether.app.ui.theme.ThemeMode
import com.tether.app.ui.theme.VisualStyle
import com.tether.app.ui.theme.mode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private const val ORIGIN = ServerFixtures.ORIGIN
private fun <T> ok(value: T) = SecurityResult.Ok(value, ORIGIN, null)

private fun program(id: String, label: String, accounts: String, oauth: Boolean = true, found: Boolean = true) =
    """{"id":"$id","label":"$label","binaryName":"$id","installHint":"","supportsAutoInstall":true,"enabled":true,
    "detected":{"found":$found,"version":"1.0.0","source":"${if (found) "user PATH" else "not found"}","configPresent":true},
    "updateStatus":"current","updatable":false,"statusLabel":"Installed",
    "installJob":{"provider":"$id","action":"install","phase":"idle","output":[]},
    "supportsOAuth":$oauth,"oauthMode":"device","supportsApiKey":true,"apiKeyVars":[],"subProviders":[],"accounts":[$accounts],"modelCount":1}"""

private fun account(id: String, provider: String, loggedIn: Boolean?, email: String? = null) =
    """{"id":"$id","provider":"$provider","label":"Host login","authKind":"oauth","enabled":true,"managed":false,"imported":true,
    "configDir":"/home/dev/.$provider","hasConfigDir":true,"hasApiKey":false${loggedIn?.let { ",\"loggedIn\":$it" }.orEmpty()}${email?.let { ",\"email\":\"$it\"" }.orEmpty()}}"""

/** Codex signed in or out; Antigravity installed with nothing known; DeepSeek key only; Pi not installed. */
private fun overviewJson(codexIn: Boolean) = ProviderCliJson.overview(
    Json.parseToJsonElement(
        """{"providers":[
        ${program("codex", "Codex", account("codex-host-default", "codex", codexIn, "dev@example.com".takeIf { codexIn }))},
        ${program("antigravity", "Antigravity", account("antigravity-host-default", "antigravity", false))},
        ${program("dsh", "DeepSeek", "", oauth = false)},
        ${program("pi", "Pi", "", found = false)}
        ]}""",
    ).jsonObject,
)!!

internal class SignInCli(var codexIn: Boolean = false, var start: String = "awaiting-device") : ProviderCliSource by ProviderCliSource.Unavailable {
    val calls = mutableListOf<String>()

    /** The server's own words (lib/provider-accounts.ts): Codex shows a code, Antigravity takes one pasted back. */
    private fun login(provider: String, status: String): ProviderCliLoginState {
        val done = status == "success"
        val paste = provider == "antigravity"
        return ProviderCliLoginState(
            true,
            status,
            when {
                done -> null
                paste -> "https://accounts.google.com/o/oauth2/auth?client_id=tether"
                else -> "https://auth.openai.com/codex/device?flow=tether"
            },
            "WDJB-MJHT".takeUnless { done || paste },
            when {
                done -> null
                paste -> "Open the sign-in link, authorize access, and paste the authorization code below."
                else -> "Open the sign-in link and enter code WDJB-MJHT."
            },
            null,
        )
    }

    override suspend fun overview(origin: String, forceRefresh: Boolean) = ok(overviewJson(codexIn))
    override suspend fun accountStatus(origin: String, provider: String, accountId: String) =
        ok(ProviderCliAccountStatus(true, codexIn && provider == "codex", null, "dev@example.com".takeIf { codexIn }, null, null))
    override suspend fun startLogin(origin: String, provider: String, accountId: String, subProvider: String?): SecurityResult<ProviderCliLoginState> {
        calls += "start $provider $accountId"
        if (start == "success") codexIn = true
        return ok(login(provider, start))
    }
    override suspend fun pollLogin(origin: String, provider: String, accountId: String) = ok(login(provider, start))
    override suspend fun submitLoginCode(origin: String, provider: String, accountId: String, code: String): SecurityResult<ProviderCliActionAck> {
        calls += "code $provider $accountId $code"
        return ok(ProviderCliActionAck(true, null))
    }
}

internal fun signInController(source: ProviderCliSource) =
    ProviderCliController(source, ORIGIN, CoroutineScope(Dispatchers.Unconfined)) { 1_800_000_000_000L }.also { it.load() }

class AccountsSignInProjectionTest {
    private val programs = overviewJson(false).providers

    @Test fun everyInstalledProgramIsListedWithItsSignInState() {
        val items = SettingsAccountProjector.project(emptyList(), emptyList(), null, programs).entities.associateBy { it.id }
        assertEquals("Signed out", items.getValue("account:codex:default").supporting)
        assertEquals("Signed out", items.getValue("account:antigravity:default").supporting)
        assertEquals("API key", items.getValue("account:deepseek:default").supporting)
        assertNull("not installed", items["account:pi:default"])
    }

    @Test fun defaultNamesTheProgramsOwnReadingAndTakesItsAccountsState() {
        val usage = listOf(RuntimeDeskNavItem(RuntimeDeskEntities.usage("codex", "work"), "Codex work"))
        val projection = SettingsAccountProjector.project(emptyList(), usage, null, overviewJson(true).providers)
        assertEquals("account:codex:work", projection.canonicalEntity("account:codex:default"))
        assertEquals(listOf("account:codex:work"), projection.entities.map { it.id }.filter { it.startsWith("account:codex:") })
        assertEquals("Connected", projection.entities.first { it.id == "account:codex:work" }.supporting)
    }

    /** Usage names a Codex profile's reading `profile:<id>`; its account is `<id>`. */
    @Test fun aProfilesReadingTakesItsOwnAccountsStateAndUpdateKeyLandsOnIt() {
        val codex = programs.first { it.id == "codex" }
        val own = codex.accounts.single()
        val two = codex.copy(accounts = listOf(own.copy(loggedIn = true), own.copy(id = "work", loggedIn = false)))
        val usage = listOf("default", "profile:work").map { RuntimeDeskNavItem(RuntimeDeskEntities.usage("codex", it), "Codex $it") }
        val projection = SettingsAccountProjector.project(emptyList(), usage, null, listOf(two))
        val items = projection.entities.associateBy { it.id }
        assertEquals("Connected", items.getValue("account:codex:default").supporting)
        assertEquals("Signed out", items.getValue("account:codex:profile:work").supporting)
        assertEquals("account:codex:profile:work", projection.canonicalEntity("account:codex:work"))
        assertEquals("account:codex:default", projection.canonicalEntity("account:codex:codex-host-default"))
        assertEquals("usage:codex:profile:work", projection.usageEntity("account:codex:work"))
    }

    @Test fun aPageThatLeavesDoesNotStopAnotherPagesWatch() {
        val c = signInController(SignInCli())
        val codex = c.overview!!.providers.first()
        c.accessForm(codex).codes["codex-host-default"] = "abc"
        // Another program's page on Providers keeps Accounts' form.
        c.formFor(c.overview!!.providers[1])
        assertEquals("abc", c.accessForm(codex).codes["codex-host-default"])
        c.cancelLogin("codex", "codex-host-default")
        assertNull(c.accessForm(codex).codes["codex-host-default"])
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w390dp-h1420dp-xhdpi")
class AccountsSignInTest : SettingsShotBase() {
    private fun show(source: SignInCli, entity: String = "account:codex:default", skin: TetherSkin = TetherSkin.StudioDark): SettingsDialogState {
        store.seed(PreferenceKeys.THEME_MODE to skin.mode.id)
        val stored = runBlocking { store.prefs.preferences.first() }
        val state = SettingsDialogState(SettingsTab.General, GeneralDraft.of(stored), RuntimeDeskRoute(RuntimeDeskDestinations.Accounts, entity, RuntimeDeskLevel.Detail))
        val c = signInController(source)
        rule.mainClock.autoAdvance = false
        grantNotificationPermission()
        rule.setContent {
            SettingsUnderTest(
                store.prefs,
                state,
                mode = skin.mode,
                layout = TetherLayoutClass.Phone,
                initialPreferences = stored,
                claudeAccounts = AccountsShot.Loaded.binding(),
                serverSettings = ProvidersLook.server(),
                providerCli = ProviderCliBinding(c, { true }, 194),
            )
        }
        settle()
        return state
    }

    private fun settle() {
        rule.mainClock.advanceTimeBy(1_000)
        rule.waitForIdle()
        androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
        rule.mainClock.advanceTimeBy(1_000)
        rule.waitForIdle()
    }

    private fun count(text: String) = rule.onAllNodes(hasText(text, substring = true), useUnmergedTree = true).fetchSemanticsNodes().size
    private fun press(tag: String) {
        rule.onNodeWithTag(tag).performSemanticsAction(SemanticsActions.OnClick)
        settle()
    }
    private fun picture(name: String) = rule.onRoot().captureRoboImage(
        "src/test/screenshots/accounts-signin/$name.png",
        roborazziOptions = RoborazziOptions(compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0f)),
    )

    @Test fun aSignedOutCodexAccountOffersSignInThenShowsTheLinkAndTheCode() {
        val source = SignInCli()
        show(source)
        rule.onNodeWithTag(AccountAccessTags.access("codex")).assertExists()
        assertEquals(0, count("Credentials unavailable"))
        assertTrue(count("Signed out") > 0)
        picture("codex-signed-out")
        press(ConnectTags.open("codex-host-default"))
        assertEquals(listOf("start codex codex-host-default"), source.calls)
        rule.onNodeWithTag(ProviderCliTags.OpenLink, useUnmergedTree = true).assertExists()
        assertTrue(count("WDJB-MJHT") > 0)
        assertTrue("the code can be copied", rule.onAllNodes(hasContentDescription("Copy code"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() || count("Copy code") > 0)
        picture("codex-link-and-code")
    }

    @Test fun aFinishedSignInSaysSoAndTheAccountReadsConnected() {
        val source = SignInCli(start = "success")
        show(source)
        press(ConnectTags.open("codex-host-default"))
        assertTrue(count("Signed in successfully.") > 0)
        assertTrue(count("Connected") > 0)
        assertTrue(count("Re-sign in") > 0)
        assertTrue(count("Sign out") > 0)
        picture("codex-signed-in")
    }

    /** Web provider-account-row.tsx: while an account signs in, the sign-in box is the one thing to act on. */
    @Test fun aRunningSignInHidesTheRowsKeys() {
        val source = SignInCli(codexIn = true)
        show(source)
        fun keys(shown: Boolean) {
            listOf(ConnectTags.open("codex-host-default"), ProviderCliTags.signOut("codex-host-default")).forEach {
                if (shown) rule.onNodeWithTag(it).assertExists() else rule.onNodeWithTag(it).assertDoesNotExist()
            }
            assertEquals(shown, rule.onAllNodes(hasText("Check"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())
        }
        keys(true)
        press(ConnectTags.open("codex-host-default"))
        keys(false)
        press(ProviderCliTags.CancelLogin)
        keys(true)
        source.start = "error"
        press(ConnectTags.open("codex-host-default"))
        keys(true)
        source.start = "success"
        press(ConnectTags.open("codex-host-default"))
        keys(true)
    }

    @Test fun connectAccountsChoosesAProgramAndOpensItsPage() {
        val state = show(SignInCli(), RuntimeDeskEntities.Credentials)
        rule.onNodeWithTag(AccountAccessTags.choose("codex")).assertExists()
        rule.onNodeWithTag(AccountAccessTags.choose("dsh")).assertExists()
        rule.onNodeWithTag(AccountAccessTags.choose("pi")).assertDoesNotExist()
        picture("connect-accounts")
        press(AccountAccessTags.choose("codex"))
        assertEquals("account:codex:default", state.route.entity)
        rule.onNodeWithTag(AccountAccessTags.access("codex")).assertExists()
    }

    @Test fun aKeyOnlyProgramSaysWhereTheKeyGoes() {
        val state = show(SignInCli(), "account:deepseek:default")
        assertTrue(count("DeepSeek has no sign-in.") > 0)
        press(AccountAccessTags.OpenProviders)
        assertEquals(RuntimeDeskDestinations.Engines, state.route.destination)
        assertEquals("dsh", state.route.entity)
    }

    /** The composable a chat's banner uses: one account, and a word when its sign-in is done. */
    @Test fun oneAccountAloneReportsItsSignIn() {
        val source = SignInCli(start = "success")
        val c = signInController(source)
        val done = mutableListOf<String>()
        rule.setContent {
            TetherTheme(ThemeMode.Light, VisualStyle.LiquidGlass) {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    ProviderAccountAccessList(ProviderCliBinding(c, { true }, 194), "codex", "Codex", narrow = true, accountId = "default", only = true, onSignedIn = { done += it })
                }
            }
        }
        rule.waitForIdle()
        rule.onNodeWithTag(ConnectTags.open("codex-host-default")).performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
        androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
        rule.waitForIdle()
        assertEquals(listOf("codex-host-default"), done)
    }

    @Test fun thePagesSpeakPortuguese() = I18n.use(I18n.PT_BR) {
        show(SignInCli())
        assertTrue(count("Estado do login") > 0)
        picture("codex-signed-out-pt-BR")
    }
}

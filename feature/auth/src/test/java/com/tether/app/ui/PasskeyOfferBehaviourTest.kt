package com.tether.app.ui

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.test.platform.app.InstrumentationRegistry
import com.tether.app.client.DeviceSecuritySource
import com.tether.app.client.InMemorySettings
import com.tether.app.client.Passkey
import com.tether.app.client.PasskeyAuthenticator
import com.tether.app.client.PasskeyCeremony
import com.tether.app.client.PasskeyChallenge
import com.tether.app.client.PasskeyOfferRules
import com.tether.app.client.PasskeyPolicySource
import com.tether.app.client.PasskeyPurpose
import com.tether.app.client.PasskeyRules
import com.tether.app.client.PasskeysView
import com.tether.app.client.PasswordPolicy
import com.tether.app.client.RealTetherClient
import com.tether.app.client.SecurityResult
import com.tether.app.client.SignInMethod
import com.tether.app.client.TetherClient
import com.tether.app.protocol.TetherJson
import com.tether.app.ui.prefs.PasskeyOfferState
import com.tether.app.ui.prefs.PasskeyOfferStore
import com.tether.app.ui.theme.TetherTheme
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import androidx.compose.runtime.mutableStateOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * PK-4: the offer to add a passkey after a password sign-in, the real [PasskeyOfferHost] over a client
 * whose sign-in method and server the test sets, with a fake Credential Manager ([PasskeyAuthenticator])
 * and a fake console ([DeviceSecuritySource]). Offered only right after a password sign-in (never after a
 * pairing or a passkey sign-in); every answer is kept per server; after one Credential Manager failure
 * the offer is never made again for that server.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class PasskeyOfferBehaviourTest {
    @get:Rule val rule = createComposeRule()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @After fun tearDown() = scope.cancel()

    private companion object {
        const val SERVER = "https://console.example.test"
        const val ORIGIN = "https://console.example.test:443"
    }

    /** The phone's Credential Manager: each registration answers the next scripted outcome. */
    private class ScriptedPasskeys(vararg answers: PasskeyCeremony, override val available: Boolean = true) : PasskeyAuthenticator {
        private val script = ArrayDeque(answers.toList())
        val registers = AtomicInteger()
        override suspend fun register(requestJson: String): PasskeyCeremony {
            registers.incrementAndGet()
            return script.removeFirstOrNull() ?: PasskeyCeremony.Failed
        }
        override suspend fun authenticate(requestJson: String): PasskeyCeremony = error("the offer never signs in")
    }

    /** Credential Manager held open until the test answers [reply]. */
    private class HeldPasskeys : PasskeyAuthenticator {
        override val available: Boolean get() = true
        val reply = CompletableDeferred<PasskeyCeremony>()
        val registers = AtomicInteger()
        override suspend fun register(requestJson: String): PasskeyCeremony {
            registers.incrementAndGet()
            return reply.await()
        }
        override suspend fun authenticate(requestJson: String): PasskeyCeremony = error("the offer never signs in")
    }

    /** The console's passkey routes for [ORIGIN]; [saveFails]: the save call fails (the passkey is left on the phone). */
    private class Console(var passkeysUsable: Boolean = true, var count: Int = 0, var saveFails: Boolean = false) : DeviceSecuritySource by DeviceSecuritySource.Unavailable {
        val listed = AtomicInteger()
        val saved = CopyOnWriteArrayList<String>()
        override suspend fun passkeys(origin: String): SecurityResult<PasskeysView> {
            listed.incrementAndGet()
            val list = List(count) { Passkey("p$it", "Key $it", 0L, 0L, false) }
            return SecurityResult.Ok(PasskeysView(list, PasswordPolicy(true, PasskeyPolicySource.Stored), passkeysUsable), origin, null)
        }
        override suspend fun passkeyRegistrationOptions(origin: String): SecurityResult<PasskeyChallenge> {
            val o = TetherJson.parseToJsonElement(
                """{"challengeId":"challenge-0001","options":{"challenge":"abc","rp":{"id":"console.example.test","name":"Tether"},"user":{"id":"u","name":"owner"}}}""",
            ) as JsonObject
            return SecurityResult.Ok(PasskeyRules.challenge(o, PasskeyPurpose.Register)!!, origin, null)
        }
        override suspend fun registerPasskey(origin: String, challengeId: String, response: JsonObject, label: String, source: String): SecurityResult<Passkey> {
            if (saveFails) throw java.io.IOException("the sign-in is gone")
            saved += label
            return SecurityResult.Ok(Passkey("new", label, 0L, 0L, false), origin, null)
        }
    }

    private class MemoryStore : PasskeyOfferStore {
        val states = ConcurrentHashMap<String, PasskeyOfferState>()
        override suspend fun passkeyOffer(origin: String): PasskeyOfferState = states[origin] ?: PasskeyOfferState()
        override suspend fun setPasskeyOffer(origin: String, state: PasskeyOfferState) {
            states[origin] = state
        }
    }

    /** The real client for everything else; the sign-in method, the server and the console are the test's. */
    private class OfferClient(real: TetherClient, private val console: Console, server: String = SERVER) : TetherClient by real {
        val method = MutableStateFlow<SignInMethod?>(null)
        val server = MutableStateFlow<String?>(server)
        override val signInMethod: StateFlow<SignInMethod?> = method
        override val serverUrl: StateFlow<String?> = this.server
        override val deviceSecurity: DeviceSecuritySource get() = console
    }

    private val done get() = PasskeyCeremony.Done("""{"id":"cred","type":"public-key","response":{"clientDataJSON":"x"}}""")

    /** Whether the host is drawn (false: it left the screen, as on a rotation or a surface change). */
    private val hostShown = mutableStateOf(true)

    private fun host(console: Console, passkeys: PasskeyAuthenticator, store: PasskeyOfferStore, server: String = SERVER): OfferClient {
        val client = OfferClient(RealTetherClient(settings = InMemorySettings(), httpClient = OkHttpClient(), scope = scope), console, server)
        rule.setContent { TetherTheme { if (hostShown.value) PasskeyOfferHost(client = client, store = store, passkeys = passkeys) } }
        rule.waitForIdle()
        return client
    }

    private fun offerShown(): Boolean = rule.onAllNodes(androidx.compose.ui.test.hasTestTag(PasskeyOfferTags.Panel)).fetchSemanticsNodes().isNotEmpty()

    private fun lineShown(): Boolean = rule.onAllNodes(androidx.compose.ui.test.hasTestTag(PasskeyOfferTags.Line)).fetchSemanticsNodes().isNotEmpty()

    /** W121 PK-A r3 (security Low 1): the sign-in ends while Credential Manager is open; the Orphaned passkey is still reported. */
    @Test
    fun anOrphanedPasskeyIsReportedEvenIfTheSignInEndsMidCeremony() {
        val console = Console(saveFails = true)
        val passkeys = HeldPasskeys()
        val store = MemoryStore()
        val client = host(console, passkeys, store)
        client.method.value = SignInMethod.Password
        rule.waitUntil(5_000) { offerShown() }
        rule.onNodeWithTag(PasskeyOfferTags.Add).performClick()
        rule.waitUntil(5_000) { passkeys.registers.get() == 1 }
        client.method.value = null
        rule.waitForIdle()
        passkeys.reply.complete(done)
        rule.waitUntil(5_000) { lineShown() }
        rule.onNodeWithTag(PasskeyOfferTags.Line).assertTextEquals(PasskeyOfferCopy.ORPHANED)
        assertTrue(store.states[ORIGIN]!!.quiet)
        // A new sign-in does not hide the notice; Close does.
        client.method.value = SignInMethod.Password
        rule.waitForIdle()
        assertTrue(lineShown())
        rule.onNodeWithTag(PasskeyOfferTags.Close).performClick()
        rule.waitForIdle()
        assertFalse(offerShown())
    }

    /**
     * W121 PK-A r3 (security Low 2): the host leaves the screen mid-ceremony (a rotation recreates it): the
     * ceremony carries on, its outcome is kept for the server and shown when the host is back.
     */
    @Test
    fun theCeremonyOutlivesTheHostAndItsOutcomeIsKept() {
        val console = Console()
        val passkeys = HeldPasskeys()
        val store = MemoryStore()
        val client = host(console, passkeys, store)
        client.method.value = SignInMethod.Password
        rule.waitUntil(5_000) { offerShown() }
        rule.onNodeWithTag(PasskeyOfferTags.Add).performClick()
        rule.waitUntil(5_000) { passkeys.registers.get() == 1 }
        hostShown.value = false
        rule.waitForIdle()
        passkeys.reply.complete(PasskeyCeremony.Failed)
        rule.waitUntil(5_000) { store.states[ORIGIN]?.quiet == true }
        hostShown.value = true
        rule.waitUntil(5_000) { lineShown() }
        rule.onNodeWithTag(PasskeyOfferTags.Line).assertTextEquals(PasskeyOfferCopy.FAILED)
        assertEquals(1, passkeys.registers.get())
    }

    /** A new sign-in in this process: the method leaves and comes back. */
    private fun signInAgain(client: OfferClient, method: SignInMethod) {
        client.method.value = null
        rule.waitForIdle()
        client.method.value = method
        rule.waitForIdle()
    }

    @Test
    fun aPasswordSignInIsOfferedAPasskeyAndAddCreatesIt() {
        val console = Console()
        val passkeys = ScriptedPasskeys(done)
        val store = MemoryStore()
        val client = host(console, passkeys, store)
        assertFalse("nothing before a sign-in", offerShown())
        client.method.value = SignInMethod.Password
        rule.waitUntil(5_000) { offerShown() }
        rule.onNodeWithTag(PasskeyOfferTags.Add).assertIsDisplayed().performClick()
        rule.waitUntil(5_000) { rule.onAllNodes(androidx.compose.ui.test.hasTestTag(PasskeyOfferTags.Line)).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag(PasskeyOfferTags.Line).assertTextEquals(PasskeyOfferCopy.ADDED)
        assertEquals(1, passkeys.registers.get())
        assertEquals(1, console.saved.size)
        assertTrue(store.states[ORIGIN]!!.hasPasskey)
        rule.onNodeWithTag(PasskeyOfferTags.Close).performClick()
        rule.waitForIdle()
        assertFalse(offerShown())
        // This phone holds one now: the next password sign-in is not asked again.
        signInAgain(client, SignInMethod.Password)
        assertFalse(offerShown())
    }

    /**
     * s3j7-1 (the web's tth-s3j7): the offer opens with focus on its title, never on "Add passkey", so the password's
     * Enter (held or repeated on a hardware keyboard) presses nothing: no passkey prompt opens and the question stays.
     * Run out of touch mode, as with a hardware keyboard: in touch mode a key cannot hold focus at all, so a focus
     * request on "Add passkey" would pass unseen.
     */
    @Test
    fun theOfferOpensOnItsTitleSoTheSignInsEnterPressesNothing() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.setInTouchMode(false)
        try {
            offerOpensOnItsTitle()
        } finally {
            instrumentation.setInTouchMode(true)
        }
    }

    private fun offerOpensOnItsTitle() {
        val console = Console()
        val passkeys = ScriptedPasskeys(done)
        val client = host(console, passkeys, MemoryStore())
        client.method.value = SignInMethod.Password
        rule.waitUntil(5_000) { offerShown() }
        rule.waitForIdle()
        rule.onNodeWithTag(PasskeyOfferTags.Title).assertIsFocused()
        for (key in listOf(PasskeyOfferTags.Add, PasskeyOfferTags.NotNow, PasskeyOfferTags.DontAsk)) {
            rule.onNodeWithTag(key).assertIsNotFocused()
        }
        rule.onNodeWithTag(PasskeyOfferTags.Title).performKeyInput { repeat(3) { pressKey(Key.Enter) } }
        rule.waitForIdle()
        assertEquals("Enter on the offer opens no passkey prompt", 0, passkeys.registers.get())
        assertTrue("the question is still asked", offerShown())
        rule.onNodeWithTag(PasskeyOfferTags.Add).assertIsEnabled()
    }

    @Test
    fun aPairingIsNeverOfferedAPasskey() {
        val console = Console()
        val passkeys = ScriptedPasskeys(done)
        val client = host(console, passkeys, MemoryStore())
        client.method.value = SignInMethod.Pairing
        rule.waitForIdle()
        assertFalse(offerShown())
        assertEquals("no call is made for a pairing", 0, console.listed.get())
        assertEquals(0, passkeys.registers.get())
    }

    @Test
    fun aPasskeySignInIsNeverOfferedOneAndMarksThePhone() {
        val console = Console()
        val store = MemoryStore()
        val client = host(console, ScriptedPasskeys(done), store)
        client.method.value = SignInMethod.Passkey
        rule.waitForIdle()
        assertFalse(offerShown())
        assertEquals(0, console.listed.get())
        rule.waitUntil(5_000) { store.states[ORIGIN]?.hasPasskey == true }
    }

    @Test
    fun afterOneCredentialManagerFailureTheOfferStaysQuiet() {
        val console = Console()
        val passkeys = ScriptedPasskeys(PasskeyCeremony.Failed)
        val store = MemoryStore()
        val client = host(console, passkeys, store)
        client.method.value = SignInMethod.Password
        rule.waitUntil(5_000) { offerShown() }
        rule.onNodeWithTag(PasskeyOfferTags.Add).performClick()
        rule.waitUntil(5_000) { rule.onAllNodes(androidx.compose.ui.test.hasTestTag(PasskeyOfferTags.Line)).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag(PasskeyOfferTags.Line).assertTextEquals(PasskeyOfferCopy.FAILED)
        rule.onNodeWithTag(PasskeyOfferTags.Close).performClick()
        rule.waitForIdle()
        // The next password sign-in to this server: not offered again, Credential Manager not asked again.
        signInAgain(client, SignInMethod.Password)
        assertFalse("quiet after one Credential Manager failure", offerShown())
        assertEquals(1, passkeys.registers.get())
        assertTrue(store.states[ORIGIN]!!.quiet)
    }

    @Test
    fun noProviderOnThePhoneAlsoGoesQuiet() {
        val store = MemoryStore()
        val client = host(Console(), ScriptedPasskeys(PasskeyCeremony.Unsupported), store)
        client.method.value = SignInMethod.Password
        rule.waitUntil(5_000) { offerShown() }
        rule.onNodeWithTag(PasskeyOfferTags.Add).performClick()
        rule.waitUntil(5_000) { store.states[ORIGIN]?.quiet == true }
        rule.onNodeWithTag(PasskeyOfferTags.Close).performClick()
        signInAgain(client, SignInMethod.Password)
        assertFalse(offerShown())
    }

    @Test
    fun aClosedPromptOrNotNowWaitsThirtyDaysAndDontAskNeverAsks() {
        // A closed Credential Manager prompt: the panel closes and the offer is snoozed.
        val store = MemoryStore()
        val client = host(Console(), ScriptedPasskeys(PasskeyCeremony.Dismissed), store)
        client.method.value = SignInMethod.Password
        rule.waitUntil(5_000) { offerShown() }
        rule.onNodeWithTag(PasskeyOfferTags.Add).performClick()
        rule.waitUntil(5_000) { !offerShown() }
        val snoozed = store.states[ORIGIN]!!
        assertFalse(snoozed.quiet)
        assertTrue(snoozed.snoozedUntil > System.currentTimeMillis() + PasskeyOfferRules.SNOOZE_MS - 60_000)
        signInAgain(client, SignInMethod.Password)
        assertFalse(offerShown())

        // "Not now" and "Don't ask again", on the model with a clock of the test's.
        var now = 1_000_000L
        val console = Console()
        val memory = MemoryStore()
        val model = PasskeyOfferModel(console, ScriptedPasskeys(), memory, scope, now = { now })
        runBlocking { model.consider(SignInMethod.Password, ORIGIN) }
        assertTrue(model.panel != null)
        rule.runOnIdle { model.notNow() }
        assertNull(model.panel)
        rule.waitUntil(5_000) { memory.states[ORIGIN]?.snoozedUntil == now + PasskeyOfferRules.SNOOZE_MS }
        runBlocking { model.consider(null, ORIGIN); model.consider(SignInMethod.Password, ORIGIN) }
        assertNull("snoozed", model.panel)
        now += PasskeyOfferRules.SNOOZE_MS + 1
        runBlocking { model.consider(null, ORIGIN); model.consider(SignInMethod.Password, ORIGIN) }
        assertTrue("asked again after 30 days", model.panel != null)
        rule.runOnIdle { model.dontAsk() }
        rule.waitUntil(5_000) { memory.states[ORIGIN]?.dontAsk == true }
        now += 10 * PasskeyOfferRules.SNOOZE_MS
        runBlocking { model.consider(null, ORIGIN); model.consider(SignInMethod.Password, ORIGIN) }
        assertNull("Don't ask again", model.panel)
    }

    @Test
    fun notOfferedWhereAPasskeyCannotBeAdded() {
        fun offered(console: Console, passkeys: PasskeyAuthenticator, origin: String = ORIGIN): Boolean {
            val model = PasskeyOfferModel(console, passkeys, MemoryStore(), scope)
            runBlocking { model.consider(SignInMethod.Password, origin) }
            return model.panel != null
        }
        assertTrue(offered(Console(), ScriptedPasskeys()))
        assertFalse("http", offered(Console(), ScriptedPasskeys(), "http://console.example.test:80"))
        assertFalse("no authenticator", offered(Console(), ScriptedPasskeys(available = false)))
        assertFalse("not usable on the server", offered(Console(passkeysUsable = false), ScriptedPasskeys()))
        assertFalse("at the cap", offered(Console(count = PasskeyOfferRules.MAX_PASSKEYS), ScriptedPasskeys()))
        assertTrue("below the cap", offered(Console(count = PasskeyOfferRules.MAX_PASSKEYS - 1), ScriptedPasskeys()))
    }
}

package com.tether.app.ui

import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.performTextInput
import com.tether.app.client.InMemorySettings
import com.tether.app.client.PasskeyOfferRules
import com.tether.app.client.RealTetherClient
import com.tether.app.ui.prefs.PasskeyOfferState
import com.tether.app.ui.prefs.PasskeyOfferStore
import com.tether.app.ui.theme.TetherSkin
import com.tether.app.ui.theme.TetherTheme
import com.tether.app.ui.theme.mode
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * s3j7-2 (C14 = A, the web's tth-s3j7 `notePasskeyCount`): the sign-in screen's probe says how many passkeys the
 * account holds; 0 clears this phone's "has a passkey" mark for that server, so the next password sign-in offers
 * once again. Only that mark clears ("Don't ask again", a running "Not now" and the Credential Manager mark stay),
 * and a count above 0 changes nothing. The real [LoginScreen] over the real [RealTetherClient] and a MockWebServer.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class PasskeyOfferComesBackTest {
    @get:Rule val rule = createComposeRule()

    /** Null: the reply carries no `passkeyCount` at all. */
    @Volatile private var passkeyCount: Int? = 0
    private val probes = AtomicInteger()
    private val server = MockWebServer().apply {
        dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/healthz" -> MockResponse().setBody("""{"ok":true,"protocolVersion":193,"nativeProtocolFloor":129}""")
                "/api/auth/session" -> {
                    probes.incrementAndGet()
                    MockResponse().setBody(
                        """{"authenticated":false,"usernameRequired":false,${passkeyCount?.let { "\"passkeyCount\":$it," }.orEmpty()}"passwordLoginEnabled":true,"passkeysUsable":true}""",
                    )
                }
                else -> MockResponse().setResponseCode(404)
            }
        }
        start()
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val base get() = server.url("/").toString().trimEnd('/')
    private val origin get() = typedServerOrigin(base)!!

    private class MemoryStore : PasskeyOfferStore {
        val states = ConcurrentHashMap<String, PasskeyOfferState>()
        val writes = AtomicInteger()
        override suspend fun passkeyOffer(origin: String): PasskeyOfferState = states[origin] ?: PasskeyOfferState()
        override suspend fun setPasskeyOffer(origin: String, state: PasskeyOfferState) {
            writes.incrementAndGet()
            states[origin] = state
        }
    }

    @After fun tearDown() {
        scope.cancel()
        server.shutdown()
    }

    private fun probe(store: PasskeyOfferStore) {
        val client = RealTetherClient(settings = InMemorySettings(), httpClient = OkHttpClient(), scope = scope)
        rule.setContent { TetherTheme(TetherSkin.Studio.mode) { LoginScreen(client = client, passkeyOffers = store) } }
        rule.onNode(hasSetTextAction() and hasAnyAncestor(hasContentDescription("Server URL"))).performTextInput(base)
        rule.waitUntil(10_000) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            probes.get() > 0
        }
        rule.waitForIdle()
        Thread.sleep(300)
        rule.waitForIdle()
    }

    @Test fun noPasskeyLeftClearsOnlyTheHasAPasskeyMarkAndTheNextPasswordSignInIsOfferedAgain() {
        val store = MemoryStore()
        val other = "https://other.example.test:443"
        store.states[origin] = PasskeyOfferState(hasPasskey = true)
        store.states[other] = PasskeyOfferState(hasPasskey = true)
        assertFalse("marked: no offer", PasskeyOfferRules.stateAllows(store.states[origin]!!, 0L))
        passkeyCount = 0
        probe(store)
        assertEquals(PasskeyOfferState(), store.states[origin])
        assertTrue("offered again", PasskeyOfferRules.stateAllows(store.states[origin]!!, 0L))
        assertEquals("another server's mark is its own", PasskeyOfferState(hasPasskey = true), store.states[other])
    }

    @Test fun noPasskeyLeftKeepsDontAskASnoozeAndTheCredentialManagerMark() {
        val store = MemoryStore()
        store.states[origin] = PasskeyOfferState(hasPasskey = true, dontAsk = true, snoozedUntil = 5_000L, quiet = true)
        passkeyCount = 0
        probe(store)
        assertEquals(PasskeyOfferState(hasPasskey = false, dontAsk = true, snoozedUntil = 5_000L, quiet = true), store.states[origin])
    }

    @Test fun passkeysLeftOrNothingRecordedWritesNothing() {
        val store = MemoryStore()
        store.states[origin] = PasskeyOfferState(hasPasskey = true)
        passkeyCount = 2
        probe(store)
        assertEquals(PasskeyOfferState(hasPasskey = true), store.states[origin])
        assertEquals(0, store.writes.get())
    }

    @Test fun aReplyWithoutTheCountLeavesTheMarkAlone() {
        val store = MemoryStore()
        store.states[origin] = PasskeyOfferState(hasPasskey = true)
        passkeyCount = null
        probe(store)
        assertEquals(PasskeyOfferState(hasPasskey = true), store.states[origin])
        assertEquals(0, store.writes.get())
    }

    @Test fun noPasskeyAndNothingRecordedWritesNothing() {
        val empty = MemoryStore()
        passkeyCount = 0
        probe(empty)
        assertEquals(0, empty.writes.get())
    }

    @Test fun theCountRuleIsTheWebsNotePasskeyCount() {
        val marked = PasskeyOfferState(hasPasskey = true, dontAsk = true, snoozedUntil = 9L, quiet = true)
        assertEquals(marked.copy(hasPasskey = false), marked.withPasskeyCount(0))
        assertEquals(marked, marked.withPasskeyCount(1))
        assertEquals(marked, marked.withPasskeyCount(-1))
        // ta-s8r3: the server did not say: unknown, never 0.
        assertEquals(marked, marked.withPasskeyCount(null))
        assertEquals(PasskeyOfferState(), PasskeyOfferState().withPasskeyCount(0))
    }
}

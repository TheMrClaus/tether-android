package com.tether.app.ui.settings

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import com.tether.app.client.LockoutsView
import com.tether.app.client.SecurityResult
import com.tether.app.ui.prefs.PasskeyOfferState
import com.tether.app.ui.settings.DevicesFixtures.ORIGIN
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * ta-kwwk (sign-in-security.tsx:290-303, "Offer a passkey after a password sign-in") and PA-F2
 * (sign-in-security.tsx:410-419, the paused notice; v0.2.39), through the semantics tree.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class DevicesSignInSecTest {
    private val tmp = TemporaryFolder()
    private val store = PrefsStore(tmp)
    private val compose = createComposeRule()

    @get:Rule val chain: RuleChain = RuleChain.outerRule(tmp).around(store).around(compose)

    private val state = SettingsDialogState(SettingsTab.Devices)
    private val source = RecordingSecuritySource()
    private var seed by mutableStateOf(DevicesFixtures.seed())

    private fun show(s: DevicesSeed) {
        seed = s
        compose.setContent {
            val controller = rememberDevicesController(source, ORIGIN, seed, offers = store.prefs)
            SettingsUnderTest(store.prefs, state, devices = DevicesBinding(controller, now = { DevicesFixtures.NOW }))
        }
        compose.waitUntil(5_000) { state.draft != null }
        compose.waitForIdle()
    }

    private fun tag(t: String): SemanticsNodeInteraction = compose.onNodeWithTag(t, useUnmergedTree = true)
    private fun exists(t: String) = compose.onAllNodesWithTag(t, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun toggle(t: String) = tag(t).fetchSemanticsNode().config.getOrNull(SemanticsProperties.ToggleableState)
    private fun offer(): PasskeyOfferState = runBlocking { store.prefs.passkeyOffer(ORIGIN) }
    private fun merged(t: String): String = compose.onNodeWithTag(t).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }.orEmpty()

    @Test fun theOfferSwitchIsOnByDefaultAndDontAskTurnsItOffAndBackOnClearingTheSnooze() {
        runBlocking { store.prefs.setPasskeyOffer(ORIGIN, PasskeyOfferState(hasPasskey = true, snoozedUntil = 5_000L)) }
        show(DevicesFixtures.seed())
        assertEquals(ToggleableState.On, toggle(DevicesTags.OfferToggle))
        tag(DevicesTags.OfferToggle).performSemanticsAction(SemanticsActions.OnClick)
        compose.waitUntil(5_000) { offer().dontAsk }
        assertEquals(ToggleableState.Off, toggle(DevicesTags.OfferToggle))
        tag(DevicesTags.OfferToggle).performSemanticsAction(SemanticsActions.OnClick)
        compose.waitUntil(5_000) { !offer().dontAsk }
        assertEquals(ToggleableState.On, toggle(DevicesTags.OfferToggle))
        // allowOffer (passkey-offer.ts:102): dontAsk and the snooze cleared, the "has a passkey" mark kept.
        assertEquals(PasskeyOfferState(hasPasskey = true, dontAsk = false, snoozedUntil = 0L), offer())
    }

    @Test fun anEarlierDontAskReadsOffAndTheWordsAreTheWebs() {
        runBlocking { store.prefs.setPasskeyOffer(ORIGIN, PasskeyOfferState(dontAsk = true)) }
        show(DevicesFixtures.seed())
        // The controller reads the store on its own coroutine: give the real IO thread real time, then let the UI settle.
        repeat(100) {
            if (toggle(DevicesTags.OfferToggle) == ToggleableState.Off) return@repeat
            Thread.sleep(50)
            compose.waitForIdle()
        }
        assertEquals(ToggleableState.Off, toggle(DevicesTags.OfferToggle))
        assertEquals("Offer a passkey after a password sign-in", DevicesCopy.OFFER_TITLE)
        assertEquals("On this browser. Turn on to be asked again after “Don’t ask”.", DevicesCopy.OFFER_NOTE)
    }

    @Test fun theOfferSwitchIsHiddenWhereThePasskeysAreNotUsable() {
        show(DevicesFixtures.seed().copy(passkeys = DevicesFixtures.PASSKEYS.copy(passkeysUsable = false)))
        assertTrue(exists(DevicesTags.PasswordToggle))
        assertFalse(exists(DevicesTags.OfferToggle))
    }

    /** ta-s3h2 (b), sign-in-security.tsx:290: usable passkeys but no rpId from the server hides the switch. */
    @Test fun theOfferSwitchIsHiddenWhereTheServerNamesNoRpId() {
        show(DevicesFixtures.seed().copy(passkeys = DevicesFixtures.PASSKEYS.copy(rpId = null)))
        assertTrue(exists(DevicesTags.PasswordToggle))
        assertFalse(exists(DevicesTags.OfferToggle))
    }

    @Test fun removePasskeyBodyIsTheWebsWholeSentence() {
        // sign-in-security.tsx:315 (v0.2.39), verbatim.
        assertEquals(
            "Laptop will no longer be able to sign in to Tether, and the browsers and phones that signed in with it are signed out. " +
                "Sign-ins made before this update are not signed out when you remove a passkey.",
            DevicesCopy.removePasskeyBody("Laptop"),
        )
    }

    @Test fun thePausedNoticeShowsTheWebsWordsWithTheLocalEndTime() {
        val until = DevicesFixtures.NOW + 3_600_000L
        show(DevicesFixtures.seed().copy(passwordPausedUntil = until))
        assertEquals(
            "Password sign-in from new devices is paused until ${SignInActivityCopy.absoluteTime(until)} after too many failed attempts. " +
                "Passkeys, and browsers and devices you have signed in on before, still work.",
            merged(DevicesTags.PasswordPaused),
        )
        assertEquals(androidx.compose.ui.semantics.LiveRegionMode.Polite, tag(DevicesTags.PasswordPaused).fetchSemanticsNode().config.getOrNull(SemanticsProperties.LiveRegion))
    }

    @Test fun noNoticeFromAServerThatSendsNoPauseField() {
        show(DevicesFixtures.seed())
        assertFalse(exists(DevicesTags.PasswordPaused))
    }

    @Test fun theNoticeComesFromTheLockoutsRead() {
        source.lockoutsReply = SecurityResult.Ok(LockoutsView(true, emptyList(), null, passwordPausedUntil = 1_800_000_000_000L), ORIGIN, com.tether.app.client.AppSignIn.SessionCookie)
        val c = DevicesController(source, ORIGIN, kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Unconfined))
        c.open()
        source.answerReads()
        assertEquals(1_800_000_000_000L, c.passwordPausedUntil)
        source.lockoutsReply = SecurityResult.Ok(LockoutsView(true, emptyList(), null), ORIGIN, com.tether.app.client.AppSignIn.SessionCookie)
        c.refresh()
        source.answerReads()
        assertNull(c.passwordPausedUntil)
    }
}

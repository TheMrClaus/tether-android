package com.tether.app.ui.settings

import com.tether.app.client.AppSignIn
import com.tether.app.client.BlockedAddress
import com.tether.app.client.LockoutsView
import com.tether.app.client.SecurityResult
import com.tether.app.client.SignInActivityEvent
import com.tether.app.ui.settings.DevicesFixtures.ORIGIN
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * D3-08 / D3-09 / the sign-in security hook (hooks/use-sign-in-security.ts:250-333): the controller's audit state against a
 * recording source, on an eager dispatcher so every answer lands as it is given. Nothing here prints an address or a secret.
 */
class DevicesAuditModelTest {
    private val job = Job()
    private val scope = CoroutineScope(Dispatchers.Unconfined + job)
    private val source = RecordingSecuritySource()

    @After fun stop() = job.cancel()

    private fun <T> ok(v: T) = SecurityResult.Ok(v, ORIGIN, AppSignIn.SessionCookie)
    private fun controller() = DevicesController(source, ORIGIN, scope)
    private fun blocked(ip: String = "10.0.0.9", n: Int = 3) = BlockedAddress(ip, 1_800_000_000_000L, n)
    private fun event(i: Int, event: String = "signin") = SignInActivityEvent(ts = 1_000L + i, event = event, result = "success", method = "password", ip = "1.2.3.4")

    private fun open(c: DevicesController) {
        c.open()
        source.answerReads()
    }

    /** The web's Promise.all: a passkeys failure rejects the whole read, so a successful lockouts or activity read is not applied. */
    @Test fun aPasskeysFailureAppliesNeitherLockoutsNorActivity() {
        source.lockoutsReply = ok(LockoutsView(true, listOf(blocked()), null))
        source.activityReply = ok(listOf(event(1)))
        val c = controller()
        c.open()
        source.answer("passkeys", SecurityResult.Unavailable(500, ORIGIN))
        source.answer("sessions", ok(DevicesFixtures.SESSIONS))
        source.answer("devices", ok(com.tether.app.client.DevicesList(emptyList(), emptyList())))
        assertTrue(c.securityLine?.error == true)
        assertFalse("first load keeps 'Checking blocked addresses…'", c.lockoutsLoaded)
        assertFalse("first load keeps 'Checking activity…'", c.activityLoaded)
        assertTrue(c.lockouts.isEmpty())
        assertTrue(c.activity.isEmpty())
        assertNull(c.lockoutsError)
        assertNull(c.activityError)
    }

    @Test fun aLockoutsFailureSaysSoAndNeverBlanksTheRest() {
        source.lockoutsReply = SecurityResult.Unavailable(500, ORIGIN)
        val c = controller()
        open(c)
        assertEquals(DevicesCopy.LOCKOUTS_FAILED, c.lockoutsError)
        assertFalse(c.lockoutsLoaded)
        assertEquals(DevicesFixtures.PASSKEYS, c.passkeys)
        assertEquals(DevicesFixtures.SESSIONS, c.sessions)
        assertTrue("activity is its own read", c.activityLoaded)
    }

    @Test fun anActivityFailureKeepsTheOtherSections() {
        source.activityReply = SecurityResult.Unavailable(500, ORIGIN)
        val c = controller()
        open(c)
        assertEquals(DevicesCopy.ACTIVITY_FAILED, c.activityError)
        assertTrue(c.lockoutsLoaded)
        assertEquals(DevicesFixtures.PASSKEYS, c.passkeys)
    }

    @Test fun lockoutsAreShownWithTheLimitsStatusAndTheOffSwitchReadsItsOwnLine() {
        source.lockoutsReply = ok(LockoutsView(false, emptyList(), null))
        val c = controller()
        open(c)
        assertTrue(c.lockoutsLoaded)
        assertFalse(c.lockoutsEnabled)
        assertTrue(c.lockouts.isEmpty())
        assertEquals("In-app blocking is off (TETHER_LOGIN_LOCKOUT=0).", DevicesCopy.LOCKOUTS_OFF)
    }

    @Test fun clearDisablesEveryClearThenNoticeAndOneFullRefresh() {
        source.holdAudit = true
        val c = controller()
        c.open()
        source.answerReads()
        source.answerAudit("lockouts", ok(LockoutsView(true, listOf(blocked("10.0.0.9"), blocked("10.0.0.8", 1)), null)))
        source.answerAudit("activity", ok(emptyList<SignInActivityEvent>()))
        assertEquals(2, c.lockouts.size)
        assertTrue(c.clearLockout("10.0.0.9"))
        assertEquals("10.0.0.9", c.clearing)
        assertFalse("every Clear is disabled while one is in flight", c.clearLockout("10.0.0.8"))
        source.answerAudit("clearLockout", ok(Unit))
        assertNull(c.clearing)
        assertEquals("Cleared 10.0.0.9. It can try to sign in again.", c.clearNotice)
        assertNull(c.clearError)
        // One full refresh: the trail is read again too (it gains "Address unblocked").
        source.answerReads()
        assertEquals(listOf("lockouts", "activity", "clearLockout", "lockouts", "activity"), source.auditNames())
        source.answerAudit("lockouts", ok(LockoutsView(true, listOf(blocked("10.0.0.8", 1)), null)))
        source.answerAudit("activity", ok(listOf(event(1, "lockout_cleared"))))
        assertEquals(listOf("10.0.0.8"), c.lockouts.map { it.ip })
        assertEquals("lockout_cleared", c.activity.single().event)
        // The notice stays until the next Clear.
        assertEquals("Cleared 10.0.0.9. It can try to sign in again.", c.clearNotice)
    }

    @Test fun aRefusedClearSaysWhyAndANewClearWipesBothLines() {
        val c = controller()
        open(c)
        source.clearReply = SecurityResult.Refused(404, "That address is not blocked.", ORIGIN)
        assertTrue(c.clearLockout("10.0.0.9"))
        assertEquals("Couldn't clear 10.0.0.9: That address is not blocked.", c.clearError)
        assertNull(c.clearNotice)
        source.answerReads()
        source.clearReply = ok(Unit)
        c.clearLockout("10.0.0.8")
        assertNull(c.clearError)
        assertEquals("Cleared 10.0.0.8. It can try to sign in again.", c.clearNotice)
    }

    @Test fun anOwnerOnlyRefusalOnClearShowsTheServersOwnSentence() {
        val c = controller()
        open(c)
        val sentence = "This needs an owner sign-in (password or passkey in a browser)."
        source.clearReply = SecurityResult.OwnerSignInNeeded(ORIGIN).also { it.message = sentence }
        c.clearLockout("10.0.0.9")
        assertEquals("Couldn't clear 10.0.0.9: $sentence", c.clearError)
        assertTrue(c.securityOwnerNeeded)
        source.answerReads()
    }

    @Test fun aSignedOutAnswerToClearShowsAnErrorLine() {
        val c = controller()
        open(c)
        source.clearReply = SecurityResult.SignedOut(ORIGIN)
        c.clearLockout("10.0.0.9")
        assertEquals("Couldn't clear 10.0.0.9: The request failed.", c.clearError)
    }

    @Test fun aClearWithoutASentenceSaysTheRequestFailed() {
        val c = controller()
        open(c)
        source.clearReply = SecurityResult.Unavailable(502, ORIGIN)
        c.clearLockout("10.0.0.9")
        assertEquals("Couldn't clear 10.0.0.9: The request failed.", c.clearError)
    }

    @Test fun fourteenEventsShowTenThenAllAndTheThresholdIsStrict() {
        val events = (1..14).map { event(it) }
        assertEquals(10, SignInActivityCopy.visible(events, false).size)
        assertEquals(14, SignInActivityCopy.visible(events, true).size)
        assertEquals("Show all 14", SignInActivityCopy.toggleLabel(14, false))
        assertEquals("Show fewer", SignInActivityCopy.toggleLabel(14, true))
        assertNull("exactly ten fit: no toggle", SignInActivityCopy.toggleLabel(10, false))
        assertEquals("Show all 11", SignInActivityCopy.toggleLabel(11, false))
        source.activityReply = ok(events)
        val c = controller()
        open(c)
        assertFalse(c.activityExpanded)
        c.toggleActivityExpanded()
        assertTrue(c.activityExpanded)
    }

    @Test fun aStaleActivityAnswerNeverOverwritesANewerOne() {
        source.holdAudit = true
        val c = controller()
        c.open()
        source.answerReads()
        source.answerAudit("lockouts", ok(LockoutsView(true, emptyList(), null)))
        source.answerAudit("activity", ok(listOf(event(0))))
        c.refreshActivity()
        c.refreshActivity()
        // The second answer arrives first; the first (stale) one must not overwrite it.
        source.answerAudit("activity", ok(listOf(event(2), event(3))), newest = true)
        source.answerAudit("activity", ok(listOf(event(1))))
        assertEquals(listOf(1_002L, 1_003L), c.activity.map { it.ts })
        assertFalse(c.activityLoading)
    }

    @Test fun aFailedRefreshKeepsTheRowsAndSetsTheError() {
        source.activityReply = ok(listOf(event(1)))
        val c = controller()
        open(c)
        source.activityReply = SecurityResult.Unavailable(500, ORIGIN)
        c.refreshActivity()
        assertEquals(1, c.activity.size)
        assertEquals(DevicesCopy.ACTIVITY_FAILED, c.activityError)
        source.activityReply = ok(listOf(event(1), event(2)))
        c.refreshActivity()
        assertNull(c.activityError)
        assertEquals(2, c.activity.size)
    }

    @Test fun theLabelsAreTheWebs() {
        val e = SignInActivityCopy::eventLabel
        assertEquals("Signed in", e("signin"))
        assertEquals("Sign-in refused", e("signin_refused"))
        assertEquals("Signed out", e("logout"))
        assertEquals("Session signed out", e("session_revoked"))
        assertEquals("Signed out everywhere else", e("revoke_all"))
        assertEquals("Current password confirmed", e("reauth"))
        assertEquals("Current password refused", e("reauth_refused"))
        assertEquals("Password changed", e("password_changed"))
        assertEquals("Proxy token changed", e("proxy_token_changed"))
        assertEquals("Proxy token cleared", e("proxy_token_cleared"))
        assertEquals("Setup code replaced", e("setup_code_rotated"))
        assertEquals("Passkey added", e("passkey_added"))
        assertEquals("Passkey removed", e("passkey_removed"))
        assertEquals("Control token created", e("control_token_minted"))
        assertEquals("Control token revoked", e("control_token_revoked"))
        assertEquals("Device paired", e("device_paired"))
        assertEquals("Device removed", e("device_revoked"))
        assertEquals("Address blocked", e("lockout_started"))
        assertEquals("Address unblocked", e("lockout_cleared"))
        assertEquals("Weird thing", e("weird_thing"))
        val r = SignInActivityCopy::reasonLabel
        assertEquals("Wrong credentials", r("bad_credentials"))
        assertEquals("Too many attempts", r("throttled_ip"))
        assertEquals("Server busy", r("inflight_full"))
        assertEquals("Password sign-in off", r("password_disabled"))
        assertEquals("Wrong origin", r("bad_origin"))
        assertEquals("Untrusted proxy", r("untrusted_proxy_peer"))
        assertEquals("Address blocked", r("locked_out"))
        assertEquals("Too many wrong codes", r("global-budget"))
        assertEquals("raw_reason", r("raw_reason"))
        val m = SignInActivityCopy::methodLabel
        assertEquals("Password", m("password"))
        assertEquals("Passkey", m("passkey"))
        assertEquals("Android app (passkey)", m("app-passkey"))
        assertEquals("SSO header", m("proxy"))
        assertEquals("Device pairing", m("device-claim"))
        assertEquals("Setup code", m("setup-code"))
        assertEquals("Service window", m("service"))
        assertEquals("Settings", m("settings"))
        assertEquals("Command line", m("cli"))
        assertEquals("odd-method", m("odd-method"))
    }

    @Test fun theCaptionAndTheUserAgentCut() {
        assertEquals("a".repeat(61) + "…", SignInActivityCopy.userAgent("a".repeat(65)))
        assertEquals("a".repeat(64), SignInActivityCopy.userAgent("a".repeat(64)))
        val tail = SignInActivityCopy.captionTail(event(1).copy(method = "unknown", ip = "many", count = 3))
        assertEquals(" · many addresses", tail[0].text)
        assertEquals(" · 3 attempts", tail[1].text)
        val withIp = SignInActivityCopy.captionTail(event(1))
        assertEquals(listOf(" · Password", " · ", "1.2.3.4"), withIp.map { it.text })
        assertTrue(withIp[2].mono)
        assertEquals("1 offence", DevicesCopy.offences(1))
        assertEquals("3 offences", DevicesCopy.offences(3))
    }

    /** sign-in-security.tsx:60,71-72 (W122 PA-F2): the paused event and its reasons read as the web's. */
    @Test fun thePausedEventAndItsReasonsHaveTheWebsLabels() {
        assertEquals("New-device password sign-in paused", SignInActivityCopy.eventLabel("password_paused"))
        assertEquals("Password sign-in paused", SignInActivityCopy.reasonLabel("password_paused"))
        assertEquals("Daily limit reached", SignInActivityCopy.reasonLabel("daily_limit"))
    }
}

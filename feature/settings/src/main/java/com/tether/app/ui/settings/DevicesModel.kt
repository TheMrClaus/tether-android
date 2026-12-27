package com.tether.app.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import com.tether.app.client.AppSignIn
import com.tether.app.client.SignInActivityEvent
import com.tether.app.client.ClientIpStatus
import com.tether.app.client.BlockedAddress
import com.tether.app.client.DeviceSecuritySource
import com.tether.app.client.FreshPairingCode
import com.tether.app.client.LabelText
import com.tether.app.client.OutstandingPairing
import com.tether.app.client.PairedDevice
import com.tether.app.client.Passkey
import com.tether.app.client.PasskeyAuthenticator
import com.tether.app.client.PasskeyPolicySource
import com.tether.app.client.PasskeyRegistered
import com.tether.app.client.PasskeyRegistration
import com.tether.app.client.PasskeyRules
import com.tether.app.client.PasskeysView
import com.tether.app.client.SecurityResult
import com.tether.app.client.SecuritySession
import com.tether.app.client.SessionMethod
import com.tether.app.ui.util.relativeTime
import com.tether.app.protocol.i18n.tr
import com.tether.app.protocol.i18n.trn
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import com.tether.app.ui.prefs.PasskeyOfferStore
import kotlinx.coroutines.launch

/*
 * T10.4: Settings -> Devices below Notifications (settings-dialog.tsx 887c222 :2101-2102):
 * SignInSecuritySection (Passkeys, Signed-in sessions) then PairedDevicesSection, editable from the
 * phone like the web (owner, 2026-10-02; tether #236). Until #236 is deployed the server answers a
 * phone sign-in 403 "This needs an owner sign-in …": the panel says so once, keeps what it can show,
 * and asks again only when the operator taps Check again (never by itself).
 */

/** The web's words (paired-devices.tsx, sign-in-security.tsx, the two hooks) and the app's own where the web has none. */
object DevicesCopy {
    // Blocked addresses (sign-in-security.tsx:366-424, use-sign-in-security.ts:285-333).
    val BLOCKED_TITLE: String get() = tr("Blocked addresses")
    val BLOCKED_CAPTION: String get() = tr("Addresses that used up their sign-in attempts get no sign-in until the block ends. Repeat blocks last longer: 15 minutes, 1 hour, then 24 hours.")
    val SIGN_IN_LIMITS: String get() = tr("Sign-in limits:")
    val CHECKING_LIMITS: String get() = tr("checking…")
    val LOCKOUTS_FAILED: String get() = tr("Couldn't load blocked addresses.")
    val LOCKOUTS_CHECKING: String get() = tr("Checking blocked addresses…")
    val LOCKOUTS_EMPTY: String get() = tr("No addresses are blocked.")
    val LOCKOUTS_OFF: String get() = tr("In-app blocking is off (TETHER_LOGIN_LOCKOUT=0).")
    val CLEAR: String get() = tr("Clear")
    /** sign-in-security.tsx:410-419 (W122 PA-F2), one space where the JSX wraps. */
    fun passwordPaused(until: String) = tr("Password sign-in from new devices is paused until {until} after too many failed attempts. Passkeys, and browsers and devices you have signed in on before, still work.", "until" to until)
    /** sign-in-security.tsx:298-299 (PK-1): the switch under Password sign-in. */
    val OFFER_TITLE: String get() = tr("Offer a passkey after a password sign-in")
    val OFFER_NOTE: String get() = tr("On this browser. Turn on to be asked again after \u201CDon\u2019t ask\u201D.")
    val CLEARING: String get() = tr("Clearing…")
    val REQUEST_FAILED: String get() = tr("The request failed.")
    fun clearLabel(ip: String) = tr("Clear the block on {ip}", "ip" to ip)
    fun offences(n: Int) = trn(n, "{n} offence", "{n} offences")
    fun blockedUntil(time: String) = tr("Blocked until {time}", "time" to time)
    fun cleared(ip: String) = tr("Cleared {ip}. It can try to sign in again.", "ip" to ip)
    fun clearFailed(ip: String, why: String) = tr("Couldn't clear {ip}: {why}", "ip" to ip, "why" to why)

    // Recent sign-in activity (sign-in-security.tsx:426-496).
    val ACTIVITY_TITLE: String get() = tr("Recent sign-in activity")
    val ACTIVITY_CAPTION: String get() = tr("The last 50 sign-in events on this console, newest first. Addresses are as Tether reads them \u2014 see Client IP source under Advanced.")
    val ACTIVITY_FAILED: String get() = tr("Couldn't load sign-in activity.")
    val ACTIVITY_CHECKING: String get() = tr("Checking activity…")
    val ACTIVITY_EMPTY: String get() = tr("No sign-in activity recorded yet.")
    val ACTIVITY_REFRESH: String get() = tr("Refresh")
    val SHOW_FEWER: String get() = tr("Show fewer")
    fun showAll(n: Int) = tr("Show all {n}", "n" to n)
    const val ACTIVITY_VISIBLE = 10

    // Paired devices (paired-devices.tsx).
    val DEVICES_TITLE: String get() = tr("Paired devices")
    val DEVICES_CAPTION: String get() = tr("Native clients that hold their own access token for this server.")
    val CODE_LABEL: String get() = tr("Pairing code")
    val CODE_SHOWN_ONCE: String get() = tr("Shown once.")
    val CODE_NOTE: String get() = tr(" Tether stores only a hash of this code, so it cannot be displayed again — enter it in the app before it expires, or pair again for a new one.")
    val COPY: String get() = tr("Copy code")
    val COPIED: String get() = tr("Copied")
    val EXPIRED: String get() = tr("Expired. Pair again for a new code.")
    fun expiresIn(label: String) = tr("Expires in {label}", "label" to label)
    /**
     * The time inside a sentence about the past: the app's relative time, which in another language also
     * says it is past ("há 5 min", "em 12 de set."). Both templates are the bare time in English.
     */
    fun since(timestamp: Long, now: Long): String {
        val time = relativeTime(timestamp, now)
        val age = (now - timestamp) / 1000
        return when {
            age < 60 -> time
            age < 7 * 86_400 -> tr("{time}", "time" to time, ctx = "elapsed")
            else -> tr("{date}", "date" to time, ctx = "on-date")
        }
    }
    fun pairedLine(paired: String, seen: String) = tr("paired {paired} · last seen {seen}", "paired" to paired, "seen" to seen)
    fun revokeLabel(label: String) = tr("Revoke {label}", "label" to label)
    val REVOKE: String get() = tr("Revoke")
    val DEVICES_EMPTY: String get() = tr("Pairing lets the Tether Android app sign in with a token of its own, which is how a phone connects when this server sits behind an SSO proxy it cannot log in to.")
    val DEVICES_CHECKING: String get() = tr("Checking paired devices…")
    val PAIR: String get() = tr("Pair a device")
    val PAIRING: String get() = tr("Pairing…")
    fun pairHint(others: Int) = when (others) {
        0 -> tr("Creates a one-time code, good for five minutes and one device.")
        1 -> tr("Creates a one-time code. One earlier code is still unclaimed and cannot be shown again.")
        else -> tr("Creates a one-time code. {others} earlier codes are still unclaimed and cannot be shown again.", "others" to others)
    }
    val REVOKE_TITLE: String get() = tr("Revoke this device?")
    fun revokeBody(label: String) = tr("{label} loses access immediately and its live connection is closed. It has to be paired again with a new code.", "label" to label)
    val REVOKE_CONFIRM: String get() = tr("Revoke device")
    fun revoked(disconnected: Int) =
        if (disconnected > 0) {
            trn(disconnected, "Device revoked. {n} live connection closed.", "Device revoked. {n} live connections closed.")
        } else {
            tr("Device revoked.")
        }
    val DEVICES_LOAD_FAILED: String get() = tr("Paired devices could not be loaded.")
    val PAIR_FAILED: String get() = tr("A pairing code could not be created.")
    val UNUSABLE_CODE: String get() = tr("The server returned an unusable pairing code.")
    val REVOKE_FAILED: String get() = tr("That device could not be revoked.")

    // Passkeys and sessions (sign-in-security.tsx).
    val PASSKEYS_TITLE: String get() = tr("Passkeys")
    val PASSKEYS_CAPTION: String get() = tr("A passkey replaces the password with your device’s own screen lock or security key. It is phishing-resistant, and you can register one for each device you sign in from.")
    val SYNCED: String get() = tr("Synced")
    fun passkeyLine(added: String, used: String?) =
        if (used != null) tr("added {added} · last used {value}", "added" to added, "value" to used) else tr("added {added} · never used", "added" to added)
    fun renameLabel(label: String) = tr("Rename {label}", "label" to label)
    fun removeLabel(label: String) = tr("Remove {label}", "label" to label)
    val REMOVE: String get() = tr("Remove")
    val PASSKEYS_EMPTY: String get() = tr("No passkeys yet. Add one to sign in without a password.")
    val PASSKEYS_CHECKING: String get() = tr("Checking passkeys…")
    val PASSKEYS_NEED_HTTPS: String get() = tr("Passkeys need HTTPS (or localhost) to work — this console is neither right now.")
    val ADD_PASSKEY: String get() = tr("Add a passkey")
    val ADDING_PASSKEY: String get() = tr("Adding…")
    /** The web's placeholder says "this laptop"; the app is a phone. */
    val PASSKEY_LABEL_PLACEHOLDER: String get() = tr("Label (e.g. this phone)")
    val PASSKEY_LABEL: String get() = tr("Passkey label")
    const val DEFAULT_PASSKEY_LABEL = "Passkey"
    val PASSKEY_DISMISSED: String get() = tr("Passkey prompt dismissed.")
    val PASSKEY_DUPLICATE: String get() = tr("This authenticator already has a passkey for Tether.")
    val ADD_PASSKEY_FAILED: String get() = tr("The passkey could not be added.")
    val PASSWORD_TITLE: String get() = tr("Password sign-in")
    val PASSWORD_ENV: String get() = tr("Set by TETHER_PASSKEY_REQUIRED in the environment")
    val PASSWORD_NEEDS_PASSKEY: String get() = tr("Add a passkey before turning off the password")
    val PASSWORD_ON: String get() = tr("Sign in with a password, in addition to any passkeys")
    val REMOVE_PASSKEY_TITLE: String get() = tr("Remove this passkey?")
    /** sign-in-security.tsx:315 (v0.2.39), verbatim. */
    fun removePasskeyBody(label: String) =
        tr("{label} will no longer be able to sign in to Tether, and the browsers and phones that signed in with it are signed out. " +
            "Sign-ins made before this update are not signed out when you remove a passkey.", "label" to label)
    val REMOVE_PASSKEY_CONFIRM: String get() = tr("Remove passkey")
    val SESSIONS_TITLE: String get() = tr("Signed-in sessions")
    val SESSIONS_CAPTION: String get() = tr("Every browser or device currently signed in to this console.")
    fun sessionLine(started: String, active: String) = tr("started {started} · active {active}", "started" to started, "active" to active)
    val UNKNOWN_DEVICE: String get() = tr("Unknown device")
    val SIGN_OUT: String get() = tr("Sign out", ctx = "session")
    val SIGN_OUT_LABEL: String get() = tr("Sign out this session")
    val SESSIONS_CHECKING: String get() = tr("Checking sessions…")
    val SIGN_OUT_OTHERS: String get() = tr("Sign out everywhere else")
    val SIGN_OUT_OTHERS_TITLE: String get() = tr("Sign out every other session?")
    val PASSKEY_ADDED: String get() = tr("Passkey added.")
    val PASSKEY_REMOVED: String get() = tr("Passkey removed.")
    val SESSION_SIGNED_OUT: String get() = tr("Session signed out.")
    fun othersSignedOut(revoked: Int) =
        if (revoked > 0) trn(revoked, "Signed out {n} other session.", "Signed out {n} other sessions.") else tr("No other sessions to sign out.")
    val SECURITY_LOAD_FAILED: String get() = tr("Sign-in security could not be loaded.")
    val RENAME_FAILED: String get() = tr("That passkey could not be renamed.")
    val REMOVE_PASSKEY_FAILED: String get() = tr("That passkey could not be removed.")
    val POLICY_FAILED: String get() = tr("That setting could not be changed.")
    val SESSION_FAILED: String get() = tr("That session could not be signed out.")
    val OTHERS_FAILED: String get() = tr("Other sessions could not be signed out.")
    fun method(method: SessionMethod) = when (method) {
        SessionMethod.Passkey -> tr("Passkey")
        SessionMethod.Service -> tr("Service window")
        SessionMethod.AppPasskey -> tr("Android app (passkey)")
        SessionMethod.Password -> tr("Password")
    }

    // The app's own.
    /** The web's "This browser" tag: the app is a phone. */
    val THIS_DEVICE: String get() = tr("This device")
    /** paired-devices.tsx's `aria-label={`Pairing code ${code.split("").join(" ")}`}`. */
    fun codeSpoken(code: String) = tr("Pairing code {code}", "code" to code.toCharArray().joinToString(" "))
    /** T10.5: the app's own words for what only a phone can meet. */
    val PASSKEY_UNSUPPORTED: String get() = tr("No passkey provider on this phone can create one. Turn one on in Android Settings, then try again.")
    val PASSKEY_UNAVAILABLE: String get() = tr("This phone cannot create passkeys here.")
    /** r2 (security F1). */
    val PASSKEY_NEEDS_HTTPS: String get() = com.tether.app.client.PasskeyLoginCopy.NEEDS_HTTPS
    /** r2 (security F5): the ceremony made a passkey the server never saved. */
    val PASSKEY_ORPHANED: String get() = tr("The passkey was created on this phone but not saved on the server; you can remove it from your passkey manager.")
    /** r2: the web's `passkey-label-input` maxLength (the server cuts at 64). */
    const val PASSKEY_LABEL_MAX = 60
    val PASSKEY_WRONG_RP: String get() = tr("This server asked for a passkey for another address, so none was created. Add it from the address the console itself uses.")
    val SIGN_OUT_OTHERS_BODY: String get() = tr("This phone stays signed in. Every other session closes immediately.")
    val SIGNED_OUT_HERE: String get() = tr("This phone was signed out of this server. Sign in again from the start screen.")
    val OWNER_NEEDED: String get() = tr("This server is older than the app's owner sign-ins (tether #236), so it asks for an owner sign-in here. Update the server, then check again.")
    val CHECK_AGAIN: String get() = tr("Check again")
    val SIGNED_OUT: String get() = tr("This phone is not signed in to this server.")
    val NOT_SENT: String get() = tr("Nothing was sent: the app is now signed in to another server.")
    val LOCAL_NETWORK: String get() = tr("Local network access is blocked, so this server cannot be reached.")
    fun blocked(code: Int) = tr("A sign-in page answered instead of Tether (HTTP {code}). Nothing was sent past it.", "code" to code)
}

/** Which of the two web hooks a write belongs to (each has its own `busy`). */
enum class DevicesArea { Devices, Security }

enum class DevicesAction { Pair, Revoke, Rename, AddPasskey, RemovePasskey, Policy, SignOutSession, SignOutOthers }

/** A line under a section: [error] true is the web's `role="alert"` warning, else its `role="status"` notice. */
data class DevicesLine(val text: String, val error: Boolean)

/**
 * Whether a paired device is the one this phone is signed in with. A session-cookie sign-in holds no
 * device token in force, so no device is this phone. For a device token: tether #240 (unmerged) marks
 * the caller's own entry `current: true`; when an entry is so marked it is this phone and no other
 * is. An older server marks none: the token's own device is necessarily in the list, so when it is
 * the only one it is this phone; otherwise it may be any of them.
 */
enum class SelfMatch { No, Yes, Maybe }

/** The pure decisions, tested on their own. */
object DevicesRules {
    fun selfMatch(signIn: AppSignIn?, devices: List<PairedDevice>, device: PairedDevice): SelfMatch = when (signIn) {
        AppSignIn.SessionCookie -> SelfMatch.No
        AppSignIn.DeviceToken -> when {
            devices.any { it.current } -> if (device.current) SelfMatch.Yes else SelfMatch.No
            devices.size == 1 && devices[0].id == device.id -> SelfMatch.Yes
            else -> SelfMatch.Maybe
        }
        null -> SelfMatch.Maybe
    }

    /** paired-devices.tsx's revoke confirmation, exactly the web's (ta-coik.5: no app-only lines for this phone). */
    fun revokeBody(label: String): List<String> = listOf(DevicesCopy.revokeBody(label))

    /** paired-devices.tsx `otherPairings`: unclaimed codes still live, the one on screen matched out by its expiry. */
    fun otherPairings(pairings: List<OutstandingPairing>, now: Long, shownExpiresAt: Long?): Int =
        pairings.count { it.expiresAt > now && it.expiresAt != shownExpiresAt }

    /** Seconds left on a code (the web's `Math.round`), never below 0. */
    fun secondsLeft(expiresAt: Long, now: Long): Long = maxOf(0L, Math.round((expiresAt - now) / 1000.0))

    /**
     * sign-in-security.tsx 90fbb9f's toggle note and `toggleDisabled` (`policySource === "env" ||
     * zeroPasskeys`), whatever this phone signed in with (ta-coik.5): the server decides, and its
     * answer (a 409 for a sign-in that proved no passkey) is shown as it says.
     */
    fun passwordNote(view: PasskeysView): String = when {
        view.policy.source == PasskeyPolicySource.Env -> DevicesCopy.PASSWORD_ENV
        view.passkeys.isEmpty() -> DevicesCopy.PASSWORD_NEEDS_PASSKEY
        else -> DevicesCopy.PASSWORD_ON
    }

    fun passwordToggleable(view: PasskeysView): Boolean =
        view.policy.source != PasskeyPolicySource.Env && view.passkeys.isNotEmpty()

    /** `truncateUserAgent`, by the label rule (hidden characters dropped first). */
    fun userAgent(ua: String): String {
        val clean = LabelText.clean(ua, 400)
        if (clean.isEmpty()) return DevicesCopy.UNKNOWN_DEVICE
        return if (clean.length > 64) com.tether.app.client.TextCut.cut(clean, 61).trimEnd() + "…" else clean
    }

    /** A server label by the label rule; one that cleans to nothing falls back like the web's reader. */
    fun label(text: String, fallback: String): String = LabelText.title(text, LabelText.MAX_LABEL).ifEmpty { fallback }

    /**
     * A failed call's line: Tether's own sentence cleaned by the label rule (the web shows it), or
     * the app's words for what the web cannot meet; [fallback] the web's for anything else.
     * OwnerSignInNeeded and SignedOut are panel states, not lines (null).
     */
    fun failure(result: SecurityResult<*>, fallback: String): String? = when (result) {
        is SecurityResult.Ok -> null
        is SecurityResult.OwnerSignInNeeded, is SecurityResult.SignedOut -> null
        is SecurityResult.Refused -> LabelText.error(result.message).ifEmpty { fallback }
        SecurityResult.LocalNetworkBlocked -> DevicesCopy.LOCAL_NETWORK
        is SecurityResult.Blocked -> DevicesCopy.blocked(result.code)
        is SecurityResult.NotSent -> DevicesCopy.NOT_SENT
        is SecurityResult.Unavailable -> fallback
    }
}

/**
 * The fresh code on screen (the web's component state: the ONLY copy in existence). ta-coik.15: as
 * on the web it stays, expired or not, until Settings closes, another code is minted, or this
 * device is signed out (the card says when it has expired; Copy still copies it, as the web's does).
 */
class ShownCode(val code: FreshPairingCode, val expiresAt: Long, internal val serial: Long) {
    override fun toString(): String = "ShownCode(expiresAt=$expiresAt)"
}

/** A state a seeded shot hands the controller (timing-free): nothing is fetched while it stands. */
data class DevicesSeed(
    val devices: List<PairedDevice>? = null,
    val pairings: List<OutstandingPairing> = emptyList(),
    val passkeys: PasskeysView? = null,
    val sessions: List<SecuritySession>? = null,
    val signIn: AppSignIn? = null,
    /** The owner-grade refusal, for both areas. */
    val ownerNeeded: Boolean = false,
    val devicesLine: DevicesLine? = null,
    val securityLine: DevicesLine? = null,
    /** A code already on screen (the goldens' FAKE one). */
    val code: FreshPairingCode? = null,
    /** T10.5: a Sign-in security write in flight (the goldens' "Adding…"). */
    val securityBusy: DevicesAction? = null,
    /** D3-08: null = not read yet (the section reads "Checking blocked addresses…"). */
    val lockouts: List<BlockedAddress>? = null,
    val lockoutsEnabled: Boolean = true,
    val clientIp: ClientIpStatus? = null,
    val passwordPausedUntil: Long? = null,
    /** PK-1: the "Offer a passkey after a password sign-in" switch (the goldens' Off). */
    val offerAllowed: Boolean = true,
    val lockoutsError: String? = null,
    val clearing: String? = null,
    val clearError: String? = null,
    val clearNotice: String? = null,
    /** D3-09: null = not read yet. */
    val activity: List<SignInActivityEvent>? = null,
    val activityError: String? = null,
    val activityExpanded: Boolean = false,
)

/**
 * The panel's state and calls for ONE server ([origin]), held by the dialog (not the tab): a tab
 * change neither cancels a call nor loses its answer or the code on screen; closing Settings drops
 * it all (the code with it, as the web's dialog close does). Never saved state: a rotation or a
 * recreation starts with nothing and sends nothing but the opening reads.
 *
 * Writes follow the web's two hooks: one in flight per area ([busy] set in the tap's own frame, so
 * a second tap starts nothing), each followed by a re-read; reads overlap safely (only the newest
 * may write the lists). Every answer must be about [origin], or it is dropped. Nothing is retried.
 */
@Stable
class DevicesController(
    internal val source: DeviceSecuritySource,
    val origin: String?,
    parent: CoroutineScope,
    seed: DevicesSeed? = null,
    private val clipboard: PairingClipboard = PairingClipboard.None,
    /** T10.5: Credential Manager on a device, a fake in tests; [PasskeyAuthenticator.None] offers nothing. */
    val authenticator: PasskeyAuthenticator = PasskeyAuthenticator.None,
    /** PK-1 / PK-4: where this phone keeps "offer a passkey after a password sign-in" (per server origin); null = no switch state to read or write. */
    private val offers: PasskeyOfferStore? = null,
) {
    private val job = SupervisorJob(parent.coroutineContext[Job])
    private val scope = CoroutineScope(parent.coroutineContext + job)

    var devices: List<PairedDevice>? by mutableStateOf(seed?.devices)
        private set
    var pairings: List<OutstandingPairing> by mutableStateOf(seed?.pairings.orEmpty())
        private set
    var passkeys: PasskeysView? by mutableStateOf(seed?.passkeys)
        private set
    var sessions: List<SecuritySession>? by mutableStateOf(seed?.sessions)
        private set
    var signIn: AppSignIn? by mutableStateOf(seed?.signIn)
        private set
    /**
     * r2 (verifier F3): the owner-grade refusal, PER AREA (the web's two hooks): one area's reads
     * succeeding never clears the other's note.
     */
    var devicesOwnerNeeded: Boolean by mutableStateOf(seed?.ownerNeeded == true)
        private set
    var securityOwnerNeeded: Boolean by mutableStateOf(seed?.ownerNeeded == true)
        private set

    fun ownerNeeded(area: DevicesArea): Boolean = if (area == DevicesArea.Devices) devicesOwnerNeeded else securityOwnerNeeded
    var signedOut: Boolean by mutableStateOf(false)
        private set
    var devicesLine: DevicesLine? by mutableStateOf(seed?.devicesLine)
        private set
    var securityLine: DevicesLine? by mutableStateOf(seed?.securityLine)
        private set
    var devicesBusy: DevicesAction? by mutableStateOf(null)
        private set
    var securityBusy: DevicesAction? by mutableStateOf(seed?.securityBusy)
        private set
    // D3-08 / D3-09: the sign-in audit sections (hooks/use-sign-in-security.ts lockouts*, clear*, activity*).
    var lockouts: List<BlockedAddress> by mutableStateOf(seed?.lockouts.orEmpty())
        private set
    var lockoutsLoaded: Boolean by mutableStateOf(seed?.lockouts != null)
        private set
    var lockoutsEnabled: Boolean by mutableStateOf(seed?.lockoutsEnabled != false)
        private set
    var clientIp: ClientIpStatus? by mutableStateOf(seed?.clientIp)
        private set
    /** W122 PA-F2: new-device password sign-in is paused until this time (ms), else null. */
    var passwordPausedUntil: Long? by mutableStateOf(seed?.passwordPausedUntil)
        private set
    /** PK-1 (sign-in-security.tsx:121): the offer is allowed unless "Don't ask again" was pressed for this server; on until read. */
    var offerAllowed: Boolean by mutableStateOf(seed?.offerAllowed != false)
        private set
    private var offerTouched = false

    /** Reads this server's "Don't ask" once the panel is on screen (a seed's own value stands until then). */
    suspend fun loadOffer() {
        val o = origin ?: return
        val store = offers ?: return
        val allowed = !store.passkeyOffer(o).dontAsk
        if (!offerTouched) offerAllowed = allowed
    }

    /** sign-in-security.tsx:126-131 toggleOffer: on -> Don't ask (dontAsk), off -> offer again (dontAsk cleared, snooze cleared; a hasPasskey mark stays). */
    fun toggleOffer() {
        val o = origin ?: return
        val store = offers ?: return
        val allow = !offerAllowed
        offerTouched = true
        offerAllowed = allow
        scope.launch {
            val now = store.passkeyOffer(o)
            store.setPasskeyOffer(o, if (allow) now.copy(dontAsk = false, snoozedUntil = 0L) else now.copy(dontAsk = true))
        }
    }
    var lockoutsError: String? by mutableStateOf(seed?.lockoutsError)
        private set
    var clearing: String? by mutableStateOf(seed?.clearing)
        private set
    var clearError: String? by mutableStateOf(seed?.clearError)
        private set
    var clearNotice: String? by mutableStateOf(seed?.clearNotice)
        private set
    var activity: List<SignInActivityEvent> by mutableStateOf(seed?.activity.orEmpty())
        private set
    var activityLoaded: Boolean by mutableStateOf(seed?.activity != null)
        private set
    var activityLoading: Boolean by mutableStateOf(false)
        private set
    var activityError: String? by mutableStateOf(seed?.activityError)
        private set
    /** "Show all N" / "Show fewer": starts collapsed. */
    var activityExpanded: Boolean by mutableStateOf(seed?.activityExpanded == true)
        private set

    var shown: ShownCode? by mutableStateOf(seed?.code?.let { ShownCode(it, it.expiresAt, 0L) })
        private set
    /** T10.5: bumped by every passkey this panel added (the label field clears on it, as the web's does). */
    var passkeysAdded: Int by mutableStateOf(0)
        private set

    private var opened = seed != null
    private var devicesTicket = 0L
    private var securityTicket = 0L
    private var activityTicket = 0L
    private var codeSerial = 0L

    /** The Devices tab opened: read once per controller (a seed counts as read). */
    fun open() {
        if (opened) return
        opened = true
        refresh()
    }

    /** Both readers (the web's two `refresh()`s); Check again calls it too. */
    fun refresh() {
        if (origin == null) {
            signedOut = true
            return
        }
        refreshDevices()
        refreshSecurity()
    }

    /**
     * [afterMaybeSelf] (r2, security F2): the re-read right after revoking a device that may have been
     * this phone. Tether's own 401 then means it was: the client is told the credential is dead
     * (compare-and-clear) and the panel signs out here, instead of waiting for the socket close.
     */
    private fun refreshDevices(afterMaybeSelf: Boolean = false): Job? {
        val o = origin ?: return null
        val ticket = ++devicesTicket
        return scope.launch {
            val r = source.devices(o)
            if (ticket != devicesTicket || !mine(r)) return@launch
            when (r) {
                is SecurityResult.Ok -> {
                    devices = r.value.devices
                    pairings = r.value.pairings
                    signIn = r.signIn
                    devicesOwnerNeeded = false
                    if (devicesLine?.error == true) devicesLine = null
                }
                is SecurityResult.SignedOut -> if (afterMaybeSelf && r.origin != null) {
                    r.handle?.let(source::credentialRejected)
                    signedOutHere()
                } else {
                    settle(r, DevicesArea.Devices, DevicesCopy.DEVICES_LOAD_FAILED)
                }
                else -> settle(r, DevicesArea.Devices, DevicesCopy.DEVICES_LOAD_FAILED)
            }
        }
    }

    private fun refreshSecurity(): Job? {
        val o = origin ?: return null
        val ticket = ++securityTicket
        return scope.launch {
            // uss.ts:250-289: one Promise.all. Blocked addresses and activity are read with the listing but fail on their own;
            // a passkeys or sessions failure rejects the whole read, and then neither of the two is applied.
            val p = async { source.passkeys(o) }
            val s = async { source.sessions(o) }
            val l = async { source.lockouts(o) }
            val a = async { source.activity(o) }
            val pr = p.await()
            val sr = s.await()
            val lr = l.await()
            val ar = a.await()
            if (ticket != securityTicket || !mine(pr) || !mine(sr)) return@launch
            if (pr is SecurityResult.Ok && sr is SecurityResult.Ok) {
                passkeys = pr.value
                sessions = sr.value
                signIn = pr.signIn
                securityOwnerNeeded = false
                if (securityLine?.error == true) securityLine = null
                if (lr is SecurityResult.Ok && mine(lr)) {
                    lockouts = lr.value.lockouts
                    lockoutsEnabled = lr.value.enabled
                    lockoutsLoaded = true
                    lockoutsError = null
                    clientIp = lr.value.clientIp
                    passwordPausedUntil = lr.value.passwordPausedUntil
                } else {
                    lockoutsError = DevicesCopy.LOCKOUTS_FAILED
                }
                if (ar is SecurityResult.Ok && mine(ar)) {
                    activity = ar.value
                    activityLoaded = true
                    activityLoading = false
                    activityError = null
                } else {
                    activityLoading = false
                    activityError = DevicesCopy.ACTIVITY_FAILED
                }
            } else {
                settle(if (pr !is SecurityResult.Ok) pr else sr, DevicesArea.Security, DevicesCopy.SECURITY_LOAD_FAILED)
            }
        }
    }

    /** uss.ts:294-307: the trail alone; its own ticket, so a stale answer never overwrites a newer one; a failure keeps the old rows. */
    fun refreshActivity(): Boolean {
        val o = origin ?: return false
        if (signedOut) return false
        val ticket = ++activityTicket
        activityLoading = true
        scope.launch {
            val r = source.activity(o)
            if (ticket != activityTicket || !mine(r)) return@launch
            if (r is SecurityResult.Ok) {
                activity = r.value
                activityLoaded = true
                activityLoading = false
                activityError = null
            } else {
                activityLoading = false
                activityError = DevicesCopy.ACTIVITY_FAILED
                if (r is SecurityResult.SignedOut) signedOut = true
            }
        }
        return true
    }

    fun toggleActivityExpanded() {
        activityExpanded = !activityExpanded
    }

    /**
     * uss.ts:309-333: lifts one address's block (no confirmation), then reads everything again (the trail gains "Address
     * unblocked"). The notice or error stays until the next Clear. One clear at a time.
     */
    fun clearLockout(ip: String): Boolean {
        val o = origin ?: return false
        if (signedOut || clearing != null) return false
        clearing = ip
        clearError = null
        clearNotice = null
        scope.launch {
            try {
                val r = source.clearLockout(o, ip)
                if (!mine(r)) return@launch
                when (r) {
                    is SecurityResult.Ok -> clearNotice = DevicesCopy.cleared(ip)
                    is SecurityResult.OwnerSignInNeeded -> {
                        securityOwnerNeeded = true
                        clearError = DevicesCopy.clearFailed(ip, LabelText.error(r.message).ifEmpty { DevicesCopy.REQUEST_FAILED })
                    }
                    is SecurityResult.SignedOut -> {
                        signedOut = true
                        clearError = DevicesCopy.clearFailed(ip, DevicesCopy.REQUEST_FAILED)
                    }
                    else -> clearError = DevicesCopy.clearFailed(ip, DevicesRules.failure(r, DevicesCopy.REQUEST_FAILED) ?: DevicesCopy.REQUEST_FAILED)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                clearError = DevicesCopy.clearFailed(ip, DevicesCopy.REQUEST_FAILED)
            } finally {
                clearing = null
            }
            refreshSecurity()
        }
        return true
    }

    /** "Pair a device": no confirmation (the web). The code lands here only, and only for this server. */
    fun pair(): Boolean = write(DevicesArea.Devices, DevicesAction.Pair) { o ->
        val r = source.pair(o)
        if (!mine(r)) return@write
        if (r is SecurityResult.Ok) {
            forgetCode()
            val fresh = ShownCode(r.value, r.value.expiresAt, ++codeSerial)
            shown = fresh
            signIn = r.signIn
            refreshDevices()
        } else {
            settle(r, DevicesArea.Devices, if (r is SecurityResult.Unavailable && r.code in 200..299) DevicesCopy.UNUSABLE_CODE else DevicesCopy.PAIR_FAILED)
        }
    }

    /**
     * Revoke one device (asked first by the panel, as on the web). [self]: this phone, as far as known.
     * A row the server's id does not let us name (r2, verifier F1/F2) is never sent. Once this phone is
     * known revoked, the client drops the dead credential at once (r2, security F2).
     */
    fun revoke(device: PairedDevice, self: SelfMatch): Boolean {
        if (!device.actionable) return false
        return write(DevicesArea.Devices, DevicesAction.Revoke) { o ->
            val r = source.revokeDevice(o, device.id)
            if (!mine(r)) return@write
            if (r is SecurityResult.Ok) {
                devicesLine = DevicesLine(DevicesCopy.revoked(r.value.disconnected), error = false)
                if (self == SelfMatch.Yes) {
                    r.handle?.let(source::credentialRejected)
                    return@write signedOutHere()
                }
            } else {
                settle(r, DevicesArea.Devices, DevicesCopy.REVOKE_FAILED)
            }
            // The web re-lists either way (a 404 means the list on screen is the stale thing).
            refreshDevices(afterMaybeSelf = r is SecurityResult.Ok && self == SelfMatch.Maybe)
        }
    }

    fun renamePasskey(passkey: Passkey, label: String): Boolean {
        if (!passkey.actionable) return false
        val next = label.trim()
        if (next.isEmpty() || next == passkey.label) return false
        return write(DevicesArea.Security, DevicesAction.Rename) { o ->
            val r = source.renamePasskey(o, passkey.id, next)
            if (!mine(r)) return@write
            if (r !is SecurityResult.Ok) settle(r, DevicesArea.Security, DevicesCopy.RENAME_FAILED)
            refreshSecurity()
        }
    }

    /**
     * T10.5, the web's registerPasskey: a challenge, the ceremony on this phone, the answer with
     * [label] (`label.trim() || "Passkey"`), then a re-read. No confirmation of the app's own: the tap
     * opens Credential Manager's prompt, which the operator unlocks or closes. The prompt is asked
     * only for this server's own host as the rpId (PasskeyRules.ceremonyOptions; ta-coik.1 r2: no
     * parent, no sibling); anything else creates nothing.
     */
    fun addPasskey(label: String): Boolean {
        if (!authenticator.available || passkeys?.passkeysUsable != true) return false
        // r2 (security F1): no ceremony and no call for an http server.
        if (origin == null || !PasskeyRules.ceremonyAllowed(origin)) return false
        return write(DevicesArea.Security, DevicesAction.AddPasskey) { o ->
            // PK-4: the ceremony is shared with the offer after a password sign-in (core/net PasskeyRegistration).
            val named = label.trim().ifEmpty { DevicesCopy.DEFAULT_PASSKEY_LABEL }
            when (val done = PasskeyRegistration.register(source, authenticator, o, named, current = ::mine)) {
                PasskeyRegistered.Stale -> Unit
                is PasskeyRegistered.OptionsRefused -> settle(done.result, DevicesArea.Security, DevicesCopy.ADD_PASSKEY_FAILED)
                // ta-coik.1 r2: the server's own host exactly (canonical spelling), handed over as checked.
                PasskeyRegistered.WrongRelyingParty -> failLine(DevicesCopy.PASSKEY_WRONG_RP)
                PasskeyRegistered.Dismissed -> failLine(DevicesCopy.PASSKEY_DISMISSED)
                PasskeyRegistered.Duplicate -> failLine(DevicesCopy.PASSKEY_DUPLICATE)
                PasskeyRegistered.Unsupported -> failLine(DevicesCopy.PASSKEY_UNSUPPORTED)
                PasskeyRegistered.Failed -> failLine(DevicesCopy.ADD_PASSKEY_FAILED)
                is PasskeyRegistered.Added -> {
                    securityLine = DevicesLine(DevicesCopy.PASSKEY_ADDED, false)
                    passkeysAdded += 1
                    refreshSecurity()
                }
                // r2 (security F5): a passkey exists on this phone the server did not confirm saving.
                is PasskeyRegistered.Orphaned -> {
                    val r = done.result
                    if (r is SecurityResult.OwnerSignInNeeded && mine(r)) securityOwnerNeeded = true
                    // r3: Tether's own 401 still signs the panel out, as settle() does; the unsaved line stays.
                    if (r is SecurityResult.SignedOut && mine(r)) signedOut = true
                    val why = (r as? SecurityResult.Refused)?.takeIf { mine(it) }?.let { DevicesRules.failure(it, DevicesCopy.ADD_PASSKEY_FAILED) }
                    failLine(listOfNotNull(why, DevicesCopy.PASSKEY_ORPHANED).joinToString(" "))
                }
            }
        }
    }

    private fun failLine(text: String) {
        securityLine = DevicesLine(text, error = true)
    }

    fun removePasskey(passkey: Passkey): Boolean {
        if (!passkey.actionable) return false
        return write(DevicesArea.Security, DevicesAction.RemovePasskey) { o ->
            val r = source.removePasskey(o, passkey.id)
            if (!mine(r)) return@write
            if (r is SecurityResult.Ok) securityLine = DevicesLine(DevicesCopy.PASSKEY_REMOVED, false) else settle(r, DevicesArea.Security, DevicesCopy.REMOVE_PASSKEY_FAILED)
            refreshSecurity()
        }
    }

    /**
     * The password switch: no confirmation (the web); sent from any sign-in, as the web sends it
     * (ta-coik.5), and the server's answer is shown as it says (its 409 for a sign-in that proved no
     * passkey included).
     */
    fun setPasswordLogin(enabled: Boolean): Boolean = write(DevicesArea.Security, DevicesAction.Policy) { o ->
        val r = source.setPasswordLogin(o, enabled)
        if (!mine(r)) return@write
        if (r is SecurityResult.Ok) {
            passkeys = passkeys?.copy(policy = r.value)
        } else {
            settle(r, DevicesArea.Security, DevicesCopy.POLICY_FAILED)
        }
    }

    /** One session's Sign out: no confirmation (the web); the current session has no key. */
    fun revokeSession(session: SecuritySession): Boolean {
        if (session.current || !session.actionable) return false
        return write(DevicesArea.Security, DevicesAction.SignOutSession) { o ->
            val r = source.revokeSession(o, session.id)
            if (!mine(r)) return@write
            if (r is SecurityResult.Ok) securityLine = DevicesLine(DevicesCopy.SESSION_SIGNED_OUT, false) else settle(r, DevicesArea.Security, DevicesCopy.SESSION_FAILED)
            refreshSecurity()
        }
    }

    /** "Sign out everywhere else" (asked first by the panel, as on the web). */
    fun revokeOtherSessions(): Boolean = write(DevicesArea.Security, DevicesAction.SignOutOthers) { o ->
        val r = source.revokeOtherSessions(o)
        if (!mine(r)) return@write
        if (r is SecurityResult.Ok) securityLine = DevicesLine(DevicesCopy.othersSignedOut(r.value.revoked), false) else settle(r, DevicesArea.Security, DevicesCopy.OTHERS_FAILED)
        refreshSecurity()
    }

    /** Copy the code on screen, as the web's Copy code: onto a sensitive clip, left there (see [PairingClipboard]). */
    fun copyCode(): Boolean {
        val code = shown?.code ?: return false
        return clipboard.copy(code.code)
    }

    /** Settings closed or another server: the code on screen goes (the clipboard is left alone, as on the web); nothing in flight answers here any more. */
    fun dispose() {
        forgetCode()
        job.cancel()
    }

    private fun forgetCode() {
        shown = null
    }

    private fun signedOutHere() {
        forgetCode()
        devicesLine = DevicesLine(DevicesCopy.SIGNED_OUT_HERE, error = false)
        signedOut = true
    }

    private fun mine(r: SecurityResult<*>): Boolean = origin != null && (r.origin == null || r.origin == origin)

    private fun settle(r: SecurityResult<*>, area: DevicesArea, fallback: String) {
        when (r) {
            is SecurityResult.OwnerSignInNeeded -> if (area == DevicesArea.Devices) devicesOwnerNeeded = true else securityOwnerNeeded = true
            is SecurityResult.SignedOut -> signedOut = true
            else -> {
                val line = DevicesLine(DevicesRules.failure(r, fallback) ?: fallback, error = true)
                if (area == DevicesArea.Devices) devicesLine = line else securityLine = line
            }
        }
    }

    private fun write(area: DevicesArea, action: DevicesAction, call: suspend (String) -> Unit): Boolean {
        val o = origin ?: return false
        if (signedOut) return false
        if ((if (area == DevicesArea.Devices) devicesBusy else securityBusy) != null) return false
        if (area == DevicesArea.Devices) {
            devicesBusy = action
            devicesLine = null
        } else {
            securityBusy = action
            securityLine = null
        }
        scope.launch {
            try {
                call(o)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Never silent: the web's generic failure for that area.
                val line = DevicesLine(if (area == DevicesArea.Devices) DevicesCopy.DEVICES_LOAD_FAILED else DevicesCopy.SECURITY_LOAD_FAILED, true)
                if (area == DevicesArea.Devices) devicesLine = line else securityLine = line
            } finally {
                if (area == DevicesArea.Devices) devicesBusy = null else securityBusy = null
            }
        }
        return true
    }
}

/**
 * The controller for the dialog: one per (source, server), in plain `remember` (never saved), and
 * disposed (the code dropped, the clipboard left alone, its calls cancelled) when the dialog closes or
 * the server changes.
 */
@Composable
fun rememberDevicesController(
    source: DeviceSecuritySource,
    origin: String?,
    seed: DevicesSeed? = null,
    clipboard: PairingClipboard = PairingClipboard.None,
    authenticator: PasskeyAuthenticator = PasskeyAuthenticator.None,
    offers: PasskeyOfferStore? = null,
): DevicesController {
    val scope = rememberCoroutineScope()
    val controller = remember(source, origin, authenticator, offers) { DevicesController(source, origin, scope, seed?.takeIf { origin != null }, clipboard, authenticator, offers) }
    DisposableEffect(controller) { onDispose { controller.dispose() } }
    return controller
}

/**
 * What the Devices panel draws: [controller] for the server signed in to (its origin null when
 * signed out), [now] the clock the countdown and the "last seen" lines read (a seam for the goldens).
 */
data class DevicesBinding(
    val controller: DevicesController?,
    val now: () -> Long = { System.currentTimeMillis() },
) {
    companion object {
        val None = DevicesBinding(null)
    }
}

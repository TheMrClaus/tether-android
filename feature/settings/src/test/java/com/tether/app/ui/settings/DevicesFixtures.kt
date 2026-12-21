package com.tether.app.ui.settings

import com.tether.app.client.AppSignIn
import com.tether.app.client.ClientIpStatus
import com.tether.app.client.BlockedAddress
import com.tether.app.client.SignInActivityEvent
import com.tether.app.client.LockoutsView
import com.tether.app.client.DeviceRevoked
import com.tether.app.client.DeviceSecuritySource
import com.tether.app.client.DevicesList
import com.tether.app.client.FreshPairingCode
import com.tether.app.client.OutstandingPairing
import com.tether.app.client.PairedDevice
import com.tether.app.client.PairingCode
import com.tether.app.client.Passkey
import com.tether.app.client.PasskeyAuthenticator
import com.tether.app.client.PasskeyCeremony
import com.tether.app.client.PasskeyChallenge
import com.tether.app.client.PasskeyPolicySource
import com.tether.app.client.PasskeysView
import com.tether.app.client.PasswordPolicy
import com.tether.app.client.SecurityResult
import com.tether.app.client.SecuritySession
import com.tether.app.client.SessionMethod
import com.tether.app.client.SessionsRevoked
import com.tether.app.client.SignInHandle
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CompletableDeferred
import kotlinx.serialization.json.JsonObject

/** T10.4: the Devices panel's seeds. Every code here is a sentinel or obviously FAKE. */
object DevicesFixtures {
    const val ORIGIN = "https://console.example.test"
    const val OTHER_ORIGIN = "https://other-console.example.test"

    /** Looked for in semantics, logs, preferences, saved state and the clipboard (the server's alphabet, 8 long). */
    const val SENTINEL = "SNTL7Q9Z"

    /** What the revealed golden shows: obviously not a live code (it is never sent anywhere). */
    const val FAKE_CODE = "FAKE2345"

    const val NOW = 1_759_400_000_000L

    /** The server's relying-party id the passkeys answer carries (the web's `rpId`); the offer switch needs it. */
    const val RP_ID = "console.example.test"

    val PHONE = PairedDevice("a1b2c3d4e5f60718", "Pixel 8", NOW - 3 * 86_400_000L, NOW - 5 * 60_000L)
    val TABLET = PairedDevice("0f1e2d3c4b5a6978", "Galaxy Tab", NOW - 20 * 86_400_000L, NOW - 26 * 3_600_000L)
    val DEVICES = listOf(PHONE, TABLET)
    val PAIRINGS = listOf(OutstandingPairing("Paired device", NOW - 60_000L, NOW + 240_000L))

    val LAPTOP_KEY = Passkey("cred-AbC_123", "Laptop", NOW - 40 * 86_400_000L, NOW - 2 * 3_600_000L, backedUp = true)
    val YUBIKEY = Passkey("cred-XyZ_789", "YubiKey", NOW - 90 * 86_400_000L, 0L, backedUp = false)
    val PASSKEYS = PasskeysView(listOf(LAPTOP_KEY, YUBIKEY), PasswordPolicy(true, PasskeyPolicySource.Stored), passkeysUsable = true, rpId = RP_ID)
    val NO_PASSKEYS = PasskeysView(emptyList(), PasswordPolicy(true, PasskeyPolicySource.Stored), passkeysUsable = true, rpId = RP_ID)

    val BROWSER = SecuritySession("5e55a1d0000000000000000000000001", SessionMethod.Password, NOW - 86_400_000L, NOW - 10 * 60_000L, "Mozilla/5.0 (X11; Linux x86_64; rv:140.0) Gecko/20100101 Firefox/140.0", current = false)
    val APP = SecuritySession("5e55a1d0000000000000000000000002", SessionMethod.AppPasskey, NOW - 3 * 3_600_000L, NOW - 60_000L, "okhttp/5.4.0", current = true)
    val PASSWORD_HERE = APP.copy(method = SessionMethod.Password)
    val SESSIONS = listOf(BROWSER, APP)

    fun code(value: String = SENTINEL, expiresAt: Long = NOW + 299_000L) = FreshPairingCode(PairingCode(value), expiresAt)

    fun <T> ok(value: T, signIn: AppSignIn? = AppSignIn.SessionCookie, origin: String = ORIGIN) = SecurityResult.Ok(value, origin, signIn)

    /**
     * ta-x5e: an opaque handle for the panel tests. Its constructor is `internal` to :core:net (a
     * feature may not mint one), so the tests reach it the way no feature code can: by reflection,
     * here only. It wraps a bare object, never a credential.
     */
    fun signInHandle(): SignInHandle = SignInHandle::class.java.getDeclaredConstructor(Any::class.java).newInstance(Any())

    /** A seed: everything loaded for [ORIGIN]. */
    fun seed(signIn: AppSignIn = AppSignIn.SessionCookie, code: FreshPairingCode? = null, devices: List<PairedDevice> = DEVICES, sessions: List<SecuritySession> = SESSIONS) = DevicesSeed(
        devices = devices,
        pairings = PAIRINGS,
        passkeys = PASSKEYS,
        sessions = sessions,
        signIn = signIn,
        code = code,
        // D3-08 / D3-09: the audit sections are loaded and empty unless a shot says otherwise.
        lockouts = emptyList(),
        clientIp = ClientIpStatus("direct", "Sign-in limits: shared by all visitors", false, null, null),
        activity = emptyList(),
    )

    /** Fake addresses from the documentation ranges only. */
    val BLOCKED = BlockedAddress("203.0.113.42", NOW + 14 * 60_000L, 3)

    private fun ev(minAgo: Long, event: String, result: String = "success", method: String = "password", ip: String = "198.51.100.7", extra: (SignInActivityEvent) -> SignInActivityEvent = { it }) =
        extra(SignInActivityEvent(ts = NOW - minAgo * 60_000L, event = event, result = result, method = method, ip = ip))

    /** W122 PA-F2: a refusal with the paused reason, and the audit row the daily ceiling writes. */
    val ACTIVITY_PAUSED: List<SignInActivityEvent> = listOf(
        ev(3, "password_paused", "refused", "password", "many") { it.copy(reason = "daily_limit") },
        ev(4, "signin_refused", "refused", "password", "203.0.113.42") { it.copy(reason = "password_paused") },
        ev(40, "signin"),
    )

    val ACTIVITY: List<SignInActivityEvent> = listOf(
        ev(2, "signin"),
        ev(9, "signin_refused", "refused", "password", "203.0.113.42") { it.copy(reason = "bad_credentials", count = 4, lastTs = NOW - 9 * 60_000L, ua = "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0 Safari/537.36") },
        ev(30, "signin_refused", "refused", "password", "many") { it.copy(reason = "throttled_ip") },
        ev(55, "lockout_started", "success", "password", "203.0.113.42"),
        ev(90, "signin", "success", "odd-method"),
        ev(130, "passkey_added", "success", "settings"),
        ev(200, "logout"), ev(300, "signin"), ev(400, "device_paired"), ev(500, "signin"), ev(600, "weird_thing"), ev(700, "signin"), ev(800, "signin"), ev(900, "signin"),
    )
}

/**
 * A source that records each call and leaves it waiting until the test answers it (the way the
 * real one waits for the network). [calls] names each call; reads and writes alike.
 */
class RecordingSecuritySource : DeviceSecuritySource {
    class Call(val name: String, val origin: String, val arg: String?, val reply: CompletableDeferred<SecurityResult<*>> = CompletableDeferred()) {
        override fun toString() = "$name($origin, $arg)"
    }

    val calls = CopyOnWriteArrayList<Call>()

    /** r2 (security F2): the credential handles the panel reported dead. */
    val rejected = CopyOnWriteArrayList<SignInHandle>()

    override fun credentialRejected(handle: SignInHandle) {
        rejected += handle
    }

    val writes: List<Call> get() = calls.filter { it.name !in READS }

    fun names(): List<String> = calls.map { it.name }

    @Suppress("UNCHECKED_CAST")
    private suspend fun <T> record(name: String, origin: String, arg: String? = null): SecurityResult<T> {
        val call = Call(name, origin, arg)
        calls += call
        return call.reply.await() as SecurityResult<T>
    }

    /** Answer the oldest unanswered call named [name]. */
    fun answer(name: String, result: SecurityResult<*>) {
        val call = calls.firstOrNull { it.name == name && !it.reply.isCompleted } ?: error("no pending $name in ${names()}")
        call.reply.complete(result)
    }

    fun pending(name: String): Boolean = calls.any { it.name == name && !it.reply.isCompleted }

    /** Answer every pending read with the loaded fixtures (for [signIn]). */
    fun answerReads(
        signIn: AppSignIn? = AppSignIn.SessionCookie,
        devices: List<PairedDevice> = DevicesFixtures.DEVICES,
        passkeys: PasskeysView = DevicesFixtures.PASSKEYS,
        sessions: List<SecuritySession> = DevicesFixtures.SESSIONS,
        origin: String = DevicesFixtures.ORIGIN,
    ) {
        while (pending("devices")) answer("devices", SecurityResult.Ok(DevicesList(devices, DevicesFixtures.PAIRINGS), origin, signIn))
        while (pending("passkeys")) answer("passkeys", SecurityResult.Ok(passkeys, origin, signIn))
        while (pending("sessions")) answer("sessions", SecurityResult.Ok(sessions, origin, signIn))
    }

    // D3-08 / D3-09: the audit calls are kept apart from [calls] (the older tests count those). By default they answer at once with the
    // `lockoutsReply` / `activityReply` / `clearReply` below; a test that sets [holdAudit] answers each one itself ([answerAudit]).
    val auditCalls = CopyOnWriteArrayList<Call>()
    var holdAudit = false
    var lockoutsReply: SecurityResult<LockoutsView> = SecurityResult.Ok(LockoutsView(true, emptyList(), null), DevicesFixtures.ORIGIN, AppSignIn.SessionCookie)
    var activityReply: SecurityResult<List<SignInActivityEvent>> = SecurityResult.Ok(emptyList(), DevicesFixtures.ORIGIN, AppSignIn.SessionCookie)
    var clearReply: SecurityResult<Unit> = SecurityResult.Ok(Unit, DevicesFixtures.ORIGIN, AppSignIn.SessionCookie)

    @Suppress("UNCHECKED_CAST")
    private suspend fun <T> audit(name: String, origin: String, arg: String?, ready: SecurityResult<T>): SecurityResult<T> {
        val call = Call(name, origin, arg)
        auditCalls += call
        if (!holdAudit) return ready
        return call.reply.await() as SecurityResult<T>
    }

    fun answerAudit(name: String, result: SecurityResult<*>, newest: Boolean = false) {
        val open = auditCalls.filter { it.name == name && !it.reply.isCompleted }
        val call = (if (newest) open.lastOrNull() else open.firstOrNull()) ?: error("no pending $name in ${auditCalls.map { it.name }}")
        call.reply.complete(result)
    }

    fun auditNames(): List<String> = auditCalls.map { it.name }

    override suspend fun lockouts(origin: String) = audit("lockouts", origin, null, lockoutsReply)
    override suspend fun activity(origin: String) = audit("activity", origin, null, activityReply)
    override suspend fun clearLockout(origin: String, ip: String) = audit("clearLockout", origin, ip, clearReply)

    override suspend fun devices(origin: String) = record<DevicesList>("devices", origin)
    override suspend fun pair(origin: String) = record<FreshPairingCode>("pair", origin)
    override suspend fun revokeDevice(origin: String, deviceId: String) = record<DeviceRevoked>("revokeDevice", origin, deviceId)
    override suspend fun passkeys(origin: String) = record<PasskeysView>("passkeys", origin)
    override suspend fun renamePasskey(origin: String, passkeyId: String, label: String) = record<Unit>("rename", origin, "$passkeyId=$label")
    override suspend fun removePasskey(origin: String, passkeyId: String) = record<Unit>("removePasskey", origin, passkeyId)
    override suspend fun setPasswordLogin(origin: String, enabled: Boolean) = record<PasswordPolicy>("policy", origin, enabled.toString())
    override suspend fun sessions(origin: String) = record<List<SecuritySession>>("sessions", origin)
    override suspend fun revokeSession(origin: String, sessionId: String) = record<Unit>("revokeSession", origin, sessionId)
    override suspend fun revokeOtherSessions(origin: String) = record<SessionsRevoked>("revokeOthers", origin)
    override suspend fun passkeyRegistrationOptions(origin: String) = record<PasskeyChallenge>("registerOptions", origin)

    /** T10.5: the verify call's body parts, as sent (the answer as JSON text, the label as given). */
    val verified = CopyOnWriteArrayList<Triple<String, JsonObject, String>>()
    override suspend fun registerPasskey(origin: String, challengeId: String, response: JsonObject, label: String, source: String): SecurityResult<Passkey> {
        verified += Triple(challengeId, response, label)
        return record("registerVerify", origin, label)
    }

    companion object {
        val READS = setOf("devices", "passkeys", "sessions")
    }
}

/**
 * The source behind a seeded shot: any call is a timing dependency (and a bug), so it fails the
 * shot. An AssertionError, not an Exception (the controller shows an Exception as a failure line).
 */
object NeverCalledSecurity : DeviceSecuritySource {
    private fun no(): Nothing = throw AssertionError("a seeded shot must not call the server")
    override suspend fun devices(origin: String) = no()
    override suspend fun pair(origin: String) = no()
    override suspend fun revokeDevice(origin: String, deviceId: String) = no()
    override suspend fun passkeys(origin: String) = no()
    override suspend fun renamePasskey(origin: String, passkeyId: String, label: String) = no()
    override suspend fun removePasskey(origin: String, passkeyId: String) = no()
    override suspend fun setPasswordLogin(origin: String, enabled: Boolean) = no()
    override suspend fun sessions(origin: String) = no()
    override suspend fun revokeSession(origin: String, sessionId: String) = no()
    override suspend fun revokeOtherSessions(origin: String) = no()
    override suspend fun passkeyRegistrationOptions(origin: String) = no()
    override suspend fun registerPasskey(origin: String, challengeId: String, response: JsonObject, label: String, source: String) = no()
}

/** T10.5: the goldens' passkey prompt: available (as on a device), and any ceremony fails the shot. */
object NeverPromptsPasskeys : PasskeyAuthenticator {
    override val available: Boolean get() = true
    override suspend fun register(requestJson: String): PasskeyCeremony = throw AssertionError("a seeded shot must not prompt")
    override suspend fun authenticate(requestJson: String): PasskeyCeremony = throw AssertionError("a seeded shot must not prompt")
}

/**
 * T10.5: a fake Credential Manager whose every ceremony waits for the test's answer (as the real
 * prompt waits for the operator). [requests] holds the options JSON each ceremony was handed.
 */
class WaitingPasskeys(override val available: Boolean = true) : PasskeyAuthenticator {
    val requests = CopyOnWriteArrayList<String>()
    private val replies = CopyOnWriteArrayList<CompletableDeferred<PasskeyCeremony>>()

    override suspend fun register(requestJson: String): PasskeyCeremony = wait(requestJson)
    override suspend fun authenticate(requestJson: String): PasskeyCeremony = wait(requestJson)

    private suspend fun wait(requestJson: String): PasskeyCeremony {
        val reply = CompletableDeferred<PasskeyCeremony>()
        requests += requestJson
        replies += reply
        return reply.await()
    }

    fun pending(): Boolean = replies.any { !it.isCompleted }

    fun answer(ceremony: PasskeyCeremony) {
        (replies.firstOrNull { !it.isCompleted } ?: error("no ceremony is waiting")).complete(ceremony)
    }
}

/** T10.5: the shapes tether 90fbb9f sends and an authenticator answers (core/net PasskeyFixtures has the full set). */
object PasskeyShapes {
    const val CHALLENGE_ID = "0123456789abcdef0123456789abcdef"

    fun challenge(rpId: String): PasskeyChallenge = com.tether.app.client.PasskeyRules.challenge(
        com.tether.app.protocol.TetherJson.parseToJsonElement(
            """{"challengeId":"$CHALLENGE_ID","options":{"challenge":"Y2hhbGxlbmdl","rp":{"name":"Tether","id":"$rpId"},"user":{"id":"dQ","name":"operator","displayName":"operator"},"pubKeyCredParams":[{"alg":-7,"type":"public-key"}],"excludeCredentials":[],"authenticatorSelection":{"residentKey":"required","userVerification":"required"}}}""",
        ) as JsonObject,
        com.tether.app.client.PasskeyPurpose.Register,
    )!!

    /** The answer; [SIGNATURE] stands where a real one would carry key material. */
    const val SIGNATURE = "QVRURVNUQVRJT04tU0VOVElORUw"
    const val ANSWER = """{"id":"bmV3LWtleQ","rawId":"bmV3LWtleQ","type":"public-key","clientExtensionResults":{},"response":{"clientDataJSON":"eyJ9","attestationObject":"$SIGNATURE","transports":["internal","hybrid"]}}"""

    val NEW_KEY = Passkey("bmV3LWtleQ", "Pixel", DevicesFixtures.NOW, 0L, backedUp = true)
}

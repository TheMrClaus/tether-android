package com.tether.app.client

import com.tether.app.ui.prefs.PasskeyOfferState
import kotlinx.coroutines.CancellationException

// ─────────────────────────────────────────────────────────────────────────────
// PK-4: the passkey registration ceremony, shared by Settings › Devices (DevicesModel.addPasskey) and
// the offer after a password sign-in, and the offer's own rules (the web's lib/passkey-offer.ts).
// ─────────────────────────────────────────────────────────────────────────────

/** What one [PasskeyRegistration.register] came to. Nothing in it carries the ceremony's answer. */
sealed interface PasskeyRegistered {
    /** The server saved the passkey ([result] is its Ok, for this origin). */
    data class Added(val result: SecurityResult.Ok<Passkey>) : PasskeyRegistered

    /** The options call did not give a challenge for this origin ([result], never Ok). */
    data class OptionsRefused(val result: SecurityResult<*>) : PasskeyRegistered

    /** The answer is for another origin than the caller's now (it moved on): nothing to show. */
    data object Stale : PasskeyRegistered

    /** The challenge named another relying party than this server's own host: no prompt was opened. */
    data object WrongRelyingParty : PasskeyRegistered

    /** The operator closed Credential Manager's prompt. */
    data object Dismissed : PasskeyRegistered

    /** This authenticator already holds a passkey for the server. */
    data object Duplicate : PasskeyRegistered

    /** No provider on this phone can create one (Credential Manager said so). */
    data object Unsupported : PasskeyRegistered

    /** Credential Manager failed, or its answer could not be read. */
    data object Failed : PasskeyRegistered

    /**
     * A passkey now exists on this phone, but the server did not confirm it saved it: [result] is the
     * server's answer (null when the call threw), whatever it was.
     */
    data class Orphaned(val result: SecurityResult<*>?) : PasskeyRegistered
}

object PasskeyRegistration {
    /**
     * T10.5, the web's registerPasskey: a challenge from [source] for [origin], the ceremony on this
     * phone (only for this server's own host as the rpId, PasskeyRules.ceremonyOptions; ta-coik.1 r2:
     * no parent, no sibling), then the answer with [label]. [current] says whether a server answer is
     * still for the caller's origin (DevicesModel's `mine`). The caller has already checked that the
     * phone can run a ceremony and that [origin] is https.
     */
    suspend fun register(
        source: DeviceSecuritySource,
        authenticator: PasskeyAuthenticator,
        origin: String,
        label: String,
        current: (SecurityResult<*>) -> Boolean = { true },
        /** PK-3: [PASSKEY_SOURCE_SETTINGS] (Settings > Sign-in security) or [PASSKEY_SOURCE_SIGNIN_OFFER] (the offer after a password sign-in). */
        addedFrom: String = PASSKEY_SOURCE_SETTINGS,
    ): PasskeyRegistered {
        val options = source.passkeyRegistrationOptions(origin)
        if (!current(options)) return PasskeyRegistered.Stale
        if (options !is SecurityResult.Ok) return PasskeyRegistered.OptionsRefused(options)
        val challenge = options.value
        val request = PasskeyRules.ceremonyOptions(challenge, origin) ?: return PasskeyRegistered.WrongRelyingParty
        val answer = when (val ceremony = authenticator.register(request)) {
            is PasskeyCeremony.Done -> PasskeyRules.response(ceremony) ?: return PasskeyRegistered.Failed
            PasskeyCeremony.Dismissed -> return PasskeyRegistered.Dismissed
            PasskeyCeremony.Duplicate -> return PasskeyRegistered.Duplicate
            PasskeyCeremony.Unsupported, PasskeyCeremony.NoCredential -> return PasskeyRegistered.Unsupported
            PasskeyCeremony.Failed -> return PasskeyRegistered.Failed
        }
        // r2 (security F5): from here a passkey exists on this phone. Unless the server confirms it saved
        // it, the caller says so (whatever else went wrong), so the operator can remove it.
        val r = try {
            source.registerPasskey(origin, challenge.challengeId, answer, label, addedFrom)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return PasskeyRegistered.Orphaned(null)
        }
        return if (r is SecurityResult.Ok && current(r)) PasskeyRegistered.Added(r) else PasskeyRegistered.Orphaned(r)
    }
}

/** PK-4: what decides whether the offer shows now (the web's lib/passkey-offer.ts `OfferInput`). */
data class PasskeyOfferInput(
    /** How the sign-in in force was made in this process ([TetherClient.signInMethod]). */
    val method: SignInMethod?,
    /** The server's origin (`https://host[:port]`). */
    val origin: String?,
    /** This phone can run a ceremony ([PasskeyAuthenticator.available]). */
    val authenticatorAvailable: Boolean,
    /** The server says passkeys are usable here ([PasskeysView.passkeysUsable]). */
    val passkeysUsable: Boolean,
    /** The passkeys the account holds now. */
    val passkeyCount: Int,
    val now: Long,
)

/** PK-4: the offer's pure rules, the web's lib/passkey-offer.ts plus the app's quiet mark. */
object PasskeyOfferRules {
    /** The web's SNOOZE_MS: "Not now" asks again after 30 days. */
    const val SNOOZE_MS: Long = 30L * 24 * 60 * 60 * 1000

    /** The server's cap (lib/passkeys.ts MAX_CREDENTIALS): at the cap an add is refused, so it is never offered. */
    const val MAX_PASSKEYS = 16

    /**
     * Whether the state alone still allows an offer: no passkey here, no "Don't ask", no snooze running,
     * and Credential Manager never failed for this server (the quiet mark).
     */
    fun stateAllows(state: PasskeyOfferState, now: Long): Boolean =
        !state.hasPasskey && !state.dontAsk && !state.quiet && state.snoozedUntil <= now

    /** Whether the method and the phone allow asking the server at all (no call is made otherwise). */
    fun mayAsk(method: SignInMethod?, origin: String?, authenticatorAvailable: Boolean): Boolean =
        method == SignInMethod.Password && origin != null && authenticatorAvailable && PasskeyRules.ceremonyAllowed(origin)

    /**
     * Show the offer: only right after a password sign-in in this process (never after a passkey sign-in
     * or a pairing), over https, on a phone that can create a passkey, when the server says passkeys are
     * usable and the account is below the cap, and the state allows it ([stateAllows]).
     */
    fun shouldOffer(input: PasskeyOfferInput, state: PasskeyOfferState): Boolean {
        if (!mayAsk(input.method, input.origin, input.authenticatorAvailable)) return false
        if (!input.passkeysUsable) return false
        if (!(input.passkeyCount >= 0 && input.passkeyCount < MAX_PASSKEYS)) return false
        return stateAllows(state, input.now)
    }

    /**
     * The state after an offer's ceremony ended with [outcome] at [now]: a passkey here (added, or the
     * authenticator already holds one) marks [PasskeyOfferState.hasPasskey]; a closed prompt snoozes; a
     * Credential Manager failure (it could not create one, failed, or answered something unreadable, or
     * the server asked for another relying party) marks [PasskeyOfferState.quiet], so the offer is not
     * made again; a passkey left on this phone unsaved is quiet too. A server refusal of the options is
     * not the phone's failure: a snooze, as "Not now".
     */
    fun after(state: PasskeyOfferState, outcome: PasskeyRegistered, now: Long): PasskeyOfferState = when (outcome) {
        is PasskeyRegistered.Added, PasskeyRegistered.Duplicate -> state.copy(hasPasskey = true)
        PasskeyRegistered.Dismissed, is PasskeyRegistered.OptionsRefused -> state.copy(snoozedUntil = now + SNOOZE_MS)
        PasskeyRegistered.Unsupported, PasskeyRegistered.Failed, PasskeyRegistered.WrongRelyingParty,
        is PasskeyRegistered.Orphaned -> state.copy(quiet = true)
        PasskeyRegistered.Stale -> state
    }
}

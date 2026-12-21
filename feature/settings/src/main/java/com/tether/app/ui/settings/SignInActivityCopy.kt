package com.tether.app.ui.settings

import com.tether.app.client.SignInActivityEvent

/**
 * The sign-in trail's words (components/sign-in-security.tsx:9-82), byte for byte: the event, reason and method labels and
 * the row's caption parts. Pure; the row draws what this says.
 */
object SignInActivityCopy {
    private val EVENTS = mapOf(
        "signin" to "Signed in",
        "signin_refused" to "Sign-in refused",
        "logout" to "Signed out",
        "session_revoked" to "Session signed out",
        "revoke_all" to "Signed out everywhere else",
        "reauth" to "Current password confirmed",
        "reauth_refused" to "Current password refused",
        "password_changed" to "Password changed",
        "proxy_token_changed" to "Proxy token changed",
        "proxy_token_cleared" to "Proxy token cleared",
        "setup_code_rotated" to "Setup code replaced",
        "passkey_added" to "Passkey added",
        "passkey_removed" to "Passkey removed",
        "control_token_minted" to "Control token created",
        "control_token_revoked" to "Control token revoked",
        "device_paired" to "Device paired",
        "device_revoked" to "Device removed",
        "lockout_started" to "Address blocked",
        "lockout_cleared" to "Address unblocked",
        "password_paused" to "New-device password sign-in paused",
    )

    private val REASONS = mapOf(
        "bad_credentials" to "Wrong credentials",
        "throttled_ip" to "Too many attempts",
        "inflight_full" to "Server busy",
        "password_disabled" to "Password sign-in off",
        "bad_origin" to "Wrong origin",
        "untrusted_proxy_peer" to "Untrusted proxy",
        "locked_out" to "Address blocked",
        "password_paused" to "Password sign-in paused",
        "daily_limit" to "Daily limit reached",
        "global-budget" to "Too many wrong codes",
    )

    private val METHODS = mapOf(
        "password" to "Password",
        "passkey" to "Passkey",
        "app-passkey" to "Android app (passkey)",
        "proxy" to "SSO header",
        "device-claim" to "Device pairing",
        "setup-code" to "Setup code",
        "service" to "Service window",
        "settings" to "Settings",
        "cli" to "Command line",
    )

    /** :68-72 `eventLabel`: a known label, else underscores to spaces with the first letter upper-cased. */
    fun eventLabel(event: String): String {
        EVENTS[event]?.let { return it }
        val spaced = event.replace('_', ' ')
        return if (spaced.isEmpty()) spaced else spaced.substring(0, 1).uppercase(java.util.Locale.ROOT) + spaced.substring(1)
    }

    /** :55-63 `REASON_LABELS[reason] ?? reason`. */
    fun reasonLabel(reason: String): String = REASONS[reason] ?: reason

    /** :9-34 `methodLabel(method, method)`: an unknown method is shown raw. */
    fun methodLabel(method: String): String = METHODS[method] ?: method

    /** :79-82 (the web's cut, by UTF-16 length like `String.slice`). */
    fun userAgent(ua: String): String = if (ua.length > 64) com.tether.app.client.TextCut.cut(ua, 61) + "…" else ua

    /** lib/format.ts `absoluteTime`: `MMM d, yyyy, hh:mm a` in the device's locale and zone (as the app's other absolute times). */
    fun absoluteTime(ts: Long, locale: java.util.Locale = java.util.Locale.getDefault(), zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): String =
        java.time.format.DateTimeFormatter.ofPattern("MMM d, yyyy, hh:mm a", locale).format(java.time.Instant.ofEpochMilli(ts).atZone(zone))

    fun refused(e: SignInActivityEvent): Boolean = e.result != "success"

    /** The first [DevicesCopy.ACTIVITY_VISIBLE] rows, or all when expanded. */
    fun visible(events: List<SignInActivityEvent>, expanded: Boolean): List<SignInActivityEvent> =
        if (expanded) events else events.take(DevicesCopy.ACTIVITY_VISIBLE)

    /** The Show all / Show fewer key, or null while everything fits (:462). */
    fun toggleLabel(count: Int, expanded: Boolean): String? =
        if (count > DevicesCopy.ACTIVITY_VISIBLE) (if (expanded) DevicesCopy.SHOW_FEWER else DevicesCopy.showAll(count)) else null

    /** The caption parts after the relative time (:483-492): method, address, attempts, each led by " · ". */
    fun captionTail(e: SignInActivityEvent): List<CaptionPart> = buildList {
        if (e.method != "unknown") add(CaptionPart(" · " + methodLabel(e.method), mono = false))
        if (e.ip == "many") {
            add(CaptionPart(" · many addresses", mono = false))
        } else if (e.ip != "unknown") {
            add(CaptionPart(" · ", mono = false))
            add(CaptionPart(e.ip, mono = true))
        }
        e.count?.let { add(CaptionPart(" · $it attempts", mono = false)) }
    }

    class CaptionPart(val text: String, val mono: Boolean)
}

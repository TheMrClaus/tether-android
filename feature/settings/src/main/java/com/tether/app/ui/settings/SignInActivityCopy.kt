package com.tether.app.ui.settings

import com.tether.app.protocol.i18n.dateFormatter
import com.tether.app.protocol.i18n.DateKind
import com.tether.app.client.SignInActivityEvent
import com.tether.app.protocol.i18n.perLanguage
import com.tether.app.protocol.i18n.tr
import com.tether.app.protocol.i18n.trn

/**
 * The sign-in trail's words (components/sign-in-security.tsx:9-82), byte for byte: the event, reason and method labels and
 * the row's caption parts. Pure; the row draws what this says.
 */
object SignInActivityCopy {
    private val EVENTS by perLanguage {
        mapOf(
            "signin" to tr("Signed in"),
            "signin_refused" to tr("Sign-in refused"),
            "logout" to tr("Signed out"),
            "session_revoked" to tr("Session signed out"),
            "revoke_all" to tr("Signed out everywhere else"),
            "reauth" to tr("Current password confirmed"),
            "reauth_refused" to tr("Current password refused"),
            "password_changed" to tr("Password changed"),
            "proxy_token_changed" to tr("Proxy token changed"),
            "proxy_token_cleared" to tr("Proxy token cleared"),
            "setup_code_rotated" to tr("Setup code replaced"),
            "passkey_added" to tr("Passkey added"),
            "passkey_removed" to tr("Passkey removed"),
            "control_token_minted" to tr("Control token created"),
            "control_token_revoked" to tr("Control token revoked"),
            "device_paired" to tr("Device paired"),
            "device_revoked" to tr("Device removed"),
            "lockout_started" to tr("Address blocked"),
            "lockout_cleared" to tr("Address unblocked"),
            "password_paused" to tr("New-device password sign-in paused"),
        )
    }

    private val REASONS by perLanguage {
        mapOf(
            "bad_credentials" to tr("Wrong credentials"),
            "throttled_ip" to tr("Too many attempts"),
            "inflight_full" to tr("Server busy"),
            "password_disabled" to tr("Password sign-in off"),
            "bad_origin" to tr("Wrong origin"),
            "untrusted_proxy_peer" to tr("Untrusted proxy"),
            "locked_out" to tr("Address blocked"),
            "password_paused" to tr("Password sign-in paused"),
            "daily_limit" to tr("Daily limit reached"),
            "global-budget" to tr("Too many wrong codes"),
        )
    }

    private val METHODS by perLanguage {
        mapOf(
            "password" to tr("Password"),
            "passkey" to tr("Passkey"),
            "app-passkey" to tr("Android app (passkey)"),
            "proxy" to tr("SSO header"),
            "device-claim" to tr("Device pairing"),
            "setup-code" to tr("Setup code"),
            "service" to tr("Service window"),
            "settings" to tr("Settings"),
            "cli" to tr("Command line"),
        )
    }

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
        dateFormatter(DateKind.DayMonthYearTime, "MMM d, yyyy, hh:mm a", locale).format(java.time.Instant.ofEpochMilli(ts).atZone(zone))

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
            add(CaptionPart(tr(" · many addresses"), mono = false))
        } else if (e.ip != "unknown") {
            add(CaptionPart(" · ", mono = false))
            add(CaptionPart(e.ip, mono = true))
        }
        e.count?.let { add(CaptionPart(trn(it, " · {n} attempts", " · {n} attempts"), mono = false)) }
    }

    class CaptionPart(val text: String, val mono: Boolean)
}

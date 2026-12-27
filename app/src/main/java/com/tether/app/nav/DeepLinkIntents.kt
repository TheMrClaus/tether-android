package com.tether.app.nav

import android.content.Intent
import com.tether.app.push.PushDeepLink
import com.tether.app.push.PushKind

/**
 * What an intent that reached MainActivity asks for, or null when it asks for nothing (the
 * launcher, Recents). MainActivity is exported, so every intent is untrusted, and each channel
 * reads only its own field:
 *
 * - A notification tap ([PushDeepLink.parse]) opens the app: [Destination.Home], or
 *   [Destination.Accounts] for a Claude sign-in notice. It never names a
 *   session. The server's FCM payload is id-free by design (`lib/push-notifications.mjs`: FCM data
 *   is readable by Google, so only the end-to-end encrypted Web Push path carries `webUrl`), and
 *   any app can send these actions with any extras (T12.1 security review, H1). Its data URI is
 *   not read either.
 * - `ACTION_VIEW` reads the data URI only, through [DeepLinks.parse]. Extras are never read.
 */
object DeepLinkIntents {
    fun parse(intent: Intent?, pairedBaseUrl: String?): ParsedLink? {
        intent ?: return null
        PushDeepLink.parse(intent)?.let { tap ->
            // By kind alone (the url is never read): a forged one could only open a page of the app's own.
            return ParsedLink.Open(if (tap.kind == PushKind.ClaudeSignIn) Destination.Accounts else Destination.Home)
        }
        if (intent.action != Intent.ACTION_VIEW) return null
        return DeepLinks.parse(intent.dataString, pairedBaseUrl)
    }

    /**
     * T15.4 r2: whether [intent] may name a session (only `ACTION_VIEW` with a data URI can; a
     * notification tap never does). Read before the stored settings exist, so it does not parse.
     */
    fun mayOpenSession(intent: Intent?): Boolean =
        intent != null && PushDeepLink.parse(intent) == null && intent.action == Intent.ACTION_VIEW && !intent.dataString.isNullOrEmpty()
}

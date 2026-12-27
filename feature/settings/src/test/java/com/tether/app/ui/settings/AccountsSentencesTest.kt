package com.tether.app.ui.settings

import androidx.compose.ui.text.SpanStyle
import com.tether.app.client.SignInActivityEvent
import org.junit.Assert.assertEquals
import org.junit.Test

/** The English of the plural and merged sentences of the account surfaces, byte for byte. */
class AccountsSentencesTest {
    private val counts = listOf(0, 1, 2, 1500)

    @Test fun signInAttempts() {
        val event = SignInActivityEvent(ts = 1L, event = "signin", result = "success", method = "unknown", ip = "unknown")
        assertEquals(
            listOf(" · 0 attempts", " · 1 attempts", " · 2 attempts", " · 1500 attempts"),
            counts.map { n -> SignInActivityCopy.captionTail(event.copy(count = n)).single().text },
        )
    }

    @Test fun gitHubTokenCaption() {
        assertEquals(
            "Stored server-side at state/github-token (0600). Requires repo, read:org, gist scopes.",
            gitHubPatCaption(SpanStyle()).text,
        )
    }
}

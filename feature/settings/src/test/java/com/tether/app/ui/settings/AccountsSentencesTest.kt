package com.tether.app.ui.settings

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import com.tether.app.client.ClaudeSyncResult
import com.tether.app.client.GitHubConnectionStatus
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

    @Test fun gitHubStatusLine() {
        val status = GitHubConnectionStatus(ghInstalled = true, authenticated = true, account = "octo", ghVersion = "2.0", scopes = listOf("repo", "gist"), managedToken = true)
        assertEquals("Connected as @octo · managed token · gh 2.0 · repo, gist", GitHubCopy.statusLine(status))
    }

    @Test fun syncSummary() {
        fun of(ranAt: Long?, status: String, n: Int, error: String? = null) =
            ClaudeAccountsPresentation.summary(ClaudeSyncResult(ranAt, status, n, n, error)) { "10:13:20" }
        for (n in counts) {
            assertEquals("Last synced at 10:13:20 — $n updated, $n already current.", of(5L, "ok", n))
            assertEquals("Last synced $n updated, $n already current.", of(null, "ok", n))
        }
        assertEquals("Last sync failed: EACCES", of(5L, "error", 0, "EACCES"))
        assertEquals("Last sync failed: unknown error", of(5L, "error", 0))
    }

    @Test fun aliasSnippetAndArmedRemove() {
        val line = AnnotatedString.Builder().apply { appendAliasSnippetLead(SpanStyle()) { append("source x") } }.toAnnotatedString().text
        assertEquals("Add this once to your .bashrc/.zshrc to keep aliases in sync automatically: source x", line)
        assertEquals("Confirm remove Work", ClaudeAccountsCopy.confirmRemoveLabel("Work", null))
        assertEquals("Confirm remove Work, profile a1", ClaudeAccountsCopy.confirmRemoveLabel("Work", "a1"))
    }

    @Test fun signOutQuestionAndAliasKey() {
        val question = AnnotatedString.Builder().apply { appendSignOutQuestion({ append("Work") }) { append("the host default") } }.toAnnotatedString().text
        assertEquals("Sign out of Work (Claude Code), folder the host default?", question)
        assertEquals("Show the terminal alias for Work", aliasToggleDescription(false, "Work"))
        assertEquals("Hide the terminal alias for Work", aliasToggleDescription(true, "Work"))
    }

    @Test fun gitHubTokenCaption() {
        assertEquals(
            "Stored server-side at state/github-token (0600). Requires repo, read:org, gist scopes.",
            gitHubPatCaption(SpanStyle()).text,
        )
    }
}

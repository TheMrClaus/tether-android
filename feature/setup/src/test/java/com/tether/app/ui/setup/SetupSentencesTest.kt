package com.tether.app.ui.setup

import org.junit.Assert.assertEquals
import org.junit.Test

/** W127: the English of every merged setup sentence, unchanged. */
class SetupSentencesTest {
    @Test
    fun codeSentences() {
        assertEquals("Browse to the folder that contains the codex executable.", SetupWords.browseFor("codex"))
        assertEquals(
            "The workspace folder is set by the environment (TETHER_WORKSPACE_ROOT): /srv/code",
            SetupWords.workspaceForced("/srv/code"),
        )
        assertEquals(
            "Tether reads issues and pull requests through the gh CLI. Reusing an existing host login needs no setup; " +
                "otherwise connect here, paste a token, or skip — you can finish this later from Settings.",
            SetupWords.githubLead("gh"),
        )
    }

    @Test
    fun reviewSentences() {
        val lead = "Nothing has been written yet. Apply to save this configuration and start your console"
        assertEquals("$lead — the server restarts itself.", SetupWords.reviewLead("container"))
        assertEquals("$lead — you will restart Tether by hand.", SetupWords.reviewLead("systemd"))
        assertEquals("container · restarts automatically", SetupWords.runtimeLine("container"))
        assertEquals("systemd · manual restart", SetupWords.runtimeLine("systemd"))
    }
}

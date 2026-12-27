package com.tether.app.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Test

/** The English of the plural and merged sentences of the other Settings surfaces, byte for byte. */
class SettingsSentencesTest {
    private val counts = listOf(0, 1, 2, 1500)

    @Test fun devicesCounts() {
        assertEquals(listOf("0 offences", "1 offence", "2 offences", "1500 offences"), counts.map(DevicesCopy::offences))
        assertEquals(
            listOf(
                "Device revoked.",
                "Device revoked. 1 live connection closed.",
                "Device revoked. 2 live connections closed.",
                "Device revoked. 1500 live connections closed.",
            ),
            counts.map(DevicesCopy::revoked),
        )
        assertEquals(
            listOf("No other sessions to sign out.", "Signed out 1 other session.", "Signed out 2 other sessions.", "Signed out 1500 other sessions."),
            counts.map(DevicesCopy::othersSignedOut),
        )
    }

    @Test fun devicesSentences() {
        assertEquals("added May 1 · last used May 2", DevicesCopy.passkeyLine("May 1", "May 2"))
        assertEquals("added May 1 · never used", DevicesCopy.passkeyLine("May 1", null))
        assertEquals("started May 1 · active now", DevicesCopy.sessionLine("May 1", "now"))
        assertEquals("Pairing code A B 1", DevicesCopy.codeSpoken("AB1"))
    }

    @Test fun profileSentences() {
        assertEquals(
            "Comma-separated tool names denied before you are asked. UX policy, not a sandbox — the model could still act via another tool or path.",
            ProfileRows.toolsCaption("claude"),
        )
        assertEquals(
            "Comma-separated tool names denied before you are asked. Not yet supported on this engine — the field is disabled for acp profiles.",
            ProfileRows.toolsCaption("acp"),
        )
        assertEquals("Remove opus", ProfileRows.removeLabel("opus"))
    }

    @Test fun storageCounts() {
        assertEquals(listOf("; and 0 more", "; and 1 more", "; and 2 more", "; and 1500 more"), counts.map(::moreUnread))
        assertEquals(
            listOf(
                "0 folders could not be fully read; those figures are incomplete.",
                "One folder could not be fully read; those figures are incomplete.",
                "2 folders could not be fully read; those figures are incomplete.",
                "1500 folders could not be fully read; those figures are incomplete.",
            ),
            counts.map(::unreadFolders),
        )
    }

    @Test fun nodesCaption() {
        assertEquals(
            "Other Tether installs you can see from this console. Mint a credential on the other host (tether-control-token mint --kind node) " +
                "and paste its bundle below. Federated session listing and creation arrive in a later phase.",
            NodesCopy.CAPTION.replace("{command}", NodesCopy.CAPTION_CODE),
        )
    }

    @Test fun serverUpdateRow() {
        assertEquals("Updating", ServerUpdateRowCopy.updating(null))
        assertEquals("Updating to v0.2.7", ServerUpdateRowCopy.updating("v0.2.7"))
        assertEquals(
            listOf("Took 0:00.", "Took 0:01.", "Took 0:02.", "Took 25:00."),
            counts.map { ServerUpdateRowCopy.took(it.toLong()) },
        )
    }

    @Test fun appearanceCaption() {
        assertEquals(
            "Light or dark, or matched to this device. Applied as you pick it, and remembered on this device. Now showing Dark.",
            AppearanceCopy.CAPTION.replace("{theme}", "Dark"),
        )
    }
}

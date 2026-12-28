package com.tether.app.ui.settings

import com.tether.app.ui.util.relativeTime
import com.tether.app.protocol.i18n.I18n
import com.tether.app.client.StorageRoot
import com.tether.app.client.StorageText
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

    @Test fun profileCaptions() {
        assertEquals(
            "Binary + arguments (space-separated), e.g. X. Claude uses the SDK-bundled CLI path — no command.",
            ProfileRows.COMMAND_CAPTION.replace("{example}", "X"),
        )
        assertEquals(
            "Comma-separated variable-name prefixes removed from the inherited environment (e.g. X strips your shell's ANTHROPIC_API_KEY)",
            ProfileRows.DROP_ENV_CAPTION.replace("{example}", "X"),
        )
        assertEquals("Approval-gate watermark — the build X last passed at", ProfileRows.VERIFIED_CAPTION.replace("{command}", "X"))
    }

    @Test fun storageLines() {
        for (n in counts) {
            val size = StorageText.bytes(n.toLong())
            val files = StorageText.files(n.toLong())
            val root = StorageRoot(
                id = "r", label = "R", path = "/r", owned = true, present = true,
                apparentBytes = n.toLong(), allocatedBytes = n.toLong(), fileCount = n.toLong(),
                sharedWith = emptyList(), incomplete = false, unreadable = emptyList(), unreadableCount = 0, reclaimable = null,
            )
            assertEquals("$size used · $size on disk · $files", rootLine(root))
            assertEquals(
                "Incomplete: $size used · $size on disk · $files · purged automatically · also used by a, b",
                rootLine(root.copy(incomplete = true, reclaimable = "x", sharedWith = listOf("a", "b"))),
            )
            assertEquals("Tether’s own files: $size used, $size on disk.", ownedTotals(n.toLong(), n.toLong()))
            assertEquals("Harness folders (read-only): $size used, $size on disk.", foreignTotals(n.toLong(), n.toLong()))
            assertEquals("$size in $files · purged automatically", pictureTrashLine(n.toLong(), n.toLong()))
        }
        assertEquals("Measured May 1.", measuredLine("May 1"))
        assertEquals("Stale: measured May 1. Refresh to measure again.", staleTemplate().replace("{stale}", StorageCopy.STALE).replace("{time}", "May 1"))
    }

    @Test fun unreadLine() {
        assertEquals("Could not read: {folders}", unreadTemplate())
        for (n in counts) {
            assertEquals("Could not read: /r/a; and $n more", unreadTemplate().replace("{folders}", "/r/a" + moreUnread(n)))
        }
    }

    @Test fun browserStillMissing() {
        val s = BrowserFixtures.MISSING
        assertEquals("The install finished, but Chromium was still not found at ${s.executablePath}.", BrowserCopy.stillMissing(s))
        assertEquals("The install finished, but Chromium was still not found.", BrowserCopy.stillMissing(s.copy(executablePath = null)))
        assertEquals("Revision unknown · found at ", BrowserCopy.chromiumLine(BrowserFixtures.FOUND.copy(chromiumRevision = null)))
    }

    /** W127 design finding 3: a past time says it is past; English stays the bare time. */
    @Test fun pastTimes() {
        val now = 1_790_000_000_000L
        val fiveMinutes = now - 5 * 60_000L
        val month = now - 30 * 86_400_000L
        I18n.use(I18n.ENGLISH) {
            assertEquals("5m", DevicesCopy.since(fiveMinutes, now))
            assertEquals("now", DevicesCopy.since(now, now))
            assertEquals(relativeTime(month, now), DevicesCopy.since(month, now))
        }
        I18n.use(I18n.PT_BR) {
            assertEquals("há 5 min", DevicesCopy.since(fiveMinutes, now))
            assertEquals("agora", DevicesCopy.since(now, now))
            assertEquals("em " + relativeTime(month, now), DevicesCopy.since(month, now))
            assertEquals("visto há 5 min", NodesCopy.lastSeen(DevicesCopy.since(fiveMinutes, now)))
        }
    }
}

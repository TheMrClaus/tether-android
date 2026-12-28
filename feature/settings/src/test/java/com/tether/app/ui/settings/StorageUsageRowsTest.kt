package com.tether.app.ui.settings

import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import com.tether.app.client.StorageReport
import com.tether.app.client.StorageRetention
import com.tether.app.client.StorageRoot
import com.tether.app.client.StorageTotals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@androidx.compose.runtime.Composable
internal fun Themed(content: @androidx.compose.runtime.Composable () -> Unit) {
    com.tether.app.ui.theme.TetherTheme(com.tether.app.ui.theme.ThemeMode.Light) {
        androidx.compose.runtime.CompositionLocalProvider(LocalSettingsRowsStack provides true) {
            androidx.compose.foundation.layout.Column { content() }
        }
    }
}

object StorageFixtures {
    const val NOW = 1_766_000_000_000L

    private fun root(id: String, label: String, path: String, owned: Boolean, files: Long, bytes: Long, incomplete: Boolean = false, shared: List<String> = emptyList(), reclaim: String? = null, unreadable: List<Pair<String, String>> = emptyList()) =
        StorageRoot(id, label, path, owned, true, bytes, bytes * 2, files, shared, incomplete, unreadable.take(6), unreadable.size, reclaim)

    fun report(computedAt: Long = NOW - 30_000, incomplete: Boolean = false, empty: StorageRoot? = null) = StorageReport(
        computedAt = computedAt,
        roots = listOfNotNull(
            root("state", "State directory", "/srv/tether/state", true, 4_120, 48_300_000),
            root("work", "Workspace root", "/srv/tether/work", true, 20_410, 910_000_000, incomplete = incomplete, shared = listOf("Claude home"),
                unreadable = if (incomplete) (1..7).map { "/srv/tether/work/private$it" to "EACCES" } else emptyList()),
            root("trash", "Picture trash", "/srv/tether/state/trash", true, 12, 2_400_000, reclaim = "purged-automatically"),
            root("logs", "Logs", "/srv/tether/state/logs", true, 90, 7_200_000),
            empty,
            root("claude", "Claude home", "/home/op/.claude", false, 3_300, 410_000_000),
        ),
        owned = StorageTotals(958_000_000, 1_700_000_000),
        foreign = StorageTotals(410_000_000, 520_000_000),
        pictureTrashBytes = 2_400_000, pictureTrashFiles = 12,
        hostCodeDirs = 2, hostCodeBytes = 31_000_000, hostCodeUnavailable = null,
        retention = listOf(StorageRetention("claude", "Claude Code", 30, "cli-default", null), StorageRetention("work", "Claude Code (work)", 20, "own-setting", null)),
        retentionUnknownFor = listOf("Pi"),
    )
}

/** D3-15 (components/storage-usage-section.tsx:45-142): the rows by state. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class StorageUsageRowsTest {
    @get:Rule val compose = createComposeRule()

    private fun show(report: StorageReport?, error: String = "", loading: Boolean = false, now: Long = StorageFixtures.NOW) {
        compose.setContent { Themed { StorageUsageRows(report, error, loading, {}, now, narrow = true) } }
        compose.waitForIdle()
    }

    private fun texts(): List<String> {
        val out = mutableListOf<String>()
        fun walk(node: SemanticsNode) {
            node.config.getOrNull(SemanticsProperties.Text)?.forEach { out += it.text }
            node.children.forEach(::walk)
        }
        compose.onAllNodes(isRoot(), useUnmergedTree = true).fetchSemanticsNodes().forEach(::walk)
        return out
    }

    /** W127-A8: the server's English folder names are drawn by id; an unknown id shows as sent. */
    @Test fun serverFolderNamesAreDrawnInTheReadersLanguage() {
        fun label(id: String, sent: String) = rootLabel(StorageFixtures.report().roots.first().copy(id = id, label = sent))
        val known = listOf("journals" to "Session journals", "codex" to "Codex home", "account:default" to "Claude account: Claude Code (default)", "account:w" to "Claude account: Work")
        for ((id, sent) in known) assertEquals(sent, label(id, sent))
        assertEquals("State directory", label("state", "State directory"))
        com.tether.app.protocol.i18n.I18n.use("pt-BR") {
            assertEquals("Journals das sessões", label("journals", "Session journals"))
            assertEquals("Pasta do Codex", label("codex", "Codex home"))
            assertEquals("Conta do Claude: Work", label("account:w", "Claude account: Work"))
            assertEquals("State directory", label("state", "State directory"))
        }
    }

    @Test fun measuringHasNoRefreshKeyAndAnErrorHasOne() {
        show(null, loading = true)
        assertTrue(texts().contains("Measuring the state folder and the account folders…"))
        compose.onAllNodesWithTag(StorageTags.Refresh, useUnmergedTree = true).assertCountEquals0()
    }

    @Test fun aFailedFirstReadShowsTheErrorAndAnEnabledRefresh() {
        show(null, error = StorageCopy.FAILED)
        assertTrue(texts().contains("Could not measure the storage."))
        compose.onNodeWithTag(StorageTags.Refresh, useUnmergedTree = true).assertIsEnabled()
    }

    @Test fun theLoadedReportReadsLikeTheWebs() {
        show(StorageFixtures.report())
        val t = texts()
        assertTrue(t.contains("Tether’s own files: 914 MB used, 1.6 GB on disk."))
        assertTrue(t.any { it.startsWith("Harness folders (read-only): ") })
        assertTrue(t.any { it.startsWith("Measured ") && it.endsWith(". A file reachable twice is counted once.") })
        assertTrue(t.contains("State directory"))
        assertTrue("an owned root with no files and not incomplete is dropped", t.none { it == "Empty root" })
        assertTrue(t.any { it.contains(" · purged automatically") })
        assertTrue(t.any { it.contains(" · also used by Claude home") })
        assertTrue(t.contains("Picture trash"))
        assertTrue(t.contains("2.3 MB in 12 files · purged automatically"))
        assertTrue(t.contains("29.6 MB in 2 folders · removed at the next start"))
        assertTrue(t.contains("30 days · CLI default, not set · a project’s own settings may override it"))
        assertTrue(t.contains("20 days · own setting · a project’s own settings may override it"))
        assertTrue(t.contains("Pi"))
        assertTrue(t.contains("Unknown: Tether cannot read this harness’s retention."))
        assertTrue(t.contains("Picture trash is already included in Tether’s own files above."))
        // The group headings are read in their own case.
        assertTrue(t.contains("Could be reclaimed (estimate)"))
    }

    @Test fun staleAfterTenMinutesNamesItAndOffersRefresh() {
        val r = StorageFixtures.report(computedAt = StorageFixtures.NOW - 600_001)
        show(r)
        assertTrue(texts().any { it.startsWith("Stale: measured ") && it.contains(". Refresh to measure again.") })
    }

    /** Exactly at ten minutes is still fresh. */
    @Test fun atExactlyTenMinutesItIsStillFresh() {
        show(StorageFixtures.report(computedAt = StorageFixtures.NOW - 600_000))
        assertFalse(texts().any { it.startsWith("Stale") })
    }

    @Test fun measuringDisablesRefresh() {
        show(StorageFixtures.report(), loading = true)
        compose.onNodeWithTag(StorageTags.Refresh, useUnmergedTree = true).assertIsNotEnabled()
        assertTrue(texts().contains("Measuring…"))
    }

    @Test fun anIncompleteRootIsKeptAndSaysSo() {
        val empty = StorageRoot("e", "Empty root", "/srv/e", true, true, 0, 0, 0, emptyList(), true, emptyList(), 0, null)
        show(StorageFixtures.report(incomplete = true, empty = empty))
        val t = texts()
        assertTrue(t.contains("Empty root"))
        assertTrue(t.any { it.startsWith("Incomplete: ") })
        assertTrue(t.contains("2 folders could not be fully read; those figures are incomplete."))
        assertTrue(t.any { it.startsWith("Could not read: ") && it.contains("permission denied (EACCES)") && it.endsWith("; and 2 more") })
    }

    private fun androidx.compose.ui.test.SemanticsNodeInteractionCollection.assertCountEquals0() = assertEquals(0, fetchSemanticsNodes().size)
}

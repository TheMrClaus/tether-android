package com.tether.app.ui.draft.launcher

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.IntSize
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.tether.app.client.AccountsUsage
import com.tether.app.client.LauncherAccounts
import com.tether.app.client.LauncherAccounts.UsageStatus
import com.tether.app.client.UsageCall
import com.tether.app.client.UsageFailure
import com.tether.app.client.UsageSource
import com.tether.app.ui.MainShell
import com.tether.app.ui.TetherViewModel
import com.tether.app.ui.draft.DraftComposerTags
import com.tether.app.ui.draft.DraftTestClient
import com.tether.app.ui.prefs.UiPrefs
import com.tether.app.ui.theme.TetherTheme
import com.tether.app.ui.usage.AccountsTags
import com.tether.app.ui.usage.UsageAccountsModel
import com.tether.app.ui.usage.UsageAccountsState
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * W10d-A T-G (D8): opening the launcher asks for the Accounts usage once (never twice on a recomposition, not at all while a
 * fresh reading is in), never raises the Accounts dialog, and a failed fetch ends the "Reading usage" placeholder.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class LauncherUsageOpeningTest {
    val tmp = TemporaryFolder()
    val rule = createComposeRule()
    @get:Rule val chain: RuleChain = RuleChain.outerRule(tmp).around(rule)

    private val job = Job()
    private val prefs: UiPrefs by lazy {
        UiPrefs.on(PreferenceDataStoreFactory.create(scope = CoroutineScope(Dispatchers.IO + job)) { File(tmp.root, "ui.preferences_pb") })
    }
    private val client = DraftTestClient()
    private val vm by lazy { TetherViewModel(client) }
    private val window = object : WindowInfo {
        override val isWindowFocused: Boolean get() = true
        override val containerSize: IntSize get() = IntSize(412, 915)
    }

    @After fun closeStore() = runBlocking { job.cancel() }

    private fun exists(tag: String) = rule.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    private fun until(what: String, condition: () -> Boolean) = try {
        rule.waitUntil(5_000) {
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
            condition()
        }
    } catch (e: androidx.compose.ui.test.ComposeTimeoutException) {
        throw AssertionError("timed out waiting for: $what", e)
    }

    private fun caption() = rule.onAllNodesWithTag(AccountCardsTags.Caption, useUnmergedTree = true).fetchSemanticsNodes().firstOrNull()
        ?.config?.getOrNull(SemanticsProperties.Text)?.joinToString { it.text }

    private fun openSheet() {
        rule.setContent {
            TetherTheme { CompositionLocalProvider(LocalWindowInfo provides window) { MainShell(vm, prefs) } }
        }
        rule.runOnUiThread { vm.openDraft() }
        until("the sheet") { exists(DraftComposerTags.Sheet) }
    }

    /** Claude's account block (and its caption) is drawn once the Claude harness is the pick. */
    private fun pickClaude() {
        until("the claude tile") { exists(harnessTileTag("claude")) }
        rule.onNodeWithTag(harnessTileTag("claude"), useUnmergedTree = true).performSemanticsAction(SemanticsActions.OnClick)
        until("the account block") { exists(AccountCardsTags.Caption) }
    }

    private fun fresh() = UsageCall.Ok(AccountsUsage(System.currentTimeMillis().toDouble(), emptyList(), emptyList(), null), "https://example.test")

    @Test
    fun openingTheSheetAsksOnceAndNeverShowsTheAccountsDialog() {
        client.usageAnswer = fresh()
        openSheet()
        until("one fetch went out") { client.usageCalls.get() == 1 }
        rule.waitForIdle()
        // A recomposition (typing in the prompt) must not ask again.
        rule.onNodeWithTag(DraftComposerTags.Input).performTextReplacement("hello")
        rule.waitForIdle()
        assertEquals("exactly one fetch", 1, client.usageCalls.get())
        assertFalse("the Accounts dialog stays hidden", exists(AccountsTags.Dialog))
    }

    @Test
    fun reopeningWithAFreshReadingAsksNoMore() {
        client.usageAnswer = fresh()
        openSheet()
        until("one fetch went out") { client.usageCalls.get() == 1 }
        pickClaude()
        until("the reading is in") { caption() == LauncherAccounts.usageCaption(UsageStatus.Error) || caption() == LauncherAccounts.usageCaption(UsageStatus.Ready) }
        rule.onNodeWithTag(DraftComposerTags.Close, useUnmergedTree = true).performSemanticsAction(SemanticsActions.OnClick)
        until("the sheet closed") { !vm.draftOpen.value }
        rule.runOnUiThread { vm.openDraft() }
        until("the sheet is back") { exists(DraftComposerTags.Sheet) }
        rule.waitForIdle()
        assertEquals("a fresh reading is not fetched again", 1, client.usageCalls.get())
        assertFalse(exists(AccountsTags.Dialog))
    }

    @Test
    fun aFailedFetchEndsTheReadingUsagePlaceholder() {
        client.usageAnswer = UsageCall.Failed(UsageFailure.Unreachable)
        openSheet()
        until("one fetch went out") { client.usageCalls.get() >= 1 }
        pickClaude()
        until("the caption left 'Reading usage'") { caption() == LauncherAccounts.usageCaption(UsageStatus.Error) }
        assertFalse(exists(AccountsTags.Dialog))
    }

    // ---- the seam: UsageAccountsState.refreshIfStale (the MainShell lambda's body) ----

    private class Source(val calls: AtomicInteger, val answer: () -> UsageCall<AccountsUsage>, val gate: CompletableDeferred<Unit>? = null) :
        UsageSource by UsageSource.Unavailable {
        override suspend fun accounts(origin: String?, force: String?): UsageCall<AccountsUsage> {
            calls.incrementAndGet()
            gate?.await()
            return answer()
        }
    }

    private fun reading(at: Long) = UsageCall.Ok(AccountsUsage(at.toDouble(), emptyList(), emptyList(), null), "o")

    @Test
    fun aReadingElevenMinutesOldIsFetchedAgainAndAFreshOneIsNot() = runBlocking<Unit> {
        val calls = AtomicInteger()
        val now = 1_700_000_000_000L
        var at = now
        val state = UsageAccountsState(CoroutineScope(Dispatchers.Unconfined + job), { Source(calls, { reading(at) }) }, { "o" })
        state.refreshIfStale(now)
        assertEquals("no reading yet: one fetch", 1, calls.get())
        assertFalse("never the dialog", state.visible)
        state.refreshIfStale(now + 60_000)
        assertEquals("a one-minute-old reading: none", 1, calls.get())
        state.refreshIfStale(now + (UsageAccountsModel.USAGE_STALE_MS - 1_000).toLong())
        assertEquals("just under ten minutes: none", 1, calls.get())
        state.refreshIfStale(now + 11 * 60_000L)
        assertEquals("eleven minutes old: one more", 2, calls.get())
        assertFalse(state.visible)
    }

    @Test
    fun noSecondFetchWhileOneRuns() = runBlocking<Unit> {
        val calls = AtomicInteger()
        val gate = CompletableDeferred<Unit>()
        val state = UsageAccountsState(CoroutineScope(Dispatchers.Unconfined + job), { Source(calls, { reading(0) }, gate) }, { "o" })
        state.refreshIfStale(1L)
        assertTrue(state.loading)
        state.refreshIfStale(1L)
        assertEquals("one fetch while it runs", 1, calls.get())
        gate.complete(Unit)
    }
}

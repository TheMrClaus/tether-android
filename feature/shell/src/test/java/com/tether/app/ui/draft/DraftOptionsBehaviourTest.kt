package com.tether.app.ui.draft

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.IntSize
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.tether.app.client.ProviderCatalogEntry
import com.tether.app.protocol.ModelVariantOption
import com.tether.app.protocol.SessionModelOption
import com.tether.app.protocol.tree.JsStr
import com.tether.app.ui.MainShell
import com.tether.app.ui.NEW_SESSION_ROW_TAG
import com.tether.app.ui.TetherViewModel
import com.tether.app.ui.prefs.UiPrefs
import com.tether.app.ui.draft.launcher.AccountCardsTags
import com.tether.app.ui.draft.launcher.LauncherEffortTags
import com.tether.app.ui.draft.launcher.LauncherGridTags
import com.tether.app.ui.draft.launcher.harnessTileTag
import com.tether.app.ui.theme.TetherTheme
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.rules.TemporaryFolder
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.performClick
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** ta-xki: the seeded catalog with reasoning-effort variants (Claude's m1, Codex's m1). */
internal object OptionsFixtures {
    val variants = listOf(ModelVariantOption("low", "Low"), ModelVariantOption("medium", "Medium"), ModelVariantOption("high", "High"))

    val catalog: List<ProviderCatalogEntry> = DraftFixtures.catalog.map { e ->
        when (e.key) {
            // #292: Claude's m3 is a row the server reports as having no effort (supportsEffort false); m2 is a data gap.
            "work", "claude" -> e.copy(
                models = e.models.map {
                    when {
                        it.value == "m1" -> it.copy(variants = variants)
                        it.value == "m3" && e.key == "claude" -> it.copy(supportsEffort = false)
                        else -> it
                    }
                },
            )
            "codex" -> e.copy(models = e.models.map { if (it.value == "m1") it.copy(variants = listOf(ModelVariantOption("high", "High")), defaultEffort = "high") else it })
            "opencode" -> e.copy(status = "ready", models = listOf(SessionModelOption("m1", "Big Pickle")))
            else -> e
        }
    }
}

/**
 * ta-xki (T8.1 slice 4): Effort and Mode over the real shell, view model and draft engine, with a
 * client that resolves the create as the real one does. Every tap is a semantics action; every read
 * after one waits on the model or the drawn screen (never a single read), under the v2 compose rule.
 */
abstract class DraftOptionsHarness(private val width: Int, private val height: Int) {
    // ta-9dpl: the folder is the outer rule, deleted only once the composition is gone: a preference
    // write still on the disk at the end can no longer fail (and fail the test) under a live screen.
    val tmp = TemporaryFolder()
    val rule = createComposeRule()
    @get:Rule val chain: RuleChain = RuleChain.outerRule(tmp).around(rule)

    private val job = Job()
    private val prefs: UiPrefs by lazy {
        UiPrefs.on(PreferenceDataStoreFactory.create(scope = CoroutineScope(Dispatchers.IO + job)) { File(tmp.root, "ui.preferences_pb") })
    }
    protected val client = DraftTestClient().apply { push(OptionsFixtures.catalog) }
    protected val vm by lazy { TetherViewModel(client) }
    protected val composer get() = vm.draftComposer

    private val window = object : WindowInfo {
        override val isWindowFocused: Boolean get() = true
        override val containerSize: IntSize get() = IntSize(width, height)
    }

    @After fun closeStore() = runBlocking { job.cancel() }

    protected fun exists(tag: String) = rule.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    protected fun until(what: String = "condition", condition: () -> Boolean) = try {
        rule.waitUntil(5_000) {
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
            condition()
        }
    } catch (e: androidx.compose.ui.test.ComposeTimeoutException) {
        throw AssertionError("timed out waiting for: $what", e)
    }

    protected fun awaitTag(tag: String) = until("tag $tag") { exists(tag) }

    protected fun awaitGone(tag: String) = until("no tag $tag") { !exists(tag) }

    protected fun tap(tag: String) {
        awaitTag(tag)
        rule.onNodeWithTag(tag, useUnmergedTree = true).performSemanticsAction(SemanticsActions.OnClick)
    }

    protected fun spoken(tag: String) = rule.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().firstOrNull()
        ?.config?.getOrNull(SemanticsProperties.ContentDescription)?.joinToString().orEmpty()

    protected fun state(tag: String) = rule.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().firstOrNull()
        ?.config?.getOrNull(SemanticsProperties.StateDescription).orEmpty()

    protected fun selected(tag: String) = rule.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().firstOrNull()
        ?.config?.getOrNull(SemanticsProperties.Selected) == true

    protected fun form(key: String) = (composer.state.value.form[key] as? JsStr)?.value.orEmpty()

    protected fun open() {
        rule.setContent { TetherTheme { CompositionLocalProvider(LocalWindowInfo provides window) { MainShell(vm, prefs) } } }
        rule.runOnUiThread { vm.openDraft() }
        awaitTag(DraftComposerTags.Sheet)
    }

    /**
     * Pick [key]'s [model] the launcher's way: the harness tile, the account card (when the harness has cards), then the
     * Model trigger's scoped browser (one provider, no Back, no all list).
     */
    protected fun pick(key: String, model: String = "m1") {
        val provider = DraftFixtures.catalog.first { it.key == key }.provider
        tap(harnessTileTag(provider))
        if (exists(AccountCardsTags.card(key))) tap(AccountCardsTags.card(key))
        until("selected $key") { form("key") == key }
        tap(ModelBrowserTags.Chip)
        awaitTag(ModelBrowserTags.Browser)
        tap(ModelBrowserTags.row(key, model))
        awaitGone(ModelBrowserTags.Browser)
        until("picked $key / $model") { form("key") == key && form("model") == model }
    }

    protected fun typeAndSend(text: String) {
        awaitTag(DraftComposerTags.Input)
        rule.onNodeWithTag(DraftComposerTags.Input).performTextReplacement(text)
        until("typed") { composer.state.value.text == text }
        until("Send enabled") { runCatching { rule.onNodeWithTag(DraftComposerTags.Send, useUnmergedTree = true).assertIsEnabled() }.isSuccess }
        val before = client.creates.size
        tap(DraftComposerTags.Send)
        until("a create went out") { client.creates.size == before + 1 }
    }

    /** No confirmation of any kind stands between a pick and the draft (owner 2026-10-02). */
    protected fun assertNoConfirmation() {
        assertFalse(exists("escalation-confirm"))
    }
}

/**
 * W10d-A: Effort (the segmented control) and Mode (the grid's cell) at ONE path for every width: the phone's settings hub
 * and the tablet's live row were retired (D2), so the same tests run at 412dp and at 1280dp.
 */
abstract class DraftOptionsLauncherTests(width: Int, height: Int) : DraftOptionsHarness(width, height) {

    private fun modeSpoken() = spoken(DraftOptionsTags.Mode)

    @Test
    fun noHubAndNoLiveRowStandInTheLauncherAndAutoIsSaidInWords() {
        open()
        awaitTag(LauncherGridTags.Grid)
        assertFalse("the live row is gone", exists(ModelBrowserTags.LiveRow))
        assertFalse("nothing to set before a row is picked", exists(DraftOptionsTags.Mode))
        pick("claude")
        // Claude starts on Auto (the web's default): the cell says so in words.
        until("the Mode cell names Auto") { modeSpoken().endsWith(", Auto") }
    }

    @Test
    fun modeAndEffortPickedInTheLauncherRideTheCreate() {
        open()
        pick("work")
        for (v in listOf("low", "medium", "high")) awaitTag(LauncherEffortTags.segment(v))
        until("Effort untouched: no level is selected (the engine's default)") { listOf("low", "medium", "high").none { selected(LauncherEffortTags.segment(it)) } }
        tap(LauncherEffortTags.segment("high"))
        until("High is the selected segment") { selected(LauncherEffortTags.segment("high")) && form("reasoningEffort") == "high" }
        tap(DraftOptionsTags.Mode)
        for (v in listOf("default", "acceptEdits", "plan", "bypassPermissions")) awaitTag(DraftOptionsTags.option(v))
        until("Auto is the selected row") { selected(DraftOptionsTags.option("bypassPermissions")) }
        tap(DraftOptionsTags.option("acceptEdits"))
        until("the cell reads Accept Edits") { modeSpoken().endsWith(", Accept Edits") }
        assertNoConfirmation()
        typeAndSend("Refactor the sidebar")
        val create = client.creates.single()
        assertEquals("acceptEdits", create.permissionMode)
        assertEquals("high", create.reasoningEffort)
        assertNull("ta-93qs: Claude names no sandbox tier, as the web", create.sandboxPolicy)
        assertEquals("work", create.profileId)
    }

    @Test
    fun effortIsNeverHiddenForClaudeAGapIsDefaultOnlyAndKnownNoneSaysWhyAndHasNoSegments() {
        open()
        pick("claude", "m2")
        // A gap (no levels, no signal): the control is there with Default only; no claim about the model.
        awaitTag(LauncherEffortTags.segment("default"))
        assertFalse(exists(LauncherEffortTags.segment("high")))
        // Known-none (m3): the reason, no segment to tap.
        pick("claude", "m3")
        awaitTag(LauncherEffortTags.None)
        assertEquals("Effort. This model has no effort setting", spoken(LauncherEffortTags.None))
        assertFalse("no segments for a known-none model", exists(LauncherEffortTags.Group))
        // Back to a model with levels: choosable again.
        pick("claude", "m1")
        awaitTag(LauncherEffortTags.segment("high"))
        // Another provider with no variant has none (today's rule).
        pick("opencode")
        until("no Effort") { !exists(LauncherEffortTags.Group) && !exists(LauncherEffortTags.None) }
        // Effort appears with a model that offers one variant (issue #44).
        pick("codex")
        tap(LauncherEffortTags.segment("high"))
        until("high") { form("reasoningEffort") == "high" }
    }

    @Test
    fun theOpencodeAutoChipFlipsBuildAndAuto() {
        open()
        pick("opencode")
        awaitTag(DraftOptionsTags.Auto)
        // W131: a new chat starts with Auto on.
        until("on") { state(DraftOptionsTags.Auto).startsWith("On") }
        assertEquals("On — runs tools without asking; tap to turn off", state(DraftOptionsTags.Auto))
        until("the Mode cell shows Build") { modeSpoken().endsWith(", Build") }
        typeAndSend("Go")
        assertEquals("never", client.creates.single().approvalPolicy?.value)
        client.refuse("no")
        awaitTag(DraftComposerTags.Sheet)
        tap(DraftOptionsTags.Auto)
        until("off is Build") { form("mode") == "default" && state(DraftOptionsTags.Auto).startsWith("Off") }
        assertEquals("Off — tap to run tools without asking", state(DraftOptionsTags.Auto))
        until("the Mode cell still shows Build (modeDisplay)") { modeSpoken().endsWith(", Build") }
        tap(DraftComposerTags.Send)
        until("a second create") { client.creates.size == 2 }
        assertNull(client.creates.last().approvalPolicy)
        assertEquals("default", client.creates.last().permissionMode)
    }

    @Test
    fun aServerRefusalOfAnElevatedModeKeepsTheTextAndNeverDowngrades() {
        open()
        pick("claude")
        until("Claude on Auto") { form("mode") == "bypassPermissions" }
        typeAndSend("Keep this prompt")
        assertEquals("bypassPermissions", client.creates.single().permissionMode)
        awaitTag(DraftComposerTags.Launching)
        // Before tether #236 deploys, a phone sign-in's elevated create is refused with an error.
        client.refuse("Skipping tool approvals needs a browser sign-in, not a paired device.")
        awaitTag(DraftComposerTags.Sheet)
        until("the server's words") { rule.onAllNodesWithTag(DraftComposerTags.Error).fetchSemanticsNodes().isNotEmpty() }
        until("the text is kept") { composer.state.value.text == "Keep this prompt" }
        assertEquals("the mode is never downgraded", "bypassPermissions", form("mode"))
        until("the cell still says Auto") { modeSpoken().endsWith(", Auto") }
        assertEquals("never resent on its own", 1, client.creates.size)
        // Sent again by hand: the same posture, nothing quieter substituted.
        tap(DraftComposerTags.Send)
        until("a second create") { client.creates.size == 2 }
        assertEquals("bypassPermissions", client.creates.last().permissionMode)
        assertNull(client.creates.last().sandboxPolicy)
    }

    @Test
    fun codexOffersItsThreePresetsAndFullAccessIsAnOrdinaryChoice() {
        open()
        pick("codex")
        // W131: Codex starts on Full access.
        until("Codex starts on Full access") { modeSpoken().endsWith(", Full access") }
        tap(DraftOptionsTags.Mode)
        for (v in listOf("default", "auto-review", "full-access")) awaitTag(DraftOptionsTags.option(v))
        tap(DraftOptionsTags.option("default"))
        until("Default permissions") { form("mode") == "default" }
        tap(DraftOptionsTags.Mode)
        tap(DraftOptionsTags.option("full-access"))
        until("Full access") { form("mode") == "full-access" }
        assertNoConfirmation()
        typeAndSend("Go")
        val create = client.creates.single()
        assertEquals("off", create.sandboxPolicy)
        assertEquals("never", create.approvalPolicy?.value)
        assertNull(create.approvalsReviewer)
        assertEquals("bypassPermissions", create.permissionMode)
    }

    @Test
    fun choicesAreRememberedForTheRowInTheNextDraft() {
        open()
        pick("codex")
        tap(DraftOptionsTags.Mode)
        tap(DraftOptionsTags.option("full-access"))
        until("Full access") { form("mode") == "full-access" }
        until("the cell names Full access") { modeSpoken().endsWith(", Full access") }
        typeAndSend("one")
        client.answer("s1")
        until("the draft started over") { form("key").isEmpty() }
        rule.runOnUiThread { vm.openDraft() }
        awaitTag(DraftComposerTags.Sheet)
        pick("codex")
        until("the row's remembered mode") { form("mode") == "full-access" }
        typeAndSend("two")
        assertEquals("off", client.creates.last().sandboxPolicy)
        assertEquals("never", client.creates.last().approvalPolicy?.value)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class DraftOptionsPhoneBehaviourTest : DraftOptionsLauncherTests(412, 915)

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w1280dp-h800dp-mdpi")
class DraftOptionsTabletBehaviourTest : DraftOptionsLauncherTests(1280, 800)

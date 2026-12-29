package com.tether.app.ui.draft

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
import com.github.takahirom.roborazzi.captureRoboImage
import com.tether.app.client.NewChatAnswer
import com.tether.app.client.NewChatRefusal
import com.tether.app.protocol.SessionCommandOption
import com.tether.app.protocol.i18n.I18n
import com.tether.app.protocol.tree.JsStr
import com.tether.app.ui.MainShell
import com.tether.app.ui.TetherViewModel
import com.tether.app.ui.prefs.UiPrefs
import com.tether.app.ui.theme.TetherTheme
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** W129 (tth-7yrb): the "/" menu of the new-session sheet, over the real shell and draft engine. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class DraftSlashSheetTest {
    val tmp = TemporaryFolder()
    val rule = createComposeRule()
    @get:Rule val chain: RuleChain = RuleChain.outerRule(tmp).around(rule)

    private val job = Job()
    private val prefs: UiPrefs by lazy {
        UiPrefs.on(PreferenceDataStoreFactory.create(scope = CoroutineScope(Dispatchers.IO + job)) { File(tmp.root, "ui.preferences_pb") })
    }
    private val client = DraftTestClient().apply { serverProtocolVersion.value = 200 }
    private val vm by lazy { TetherViewModel(client) }
    private val composer get() = vm.draftComposer

    @After fun closeStore() = runBlocking { job.cancel() }

    private fun row(name: String, description: String, reason: String? = null) =
        SessionCommandOption(name, description, "", supported = true, unavailableReason = reason)

    private val rows = listOf(
        row("init", "Write an AGENTS.md for this project"),
        row("review", "Review the current changes"),
        row("panel", "Open the harness panel", "slash_terminal_only"),
    )

    private fun serve(refusal: NewChatRefusal? = null) {
        client.slashAnswer = { _, message -> NewChatAnswer(rows, if (message == null) null else refusal) }
    }

    private fun open(width: Int = 412, height: Int = 915) {
        val window = object : WindowInfo {
            override val isWindowFocused: Boolean get() = true
            override val containerSize: IntSize get() = IntSize((width * RuntimeEnvironment.getApplication().resources.displayMetrics.density).toInt(), (height * RuntimeEnvironment.getApplication().resources.displayMetrics.density).toInt())
        }
        rule.setContent { TetherTheme { CompositionLocalProvider(LocalWindowInfo provides window) { MainShell(vm, prefs) } } }
        rule.runOnUiThread { vm.openDraft() }
        awaitTag(DraftComposerTags.Sheet)
        rule.runOnUiThread { check(composer.selectProvider("claude")) }
    }

    private fun exists(tag: String) = rule.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    private fun until(what: String, condition: () -> Boolean) = try {
        rule.waitUntil(5_000) {
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
            condition()
        }
    } catch (e: androidx.compose.ui.test.ComposeTimeoutException) {
        throw AssertionError("timed out waiting for: $what; drawn rows: ${drawn()}; state: ${composer.state.value}", e)
    }

    private fun awaitTag(tag: String) = until("tag $tag") { exists(tag) }

    private fun type(text: String) {
        awaitTag(DraftComposerTags.Input)
        rule.onNodeWithTag(DraftComposerTags.Input).performTextReplacement(text)
        until("the draft holds the typed text") { composer.state.value.text == text }
    }

    private fun tap(tag: String) {
        awaitTag(tag)
        rule.onNodeWithTag(tag, useUnmergedTree = true).performSemanticsAction(SemanticsActions.OnClick)
    }

    private fun menuRows() = rule.onAllNodesWithTag(MENU, useUnmergedTree = true).fetchSemanticsNodes().singleOrNull()?.children.orEmpty()

    /** Each row as it is announced. */
    private fun drawn(): List<String> = menuRows().mapNotNull { it.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString() }

    private fun pick(name: String) {
        until("row /$name") { drawn().any { it.startsWith("/$name,") || it.startsWith("/$name ") } }
        val index = drawn().indexOfFirst { it.startsWith("/$name,") || it.startsWith("/$name ") }
        val node = menuRows().filter { it.config.getOrNull(SemanticsProperties.ContentDescription) != null }[index]
        rule.runOnUiThread { node.config[SemanticsActions.OnClick].action!!.invoke() }
    }

    private fun shot(name: String) {
        rule.waitForIdle()
        rule.onNodeWithTag(DraftComposerTags.Sheet).captureRoboImage("src/test/screenshots/draft-slash/$name.png")
    }

    @Test
    fun typingASlashOpensTheListAndFiltersItAsYouType() {
        serve()
        open()
        type("/")
        until("the server's rows and /model") { drawn().map { it.substringBefore(',').substringBefore(' ') } == listOf("/init", "/model", "/panel", "/review") }
        assertTrue(drawn().first { it.startsWith("/panel") }.contains("only works in the harness's own terminal screen"))
        shot("list-phone")
        type("/re")
        until("filtered") { drawn().size == 1 && drawn().single().startsWith("/review") }
        pick("review")
        until("completed") { composer.state.value.text == "/review " }
        until("the menu closes") { menuRows().isEmpty() }
    }

    @Test
    fun aTerminalOnlyRowSaysWhyAndKeepsWhatWasTyped() {
        serve()
        open()
        type("/pan")
        pick("panel")
        until("the reason") { exists(DraftComposerTags.Notice) }
        assertEquals("/pan", composer.state.value.text)
        assertTrue(client.creates.isEmpty())
    }

    @Test
    fun anErrorLeftFromBeforeDoesNotHideTheReasonOfAPickedRow() {
        serve(NewChatRefusal("slash_terminal_only", "panel", null, "words"))
        open()
        type("/panel now")
        tap(DraftComposerTags.Send)
        awaitTag(DraftComposerTags.Error)
        type("/pan")
        pick("panel")
        until("the reason") { exists(DraftComposerTags.Notice) }
    }

    @Test
    fun aRefusedFirstMessageShowsItsReasonAndOpensNoChat() {
        serve(NewChatRefusal("slash_terminal_only", "panel", null, "words"))
        open()
        type("/panel now")
        tap(DraftComposerTags.Send)
        awaitTag(DraftComposerTags.Error)
        assertEquals("This command only works in the harness's own terminal screen.", composer.state.value.error)
        assertEquals("/panel now", composer.state.value.text)
        assertTrue(client.creates.isEmpty())
        assertTrue(exists(DraftComposerTags.Sheet))
        shot("refused-phone")
    }

    @Test
    fun anOlderServerShowsNoListAndSendsAsBefore() {
        client.serverProtocolVersion.value = 199
        serve()
        open()
        type("/")
        rule.waitForIdle()
        assertTrue(menuRows().isEmpty())
        type("/panel")
        tap(DraftComposerTags.Send)
        until("created") { client.creates.size == 1 }
        assertTrue(client.slashAsks.isEmpty())
    }

    @Test
    fun aServerWithNoAnswerShowsNoListAndSendsAsBefore() {
        open()
        type("/")
        until("asked") { client.slashAsks.isNotEmpty() }
        assertTrue(menuRows().isEmpty())
        type("/panel")
        tap(DraftComposerTags.Send)
        until("created") { client.creates.size == 1 }
    }

    @Test
    fun anotherAccountReadsItsOwnList() {
        client.slashAnswer = { choice, _ -> NewChatAnswer(listOf(row("of-" + (choice.profileId ?: "default"), "d")), null) }
        open()
        type("/of")
        until("the first account's row") { drawn().any { it.startsWith("/of-default") } }
        rule.runOnUiThread { check(composer.selectProvider("work")) }
        until("the other account's row") { drawn().any { it.startsWith("/of-work") } }
        assertTrue(drawn().none { it.startsWith("/of-default") })
    }

    @Test
    fun aHarnessWithNoListOffersOnlyModelAndModelOpensThePicker() {
        client.slashAnswer = { _, _ -> NewChatAnswer(emptyList(), null) }
        open()
        type("/")
        until("only /model") { drawn().size == 1 && drawn().single().startsWith("/model") }
        pick("model")
        awaitTag(ModelBrowserTags.Browser)
        assertEquals("", composer.state.value.text)
        assertTrue(client.creates.isEmpty())
    }

    @Test
    fun aBareModelSentAsTheFirstMessageOpensThePicker() {
        serve()
        open()
        type("/model")
        tap(DraftComposerTags.Send)
        awaitTag(ModelBrowserTags.Browser)
        assertTrue(client.creates.isEmpty())
    }

    @Test
    fun inPortuguese() = I18n.use(I18n.PT_BR) {
        serve(NewChatRefusal("slash_unavailable", "compact", null, "words"))
        open()
        type("/")
        until("the reason in Portuguese") { drawn().any { it.startsWith("/panel") && it.contains("só funciona na tela de terminal") } }
        shot("list-phone-pt")
        type("/compact")
        tap(DraftComposerTags.Send)
        awaitTag(DraftComposerTags.Error)
        assertEquals("Este comando não está disponível aqui.", composer.state.value.error)
    }

    @Test
    @Config(qualifiers = "w1280dp-h800dp-land-240dpi")
    fun onATablet() {
        serve()
        open(1280, 800)
        type("/")
        until("rows") { drawn().size == 4 }
        shot("list-tablet")
    }

    private companion object {
        const val MENU = "composer-slash-menu"
    }
}

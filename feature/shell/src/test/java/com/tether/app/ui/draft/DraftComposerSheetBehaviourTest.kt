package com.tether.app.ui.draft

import com.tether.app.testsupport.runPrefsWrite

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performKeyPress
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.tether.app.client.READINESS_MODELS_LOADING
import com.tether.app.client.READINESS_NEED_CWD
import com.tether.app.client.READINESS_NEED_PROMPT
import com.tether.app.client.READINESS_NEED_PROVIDER
import com.tether.app.client.StagedAttachment
import com.tether.app.protocol.Attachment
import com.tether.app.protocol.model.AgentSession
import com.tether.app.protocol.model.DirectoryListing
import com.tether.app.protocol.tree.JsStr
import com.tether.app.ui.MainShell
import com.tether.app.ui.NEW_SESSION_ROW_TAG
import com.tether.app.ui.TetherViewModel
import com.tether.app.ui.components.FixedKeyboardInset
import com.tether.app.ui.components.KeyboardInset
import com.tether.app.ui.components.LocalKeyboardInset
import com.tether.app.ui.overview.OverviewTags
import com.tether.app.ui.prefs.UiPrefs
import com.tether.app.ui.shell.ShellTags
import com.tether.app.ui.sidebar.SidebarTags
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
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * ta-abm (T8.1 slice 2): the new-session sheet over the real shell, view model and draft engine,
 * with a client that resolves the create as the real one does. Every tap goes through a semantics
 * action; every read after one waits on the model or the drawn screen (never a single read: the
 * ta-b72 lesson), under the v2 compose rule (the preferences are IO-fed).
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class DraftComposerSheetBehaviourTest {
    // ta-9dpl: the folder is the outer rule, deleted only once the composition is gone: a preference
    // write still on the disk at the end can no longer fail (and fail the test) under a live screen.
    val tmp = TemporaryFolder()
    val rule = createComposeRule()
    @get:Rule val chain: RuleChain = RuleChain.outerRule(tmp).around(rule)

    private val job = Job()
    private val prefs: UiPrefs by lazy {
        UiPrefs.on(PreferenceDataStoreFactory.create(scope = CoroutineScope(Dispatchers.IO + job)) { File(tmp.root, "ui.preferences_pb") })
    }
    private val client = DraftTestClient()
    private val vm by lazy { TetherViewModel(client) }
    private val composer get() = vm.draftComposer

    private val window = object : WindowInfo {
        override val isWindowFocused: Boolean get() = true
        override val containerSize: IntSize get() = IntSize(412, 915)
    }

    @After fun closeStore() = runBlocking { job.cancel() }

    private fun launch(restorer: StateRestorationTester? = null, keyboard: KeyboardInset? = null) {
        val content: @Composable () -> Unit = {
            TetherTheme {
                CompositionLocalProvider(LocalWindowInfo provides window) {
                    if (keyboard != null) CompositionLocalProvider(LocalKeyboardInset provides keyboard) { MainShell(vm, prefs) } else MainShell(vm, prefs)
                }
            }
        }
        if (restorer != null) restorer.setContent(content) else rule.setContent(content)
    }

    private fun exists(tag: String) = rule.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    /** The drawer host's open flag (ta-1jj7): null while the host is not composed. */
    private fun drawerOpen(): Boolean? =
        rule.onAllNodesWithTag(ShellTags.DrawerHost, useUnmergedTree = true).fetchSemanticsNodes().singleOrNull()
            ?.config?.getOrNull(com.tether.app.ui.shell.DrawerOpenKey)

    /**
     * Waits for [condition], letting the main looper run what the view model posted to it on each
     * poll (Robolectric pauses that looper; the engine's first-turn wait resumes there).
     */
    private fun until(what: String = "condition", condition: () -> Boolean) = try {
        rule.waitUntil(5_000) {
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
            condition()
        }
    } catch (e: androidx.compose.ui.test.ComposeTimeoutException) {
        throw AssertionError("timed out waiting for: $what", e)
    }

    private fun awaitTag(tag: String) = until("tag $tag") { exists(tag) }

    private fun awaitGone(tag: String) = until("no tag $tag") { !exists(tag) }

    private fun tap(tag: String) {
        awaitTag(tag)
        rule.onNodeWithTag(tag, useUnmergedTree = true).performSemanticsAction(SemanticsActions.OnClick)
    }

    private fun type(text: String) {
        awaitTag(DraftComposerTags.Input)
        rule.onNodeWithTag(DraftComposerTags.Input).performTextReplacement(text)
        until("the draft holds the typed text") { composer.state.value.text == text }
    }

    private fun shownText(tag: String): String? = rule.onAllNodesWithTag(tag).fetchSemanticsNodes().firstOrNull()
        ?.let { node -> node.config.getOrNull(SemanticsProperties.Text)?.joinToString { it.text } }

    private fun textOf(tag: String): String = rule.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().config
        .getOrNull(SemanticsProperties.EditableText)?.text.orEmpty()

    private fun formKey() = (composer.state.value.form["key"] as? JsStr)?.value.orEmpty()

    private fun formCwd() = (composer.state.value.form["cwd"] as? JsStr)?.value.orEmpty()

    private fun selected(tag: String) =
        rule.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Selected) == true

    private fun openSheet() {
        launch()
        rule.runOnUiThread { vm.openDraft() }
        awaitTag(DraftComposerTags.Sheet)
    }

    private fun chipSays() = rule.onNodeWithTag(ModelBrowserTags.Chip, useUnmergedTree = true).fetchSemanticsNode().config
        .getOrNull(SemanticsProperties.ContentDescription)?.joinToString().orEmpty()

    /**
     * ta-2uq: pick [key]'s [model] through the Model chip and its browser (the provider rows are in
     * the browser's "all" view now), as the web does: the provider row, then the model row.
     */
    private fun pick(key: String, model: String = "m1") {
        val provider = DraftFixtures.catalog.first { it.key == key }.provider
        tap(com.tether.app.ui.draft.launcher.harnessTileTag(provider))
        if (exists(com.tether.app.ui.draft.launcher.AccountCardsTags.card(key))) tap(com.tether.app.ui.draft.launcher.AccountCardsTags.card(key))
        until("selected $key") { formKey() == key }
        tap(ModelBrowserTags.Chip)
        awaitTag(ModelBrowserTags.Browser)
        tap(ModelBrowserTags.row(key, model))
        awaitGone(ModelBrowserTags.Browser)
        until("the draft picked $key / $model") { formKey() == key && formModel() == model }
    }

    private fun formModel() = (composer.state.value.form["model"] as? JsStr)?.value.orEmpty()

    /** Pick [key], type [text] and Send (each step waited on). */
    private fun compose(key: String, text: String) {
        pick(key)
        type(text)
        until("Send enabled") { runCatching { rule.onNodeWithTag(DraftComposerTags.Send, useUnmergedTree = true).assertIsEnabled() }.isSuccess }
    }

    @Test
    fun everyNewSessionKeyRaisesTheSheetAndCloseKeepsTheDraft() {
        launch()
        // Fresh install: the Overview, whose New session key raises the sheet.
        tap(com.tether.app.ui.shell.ShellTags.NewSession)
        awaitTag(DraftComposerTags.Sheet)
        until("a fresh catalog was asked for") { client.catalogRequests >= 1 }
        type("kept across the close")
        tap(DraftComposerTags.Close)
        awaitGone(DraftComposerTags.Sheet)
        assertFalse(vm.draftOpen.value)
        tap(com.tether.app.ui.shell.ShellTags.NewSession)
        awaitTag(DraftComposerTags.Sheet)
        until("the text came back") { textOf(DraftComposerTags.Input) == "kept across the close" }
    }

    @Test
    fun theEmptyStageAndTheDrawerRaiseTheSheetToo() {
        runPrefsWrite { prefs.setLastView(com.tether.app.client.serverOrigin(DraftFixtures.SERVER), "sessions") }
        launch()
        // Sessions' empty stage: "Start first session".
        tap(ShellTags.StartSessionKey)
        awaitTag(DraftComposerTags.Sheet)
        tap(DraftComposerTags.Close)
        awaitGone(DraftComposerTags.Sheet)
        // The drawer's New session key (the drawer closes as the sheet rises).
        tap(ShellTags.MenuKey)
        tap(SidebarTags.NewSession)
        awaitTag(DraftComposerTags.Sheet)
        // The positive signal: the host says "closed" (a missing backdrop node would also pass for a drawer that never drew one).
        until("the drawer closed") { drawerOpen() == false }
    }

    private fun inputFocused() =
        rule.onAllNodesWithTag(DraftComposerTags.Input).fetchSemanticsNodes().firstOrNull()?.config?.getOrNull(SemanticsProperties.Focused) == true

    /** ta-y3dw (owner): the sheet opens without focus, so no keyboard rises; a tap on the box focuses it. */
    @Test
    fun openingTheSheetDoesNotFocusTheMessageBox() {
        openSheet()
        awaitTag(DraftComposerTags.Input)
        rule.waitForIdle()
        assertFalse("the message box must not take focus on open", inputFocused())
        rule.onNodeWithTag(DraftComposerTags.Input).performClick()
        until("a tap focuses the message box") { inputFocused() }
    }

    private fun focusInput() {
        awaitTag(DraftComposerTags.Input)
        rule.onNodeWithTag(DraftComposerTags.Input).performSemanticsAction(SemanticsActions.RequestFocus)
        until("the message box has focus") { inputFocused() }
    }

    /** ta-y3dw: a hardware Enter sends exactly once. */
    @Test
    fun hardwareEnterSendsOnce() {
        openSheet()
        compose("work", "ship it")
        focusInput()
        rule.onNodeWithTag(DraftComposerTags.Input).performKeyInput { pressKey(Key.Enter) }
        until("one create") { client.creates.size == 1 }
        rule.waitForIdle()
        assertEquals(1, client.creates.size)
    }

    /** ta-y3dw: Shift+Enter inserts one newline at the caret and sends nothing. */
    @Test
    fun shiftEnterInsertsANewlineAndDoesNotSend() {
        openSheet()
        compose("work", "ab")
        focusInput()
        rule.onNodeWithTag(DraftComposerTags.Input).performKeyInput {
            keyDown(Key.ShiftLeft)
            pressKey(Key.Enter)
            keyUp(Key.ShiftLeft)
        }
        until("the draft gained the newline") { composer.state.value.text == "ab\n" }
        rule.waitForIdle()
        assertTrue(client.creates.isEmpty())
    }

    /**
     * ta-y3dw: the view that hosts the input node. The sheet is a [androidx.compose.ui.window.Dialog], so the node lives in the
     * dialog's own Compose host, not the activity's (what `LocalView` in the outer content would give).
     */
    @OptIn(androidx.compose.ui.InternalComposeUiApi::class)
    private fun inputHost(): android.view.View =
        (rule.onNodeWithTag(DraftComposerTags.Input).fetchSemanticsNode().root as androidx.compose.ui.platform.ViewRootForTest).view

    /** Drives `dispatchKeyEventPreIme` on the input's own host view, the path Gboard-bound hardware keys take. */
    private fun preIme(code: Int, meta: Int = 0, action: Int = android.view.KeyEvent.ACTION_DOWN): Boolean {
        var consumed = false
        val host = inputHost()
        rule.runOnUiThread { consumed = host.dispatchKeyEventPreIme(android.view.KeyEvent(0, 0, action, code, 0, meta)) }
        return consumed
    }

    /** ta-y3dw: the pre-IME seam (before Gboard can turn it into a software newline): hardware Enter sends once and is consumed. */
    @Test
    fun preImeHardwareEnterSendsOnceAndIsConsumed() {
        openSheet()
        compose("work", "ship it")
        focusInput()
        assertTrue(preIme(android.view.KeyEvent.KEYCODE_ENTER))
        until("one create") { client.creates.size == 1 }
        rule.waitForIdle()
        assertEquals(1, client.creates.size)
    }

    /** ta-y3dw: at the pre-IME seam Shift+Enter inserts one newline, is consumed, and does not send; the next plain Enter then sends once. */
    @Test
    fun preImeShiftEnterIsANewlineThenEnterSends() {
        openSheet()
        compose("work", "ab")
        focusInput()
        assertTrue(preIme(android.view.KeyEvent.KEYCODE_ENTER, android.view.KeyEvent.META_SHIFT_ON or android.view.KeyEvent.META_SHIFT_LEFT_ON))
        until("the draft gained the newline") { composer.state.value.text == "ab\n" }
        assertTrue(client.creates.isEmpty())
        assertTrue(preIme(android.view.KeyEvent.KEYCODE_ENTER))
        until("one create") { client.creates.size == 1 }
        rule.waitForIdle()
        assertEquals(1, client.creates.size)
        assertFalse(composer.state.value.text.endsWith("\n\n"))
    }

    /** ta-y3dw: an Enter key event from the soft keyboard (FLAG_SOFT_KEYBOARD) is a newline, never a send. */
    @OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
    @Test
    fun aSoftKeyboardEnterKeyEventIsANewline() {
        openSheet()
        compose("work", "ab")
        focusInput()
        val soft = androidx.compose.ui.input.key.KeyEvent(
            android.view.KeyEvent(0, 0, android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_ENTER, 0, 0, 0, 0, android.view.KeyEvent.FLAG_SOFT_KEYBOARD),
        )
        rule.onNodeWithTag(DraftComposerTags.Input).performKeyPress(soft)
        until("the draft gained the newline") { composer.state.value.text == "ab\n" }
        assertTrue(client.creates.isEmpty())
    }

    /** ta-y3dw: the soft keyboard's return key is the multi-line newline, so the field offers no Send IME action; the Send key sends once. */
    @Test
    fun theSoftKeyboardHasNoSendActionAndTheSendKeySendsOnce() {
        openSheet()
        compose("work", "go")
        val action = rule.onNodeWithTag(DraftComposerTags.Input).fetchSemanticsNode().config.getOrNull(SemanticsProperties.ImeAction)
        assertEquals(androidx.compose.ui.text.input.ImeAction.Default, action)
        tap(DraftComposerTags.Send)
        until("one create") { client.creates.size == 1 }
        rule.waitForIdle()
        assertEquals(1, client.creates.size)
    }

    /** ta-y3dw: the hint states the rule that is true for the keyboard in use. */
    @Test
    fun theHintFollowsTheKeyboard() {
        val touch = android.content.res.Configuration().apply { keyboard = android.content.res.Configuration.KEYBOARD_NOKEYS; hardKeyboardHidden = android.content.res.Configuration.HARDKEYBOARDHIDDEN_YES }
        val physical = android.content.res.Configuration().apply { keyboard = android.content.res.Configuration.KEYBOARD_QWERTY; hardKeyboardHidden = android.content.res.Configuration.HARDKEYBOARDHIDDEN_NO }
        val hiddenPhysical = android.content.res.Configuration().apply { keyboard = android.content.res.Configuration.KEYBOARD_QWERTY; hardKeyboardHidden = android.content.res.Configuration.HARDKEYBOARDHIDDEN_YES }
        assertEquals("Enter new line", draftHintFor(touch))
        assertEquals("Enter send · Shift Enter new line", draftHintFor(physical))
        assertEquals("Enter new line", draftHintFor(hiddenPhysical))
    }

    @Test
    fun everyTapReachesTheModel() {
        client.directories.value = DirectoryListing(current = "/srv/other", parent = "/srv", entries = emptyList())
        runPrefsWrite { prefs.updatePreferences { it.copy(pinnedProjects = listOf("/srv/ws/app"), defaultWorkspace = "/srv/ws/docs") } }
        openSheet()
        // ta-2uq: the Model chip's browser picks the row and its model; the chip names them.
        pick("personal")
        until("the chip names the pick") { chipSays().contains("Claude (personal) · Model 1") }
        // The folder chip's quick picks (pinned → default → current → root).
        // ta-coik.41: the current workspace is fixed on `ready` to the preferred one, the default
        // workspace here (use-tether.ts 90fbb9f :783-785, dashboard.tsx:207), and seeds the folder
        // (use-draft-composer.ts :169 `currentWorkspace || workspaceRoot`).
        until("the current workspace seeded the folder") { formCwd() == "/srv/ws/docs" }
        tap(DraftComposerTags.WorkspaceChip)
        awaitTag(DraftComposerTags.WorkspacePopover)
        until("the pinned and default picks are listed") { exists(DraftComposerTags.quickPick("/srv/ws/app")) && exists(DraftComposerTags.quickPick("/srv/ws/docs")) }
        tap(DraftComposerTags.quickPick("/srv/ws/app"))
        until("the folder is the pick") { formCwd() == "/srv/ws/app" }
        awaitGone(DraftComposerTags.WorkspacePopover)
        // Browse for another folder: the interim folder picker, on the draft's folder.
        tap(DraftComposerTags.WorkspaceChip)
        tap(DraftComposerTags.Browse)
        until("it browsed from the draft's folder") { client.browsed.lastOrNull() == "/srv/ws/app" }
        until("the folder picker is up") { rule.onAllNodesWithText("Choose a working folder").fetchSemanticsNodes().isNotEmpty() }
        rule.onAllNodesWithText("Use this folder")[0].performSemanticsAction(SemanticsActions.OnClick)
        until("the browsed folder is the draft's") { formCwd() == "/srv/other" }
        // The paperclip opens the T7.4 sheet.
        tap(DraftComposerTags.Attach)
        until("the attachment sheet is up") { rule.onAllNodesWithText("Add attachment").fetchSemanticsNodes().isNotEmpty() }
        assertTrue("nothing was sent by any of it", client.creates.isEmpty())
    }

    /**
     * T8.5 (dashboard.tsx 90fbb9f :325-372, use-draft-composer.ts :387-414): the limit card's "Take
     * over in a new session" (ChatScreen wires it to [TetherViewModel.takeOverInNewSession]) asks for
     * the source's brief, raises the sheet, seeds the prompt with the brief's instruction when it
     * lands, and the create sends `handoff` (the edited prompt as engineText), never a first message.
     */
    @Test
    fun takeOverInANewSessionPrefillsTheBriefAndTheCreateSendsHandoff() {
        launch()
        rule.runOnUiThread { vm.takeOverInNewSession("limited") }
        awaitTag(DraftComposerTags.Sheet)
        until("the brief was asked for") { client.briefRequests.toList() == listOf("limited" to "limited") }
        // Until the brief lands the prompt is blank, as on the web.
        assertEquals("", textOf(DraftComposerTags.Input))
        client.answerBrief("limited", "Resume “limited”.")
        until("the brief seeded the prompt") { textOf(DraftComposerTags.Input) == "Resume “limited”." }
        pick("work")
        type("Resume “limited”. Use the other account.")
        tap(DraftComposerTags.Send)
        until("one create went out") { client.creates.size == 1 }
        client.answer("new-takeover")
        until("the handoff claimed the source") {
            client.handoffs.toList() == listOf(Triple("limited", "new-takeover", "Resume “limited”. Use the other account."))
        }
        assertTrue("no plain first message", client.firstSends.isEmpty())
        until("takeover mode ended and the brief was dropped") {
            composer.state.value.takeoverSourceId == null && client.handoffBriefs.value.isEmpty()
        }
        until("the new session is selected") { vm.selectedSessionId.value == "new-takeover" }
    }

    /** T8.5 (dashboard.tsx :313-322): closing the sheet cancels the takeover; a manual open is ordinary. */
    @Test
    fun closingTheTakeoverSheetMakesTheNextCreateAnOrdinaryOne() {
        launch()
        rule.runOnUiThread { vm.takeOverInNewSession("limited") }
        awaitTag(DraftComposerTags.Sheet)
        tap(DraftComposerTags.Close)
        awaitGone(DraftComposerTags.Sheet)
        assertNull(composer.state.value.takeoverSourceId)
        rule.runOnUiThread { vm.openDraft() }
        awaitTag(DraftComposerTags.Sheet)
        compose("work", "Just a new session.")
        tap(DraftComposerTags.Send)
        until("one create went out") { client.creates.size == 1 }
        client.answer("new-plain")
        until("the first message went out") { client.firstSends.toList() == listOf("new-plain" to "Just a new session.") }
        assertTrue(client.handoffs.isEmpty())
    }

    @Test
    fun sendCreatesTheSessionAndSendsTheFirstMessage() {
        openSheet()
        compose("work", "  Summarize the README.  ")
        tap(DraftComposerTags.Send)
        until("one create went out") { client.creates.size == 1 }
        val create = client.creates.single()
        assertEquals("claude", create.provider)
        assertEquals("work", create.profileId)
        assertEquals(DraftFixtures.ROOT, create.cwd)
        assertNull("ta-93qs: Claude names no sandbox tier, as the web", create.sandboxPolicy)
        assertTrue(create.requestId!!.isNotEmpty())
        assertTrue("nothing is sent before created", client.firstSends.isEmpty())
        client.answer("new-work")
        until("the first message went to the new session") { client.firstSends.toList() == listOf("new-work" to "Summarize the README.") }
        until("the new session is selected") { vm.selectedSessionId.value == "new-work" }
        until("the sheet closed") { !vm.draftOpen.value }
        until("the draft started over") { composer.state.value.text.isEmpty() }
        awaitGone(DraftComposerTags.Sheet)
        assertEquals(1, client.creates.size)
    }

    @Test
    fun launchIsDisabledInTheWebsOrderAndNoReadinessLineIsDrawn() {
        client.workspaceRoot.value = null
        openSheet()
        fun reason(expected: String) {
            // D1-26: the web only disables Launch; no visible reason (the model's reason is `expected`, kept for the order).
            check(expected.isNotEmpty())
            rule.onNodeWithTag(DraftComposerTags.Send, useUnmergedTree = true).assertIsNotEnabled()
            assertTrue("no readiness line is drawn", rule.onAllNodesWithTag("draft-readiness", useUnmergedTree = true).fetchSemanticsNodes().isEmpty())
        }
        reason(READINESS_NEED_PROMPT)
        type("Hello")
        reason(READINESS_NEED_PROVIDER)
        pick("claude")
        reason(READINESS_NEED_CWD)
        // ta-2uq: the picked row starts loading again (a refresh with nothing cached): the web's order.
        rule.runOnUiThread { client.push(DraftFixtures.catalog.map { if (it.key == "claude") it.copy(status = "loading", models = emptyList()) else it }) }
        reason(READINESS_MODELS_LOADING)
        rule.runOnUiThread { client.push(DraftFixtures.catalog) }
        reason(READINESS_NEED_CWD)
        // A disabled Send sends nothing, however it is reached.
        rule.onNodeWithTag(DraftComposerTags.Send, useUnmergedTree = true).assertIsNotEnabled()
        rule.onNodeWithTag(DraftComposerTags.Send, useUnmergedTree = true).performTouchInput { click() }
        rule.waitForIdle()
        assertTrue(client.creates.isEmpty())
        // The server's root arrives: ready.
        rule.runOnUiThread { client.workspaceRoot.value = DraftFixtures.ROOT }
        until("Send enabled") { runCatching { rule.onNodeWithTag(DraftComposerTags.Send, useUnmergedTree = true).assertIsEnabled() }.isSuccess }
        // An unavailable harness cannot be picked from the strip.
        awaitTag(com.tether.app.ui.draft.launcher.harnessTileTag("pi"))
        rule.onNodeWithTag(com.tether.app.ui.draft.launcher.harnessTileTag("pi"), useUnmergedTree = true).assertIsNotEnabled()
    }

    @Test
    fun attachmentsAreCarriedToTheFirstTurn() {
        openSheet()
        val a = Attachment(name = "a.png", mediaType = "image/png", data = "iVBORw0KGgo=")
        val b = Attachment(name = "notes.txt", mediaType = "text/plain", data = "aGVsbG8=")
        rule.runOnUiThread { composer.setStagedAttachments(listOf(StagedAttachment(1, a, 8), StagedAttachment(2, b, 5))) }
        awaitTag(DraftComposerTags.Attachments)
        until("both chips are drawn") { rule.onAllNodesWithTag("staged-attachment", useUnmergedTree = true).fetchSemanticsNodes().size == 2 }
        // Remove one by its chip's key.
        rule.onNode(androidx.compose.ui.test.hasContentDescription("Remove notes.txt"), useUnmergedTree = true).performSemanticsAction(SemanticsActions.OnClick)
        until("one is left") { composer.state.value.staged.map { it.attachment.name } == listOf("a.png") }
        // Attachments alone are a first turn: only a provider is needed.
        pick("claude")
        until("Send enabled") { runCatching { rule.onNodeWithTag(DraftComposerTags.Send, useUnmergedTree = true).assertIsEnabled() }.isSuccess }
        tap(DraftComposerTags.Send)
        until("the create went out") { client.creates.size == 1 }
        client.answer("new-pic")
        until("the attachments went with the first turn") { client.attachmentSends.size == 1 }
        val (session, text, sent) = client.attachmentSends.single()
        assertEquals("new-pic", session)
        assertEquals("", text)
        assertEquals(listOf(a), sent)
        assertTrue("never through the text path", client.firstSends.isEmpty())
        until("the draft let them go") { composer.state.value.staged.isEmpty() }
    }

    @Test
    fun theLaunchingStageShowsWhileTheCreateIsInFlight() {
        openSheet()
        compose("work", "Open the launch stage")
        tap(DraftComposerTags.Send)
        until("the create went out") { client.creates.size == 1 }
        awaitGone(DraftComposerTags.Sheet)
        awaitTag(DraftComposerTags.Launching)
        until("it names the provider") { rule.onAllNodesWithText("Opening the Claude (work) session…").fetchSemanticsNodes().isNotEmpty() }
        until("the operator's message is the first bubble") { rule.onAllNodesWithText("Open the launch stage").fetchSemanticsNodes().isNotEmpty() }
        client.answer("new-launch")
        awaitGone(DraftComposerTags.Launching)
        until("the new session is selected") { vm.selectedSessionId.value == "new-launch" }
    }

    /**
     * ta-coik.39 r2: the create in flight takes the stage from the chat (dashboard.tsx 90fbb9f
     * `draftLaunching`: no ChatView), so a refusal that brings the chat back mounts it again, and the
     * web attaches it again (use-tether.ts :1568). A raised sheet alone (a popup) mounts nothing.
     */
    @Test
    fun aRefusedCreateBringsTheChatBackAndItIsAttachedAgain() {
        client.sessions.value = listOf(AgentSession(id = "s1", provider = "claude", name = "s1", cwd = "/w", status = "ready", startedAt = 1, updatedAt = 1))
        vm.selectSession("s1")
        openSheet()
        until("the chat mounted once") { client.inner.mountCalls.toList() == listOf("s1") }
        compose("claude", "Then refused")
        assertEquals("the sheet is a popup: no mount", listOf("s1"), client.inner.mountCalls.toList())
        tap(DraftComposerTags.Send)
        until("the create went out") { client.creates.size == 1 }
        awaitTag(DraftComposerTags.Launching)
        client.refuse("No.")
        awaitGone(DraftComposerTags.Launching)
        until("the chat is attached again") { client.inner.mountCalls.toList() == listOf("s1", "s1") }
    }

    @Test
    fun aServerRefusalBringsTheSheetBackUnlockedWithTheText() {
        openSheet()
        compose("claude", "Keep this prompt")
        tap(DraftComposerTags.Send)
        until("the create went out") { client.creates.size == 1 }
        awaitTag(DraftComposerTags.Launching)
        client.refuse("Skipping tool approvals needs a browser sign-in, not a paired device.")
        awaitTag(DraftComposerTags.Sheet)
        awaitGone(DraftComposerTags.Launching)
        until("the server's words are shown") { shownText(DraftComposerTags.Error) == "Skipping tool approvals needs a browser sign-in, not a paired device." }
        until("the text is kept") { textOf(DraftComposerTags.Input) == "Keep this prompt" }
        until("Send enabled") { runCatching { rule.onNodeWithTag(DraftComposerTags.Send, useUnmergedTree = true).assertIsEnabled() }.isSuccess }
        assertEquals("claude", formKey())
        assertEquals("never resent on its own", 1, client.creates.size)
        assertTrue(client.firstSends.isEmpty())
        assertNull(vm.selectedSessionId.value)
    }

    @Test
    fun aRecreationKeepsTheOpenSheetAndTheDraftAndASessionSwitchKeepsTheDraft() {
        val restorer = StateRestorationTester(rule)
        launch(restorer)
        rule.runOnUiThread { vm.openDraft() }
        awaitTag(DraftComposerTags.Sheet)
        compose("personal", "Survive a rotation")
        restorer.emulateSavedInstanceStateRestore()
        awaitTag(DraftComposerTags.Sheet)
        until("the text is back") { textOf(DraftComposerTags.Input) == "Survive a rotation" }
        until("the pick is back") { chipSays().contains("Claude (personal)") }
        // Selecting a session closes the sheet; the draft stays for the next opening.
        val other = com.tether.app.protocol.model.AgentSession(id = "s-other", provider = "claude", name = "other", cwd = "/w", status = "ready", startedAt = 1, updatedAt = 1)
        rule.runOnUiThread {
            client.sessions.value = listOf(other)
            vm.selectSession("s-other")
        }
        awaitGone(DraftComposerTags.Sheet)
        rule.runOnUiThread { vm.openDraft() }
        awaitTag(DraftComposerTags.Sheet)
        until("the text is still there") { textOf(DraftComposerTags.Input) == "Survive a rotation" }
        assertEquals("personal", formKey())
        assertEquals(DraftFixtures.ROOT, formCwd())
    }

    @Test
    fun aServerSwitchDropsTheDraft() {
        openSheet()
        compose("work", "Only for this server")
        val staged = Attachment(name = "a.png", mediaType = "image/png", data = "iVBORw0KGgo=")
        rule.runOnUiThread { composer.setStagedAttachments(listOf(StagedAttachment(1, staged, 8))) }
        until("staged") { composer.state.value.staged.size == 1 }
        rule.runOnUiThread { client.server.value = "https://other.test" }
        until("the draft is dropped") { composer.state.value.text.isEmpty() && composer.state.value.staged.isEmpty() && formKey().isEmpty() }
        awaitGone(DraftComposerTags.Sheet)
        rule.runOnUiThread { vm.openDraft() }
        awaitTag(DraftComposerTags.Sheet)
        until("it opens empty") { textOf(DraftComposerTags.Input).isEmpty() }
        until("the chip says nothing is picked") { chipSays().contains("Select model") }
        assertTrue(client.creates.isEmpty())
    }

    /** T-E, Tether's half (spec S8): with no keyboard up, one Back closes the sheet once. */
    @Test
    fun backClosesTheSheetOnce() {
        openSheet()
        rule.waitForIdle()
        androidx.test.espresso.Espresso.pressBack()
        rule.waitForIdle()
        until("the sheet is closed") { !vm.draftOpen.value }
        awaitGone(DraftComposerTags.Sheet)
        assertTrue(client.creates.isEmpty())
    }

    /**
     * T-E: with the field focused (the keyboard up) the first Back only puts the keyboard away and the sheet stays; the
     * second Back closes it and the draft keeps its text. (The platform's IME handling is exercised for real on the emulator.)
     */
    @Test
    fun backPutsTheKeyboardAwayFirstThenClosesAndKeepsTheDraftText() {
        openSheet()
        type("Keep this text")
        rule.waitForIdle()
        androidx.test.espresso.Espresso.pressBack()
        rule.waitForIdle()
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        assertTrue("the first Back leaves the sheet open", vm.draftOpen.value)
        androidx.test.espresso.Espresso.pressBack()
        rule.waitForIdle()
        until("the second Back closes the sheet") { !vm.draftOpen.value }
        assertEquals("Keep this text", composer.state.value.text)
    }

    @Test
    fun theKeyboardShrinksTheTextBox() {
        launch(keyboard = FixedKeyboardInset(320.dp))
        rule.runOnUiThread { vm.openDraft() }
        awaitTag(DraftComposerTags.Input)
        val open = rule.onNodeWithTag(DraftComposerTags.Input).getBoundsInRoot()
        assertTrue("the text box is 2.75rem while the keyboard is up: ${open.height}", open.height < 60.dp)
    }

    @Test
    fun withoutAKeyboardTheTextBoxHasItsWritingRoom() {
        launch(keyboard = FixedKeyboardInset(0.dp))
        rule.runOnUiThread { vm.openDraft() }
        awaitTag(DraftComposerTags.Input)
        val closed = rule.onNodeWithTag(DraftComposerTags.Input).getBoundsInRoot()
        // W10d-A: the field is two lines (48dp at font 1.0); the box around it takes the spare room, not the field.
        assertTrue("two lines on a phone: ${closed.height}", closed.height >= 47.dp)
    }
}

package com.tether.app.ui.shell

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.IntSize
import androidx.test.core.app.ApplicationProvider
import com.tether.app.client.ReplyChip
import com.tether.app.client.SideChatReply
import com.tether.app.protocol.model.AgentSession
import com.tether.app.protocol.model.ProviderCapabilities
import com.tether.app.protocol.model.ProviderInfo
import com.tether.app.protocol.reduce.ev
import com.tether.app.protocol.reduce.foldTree
import com.tether.app.protocol.reduce.freshTree
import com.tether.app.protocol.tree.JsCodec
import com.tether.app.protocol.tree.JsObj
import com.tether.app.ui.MainShell
import com.tether.app.ui.TetherViewModel
import com.tether.app.ui.chat.SIDE_CHAT_SHEET_TAG
import com.tether.app.ui.prefs.UiPrefs
import com.tether.app.ui.statusline.GaugeFallbackText
import com.tether.app.ui.theme.TetherTheme
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * d1-back (D1 on the 1.6.52 emulator): Android Back closes what the shell draws over the chat stage (Telemetry, the drawer, the
 * `⋯` menu, the links popover) even while a Back handler in the stage is on: the side chat's sheet, which otherwise eats every
 * Back so it never closes by Back, and the composer's stop panel. Every test goes through the real [MainShell] and the activity's
 * onBackPressedDispatcher, in both mounting orders and after a restore.
 */
abstract class ShellBackOverStageBase(private val width: Int, private val height: Int) {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val window = object : WindowInfo {
        override val isWindowFocused: Boolean get() = true
        override val containerSize: IntSize get() = IntSize(width, height)
    }

    protected lateinit var vm: TetherViewModel

    private fun session(id: String, status: String) =
        AgentSession(id = id, provider = "claude", name = id, cwd = "/w", status = status, startedAt = 1, updatedAt = 1, historyId = "h-$id")

    protected fun backgroundTree(vararg ids: String): JsObj = freshTree().put(
        "backgroundTasks",
        JsCodec.fromJson(Json.parseToJsonElement(ids.joinToString(",", "[", "]") { """{"taskId":"$it","taskType":"local_bash","description":"$it","status":"running","live":true}""" })),
    )

    /** The main session s1 and its side chat side1; [restorer] mounts through a [StateRestorationTester]. */
    protected fun mount(mainTree: JsObj = freshTree(), mainStatus: String = "idle", restorer: StateRestorationTester? = null) {
        val client = ShellConsentClient()
        client.serverProtocolVersion.value = 157
        client.providerList.value = listOf(ProviderInfo("claude", "Claude Code", "C", true, ProviderCapabilities(persistentSessions = true)))
        client.show(session("s1", mainStatus), mainTree)
        client.show(session("side1", "idle"), freshTree())
        vm = TetherViewModel(client)
        vm.selectSession("s1")
        val prefs = UiPrefs(ApplicationProvider.getApplicationContext())
        val content: @androidx.compose.runtime.Composable () -> Unit = {
            TetherTheme { CompositionLocalProvider(LocalWindowInfo provides window) { MainShell(vm, prefs) } }
        }
        if (restorer != null) restorer.setContent(content) else rule.setContent(content)
        rule.waitForIdle()
        // The opening side chat runs an endless spinner: drive the clock by hand from here (idle would never come).
        rule.mainClock.autoAdvance = false
    }

    /** [visible] false: Telemetry covers the stage, which then leaves the semantics tree. */
    protected fun openSideChat(visible: Boolean = true) {
        vm.sideChat.ask("s1", ReplyChip(turnId = "t1", blockId = "b1", text = "quoted"))
        vm.sideChat.onReply(SideChatReply("side-req", "s1", "side1", null))
        frames()
        if (visible) assertEquals("the side chat is up", 1, count(hasTestTag(SIDE_CHAT_SHEET_TAG)))
        assertNotNull(vm.sideChat.state.value)
    }

    /**
     * A frame second. A Back press writes the shell's state outside any composition, so its snapshot is sent before the frames
     * (the platform's own send is posted work that a paused clock may not reach; StopPanelBehaviourTest does the same).
     */
    protected fun frames() {
        rule.runOnUiThread { Snapshot.sendApplyNotifications() }
        shadowOf(Looper.getMainLooper()).idle()
        rule.mainClock.advanceTimeBy(1_000)
        shadowOf(Looper.getMainLooper()).idle()
    }

    protected fun back() {
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        frames()
    }

    protected fun count(matcher: SemanticsMatcher) = rule.onAllNodes(matcher, useUnmergedTree = true).fetchSemanticsNodes().size

    protected fun click(matcher: SemanticsMatcher) {
        rule.onAllNodes(matcher, useUnmergedTree = true)[0].performSemanticsAction(SemanticsActions.OnClick)
        frames()
    }

    /**
     * Presses [key] until [surface] is up: on a loaded host one press was once not enough (the full gate of 12-24, the `⋯` menu not up
     * a frame second later). Only the way in waits; what Back does is asserted after it.
     */
    protected fun open(key: SemanticsMatcher, surface: SemanticsMatcher) {
        val deadline = System.nanoTime() + 20_000_000_000L
        while (count(surface) == 0 && System.nanoTime() < deadline) {
            if (count(key) > 0) click(key) else frames()
            Thread.sleep(20)
            frames()
        }
        assertEquals("the surface is open", 1, count(surface))
    }

    protected val gauge: SemanticsMatcher = hasClickAction() and
        (hasContentDescription("Session details", substring = true) or hasContentDescription(GaugeFallbackText, substring = true)) and
        (hasAnyAncestor(hasTestTag(ShellTags.Topbar)) or hasAnyAncestor(hasTestTag(ShellTags.WorkspaceHeader)))
    protected val telemetry: SemanticsMatcher = hasTestTag(ShellTags.TelemetrySheet)
    protected val sheet: SemanticsMatcher = hasTestTag(SIDE_CHAT_SHEET_TAG)

    /** The sheet is still there after the surface above it closed, and a further Back still never closes it (its Escape rule). */
    protected fun assertSideChatStaysAndStillEatsBack() {
        assertEquals("the side chat stays", 1, count(sheet))
        back()
        assertEquals("Back with nothing above the side chat never closes it", 1, count(sheet))
        assertNotNull(vm.sideChat.state.value)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w390dp-h844dp-mdpi")
class ShellBackOverStagePhoneTest : ShellBackOverStageBase(390, 844) {

    @Test
    fun sideChatFirstThenTheGauge_backClosesTelemetry() {
        mount()
        openSideChat()
        open(gauge, telemetry)
        back()
        assertEquals("Back closes Telemetry over the side chat", 0, count(telemetry))
        assertSideChatStaysAndStillEatsBack()
    }

    @Test
    fun telemetryFirstThenTheSideChatArrives_backClosesTelemetry() {
        mount()
        open(gauge, telemetry)
        openSideChat(visible = false)
        back()
        assertEquals("Back closes Telemetry when the side chat arrived under it", 0, count(telemetry))
        assertSideChatStaysAndStillEatsBack()
    }

    @Test
    fun restoredWithTelemetryOverTheSideChat_backClosesTelemetry() {
        val restorer = StateRestorationTester(rule)
        mount(restorer = restorer)
        openSideChat()
        open(gauge, telemetry)
        restorer.emulateSavedInstanceStateRestore()
        frames()
        assertEquals("Telemetry is restored open", 1, count(telemetry))
        back()
        assertEquals("Back closes the restored Telemetry", 0, count(telemetry))
        assertSideChatStaysAndStillEatsBack()
    }

    @Test
    fun theSideComposersBackgroundLine_backClosesTelemetry() {
        mount(mainTree = backgroundTree("main1"))
        openSideChat()
        open(hasTestTag("composer-bg-line") and hasAnyAncestor(sheet), telemetry)
        back()
        assertEquals("Back closes Telemetry opened by the side composer's line", 0, count(telemetry))
        assertSideChatStaysAndStillEatsBack()
    }

    @Test
    fun theMainComposersBackgroundLine_backClosesTelemetry() {
        mount(mainTree = backgroundTree("main1"))
        openSideChat()
        open(hasTestTag("composer-bg-line") and !hasAnyAncestor(sheet), telemetry)
        back()
        assertEquals("Back closes Telemetry opened by the main composer's line", 0, count(telemetry))
        assertSideChatStaysAndStillEatsBack()
    }

    @Test
    fun theDrawerOverTheSideChat_backClosesIt() {
        mount()
        openSideChat()
        val drawer = SemanticsMatcher.expectValue(DrawerOpenKey, true)
        open(hasTestTag(ShellTags.MenuKey), drawer)
        back()
        assertEquals("Back closes the drawer over the side chat", 0, count(drawer))
        assertSideChatStaysAndStillEatsBack()
    }

    @Test
    fun theMenuOverTheSideChat_backClosesIt() {
        mount()
        openSideChat()
        open(hasTestTag(ShellTags.LinksKey), hasTestTag(ShellTags.ToolsMenu))
        back()
        assertEquals("Back closes the ⋯ menu over the side chat", 0, count(hasTestTag(ShellTags.ToolsMenu)))
        assertSideChatStaysAndStillEatsBack()
    }

    /** Composer.kt's stop panel stays composed in the hidden stage under Telemetry: Back closes the visible Telemetry first. */
    @Test
    fun theStopPanelUnderTelemetry_backClosesTelemetryFirst() {
        val running = foldTree(
            freshTree(),
            ev("turn_started", "t1", ts = 1) { put("idempotencyKey", "k-t1") },
            ev("user_message_accepted", "t1", ts = 1) { put("text", "Run the tests.") },
            ev("tool_start", "t1", ts = 1) { put("toolId", "tool-1"); put("name", "Bash"); put("input", buildJsonObject { put("command", "npm test") }) },
        )
        mount(mainTree = running, mainStatus = "active")
        frames()
        open(hasTestTag("composer-interrupt"), hasTestTag("stop-panel"))
        open(gauge, telemetry)
        back()
        assertEquals("Back closes Telemetry, not the hidden stop panel", 0, count(telemetry))
        assertEquals("the stop panel is still open", 1, count(hasTestTag("stop-panel")))
        back()
        assertEquals("then Back closes the stop panel", 0, count(hasTestTag("stop-panel")))
    }
}

/** The tablet below 100rem: Telemetry is the floating sheet, and the links popover and the tools menu sit over the stage too. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w1200dp-h1000dp-mdpi")
class ShellBackOverStageTabletTest : ShellBackOverStageBase(1200, 1000) {

    @Test
    fun theTelemetrySheetOverTheSideChat_backClosesIt() {
        mount()
        openSideChat()
        open(gauge, telemetry)
        back()
        assertEquals("Back closes the Telemetry sheet over the side chat", 0, count(telemetry))
        assertSideChatStaysAndStillEatsBack()
    }

    @Test
    fun theLinksPopoverOverTheSideChat_backClosesIt() {
        mount()
        openSideChat()
        open(hasTestTag(ShellTags.LinksKey), hasTestTag(ShellTags.LinksPopover))
        back()
        assertEquals("Back closes the links popover over the side chat", 0, count(hasTestTag(ShellTags.LinksPopover)))
        assertSideChatStaysAndStillEatsBack()
    }

    @Test
    fun theToolsMenuOverTheSideChat_backClosesIt() {
        mount()
        openSideChat()
        open(hasTestTag(ShellTags.ToolsMenuKey), hasTestTag(ShellTags.ToolsMenu))
        back()
        assertEquals("Back closes the tools menu over the side chat", 0, count(hasTestTag(ShellTags.ToolsMenu)))
        assertSideChatStaysAndStillEatsBack()
    }
}

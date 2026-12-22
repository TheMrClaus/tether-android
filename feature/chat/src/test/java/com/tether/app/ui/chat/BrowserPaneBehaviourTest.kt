package com.tether.app.ui.chat

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import com.tether.app.client.BrowserChannel
import com.tether.app.client.BrowserSocket
import com.tether.app.client.BrowserSocketListener
import com.tether.app.client.BrowserSocketOpen
import com.tether.app.client.BrowserSocketOpener
import com.tether.app.ui.theme.TetherSkin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A `/ws-browser` socket the test drives: what the pane sent, and the server's side. */
internal class PaneSocket : BrowserSocket {
    val sent = mutableListOf<String>()
    var closed = false
    var closeCount = 0
    lateinit var listener: BrowserSocketListener

    override fun send(text: String): Boolean {
        sent += text
        return true
    }

    override fun close() {
        closed = true
        closeCount++
    }
}

internal class PaneOpener(private val opens: Boolean = true) : BrowserSocketOpener {
    val sockets = mutableListOf<PaneSocket>()

    override fun open(sessionId: String, listener: BrowserSocketListener): BrowserSocketOpen {
        val socket = PaneSocket().also { it.listener = listener }
        sockets += socket
        if (opens) listener.onOpen(socket)
        return BrowserSocketOpen.Opened(socket)
    }
}

/**
 * T8.6 behaviour of the in-console browser pane against browser-pane.tsx (90fbb9f): Go (and the
 * IME's Go) navigates to the trimmed URL with `https://` supplied (:140-144); a tap on the stage is
 * a left `mousePressed` + `mouseReleased` at the mapped page pixel (:70-90); Reload re-navigates
 * the current page; Close sends `close` and closes the pane (:174-183); the presets, Fit and the
 * custom size send `viewport` (:128-138); the readout shows the true emulated size; a refused
 * channel shows the dead state (:198-202). The composer's AppWindow key toggles the pane.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class BrowserPaneBehaviourTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val opener = PaneOpener()
    private var closes = 0

    /** [ready] = the browser's first `state` frame has arrived (use-browser.ts :216): Fit's re-fit waits for it. */
    private fun show(channel: BrowserChannel = BrowserChannel(opener, "s1"), ready: Boolean = true): BrowserChannel {
        channel.connect()
        if (ready && opener.sockets.isNotEmpty()) opener.sockets.last().listener.onMessage("""{"t":"state"}""")
        rule.setContent {
            ChatHost(TetherSkin.StudioDark, wellHeight = WellHeightPhone) {
                BrowserPane(channel, onClose = { closes++ }, modifier = Modifier.fillMaxSize())
            }
        }
        rule.waitForIdle()
        opener.sockets.lastOrNull()?.sent?.clear()
        return channel
    }

    private val socket get() = opener.sockets.last()

    private fun server(text: String) {
        rule.runOnIdle { socket.listener.onMessage(text) }
        rule.waitForIdle()
    }

    @Test
    fun goNavigatesToTheTrimmedUrlWithHttpsSupplied() {
        show()
        rule.onNodeWithTag(BrowserPaneTags.Url).performTextInput("  localhost:3000  ")
        rule.onNodeWithTag(BrowserPaneTags.Go).performClick()
        rule.onNodeWithTag(BrowserPaneTags.Url).performImeAction()
        assertEquals(
            listOf(
                """{"t":"navigate","url":"https://localhost:3000"}""",
                """{"t":"navigate","url":"https://localhost:3000"}""",
            ),
            socket.sent,
        )
        assertEquals("https://localhost:3000", browserTarget("https://localhost:3000"))
        assertEquals("HTTP://x.test", browserTarget(" HTTP://x.test "))
    }

    @Test
    fun fullScreenSitsBetweenTheAddressAndCloseTogglesItsLabelAndRefitsTheStage() {
        show()
        rule.onNodeWithContentDescription("Full screen").assertExists()
        rule.onNodeWithTag(BrowserPaneTags.Fullscreen).performClick()
        rule.waitForIdle()
        rule.onNodeWithContentDescription("Exit full screen").assertExists()
        rule.mainClock.advanceTimeBy(600)
        rule.waitForIdle()
        assertTrue(socket.sent.any { it.contains("\"t\":\"viewport\"") })
        rule.onNodeWithTag(BrowserPaneTags.Fullscreen).performClick()
        rule.waitForIdle()
        rule.onNodeWithContentDescription("Full screen").assertExists()
        assertTrue(closes == 0)
    }

    @Test
    fun anEmptyUrlSendsNothing() {
        show()
        rule.onNodeWithTag(BrowserPaneTags.Go).performClick()
        rule.waitForIdle()
        assertTrue(socket.sent.isEmpty())
    }

    @Test
    fun aTapIsALeftClickAtTheMappedPagePixel() {
        show()
        server("""{"t":"state","url":"https://a.test/","title":"A","viewport":{"width":390,"height":844,"mobile":true,"deviceScaleFactor":1},"pickMode":false,"loading":false}""")
        val stage = rule.onNodeWithTag(BrowserPaneTags.Stage)
        val size = stage.fetchSemanticsNode().size
        stage.performTouchInput {
            down(Offset(size.width / 2f, size.height / 4f))
            up()
        }
        rule.waitForIdle()
        assertEquals(
            listOf(
                """{"t":"input","event":{"type":"mousePressed","x":195,"y":211,"button":"left","buttons":1,"clickCount":1,"modifiers":0}}""",
                """{"t":"input","event":{"type":"mouseReleased","x":195,"y":211,"button":"left","buttons":0,"clickCount":1,"modifiers":0}}""",
            ),
            socket.sent.filter { it.contains("\"mouseP") || it.contains("\"mouseR") },
        )
    }

    @Test
    fun inPickModeATapReachesNoPage() {
        show()
        server("""{"t":"state","url":"https://a.test/","pickMode":true}""")
        rule.onNodeWithTag(BrowserPaneTags.Stage).performTouchInput {
            down(center)
            up()
        }
        rule.waitForIdle()
        assertTrue(socket.sent.none { it.contains("\"input\"") })
    }

    @Test
    fun reloadRenavigatesTheCurrentPageAndCloseClosesIt() {
        show()
        server("""{"t":"navigated","url":"https://b.test/","title":"B"}""")
        rule.onNodeWithContentDescription("Reload").performClick()
        rule.onNodeWithContentDescription("Close browser").performClick()
        rule.waitForIdle()
        assertEquals(listOf("""{"t":"navigate","url":"https://b.test/"}""", """{"t":"close"}"""), socket.sent)
        assertEquals(1, closes)
    }

    @Test
    fun presetsAndTheCustomSizeSetTheViewport() {
        show()
        rule.onNodeWithTag(BrowserPaneTags.preset("Mobile")).performClick()
        rule.onNodeWithTag(BrowserPaneTags.preset("Desktop")).performClick()
        rule.onNodeWithTag(BrowserPaneTags.CustomWidth).performTextInput("800px")
        rule.onNodeWithTag(BrowserPaneTags.CustomHeight).performTextInput("600")
        rule.onNodeWithTag(BrowserPaneTags.SetCustom).performClick()
        rule.waitForIdle()
        assertEquals(
            listOf(
                """{"t":"viewport","width":390,"height":844,"mobile":true,"deviceScaleFactor":1}""",
                """{"t":"viewport","width":1440,"height":900,"mobile":false,"deviceScaleFactor":1}""",
                // parseInt("800px") is 800.
                """{"t":"viewport","width":800,"height":600,"mobile":false,"deviceScaleFactor":1}""",
            ),
            socket.sent,
        )
        // parseInt as JS reads it: an unparsable size is NaN, and Set sends nothing.
        assertEquals(800, jsParseInt(" 800px"))
        assertEquals(-5, jsParseInt("-5"))
        assertEquals(null, jsParseInt("x800"))
    }

    @Test
    fun fitSendsTheStagesOwnSize() {
        show()
        rule.onNodeWithTag(BrowserPaneTags.Fit).performClick()
        rule.waitForIdle()
        // 412dp wide: the wrap's 8dp padding each side leaves a 396dp stage; 1024×768 → 297 tall.
        assertEquals(listOf("""{"t":"viewport","width":396,"height":297,"mobile":false,"deviceScaleFactor":1}"""), socket.sent)
    }

    private var paneWidth by mutableStateOf(412.dp)

    /** The pane in a box whose width the test changes (the page area's size), on the 412dp phone window. */
    private fun showResizable(ready: Boolean = true): BrowserChannel {
        paneWidth = 412.dp
        val channel = BrowserChannel(opener, "s1")
        channel.connect()
        if (ready) opener.sockets.last().listener.onMessage("""{"t":"state"}""")
        rule.setContent {
            ChatHost(TetherSkin.StudioDark, wellHeight = WellHeightPhone) {
                BrowserPane(channel, onClose = {}, modifier = Modifier.width(paneWidth).fillMaxHeight())
            }
        }
        rule.waitForIdle()
        opener.sockets.last().sent.clear()
        return channel
    }

    private fun resizeTo(width: androidx.compose.ui.unit.Dp) {
        rule.runOnIdle { paneWidth = width }
        rule.waitForIdle()
        rule.mainClock.advanceTimeBy(400)
        rule.waitForIdle()
    }

    private fun fitSelected() = rule.onNodeWithTag(BrowserPaneTags.Fit).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Selected)

    private fun viewportFrames() = socket.sent.filter { it.contains("\"t\":\"viewport\"") }

    /** ta-4woi, browser-pane.tsx :189 :311 :324 :427-428: Fit is a selected toggle, and a preset or a custom size turns it off. */
    @Test
    fun fitIsASelectedToggle_aPresetOrACustomSizeTurnsItOff() {
        show()
        assertEquals("Fit starts off", false, fitSelected())
        rule.onNodeWithTag(BrowserPaneTags.Fit).performClick()
        rule.onNodeWithTag(BrowserPaneTags.Fit).assertIsSelected()
        server("""{"t":"state","url":"https://a.test/","viewport":{"width":396,"height":297,"mobile":false,"deviceScaleFactor":1}}""")
        assertEquals("the echo of what Fit asked for keeps it on", true, fitSelected())
        rule.onNodeWithTag(BrowserPaneTags.preset("Mobile")).performClick()
        assertEquals(false, fitSelected())
        rule.onNodeWithTag(BrowserPaneTags.Fit).performClick()
        assertEquals(true, fitSelected())
        rule.onNodeWithTag(BrowserPaneTags.CustomWidth).performTextInput("800")
        rule.onNodeWithTag(BrowserPaneTags.CustomHeight).performTextInput("600")
        rule.onNodeWithTag(BrowserPaneTags.SetCustom).performClick()
        assertEquals("a custom size turns Fit off", false, fitSelected())
    }

    @Test
    fun withFitOnNoPresetIsSelectedEvenWhenTheSizeMatchesOne() {
        show()
        server("""{"t":"state","url":"https://a.test/","viewport":{"width":390,"height":844,"mobile":true,"deviceScaleFactor":1}}""")
        rule.onNodeWithTag(BrowserPaneTags.preset("Mobile")).assertIsSelected()
        rule.onNodeWithTag(BrowserPaneTags.Fit).performClick()
        rule.onNodeWithTag(BrowserPaneTags.preset("Mobile")).assertIsNotSelected()
        rule.onNodeWithTag(BrowserPaneTags.Fit).assertIsSelected()
    }

    /** tsx :148-164: while Fit is on, a change of the page area's size re-fits the page, sent as automatic. */
    @Test
    fun fitOnRefitsWhenThePageAreaChangesSize_asAutomatic() {
        showResizable()
        rule.onNodeWithTag(BrowserPaneTags.Fit).performClick()
        rule.waitForIdle()
        assertEquals(listOf("""{"t":"viewport","width":396,"height":297,"mobile":false,"deviceScaleFactor":1}"""), viewportFrames())
        server("""{"t":"state","url":"https://a.test/","viewport":{"width":396,"height":297,"mobile":false,"deviceScaleFactor":1}}""")
        socket.sent.clear()
        resizeTo(300.dp)
        assertEquals(listOf("""{"t":"viewport","width":284,"height":213,"mobile":false,"deviceScaleFactor":1,"auto":true}"""), viewportFrames())
        assertEquals("still on", true, fitSelected())
    }

    /** ta-7tn1, browser-pane.tsx :150/:164 + use-browser.ts :216: connected but not ready (no `state` frame yet) never re-fits; the state frame readies it. */
    @Test
    fun fitWaitsForTheBrowserToBeReady_connectedAloneNeverRefits() {
        val channel = showResizable(ready = false)
        assertEquals(true, channel.ui.value.connected)
        assertEquals(false, channel.ui.value.ready)
        rule.onNodeWithTag(BrowserPaneTags.Fit).performClick()
        rule.waitForIdle()
        rule.mainClock.advanceTimeBy(600)
        socket.sent.clear() // the press itself sends its viewport; the re-fit is what waits for ready
        resizeTo(300.dp)
        assertEquals("connected && !ready: no re-fit", emptyList<String>(), viewportFrames())
        server("""{"t":"state","url":"https://a.test/"}""")
        socket.sent.clear()
        resizeTo(412.dp)
        assertEquals("ready: the area change re-fits", 1, viewportFrames().size)
    }

    /** use-browser.ts :195-205: the socket going away makes the pane not ready, so the re-fit gate closes again. */
    @Test
    fun aClosedSocketTakesTheRefitGateAway() {
        showResizable()
        rule.onNodeWithTag(BrowserPaneTags.Fit).performClick()
        rule.waitForIdle()
        rule.runOnIdle { socket.listener.onClosed() }
        rule.waitForIdle()
        socket.sent.clear()
        resizeTo(300.dp)
        assertEquals(emptyList<String>(), viewportFrames())
    }

    @Test
    fun fitOffNeverRefitsOnAResize() {
        showResizable()
        rule.onNodeWithTag(BrowserPaneTags.Fit).performClick()
        server("""{"t":"state","url":"https://a.test/","viewport":{"width":396,"height":297,"mobile":false,"deviceScaleFactor":1}}""")
        rule.onNodeWithTag(BrowserPaneTags.preset("Tablet")).performClick()
        server("""{"t":"state","url":"https://a.test/","viewport":{"width":768,"height":1024,"mobile":false,"deviceScaleFactor":1}}""")
        socket.sent.clear()
        resizeTo(300.dp)
        assertEquals("turning Fit off keeps the current size", emptyList<String>(), viewportFrames())
    }

    @Test
    fun aViewportTheAgentSetTurnsFitOff_soItHolds() {
        showResizable()
        rule.onNodeWithTag(BrowserPaneTags.Fit).performClick()
        server("""{"t":"state","url":"https://a.test/","viewport":{"width":396,"height":297,"mobile":false,"deviceScaleFactor":1}}""")
        assertEquals(true, fitSelected())
        server("""{"t":"state","url":"https://a.test/","viewport":{"width":800,"height":600,"mobile":false,"deviceScaleFactor":1}}""")
        assertEquals(false, fitSelected())
        socket.sent.clear()
        resizeTo(300.dp)
        assertEquals(emptyList<String>(), viewportFrames())
    }

    /** tsx :187-189: entering Full screen turns Fit on; the first re-fit after the press is the operator's (not automatic), later ones are. */
    @Test
    fun fullScreenTurnsFitOn_itsFirstRefitIsThePressAndLaterOnesAreAutomatic() {
        showResizable()
        rule.onNodeWithTag(BrowserPaneTags.Fullscreen).performClick()
        rule.waitForIdle()
        assertEquals(true, fitSelected())
        rule.mainClock.advanceTimeBy(600)
        rule.waitForIdle()
        val first = viewportFrames()
        assertEquals(first.toString(), 1, first.size)
        assertFalse("the press is not automatic", first.single().contains("auto"))
        val sent = first.single()
        val w = Regex("\"width\":(\\d+),\"height\":(\\d+)").find(sent)!!.groupValues
        server("""{"t":"state","url":"https://a.test/","viewport":{"width":${w[1]},"height":${w[2]},"mobile":false,"deviceScaleFactor":1}}""")
        socket.sent.clear()
        resizeTo(300.dp)
        val later = viewportFrames()
        assertEquals(later.toString(), 1, later.size)
        assertTrue(later.single().contains("\"auto\":true"))
    }

    @Test
    fun theReadoutAndActivePresetFollowTheServer() {
        show()
        rule.onNodeWithTag(BrowserPaneTags.Readout).assertTextEquals("1024×768")
        server("""{"t":"state","url":"https://a.test/","viewport":{"width":390,"height":844,"mobile":true,"deviceScaleFactor":1}}""")
        rule.onNodeWithTag(BrowserPaneTags.Readout).assertTextEquals("390×844 · mobile")
        rule.onNodeWithTag(BrowserPaneTags.preset("Mobile")).assertIsSelected()
        rule.onNodeWithText("Live").assertExists()
        server("""{"t":"state","url":"https://a.test/","loading":true}""")
        rule.onNodeWithText("Loading…").assertExists()
    }

    @Test
    fun theStatusRowSaysWhichTabIsActiveOnlyWithSeveralTabs() {
        show()
        server("""{"t":"state","url":"https://a.test/","tabs":[{"index":1,"active":false,"url":"a","title":""},{"index":2,"active":true,"url":"b","title":""},{"index":3,"active":false,"url":"c","title":""}]}""")
        rule.onNodeWithTag(BrowserPaneTags.TabIndicator).assertTextEquals("Tab 2 of 3")
        server("""{"t":"state","url":"https://a.test/","tabs":[{"index":1,"active":true,"url":"a","title":"A"}]}""")
        rule.onNodeWithTag(BrowserPaneTags.TabIndicator).assertDoesNotExist()
        server("""{"t":"state","url":"https://a.test/"}""")
        rule.onNodeWithTag(BrowserPaneTags.TabIndicator).assertDoesNotExist()
    }

    @Test
    fun aLongErrorIsShownInFullAndWraps() {
        show()
        server("""{"t":"state","url":"https://a.test/"}""")
        val long = "The browser could not start. " + "Run the install command shown below. ".repeat(8) + "done"
        server("""{"t":"error","message":"$long"}""")
        rule.onNodeWithTag(BrowserPaneTags.StatusError).assertTextEquals(long)
        val layouts = mutableListOf<TextLayoutResult>()
        rule.onNodeWithTag(BrowserPaneTags.StatusError).fetchSemanticsNode().config
            .getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(layouts)
        val layout = layouts.single()
        assertTrue("wraps to several lines", layout.lineCount > 1)
        assertFalse("nothing is ellipsised", layout.isLineEllipsized(layout.lineCount - 1))
    }

    @Test
    fun theUrlNoticeRowShowsTheWordsAndClearsOnTheNextFrame() {
        show()
        server("""{"t":"state","url":"http://10.0.0.5:3000/","urlNotice":{"kind":"non_public","host":"10.0.0.5:3000","indirect":false}}""")
        rule.onNodeWithTag(BrowserPaneTags.UrlNotice).assertTextEquals("This page is on a private or local address (10.0.0.5:3000).")
        server("""{"t":"state","url":"http://10.0.0.5:3000/","urlNotice":{"kind":"non_public","host":"cdn.local:80","indirect":true}}""")
        rule.onNodeWithTag(BrowserPaneTags.UrlNotice).assertTextEquals("This page loaded something from a private or local address (cdn.local:80).")
        server("""{"t":"state","url":"https://a.test/"}""")
        rule.onNodeWithTag(BrowserPaneTags.UrlNotice).assertDoesNotExist()
    }

    @Test
    fun theConsoleBlockErrorFrameShowsTheNoticeAndNotTheError() {
        show()
        server("""{"t":"state","url":"https://a.test/"}""")
        server("""{"t":"error","message":"${BrowserChannel.CONSOLE_BLOCKED_MESSAGE}"}""")
        rule.onNodeWithTag(BrowserPaneTags.UrlNotice)
            .assertTextEquals("Tether's own console is not opened in this browser; a request to it was stopped.")
        rule.onNodeWithTag(BrowserPaneTags.StatusError).assertDoesNotExist()
        server("""{"t":"error","message":"navigation failed"}""")
        rule.onNodeWithTag(BrowserPaneTags.StatusError).assertTextEquals("navigation failed")
    }

    @Test
    fun aRefusedChannelShowsTheDeadState() {
        show(BrowserChannel(BrowserSocketOpener.Unavailable, "s1"))
        rule.onNodeWithText("The browser is not available.").assertExists()
        rule.onNodeWithText(BrowserSocketOpener.SIGNED_OUT).assertExists()
        rule.onNodeWithText("Connecting…").assertExists()
    }

    /** D1-30 (subagent-swimlane.tsx:21-37, chat-view.tsx:4165): the Browser chip pinned in the swimlane band toggles the pane; the composer has no key. */
    @Test @Config(qualifiers = "w1280dp-h800dp-mdpi")
    fun theSwimlaneChipTogglesThePane() {
        var open by mutableStateOf(false)
        rule.setContent {
            ComposerHost(TetherSkin.StudioDark) {
                Box {
                    SubagentSwimlane(runs = emptyList(), activeRunId = null, onSelect = {}, browserOpen = open, onToggleBrowser = { open = !open })
                }
            }
        }
        val key = rule.onNodeWithContentDescription("Open the in-console browser")
        key.assertIsOff()
        key.performClick()
        rule.waitForIdle()
        assertTrue(open)
        key.assertIsOn()
        key.performClick()
        rule.waitForIdle()
        assertEquals(false, open)
    }
}

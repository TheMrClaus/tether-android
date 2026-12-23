package com.tether.app.ui.chat

import java.util.TimeZone
import org.junit.After
import org.junit.Before
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import com.tether.app.ui.TetherViewModel
import com.tether.app.ui.prefs.UiPrefs
import com.tether.app.ui.theme.TetherSkin
import com.tether.app.ui.theme.TetherTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * ta-09ca (W20 A2): the 768-1023 band's composer in a window as short as the web's 780x360 (the web's innerHeight, a
 * like-for-like window; no height guard, 780x360 is desktop because the web is). Hosted like MidBandComposerRowsTest
 * (64 + 80 dp of spacer above the chat, so the chat's own height is 360 - 144 = 216).
 *
 * Idle: the composer is its intrinsic height and the transcript takes the 8.4 dp that is left. Approval pending: the
 * composer (233.58) does not fit in 216, the transcript gives way to 0 FIRST, and the overflow (about 17.6) falls only
 * on the composer's bottom padding, so Attach, Browser, Queue and Interrupt stay a full 44 tall, whole and inside the
 * window. The numbers are the web's less C4 (the app's well is 2 dp shorter, MidBandComposerRowsTest.c4).
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w780dp-h360dp-420dpi")
class MidBandSmallWindowTest {
    @get:Rule val rule = createComposeRule()

    // ta-mpkx: the golden draws a stamp in the JVM's zone; pinned to the zone it was recorded in.
    private val jvmZone = TimeZone.getDefault()
    @Before fun pinZone() = TimeZone.setDefault(TimeZone.getTimeZone("Europe/Madrid"))
    @After fun restoreZone() = TimeZone.setDefault(jvmZone)

    private val d get() = rule.density.density
    private fun dp(px: Float) = px / d
    private val c4 = 2.0

    private fun bounds(tag: String): Rect = rule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
    private fun boundsOfDescription(text: String): Rect = rule.onNodeWithContentDescription(text).fetchSemanticsNode().boundsInRoot
    private fun near(what: String, expected: Double, actual: Float, tolerance: Double) =
        assertEquals("$what (expected $expected, got $actual)", expected, actual.toDouble(), tolerance)


    /** ta-4vun (R2): the transcript's visible band = min(box, region + strip); region = transcript top to the composer's top, strip = the composer's top to the well's top. */
    private fun band(box: Rect, composer: Rect): Triple<Double, Double, Double> {
        val well = bounds(CHAT_COMPOSER_WELL_TAG)
        val region = dp(composer.top - box.top).toDouble()
        val strip = dp(well.top - composer.top).toDouble()
        return Triple(region, strip, minOf(dp(box.height).toDouble(), region + strip))
    }

    private val longReply = "A reply that is long enough to wrap across the whole transcript column so that its right edge is the column's. ".repeat(6)

    private fun host(folded: ChatFixtures.Folded) {
        val session = chatSession("s1", historyId = null)
        val client = ChatTestClient().also {
            it.show(session, folded)
            it.sessionControls.value = mapOf("s1" to SessionControlFixtures.claudeIdleControls.copy(sessionId = "s1"))
        }
        val vm = TetherViewModel(client)
        val prefs = UiPrefs(ApplicationProvider.getApplicationContext())
        rule.setContent {
            TetherTheme(choiceFor(TetherSkin.StudioDark)) {
                val projections by client.projections.collectAsStateWithLifecycle()
                Column(Modifier.fillMaxSize()) {
                    Spacer(Modifier.height((144 - SWIMLANE_BAND_DP).dp)) // the chat's swimlane band (D1-30) now takes SWIMLANE_BAND_DP of the chat itself
                    Box(Modifier.fillMaxSize().testTag("mid-band-chat")) {
                        ChatScreen(vm = vm, session = session, projection = projections[session.id], workspaceRoot = "/w", prefs = prefs, showWorkspaceHeader = false)
                    }
                }
            }
        }
        rule.mainClock.advanceTimeBy(SETTLE_MS)
        rule.waitForIdle()
        rule.mainClock.advanceTimeBy(SETTLE_MS)
        rule.waitForIdle()
    }

    private val idle get() = ChatFixtures.fold(*ChatFixtures.turn("t1", "Summarize the README in one line.", longReply, ChatFixtures.T_IDLE))

    @Test fun idleAt780x360TheComposerIsTheWebsAndTheTranscriptTakesTheEightDpLeft() {
        host(idle)
        near("swimlane band (44 chip + 2 x space-xs)", SWIMLANE_BAND_DP.toDouble(), dp(bounds("subrun-lane").height) + 8f, 0.5)
        val composer = bounds(CHAT_COMPOSER_TAG)
        val transcript = bounds("chat-transcript")
        near("composer height (web 207.58 less C4)", 207.58 - c4, dp(composer.height), 1.0)
        // ta-4vun (R2): the box is max(region, 64): the region is 216 - 207.58 = 8.4 plus C4, under the floor.
        near("transcript box (the 64 dp floor over the 8.4 + C4 region)", 64.0, dp(transcript.height), 1.0)
        val (region, strip, band) = band(transcript, composer)
        near("region (216 - 207.58 = 8.4, plus C4)", 8.4 + c4, region.toFloat(), 2.0) // D1-30: the swimlane band rounds to 52.19 dp, so the tolerance is 2
        near("visible band = min(box, region + strip)", minOf(64.0, region + strip), band.toFloat(), 0.01)
        near("trigger height (the 36 pill row)", 36.0, dp(bounds("session-settings-trigger").height), 0.5)
        rule.onNodeWithTag(CHAT_COMPOSER_TAG).captureRoboImage(
            "src/test/screenshots/mid-band/composer-idle-w780dp-h360dp-420dpi.png",
            roborazziOptions = RoborazziOptions(compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0f)),
        )
        println("W20-MEASURE idle w780h360: composer=${dp(composer.height)} transcript=${dp(transcript.height)} c4=$c4 d=$d")
    }

    @Test fun approvalAt780x360TheComposerIsNotShrunkAndTheKeysStayWholeInsideTheWindow() {
        host(ApprovalFixtures.write)
        val composer = bounds(CHAT_COMPOSER_TAG)
        val transcript = bounds("chat-transcript")
        near("composer keeps its intrinsic height (web 233.58 less C4)", 230.86 /* Liquid Glass: Atkinson metrics; was 228.19 on Archivo, 231.58 on Manrope */, dp(composer.height), 1.0)
        // ta-4vun (R2): the region still gives way to 0 first; the box is the 64 dp floor, over the composer's top strip.
        val (region, strip, band) = band(transcript, composer)
        assertTrue("the region gave way to 0 first: $region", region < 1.0)
        near("transcript box (the 64 dp floor)", 64.0, dp(transcript.height), 1.0)
        near("visible band = min(box, region + strip)", minOf(64.0, region + strip), band.toFloat(), 0.01)
        near("band (the strip: deck 16 + waiting line + gap; 40.76 on Atkinson, was 38.1 on Archivo)", 40.76, band.toFloat(), 2.0)
        near("trigger height", 36.0, dp(bounds("session-settings-trigger").height), 0.5)
        val footer = boundsOfDescription("Add attachment")
        near("footer row height", 44.0, dp(footer.height), 0.5)
        for ((name, r) in listOf(
            "Attach" to footer,
            "Browser" to bounds(BrowserPaneTags.Toggle),
            "Queue" to boundsOfDescription("Queue message"),
            "Interrupt" to bounds(INTERRUPT_KEY_TAG),
        )) {
            near("$name is a full 44 tall", 44.0, dp(r.height), 0.5)
            assertTrue("$name is inside the 360 dp window: bottom ${dp(r.bottom)}", dp(r.bottom) <= 360f && dp(r.right) <= 780f && r.top >= 0f)
        }
        rule.onNodeWithContentDescription("Add attachment").assertIsDisplayed()
        rule.onNodeWithContentDescription("Queue message").assertIsDisplayed()
        rule.onNodeWithTag(INTERRUPT_KEY_TAG).assertIsDisplayed()
        rule.onNodeWithTag(BrowserPaneTags.Toggle).assertIsDisplayed()
        rule.onNodeWithText("Queue").assertIsDisplayed()
        rule.onNodeWithText("Stop").assertIsDisplayed()
        println("W20-MEASURE approval w780h360: composer=${dp(composer.height)} transcript=${dp(transcript.height)} footer=${dp(footer.height)} bottomOfFooter=${dp(footer.bottom)}")
    }

    /** The floor's composer at tablet portrait: 768 x 1024 is the same two rows, 207.58 (L1 spec section 2). */
    @Test @Config(qualifiers = "w768dp-h1024dp-420dpi")
    fun idleAt768x1024TheComposerIsTheWebsTwoRows() {
        host(idle)
        val composer = bounds(CHAT_COMPOSER_TAG)
        near("composer height (web 207.58 less C4)", 207.58 - c4, dp(composer.height), 1.0)
        near("trigger height", 36.0, dp(bounds("session-settings-trigger").height), 0.5)
        val rail = bounds(TIMELINE_TAG)
        assertTrue("the timeline rail is on the right: ${dp(rail.left)}", dp(rail.right) > 768f - 2f && dp(rail.left) > 768f / 2f)
    }
}

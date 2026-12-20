package com.tether.app.ui.office

import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import com.tether.app.protocol.office.OfficeBackgroundWork
import com.tether.app.protocol.office.OfficeCard
import com.tether.app.ui.theme.LocalReducedMotion
import com.tether.app.ui.theme.TetherSkin
import com.tether.app.ui.theme.TetherTheme
import com.tether.app.ui.theme.mode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** L8b R20-R23, R25: zoom group, hits and selection, the phone popover and where it opens (office-view.tsx:794-936; office-popover.tsx). Goldens at w412dp-h915dp-420dpi. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class OfficePopoverTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val dens get() = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>().resources.displayMetrics.density
    private val ctx get() = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()

    private class Calls { val zoom = ArrayList<Int>(); val sessions = ArrayList<String>(); val marks = ArrayList<String>(); var order = ArrayList<String>() }

    private fun show(
        search: String = "view=office", cards: List<OfficeCard> = OfficeFixture.whole, calls: Calls = Calls(), outer: (() -> Unit)? = null,
    ): Calls {
        val art = OfficeFixture.art(ctx)
        val scene = OfficeSceneModel().build(OfficeFixture.input(cards, search), art.sprites.set)
        rule.setContent {
            TetherTheme(TetherSkin.Studio.mode) {
                CompositionLocalProvider(LocalReducedMotion provides true) {
                    if (outer != null) BackHandler(enabled = true, onBack = outer)
                    OfficeScreen(
                        scene.harnessLabel, scene.workspaceView, scene, art, false, {},
                        onZoom = { calls.zoom.add(it) }, onOpenSession = { calls.sessions.add(it); calls.order.add("open") }, onMarkWorkspace = { calls.marks.add(it); calls.order.add("mark") },
                    )
                }
            }
        }
        return calls
    }

    private fun bounds(tag: String): androidx.compose.ui.geometry.Rect { val n = rule.onNodeWithTag(tag).fetchSemanticsNode(); val p = n.layoutInfo.coordinates.positionOnScreen(); return androidx.compose.ui.geometry.Rect(p.x, p.y, p.x + n.size.width, p.y + n.size.height) }

    private val room = "harness:claude"
    private fun hit(id: String) = rule.onNodeWithTag(OfficeTags.hit(room, id), useUnmergedTree = true)
    private fun popoverGone() = rule.onAllNodesWithTagCount(OfficeTags.Popover)
    private fun androidx.compose.ui.test.junit4.ComposeTestRule.onAllNodesWithTagCount(tag: String) = onAllNodes(androidx.compose.ui.test.hasTestTag(tag)).fetchSemanticsNodes().size

    private fun background() = OfficeFixture.lead("c1", status = "waiting", title = "Office lead", subs = listOf(OfficeFixture.sub("s1"))).copy(
        backgroundWork = listOf(
            OfficeBackgroundWork("task", "npm run dev", OfficeFixture.NOW - 12 * 60_000.0),
            OfficeBackgroundWork("terminals", "terminals", null, 2),
            OfficeBackgroundWork("run", "Codex review", OfficeFixture.NOW - 20_000.0),
        ),
        backgroundWorkTotal = 5,
    )

    // ---- R21 hits and selection ----

    // Plant: a first tap opens the session -> red (B-5 3).
    @Test fun aFirstTapSelectsAndShowsThePopoverTheSecondOpensTheSession() {
        val calls = show()
        hit("c1:s1").performClick()
        assertEquals(0, calls.sessions.size)
        hit("c1:s1").assertIsSelected()
        assertEquals(1, popoverGone())
        hit("c1:s1").performClick()
        assertEquals(listOf("c1"), calls.sessions) // a subagent opens its parent
    }

    @Test fun aLeadOpensItsOwnIdAndAnotherHitMovesTheSelection() {
        val calls = show()
        hit("c1:s1").performClick()
        hit("c1").performClick()
        hit("c1").assertIsSelected(); hit("c1:s1").assertIsNotSelected()
        hit("c1").performClick()
        assertEquals(listOf("c1"), calls.sessions)
    }

    // Plant: a drag that starts on a hit selects -> red (css:203-211; the tap is a click, never a pointerdown).
    @Test fun aDragStartingOnAHitPansAndSelectsNothing() {
        show(search = "view=office&zoom=3")
        hit("c1:s1").performTouchInput { swipeLeft() }
        hit("c1:s1").assertIsNotSelected()
        assertEquals(0, popoverGone())
    }

    // ---- R22 popover ----

    // Plant: "Open session" does nothing -> red.
    @Test fun thePopoverCarriesTheHitsLinesAndAnOpenSessionButton() {
        val calls = show()
        hit("c1:s1").performClick()
        rule.onNodeWithTag(OfficeTags.PopoverTitle).assertTextEquals("Agent s1")
        for (l in listOf("Subagent", "claude", "Account: Claude Code")) rule.onNodeWithText(l).assertExists()
        rule.onNodeWithText("Open session").assertExists().performClick()
        assertEquals(listOf("c1"), calls.sessions)
    }

    // Plant: the "+N more" line dropped -> red (53h).
    @Test fun aLeadsPopoverListsItsBackgroundWork() {
        show(cards = listOf(background()))
        hit("c1").performClick()
        rule.onNodeWithText("Background work").assertExists()
        rule.onNodeWithText("npm run dev · Background task", substring = true).assertExists()
        rule.onNodeWithText("12m").assertExists()
        rule.onNodeWithText("2 terminals", substring = true).assertExists()
        rule.onNodeWithText("Codex review · Spawned agent", substring = true).assertExists()
        assertTrue(rule.onAllNodesWithText("<1m").fetchSemanticsNodes().size >= 2)
        rule.onNodeWithText("+2 more").assertExists()
    }

    @Test fun aSubagentsPopoverHasNoBackgroundWork() {
        show(cards = listOf(background()))
        hit("c1:s1").performClick()
        rule.onNodeWithText("Background work").assertDoesNotExist()
    }

    // Plant: OfficeScene's background map drops its `role == "lead"` filter -> a child session's popover lists background work -> red.
    @Test fun aChildSessionsPopoverHasNoBackgroundWorkEither() {
        val lead = OfficeFixture.lead("c1", subs = listOf(OfficeFixture.sub("s1")))
        val child = OfficeFixture.lead("c2", title = "Child c2").copy(
            parentSessionId = "c1", backgroundWork = listOf(OfficeBackgroundWork("task", "npm run dev", OfficeFixture.NOW - 12 * 60_000.0)), backgroundWorkTotal = 1,
        )
        show(cards = listOf(lead, child))
        hit("c2").performClick()
        rule.onNodeWithTag(OfficeTags.Popover).assertExists()
        rule.onNodeWithText("Background work").assertDoesNotExist()
    }

    // Plant: a tap outside does not close -> red (office-view.tsx:914-918).
    @Test fun aTapInTheViewportOutsideAHitClosesThePopover() {
        show()
        hit("c1:s1").performClick()
        assertEquals(1, popoverGone())
        rule.onNodeWithTag(OfficeTags.Viewport).performTouchInput { click(androidx.compose.ui.geometry.Offset(width - 4f, height - 4f)) }
        rule.waitForIdle()
        assertEquals(0, popoverGone())
        hit("c1:s1").assertIsNotSelected()
    }

    // ---- R23 placement on open ----

    // Plant: the centre of the hit replaced by its top edge -> not 8 dp under the centre -> red.
    @Test fun thePopoverOpensCentredEightDpUnderTheHitsCentre() {
        show()
        hit("c1").performClick()
        val h = bounds(OfficeTags.hit(room, "c1")); val p = OfficePopoverProbe.last!!; val w = bounds(OfficeTags.Popover).width
        assertEquals("8 dp under the centre", h.center.y + 8 * dens, p.y.toFloat(), 1.5f)
        assertEquals("centred, clamped 8 dp in", maxOf(8 * dens, h.center.x - w / 2), p.x.toFloat(), 1.5f)
    }

    // Plant: the margin 8 -> 0 in the clamp -> red.
    @Test fun thePlacementFlipsAboveNearTheBottomAndClampsEightDpIn() {
        val d = 2.0f
        val win = IntSize(800, 1600)
        val below = placePopover(IntRect(100, 100, 140, 150), win, IntSize(300, 200), d)
        assertEquals(125 + 16, below.y)
        val above = placePopover(IntRect(100, 1500, 140, 1550), win, IntSize(300, 200), d)
        assertEquals(1525 - 16 - 200, above.y)
        assertEquals("left clamp", 16, placePopover(IntRect(0, 100, 20, 150), win, IntSize(300, 200), d).x)
        assertEquals("right clamp", 800 - 300 - 16, placePopover(IntRect(780, 100, 800, 150), win, IntSize(300, 200), d).x)
    }

    // ---- Back ----

    // Plant: no BackHandler for the popover -> the first Back reaches the shell's -> red (owner ruling).
    @Test fun backClosesThePopoverFirstTheNextBackStepsTheView() {
        var outer = 0
        show(outer = { outer++ })
        hit("c1:s1").performClick()
        rule.waitForIdle()
        rule.activity.onBackPressedDispatcher.onBackPressed()
        rule.waitForIdle()
        assertEquals("the popover took the first Back", 0, outer)
        assertEquals(0, popoverGone())
        rule.activity.onBackPressedDispatcher.onBackPressed()
        rule.waitForIdle()
        assertEquals("the second Back reaches the shell", 1, outer)
    }

    // ---- R25 workspace view ----

    // Plant: the mark skipped -> red (B-9).
    @Test fun aCharacterTapInTheWorkspaceViewMarksItsRoomThenOpens() {
        val calls = show(search = "view=office&group=workspace")
        val scene = OfficeSceneModel().build(OfficeFixture.input(OfficeFixture.whole, "view=office&group=workspace"), OfficeFixture.art(ctx).sprites.set)
        val r = scene.rooms.first()
        rule.onNodeWithTag(OfficeTags.hit(r.key, "c1"), useUnmergedTree = true).performClick()
        rule.onNodeWithTag(OfficeTags.hit(r.key, "c1"), useUnmergedTree = true).performClick()
        assertEquals(listOf(r.workspaceKey), calls.marks)
        assertEquals(listOf("mark", "open"), calls.order)
        assertEquals(listOf("c1"), calls.sessions)
    }

    // ---- R20 zoom ----

    private fun zoomCalls(search: String, button: String): List<Int> {
        val calls = show(search = search)
        rule.onNodeWithTag("office-zoom-$button").performClick()
        return calls.zoom
    }

    // Plant: Fit enabled in the harness view -> red.
    @Test fun theZoomStepsOfTheWholeOffice() {
        assertEquals(listOf(3), zoomCalls("view=office", "Zoom in"))
    }
    @Test fun zoomOutFromTwoXIsOneX() { assertEquals(listOf(1), zoomCalls("view=office", "Zoom out")) }
    @Test fun fitFromTwoXIsOneXAndFromOneXTwoX() {
        assertEquals(listOf(1), zoomCalls("view=office", "Fit"))
    }
    @Test fun fitFromOneXIsTwoX() { assertEquals(listOf(2), zoomCalls("view=office&zoom=1", "Fit")) }
    @Test fun aDisabledZoomButtonDoesNothingButStaysThere() {
        assertEquals(emptyList<Int>(), zoomCalls("view=office&zoom=3", "Zoom in"))
    }
    @Test fun zoomOutIsDisabledAtOneX() {
        assertEquals(emptyList<Int>(), zoomCalls("view=office&zoom=1", "Zoom out"))
    }
    @Test fun theHarnessViewHasFitDisabledAndZoomTwoToThree() {
        assertEquals(emptyList<Int>(), zoomCalls("view=office&harness=claude", "Fit"))
        rule.onNodeWithTag("office-zoom-Fit").assertIsNotEnabled()
        rule.onNodeWithTag("office-zoom-Zoom out").assertIsNotEnabled()
        rule.onNodeWithTag("office-zoom-Zoom in").assertExists()
    }
    @Test fun fitIsPressedAtOneXOnly() {
        show(search = "view=office&zoom=1")
        rule.onNodeWithTag("office-zoom-Fit").assertIsOn()
    }
    @Test fun fitIsNotPressedAtTwoX() {
        show()
        rule.onNodeWithTag("office-zoom-Fit").assertIsOff()
    }

    // ---- chips (judge mid #2) ----

    // Plant: text padding 12 / 5 -> the chip is 30 dp high -> red (css:234-244: 20 line + 2 x 5 + 2 x 1 border = 32).
    @Test fun aSummaryChipIsThirtyTwoDpHigh() {
        show()
        val first = OfficeSceneModel().build(OfficeFixture.input(OfficeFixture.whole, "view=office"), OfficeFixture.art(ctx).sprites.set).chips.first().id
        assertEquals(32f, bounds("office-chip-$first").height / dens, 0.6f)
    }

    // ---- goldens (Linux only) ----

    private fun golden(name: String) {
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("src/test/screenshots/$name/studio-phone.png", roborazziOptions = RoborazziOptions(compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0f)))
    }

    // G3 (53d): the subagent selected + its popover.
    @Test fun goldenSelectedHitAndPopover() {
        show(); hit("c1:s1").performClick(); golden("office-popover")
    }

    // G8 (53h): the waiting lead's popover with its background work.
    @Test fun goldenPopoverBackground() {
        show(cards = listOf(background())); hit("c1").performClick(); golden("office-popover-background")
    }
}

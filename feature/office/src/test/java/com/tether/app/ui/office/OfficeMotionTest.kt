package com.tether.app.ui.office

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.pinch
import androidx.compose.ui.test.swipeRight
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import com.tether.app.protocol.office.DrawOp
import com.tether.app.protocol.office.OfficeCard
import com.tether.app.ui.theme.LocalReducedMotion
import com.tether.app.ui.theme.TetherSkin
import com.tether.app.ui.theme.TetherTheme
import com.tether.app.ui.theme.mode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * L8c: the Office's motion and gestures (R23 remainder, R27-R29, R31; office-view.tsx:262-263, 516-578, 594-606, 650-712; office-popover.tsx:70-96).
 * Time is the Compose test clock (autoAdvance off), never a wall-clock sleep. Goldens at w412dp-h915dp-420dpi.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class OfficeMotionTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val ctx get() = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
    private val dens get() = ctx.resources.displayMetrics.density
    private val art by lazy { OfficeFixture.art(ctx) }

    private class Probe { val zoom = ArrayList<Int>(); var backs = 0; val opened = ArrayList<String>() }

    private var scene by mutableStateOf<OfficeScene?>(null)
    private var shownStill = true
    private var keyboardMode = false
    private var focusManager: androidx.compose.ui.focus.FocusManager? = null

    /** [follow]: a zoom step swaps the scene for the one at that zoom (what the host does through the route). */
    private fun show(
        search: String = "view=office", cards: List<OfficeCard> = OfficeFixture.whole, still: Boolean = true, probe: Probe = Probe(), follow: Boolean = false,
        total: Int = cards.size,
    ): Probe {
        scene = OfficeSceneModel().build(OfficeFixture.input(cards, search, total = total, still = still), art.sprites.set)
        shownStill = still
        rule.setContent {
            TetherTheme(TetherSkin.Studio.mode) {
                CompositionLocalProvider(LocalReducedMotion provides still) {
                    val sc = scene
                    val fm = androidx.compose.ui.platform.LocalFocusManager.current
                    val im = androidx.compose.ui.platform.LocalInputModeManager.current
                    androidx.compose.runtime.SideEffect { focusManager = fm; if (keyboardMode) im.requestInputMode(androidx.compose.ui.input.InputMode.Keyboard) }
                    OfficeScreen(
                        sc?.harnessLabel, sc?.workspaceView ?: false, sc, art, false, { probe.backs++ }, onOpenHarness = { _, from -> probe.opened.add(from) },
                        onZoom = { z ->
                            probe.zoom.add(z)
                            if (follow) scene = OfficeSceneModel().build(OfficeFixture.input(cards, search.replace(Regex("&?zoom=\\d"), "") + "&zoom=$z", total = total, still = still), art.sprites.set)
                        },
                        still = still,
                    )
                }
            }
        }
        return probe
    }

    /** The viewport's own edges: its node is inside the scroll, so its position moves with the scroll; the root is the same width and does not. */
    private fun vpLeft() = bounds(OfficeTags.Root).left
    private fun vpRight() = vpLeft() + rule.onNodeWithTag(OfficeTags.Viewport).fetchSemanticsNode().size.width
    private fun bounds(tag: String): androidx.compose.ui.geometry.Rect { val n = rule.onNodeWithTag(tag).fetchSemanticsNode(); val p = n.layoutInfo.coordinates.positionOnScreen(); return androidx.compose.ui.geometry.Rect(p.x, p.y, p.x + n.size.width, p.y + n.size.height) }
    /** The fling after a swipe runs on the frame clock: let it finish before measuring. */
    private fun settle() { rule.mainClock.advanceTimeBy(2000); rule.waitForIdle(); repeat(10) { rule.mainClock.advanceTimeByFrame() }; rule.waitForIdle() }
    private fun pixels(tag: String): IntArray { val i = rule.onNodeWithTag(tag).captureToImage(); return IntArray(i.width * i.height).also { i.readPixels(it) } }
    private fun golden(name: String) {
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("src/test/screenshots/$name/studio-phone.png", roborazziOptions = RoborazziOptions(compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0f)))
    }

    private val tall = listOf(
        OfficeFixture.lead("c1", subs = listOf(OfficeFixture.sub("s1"))),
        OfficeFixture.lead("x1", provider = "codex"), OfficeFixture.lead("p1", provider = "pi"), OfficeFixture.lead("d1", provider = "dsh"),
    )

    // ---- R28 pinch ----

    // Plant: the base is not reset after a step -> a second move at the same distance steps again -> red (office-view.tsx:706-709).
    @Test fun pinchStepsPastOnePointTwoFiveAndNotBeforeAndResetsItsBase() {
        val t = PinchTracker()
        fun at(d: Float) = listOf(Offset(0f, 0f), Offset(d, 0f))
        t.reset(at(100f))
        assertNull(t.move(at(110f)))
        assertEquals(1, t.move(at(140f))?.first)
        assertNull("the base is now 140", t.move(at(140f)))
        assertNull(t.move(at(126f)))
        assertEquals(-1, t.move(at(98f))?.first)
        assertNull("one finger is no pinch", t.move(listOf(Offset(0f, 0f))))
        assertEquals(Offset(49f, 0f), run { t.reset(at(100f)); t.move(at(140f))!!.second.let { Offset(it.x - 21f, it.y) } })
    }

    // Plant: the pinch detector consumes the one-finger move -> the viewport does not scroll -> red (tsx:699 "never preventDefault").
    @Test fun aTwoFingerPinchOutZoomsInAndOneFingerStillPans() {
        val probe = show(search = "view=office&zoom=2", cards = tall)
        val before = bounds(OfficeTags.room("harness:claude")).left
        rule.onNodeWithTag(OfficeTags.Viewport).performTouchInput { swipeLeft() }
        settle()
        assertTrue("one finger pans", bounds(OfficeTags.room("harness:claude")).left < before - 20 * dens)
        assertTrue(probe.zoom.isEmpty())
        rule.onNodeWithTag(OfficeTags.Viewport).performTouchInput {
            pinch(Offset(centerX - 40f, centerY), Offset(centerX - 100f, centerY), Offset(centerX + 40f, centerY), Offset(centerX + 100f, centerY), durationMillis = 200)
        }
        rule.waitForIdle()
        assertEquals("a pinch past 1.25 steps in", 3, probe.zoom.firstOrNull())
    }

    // ---- R27 zoom anchor ----

    // Plant: no anchored scroll after the redraw -> the content under the centre jumps -> red (tsx:657-678, P-6).
    @Test fun aZoomStepKeepsThePointUnderTheViewportCentreOnTheSameRoom() {
        show(search = "view=office&zoom=2", cards = tall, follow = true)
        rule.onNodeWithTag(OfficeTags.Viewport).performTouchInput { swipeLeft(startX = right - 20f, endX = right - 20f - 420f) }
        settle()
        val cx = (vpLeft() + vpRight()) / 2
        val keys = listOf("harness:claude", "harness:codex", "harness:pi", "harness:dsh").filter { cx in bounds(OfficeTags.room(it)).left..bounds(OfficeTags.room(it)).right }
        assertEquals(1, keys.size)
        val b = bounds(OfficeTags.room(keys[0]))
        val fy = (cx - b.left) / b.width
        rule.onNodeWithTag("office-zoom-Zoom in").performClick()
        rule.waitForIdle()
        val a = bounds(OfficeTags.room(keys[0]))
        assertTrue("wider at 3x", a.width > b.width)
        assertEquals("the same fraction of the same room stays under the centre", fy, (cx - a.left) / a.width, 0.02f)
    }

    // G4 (judge #1): a 3x view at the ANCHORED scroll (web 53f), not at 0,0.
    @Test fun goldenThreeXAtTheAnchoredScroll() {
        show(search = "view=office&zoom=2", follow = true)
        rule.onNodeWithTag(OfficeTags.Viewport).performTouchInput { swipeLeft(startX = right - 20f, endX = right - 20f - 420f) }
        settle()
        rule.onNodeWithTag("office-zoom-Zoom in").performClick()
        rule.waitForIdle()
        golden("office-3x-anchored")
    }

    // ---- R27 first view and scope ----

    // Plant: no first-view pan -> the named room is not 8 dp inside the viewport -> red (tsx:686-698).
    @Test fun theFirstViewPansToTheWaitingRoomEightDpInside() {
        // No `from`: the first room with a waiting lead (officePanTarget); no focus follows, so nothing scrolls after the pan.
        val waiting = tall.map { if (it.sessionId == "x1") it.copy(status = "waiting", pending = listOf(com.tether.app.protocol.office.OfficeKind("approval"))) else it }
        show(search = "view=office&zoom=3", cards = waiting)
        settle()
        assertEquals(8f, (bounds(OfficeTags.room("harness:codex")).left - vpLeft()) / dens, 1.5f)
    }

    // Plant: `from` is not the target -> the named room is not brought into view -> red (tsx:686-698); the focus then keeps its plate entry in view like the browser's focus().
    @Test fun theFirstViewPansToTheFromRoomAndItsEntryIsInView() {
        show(search = "view=office&zoom=3&from=harness:codex", cards = tall)
        settle()
        val tap = bounds(OfficeTags.plateTap("harness:codex"))
        assertTrue("the entry is inside the viewport", tap.left >= vpLeft() - 1f && tap.right <= vpRight() + 1f)
    }

    // Plant: no focus request after the pan -> the plate entry is not focused -> red (tsx:697).
    @Test fun theFromRoomsPlateEntryTakesFocusAfterThePan() {
        show(search = "view=office&zoom=3&from=harness:codex", cards = tall)
        settle()
        rule.onNodeWithTag(OfficeTags.plateTap("harness:codex")).assertIsFocused()
    }

    // Plant: re-pan on every scene -> the user's scroll is lost on the next feed -> red (A4.2 "never again on a later overview update").
    @Test fun aLaterFeedNeverPansAgain() {
        show(search = "view=office&zoom=3&from=harness:codex", cards = tall)
        settle()
        val panned = bounds(OfficeTags.room("harness:codex")).left
        rule.onNodeWithTag(OfficeTags.Viewport).performTouchInput { swipeRight() }
        settle()
        val moved = bounds(OfficeTags.room("harness:codex")).left
        scene = OfficeSceneModel().build(OfficeFixture.input(tall, "view=office&zoom=3&from=harness:codex", still = true, now = OfficeFixture.NOW + 5000), art.sprites.set)
        rule.waitForIdle()
        assertNotEquals("the user scrolled", panned, moved)
        assertEquals(moved, bounds(OfficeTags.room("harness:codex")).left, 1f)
    }

    // Plant: no pan nor reset on a scope change -> the harness room stays where the whole office was scrolled -> red (V1hF9, tsx:424-432, 908).
    @Test fun aScopeChangeStartsTheNewViewAtItsFirstRoom() {
        show(search = "view=office&zoom=2&from=harness:dsh", cards = tall)
        settle()
        scene = OfficeSceneModel().build(OfficeFixture.input(tall, "view=office&group=workspace&zoom=2", still = true), art.sprites.set)
        rule.waitForIdle()
        val first = scene!!.rooms.first().key
        assertEquals(8f, (bounds(OfficeTags.room(first)).left - vpLeft()) / dens, 1.5f)
    }

    // ---- R29 motion ----

    // Plant: the loop runs under still -> the two captures differ -> red (A-5).
    @OptIn(ExperimentalTestApi::class)
    @Test fun underReducedMotionNothingMovesWithTheClock() {
        rule.mainClock.autoAdvance = false
        show(still = true)
        rule.mainClock.advanceTimeBy(100)
        val a = pixels(OfficeTags.room("harness:claude"))
        rule.mainClock.advanceTimeBy(1700)
        assertTrue(a.contentEquals(pixels(OfficeTags.room("harness:claude"))))
    }

    // Plant: the loop never starts -> the two captures are equal -> red (A-6).
    @OptIn(ExperimentalTestApi::class)
    @Test fun inMotionTheRoomIsRedrawnByTheFrameClock() {
        rule.mainClock.autoAdvance = false
        show(still = false)
        rule.mainClock.advanceTimeBy(100)
        val a = pixels(OfficeTags.room("harness:claude"))
        rule.mainClock.advanceTimeBy(1700)
        assertTrue(!a.contentEquals(pixels(OfficeTags.room("harness:claude"))))
    }

    // Plant: the scene always builds still -> no live frame -> red (R29).
    @Test fun aMovingSceneHasALiveFrameAndAStillOneNone() {
        val moving = OfficeSceneModel().build(OfficeFixture.input(OfficeFixture.whole, still = false), art.sprites.set)
        val still = OfficeSceneModel().build(OfficeFixture.input(OfficeFixture.whole, still = true), art.sprites.set)
        assertNotNull(moving.rooms.first().live)
        assertNull(still.rooms.first().live)
        val live = moving.rooms.first().live!!
        assertNotEquals(live(OfficeFixture.NOW).ops, live(OfficeFixture.NOW + 1700).ops)
    }

    /** A scene in which the claude lead has just left: it walks out until its drop time (the model remembers the earlier overview). */
    private fun leavingScene(): OfficeScene {
        val model = OfficeSceneModel()
        model.build(OfficeFixture.input(tall, still = false), art.sprites.set)
        return model.build(OfficeFixture.input(emptyList(), still = false, now = OfficeFixture.NOW + 1000), art.sprites.set)
    }

    // Plant: the live frame is built with the walk still (WalkOpts(still = true)) -> the walking lead never moves -> red (tsx:516-578).
    @Test fun aLeadWalkingOutMovesItsCharacterWithTheClock() {
        val room = leavingScene().rooms.first { it.key == "harness:claude" }
        val a = room.live!!(OfficeFixture.NOW + 1100).labelRoom.characters.map { it.offset }
        val b = room.live!!(OfficeFixture.NOW + 1900).labelRoom.characters.map { it.offset }
        assertTrue("the walker's offset moves", a.isNotEmpty() && a != b)
    }

    // Plant: the pills are placed from the scene's still labels, not the live frame -> a moved character keeps a stale pill -> checked by id and by the live room's size.
    @Test fun theLivePillsArePlacedOnTheLiveFramesRoom() {
        val moving = OfficeSceneModel().build(OfficeFixture.input(OfficeFixture.whole, still = false), art.sprites.set)
        val room = moving.rooms.first { it.key == "harness:claude" }
        val frame = room.live!!(OfficeFixture.NOW + 400)
        assertEquals(room.canvasW.toDouble(), frame.labelRoom.w, 0.01)
        assertEquals(room.pills.map { it.charId }.toSet(), placePills(frame.labelRoom, room.pills, room.scale, emptyMap()).map { it.spec.charId }.toSet())
    }

    // Plant: the drop time is handed out under still -> not null -> red (tsx:362-368 "none under still").
    @Test fun theDropTimerIsOnlyForAMovingOfficeWithALeadWalkingOut() {
        val model = OfficeSceneModel()
        model.build(OfficeFixture.input(OfficeFixture.whole, still = false), art.sprites.set)
        val gone = model.build(OfficeFixture.input(emptyList(), still = false, now = OfficeFixture.NOW + 1000), art.sprites.set)
        assertNotNull("a departed lead walks out until its drop time", gone.nextDropAt)
        val still = OfficeSceneModel().also { it.build(OfficeFixture.input(OfficeFixture.whole, still = true), art.sprites.set) }
            .build(OfficeFixture.input(emptyList(), still = true, now = OfficeFixture.NOW + 1000), art.sprites.set)
        assertNull(still.nextDropAt)
    }

    // Plant: the dim never fades (alpha stays 1 or 0) -> red (dimAlpha, 200 ms; tsx:540).
    @Test fun aRoomThatTurnedDimFadesItsOverlayOverTwoHundredMilliseconds() {
        val model = OfficeSceneModel()
        model.build(OfficeFixture.input(OfficeFixture.whole, still = false), art.sprites.set)
        val idle = OfficeFixture.whole.map { it.copy(status = "ready", statusSince = OfficeFixture.NOW + 1000, subagents = emptyList(), subagentsRunning = 0) }
        val next = model.build(OfficeFixture.input(idle, still = false, now = OfficeFixture.NOW + 1000), art.sprites.set)
        val live = next.rooms.first { it.key == "harness:claude" }.live!!
        fun alphas(t: Double) = live(t).ops.filterIsInstance<DrawOp.GlobalAlpha>().map { it.value }.toSet()
        val early = alphas(OfficeFixture.NOW + 1000)
        val late = alphas(OfficeFixture.NOW + 1400)
        assertNotEquals("the overlay's alpha ramps", early, late)
    }

    // ---- R23 popover follows ----

    private fun hit(id: String) = rule.onNodeWithTag(OfficeTags.hit("harness:claude", id), useUnmergedTree = true)
    private fun popoverCount() = rule.onAllNodes(androidx.compose.ui.test.hasTestTag(OfficeTags.Popover)).fetchSemanticsNodes().size

    // Plant: the position provider caches its first answer -> the popover stays while the hit scrolls -> red (office-popover.tsx:70-96).
    @Test fun anOpenPopoverIsReplacedWhenTheViewportScrolls() {
        show(search = "view=office&zoom=2", cards = tall)
        hit("c1").performClick()
        rule.waitForIdle()
        val first = OfficePopoverProbe.anchor
        assertNotNull(first)
        rule.onNodeWithTag(OfficeTags.Viewport).performTouchInput { swipeLeft(startX = centerX, endX = centerX - 90f, durationMillis = 100) }
        settle()
        assertEquals("the hit is still in view, so the popover stays", 1, popoverCount())
        assertNotEquals("re-placed under the hit's new position", first, OfficePopoverProbe.anchor)
    }

    // Plant: no close when the hit leaves the visible area -> the popover floats over other UI -> red (popoverFollow "close").
    @Test fun anOpenPopoverClosesWhenItsHitLeavesTheVisibleArea() {
        show(search = "view=office&zoom=2", cards = tall)
        hit("c1").performClick()
        rule.waitForIdle()
        assertEquals(1, popoverCount())
        repeat(3) { rule.onNodeWithTag(OfficeTags.Viewport).performTouchInput { swipeLeft() }; settle() }
        assertEquals(0, popoverCount())
    }

    // ---- L8c R3 ----

    // Plant: re-add `.focusable()` AND drop the focusProperties{canFocus=false} on the clickable (two focus nodes in one plate) -> the next Tab stays in the plate -> red.
    // Web: one <a data-entry> = one tab stop (office-view.tsx:741-756).
    @Test fun aPlateEntryIsOneKeyboardTabStop() {
        keyboardMode = true
        val probe = show(search = "view=office&zoom=3&from=harness:codex", cards = tall)
        settle()
        rule.onNodeWithTag(OfficeTags.plateTap("harness:codex")).assertIsFocused()
        rule.runOnIdle { focusManager!!.moveFocus(androidx.compose.ui.focus.FocusDirection.Next) }
        rule.waitForIdle()
        // Enter acts on whatever holds the focus now: a second stop inside the codex plate would open codex again.
        rule.onNodeWithTag(OfficeTags.Root).performKeyInput { pressKey(Key.Enter) }
        rule.waitForIdle()
        assertTrue("the next Tab left the codex plate: ${probe.opened}", probe.opened.none { it == "harness:codex" })
    }

    // Web: the plate is one <a href>, which activates on Enter (no keydown handler, so Space does not: office-view.tsx:741-756). Android adds NumPadEnter and D-pad centre (the keyboard/TV Enter keys).
    // Plant: remove the onKeyEvent above the focusable (R3 chain) -> the key never reaches the clickable -> all three red.
    private fun keyOpens(key: Key, expected: List<String>) {
        keyboardMode = true
        val probe = show(search = "view=office&zoom=3&from=harness:codex", cards = tall)
        settle()
        rule.onNodeWithTag(OfficeTags.plateTap("harness:codex")).assertIsFocused()
        rule.onNodeWithTag(OfficeTags.Root).performKeyInput { pressKey(key) }
        rule.waitForIdle()
        assertEquals("keys opened: ${probe.opened}", expected, probe.opened.toList())
    }
    @Test fun enterOnTheFocusedPlateOpensTheRoom() = keyOpens(Key.Enter, listOf("harness:codex"))
    @Test fun numPadEnterOnTheFocusedPlateOpensTheRoom() = keyOpens(Key.NumPadEnter, listOf("harness:codex"))
    @Test fun dpadCentreOnTheFocusedPlateOpensTheRoom() = keyOpens(Key.DirectionCenter, listOf("harness:codex"))
    // Web: Space on a link opens nothing (scrolls). Plant: drop the Spacebar -> true branch and make Space open -> red.
    @Test fun spaceOnTheFocusedPlateOpensNothingLikeALink() = keyOpens(Key.Spacebar, emptyList())

    // Web order inside a room: the plate (the link) first, then the stage buttons (office-view.tsx:776-800). Plant: compose the tap Box after the Column -> Next from the plate leaves the room -> red.
    @Test fun insideARoomTabReachesThePlateBeforeTheCharacters() {
        keyboardMode = true
        show(search = "view=office&zoom=3&from=harness:pi", cards = tall)
        settle()
        rule.onNodeWithTag(OfficeTags.plateTap("harness:pi")).assertIsFocused()
        rule.runOnIdle { focusManager!!.moveFocus(androidx.compose.ui.focus.FocusDirection.Next) }
        rule.waitForIdle()
        rule.onNodeWithTag(OfficeTags.hit("harness:pi", "p1"), useUnmergedTree = true).assertIsFocused()
    }

    // Plant: no ring/label when focused -> red (office.module.css:97-117 .plateLink:focus-visible, .entryLabel).
    @Test fun aFocusedPlateEntryShowsTheVioletRingAndTheEntryLabel() {
        show(search = "view=office&zoom=3&from=harness:codex", cards = tall)
        settle()
        rule.onNodeWithTag(OfficeTags.PlateRing).assertExists()
        rule.onNodeWithTag(OfficeTags.EntryLabel).assertExists()
        val label = rule.onNodeWithTag(OfficeTags.EntryLabel).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }
        assertTrue("the entry label: $label", label != null && label.endsWith(" office \u203a"))
        golden("office-plate-focus")
    }

    @Test fun anUnfocusedPlateShowsNoRing() {
        show(search = "view=office&zoom=3", cards = tall)
        settle()
        rule.onAllNodes(androidx.compose.ui.test.hasTestTag(OfficeTags.PlateRing)).assertCountEquals(0)
    }

    // Plant: OfficeLiveLayer places the pills from the still room -> the walking-in subagent's pill does not move -> red (office-view.tsx:516-578 frame loop).
    @OptIn(ExperimentalTestApi::class)
    @Test fun aWalkingInSubagentsPillFollowsTheLiveFrame() {
        rule.mainClock.autoAdvance = false
        val fresh = com.tether.app.protocol.office.OfficeCardSubagent("s9", "spawned", "Agent s9", "running", "working", "claude", OfficeFixture.NOW - 300.0)
        val cards = listOf(OfficeFixture.lead("c1", subs = listOf(fresh)))
        scene = OfficeSceneModel().build(OfficeFixture.input(cards, search = "view=office&zoom=2", still = false), art.sprites.set)
        rule.setContent {
            TetherTheme(TetherSkin.Studio.mode) {
                CompositionLocalProvider(LocalReducedMotion provides false) {
                    val sc = scene
                    OfficeScreen(sc?.harnessLabel, sc?.workspaceView ?: false, sc, art, false, {}, still = false)
                }
            }
        }
        fun pos() = rule.onNodeWithTag(OfficeTags.pill("harness:claude", "c1:s9"), useUnmergedTree = true).fetchSemanticsNode().layoutInfo.coordinates.positionOnScreen()
        rule.mainClock.advanceTimeBy(50)
        val a = pos()
        rule.mainClock.advanceTimeBy(1500)
        val b = pos()
        assertNotEquals("the pill moved with the character", a, b)
    }

    // ---- R31 Esc ----

    // Plant: Esc goes back even with a popover open -> red (officeEscape; tsx:594-606).
    @Test fun escClosesAnOpenPopoverFirstAndGoesBackInAHarnessViewOnly() {
        val probe = show(search = "view=office&harness=claude&zoom=2", cards = OfficeFixture.whole)
        hit("c1").performClick()
        rule.waitForIdle()
        assertEquals(1, popoverCount())
        rule.onNodeWithTag(OfficeTags.Root).performKeyInput { pressKey(Key.Escape) }
        rule.waitForIdle()
        assertEquals(0, popoverCount())
        assertEquals("closed the popover only", 0, probe.backs)
        rule.onNodeWithTag(OfficeTags.Root).performKeyInput { pressKey(Key.Escape) }
        rule.waitForIdle()
        assertEquals("no popover: back", 1, probe.backs)
    }

    // Plant: Esc goes back from the whole office -> red.
    @Test fun escDoesNothingInTheWholeOffice() {
        val probe = show()
        rule.onNodeWithTag(OfficeTags.Root).performKeyInput { pressKey(Key.Escape) }
        rule.waitForIdle()
        assertEquals(0, probe.backs)
    }

    // ---- L8b leftovers: states with goldens ----

    @Test fun goldenNotAllSessionsAreShown() {
        show(total = 300)
        rule.waitForIdle()
        golden("office-not-all-shown")
    }
}

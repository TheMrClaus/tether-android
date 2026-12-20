package com.tether.app.ui.office

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.layout.size
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.test.click
import androidx.compose.ui.semantics.getOrNull
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import com.tether.app.ui.theme.LocalReducedMotion
import com.tether.app.ui.theme.TetherSkin
import com.tether.app.ui.theme.TetherTheme
import com.tether.app.ui.theme.mode
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** L8b R11/R24/R26: the Office page, its title row and the loading note (office-view.tsx:835-854; office.module.css:4-29, 120-134). Goldens at w412dp-h915dp-420dpi (judge #3). */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class OfficeScreenTest {
    @get:Rule val rule = createComposeRule()

    private fun show(
        harness: String? = null, workspaceView: Boolean = false, loading: Boolean = true, onBack: () -> Unit = {}, skin: TetherSkin = TetherSkin.Studio,
        search: String = "view=office", cards: List<com.tether.app.protocol.office.OfficeCard> = OfficeFixture.whole, artFailed: Boolean = false,
        onOpenHarness: (String, String) -> Unit = { _, _ -> }, onOpenWorkspaces: (String) -> Unit = {}, total: Int = cards.size, pinned: List<String> = emptyList(),
    ) {
        val ctx = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val art = if (loading) null else OfficeFixture.art(ctx)
        val scene = if (loading) null else OfficeSceneModel().build(OfficeFixture.input(cards, search, skin, total, pinned), art!!.sprites.set)
        rule.setContent {
            TetherTheme(skin.mode) { CompositionLocalProvider(LocalReducedMotion provides true) { OfficeScreen(scene?.harnessLabel ?: harness, workspaceView, scene, art, artFailed, onBack, onOpenHarness, onOpenWorkspaces) } }
        }
    }

    private fun golden(name: String) {
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("src/test/screenshots/$name/studio-phone.png", roborazziOptions = RoborazziOptions(compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0f)))
    }

    private val dens get() = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>().resources.displayMetrics.density

    private fun bounds(tag: String): androidx.compose.ui.geometry.Rect { val n = rule.onNodeWithTag(tag).fetchSemanticsNode(); val p = n.positionInRoot; return androidx.compose.ui.geometry.Rect(p.x, p.y, p.x + n.size.width, p.y + n.size.height) }

    @Test fun goldenArtFailed() { show(artFailed = true); golden("office-art-failed") }

    @Test fun theArtFailedNoteReplacesTheLoadingNote() {
        show(artFailed = true)
        rule.onNodeWithTag(OfficeTags.ArtFailed).assertIsDisplayed()
        rule.onNodeWithTag(OfficeTags.Loading).assertDoesNotExist()
    }

    // Plant: the cards are not told apart per scale -> a room card is not canvas*scale+2 wide (R15/R16).
    private fun cardWidthAt(zoom: Int) {
        show(loading = false, search = "view=office&zoom=$zoom")
        val w = bounds(OfficeTags.room("harness:claude")).width / dens
        org.junit.Assert.assertEquals("zoom $zoom", (8 * 16 * zoom + 2).toFloat(), w, 0.7f)
    }
    @Test fun theRoomCardIsTheCanvasTimesTheScalePlusTwoWideAtOneX() = cardWidthAt(1)
    @Test fun theRoomCardIsTheCanvasTimesTheScalePlusTwoWideAtTwoX() = cardWidthAt(2)
    @Test fun theRoomCardIsTheCanvasTimesTheScalePlusTwoWideAtThreeX() = cardWidthAt(3)
    // Plant: no onOpenHarness call -> red (B-3).
    @Test fun aPlateTapOpensTheHarnessOfficeFromThatRoom() {
        var got: Pair<String, String>? = null
        show(loading = false, onOpenHarness = { h, f -> got = h to f })
        rule.onNodeWithContentDescription("Open the Claude Code office (1 account)").performClick()
        assertEquals("harness:claude", got?.second)
        org.junit.Assert.assertTrue(got!!.first.contains("harness=claude"))
    }

    @Test fun theWorkspacesEntryOpensTheWorkspaceViewAndItsChipLineIsAsTallAsIt() {
        var href: String? = null
        show(loading = false, onOpenWorkspaces = { href = it })
        val entry = rule.onNodeWithTag(OfficeTags.WorkspacesEntry)
        entry.performClick()
        org.junit.Assert.assertTrue(href!!.contains("group=workspace"))
        val e = bounds(OfficeTags.WorkspacesEntry)
        assertEquals(44f, e.height / dens, 0.6f)
    }

    // Plant: the strip tap does not pan -> red (B-5).
    @Test fun aStripTapPansTheViewportToThatRoom() {
        // At 3x the five rooms sit side by side (fitGrid), so the pan is sideways: the tapped room ends 8 dp inside the viewport's left edge (office-view.ts:740).
        show(loading = false, search = "view=office&zoom=3")
        val vp = bounds(OfficeTags.Viewport)
        org.junit.Assert.assertTrue("starts off the room", bounds(OfficeTags.room("harness:codex")).left - vp.left > 100 * dens)
        rule.onNodeWithTag(OfficeTags.stripItem("harness:codex")).performClick()
        rule.waitForIdle()
        assertEquals(8f, (bounds(OfficeTags.room("harness:codex")).left - vp.left) / dens, 1f)
    }

    // Plant: the chips do not stretch to the line's tallest -> the chip is 30 high -> red (judge #5, css:226-233, 772-786).
    @Test fun aChipOnTheWorkspacesEntrysLineIsAsTallAsItWithItsTextAtTheTop() {
        val ctx = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val last = OfficeFixture.scene(ctx).chips.last().id
        show(loading = false)
        val chip = bounds("office-chip-$last"); val entry = bounds(OfficeTags.WorkspacesEntry)
        assertEquals("same line", entry.top, chip.top, 1f)
        assertEquals(44f, chip.height / dens, 0.7f)
        val text = rule.onNodeWithTag("office-chip-text-$last", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertEquals("text at the top", chip.top, text.top, 1f)
        org.junit.Assert.assertTrue("text is not stretched", text.height < chip.height - 8 * dens)
    }

    // Plant: the entry gets the chip fill -> its centre-left pixel differs from the page -> red (judge #5, css:772-786).
    @Test fun theWorkspacesEntryHasNoFill() {
        show(loading = false)
        val e = bounds(OfficeTags.WorkspacesEntry)
        val img = rule.onNodeWithTag(OfficeTags.WorkspacesEntry).captureToImage()
        val root = rule.onRoot().captureToImage()
        val buf = IntArray(img.width * img.height); img.readPixels(buf)
        val rbuf = IntArray(root.width * root.height); root.readPixels(rbuf)
        val inside = buf[(img.height / 2) * img.width + (4 * dens).toInt()]
        val page = rbuf[(e.top - 3 * dens).toInt() * root.width + (e.left + 4 * dens).toInt()]
        assertEquals("entry fill = page", page, inside)
    }

    // Plant: the tap area is only the plate -> a tap 6 dp under it does nothing -> red; the area ends 12 dp under the plate (css:638-646).
    @Test fun theTapAreaOfAPlateGrowsTwelveDpOverTheStageTop() {
        var got = 0
        show(loading = false, onOpenHarness = { _, _ -> got++ })
        val card = bounds(OfficeTags.room("harness:claude")); val plate = bounds(OfficeTags.plate("harness:claude"))
        val x = (card.width / 2)
        rule.onNodeWithTag(OfficeTags.room("harness:claude")).performTouchInput { click(androidx.compose.ui.geometry.Offset(x, plate.bottom - card.top + 6 * dens)) }
        assertEquals(1, got)
        rule.onNodeWithTag(OfficeTags.room("harness:claude")).performTouchInput { click(androidx.compose.ui.geometry.Offset(x, plate.bottom - card.top + 20 * dens)) }
        assertEquals(1, got)
    }

    // Plant: one column whatever the width -> the second room sits under the first at 1x -> red (R15, fitGrid).
    @Test fun atOneXTwoRoomsShareARowOfTheGrid() {
        show(loading = false, search = "view=office&zoom=1")
        assertEquals(bounds(OfficeTags.room("harness:claude")).top, bounds(OfficeTags.room("harness:codex")).top, 1f)
    }

    // Plant: no chevron on the phone link plate -> red (R16, css:627-636).
    @Test fun everyWholeOfficePlateHasTheChevronAndAPlainPlateHasNone() {
        show(loading = false)
        rule.onAllNodesWithText("›", useUnmergedTree = true).assertCountEquals(5)
    }
    @Test fun theHarnessViewPlateHasNoChevron() {
        show(loading = false, search = "view=office&harness=claude")
        rule.onAllNodesWithText("›", useUnmergedTree = true).assertCountEquals(0)
    }

    // Plant: no -2 dp margin on the mark -> the name sits 18 dp from it -> red (css:74-82).
    @Test fun theMarkSitsSixDpFromTheName() {
        show(loading = false)
        fun first(prefix: String) = rule.onAllNodes(androidx.compose.ui.test.SemanticsMatcher("tag $prefix") { it.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.TestTag)?.startsWith(prefix) == true }, useUnmergedTree = true)[0].fetchSemanticsNode().boundsInRoot
        val mark = first("office-mark-"); val name = first("office-plate-name-")
        assertEquals(16f, (name.left - mark.left) / dens, 0.7f)
    }

    // Plant: drop the 1x wrap -> the state sits beside the name -> red (V1hF14).
    @Test fun atOneXTheStateWrapsUnderTheName() {
        show(loading = false, search = "view=office&zoom=1")
        val plate = bounds(OfficeTags.plate("harness:claude"))
        val state = rule.onNode(androidx.compose.ui.test.hasTestTag("office-plate-state-harness:claude"), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        org.junit.Assert.assertTrue(state.top > plate.top + 20 * dens)
    }

    @Test fun theFootAndItsFullNameAreThere() {
        show(loading = false, cards = listOf(OfficeFixture.lead("old", status = "ready", agoMs = 13 * 3_600_000.0)))
        rule.onNodeWithContentDescription("+1 lead idle >12 h not drawn").assertIsDisplayed()
    }

    // Plant: FillRect ignores the alpha op -> red (R17).
    @Test fun theCanvasPainterDrawsFillsWithTheirAlpha() {
        val ctx = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val art = OfficeFixture.art(ctx)
        val ops = listOf(
            com.tether.app.protocol.office.DrawOp.FillRect(0, 0, 2, 2, "#ff0000"),
            com.tether.app.protocol.office.DrawOp.GlobalAlpha(0.5),
            com.tether.app.protocol.office.DrawOp.FillRect(2, 0, 2, 2, "#0000ff"),
        )
        rule.setContent { androidx.compose.foundation.Canvas(androidx.compose.ui.Modifier.testTag("c").size(4.dp, 2.dp)) { paintOps(ops, art, density) } }
        val img = rule.onNodeWithTag("c").captureToImage()
        val buf = IntArray(img.width * img.height); img.readPixels(buf)
        val red = buf[0]; val blue = buf[img.width - 1]
        assertEquals(0xFFFF0000.toInt(), red)
        org.junit.Assert.assertTrue("half blue: ${blue.toUInt().toString(16)}", ((blue shr 16) and 0xFF) in 100..160 && (blue and 0xFF) > 200)
    }

    @Test fun goldenWholeOffice() { show(loading = false); golden("office-whole") }
    @Test fun goldenOneX() { show(loading = false, search = "view=office&zoom=1"); golden("office-1x") }
    @Test fun goldenHarnessOffice() { show(loading = false, search = "view=office&harness=claude"); golden("office-harness") }
    @Test fun goldenEmpty() { show(loading = false, cards = emptyList()); golden("office-empty") }
    @Test fun goldenFootSeed() { show(loading = false, cards = listOf(OfficeFixture.lead("old", status = "ready", agoMs = 13 * 3_600_000.0))); golden("office-foot") }
    @Test fun goldenWaiting() { show(loading = false, cards = listOf(OfficeFixture.lead("w1", "codex", "waiting", "Needs a hand"))); golden("office-waiting") }
    @Test fun goldenDark() { show(loading = false, skin = TetherSkin.StudioDark); rule.waitForIdle(); rule.onRoot().captureRoboImage("src/test/screenshots/office-dark/studio-dark-phone.png", roborazziOptions = RoborazziOptions(compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0f))) }
    @Test fun goldenWorkspaces() { show(loading = false, workspaceView = true, search = "view=office&group=workspace", pinned = listOf("/work/pinned")); golden("office-workspaces") }

    @Test fun theWholeOfficeShowsTheTitleAndTheLoadingNoteAndNoBackPill() {
        show()
        rule.onNodeWithTag(OfficeTags.Title).assertIsDisplayed()
        rule.onNodeWithTag(OfficeTags.Loading).assertIsDisplayed()
        rule.onNodeWithTag(OfficeTags.BackPill).assertDoesNotExist()
    }

    // Plant: draw the note always -> red.
    @Test fun theNoteIsGoneOnceTheDataIsThere() {
        show(loading = false)
        rule.onNodeWithTag(OfficeTags.Loading).assertDoesNotExist()
    }

    // Plant: the pill does not call back -> red (B-3).
    @Test fun theHarnessOfficeHasTheBackPillAndItGoesBack() {
        var back = 0
        show(harness = "Claude", onBack = { back++ })
        rule.onNodeWithTag(OfficeTags.BackPill).assertIsDisplayed().performClick()
        assertEquals(1, back)
    }

    @Test fun theWorkspaceViewHasTheBackPill() {
        show(workspaceView = true)
        rule.onNodeWithTag(OfficeTags.BackPill).assertIsDisplayed()
    }

    @Test fun goldenLoading() {
        show()
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("src/test/screenshots/office-loading/studio-phone.png", roborazziOptions = RoborazziOptions(compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0f)))
    }

    @Test fun goldenHarnessHeader() {
        show(harness = "Claude")
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("src/test/screenshots/office-harness-header/studio-phone.png", roborazziOptions = RoborazziOptions(compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0f)))
    }
}

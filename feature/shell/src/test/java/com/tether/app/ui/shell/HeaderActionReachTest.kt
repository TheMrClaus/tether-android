package com.tether.app.ui.shell

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.text.TextLayoutResult
import com.tether.app.client.LabelText
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.tether.app.protocol.model.AgentSession
import com.tether.app.ui.theme.TetherSkin
import com.tether.app.ui.theme.TetherTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * ta-7njx (W23, L4 ruling Rev 2 + B1-B3): at a text scale above 1.0 the expanded header keeps every web action reachable
 * and End session whole in the window, by the ruled ladder (S1 Telemetry drops its word, S2 Pin moves into the "Session
 * links" menu; ta-p6q7: End session is that menu's last row, so the ladder ends at S2); at 1.0 REACH never yields (W9-H0: the identity floor does, see HeaderFontScale1RailTest). The shell's way: a 272 rail
 * then the header (Studio's 28 dp side padding), the menu a [SessionLinksPopover] under the same [HeaderFit]. dp = px.
 */
private class ReachHost(
    val session: AgentSession,
    val width: Int,
    val rail: Float,
    val expanded: Boolean = true,
    val withBadge: Boolean = false,
) {
    val events = mutableListOf<String>()
    val fit = HeaderFit()

    @Composable
    fun Content(tag: String, withMenu: Boolean) {
        var linksOpen by remember { mutableStateOf(false) }
        val actions = WorkspaceHeaderActions(
            onRename = { events += "rename" },
            onEndSession = { events += "end" },
            onTogglePinned = { events += "pin" },
            onCopyPath = {},
            onCopyTetherId = {},
        )
        Box(Modifier.requiredSize(width.dp, BoxHeight.dp).testTag(tag)) {
            Row {
                Spacer(Modifier.width(rail.dp))
                Box(Modifier.width((width - rail).dp)) {
                    WorkspaceHeader(
                        session = session,
                        telemetryOpen = false,
                        linksOpen = linksOpen,
                        onToggleTelemetry = { events += "telemetry" },
                        onToggleLinks = { events += "links"; linksOpen = !linksOpen },
                        actions = actions,
                        gauge = expandedSlots().gauge,
                        expanded = expanded,
                        gaugeIsHandle = true,
                        dial = if (expanded) expandedSlots().dial else null,
                        fit = fit,
                        badge = if (withBadge) ({ Text("DeepSeek peak", modifier = Modifier.testTag("badge")) }) else null,
                    )
                }
            }
            if (withMenu && linksOpen) {
                SessionLinksPopover(
                    session = session,
                    workspaceRoot = null,
                    copiedPath = false,
                    copiedTetherId = false,
                    actions = actions,
                    onDismiss = { linksOpen = false },
                    expanded = expanded,
                    pinInMenu = fit.pinInMenu,
                )
            }
        }
    }

    companion object {
        /** Each header sits in its own box of this height. */
        const val BoxHeight = 520
    }
}

private val gaugeMatcher = SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Not pressed")

/** The harness header's node for [tag], or the reference's ([reference]). */
@OptIn(ExperimentalTestApi::class)
private fun ComposeContentTestRule.nodes(tag: String, reference: Boolean = false) =
    onAllNodesWithTag(tag).fetchSemanticsNodes().filter { inReference(it) == reference }

/** Whether the node sits under the reference header's box (by its test tag, not by position). */
private fun inReference(node: SemanticsNode): Boolean {
    var n: SemanticsNode? = node
    while (n != null) {
        if (n.config.getOrNull(SemanticsProperties.TestTag) == "reference") return true
        n = n.parent
    }
    return false
}

@OptIn(ExperimentalTestApi::class)
private fun ComposeContentTestRule.boundsOf(tag: String, reference: Boolean = false): Rect = nodes(tag, reference).first().boundsInRoot

@OptIn(ExperimentalTestApi::class)
private fun ComposeContentTestRule.count(tag: String): Int = nodes(tag).size

private fun ComposeContentTestRule.tapCentre(r: Rect) {
    onRoot().performTouchInput { click(Offset((r.left + r.right) / 2f, (r.top + r.bottom) / 2f)) }
    waitForIdle()
}

@OptIn(ExperimentalTestApi::class)
private fun ComposeContentTestRule.hasWord(text: String): Boolean =
    onAllNodesWithText(text).fetchSemanticsNodes().any { !inReference(it) }

private fun SemanticsNode.contentDescription(): String? = config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString(", ")

private fun ComposeContentTestRule.mount(fontScale: Float, session: AgentSession, vararg hosts: ReachHost) {
    setContent {
        TetherTheme(choiceFor(TetherSkin.StudioDark)) {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                LiveUnlessProvided(session) {
                    Column(Modifier.requiredSize(1400.dp, (2 * ReachHost.BoxHeight).dp)) {
                        hosts.forEachIndexed { i, h -> h.Content(if (i == 0) "harness" else "reference", withMenu = i == 0) }
                    }
                }
            }
        }
    }
    waitForIdle()
}

/** The reference cluster's left edge: its leftmost key, the gauge (the web's order is gauge, dial, Pin, links: workspace-header.tsx:160-171). */
private fun ComposeContentTestRule.clusterLeftReference(): Float =
    onAllNodes(gaugeMatcher).fetchSemanticsNodes().first { inReference(it) }.boundsInRoot.left

/** The cluster's right edge: the "Session links" key, the cluster's last key as on the web (workspace-header.tsx:168-171). */
private fun ComposeContentTestRule.clusterRight(reference: Boolean = false): Float =
    nodes(ShellTags.LinksKey, reference).maxOf { it.boundsInRoot.right }

private fun ComposeContentTestRule.clusterLeft(): Float =
    onAllNodes(gaugeMatcher).fetchSemanticsNodes().first { !inReference(it) }.boundsInRoot.left

/**
 * W8-AND: the pill is laid out whole (the width the reference host gives it: 1280 wide with the 272 rail, a host with no
 * pressure on the pill; the caller must not mount a same-host reference) and clear of the cluster by space-lg.
 */
private fun ComposeContentTestRule.assertPillWholeAndClear(cell: String, expectDialOff: Boolean? = null) {
    val pill = boundsOf(ShellTags.StatusPill)
    val ref = boundsOf(ShellTags.StatusPill, reference = true)
    assertEquals("$cell: the pill's full text is laid out (its width is the reference's)", ref.width, pill.width, 0.5f)
    val cluster = Rect(clusterLeft(), -1e6f, 1e6f, 1e6f)
    assertTrue("$cell: pill $pill does not intersect the cluster $cluster", pill.right <= cluster.left + 0.5f)
    assertTrue("$cell: pill.right + 16 <= cluster.left (${pill.right} / ${cluster.left})", pill.right + 16f <= cluster.left + 0.5f)
    if (expectDialOff != null) assertEquals("$cell: dial off the bar", expectDialOff, count(ShellTags.Dial) == 0)
}

/** What the header kept on the bar, read from the semantics tree (never from [HeaderFit]). */
private class Observed(val teleWord: Boolean, val pinOnBar: Boolean) {
    override fun toString() = "tele=$teleWord pin=$pinOnBar"
}

private fun ComposeContentTestRule.observe() = Observed(
    teleWord = hasWord(CTX_WORD),
    pinOnBar = count(ShellTags.PinKey) > 0,
)

@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w1400dp-h900dp-mdpi")
@OptIn(ExperimentalTestApi::class)
class HeaderActionReachTest(
    private val w: Int,
    private val fontScale: Float,
    private val status: String,
) {
    @get:Rule val rule = createComposeRule()

    private val session: AgentSession = ExpandedFixtures.idle.copy(name = "Approval fixture", status = status)
    private val host = ReachHost(session, w, 272f)
    private val reference = ReachHost(session, 1280, 272f)

    private fun show() = rule.mount(fontScale, session, host, reference)

    @Test fun theClusterIsWholeInTheWindowAndEndSessionIsTheMenusLastRow() {
        show()
        val right = rule.clusterRight()
        val limit = if (fontScale > 1.0f) w - 8f else w.toFloat()
        assertTrue("the cluster is whole in [0, $limit]: $right", right <= limit + 0.5f)
        assertEquals("ta-p6q7: no End session key on the bar", 0, rule.count(ShellTags.EndSessionKey))
        rule.tapCentre(rule.boundsOf(ShellTags.LinksKey))
        assertEquals("the menu carries the one End session row", 1, rule.count(ShellTags.EndSessionKey))
        val touch = rule.nodes(ShellTags.EndSessionKey).first().touchBoundsInRoot
        assertTrue("touch target >= 44 high: ${touch.height}", touch.height >= 43.5f)
        rule.tapCentre(rule.boundsOf(ShellTags.EndSessionKey))
        assertEquals("a tap on the row's centre ends the session once", listOf("links", "end"), host.events.toList())
    }

    @Test fun everyWebHeaderActionIsReachable() {
        show()
        // The names stay at every step.
        assertEquals("Session links", rule.nodes(ShellTags.LinksKey).first().contentDescription())
        // Telemetry: the gauge is the handle, with or without its word.
        val gauge = rule.onAllNodes(gaugeMatcher).fetchSemanticsNodes().first { !inReference(it) }
        rule.tapCentre(gauge.boundsInRoot)
        // The pencil: its visible strip (the dial's plate covers the rest where they overlap); the whole key when the dial is off.
        val key = rule.boundsOf(ShellTags.RenameKey)
        val strip = minOf(rule.clusterLeft() - key.left, key.width)
        assertTrue("pencil strip $strip >= 9.5", strip >= 9.5f)
        rule.onRoot().performTouchInput { click(Offset(key.left + strip / 2f, (key.top + key.bottom) / 2f)) }
        rule.waitForIdle()
        // Pin: exactly one of the bar key and the menu row.
        val onBar = rule.count(ShellTags.PinKey)
        assertTrue("at most one bar Pin: $onBar", onBar <= 1)
        if (onBar == 1) rule.tapCentre(rule.boundsOf(ShellTags.PinKey))
        rule.tapCentre(rule.boundsOf(ShellTags.LinksKey))
        // The menu row's own tag is cleared by its clearAndSetSemantics (as on the phone): it is found by its name.
        val rowName = if (session.pinned) "Unpin session" else "Pin session"
        val menuRows = rule.onAllNodesWithContentDescription(rowName).fetchSemanticsNodes().filter { !inReference(it) }
        assertEquals("exactly one Pin (bar xor menu row) with the menu open", 1, rule.count(ShellTags.PinKey) + menuRows.size)
        if (onBar == 0) {
            assertEquals("the menu row is the one Pin", 1, menuRows.size)
            rule.tapCentre(menuRows.first().boundsInRoot)
        }
        val expected = if (onBar == 1) listOf("telemetry", "rename", "pin", "links") else listOf("telemetry", "rename", "links", "pin")
        assertEquals("telemetry, rename, Pin and the menu each reached their callback", expected, host.events.toList())
    }

    @Test fun yieldsInTheWebsOrderAndOnlyWhenNeeded() {
        show()
        val o = rule.observe()
        // Monotonic: Pin in the menu implies Telemetry wordless.
        if (!o.pinOnBar) assertTrue("Pin off the bar implies Telemetry wordless ($o)", !o.teleWord)
        if (fontScale <= 1.0f) {
            // W9-H0: reach stays inert at 1.0, the identity half runs (hard-coded per cell from the W9-HA print, 272 rail).
            val (want, wantDial) = STATES_1_0.getValue("$w/272.0f/$status")
            val cell = "w$w x1.0 $status"
            assertEquals("$cell: step (words: $o)", want, when {
                o.teleWord -> 0
                o.pinOnBar -> 1
                else -> 2
            })
            assertEquals("$cell: dial on the bar", wantDial, rule.count(ShellTags.Dial) > 0)
            if (wantDial) {
                assertEquals("$cell: a dialled header is step 0", 0, want)
            } else {
                // The dial left because the DIALLED step-0 cluster (the reference's own, 1280) would not clear the floor.
                val dialled = rule.clusterRight(reference = true) - rule.clusterLeftReference()
                val pillW = rule.boundsOf(ShellTags.StatusPill).width
                val floorPillRight = 300f + MIN_TITLE_1_0 + 6f + rule.boundsOf(ShellTags.RenameKey).width + 12f + pillW
                assertTrue("$cell: the dialled cluster ($dialled) would not clear the floor", (w - 28f) - dialled < floorPillRight + 16f - 0.5f || want > 0)
            }
            rule.assertPillWholeAndClear(cell, expectDialOff = !wantDial)
            return
        }
        val room = (w - 272f - 8f) - (28f + 16f)
        val dialOn = rule.count(ShellTags.Dial) > 0
        val clusterLeft = rule.clusterLeft()
        val width = rule.clusterRight() - clusterLeft
        val step = when {
            o.teleWord -> 0
            o.pinOnBar -> 1
            else -> 2
        }
        if (step < 2) assertTrue("the kept step $step fits the room: $width <= $room", width <= room + 0.5f)
        val pill = rule.boundsOf(ShellTags.StatusPill)
        val clusterRight = w - 28f
        // The identity floor (spec A2 s1, W10a-A): the title at its MINIMUM width (printed, minTitleDp) + pencil + pill + 16. The observed pill.right already
        // includes whatever width the title took back, so it is never used here (an over-yield widens the title and
        // moves pill.right right, which would hide the over-yield). Layout: content-left 300 (rail 272 + 28), the pencil's gap
        // (space-md 12 - 6 = 6), the pencil key, the title gap (space-md 12), the pill; no badge in these fixtures.
        val key = rule.boundsOf(ShellTags.RenameKey)
        val floorPillRight = 300f + minTitleDp(fontScale) + 6f + key.width + 12f + pill.width
        assertTrue("the title is not wider than the room it was given (${pill.right} >= $floorPillRight)", pill.right >= floorPillRight - 0.5f)
        // A cluster of this width, right-aligned in the content box, clears the identity floor (pill + space-lg).
        fun clears(cw: Float) = clusterRight - cw >= floorPillRight + 16f - 0.5f
        assertTrue("the reference (1280) keeps the dial: a forced-off dial must fail here, not on a missing node", rule.nodes(ShellTags.Dial, reference = true).isNotEmpty())
        val dialW = rule.boundsOf(ShellTags.Dial, reference = true).width + 8f
        val pinW = rule.boundsOf(ShellTags.PinKey, reference = true).width + 8f
        // Width of the DIAL-LESS cluster one step earlier, from the reference header's own widths.
        val lessBefore = when (step) {
            0 -> null
            1 -> rule.clusterRight(reference = true) - rule.clusterLeftReference()
            else -> width + pinW
        }
        if (dialOn) {
            rule.assertPillWholeAndClear("w$w x$fontScale $status (dial on)", expectDialOff = false)
            // Reach: the step before (dial on) did not fit the room.
            val before = when (step) {
                0 -> null
                1 -> lessBefore
                else -> width + pinW
            }
            if (before != null) assertTrue("the step before ($before) did not fit the room $room", before > room - 0.5f)
        } else {
            // The dial leaves only when needed: with it on at the kept step the cluster would not clear the pill.
            // The header climbs by reach first (dial on), and only then drops the dial when that reach step fails the floor.
            // So the dialled cluster at the REACH step (the first step whose dialled width fits the room) must not clear.
            // When the step before the kept one did not fit the room with the dial, the kept step is the reach step.
            val dialledBefore = lessBefore?.let { if (step == 1) it else it + dialW }
            if (dialledBefore == null || dialledBefore > room - 0.5f) {
                assertTrue("dial hidden only when the dialled cluster at the reach step $step would cover the identity floor (${width + dialW})", !clears(width + dialW))
            }
            // And the ladder went no further than needed: the dial-less cluster one step earlier did not clear,
            // or the dialled one did not fit the room (it was not a step the reach rule allowed).
            if (lessBefore != null) {
                val dialLessEarlier = if (step == 1) lessBefore - dialW else lessBefore
                assertTrue(
                    "the dial-less step before ($dialLessEarlier) neither clears the identity floor nor was allowed by reach",
                    !clears(dialLessEarlier) || dialLessEarlier + dialW > room - 0.5f,
                )
            }
            rule.assertPillWholeAndClear("w$w x$fontScale $status (dial off)", expectDialOff = true)
        }
    }

    companion object {
        @JvmStatic @ParameterizedRobolectricTestRunner.Parameters(name = "w{0} x{1} {2}")
        fun params(): List<Array<Any>> = listOf(768, 780, 800, 845, 846, 900, 1280).flatMap { w ->
            listOf(1.0f, 1.3f, 2.0f).flatMap { s -> listOf("ready", "waiting").map { arrayOf<Any>(w, s, it) } }
        }
    }
}

/** W10a-A: the minimum title of "Approval fixture" ("A" + "…" is narrower than the name) in the expanded title style, from the print. */
private const val MIN_TITLE_1_0 = 27f
private fun minTitleDp(fontScale: Float): Float = when (fontScale) {
    1.0f -> MIN_TITLE_1_0
    1.3f -> 31f
    2.0f -> 43f // ta-cto2: was 49 (an over-estimate; the measured "A…" is 43 at 2.0: the ctx pill leaves a cell with a 48 dp room, which the old pill never did)
    else -> error("no printed minimum title for font scale $fontScale")
}

// "width/rail/status" -> (step, dialOnBar), from the print (no badge).
private val STATES_1_0: Map<String, Pair<Int, Boolean>> = mapOf(
    "768/272.0f/waiting" to (0 to true), // title 42
    "780/272.0f/waiting" to (0 to true), // title 54
    "800/272.0f/waiting" to (0 to true), // title 74
    "845/272.0f/waiting" to (0 to true), // title 119
    "862/272.0f/waiting" to (0 to true), // title 122
    "900/272.0f/waiting" to (0 to true), // title 122
    "768/307.2f/waiting" to (0 to false), // title 108
    "780/307.2f/waiting" to (0 to false), // title 120
    "800/307.2f/waiting" to (0 to true), // title 39
    "845/307.2f/waiting" to (0 to true), // title 84
    "862/307.2f/waiting" to (0 to true), // title 101
    "900/307.2f/waiting" to (0 to true), // title 122
    "768/320.0f/waiting" to (0 to false), // title 95
    "780/320.0f/waiting" to (0 to false), // title 107
    "800/320.0f/waiting" to (0 to true), // title 26
    "845/320.0f/waiting" to (0 to true), // title 71
    "862/320.0f/waiting" to (0 to true), // title 88
    "900/320.0f/waiting" to (0 to true), // title 122
    "768/272.0f/ready" to (0 to true), // title 64
    "780/272.0f/ready" to (0 to true), // title 76
    "800/272.0f/ready" to (0 to true), // title 96
    "845/272.0f/ready" to (0 to true), // title 122
    "862/272.0f/ready" to (0 to true), // title 122
    "900/272.0f/ready" to (0 to true), // title 122
    "768/307.2f/ready" to (0 to true), // title 29
    "780/307.2f/ready" to (0 to true), // title 41
    "800/307.2f/ready" to (0 to true), // title 61
    "845/307.2f/ready" to (0 to true), // title 106
    "862/307.2f/ready" to (0 to true), // title 122
    "900/307.2f/ready" to (0 to true), // title 122
    "768/320.0f/ready" to (0 to false), // title 117
    "780/320.0f/ready" to (0 to true), // title 28
    "800/320.0f/ready" to (0 to true), // title 48
    "845/320.0f/ready" to (0 to true), // title 93
    "862/320.0f/ready" to (0 to true), // title 110
    "900/320.0f/ready" to (0 to true), // title 122
    // Not in the 36-cell rail set; the same print at the 272 rail (846 = the Ready dial's tie, 1280 = the reference width).
    "846/272.0f/waiting" to (0 to true), // title 88
    "846/272.0f/ready" to (0 to true), // title 110
    "1280/272.0f/waiting" to (0 to true), // title 122
    "1280/272.0f/ready" to (0 to true), // title 122
)

/**
 * B1 as amended by W9-H0 (owner "Clock, then minimum", then "Accept as measured", 2026-11-29): at font scale 1.0 REACH stays
 * inert (the cluster is never moved or unworded to fit the window), but the IDENTITY floor now holds at every scale: the dial
 * leaves first, then the S1-S3 ladder only as far as the floor needs, so the status pill is whole and at least space-lg clear
 * of the cluster. The state per cell is HARD-CODED from the W9-HA print (receipts/w9-ha-print.md, base 8f193e6c), never read
 * from the header's own [HeaderFit]: 6 widths x 3 rails x {waiting 'Needs you', ready} = 36 cells, no badge. The reference host
 * is 1280 wide with the 272 rail, a host with no pressure on the pill (as [assertPillWholeAndClear] requires).
 * The trailing comment on each cell is the print's margin (cluster left - floor, dp = the title's width there).
 * W10a-A (owner ruling 2026-11-29 18:45): every state is re-pinned to the print with the minimum title in the floor
 * (receipts/w10a-and-print.md, table A: floor + the first grapheme and "…" of the title, 30 dp here); the trailing comment is the
 * title's width at the pick. The two former 0 dp ties (900/307.2/waiting, 780/307.2/ready) moved with the rest.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w1400dp-h900dp-mdpi")
@OptIn(ExperimentalTestApi::class)
class HeaderFontScale1RailTest(private val w: Int, private val rail: Float, private val status: String) {
    @get:Rule val rule = createComposeRule()

    @Test fun atFontScale1ThePillIsWholeAndClearAtEveryRailWidth() {
        val cell = "w$w rail $rail $status"
        val (step, dialOn) = STATES_1_0.getValue("$w/${rail}f/$status")
        val tie = ""
        val session = ExpandedFixtures.idle.copy(name = "Approval fixture", status = status)
        val host = ReachHost(session, w, rail)
        rule.mount(1.0f, session, host, ReachHost(session, 1280, 272f))
        val o = rule.observe()
        assertEquals("$cell: step$tie", step, host.fit.step)
        assertEquals("$cell: dial on the bar$tie", dialOn, host.fit.dialOnBar)
        assertEquals("$cell: the dial node is absent iff the dial is off", dialOn, rule.count(ShellTags.Dial) > 0)
        assertEquals("$cell: 'Telemetry' word on iff step 0 ($o)", step < 1, o.teleWord)
        assertEquals("$cell: bar Pin on iff step < 2 ($o)", step < 2, o.pinOnBar)
        assertEquals("$cell: no End session key on the bar", 0, rule.count(ShellTags.EndSessionKey))
        rule.assertPillWholeAndClear(cell, expectDialOff = !dialOn)
    }

    companion object {

        @JvmStatic @ParameterizedRobolectricTestRunner.Parameters(name = "w{0} rail{1} {2}")
        fun params(): List<Array<Any>> = listOf(768, 780, 800, 845, 862, 900).flatMap { w ->
            listOf(272f, 307.2f, 320f).flatMap { r -> listOf("waiting", "ready").map { arrayOf<Any>(w, r, it) } }
        }
    }
}

/**
 * W9-HA-FIX1 (verifier F1): the badge variant of [HeaderFontScale1RailTest] at the widened rails 307.2 and 320: 6 widths x 2 rails x
 * {waiting, ready} = 24 cells with the usage badge ("DeepSeek peak", the WorkspaceHeaderRowTest fixture), each hard-coded to the
 * print's PICK (receipts/w9-ha-print.md "| badge |" rows, base 8f193e6c; owner "Accept as measured"). The dial is off in every cell.
 * Badge clearance (badge.right + 16 <= cluster left) is asserted everywhere EXCEPT w768 rail 320 waiting, where the print's pick
 * margin is -11 dp (the badge overlaps the cluster by 11 dp at S3 and nothing yields further: accepted as measured).
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w1400dp-h900dp-mdpi")
@OptIn(ExperimentalTestApi::class)
class HeaderFontScale1BadgeRailTest(private val w: Int, private val rail: Float, private val status: String) {
    @get:Rule val rule = createComposeRule()

    @Test fun atFontScale1WithTheBadgeThePillIsWholeAndClearAtTheWidenedRails() {
        val cell = "w$w rail $rail $status +badge"
        val (step, dialOn) = BADGE_RAIL_STATES.getValue("$w/${rail}f/$status")
        val session = ExpandedFixtures.idle.copy(name = "Approval fixture", status = status)
        val host = ReachHost(session, w, rail, withBadge = true)
        rule.mount(1.0f, session, host, ReachHost(session, 1280, 272f, withBadge = true))
        val o = rule.observe()
        assertEquals("$cell: step", step, host.fit.step)
        assertEquals("$cell: dial on the bar", dialOn, host.fit.dialOnBar)
        assertEquals("$cell: the dial node is absent iff the dial is off", dialOn, rule.count(ShellTags.Dial) > 0)
        assertEquals("$cell: 'Telemetry' word on iff step 0 ($o)", step < 1, o.teleWord)
        assertEquals("$cell: bar Pin on iff step < 2 ($o)", step < 2, o.pinOnBar)
        assertEquals("$cell: no End session key on the bar", 0, rule.count(ShellTags.EndSessionKey))
        rule.assertPillWholeAndClear(cell, expectDialOff = !dialOn)
        // The print's pick margin at w768 rail 320 waiting is -11 dp: the badge overlaps the cluster there, by the accepted measurement.
        if (!(w == 768 && rail == 320f && status == "waiting")) {
            val badge = rule.boundsOf("badge")
            val left = rule.clusterLeft()
            assertTrue("$cell: badge.right + 16 <= cluster.left (${badge.right} / $left)", badge.right + 16f <= left + 0.5f)
        }
    }

    companion object {
        @JvmStatic @ParameterizedRobolectricTestRunner.Parameters(name = "w{0} rail{1} {2}")
        fun params(): List<Array<Any>> = listOf(768, 780, 800, 845, 862, 900).flatMap { w ->
            listOf(307.2f, 320f).flatMap { r -> listOf("waiting", "ready").map { arrayOf<Any>(w, r, it) } }
        }
    }
}

// "width/rail/status" -> (step, dialOnBar), from the print's badge rows (every pick has the dial off).
private val BADGE_RAIL_STATES: Map<String, Pair<Int, Boolean>> = mapOf(
    "768/307.2f/waiting" to (2 to false), "780/307.2f/waiting" to (2 to false), "800/307.2f/waiting" to (1 to false),
    "845/307.2f/waiting" to (0 to false), "862/307.2f/waiting" to (0 to false), "900/307.2f/waiting" to (0 to false),
    "768/320.0f/waiting" to (2 to false), "780/320.0f/waiting" to (2 to false), "800/320.0f/waiting" to (2 to false),
    "845/320.0f/waiting" to (0 to false), "862/320.0f/waiting" to (0 to false), "900/320.0f/waiting" to (0 to false),
    "768/307.2f/ready" to (2 to false), "780/307.2f/ready" to (1 to false), "800/307.2f/ready" to (0 to false),
    "845/307.2f/ready" to (0 to false), "862/307.2f/ready" to (0 to false), "900/307.2f/ready" to (0 to true),
    "768/320.0f/ready" to (2 to false), "780/320.0f/ready" to (2 to false), "800/320.0f/ready" to (1 to false),
    "845/320.0f/ready" to (0 to false), "862/320.0f/ready" to (0 to false), "900/320.0f/ready" to (0 to false),
)

/** The rail and phone cases. */
@RunWith(org.robolectric.RobolectricTestRunner::class)
@Config(qualifiers = "w1400dp-h900dp-mdpi")
@OptIn(ExperimentalTestApi::class)
class HeaderYieldRailTest {
    @get:Rule val rule = createComposeRule()

    private val session: AgentSession = ExpandedFixtures.idle.copy(name = "Approval fixture", status = "waiting")

    @Test fun aMaxWidthRailStillLeavesTheClusterWhole() {
        // 768 at 2.0 with the stored rail width 480, clamped to min(30rem, 40vw) = 307.2: the header is 460.8 wide.
        val w = 768
        val host = ReachHost(session, w, 307.2f)
        runCell(host, 2.0f, unconstrainedReference()) {
            val o = observe()
            assertTrue("S1: Telemetry wordless, Pin still on the bar ($o)", o.pinOnBar && !o.teleWord)
            assertPillWholeAndClear("w768 rail307 x2.0 (S1, dial off)", expectDialOff = true)
            assertEquals("no End session key on the bar", 0, count(ShellTags.EndSessionKey))
            val links = boundsOf(ShellTags.LinksKey)
            assertTrue("the cluster whole in [0, W - 8]: $links", links.left >= 0f && links.right <= w - 8f + 0.5f)
            val touch = nodes(ShellTags.LinksKey).first().touchBoundsInRoot
            assertTrue("touch target >= 44 x 44: ${touch.width} x ${touch.height}", touch.width >= 43.5f && touch.height >= 43.5f)
            tapCentre(links)
            assertEquals("the menu opens with its End session row last", listOf("links"), host.events.toList())
            assertEquals(1, count(ShellTags.EndSessionKey))
        }
    }

    /** W8-AND: at 1.3x and 2.0x with the rail at its ceiling the pill is whole and clear (the dial leaves when it must). */
    @Test fun theRailCeilingKeepsThePillWholeAt1_3() = railCeilingCell(1.3f)

    @Test fun theRailCeilingKeepsThePillWholeAt2_0() = railCeilingCell(2.0f)

    private fun railCeilingCell(scale: Float) {
        runCell(ReachHost(session, 768, 307.2f), scale, unconstrainedReference()) { assertPillWholeAndClear("w768 rail307 x$scale") }
    }

    @Test fun thePhoneHeaderIsUnchanged() {
        val host = ReachHost(session, 412, 0f, expanded = false)
        runCell(host, 2.0f) {
            assertEquals("no dial on the phone header", 0, count(ShellTags.Dial))
            assertEquals("no bar Pin on the phone header", 0, count(ShellTags.PinKey))
            assertTrue("no ctx word", !hasWord(CTX_WORD))
            assertEquals("no End session key on the bar", 0, count(ShellTags.EndSessionKey))
            assertEquals("the phone header never yields", HeaderFit.STEP_FULL, host.fit.step)
            val links = boundsOf(ShellTags.LinksKey)
            assertTrue("the cluster inside the window: $links", links.left >= 0f && links.right <= 412f + 0.5f)
        }
    }

    /** The 1280 / rail 272 host: nothing presses the pill there, so its width is the pill's whole text. */
    private fun unconstrainedReference() = ReachHost(session, 1280, 272f)

    private fun runCell(
        host: ReachHost,
        fontScale: Float,
        reference: ReachHost = ReachHost(session, host.width, host.rail, host.expanded),
        block: ComposeContentTestRule.() -> Unit,
    ) {
        rule.mount(fontScale, session, host, reference)
        rule.block()
    }
}

/** ta-diaq: the compact phone row keeps identity and every original action reachable at 1.0x/1.3x. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w1400dp-h900dp-mdpi")
@OptIn(ExperimentalTestApi::class)
class HeaderPhoneCompactReachTest(private val fontScale: Float) {
    @get:Rule val rule = createComposeRule()

    @Test fun identityAndActionsRemainSeparateAndReachable() {
        val session = ExpandedFixtures.idle.copy(name = "Approval fixture", status = "waiting")
        val host = ReachHost(session, 412, 0f, expanded = false)
        rule.mount(fontScale, session, host, ReachHost(session, 412, 0f, expanded = false))

        val gauge = rule.onAllNodes(gaugeMatcher).fetchSemanticsNodes().first { !inReference(it) }
        val clusterLeft = gauge.boundsInRoot.left
        val title = rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)).fetchSemanticsNodes().first { !inReference(it) }.boundsInRoot
        val pill = rule.boundsOf(ShellTags.StatusPill)
        assertTrue("title remains visible at ${fontScale}x: $title", title.width > 0f)
        assertTrue("title does not overlap actions: $title vs $clusterLeft", title.right <= clusterLeft + 0.5f)
        assertTrue("status does not overlap actions: $pill vs $clusterLeft", pill.right <= clusterLeft + 0.5f)

        val targets = listOf(gauge, rule.nodes(ShellTags.RenameKey).first(), rule.nodes(ShellTags.LinksKey).first())
        targets.forEach { node ->
            val touch = node.touchBoundsInRoot
            assertTrue("target >= 44dp: ${touch.width} x ${touch.height}", touch.width >= 43.5f && touch.height >= 43.5f)
        }

        rule.tapCentre(gauge.boundsInRoot)
        rule.tapCentre(rule.boundsOf(ShellTags.RenameKey))
        rule.tapCentre(rule.boundsOf(ShellTags.LinksKey))
        val pin = rule.onAllNodesWithContentDescription("Pin session").fetchSemanticsNodes().first { !inReference(it) }
        rule.tapCentre(pin.boundsInRoot)
        assertEquals(listOf("telemetry", "rename", "links", "pin"), host.events)
    }

    companion object {
        @JvmStatic @ParameterizedRobolectricTestRunner.Parameters(name = "x{0}")
        fun params(): List<Array<Any>> = listOf(arrayOf(1f), arrayOf(1.3f))
    }
}

/**
 * W10a-A (owner ruling 2026-11-29 18:45): the identity floor includes the minimum title, so at least the name's first grapheme
 * and "…" are drawn (or the whole name when that is narrower); something else yields first. Every cell is HARD-CODED from the
 * phase-1 print (receipts/w10a-and-print.md, tables A, B and C), fontScale 1.0, the harness header alone (the box width is the
 * heading's own): (step, dial, title width) per cell. The cells are the rail and badge cells whose state changed, the S3 cell
 * 768/320 badge waiting that stays at -11 (the title takes what is left), the special names of table B, and the
 * golden fixtures of table C. The DRAWN text is read from the `HeaderTitleTextTag` text layout, not the box width alone:
 * at exactly the minimum width SessionTitle leaves its clip branch for the ellipsis branch.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w1400dp-h900dp-mdpi")
@OptIn(ExperimentalTestApi::class)
class HeaderMinTitleTest(
    private val name: String,
    private val w: Int,
    private val rail: Float,
    private val status: String,
    private val badge: Boolean,
    private val step: Int,
    private val dialOn: Boolean,
    private val title: Int,
    private val minTitle: Int,
    private val fontScale: Float,
) {
    @get:Rule val rule = createComposeRule()

    @Test fun theMinimumTitleIsDrawnWholeAndSomethingElseYielded() {
        val cell = "'$name' w$w rail $rail $status badge=$badge x$fontScale"
        val session = ExpandedFixtures.idle.copy(name = name, status = status)
        val host = ReachHost(session, w, rail, withBadge = badge)
        rule.mount(fontScale, session, host)
        val o = rule.observe()
        assertEquals("$cell: step (words: $o)", step, when { o.teleWord -> 0; o.pinOnBar -> 1; else -> 2 })
        assertEquals("$cell: dial on the bar", dialOn, rule.count(ShellTags.Dial) > 0)
        val heading = rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)).fetchSemanticsNodes().single()
        val box = heading.boundsInRoot.width
        // The print's title is the ROOM the cluster leaves; the box is that room capped at the name's own width (and never negative).
        val natural = when (name) { "A" -> 13f; "il" -> 11f; "" -> 0f; "\u05E9\u05DC\u05D5\u05DD \u05E2\u05D5\u05DC\u05DD" -> 82f; else -> Float.MAX_VALUE }
        assertEquals("$cell: title box width (the print's room, capped at the name's width $natural)", minOf(maxOf(title, 0).toFloat(), natural), box, 0.5f)
        if (name.isEmpty() || title < minTitle) return // empty: no floor; below: S3 took what is left (the 768/320 badge waiting cell)
        assertTrue("$cell: the box ($box) holds the minimum title ($minTitle)", box >= minTitle - 0.5f)
        val out = mutableListOf<TextLayoutResult>()
        rule.onNodeWithTag(HeaderTitleTextTag, useUnmergedTree = true).fetchSemanticsNode().config
            .getOrNull(SemanticsActions.GetTextLayoutResult)!!.action!!.invoke(out)
        val layout = out.single()
        val shown = LabelText.title(name)
        val lead = firstGrapheme(shown)
        assertEquals("$cell: the ellipsis branch draws the name itself (the clip branch is below the minimum)", shown, layout.layoutInput.text.text)
        assertEquals("$cell: one line", 1, layout.lineCount)
        // The line's extent (an RTL line sits at the right of the width it was laid out in, so right - left, not right alone).
        val lineW = layout.getLineRight(0) - layout.getLineLeft(0)
        assertTrue("$cell: nothing overflows the box (size ${layout.size.width} lineL ${layout.getLineLeft(0)} lineR ${layout.getLineRight(0)} in $box)", layout.size.width <= box + 0.5f && lineW <= box + 1f)
        // The first grapheme is drawn whole: its last char's glyph box ends inside the box, and it is in the visible text.
        assertTrue("$cell: the first grapheme '$lead' is in the visible text", layout.getLineEnd(0, visibleEnd = true) >= lead.length || !layout.isLineEllipsized(0) && shown.length >= lead.length)
        assertTrue("$cell: the first grapheme ends inside the box", layout.getBoundingBox(lead.length - 1).let { it.right - it.left } <= box + 0.5f && lineW <= box + 1f)
        // When the line is cut, the "…" is drawn whole after what is visible: the line's right edge (ellipsis included) is inside the box.
        if (layout.isLineEllipsized(0)) assertTrue("$cell: the ellipsis is drawn whole inside the box ($lineW <= $box)", lineW <= box + 1f)
    }

    companion object {
        private fun c(name: String, w: Int, rail: Float, status: String, badge: Boolean, step: Int, dial: Boolean, title: Int, min: Int, fontScale: Float = 1.0f) =
            arrayOf<Any>(name, w, rail, status, badge, step, dial, title, min, fontScale)

        @JvmStatic @ParameterizedRobolectricTestRunner.Parameters(name = "{index}: {0} w{1} rail{2} {3} badge={4} x{9}")
        fun params(): List<Array<Any>> = listOf(
            // Table A: every rail and badge cell whose state changed (+ the S3 cell that stays), name 'Approval fixture'.
        c("Approval fixture", 768, 272.0f, "waiting", false, 0, true, 42, 27),
        c("Approval fixture", 780, 272.0f, "waiting", false, 0, true, 54, 27),
        c("Approval fixture", 768, 307.2f, "waiting", false, 0, false, 108, 27),
        c("Approval fixture", 780, 307.2f, "waiting", false, 0, false, 120, 27),
        c("Approval fixture", 800, 307.2f, "waiting", false, 0, true, 39, 27),
        c("Approval fixture", 900, 307.2f, "waiting", false, 0, true, 122, 27),
        c("Approval fixture", 780, 320.0f, "waiting", false, 0, false, 107, 27),
        c("Approval fixture", 768, 272.0f, "ready", false, 0, true, 64, 27),
        c("Approval fixture", 862, 272.0f, "ready", false, 0, true, 122, 27),
        c("Approval fixture", 780, 307.2f, "ready", false, 0, true, 41, 27),
        c("Approval fixture", 800, 307.2f, "ready", false, 0, true, 61, 27),
        c("Approval fixture", 900, 307.2f, "ready", false, 0, true, 122, 27),
        c("Approval fixture", 768, 320.0f, "ready", false, 0, false, 117, 27),
        c("Approval fixture", 800, 320.0f, "ready", false, 0, true, 48, 27),
        c("Approval fixture", 900, 320.0f, "ready", false, 0, true, 122, 27),
        c("Approval fixture", 772, 272.0f, "waiting", false, 0, true, 46, 27),
        c("Approval fixture", 772, 272.0f, "ready", false, 0, true, 68, 27),
        c("Approval fixture", 800, 272.0f, "waiting", true, 0, false, 51, 27),
        c("Approval fixture", 862, 272.0f, "waiting", true, 0, false, 113, 27),
        c("Approval fixture", 900, 272.0f, "waiting", true, 0, true, 50, 27),
        c("Approval fixture", 845, 307.2f, "waiting", true, 0, false, 61, 27),
        c("Approval fixture", 900, 307.2f, "waiting", true, 0, false, 116, 27),
        c("Approval fixture", 768, 320.0f, "waiting", true, 2, false, 34, 27),
        c("Approval fixture", 845, 320.0f, "waiting", true, 0, false, 48, 27),
        c("Approval fixture", 862, 320.0f, "waiting", true, 0, false, 65, 27),
        c("Approval fixture", 900, 320.0f, "waiting", true, 0, false, 103, 27),
        c("Approval fixture", 780, 272.0f, "ready", true, 0, false, 53, 27),
        c("Approval fixture", 800, 272.0f, "ready", true, 0, false, 73, 27),
        c("Approval fixture", 845, 272.0f, "ready", true, 0, false, 118, 27),
        c("Approval fixture", 900, 272.0f, "ready", true, 0, true, 72, 27),
        c("Approval fixture", 845, 320.0f, "ready", true, 0, false, 70, 27),
        c("Approval fixture", 900, 320.0f, "ready", true, 0, false, 122, 27),
            // Table B: one-grapheme 'A', short 'il' (whole name 11 < "i…" 23), empty, RTL, ZWJ emoji, 'Summarize the README'.
        c("A", 768, 272.0f, "waiting", false, 0, true, 13, 13),
        c("A", 768, 272.0f, "waiting", true, 0, false, 13, 13),
        c("A", 780, 272.0f, "waiting", false, 0, true, 13, 13),
        c("A", 780, 272.0f, "waiting", true, 0, false, 13, 13),
        c("A", 768, 320.0f, "ready", false, 0, true, 13, 13),
        c("A", 768, 320.0f, "ready", true, 2, false, 13, 13),
        c("A", 800, 307.2f, "waiting", false, 0, true, 13, 13),
        c("A", 800, 307.2f, "waiting", true, 0, false, 13, 13),
        c("A", 900, 320.0f, "ready", false, 0, true, 13, 13),
        c("A", 900, 320.0f, "ready", true, 0, true, 13, 13),
        c("il", 768, 272.0f, "waiting", false, 0, true, 11, 11),
        c("il", 768, 272.0f, "waiting", true, 0, false, 11, 11),
        c("il", 780, 272.0f, "waiting", false, 0, true, 11, 11),
        c("il", 780, 272.0f, "waiting", true, 0, false, 11, 11),
        c("il", 768, 320.0f, "ready", false, 0, true, 11, 11),
        c("il", 768, 320.0f, "ready", true, 2, false, 11, 11),
        c("il", 800, 307.2f, "waiting", false, 0, true, 11, 11),
        c("il", 800, 307.2f, "waiting", true, 0, false, 11, 11),
        c("il", 900, 320.0f, "ready", false, 0, true, 11, 11),
        c("il", 900, 320.0f, "ready", true, 0, true, 11, 11),
        c("", 768, 272.0f, "waiting", false, 0, true, 0, 0),
        c("", 768, 272.0f, "waiting", true, 0, false, 0, 0),
        c("", 780, 272.0f, "waiting", false, 0, true, 0, 0),
        c("", 780, 272.0f, "waiting", true, 0, false, 0, 0),
        c("", 768, 320.0f, "ready", false, 0, true, 0, 0),
        c("", 768, 320.0f, "ready", true, 1, false, 0, 0),
        c("", 800, 307.2f, "waiting", false, 0, true, 0, 0),
        c("", 800, 307.2f, "waiting", true, 0, false, 0, 0),
        c("", 900, 320.0f, "ready", false, 0, true, 0, 0),
        c("", 900, 320.0f, "ready", true, 0, true, 0, 0),
        c("\u05E9\u05DC\u05D5\u05DD \u05E2\u05D5\u05DC\u05DD", 768, 272.0f, "waiting", false, 0, true, 42, 32),
        c("\u05E9\u05DC\u05D5\u05DD \u05E2\u05D5\u05DC\u05DD", 768, 272.0f, "waiting", true, 1, false, 30, 32),
        c("\u05E9\u05DC\u05D5\u05DD \u05E2\u05D5\u05DC\u05DD", 780, 272.0f, "waiting", false, 0, true, 54, 32),
        c("\u05E9\u05DC\u05D5\u05DD \u05E2\u05D5\u05DC\u05DD", 780, 272.0f, "waiting", true, 0, false, 31, 32),
        c("\u05E9\u05DC\u05D5\u05DD \u05E2\u05D5\u05DC\u05DD", 768, 320.0f, "ready", false, 0, false, 82, 32),
        c("\u05E9\u05DC\u05D5\u05DD \u05E2\u05D5\u05DC\u05DD", 768, 320.0f, "ready", true, 2, false, 56, 32),
        c("\u05E9\u05DC\u05D5\u05DD \u05E2\u05D5\u05DC\u05DD", 800, 307.2f, "waiting", false, 0, true, 39, 32),
        c("\u05E9\u05DC\u05D5\u05DD \u05E2\u05D5\u05DC\u05DD", 800, 307.2f, "waiting", true, 2, false, 79, 32),
        c("\u05E9\u05DC\u05D5\u05DD \u05E2\u05D5\u05DC\u05DD", 900, 320.0f, "ready", false, 0, true, 82, 32),
        c("\u05E9\u05DC\u05D5\u05DD \u05E2\u05D5\u05DC\u05DD", 900, 320.0f, "ready", true, 0, false, 82, 30),
        c("Summarize the README", 768, 272.0f, "waiting", false, 0, true, 42, 27),
        c("Summarize the README", 768, 272.0f, "waiting", true, 1, false, 30, 27),
        c("Summarize the README", 780, 272.0f, "waiting", false, 0, true, 54, 27),
        c("Summarize the README", 780, 272.0f, "waiting", true, 0, false, 31, 27),
        c("Summarize the README", 768, 320.0f, "ready", false, 0, false, 117, 27),
        c("Summarize the README", 768, 320.0f, "ready", true, 2, false, 56, 27),
        c("Summarize the README", 800, 307.2f, "waiting", false, 0, true, 39, 27),
        c("Summarize the README", 800, 307.2f, "waiting", true, 1, false, 27, 27),
        c("Summarize the README", 900, 320.0f, "ready", false, 0, true, 148, 27),
        c("Summarize the README", 900, 320.0f, "ready", true, 0, true, 24, 27),
        c("\uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67 family", 768, 272.0f, "waiting", false, 0, true, 42, 39),
        c("\uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67 family", 768, 272.0f, "waiting", true, 2, false, 82, 39),
        c("\uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67 family", 780, 272.0f, "waiting", false, 0, true, 54, 39),
        c("\uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67 family", 780, 272.0f, "waiting", true, 1, false, 42, 39),
        c("\uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67 family", 768, 320.0f, "ready", false, 0, false, 114, 39),
        c("\uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67 family", 768, 320.0f, "ready", true, 2, false, 56, 39),
        c("\uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67 family", 800, 307.2f, "waiting", false, 0, true, 39, 39),
        c("\uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67 family", 800, 307.2f, "waiting", true, 2, false, 79, 39),
        c("\uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67 family", 900, 320.0f, "ready", false, 0, true, 114, 39),
        c("\uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67 family", 900, 320.0f, "ready", true, 0, false, 114, 39),
            // Table C: the golden fixtures (ExpandedFixtures.idle, ready): shell-expanded-idle w768 (496), browser-docked 1280 (488) and 1440 (600); studio-w768-font-1.3x ("Approval fixture", waiting).
            c("Summarize the README", 768, 272f, "ready", false, 0, true, 64, 27),
            // browser-docked 1280 (488): with the End key off the bar the dialled cluster clears the identity floor, so the title sits at the floor, 24 dp, and the
            // cell now runs the full drawn-title checks (the "S…" drawn whole inside the box). 24 is this cell's measured floor; the 27 of the wider cells is not derived here (receipt, Open items).
            c("Summarize the README", 488, 0f, "ready", false, 0, true, 56, 24),
            c("Summarize the README", 600, 0f, "ready", false, 0, true, 168, 27),
            c("Approval fixture", 768, 272f, "waiting", false, 0, false, 125, 31, 1.3f),
        )
    }
}


/** The word the ctx pill prints at step 0: these fixtures report no context, so the web's wordless "— ctx" (context-gauge.tsx:55). */
private const val CTX_WORD = "— ctx"

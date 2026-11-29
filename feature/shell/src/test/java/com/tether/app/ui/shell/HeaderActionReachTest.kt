package com.tether.app.ui.shell

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.width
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
 * links" menu, S3 End session drops its word); at 1.0 it never yields, as the web does not. The shell's way: a 272 rail
 * then the header (Studio's 28 dp side padding), the menu a [SessionLinksPopover] under the same [HeaderFit]. dp = px.
 */
private class ReachHost(
    val session: AgentSession,
    val width: Int,
    val rail: Float,
    val expanded: Boolean = true,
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

/** The cluster's left edge: the dial's when it is on the bar, otherwise the gauge's (the next child). */
private fun ComposeContentTestRule.clusterLeftReference(): Float = boundsOf(ShellTags.Dial, reference = true).left

private fun ComposeContentTestRule.clusterLeft(): Float =
    if (count(ShellTags.Dial) > 0) boundsOf(ShellTags.Dial).left
    else onAllNodes(gaugeMatcher).fetchSemanticsNodes().first { !inReference(it) }.boundsInRoot.left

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
private class Observed(val teleWord: Boolean, val pinOnBar: Boolean, val endWord: Boolean) {
    override fun toString() = "tele=$teleWord pin=$pinOnBar end=$endWord"
}

private fun ComposeContentTestRule.observe() = Observed(
    teleWord = hasWord("Telemetry"),
    pinOnBar = count(ShellTags.PinKey) > 0,
    endWord = hasWord("End session"),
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

    @Test fun endSessionIsWholeInTheWindowAndTappable() {
        show()
        val end = rule.boundsOf(ShellTags.EndSessionKey)
        val limit = if (fontScale > 1.0f) w - 8f else w.toFloat()
        assertTrue("End session whole in [0, $limit]: $end", end.left >= -0.5f && end.right <= limit + 0.5f)
        val touch = rule.nodes(ShellTags.EndSessionKey).first().touchBoundsInRoot
        assertTrue("touch target >= 48 x 48: ${touch.width} x ${touch.height}", touch.width >= 47.5f && touch.height >= 47.5f)
        rule.tapCentre(end)
        assertEquals("a tap on End session's centre ends the session once", listOf("end"), host.events.toList())
    }

    @Test fun everyWebHeaderActionIsReachable() {
        show()
        // The names stay at every step.
        assertEquals("End session", rule.nodes(ShellTags.EndSessionKey).first().contentDescription())
        assertEquals("Session links", rule.nodes(ShellTags.LinksKey).first().contentDescription())
        // Telemetry: the gauge is the handle, with or without its word.
        val gauge = rule.onAllNodes(gaugeMatcher).fetchSemanticsNodes().first { !inReference(it) }
        rule.tapCentre(gauge.boundsInRoot)
        // The pencil: its visible strip (the dial's plate covers the rest where they overlap); the whole key when the dial is off.
        val key = rule.boundsOf(ShellTags.RenameKey)
        val strip = if (rule.count(ShellTags.Dial) == 0) key.width else minOf(rule.boundsOf(ShellTags.Dial).left - key.left, key.width)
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
        // Monotonic: End wordless implies Pin in the menu implies Telemetry wordless.
        if (!o.endWord) assertTrue("End wordless implies Pin off the bar ($o)", !o.pinOnBar)
        if (!o.pinOnBar) assertTrue("Pin off the bar implies Telemetry wordless ($o)", !o.teleWord)
        if (fontScale <= 1.0f) {
            assertTrue("at 1.0 every width keeps every word and the bar Pin ($o)", o.teleWord && o.pinOnBar && o.endWord)
            return
        }
        val room = (w - 272f - 8f) - (28f + 16f)
        val dialOn = rule.count(ShellTags.Dial) > 0
        val clusterLeft = rule.clusterLeft()
        val width = rule.boundsOf(ShellTags.EndSessionKey).right - clusterLeft
        val step = when {
            o.teleWord -> 0
            o.pinOnBar -> 1
            o.endWord -> 2
            else -> 3
        }
        if (step < 3) assertTrue("the kept step $step fits the room: $width <= $room", width <= room + 0.5f)
        val pill = rule.boundsOf(ShellTags.StatusPill)
        val clusterRight = w - 28f
        // The identity floor (spec A2 s1): the title at ZERO width + pencil + pill + 16. The observed pill.right already
        // includes whatever width the title took back, so it is never used here (an over-yield widens the title and
        // moves pill.right right, which would hide the over-yield). Layout: content-left 300 (rail 272 + 28), the pencil's gap
        // (space-md 12 - 6 = 6), the pencil key, the title gap (space-md 12), the pill; no badge in these fixtures.
        val key = rule.boundsOf(ShellTags.RenameKey)
        val floorPillRight = 300f + 6f + key.width + 12f + pill.width
        assertTrue("the title is not wider than the room it was given (${pill.right} >= $floorPillRight)", pill.right >= floorPillRight - 0.5f)
        // A cluster of this width, right-aligned in the content box, clears the identity floor (pill + space-lg).
        fun clears(cw: Float) = clusterRight - cw >= floorPillRight + 16f - 0.5f
        assertTrue("the reference (1280) keeps the dial: a forced-off dial must fail here, not on a missing node", rule.nodes(ShellTags.Dial, reference = true).isNotEmpty())
        val dialW = rule.boundsOf(ShellTags.Dial, reference = true).width + 8f
        val endRef = rule.boundsOf(ShellTags.EndSessionKey, reference = true).width
        val pinW = rule.boundsOf(ShellTags.PinKey, reference = true).width + 8f
        // Width of the DIAL-LESS cluster one step earlier, from the reference header's own widths.
        val lessBefore = when (step) {
            0 -> null
            1 -> rule.boundsOf(ShellTags.EndSessionKey, reference = true).right - rule.clusterLeftReference()
            2 -> width + pinW
            else -> width + (endRef - rule.boundsOf(ShellTags.EndSessionKey).width)
        }
        if (dialOn) {
            rule.assertPillWholeAndClear("w$w x$fontScale $status (dial on)", expectDialOff = false)
            // Reach: the step before (dial on) did not fit the room.
            val before = when (step) {
                0 -> null
                1 -> lessBefore
                2 -> width + pinW
                else -> width + (endRef - rule.boundsOf(ShellTags.EndSessionKey).width)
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

/** B1: at font scale 1.0 the header is the web's at every rail width (the web's cluster overruns rather than yields). */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w1400dp-h900dp-mdpi")
@OptIn(ExperimentalTestApi::class)
class HeaderFontScale1RailTest(private val w: Int, private val rail: Float) {
    @get:Rule val rule = createComposeRule()

    @Test fun atFontScale1TheHeaderIsTheWebsAtEveryRailWidth() {
        val session = ExpandedFixtures.idle.copy(name = "Approval fixture", status = "waiting")
        val host = ReachHost(session, w, rail)
        rule.mount(1.0f, session, host, ReachHost(session, w, rail))
        val o = rule.observe()
        assertTrue("w$w rail $rail at 1.0 is Y0: every word and the bar Pin ($o)", o.teleWord && o.pinOnBar && o.endWord)
        assertEquals("the header did not yield", HeaderFit.STEP_FULL, host.fit.step)
        rule.tapCentre(rule.boundsOf(ShellTags.EndSessionKey))
        assertEquals("w$w rail $rail: End session's centre is owned by the button", listOf("end"), host.events.toList())
    }

    companion object {
        @JvmStatic @ParameterizedRobolectricTestRunner.Parameters(name = "w{0} rail{1}")
        fun params(): List<Array<Any>> = listOf(768, 780, 800).flatMap { w -> listOf(272f, 307.2f, 320f).map { arrayOf<Any>(w, it) } }
    }
}

/** The rail and phone cases. */
@RunWith(org.robolectric.RobolectricTestRunner::class)
@Config(qualifiers = "w1400dp-h900dp-mdpi")
@OptIn(ExperimentalTestApi::class)
class HeaderYieldRailTest {
    @get:Rule val rule = createComposeRule()

    private val session: AgentSession = ExpandedFixtures.idle.copy(name = "Approval fixture", status = "waiting")

    @Test fun aMaxWidthRailStillLeavesEndSessionWhole() {
        // 768 at 2.0 with the stored rail width 480, clamped to min(30rem, 40vw) = 307.2: the header is 460.8 wide.
        val w = 768
        val host = ReachHost(session, w, 307.2f)
        runCell(host, 2.0f, unconstrainedReference()) {
            val o = observe()
            assertTrue("S3: End session wordless, Pin in the menu, Telemetry wordless ($o)", !o.endWord && !o.pinOnBar && !o.teleWord)
            assertPillWholeAndClear("w768 rail307 x2.0 (S3, dial off)", expectDialOff = true)
            val end = boundsOf(ShellTags.EndSessionKey)
            assertTrue("End session whole in [0, W - 8]: $end", end.left >= 0f && end.right <= w - 8f + 0.5f)
            val touch = nodes(ShellTags.EndSessionKey).first().touchBoundsInRoot
            assertTrue("touch target >= 48 x 48: ${touch.width} x ${touch.height}", touch.width >= 47.5f && touch.height >= 47.5f)
            assertEquals("End session", nodes(ShellTags.EndSessionKey).first().contentDescription())
            tapCentre(end)
            assertEquals(listOf("end"), host.events.toList())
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
            assertTrue("no Telemetry word", !hasWord("Telemetry"))
            assertTrue("no End session word", !hasWord("End session"))
            assertEquals("the phone header never yields", HeaderFit.STEP_FULL, host.fit.step)
            val end = boundsOf(ShellTags.EndSessionKey)
            assertTrue("End session inside the window: $end", end.left >= 0f && end.right <= 412f + 0.5f)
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

        val targets = listOf(gauge, rule.nodes(ShellTags.RenameKey).first(), rule.nodes(ShellTags.LinksKey).first(), rule.nodes(ShellTags.EndSessionKey).first())
        targets.forEach { node ->
            val touch = node.touchBoundsInRoot
            assertTrue("target >= 44dp: ${touch.width} x ${touch.height}", touch.width >= 43.5f && touch.height >= 43.5f)
        }

        rule.tapCentre(gauge.boundsInRoot)
        rule.tapCentre(rule.boundsOf(ShellTags.RenameKey))
        rule.tapCentre(rule.boundsOf(ShellTags.EndSessionKey))
        rule.tapCentre(rule.boundsOf(ShellTags.LinksKey))
        val pin = rule.onAllNodesWithContentDescription("Pin session").fetchSemanticsNodes().first { !inReference(it) }
        rule.tapCentre(pin.boundsInRoot)
        assertEquals(listOf("telemetry", "rename", "end", "links", "pin"), host.events)
    }

    companion object {
        @JvmStatic @ParameterizedRobolectricTestRunner.Parameters(name = "x{0}")
        fun params(): List<Array<Any>> = listOf(arrayOf(1f), arrayOf(1.3f))
    }
}

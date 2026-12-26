package com.tether.app.ui.shell

import android.view.View
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.layout.LayoutInfo
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.isUnspecified
import androidx.test.core.app.ApplicationProvider
import com.tether.app.client.TetherClient
import com.tether.app.protocol.ServerMessage
import com.tether.app.protocol.model.AgentSession
import com.tether.app.protocol.reduce.freshTree
import com.tether.app.ui.MainShell
import com.tether.app.ui.TetherViewModel
import com.tether.app.ui.prefs.TetherPreferences
import com.tether.app.ui.prefs.UiPrefs
import com.tether.app.ui.sessionWorkspaceName
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.theme.TetherSkin
import com.tether.app.ui.theme.TetherTheme
import com.tether.app.ui.theme.TetherTokens
import com.tether.app.ui.theme.VisualStyle
import kotlin.math.abs
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** One header the shell's way: the rail, then the header in what is left of [width]. */
private class NameHost(private val rule: ComposeContentTestRule) {
    lateinit var tokens: TetherTokens
    lateinit var view: View

    fun show(
        workspace: String?,
        name: String = "Approval fixture",
        width: Int = 1280,
        rail: Float = 272f,
        status: String = "waiting",
        badge: Boolean = false,
        scale: Float = 1f,
        expanded: Boolean = true,
        style: VisualStyle = VisualStyle.LiquidGlass,
        skin: TetherSkin = TetherSkin.StudioDark,
        rtl: Boolean = false,
    ) {
        val session = ExpandedFixtures.idle.copy(name = name, status = status)
        rule.setContent {
            TetherTheme(choiceFor(skin), style = style) {
                tokens = LocalTetherTokens.current
                view = LocalView.current
                CompositionLocalProvider(
                    LocalDensity provides Density(LocalDensity.current.density, scale),
                    LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr,
                ) {
                    LiveUnlessProvided(session) {
                        Row(Modifier.requiredSize(width.dp, 200.dp)) {
                            Spacer(Modifier.width(rail.dp))
                            Box(Modifier.width((width - rail).dp)) {
                                WorkspaceHeader(
                                    session = session, workspaceName = workspace, telemetryOpen = false, linksOpen = false, onToggleTelemetry = {}, onToggleLinks = {},
                                    actions = WorkspaceHeaderActions({}, {}, {}, {}, {}),
                                    gauge = expandedSlots().gauge, expanded = expanded, dial = if (expanded) expandedSlots().dial else null,
                                    badge = if (badge) ({ Text("DeepSeek peak", modifier = Modifier.testTag("badge")) }) else null,
                                )
                            }
                        }
                    }
                }
            }
        }
        rule.waitForIdle()
    }

    /** The drawn node: a step the header only measured, and a "/" it left out, are composed but never placed. */
    fun node(tag: String) = rule.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().firstOrNull(::placed)
    private fun placed(n: SemanticsNode) = generateSequence<LayoutInfo>(n.layoutInfo) { it.parentInfo }.all { it.isPlaced }
    fun box(tag: String): Rect? = node(tag)?.boundsInRoot
    fun layout(tag: String): TextLayoutResult? = node(tag)?.let { n ->
        mutableListOf<TextLayoutResult>().also { n.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(it) }.firstOrNull()
    }

    /** The text drawn for [full] under [tag]; "" where nothing is. */
    fun shown(tag: String, full: String): String {
        if ((box(tag)?.width ?: 0f) < 1f) return ""
        val l = layout(tag) ?: return ""
        return if (l.isLineEllipsized(0)) full.take(l.getLineEnd(0, visibleEnd = true)) + "…" else l.layoutInput.text.text
    }

    fun step() = when {
        rule.onAllNodesWithText("— ctx", useUnmergedTree = true).fetchSemanticsNodes().any(::placed) -> 0
        node(ShellTags.PinKey) != null -> 1
        else -> 2
    }

    /** What TalkBack walks: (text, isHeading) of every platform node with a text, by the merged tree's ids. */
    fun spoken(): List<Pair<String, Boolean>> {
        val provider = view.accessibilityNodeProvider
        return rule.onAllNodes(androidx.compose.ui.test.SemanticsMatcher("any") { true }).fetchSemanticsNodes()
            .mapNotNull { n -> provider.createAccessibilityNodeInfo(n.id) }
            .filter { !it.text.isNullOrEmpty() }.map { it.text.toString() to it.isHeading }
    }
}

/**
 * ta-5dzh (GH #327; owner ruling 2026-12-23 "same as the web"): the expanded header's ladder with "th-plain /" before the session
 * name, every cell of option A's print (receipts/dzh-cells.md, column A): the clock leaves first, then S1, S2, as before; the
 * floor is the workspace's first grapheme and "…" with its "/", and the session name has no minimum. "" = nothing is drawn.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w1400dp-h900dp-mdpi")
class HeaderWorkspaceNameGridTest(
    private val w: Int, private val rail: Float, private val status: String, private val badge: Boolean, private val scale: Float,
    private val step: Int, private val dial: Boolean, private val session: String, private val workspace: String,
) {
    @get:Rule val rule = createComposeRule()

    @Test fun theSessionNameYieldsFirstAndEntirelyThenTheWorkspace() {
        val h = NameHost(rule)
        h.show("th-plain", width = w, rail = rail, status = status, badge = badge, scale = scale)
        val s = h.shown(HeaderTitleTextTag, "Approval fixture")
        val ws = h.shown(HeaderWorkspaceTextTag, "th-plain")
        assertEquals("step, dial, session name, workspace name", listOf(step, dial, session, workspace), listOf(h.step(), h.node(ShellTags.Dial) != null, s, ws))
        if (s.isNotEmpty()) assertEquals("the session name is drawn only beside the whole workspace name", "th-plain", ws)
    }

    companion object {
        private fun c(w: Int, rail: Float, status: String, badge: Boolean, scale: Float, step: Int, dial: Boolean, session: String, workspace: String) =
            arrayOf<Any>(w, rail, status, badge, scale, step, dial, session, workspace)

        @JvmStatic @ParameterizedRobolectricTestRunner.Parameters(name = "w{0} rail{1} {2} badge={3} x{4}")
        fun params(): List<Array<Any>> = listOf(
            c(768, 272.0f, "waiting", false, 1.0f, 0, false, "Approva…", "th-plain"),
            c(768, 272.0f, "waiting", false, 1.3f, 0, false, "A…", "th-plain"),
            c(768, 272.0f, "waiting", false, 2.0f, 1, false, "", "th-…"),
            c(768, 272.0f, "waiting", true, 1.0f, 2, false, "", "th-pl…"),
            c(768, 272.0f, "waiting", true, 1.3f, 2, false, "", "t…"),
            c(768, 272.0f, "waiting", true, 2.0f, 2, false, "", ""),
            c(768, 272.0f, "ready", false, 1.0f, 0, true, "", "th-…"),
            c(768, 272.0f, "ready", false, 1.3f, 0, false, "Appr…", "th-plain"),
            c(768, 272.0f, "ready", false, 2.0f, 0, false, "", "th…"),
            c(768, 272.0f, "ready", true, 1.0f, 1, false, "", "t…"),
            c(768, 272.0f, "ready", true, 1.3f, 2, false, "", "th…"),
            c(768, 272.0f, "ready", true, 2.0f, 2, false, "", ""),
            c(768, 307.2f, "waiting", false, 1.0f, 0, false, "A…", "th-plain"),
            c(768, 307.2f, "waiting", false, 1.3f, 0, false, "", "th-pl…"),
            c(768, 307.2f, "waiting", false, 2.0f, 2, false, "", "th-pl…"),
            c(768, 307.2f, "waiting", true, 1.0f, 2, false, "", "t…"),
            c(768, 307.2f, "waiting", true, 1.3f, 2, false, "", ""),
            c(768, 307.2f, "waiting", true, 2.0f, 2, false, "", ""),
            c(768, 307.2f, "ready", false, 1.0f, 0, false, "Appro…", "th-plain"),
            c(768, 307.2f, "ready", false, 1.3f, 0, false, "A…", "th-plain"),
            c(768, 307.2f, "ready", false, 2.0f, 1, false, "", "th-…"),
            c(768, 307.2f, "ready", true, 1.0f, 2, false, "", "th-…"),
            c(768, 307.2f, "ready", true, 1.3f, 2, false, "", "t…"),
            c(768, 307.2f, "ready", true, 2.0f, 2, false, "", ""),
            c(768, 320.0f, "waiting", false, 1.0f, 0, false, "A…", "th-plain"),
            c(768, 320.0f, "waiting", false, 1.3f, 0, false, "", "th-…"),
            c(768, 320.0f, "waiting", false, 2.0f, 2, false, "", "th-p…"),
            c(768, 320.0f, "waiting", true, 1.0f, 2, false, "", "t…"),
            c(768, 320.0f, "waiting", true, 1.3f, 2, false, "", ""),
            c(768, 320.0f, "waiting", true, 2.0f, 2, false, "", ""),
            c(768, 320.0f, "ready", false, 1.0f, 0, false, "App…", "th-plain"),
            c(768, 320.0f, "ready", false, 1.3f, 0, false, "A…", "th-plain"),
            c(768, 320.0f, "ready", false, 2.0f, 1, false, "", "th…"),
            c(768, 320.0f, "ready", true, 1.0f, 2, false, "", "th…"),
            c(768, 320.0f, "ready", true, 1.3f, 2, false, "", ""),
            c(768, 320.0f, "ready", true, 2.0f, 2, false, "", ""),
            c(1024, 272.0f, "waiting", false, 1.0f, 0, true, "Approval fixture", "th-plain"),
            c(1024, 272.0f, "waiting", false, 1.3f, 0, true, "Approval fixture", "th-plain"),
            c(1024, 272.0f, "waiting", false, 2.0f, 0, true, "A…", "th-plain"),
            c(1024, 272.0f, "waiting", true, 1.0f, 0, true, "Approval fixtu…", "th-plain"),
            c(1024, 272.0f, "waiting", true, 1.3f, 0, true, "A…", "th-plain"),
            c(1024, 272.0f, "waiting", true, 2.0f, 0, false, "", "th-…"),
            c(1024, 272.0f, "ready", false, 1.0f, 0, true, "Approval fixture", "th-plain"),
            c(1024, 272.0f, "ready", false, 1.3f, 0, true, "Approval fixture", "th-plain"),
            c(1024, 272.0f, "ready", false, 2.0f, 0, true, "Ap…", "th-plain"),
            c(1024, 272.0f, "ready", true, 1.0f, 0, true, "Approval fixture", "th-plain"),
            c(1024, 272.0f, "ready", true, 1.3f, 0, true, "App…", "th-plain"),
            c(1024, 272.0f, "ready", true, 2.0f, 0, false, "A…", "th-plain"),
            c(1024, 307.2f, "waiting", false, 1.0f, 0, true, "Approval fixture", "th-plain"),
            c(1024, 307.2f, "waiting", false, 1.3f, 0, true, "Approval fixture", "th-plain"),
            c(1024, 307.2f, "waiting", false, 2.0f, 0, true, "", "th-p…"),
            c(1024, 307.2f, "waiting", true, 1.0f, 0, true, "Approv…", "th-plain"),
            c(1024, 307.2f, "waiting", true, 1.3f, 0, true, "", "th-p…"),
            c(1024, 307.2f, "waiting", true, 2.0f, 1, false, "", "th-…"),
            c(1024, 307.2f, "ready", false, 1.0f, 0, true, "Approval fixture", "th-plain"),
            c(1024, 307.2f, "ready", false, 1.3f, 0, true, "Approval fixture", "th-plain"),
            c(1024, 307.2f, "ready", false, 2.0f, 0, true, "A…", "th-plain"),
            c(1024, 307.2f, "ready", true, 1.0f, 0, true, "Approval fix…", "th-plain"),
            c(1024, 307.2f, "ready", true, 1.3f, 0, true, "A…", "th-plain"),
            c(1024, 307.2f, "ready", true, 2.0f, 0, false, "", "th-…"),
            c(1024, 320.0f, "waiting", false, 1.0f, 0, true, "Approval fixture", "th-plain"),
            c(1024, 320.0f, "waiting", false, 1.3f, 0, true, "Approval fixtu…", "th-plain"),
            c(1024, 320.0f, "waiting", false, 2.0f, 0, true, "", "th-…"),
            c(1024, 320.0f, "waiting", true, 1.0f, 0, true, "Appr…", "th-plain"),
            c(1024, 320.0f, "waiting", true, 1.3f, 0, true, "", "th…"),
            c(1024, 320.0f, "waiting", true, 2.0f, 1, false, "", "th-…"),
            c(1024, 320.0f, "ready", false, 1.0f, 0, true, "Approval fixture", "th-plain"),
            c(1024, 320.0f, "ready", false, 1.3f, 0, true, "Approval fixture", "th-plain"),
            c(1024, 320.0f, "ready", false, 2.0f, 0, true, "A…", "th-plain"),
            c(1024, 320.0f, "ready", true, 1.0f, 0, true, "Approval …", "th-plain"),
            c(1024, 320.0f, "ready", true, 1.3f, 0, true, "", "th-pl…"),
            c(1024, 320.0f, "ready", true, 2.0f, 0, false, "", "th…"),
            c(1280, 272.0f, "waiting", false, 1.0f, 0, true, "Approval fixture", "th-plain"),
            c(1280, 272.0f, "waiting", false, 1.3f, 0, true, "Approval fixture", "th-plain"),
            c(1280, 272.0f, "waiting", false, 2.0f, 0, true, "Approval fixture", "th-plain"),
            c(1280, 272.0f, "waiting", true, 1.0f, 0, true, "Approval fixture", "th-plain"),
            c(1280, 272.0f, "waiting", true, 1.3f, 0, true, "Approval fixture", "th-plain"),
            c(1280, 272.0f, "waiting", true, 2.0f, 0, true, "Ap…", "th-plain"),
            c(1280, 272.0f, "ready", false, 1.0f, 0, true, "Approval fixture", "th-plain"),
            c(1280, 272.0f, "ready", false, 1.3f, 0, true, "Approval fixture", "th-plain"),
            c(1280, 272.0f, "ready", false, 2.0f, 0, true, "Approval fixture", "th-plain"),
            c(1280, 272.0f, "ready", true, 1.0f, 0, true, "Approval fixture", "th-plain"),
            c(1280, 272.0f, "ready", true, 1.3f, 0, true, "Approval fixture", "th-plain"),
            c(1280, 272.0f, "ready", true, 2.0f, 0, true, "Approv…", "th-plain"),
            c(1280, 307.2f, "waiting", false, 1.0f, 0, true, "Approval fixture", "th-plain"),
            c(1280, 307.2f, "waiting", false, 1.3f, 0, true, "Approval fixture", "th-plain"),
            c(1280, 307.2f, "waiting", false, 2.0f, 0, true, "Approval fixture", "th-plain"),
            c(1280, 307.2f, "waiting", true, 1.0f, 0, true, "Approval fixture", "th-plain"),
            c(1280, 307.2f, "waiting", true, 1.3f, 0, true, "Approval fixture", "th-plain"),
            c(1280, 307.2f, "waiting", true, 2.0f, 0, true, "A…", "th-plain"),
            c(1280, 307.2f, "ready", false, 1.0f, 0, true, "Approval fixture", "th-plain"),
            c(1280, 307.2f, "ready", false, 1.3f, 0, true, "Approval fixture", "th-plain"),
            c(1280, 307.2f, "ready", false, 2.0f, 0, true, "Approval fixture", "th-plain"),
            c(1280, 307.2f, "ready", true, 1.0f, 0, true, "Approval fixture", "th-plain"),
            c(1280, 307.2f, "ready", true, 1.3f, 0, true, "Approval fixture", "th-plain"),
            c(1280, 307.2f, "ready", true, 2.0f, 0, true, "App…", "th-plain"),
            c(1280, 320.0f, "waiting", false, 1.0f, 0, true, "Approval fixture", "th-plain"),
            c(1280, 320.0f, "waiting", false, 1.3f, 0, true, "Approval fixture", "th-plain"),
            c(1280, 320.0f, "waiting", false, 2.0f, 0, true, "Approval fixture", "th-plain"),
            c(1280, 320.0f, "waiting", true, 1.0f, 0, true, "Approval fixture", "th-plain"),
            c(1280, 320.0f, "waiting", true, 1.3f, 0, true, "Approval fixture", "th-plain"),
            c(1280, 320.0f, "waiting", true, 2.0f, 0, true, "A…", "th-plain"),
            c(1280, 320.0f, "ready", false, 1.0f, 0, true, "Approval fixture", "th-plain"),
            c(1280, 320.0f, "ready", false, 1.3f, 0, true, "Approval fixture", "th-plain"),
            c(1280, 320.0f, "ready", false, 2.0f, 0, true, "Approval fixture", "th-plain"),
            c(1280, 320.0f, "ready", true, 1.0f, 0, true, "Approval fixture", "th-plain"),
            c(1280, 320.0f, "ready", true, 1.3f, 0, true, "Approval fixture", "th-plain"),
            c(1280, 320.0f, "ready", true, 2.0f, 0, true, "Ap…", "th-plain"),
        )
    }
}

/** The look, the "/" and what a screen reader gets. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w1400dp-h900dp-mdpi")
class HeaderWorkspaceNameTest {
    @get:Rule val rule = createComposeRule()
    private val h by lazy { NameHost(rule) }

    private fun assertWebType() {
        val ws = h.layout(HeaderWorkspaceTextTag)!!.layoutInput.style
        assertEquals("studio.css:1971 font-size 1rem", 16f, ws.fontSize.value, 0.01f)
        assertEquals("studio.css:1972 font-weight 740", FontWeight(740), ws.fontWeight)
        assertEquals("studio.css:1973 letter-spacing -0.025em", (-0.025).em, ws.letterSpacing)
        assertEquals("--white", h.tokens.white, ws.color)
        val s = h.layout(HeaderTitleTextTag)!!.layoutInput.style
        assertEquals("studio.css:1983 font-size 0.85rem", 13.6f, s.fontSize.value, 0.01f)
        assertEquals("studio.css:1984 font-weight 400", FontWeight(400), s.fontWeight)
        assertTrue("studio.css:1985 letter-spacing 0 (${s.letterSpacing})", s.letterSpacing.isUnspecified || s.letterSpacing.value == 0f)
        assertEquals("--white", h.tokens.white, s.color)
        val a = h.box(HeaderWorkspaceTextTag)!!
        val sep = h.box(HeaderWorkspaceSepTag)!!
        val b = h.box(HeaderTitleTextTag)!!
        // The row's gap is space-md (12), less the "/"'s margin-inline -0.15rem (2.4): 9.6 on each side.
        assertEquals("gap before the /", 9.6f, sep.left - a.right, 0.7f)
        assertEquals("gap after the /", 9.6f, b.left - sep.right, 0.7f)
        assertEquals("content starts at the header's padding", 300f, a.left, 0.5f)
    }

    @Test fun theWorkspaceLeadsInTheWebsTypeInGlass() { h.show("th-plain"); assertWebType() }

    @Test fun theWorkspaceLeadsInTheWebsTypeInClassic() { h.show("th-plain", style = VisualStyle.Classic); assertWebType() }

    @Test fun withoutAWorkspaceNameThereIsNoSeparatorAndTheHeaderIsAsBefore() {
        h.show(null)
        assertEquals(null, h.node(HeaderWorkspaceTextTag)); assertEquals("no / without a workspace", null, h.node(HeaderWorkspaceSepTag))
        val s = h.layout(HeaderTitleTextTag)!!.layoutInput.style
        assertEquals(17.92f, s.fontSize.value, 0.01f); assertEquals(FontWeight(740), s.fontWeight)
        assertEquals(300f, h.box(HeaderTitleTextTag)!!.left, 0.5f)
    }

    @Test fun aBlankWorkspaceNameIsNoWorkspaceName() {
        h.show(" ")
        assertEquals(null, h.node(HeaderWorkspaceTextTag)); assertEquals(null, h.node(HeaderWorkspaceSepTag))
    }

    /** x2.0 with the badge at 768: not even the last step leaves the workspace a letter, so its "/" is not left standing alone. */
    @Test fun theSeparatorNeverStandsWithoutADrawnWorkspace() {
        h.show("th-plain", width = 768, badge = true, scale = 2f)
        assertEquals("", h.shown(HeaderWorkspaceTextTag, "th-plain"))
        assertEquals("no / on its own", null, h.node(HeaderWorkspaceSepTag))
        assertEquals("both names are still read", listOf("th-plain, Approval fixture" to true), names())
    }

    /** The full-coverage ink inside the "/"'s box: the pixel farthest from the box corner's ground. */
    private fun assertSeparatorIsMuted(skin: TetherSkin, style: VisualStyle) {
        h.show("th-plain", skin = skin, style = style)
        assertNotEquals("the two colours must differ for this to tell them apart", h.tokens.white, h.tokens.muted)
        val box = h.box(HeaderWorkspaceSepTag)!!
        val px = rule.onRoot().captureToImage().toPixelMap()
        val ground = px[box.left.toInt(), box.top.toInt()]
        fun far(a: Color, b: Color) = maxOf(abs(a.red - b.red), abs(a.green - b.green), abs(a.blue - b.blue))
        var ink = ground
        for (x in box.left.toInt() until box.right.toInt()) for (y in box.top.toInt() until box.bottom.toInt()) {
            if (far(px[x, y], ground) > far(ink, ground)) ink = px[x, y]
        }
        assertTrue("studio.css: the / is --muted ${h.tokens.muted}, drawn $ink", far(ink, h.tokens.muted) <= 3f / 255f)
    }

    @Config(qualifiers = "w1400dp-h900dp-xxhdpi")
    @Test fun theSeparatorIsMutedInLightGlass() = assertSeparatorIsMuted(TetherSkin.Studio, VisualStyle.LiquidGlass)

    @Config(qualifiers = "w1400dp-h900dp-xxhdpi")
    @Test fun theSeparatorIsMutedInDarkGlass() = assertSeparatorIsMuted(TetherSkin.StudioDark, VisualStyle.LiquidGlass)

    @Config(qualifiers = "w1400dp-h900dp-xxhdpi")
    @Test fun theSeparatorIsMutedInLightClassic() = assertSeparatorIsMuted(TetherSkin.Studio, VisualStyle.Classic)

    @Config(qualifiers = "w1400dp-h900dp-xxhdpi")
    @Test fun theSeparatorIsMutedInDarkClassic() = assertSeparatorIsMuted(TetherSkin.StudioDark, VisualStyle.Classic)

    /** RTL: the row is mirrored, workspace rightmost, then "/", then the session name, with the same gaps. */
    @Test fun inRtlTheWorkspaceSeparatorAndSessionNameStandMirrored() {
        h.show("th-plain", status = "ready", rtl = true)
        val ws = h.box(HeaderWorkspaceTextTag)!!
        val sep = h.box(HeaderWorkspaceSepTag)!!
        val title = h.box(HeaderTitleTextTag)!!
        assertEquals("starts at the header's right padding (1280 - 272 - 28)", 980f, ws.right, 0.5f)
        assertEquals("gap between the workspace and the /", 9.6f, ws.left - sep.right, 0.7f)
        assertEquals("gap between the / and the session name", 9.6f, sep.left - title.right, 0.7f)
        assertTrue("the session name is drawn", title.width >= 1f)
    }

    private fun names() = h.spoken().filter { "th-plain" in it.first || "Approval" in it.first || it.first == "/" }

    @Test fun thePhoneHeaderHasNoWorkspaceName() {
        h.show("th-plain", width = 412, rail = 0f, expanded = false)
        assertEquals(null, h.node(HeaderWorkspaceTextTag)); assertEquals(null, h.node(HeaderWorkspaceSepTag))
        val s = h.layout(HeaderTitleTextTag)!!.layoutInput.style
        assertEquals(14.8f, s.fontSize.value, 0.01f); assertEquals(FontWeight(740), s.fontWeight)
    }

    /** The web: a span, an aria-hidden "/", an h1. */
    @Test fun bothNamesAreReadTheSessionAsTheHeadingAndTheSeparatorNot() {
        h.show("th-plain")
        assertEquals(listOf("th-plain" to false, "Approval fixture" to true), names())
    }

    /** 768 ready: the session name is drawn at 0 width; the web's h1 keeps its text there, so the app reads it from the "/". */
    @Test fun aSessionNameThatIsNotDrawnIsStillRead() {
        h.show("th-plain", width = 768, status = "ready")
        assertEquals("the cell draws no session name", "", h.shown(HeaderTitleTextTag, "Approval fixture"))
        assertEquals(listOf("th-plain" to false, "Approval fixture" to true), names())
    }

    /** A cut name keeps its first grapheme whole; a name narrower than that and "…" is never cut. */
    @Test fun aLongWorkspaceIsCutToItsFirstGraphemeAtTheLeast() {
        val long = "e\u0301-a-very-long-workspace-directory-name"
        h.show(long, width = 768, status = "ready")
        val shown = h.shown(HeaderWorkspaceTextTag, long)
        assertTrue("cut, with the whole first grapheme: $shown", shown.startsWith("e\u0301") && shown.endsWith("…"))
        assertEquals("", h.shown(HeaderTitleTextTag, "Approval fixture"))
    }

    @Test fun aOneLetterWorkspaceIsWhole() {
        h.show("a", width = 768, badge = true)
        assertEquals("a", h.shown(HeaderWorkspaceTextTag, "a"))
    }

    /** dashboard.tsx:2644: the deepest sidebar workspace holding the cwd (kept ones, then the current one), else the cwd. */
    @Test fun theNameIsTheSidebarWorkspacesNotTheRootFoldersName() {
        fun settings(vararg pinned: String) = ServerMessage.ServerSettings(JsonObject(mapOf("pinnedWorkspaces" to JsonArray(pinned.map(::JsonPrimitive)))), emptyMap(), false, emptyList(), JsonObject(emptyMap()))
        val prefs = TetherPreferences.Default
        assertEquals("tether", sessionWorkspaceName("/home/u/git/tether/lib/x", null, settings("/home/u/git", "/home/u/git/tether"), prefs, "/home/u"))
        assertEquals("git", sessionWorkspaceName("/home/u/git/other", "/home/u/git", null, prefs, "/home/u"))
        assertEquals("no listed workspace holds it: the folder itself", "scratch", sessionWorkspaceName("/tmp/scratch", null, null, prefs, "/home/u"))
        assertNotNull(sessionWorkspaceName("/", null, null, prefs, null).takeIf { it == "Root" })
    }
}

/** The shell hands the header the session's workspace (dashboard.tsx:2644). */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w1280dp-h800dp-mdpi")
class HeaderWorkspaceNameShellTest {
    @get:Rule val rule = createComposeRule()

    @Test fun theExpandedShellNamesTheSessionsWorkspace() {
        val session: AgentSession = ExpandedFixtures.idle
        rule.setContent { ExpandedShellUnderTest(TetherSkin.StudioDark, PhoneShellState(), session) }
        rule.waitForIdle()
        val text = rule.onAllNodesWithTag(HeaderWorkspaceTextTag, useUnmergedTree = true).fetchSemanticsNodes().single().config[SemanticsProperties.Text].joinToString("")
        assertEquals("parity-app", text)
    }
}

/** The real MainShell wiring: the header names the session's sidebar workspace, not the session's folder. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w1280dp-h800dp-mdpi")
class HeaderWorkspaceNameMainShellTest {
    @get:Rule val rule = createComposeRule()

    private class Client(base: ShellConsentClient, pinned: List<String>) : TetherClient by base {
        override val serverSettings = MutableStateFlow<ServerMessage.ServerSettings?>(
            ServerMessage.ServerSettings(JsonObject(mapOf("pinnedWorkspaces" to JsonArray(pinned.map(::JsonPrimitive)))), emptyMap(), false, emptyList(), JsonObject(emptyMap())),
        )
    }

    private fun drawnWorkspace(cwd: String, vararg pinned: String): String {
        val session = AgentSession(id = "s1", provider = "claude", name = "Wired", cwd = cwd, status = "ready", startedAt = 1, updatedAt = 1)
        val base = ShellConsentClient().also { it.show(session, freshTree()) }
        val vm = TetherViewModel(Client(base, pinned.toList()))
        vm.selectSession("s1")
        val prefs = UiPrefs(ApplicationProvider.getApplicationContext())
        val window = object : WindowInfo {
            override val isWindowFocused: Boolean get() = true
            override val containerSize: IntSize get() = IntSize(1280, 800)
        }
        rule.setContent { TetherTheme { CompositionLocalProvider(LocalWindowInfo provides window) { MainShell(vm, prefs) } } }
        rule.waitForIdle()
        return rule.onAllNodesWithTag(HeaderWorkspaceTextTag, useUnmergedTree = true).fetchSemanticsNodes().single()
            .config[SemanticsProperties.Text].joinToString("")
    }

    @Test fun aFolderInsideAKeptWorkspaceIsNamedByTheWorkspace() {
        assertEquals("web", drawnWorkspace("/w/apps/web/src", "/w/apps/web"))
    }

    @Test fun aFolderNoListedWorkspaceHoldsIsNamedByItself() {
        assertEquals("scratch", drawnWorkspace("/tmp/scratch", "/w/apps/web"))
    }
}

/** The real MainShell wiring at phone width: the bar's status line names the folder by the same rule as the tablet header. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-mdpi")
class PhoneBarWorkspaceNameMainShellTest {
    @get:Rule val rule = createComposeRule()

    private class Client(base: ShellConsentClient, pinned: List<String>) : TetherClient by base {
        override val workspaceRoot = MutableStateFlow<String?>("/w")
        override val serverSettings = MutableStateFlow<ServerMessage.ServerSettings?>(
            ServerMessage.ServerSettings(JsonObject(mapOf("pinnedWorkspaces" to JsonArray(pinned.map(::JsonPrimitive)))), emptyMap(), false, emptyList(), JsonObject(emptyMap())),
        )
    }

    /** What the status line reads out: "<status>, <folder>". */
    private fun barLine(cwd: String, listCwd: String? = null): String {
        val session = AgentSession(id = "s1", provider = "claude", name = "Wired", cwd = cwd, listCwd = listCwd, status = "ready", startedAt = 1, updatedAt = 1)
        val base = ShellConsentClient().also { it.show(session, freshTree()) }
        val vm = TetherViewModel(Client(base, listOf("/w/apps/web")))
        vm.selectSession("s1")
        val prefs = UiPrefs(ApplicationProvider.getApplicationContext())
        val window = object : WindowInfo {
            override val isWindowFocused: Boolean get() = true
            override val containerSize: IntSize get() = IntSize(412, 915)
        }
        rule.setContent { TetherTheme { CompositionLocalProvider(LocalWindowInfo provides window) { MainShell(vm, prefs) } } }
        rule.waitForIdle()
        return rule.onAllNodesWithTag(ShellTags.SessionStatusLine, useUnmergedTree = true).fetchSemanticsNodes().single()
            .config[SemanticsProperties.ContentDescription].joinToString("")
    }

    @Test fun aSessionInAPinnedFolderIsNamedByThatFolderNotTheRoot() {
        assertEquals("web", barLine("/w/apps/web/src").substringAfter(", "))
    }

    @Test fun aFolderOutsideTheListIsNamedByItself() {
        assertEquals("scratch", barLine("/tmp/scratch").substringAfter(", "))
    }

    @Test fun aProposalSessionIsNamedByItsListHome() {
        assertEquals("web", barLine("/tmp/proposals/p-17", listCwd = "/w/apps/web").substringAfter(", "))
    }
}

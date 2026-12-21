package com.tether.app.ui.shell

import android.graphics.Rect
import android.view.View
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.tether.app.ui.theme.LocalReducedMotion
import com.tether.app.ui.theme.TetherTheme
import com.tether.app.ui.theme.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * ta-la6c (R2; topbar.tsx:408-416 + topbar.module.css:551-559): the web's clipped `role="status"` is in the browser's accessibility
 * tree. The Android hidden link status must reach the PLATFORM tree too (what TalkBack reads): this asks the view's
 * AccessibilityNodeProvider, not only the Compose semantics tree (a 0dp node is in the latter and absent from the former), and checks that a
 * link drop / recovery is a content-changed event whose source is that polite live region.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class TopbarStatusPlatformA11yTest {
    @get:Rule val rule = createComposeRule()
    private var link by mutableStateOf(LinkReadout.Connected)
    private lateinit var view: View
    private val events = mutableListOf<AccessibilityEvent>()

    private fun show() {
        rule.setContent {
            view = LocalView.current
            TetherTheme(ThemeMode.Light) {
                CompositionLocalProvider(LocalReducedMotion provides true) {
                    val actions = TopbarActions(onOpenDrawer = {}, onOpenFiles = {}, onOpenLog = {}, onLogout = {}, onOpenSettings = {}, onNavigate = {})
                    val state = TopbarState(current = TopBarDestination.Usage, link = link, wide = false, drawerKey = false, viewportWidth = 412)
                    TetherTopbar(actions, state, onToggleMenu = {}, phoneSlot = { Box(Modifier.size(40.dp).testTag("slot-probe")) })
                }
            }
        }
        rule.waitForIdle()
        val field = generateSequence<Class<*>>(view.javaClass) { it.superclass }.flatMap { it.declaredFields.asSequence() }
            .first { it.type.name.endsWith("AndroidComposeViewAccessibilityDelegateCompat") }
        field.isAccessible = true
        val delegate = field.get(view)!!
        delegate.javaClass.methods.first { it.name.startsWith("setAccessibilityForceEnabledForTesting") }.invoke(delegate, true)
        delegate.javaClass.methods.firstOrNull { it.name.startsWith("setSendRecurringAccessibilityEventsIntervalMillis") }?.invoke(delegate, 0L)
        val sink: (AccessibilityEvent) -> Boolean = { e -> events += AccessibilityEvent.obtain(e); true }
        delegate.javaClass.methods.first { it.name.startsWith("setOnSendAccessibilityEvent") }.invoke(delegate, sink)
        // The delegate diffs against the semantics it last saw: one round trip primes it, so the first real change below is a plain diff.
        link = LinkReadout.Connecting; settle(); link = LinkReadout.Connected; settle(); events.clear()
    }

    private fun platformInfo(): AccessibilityNodeInfo {
        val id = rule.onNodeWithTag(ShellTags.ConnectionStatusHidden, useUnmergedTree = true).fetchSemanticsNode().id
        val provider = view.accessibilityNodeProvider
        assertNotNull("the view has no AccessibilityNodeProvider", provider)
        val info = provider!!.createAccessibilityNodeInfo(id)
        assertNotNull("the hidden status is not in the platform accessibility tree", info)
        return info!!
    }

    private fun settle() { repeat(5) { rule.mainClock.advanceTimeBy(200); rule.waitForIdle() } }

    @Test fun theHiddenStatusReachesThePlatformTreeWithTextLiveRegionAndBounds() {
        show(); settle()
        val info = platformInfo()
        assertEquals("Secure link", info.contentDescription?.toString())
        assertEquals(View.ACCESSIBILITY_LIVE_REGION_POLITE, info.liveRegion)
        val bounds = Rect(); info.getBoundsInScreen(bounds)
        assertTrue("empty bounds $bounds", !bounds.isEmpty)
    }

    /** Every Compose node the provider reports (an id it answers null for is not in the platform tree) whose description is [word]. */
    private fun platformNodesSaying(word: String): Int {
        val ids = rule.onAllNodes(SemanticsMatcher("any") { true }, useUnmergedTree = true).fetchSemanticsNodes().map { it.id }
        val provider = view.accessibilityNodeProvider
        return ids.count { provider.createAccessibilityNodeInfo(it)?.contentDescription?.toString() == word }
    }

    /** Content-changed events whose source is a polite live region of the platform tree: what TalkBack turns into a spoken announcement. */
    private fun liveRegionEvents() = events.count { e ->
        e.eventType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED &&
            view.accessibilityNodeProvider.createAccessibilityNodeInfo(virtualId(e.sourceNodeId()))?.liveRegion == View.ACCESSIBILITY_LIVE_REGION_POLITE
    }

    private fun change(to: LinkReadout, expectEvents: Int, why: String) {
        events.clear(); link = to; settle()
        assertEquals("$why: one live-region event", expectEvents, liveRegionEvents())
        LinkReadout.entries.forEach { w -> assertEquals("$why: nodes saying ${w.word}", if (w == to) 1 else 0, platformNodesSaying(w.word)) }
    }

    /** R3 (topbar.tsx:408-416): ONE status element in every link state, one announcement per change, none while steady. */
    @Test fun oneStatusNodeAndOneAnnouncementPerChange() {
        show(); settle()
        LinkReadout.entries.forEach { w -> assertEquals("steady Connected: nodes saying ${w.word}", if (w == LinkReadout.Connected) 1 else 0, platformNodesSaying(w.word)) }
        change(LinkReadout.Reconnecting, 1, "drop")
        change(LinkReadout.Connecting, 1, "Reconnecting to Connecting")
        change(LinkReadout.Reconnecting, 1, "Connecting to Reconnecting")
        events.clear(); settle()
        assertEquals("steady down: no live-region event", 0, liveRegionEvents())
        change(LinkReadout.Connected, 1, "recovery")
        events.clear(); settle()
        assertEquals("steady up: no live-region event", 0, liveRegionEvents())
    }

    private fun AccessibilityEvent.sourceNodeId(): Long =
        AccessibilityEvent::class.java.getMethod("getSourceNodeId").invoke(this) as Long

    private fun virtualId(sourceNodeId: Long): Int = (sourceNodeId shr 32).toInt()
}

package com.tether.app.ui.settings

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.and
import com.tether.app.ui.components.TetherLayoutClass
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** D3-02 (runtime-desk-scaffold.module.css:235-265, :508-519): the list hairlines. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class RuntimeDeskHairlineTest {
    private val tmp = TemporaryFolder()
    private val store = PrefsStore(tmp)
    private val compose = createAndroidComposeRule<ComponentActivity>()

    @get:Rule val chain: RuleChain = RuleChain.outerRule(tmp).around(store).around(compose)

    private fun hairlines() = compose.onAllNodesWithTag(RuntimeDeskHairlineTag, useUnmergedTree = true)

    @Test fun everyPhoneDestinationHasALineAndEntitiesAllButTheLastOfAGroup() {
        val state = SettingsDialogState(route = RuntimeDeskRoute.Root)
        compose.setContent { SettingsUnderTest(store.prefs, state, serverSettings = ServerFixtures.binding()) }
        compose.waitUntil(5_000) { state.draft != null }
        // 7 destinations: a line under every row, the last of each group included.
        hairlines().assertCountEquals(RuntimeDeskDestinations.items.size)
        compose.onNodeWithText("Engines").performClick()
        compose.waitForIdle()
        // 6 engines (5 lines) + 3 tasks (2 lines): none under the last of a group.
        hairlines().assertCountEquals(7)
    }

    @Test fun phoneEntityRowsHaveNoGapAroundTheLine() {
        val state = SettingsDialogState(route = RuntimeDeskRoute.Root)
        compose.setContent { SettingsUnderTest(store.prefs, state, serverSettings = ServerFixtures.binding()) }
        compose.waitUntil(5_000) { state.draft != null }
        compose.onNodeWithText("Engines").performClick()
        compose.waitForIdle()
        assertRowsTouchTheLine()
    }

    private fun assertRowsTouchTheLine() {
        val a = compose.onNode(hasText("Claude Code") and hasClickAction()).fetchSemanticsNode().boundsInRoot
        val b = compose.onNode(hasText("Codex") and hasClickAction()).fetchSemanticsNode().boundsInRoot
        val line = hairlines().fetchSemanticsNodes().minBy { it.boundsInRoot.top }.boundsInRoot
        assertEquals("the line starts where the first row ends", a.bottom, line.top, 0.6f)
        assertEquals("the next row starts where the line ends", line.bottom, b.top, 0.6f)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w1024dp-h800dp-420dpi")
class RuntimeDeskHairlineExpandedTest {
    private val tmp = TemporaryFolder()
    private val store = PrefsStore(tmp)
    private val compose = createAndroidComposeRule<ComponentActivity>()

    @get:Rule val chain: RuleChain = RuleChain.outerRule(tmp).around(store).around(compose)

    @Test fun theExpandedRailHasNoDestinationLinesAndTheEntityRowsHaveNoGap() {
        val state = SettingsDialogState(route = RuntimeDeskRoute(RuntimeDeskDestinations.Engines, "claude", RuntimeDeskLevel.Detail))
        compose.setContent { SettingsUnderTest(store.prefs, state, layout = TetherLayoutClass.Expanded, serverSettings = ServerFixtures.binding()) }
        compose.waitUntil(5_000) { state.draft != null }
        compose.waitForIdle()
        // Only the entity list draws lines (5 + 2); the rail's destinations draw none.
        compose.onAllNodesWithTag(RuntimeDeskHairlineTag, useUnmergedTree = true).assertCountEquals(7)
        val a = compose.onNode(hasText("Claude Code") and hasClickAction()).fetchSemanticsNode().boundsInRoot
        val b = compose.onNode(hasText("Codex") and hasClickAction()).fetchSemanticsNode().boundsInRoot
        val line = compose.onAllNodesWithTag(RuntimeDeskHairlineTag, useUnmergedTree = true).fetchSemanticsNodes().minBy { it.boundsInRoot.top }.boundsInRoot
        assertEquals(a.bottom, line.top, 0.6f)
        assertEquals(line.bottom, b.top, 0.6f)
    }
}

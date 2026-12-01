package com.tether.app.ui.draft.launcher

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.testTag
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.compose.material3.Text
import com.tether.app.client.SelectControl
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

/** W10d-A P4: the behaviour of SegmentedEffort and LauncherSettingsGrid (spec sections 5-6, 8). */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi", fontScale = 1.3f)
class LauncherPartsBehaviourTest {
    @get:Rule val rule = createComposeRule()

    private fun show(content: @Composable () -> Unit) = rule.setContent {
        TetherTheme(TetherSkin.Studio.mode) { androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.padding(12.dp)) { content() } }
    }

    // ---- SegmentedEffort ----

    @Test fun theSegmentsAreTheModelsOwnList() {
        show { SegmentedEffort(LauncherFixtures.effort(6), null, {}) }
        rule.onAllNodesWithTag("launcher-effort-default").assertCountEquals(1)
        for (v in listOf("low", "medium", "high", "xhigh", "max")) rule.onNodeWithTag(LauncherEffortTags.segment(v)).assertExists()
        rule.onNodeWithTag(LauncherEffortTags.segment("ultra")).assertDoesNotExist()
    }

    @Test fun theLevelInForceIsSelectedAndAnnounced() {
        show { SegmentedEffort(LauncherFixtures.effort(4, value = "medium"), null, {}) }
        rule.onNodeWithTag(LauncherEffortTags.segment("medium")).assertIsSelected()
        rule.onNodeWithTag(LauncherEffortTags.segment("high")).assertIsNotSelected()
        rule.onNodeWithTag(LauncherEffortTags.segment("medium")).assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, androidx.compose.ui.semantics.Role.RadioButton))
    }

    @Test fun aTapPicksThatLevel() {
        var picked: String? = null
        show { SegmentedEffort(LauncherFixtures.effort(4), null, { picked = it }) }
        rule.onNodeWithTag(LauncherEffortTags.segment("low")).performClick()
        assertEquals("low", picked)
    }

    @Test fun everySegmentIsATouchTargetAtFontScale13() {
        show { SegmentedEffort(LauncherFixtures.effort(8), null, {}) }
        for (v in listOf("default", "off", "low", "medium", "high", "xhigh", "max", "ultra")) {
            rule.onNodeWithTag(LauncherEffortTags.segment(v)).assertHeightIsAtLeast(44.dp).assertWidthIsAtLeast(56.dp)
        }
    }

    @Test fun aPickNeverReflowsTheRow() {
        val value = mutableStateOf("low")
        show { SegmentedEffort(SelectControl(value.value, LauncherFixtures.effort(8).options), null, {}) }
        val before = rule.onNodeWithTag(LauncherEffortTags.segment("high")).getUnclippedBoundsInRoot().let { it.right - it.left }
        value.value = "high"
        rule.waitForIdle()
        val after = rule.onNodeWithTag(LauncherEffortTags.segment("high")).getUnclippedBoundsInRoot().let { it.right - it.left }
        assertEquals("the selected (600-weight) segment keeps its width", before.value, after.value, 0.5f)
    }

    @Test fun everySegmentReservesItsSemiboldWidth() {
        show { SegmentedEffort(LauncherFixtures.effort(8), null, {}) }
        rule.onAllNodesWithTag(LauncherEffortTags.Reserve, useUnmergedTree = true).assertCountEquals(8)
    }

    @Test fun noneIsAnInertFocusablePill() {
        show { SegmentedEffort(null, "This model has no effort setting", {}) }
        rule.onNodeWithTag(LauncherEffortTags.None).assertExists().assertHasNoClickAction()
        rule.onNodeWithTag(LauncherEffortTags.None).assert(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf("Effort. This model has no effort setting")))
        rule.onNodeWithTag(LauncherEffortTags.None).assertHeightIsAtLeast(44.dp)
    }

    @Test fun absentDrawsNothing() {
        show { SegmentedEffort(null, null, {}) }
        rule.onNodeWithTag(LauncherEffortTags.Group).assertDoesNotExist()
        rule.onNodeWithTag(LauncherEffortTags.None).assertDoesNotExist()
    }

    // ---- LauncherSettingsGrid ----

    @Test fun cellsFollowTheHarness() {
        fun kinds(o: com.tether.app.client.DraftSessionOptions) = launcherGridCells(o, "/w", "Local checkout", "").map { it.kind }
        assertEquals(listOf(LauncherCellKind.Workspace, LauncherCellKind.Isolation, LauncherCellKind.Mode, LauncherCellKind.Name), kinds(LauncherFixtures.claude()))
        assertEquals(listOf(LauncherCellKind.Workspace, LauncherCellKind.Isolation, LauncherCellKind.Approvals, LauncherCellKind.Name), kinds(LauncherFixtures.reasonix()))
        assertEquals(listOf(LauncherCellKind.Workspace, LauncherCellKind.Isolation, LauncherCellKind.Name), kinds(LauncherFixtures.gemini()))
    }

    @Test fun anOddLastCellTakesTheWholeRow() {
        val cells = launcherGridCells(LauncherFixtures.gemini(), "/w", "Local checkout", "")
        val rows = launcherGridRows(cells, 2)
        assertEquals(listOf(2, 1), rows.map { it.size })
        assertEquals(LauncherCellKind.Name, rows.last().single().kind)
        assertEquals(listOf(4), launcherGridRows(launcherGridCells(LauncherFixtures.claude(), "/w", "x", ""), 4).map { it.size })
    }

    @Test fun aCellOpensItsSelect() {
        val opened = mutableListOf<LauncherCellKind>()
        show { Grid(LauncherFixtures.claude(), onOpen = { opened += it }) }
        rule.onNodeWithTag(LauncherGridTags.Workspace).performClick()
        rule.onNodeWithTag(LauncherGridTags.Isolation).performClick()
        rule.onNodeWithTag(LauncherGridTags.Mode).performClick()
        assertEquals(listOf(LauncherCellKind.Workspace, LauncherCellKind.Isolation, LauncherCellKind.Mode), opened)
    }

    @Config(fontScale = 1.0f)
    @Test fun everyCellIsATargetWithAName() {
        show { Grid(LauncherFixtures.claude(), onOpen = {}) }
        for (tag in listOf(LauncherGridTags.Workspace, LauncherGridTags.Isolation, LauncherGridTags.Mode, LauncherGridTags.Name)) {
            rule.onNodeWithTag(tag).assertHeightIsAtLeast(60.dp).assertWidthIsAtLeast(44.dp)
        }
        rule.onNodeWithTag(LauncherGridTags.Workspace).assert(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf("Workspace, ~/git/tether")))
        rule.onNodeWithTag(LauncherGridTags.Workspace).assertHasClickAction()
        rule.onNodeWithTag(LauncherGridTags.Mode).assert(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf("Permission mode, Manual")))
    }

    @Test fun theNameFieldTypes() {
        var typed = ""
        show { Grid(LauncherFixtures.claude(), onName = { typed = it }) }
        rule.onNodeWithTag(LauncherGridTags.NameField).performTextInput("Sidebar")
        assertEquals("Sidebar", typed)
    }

    @Test fun theAutoChipLivesInTheModeCellAndWorktreeDetailsUnderTheGrid() {
        show {
            Grid(
                LauncherFixtures.opencode(),
                autoChip = { Text("AUTO-CHIP", modifier = androidx.compose.ui.Modifier.testTag("chip")) },
                worktreeDetails = { Text("WT-DETAILS", modifier = androidx.compose.ui.Modifier.testTag("wt")) },
            )
        }
        val mode = rule.onNodeWithTag(LauncherGridTags.Mode, useUnmergedTree = true).getUnclippedBoundsInRoot()
        val chip = rule.onNodeWithTag("chip", useUnmergedTree = true).getUnclippedBoundsInRoot()
        val grid = rule.onNodeWithTag(LauncherGridTags.Grid).getUnclippedBoundsInRoot()
        val wt = rule.onNodeWithTag("wt", useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertTrue("the chip sits inside the Mode cell", chip.top >= mode.top && chip.bottom <= mode.bottom + 0.5.dp)
        assertTrue("details are full width under the last cell", wt.top >= mode.bottom)
        assertTrue((grid.right - grid.left) > 0.dp)
    }

    @Test fun aDangerModeSaysItInWords() {
        val cell = launcherGridCells(LauncherFixtures.claude("bypassPermissions"), "/w", "Local checkout", "").first { it.kind == LauncherCellKind.Mode }
        assertTrue(cell.danger)
        assertEquals("Auto", cell.value)
    }

    @Composable
    private fun Grid(
        o: com.tether.app.client.DraftSessionOptions,
        onOpen: (LauncherCellKind) -> Unit = {},
        onName: (String) -> Unit = {},
        autoChip: (@Composable () -> Unit)? = null,
        worktreeDetails: (@Composable () -> Unit)? = null,
    ) = LauncherSettingsGrid(o, "~/git/tether", "Local checkout", "", onName, onOpen, autoChip = autoChip, worktreeDetails = worktreeDetails)
}

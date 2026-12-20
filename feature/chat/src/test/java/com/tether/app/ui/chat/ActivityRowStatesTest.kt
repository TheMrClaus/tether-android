package com.tether.app.ui.chat

import androidx.activity.ComponentActivity
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToNode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * ACTROW-a A4-A6, A8, M2: the row's state cluster is always shown (done faint with a check; running, error, denied,
 * interrupted each their own glyph, word and colour), the meta is a faint slot after the argument, the argument is head + tail,
 * and the accessible name is "<verb> <arg>[ <meta>], <state>".
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class ActivityRowStatesTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private fun inRow(label: String, tag: String) = hasTestTag(tag) and hasAnyAncestor(rowLabel(label))

    private fun show(fixture: ChatFixtures.Folded = ActivityFixtures.rows) {
        rule.showTranscript(fixture, showThinking = true, groupsOpen = true)
    }

    private fun reach(label: String) {
        rule.onNodeWithTag("chat-transcript").performScrollToNode(rowLabel(label))
    }

    private fun statusColor(label: String): Color {
        val node = rule.onNode(inRow(label, "activity-row-status"), useUnmergedTree = true).fetchSemanticsNode()
        val layouts = ArrayList<androidx.compose.ui.text.TextLayoutResult>()
        node.config.getOrNull(androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult)?.action?.invoke(layouts)
        return layouts.single().layoutInput.style.color
    }

    @Test fun aRunningRowShowsTheSpinnerAndTheWordsWithTheElapsedTime() {
        show()
        reach("Running npm test -- --watch=false, running")
        rule.onNode(rowLabel("Running npm test -- --watch=false, running · 12s")).assertExists()
        rule.onNode(inRow("Running npm test", "activity-state-running"), useUnmergedTree = true).assertExists()
        rule.onNode(hasTestTag("activity-row-status") and hasText("running · 12s") and hasAnyAncestor(rowLabel("Running npm test")), useUnmergedTree = true).assertExists()
    }

    @Test fun anErrorRowShowsTheAlertAndTheWord() {
        show()
        reach("Edited src/config.ts +1 −1, error")
        rule.onNode(inRow("Edited src/config.ts +1 −1, error", "activity-state-error"), useUnmergedTree = true).assertExists()
        rule.onNode(hasTestTag("activity-row-status") and hasText("error") and hasAnyAncestor(rowLabel("Edited src/config.ts")), useUnmergedTree = true).assertExists()
    }

    @Test fun anInterruptedRowShowsTheStopAndTheWord() {
        show()
        reach("Searched retries")
        rule.onNode(inRow("Searched retries", "activity-state-interrupted"), useUnmergedTree = true).assertExists()
        rule.onNode(hasTestTag("activity-row-status") and hasText("interrupted") and hasAnyAncestor(rowLabel("Searched retries")), useUnmergedTree = true).assertExists()
    }

    @Test fun aDoneRowIsAlwaysShownWithItsCheckAndTheWordDone() {
        show()
        reach("Ran git status, done")
        rule.onNode(inRow("Ran git status, done", "activity-row-glyph"), useUnmergedTree = true).assertExists()
        rule.onNode(inRow("Ran git status, done", "activity-row-verb"), useUnmergedTree = true).assertExists()
        rule.onNode(inRow("Ran git status, done", "activity-state-done"), useUnmergedTree = true).assertExists()
        rule.onNode(hasTestTag("activity-row-status") and hasText("done") and hasAnyAncestor(rowLabel("Ran git status, done")), useUnmergedTree = true).assertExists()
        rule.onAllNodes(inRow("Ran git status, done", "activity-row-cluster"), useUnmergedTree = true).assertCountEquals(1)
    }

    @Test fun aDeniedRowShowsTheBanAndTheWordDenied() {
        show(ActivityFixtures.kinds)
        reach("Edited src/config.ts +1 −1, denied")
        rule.onNode(inRow("Edited src/config.ts +1 −1, denied", "activity-state-denied"), useUnmergedTree = true).assertExists()
        rule.onNode(hasTestTag("activity-row-status") and hasText("denied") and hasAnyAncestor(rowLabel(", denied")), useUnmergedTree = true).assertExists()
        rule.onAllNodes(inRow(", denied", "activity-state-error"), useUnmergedTree = true).assertCountEquals(0)
    }

    @Test fun theStateWordColoursAreDistinctPerState() {
        show()
        reach("Ran git status, done")
        val done = statusColor("Ran git status, done")
        reach("Running npm test")
        val running = statusColor("Running npm test")
        reach("Edited src/config.ts +1 −1, error")
        val error = statusColor("Edited src/config.ts +1 −1, error")
        reach("Searched retries")
        val interrupted = statusColor("Searched retries")
        assertNotEquals("running is its own colour, not the muted one an interrupted row has", running, interrupted)
        assertNotEquals("done is faint, not muted", done, interrupted)
        assertNotEquals("done is faint, running is the running colour", done, running)
        assertNotEquals("running is not the error colour", running, error)
        assertNotEquals("done is not the error colour", done, error)
    }

    @Test fun theMetaIsAFaintSlotAfterTheArgumentAndPartOfTheLabel() {
        show(ActivityFixtures.kinds)
        reach("Read src/config.ts L10–29, done")
        rule.onNode(hasTestTag("activity-row-meta") and hasText("L10–29") and hasAnyAncestor(rowLabel("Read src/config.ts")), useUnmergedTree = true).assertExists()
        reach("Edited src/config.ts +1 −1, done")
        rule.onNode(hasTestTag("activity-row-meta") and hasText("+1 −1") and hasAnyAncestor(rowLabel("Edited src/config.ts +1 −1, done")), useUnmergedTree = true).assertExists()
        reach("Searched retries in src, done")
        rule.onNode(hasTestTag("activity-row-meta") and hasText("in src"), useUnmergedTree = true).assertExists()
    }

    @Test fun aPathArgumentIsHeadPlusTailAndAProseArgumentUsesTheUiFont() {
        show(ActivityFixtures.kinds)
        reach("Read src/config.ts L10–29, done")
        rule.onNode(hasTestTag("activity-row-head") and hasText("src/") and hasAnyAncestor(rowLabel("Read src/config.ts")), useUnmergedTree = true).assertExists()
        rule.onNode(hasTestTag("activity-row-tail") and hasText("config.ts") and hasAnyAncestor(rowLabel("Read src/config.ts")), useUnmergedTree = true).assertExists()
        reach("Delegated Survey every test file")
        val prose = rule.onNode(hasTestTag("activity-row-head") and hasAnyAncestor(rowLabel("Delegated Survey")), useUnmergedTree = true).fetchSemanticsNode()
        val code = rule.onNode(hasTestTag("activity-row-head") and hasAnyAncestor(rowLabel("Read src/config.ts")), useUnmergedTree = true).fetchSemanticsNode()
        fun family(n: androidx.compose.ui.semantics.SemanticsNode): androidx.compose.ui.text.font.FontFamily? {
            val out = ArrayList<androidx.compose.ui.text.TextLayoutResult>()
            n.config.getOrNull(androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult)?.action?.invoke(out)
            return out.single().layoutInput.style.fontFamily
        }
        assertNotEquals("prose is the UI face, code is mono", family(prose), family(code))
    }

    @Test fun theAccessibleLabelsAreExactForTheFourStates() {
        show(ActivityFixtures.kinds)
        for (label in listOf("Read src/config.ts L10–29, done", "Edited src/config.ts +1 −1, denied", "Delegated Survey every test file for flaky timers, done", "Called github · create_issue, done")) {
            reach(label)
            rule.onNode(rowLabel(label)).assertExists()
        }
    }

    @Test fun theRunningLabelCarriesTheElapsedTime() {
        show()
        reach("Running npm test -- --watch=false, running · 12s")
        assertEquals(1, rule.onAllNodes(rowLabel("Running npm test -- --watch=false, running · 12s")).fetchSemanticsNodes().size)
    }

    @Test fun aRowReadsItsSessionsCwdFromTheProjection() {
        // the rows board is folded on cwd /w/p: /w/p/chart.png shows relative (M2: no argument added to ChatScreen)
        show()
        reach("Read chart.png, done")
        rule.onNode(hasTestTag("activity-row-head") and hasText("") and hasAnyAncestor(rowLabel("Read chart.png")), useUnmergedTree = true).assertExists()
        rule.onNode(hasTestTag("activity-row-tail") and hasText("chart.png") and hasAnyAncestor(rowLabel("Read chart.png")), useUnmergedTree = true).assertExists()
    }
}

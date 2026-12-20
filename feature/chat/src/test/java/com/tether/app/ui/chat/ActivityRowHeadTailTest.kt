package com.tether.app.ui.chat

import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.text.TextLayoutResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** ACTROW-a A4 (studio.css:531-533): in a narrow row the folder part (head) is cut first and the file name (tail) keeps its full width. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp-420dpi")
class ActivityRowHeadTailTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private fun layout(tag: String): TextLayoutResult {
        val node = rule.onNode(hasTestTag(tag) and hasAnyAncestor(rowLabel("Read packages/some-long-package-name")), useUnmergedTree = true).fetchSemanticsNode()
        val out = ArrayList<TextLayoutResult>()
        node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(out)
        return out.single()
    }

    @Test fun aLongPathInANarrowRowKeepsTheFullFileNameAndCutsTheFolderPart() {
        rule.showTranscript(ActivityFixtures.kinds, showThinking = true, groupsOpen = true)
        rule.onNodeWithTag("chat-transcript").performScrollToNode(rowLabel("Read packages/some-long-package-name"))
        val tail = layout("activity-row-tail")
        val head = layout("activity-row-head")
        assertEquals("TheFileName.tsx", tail.layoutInput.text.text)
        assertFalse("the file name is not cut", tail.isLineEllipsized(0))
        assertTrue("the folder part is cut with an ellipsis", head.isLineEllipsized(0))
    }
}

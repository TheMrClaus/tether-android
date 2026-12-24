package com.tether.app.ui.chat

import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import com.tether.app.protocol.tree.JsObj
import com.tether.app.protocol.tree.JsStr
import com.tether.app.ui.theme.TetherSkin
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** tth-rz25 (the web's tests/approval-path-display rows): the file line of an edit card. */
@RunWith(RobolectricTestRunner::class)
class ToolPathLineTest {
    @get:Rule val rule = createComposeRule()

    private val spaced = "/home/me/my  two  spaces/a.ts"

    private fun show() {
        val input = JsObj.of("file_path" to JsStr(spaced), "content" to JsStr("x"))
        rule.setContent { ChatHost(TetherSkin.Studio) { ToolInputView("Write", input) } }
        rule.waitForIdle()
    }

    private fun SemanticsNodeInteraction.node() = fetchSemanticsNode()

    @Test @Config(qualifiers = "w390dp-h844dp-420dpi") fun onAPhoneTheTagGoesBelowThePath() {
        show()
        val path = rule.onNodeWithTag("edit-path", useUnmergedTree = true).node()
        val tag = rule.onNodeWithTag("edit-tag", useUnmergedTree = true).node()
        assertTrue("tag ${tag.boundsInRoot} is under path ${path.boundsInRoot}", tag.boundsInRoot.top >= path.boundsInRoot.bottom - 0.5f)
        val text = path.config[androidx.compose.ui.semantics.SemanticsProperties.Text].joinToString("") { it.text }
        assertTrue("both spaces are kept: $text", text.count { it == ' ' } == 4)
    }

    @Test @Config(qualifiers = "w900dp-h1200dp-320dpi") fun widerTheTagSharesThePathsRow() {
        show()
        val path = rule.onNodeWithTag("edit-path", useUnmergedTree = true).node().boundsInRoot
        val tag = rule.onNodeWithTag("edit-tag", useUnmergedTree = true).node().boundsInRoot
        assertTrue("tag $tag is beside path $path", tag.left >= path.right && tag.top < path.bottom)
    }
}

package com.tether.app.ui.chat

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.font.FontWeight
import com.tether.app.ui.theme.TetherSkin
import com.tether.app.ui.theme.VisualStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** ta-lnka: `.chat-waiting` (globals.css:6198-6205, :8929, :10665): both lines, icon and words, are --warning at weight 620, flush with the well. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w390dp-h844dp-420dpi")
class WaitingLineLookTest(private val style: VisualStyle, private val skin: TetherSkin) {
    @get:Rule val rule = createComposeRule()

    private fun check(fixture: ChatFixtures.Folded, words: String) {
        rule.setContent {
            ComposerHost(skin, style = style) {
                Composer(
                    session = ComposerFixtures.session,
                    projection = fixture.projection,
                    controls = SessionControlFixtures.claudeIdleControls,
                    serverNow = { ComposerFixtures.BUSY_NOW },
                    onSend = { _, _ -> true },
                    onInterrupt = { com.tether.app.client.InterruptResult.Sent },
                    onQueueEdit = { _, _ -> },
                    onQueueRemove = {},
                    onRequestControls = {},
                    liveness = ComposerLiveness.Live,
                )
            }
        }
        rule.waitForIdle()
        val warning = Color(if (skin.isDark) 0xFFFBBF24 else 0xFF9A4D06)
        val node = rule.onNodeWithText(words, useUnmergedTree = true).fetchSemanticsNode()
        val type = layoutOf(node).layoutInput.style
        assertEquals("the words' colour", warning, type.color)
        assertEquals("the words' weight", FontWeight(620), type.fontWeight)
        val d = rule.density.density
        val deck = rule.onNodeWithTag(ComposerTag).fetchSemanticsNode().boundsInRoot
        // The web at 390: the icon starts at the deck's 10, then 14 and the 8 gap.
        assertEquals("the words' start", 32f, (node.boundsInRoot.left - deck.left) / d, 0.6f)
        val px = rule.onNodeWithTag(ComposerTag).captureToImage().toPixelMap()
        val top = (node.boundsInRoot.top - deck.top).toInt()
        assertTrue("the icon is --warning", px.has(warning, (10 * d).toInt(), (24 * d).toInt(), top, top + (16 * d).toInt()))
    }

    @Test fun theApprovalLine() = check(ApprovalFixtures.write, "Waiting for your approval before the turn can continue.")
    @Test fun theQuestionLine() = check(ApprovalFixtures.question, "Answer the agent's question above to continue.")

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}-{1}")
        fun params(): List<Array<Any>> = everyLook()
    }
}

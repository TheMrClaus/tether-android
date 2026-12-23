package com.tether.app.ui.chat

import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import com.tether.app.ui.theme.TetherSkin
import com.tether.app.ui.theme.VisualStyle
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config

private const val APPROVAL_LINE = "Waiting for your approval before the turn can continue."
private const val QUESTION_LINE = "Answer the agent's question above to continue."

private fun ComposeContentTestRule.count(words: String) = onAllNodesWithText(words, useUnmergedTree = true).fetchSemanticsNodes().size
private fun SemanticsNodeInteraction.box() = fetchSemanticsNode().boundsInRoot

/** ta-pgcy (chat-view.tsx:4818-4823, globals.css:6198-6205): each pending kind has its own line, the approval's first, 8px apart. */
private fun ComposeContentTestRule.checkBoth(style: VisualStyle, skin: TetherSkin) {
    hostComposerLook(ApprovalFixtures.writeAndQuestion, style, skin)
    assertEquals("approval lines", 1, count(APPROVAL_LINE))
    assertEquals("question lines", 1, count(QUESTION_LINE))
    val approval = onNodeWithText(APPROVAL_LINE, useUnmergedTree = true).box()
    val question = onNodeWithText(QUESTION_LINE, useUnmergedTree = true).box()
    assertEquals("the question line starts 8dp under the approval line", 8f, (question.top - approval.bottom) / density.density, 0.6f)
    assertEquals("both lines start at the same edge", approval.left, question.left, 0.5f)
}

private fun ComposeContentTestRule.checkOne(fixture: ChatFixtures.Folded, style: VisualStyle, skin: TetherSkin, approval: Int) {
    hostComposerLook(fixture, style, skin)
    assertEquals("approval lines", approval, count(APPROVAL_LINE))
    assertEquals("question lines", 1 - approval, count(QUESTION_LINE))
}

@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w390dp-h844dp-420dpi")
class WaitingLinesPhoneTest(private val style: VisualStyle, private val skin: TetherSkin) {
    @get:Rule val rule = createComposeRule()

    @Test fun anApprovalAndAQuestionShowTwoLines() = rule.checkBoth(style, skin)
    @Test fun anApprovalAloneShowsOne() = rule.checkOne(ApprovalFixtures.write, style, skin, approval = 1)
    @Test fun aQuestionAloneShowsOne() = rule.checkOne(ApprovalFixtures.question, style, skin, approval = 0)

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}-{1}")
        fun params(): List<Array<Any>> = everyLook()
    }
}

@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w1024dp-h768dp-xhdpi")
class WaitingLinesTabletTest(private val style: VisualStyle, private val skin: TetherSkin) {
    @get:Rule val rule = createComposeRule()

    @Test fun anApprovalAndAQuestionShowTwoLines() = rule.checkBoth(style, skin)

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}-{1}")
        fun params(): List<Array<Any>> = everyLook()
    }
}

@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w390dp-h844dp-420dpi")
class WaitingLinesPhoneScreenshotTest(private val style: VisualStyle, private val skin: TetherSkin) {
    @get:Rule val rule = createComposeRule()

    @Test fun both() {
        rule.hostComposerLook(ApprovalFixtures.writeAndQuestion, style, skin)
        rule.shootComposerLook("composer-waiting-both", style, skin, "phone")
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}-{1}")
        fun params(): List<Array<Any>> = everyLook()
    }
}

/** The chat pane of a 1024 window (752 wide, as in the web captures). */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w1024dp-h768dp-xhdpi")
class WaitingLinesTabletScreenshotTest(private val style: VisualStyle, private val skin: TetherSkin) {
    @get:Rule val rule = createComposeRule()

    @Test fun both() {
        rule.hostComposerLook(ApprovalFixtures.writeAndQuestion, style, skin, width = 752.dp)
        rule.shootComposerLook("composer-waiting-both", style, skin, "tablet")
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}-{1}")
        fun params(): List<Array<Any>> = everyLook()
    }
}

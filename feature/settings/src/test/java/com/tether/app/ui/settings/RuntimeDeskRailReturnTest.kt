package com.tether.app.ui.settings

import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextLayoutResult
import com.tether.app.ui.theme.TetherSkin
import com.tether.app.ui.theme.TetherTheme
import com.tether.app.ui.theme.VisualStyle
import com.tether.app.ui.theme.mode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** ta-5p6y: the tablet rail is the web's 14.375rem and "Return to workspace" is never cut (it wraps when it must). */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w1024dp-h768dp-mdpi")
class RuntimeDeskRailReturnTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private var returned = 0

    private fun show(style: VisualStyle) {
        rule.setContent {
            TetherTheme(TetherSkin.entries.first().mode, style) {
                RuntimeDeskScaffold(
                    items = listOf(RuntimeDeskNavItem("p", "Preferences")),
                    selected = "p",
                    onSelect = {},
                    entities = emptyList(),
                    selectedEntity = null,
                    onEntity = {},
                    level = RuntimeDeskLevel.Destinations,
                    onBack = {},
                    onReturn = { returned++ },
                ) {}
            }
        }
        rule.waitForIdle()
    }

    private fun label(): TextLayoutResult {
        val node = rule.onNode(hasText("Return to workspace") and hasAnyAncestor(hasTestTag(RuntimeDeskTags.Return)), useUnmergedTree = true)
            .fetchSemanticsNode()
        val out = mutableListOf<TextLayoutResult>()
        node.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(out)
        return out.single()
    }

    /** Every letter is laid inside the label's own box. (`hasVisualOverflow` is not usable: the semantics layout reports the offered width.) */
    private fun assertWhole(l: TextLayoutResult) {
        assertFalse(l.didOverflowHeight)
        assertEquals("Return to workspace".length, l.getLineEnd(l.lineCount - 1, visibleEnd = true))
        for (line in 0 until l.lineCount) assertTrue(l.getLineRight(line) <= l.size.width + 0.5f)
    }

    private fun checkWhole(style: VisualStyle) {
        show(style)
        val row = rule.onNodeWithTag(RuntimeDeskTags.Return).fetchSemanticsNode().boundsInRoot
        assertEquals("rail 230 less 12 each side", 206f, row.width, 1f)
        assertEquals(12f, row.left, 1f)
        val l = label()
        assertEquals(1, l.lineCount)
        assertWhole(l)
        rule.onNodeWithTag(RuntimeDeskTags.Return).performClick()
        assertEquals(1, returned)
    }

    @Test fun wholeOnOneLineGlass() = checkWhole(VisualStyle.LiquidGlass)

    @Test fun wholeOnOneLineClassic() = checkWhole(VisualStyle.entries.first { it != VisualStyle.LiquidGlass })

    @Test
    @Config(qualifiers = "w1024dp-h768dp-mdpi", fontScale = 1.8f)
    fun largeTextWrapsAndIsNotCut() {
        show(VisualStyle.LiquidGlass)
        assertEquals(2, label().lineCount)
        assertWhole(label())
    }
}

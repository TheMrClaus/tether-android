package com.tether.app.ui.chat

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import com.tether.app.ui.theme.TetherTheme
import com.tether.app.ui.theme.ThemeMode
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** ta-rsgd (tth-m5ve H.3; delivery-state.ts:60 CONTINUATION_LABEL, chat-view.tsx:4279): a continuation turn says "continued after background work". */
@RunWith(RobolectricTestRunner::class)
class ContinuationLabelTest {
    @get:Rule val rule = createComposeRule()

    @Test fun theContinuationNoteUsesTheWebsLabel() {
        rule.setContent { TetherTheme(ThemeMode.Light) { ContinuationMarker() } }
        rule.onAllNodesWithText("continued after background work").assertCountEquals(1)
        rule.onAllNodesWithText("continued (background task finished)").assertCountEquals(0)
    }
}

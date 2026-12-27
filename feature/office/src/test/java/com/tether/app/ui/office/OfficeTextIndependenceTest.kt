package com.tether.app.ui.office

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import com.tether.app.ui.theme.TetherTheme
import com.tether.app.ui.theme.ThemeMode
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** AI-A1b: logic here reads structure, never the drawn words. Each case hands it other words (pt-BR) and expects the same behaviour. */
@RunWith(RobolectricTestRunner::class)
class OfficeTextIndependenceTest {
    @get:Rule val rule = createComposeRule()

    @Test fun aZoomKeyIsTaggedByIdNotName() {
        rule.setContent { TetherTheme(ThemeMode.Dark) { ZoomButton("+", "Zoom in", "Aproximar", disabled = false, pressed = false) {} } }
        rule.onNodeWithTag("office-zoom-Zoom in").assertExists()
    }
}

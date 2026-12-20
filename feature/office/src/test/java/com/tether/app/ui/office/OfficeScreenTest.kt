package com.tether.app.ui.office

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.performClick
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import com.tether.app.ui.theme.LocalReducedMotion
import com.tether.app.ui.theme.TetherSkin
import com.tether.app.ui.theme.TetherTheme
import com.tether.app.ui.theme.mode
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** L8b R11/R24/R26: the Office page, its title row and the loading note (office-view.tsx:835-854; office.module.css:4-29, 120-134). Goldens at w412dp-h915dp-420dpi (judge #3). */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class OfficeScreenTest {
    @get:Rule val rule = createComposeRule()

    private fun show(harness: String? = null, workspaceView: Boolean = false, loading: Boolean = true, onBack: () -> Unit = {}, skin: TetherSkin = TetherSkin.Studio) {
        rule.setContent {
            TetherTheme(skin.mode) { CompositionLocalProvider(LocalReducedMotion provides true) { OfficeScreen(harness, workspaceView, loading, onBack) } }
        }
    }

    @Test fun theWholeOfficeShowsTheTitleAndTheLoadingNoteAndNoBackPill() {
        show()
        rule.onNodeWithTag(OfficeTags.Title).assertIsDisplayed()
        rule.onNodeWithTag(OfficeTags.Loading).assertIsDisplayed()
        rule.onNodeWithTag(OfficeTags.BackPill).assertDoesNotExist()
    }

    // Plant: draw the note always -> red.
    @Test fun theNoteIsGoneOnceTheDataIsThere() {
        show(loading = false)
        rule.onNodeWithTag(OfficeTags.Loading).assertDoesNotExist()
    }

    // Plant: the pill does not call back -> red (B-3).
    @Test fun theHarnessOfficeHasTheBackPillAndItGoesBack() {
        var back = 0
        show(harness = "Claude", onBack = { back++ })
        rule.onNodeWithTag(OfficeTags.BackPill).assertIsDisplayed().performClick()
        assertEquals(1, back)
    }

    @Test fun theWorkspaceViewHasTheBackPill() {
        show(workspaceView = true)
        rule.onNodeWithTag(OfficeTags.BackPill).assertIsDisplayed()
    }

    @Test fun goldenLoading() {
        show()
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("src/test/screenshots/office-loading/studio-phone.png", roborazziOptions = RoborazziOptions(compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0f)))
    }

    @Test fun goldenHarnessHeader() {
        show(harness = "Claude")
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("src/test/screenshots/office-harness-header/studio-phone.png", roborazziOptions = RoborazziOptions(compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0f)))
    }
}

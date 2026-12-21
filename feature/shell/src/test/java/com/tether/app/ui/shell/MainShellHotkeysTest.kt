package com.tether.app.ui.shell

import androidx.compose.ui.test.ExperimentalTestApi
import com.tether.app.ui.draft.DraftComposerTags
import com.tether.app.ui.search.GlobalSearchTags
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * ta-5a1w through MainShell (keys verify F1): an open in-tree overlay stands the single-key map aside (dashboard.tsx:1403-1445
 * globalHotkeyIgnored "a dialog is open"): `n` opens the New session draft on a plain screen and does nothing over the global
 * search. Plant: `globalSearchOpen = false` at the hotkeysStandAside call in MainShell. The Usage page cannot be covered here: it holds
 * nothing focusable, so no key reaches the shell over it in either state (a planted `usageOpen = false` stays green).
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w1200dp-h1000dp-mdpi")
@OptIn(ExperimentalTestApi::class)
class MainShellHotkeysTest : NavigationBase(1200, 1000) {
    /** Imitates the device: a typing key takes the view root out of touch mode and into the default focus. */
    private fun leaveTouchMode() {
        rule.waitForIdle()
        rule.runOnUiThread { rule.activity.findViewById<android.view.View>(android.R.id.content).restoreDefaultFocus() }
        // Any key flips Compose to keyboard input mode (so a clickable may take focus), as on a device.
        rule.runOnUiThread {
            for (action in intArrayOf(android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.ACTION_UP)) {
                rule.activity.dispatchKeyEvent(android.view.KeyEvent(action, android.view.KeyEvent.KEYCODE_SHIFT_LEFT))
            }
        }
        rule.waitForIdle()
    }

    private fun pressN() {
        rule.waitForIdle()
        rule.runOnUiThread {
            for (action in intArrayOf(android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.ACTION_UP)) {
                rule.activity.dispatchKeyEvent(android.view.KeyEvent(action, android.view.KeyEvent.KEYCODE_N))
            }
        }
        rule.waitForIdle()
    }

    @Test fun nOpensTheDraftOnAPlainScreen() {
        launch()
        onOverview()
        leaveTouchMode()
        pressN()
        awaitTag(DraftComposerTags.Sheet)
    }

    @Test fun nDoesNothingOverTheGlobalSearch() {
        launch()
        onOverview()
        rule.runOnUiThread { vm.openGlobalSearch() }
        awaitTag(GlobalSearchTags.Dialog)
        leaveTouchMode()
        pressN()
        assertFalse("the global search stands the keys aside", vm.draftOpen.value || exists(DraftComposerTags.Sheet))
        assertTrue(exists(GlobalSearchTags.Dialog))
    }
}

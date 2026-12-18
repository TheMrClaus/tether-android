package com.tether.app.ui.draft.launcher

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import com.tether.app.client.DraftComposerModel
import com.tether.app.client.DraftSessionOptions
import com.tether.app.ui.components.FixedKeyboardInset
import com.tether.app.ui.components.LocalKeyboardInset
import com.tether.app.ui.components.TetherLayoutClass
import com.tether.app.ui.draft.DraftComposerFrame
import com.tether.app.ui.draft.DraftComposerTags
import com.tether.app.ui.draft.DraftFixtures
import com.tether.app.ui.draft.DraftOptionsTags
import com.tether.app.ui.draft.DraftSheetActions
import com.tether.app.ui.draft.DraftSheetInputs
import com.tether.app.ui.draft.DraftTestClient
import com.tether.app.ui.draft.ModelBrowserTags
import com.tether.app.ui.draft.draftBrowserInputs
import com.tether.app.ui.draft.workspaceQuickPicks
import com.tether.app.ui.prefs.InMemoryDraftStore
import com.tether.app.ui.theme.TetherSkin
import com.tether.app.ui.theme.TetherTheme
import com.tether.app.ui.theme.ThemeMode
import com.tether.app.ui.theme.mode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import androidx.compose.ui.test.performScrollToNode
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs

/** D1-24..D1-29: the launcher as the web phone draws it (draft-composer.tsx, harness-strip.tsx, handover-ui.ts). */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class LauncherWebParityTest : LauncherDesignBase() {
    private fun textOf(tag: String): String {
        val out = StringBuilder()
        fun walk(n: androidx.compose.ui.semantics.SemanticsNode) {
            n.config.getOrNull(SemanticsProperties.Text)?.forEach { out.append(it.text) }
            n.children.forEach(::walk)
        }
        rule.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().forEach(::walk)
        return out.toString()
    }

    @Test fun thePhoneHeadKeepsTheSubtitle() {
        showWith(build())
        assertTrue("the subtitle is on the phone", exists(DraftComposerTags.Subtitle))
        assertEquals("Choose harness, account, model and folder, then send the first message.", textOf(DraftComposerTags.Subtitle))
    }

    @Test fun theAttachKeyIsLabelledAndTheHintFollows() {
        showWith(build())
        assertEquals("Attach file", textOf(DraftComposerTags.Attach))
        assertEquals("Paste image", textOf(DraftComposerTags.PasteHint))
    }

    @Test fun noReadinessLineIsDrawnWhileLaunchIsDisabled() {
        showWith(build(text = ""))
        assertFalse(exists("draft-readiness"))
        assertFalse(exists("draft-readiness-line"))
    }

    @Test fun theNameCellSaysSessionNameAndTheWebsPlaceholder() {
        showWith(build())
        assertEquals("Session name", LauncherNameSpec().label)
        assertEquals("Leave empty to name it automatically", LauncherNameSpec().placeholder)
        assertTrue(textOf(DraftComposerTags.NameRow).contains("Session name", ignoreCase = true))
    }

    @Test fun theIsolationCellEndsWithItsOffToken() {
        showWith(build())
        assertEquals("OFF", textOf(LauncherGridTags.IsolationState))
    }

    @Test fun theHarnessBlockCarriesTheConfiguredCaption() {
        showWith(build())
        assertTrue(textOf(DraftComposerTags.HarnessCaption).endsWith("configured"))
    }
}

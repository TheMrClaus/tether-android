package com.tether.app.ui.chat

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import com.tether.app.protocol.helpers.NewSinceDivider
import com.tether.app.ui.theme.TetherSkin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** chat-view.tsx:4562-4563: role=separator, aria-label, the visible label aria-hidden. Compose has no separator role: no role at all, never "image". */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class NewSinceSemanticsTest {
    @get:Rule val rule = createComposeRule()

    @Test fun theDividerIsOneLabelledNodeAndNeverAnImage() {
        rule.setContent { ChatHost(TetherSkin.Studio) { NewSinceRow() } }
        val config = rule.onNodeWithTag(NEW_SINCE_TAG).fetchSemanticsNode().config
        assertEquals(listOf(NewSinceDivider.LABEL), config[SemanticsProperties.ContentDescription])
        assertFalse("no image announcement", config.contains(SemanticsProperties.Role))
        assertFalse("the visible label is hidden from the tree", config.contains(SemanticsProperties.Text))
    }

    @Test fun theDividerIsNeverSelectableText() {
        // ChatTranscript.kt selectableText: the divider is a separator, not copyable text.
        assertFalse(ChatItem.NewSince.selectableText)
    }
}

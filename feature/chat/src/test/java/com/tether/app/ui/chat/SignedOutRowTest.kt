package com.tether.app.ui.chat

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.tether.app.ui.theme.TetherSkin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** W149: the signed-out row is at the foot of the chat, and stays in view as it grows. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w390dp-h844dp-xhdpi")
class SignedOutRowTest {
    @get:Rule val rule = createComposeRule()

    private val chat = ChatFixtures.fold(*(1..20).flatMap { ChatFixtures.turn("t$it", "Prompt $it", "Reply $it", ChatFixtures.T_IDLE + it * 60_000L).toList() }.toTypedArray())

    private class Notices : SignedOutNotices {
        var on by mutableStateOf(true)
        val rows = mutableListOf<SignedOutRow>()
        override fun shows(row: SignedOutRow) = on

        @Composable
        override fun Notice(row: SignedOutRow) {
            var open by remember { mutableStateOf(false) }
            rows += row
            Box(Modifier.fillMaxWidth().height(if (open) 300.dp else 60.dp).clickable { open = true }.testTag("notice"))
        }
    }

    @Test fun theRowIsTheFootOfALongChatAndStaysInViewAsItGrows() {
        val notices = Notices()
        rule.setContent {
            ChatHost(TetherSkin.StudioDark) {
                CompositionLocalProvider(LocalSignedOutNotices provides notices) {
                    ChatTranscript(projection = chat.projection, tree = chat.tree, showThinking = false, onFetchTurns = { _, _ -> }, zone = ChatFixtures.zone, showTimeline = false)
                }
            }
        }
        rule.waitForIdle()
        assertEquals("t20", notices.rows.last().lastTurnId)
        rule.onNodeWithTag("notice").performClick()
        rule.waitForIdle()
        val well = rule.onNodeWithTag(WellTag).getUnclippedBoundsInRoot()
        val box = rule.onNodeWithTag("notice").getUnclippedBoundsInRoot()
        assertTrue("in view: $box in $well", box.top >= well.top && box.bottom <= well.bottom)
        notices.on = false
        rule.waitForIdle()
        rule.onNodeWithTag("notice").assertDoesNotExist()
    }
}

package com.tether.app.ui.chat

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import com.tether.app.protocol.reduce.ev
import com.tether.app.protocol.reduce.evNullTurn
import com.tether.app.ui.theme.TetherSkin
import kotlinx.serialization.json.put
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config

/** v194 new states only, at the web captures' phone widths: extension prompt cards and "Pick one" / closed proposal cards. */
enum class AndShot(val id: String) {
    PromptList("extension-prompt-list"),
    PromptApproval("extension-prompt-approval"),
    PromptEditor("extension-prompt-editor"),
    Choice("proposal-choice"),
    Closed("proposal-closed"),
}

private fun ComposeContentTestRule.snapAnd(shot: AndShot, skin: TetherSkin, size: String) {
    mainClock.autoAdvance = false
    fun card(id: String, title: String) = ev("session_proposal", "t1") { put("proposalId", id); put("title", title); put("prompt", "Do the work."); put("cardType", "choice") }
    val proposals = ChatFixtures.fold(
        ev("turn_started", "t1") { put("idempotencyKey", "k") },
        ev("user_message_accepted", "t1") { put("text", "How should we split the parser?") },
        card("p1", "Split by stage"),
        card("p2", "Split by language"),
        *(
            if (shot == AndShot.Closed) {
                arrayOf(
                    evNullTurn("session_proposal_updated") { put("proposalId", "p1"); put("state", "started"); put("startedSessionId", "s9"); put("startedSessionName", "Split by stage") },
                    evNullTurn("session_proposal_updated") { put("proposalId", "p2"); put("state", "expired"); put("closedBy", "started") },
                )
            } else {
                emptyArray()
            }
            ),
    )
    setContent {
        ChatHost(skin, 640.dp) {
            when (shot) {
                AndShot.Choice, AndShot.Closed -> CompositionLocalProvider(LocalProposalActions provides ProposalActions(sessionId = "s1", cardShown = true)) {
                    ChatTranscript(projection = proposals.projection, tree = proposals.tree, showThinking = false, onFetchTurns = { _, _ -> }, zone = ChatFixtures.zone, listState = LazyListState())
                }
                else -> {
                    val event = when (shot) {
                        AndShot.PromptList -> arrayOf(ExtensionPromptFixtures.list)
                        AndShot.PromptApproval -> arrayOf(ExtensionPromptFixtures.approval, ExtensionPromptFixtures.list)
                        else -> arrayOf(ExtensionPromptFixtures.editor)
                    }
                    ExtensionPromptStrip(sessionPrompts(ExtensionPromptFixtures.tree(*event), "s1"), stubConsent(), null, {})
                }
            }
        }
    }
    mainClock.advanceTimeBy(600)
    waitForIdle()
    onNodeWithTag(WellTag).captureRoboImage(
        "src/test/screenshots/${shot.id}/${skin.id}-$size.png",
        roborazziOptions = RoborazziOptions(compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0f)),
    )
}

@RunWith(ParameterizedRobolectricTestRunner::class)
class ExtensionAndChoiceScreenshotTest(private val shot: AndShot, private val skin: TetherSkin) {
    @get:Rule val rule = createComposeRule()

    @Test @Config(qualifiers = "w390dp-h844dp-420dpi") fun at390() = rule.snapAnd(shot, skin, "phone390")

    @Test @Config(qualifiers = "w360dp-h740dp-420dpi") fun at360() = rule.snapAnd(shot, skin, "phone360")

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}-{1}")
        fun params(): List<Array<Any>> = AndShot.entries.flatMap { s -> listOf(TetherSkin.StudioDark, TetherSkin.Studio).map { arrayOf<Any>(s, it) } }
    }
}

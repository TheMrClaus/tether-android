package com.tether.app.ui.chat

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import com.tether.app.ui.theme.TetherSkin

/** L5b test harness: the transcript of [fixture] with an injectable copier and file opener; rows and sheet are reached as a reader does. */
internal class TaskHarness(
    val rule: ComposeContentTestRule,
    first: ChatFixtures.Folded,
    val copier: MessageCopier? = null,
    val opener: WorkspaceFileLinks? = null,
    val skin: TetherSkin = TetherSkin.StudioDark,
) {
    val fixture: MutableState<ChatFixtures.Folded> = mutableStateOf(first)

    /** The window's input mode: a row takes focus only in keyboard mode (a touch screen's clickable is not a focus stop). */
    var inputMode: androidx.compose.ui.input.InputModeManager? = null

    fun show() {
        rule.setContent {
            ChatHost(skin) {
                inputMode = androidx.compose.ui.platform.LocalInputModeManager.current
                CompositionLocalProvider(
                    LocalToolMediaLoader provides ToolFixtures.FakeLoader(),
                    LocalMessageCopier provides copier,
                    LocalWorkspaceFileOpener provides opener,
                ) {
                    ChatTranscript(
                        projection = fixture.value.projection, tree = fixture.value.tree, showThinking = false, onFetchTurns = { _, _ -> },
                        zone = ChatFixtures.zone, showTimeline = false,
                    )
                }
            }
        }
        rule.waitForIdle()
    }

    fun openTask(prefix: String) {
        rule.onNodeWithTag("chat-transcript").performScrollToNode(taskRow(prefix))
        rule.onNode(taskRow(prefix)).performClick()
        rule.waitForIdle()
        rule.mainClock.advanceTimeBy(1000) // the sheet's own slide-in settles before the next touch
    }

    fun dialogs() = rule.onAllNodes(isDialog()).fetchSemanticsNodes().size

    fun inSheet(m: SemanticsMatcher) = m and hasAnyAncestor(isDialog())
}

fun taskRow(prefix: String): SemanticsMatcher = hasTestTag("task-row") and hasContentDescription(prefix, substring = true)

package com.tether.app.ui.chat

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.onNodeWithTag
import com.tether.app.ui.components.KeyClasses
import com.tether.app.ui.components.TetherKey
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.unit.dp
import com.tether.app.client.ConsentResult
import com.tether.app.ui.components.KeyClass
import com.tether.app.ui.theme.TetherSkin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Approval choice keys (decision-gate.css:38-44, chat-view.tsx:1305-1326): each key keeps its FULL label (the row wraps when they
 * do not fit), and the choice classes follow the wire `kind` (first allow amber, deny rose).
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w390dp-h844dp-420dpi")
class ApprovalChoiceKeysTest {
    @get:Rule val rule = createComposeRule()

    private fun consent() = ConsentActions(
        sessionId = "s1", origin = TEST_ORIGIN, lock = null, decided = emptySet(), questionUnavailable = null,
        onApproval = { _, _, _, _, _ -> ConsentResult.Sent }, onAnswer = { _, _, _, _ -> ConsentResult.Sent }, onOpenRun = {},
    )

    /**
     * The width each choice key has in the card at 390dp against the width the same legend takes alone (a key's legend is one
     * line, cut at its box): a key narrower than its own legend is a cut label.
     */
    private fun assertWhole(f: ChatFixtures.Folded, expected: List<String>) {
        val listState = androidx.compose.foundation.lazy.LazyListState()
        rule.setContent {
            ChatHost(TetherSkin.StudioDark, wellHeight = 900.dp, wellWidth = 390.dp) {
                androidx.compose.foundation.layout.Column {
                    androidx.compose.foundation.layout.Box(Modifier.weight(1f)) {
                        ChatTranscript(
                            projection = f.projection, tree = f.tree, showThinking = false, onFetchTurns = { _, _ -> },
                            zone = ChatFixtures.zone, listState = listState, richCodex = true, consent = consent(),
                        )
                    }
                    expected.forEachIndexed { i, label ->
                        androidx.compose.foundation.layout.Box(Modifier.wrapContentWidth(align = Alignment.Start, unbounded = true).testTag("ref-$i")) {
                            TetherKey(onClick = {}, classes = KeyClasses.ButtonSecondary, label = label)
                        }
                    }
                }
            }
        }
        rule.waitForIdle()
        rule.mainClock.advanceTimeBy(SETTLE_MS)
        rule.waitForIdle()
        val total = rule.runOnIdle { listState.layoutInfo.totalItemsCount }
        for (i in total - 1 downTo 0) {
            rule.runOnIdle { kotlinx.coroutines.runBlocking { listState.scrollToItem(i) } }
            rule.waitForIdle()
            if (rule.onAllNodesWithTag("approval-choice").fetchSemanticsNodes().isNotEmpty()) break
        }
        val keys = rule.onAllNodesWithTag("approval-choice").fetchSemanticsNodes()
        assertEquals(expected.map { it.uppercase() }, keys.map { it.config[SemanticsProperties.Text].joinToString("") { t -> t.text }.uppercase() })
        keys.forEachIndexed { i, key ->
            val ref = rule.onNodeWithTag("ref-$i").fetchSemanticsNode().size.width
            assertTrue("${expected[i]} is cut: ${key.size.width}px of ${ref}px", key.size.width >= ref)
        }
    }

    @Test fun everyCodexChoiceLabelIsShownWholeAt390() =
        assertWhole(ApprovalFixtures.choicesKinded, listOf("Allow once", "Allow for this session", "Decline"))

    @Test fun everyGrantLabelIsShownWholeAt390() =
        assertWhole(ApprovalFixtures.grants, listOf("Allow all", "Allow selected", "Deny"))

    @Test fun choicesTakeTheirClassFromTheWireKind() {
        val c = pendingApprovals(ApprovalFixtures.choicesKinded.tree).single().choices
        val first = c.first { it.kind == "allow" }
        val classes = c.map { approvalChoiceClasses(it, first) }
        assertTrue("the first allow choice is the amber one", KeyClass.ChatApprovalAllow in classes[0])
        assertFalse(KeyClass.ChatApprovalAllow in classes[1] || KeyClass.ChatApprovalChoiceDeny in classes[1])
        assertTrue("a deny choice is the rose one", KeyClass.ChatApprovalChoiceDeny in classes[2])
        // a kind-less list stays neutral
        val none = pendingApprovals(ApprovalFixtures.choices.tree).single().choices
        none.forEach { assertEquals(emptySet<KeyClass>(), approvalChoiceClasses(it, null) - setOf(KeyClass.ButtonSecondary, KeyClass.ButtonPrimary)) }
    }
}

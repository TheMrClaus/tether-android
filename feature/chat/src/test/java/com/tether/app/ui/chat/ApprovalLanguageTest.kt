package com.tether.app.ui.chat

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.unit.dp
import com.tether.app.client.ConsentResult
import com.tether.app.protocol.i18n.I18n
import com.tether.app.protocol.reduce.ev
import com.tether.app.ui.theme.TetherSkin
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** W127 E3: the approval gate's fixed words are drawn in the reader's language; an agent's question keeps its own words. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w390dp-h844dp-420dpi")
class ApprovalLanguageTest {
    @get:Rule val rule = createComposeRule()

    private val approval: ChatFixtures.Folded by lazy {
        ChatFixtures.fold(
            *ApprovalFixtures.prompt("t1", "List the files.", null).toTypedArray(),
            ApprovalFixtures.approval("t1", "req-c", "cmd-1", "Command") {
                putJsonObject("input") { put("command", "ls") }
                putJsonArray("choices") {
                    addJsonObject { put("choiceId", "a"); put("label", "Allow once"); put("description", "Run this command once.") }
                    addJsonObject { put("choiceId", "u"); put("label", "Allow publish.sh"); put("description", "Run /opt/publish.sh.") }
                }
            },
        )
    }

    private val question: ChatFixtures.Folded by lazy {
        ChatFixtures.fold(
            *ApprovalFixtures.prompt("t1", "Pick one.", null).toTypedArray(),
            ev("question_request", "t1", ts = ApprovalFixtures.T) {
                put("requestId", "q-1"); put("toolId", "ask-1")
                putJsonArray("questions") {
                    addJsonObject {
                        put("question", "Which?"); put("header", ""); put("multiSelect", false)
                        putJsonArray("options") { addJsonObject { put("label", "Decline"); put("description", "Cancel this tool call.") } }
                    }
                }
            },
        )
    }

    private fun show(f: ChatFixtures.Folded) {
        val consent = ConsentActions(
            sessionId = "s1", origin = TEST_ORIGIN, lock = null, decided = emptySet(), questionUnavailable = null,
            onApproval = { _, _, _, _, _ -> ConsentResult.Sent }, onAnswer = { _, _, _, _ -> ConsentResult.Sent }, onOpenRun = {},
        )
        rule.setContent {
            ChatHost(TetherSkin.StudioDark, wellHeight = 1600.dp, wellWidth = 390.dp) {
                ChatTranscript(
                    projection = f.projection, tree = f.tree, showThinking = false, onFetchTurns = { _, _ -> },
                    zone = ChatFixtures.zone, richCodex = true, consent = consent,
                )
            }
        }
        rule.waitForIdle()
        rule.mainClock.advanceTimeBy(SETTLE_MS)
        rule.waitForIdle()
    }

    private fun drawn(text: String): Boolean =
        rule.onAllNodesWithText(text, substring = true, ignoreCase = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    private fun spoken(text: String): Boolean =
        rule.onAllNodes(SemanticsMatcher(text) { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(text) == true })
            .fetchSemanticsNodes().isNotEmpty()

    @Test fun theCardInEnglish() {
        show(approval)
        assertTrue(drawn("Command"))
        assertTrue(drawn("Allow once"))
        assertTrue(spoken("Allow once. Run this command once."))
    }

    @Test fun theCardInPortuguese() = I18n.use(I18n.PT_BR) {
        show(approval)
        assertTrue(drawn("Comando"))
        assertTrue(drawn("Permitir uma vez"))
        assertTrue(spoken("Permitir uma vez. Executa este comando uma vez."))
        assertTrue("an engine-composed text stays", spoken("Allow publish.sh. Run /opt/publish.sh."))
    }

    @Test fun anAgentsOptionKeepsItsOwnWords() = I18n.use(I18n.PT_BR) {
        show(question)
        assertTrue(drawn("Decline"))
        assertTrue(drawn("Cancel this tool call."))
    }
}

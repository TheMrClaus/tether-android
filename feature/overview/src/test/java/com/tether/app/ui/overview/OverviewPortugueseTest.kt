package com.tether.app.ui.overview

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import com.tether.app.protocol.i18n.I18n
import com.tether.app.protocol.model.OverviewActivity
import com.tether.app.protocol.model.OverviewAttention
import com.tether.app.protocol.model.OverviewCard
import com.tether.app.protocol.model.OverviewExcerpt
import com.tether.app.protocol.model.OverviewPending
import com.tether.app.protocol.model.OverviewPendingPanel
import com.tether.app.protocol.model.OverviewWorkspace
import com.tether.app.ui.theme.TetherSkin
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * W127-A10: the fixed sentences Tether writes into cards and pending rows, in Portuguese with the web's words
 * (components/overview/overview-text.ts, locales/pt-BR/navigation.json `overviewText`). English and other text
 * stay as sent.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h3200dp-420dpi")
class OverviewPortugueseTest {
    @get:Rule val rule = createComposeRule()

    private fun request(id: String, kind: String, summary: String) =
        OverviewPending(sessionId = "s-$id", requestId = "r-$id", kind = kind, createdAt = OverviewFixtures.NOW - 240_000, title = "Session $id", provider = "claude", summary = summary)

    private fun card(id: String, status: String, attention: OverviewAttention?, excerpt: OverviewExcerpt?, pending: List<OverviewPending> = emptyList()) = OverviewCard(
        sessionId = "s-$id", nodeId = "n", seq = 1, title = "Session $id", provider = "claude", providerLabel = "Claude Code",
        workspace = OverviewWorkspace("/srv/tether", "tether"), cwd = "/srv/tether", status = status, statusSince = OverviewFixtures.NOW - 240_000,
        attention = attention, excerpt = excerpt, pending = pending,
    )

    private val approval = request("approval", "approval", "Tool approval")
    private val question = request("question", "question", "Question for you")

    /** Two requests each, the banner listing one: the waiting cards stay in the grid. */
    private val cards = listOf(
        card("approval", "waiting", OverviewAttention("approval", "Approval needed: Tool approval"), OverviewExcerpt("request", "Approve Tool approval"), listOf(approval, approval.copy(requestId = "r-2"))),
        card("question", "waiting", OverviewAttention("question", "Question waiting for your answer"), OverviewExcerpt("request", "Question for you"), listOf(question, question.copy(requestId = "r-2"))),
        card("failed", "attention", OverviewAttention("error", "Turn failed: build exited 1"), OverviewExcerpt("tool", "Tool")),
    )

    private val state = OverviewFixtures.populated.copy(
        data = OverviewFixtures.populatedData.copy(cards = cards, pending = OverviewPendingPanel(listOf(approval, question), 4, 0)),
        activity = emptyList(),
    )

    private fun drawn(text: String) = rule.onAllNodesWithText(text, useUnmergedTree = true).fetchSemanticsNodes().size

    @Test
    fun `cards and pending rows are drawn in Portuguese`() {
        I18n.use("pt-BR") {
            rule.setContent { OverviewUnderTest(TetherSkin.Studio, state) }
            rule.waitForIdle()
            for (line in listOf(
                "Aprovação necessária: Aprovação de ferramenta", "Aprovar ferramenta",
                "Pergunta aguardando sua resposta", "Turno falhou: build exited 1", "Ferramenta",
                "Aprovação de ferramenta",
            )) assertTrue(line, drawn(line) > 0)
            // The pending row and the question card's excerpt.
            assertEquals(2, drawn("Pergunta para você"))
            for (english in listOf(
                "Approval needed: Tool approval", "Approve Tool approval", "Question waiting for your answer",
                "Question for you", "Turn failed: build exited 1", "Tool", "Tool approval",
            )) assertEquals(english, 0, drawn(english))
        }
    }

    @Test
    fun `English draws what the server sent`() {
        rule.setContent { OverviewUnderTest(TetherSkin.Studio, state) }
        rule.waitForIdle()
        for (line in listOf(
            "Approval needed: Tool approval", "Approve Tool approval", "Question waiting for your answer",
            "Turn failed: build exited 1", "Tool", "Tool approval",
        )) assertTrue(line, drawn(line) > 0)
        assertEquals(2, drawn("Question for you"))
    }

    @Test
    fun `the counts line says it is filtered in the language`() {
        I18n.use("pt-BR") {
            rule.setContent { OverviewUnderTest(TetherSkin.Studio, state, choice = OverviewChoice(workspace = "/srv/tether")) }
            rule.waitForIdle()
            assertEquals(1, drawn("(filtrado)"))
            assertEquals(0, drawn("(filtered)"))
        }
    }

    private val labels = listOf(
        Triple("question", "Question waiting for your answer", "Pergunta aguardando sua resposta"),
        Triple("auth", "Account signed out — log in again from Settings", "Conta sem login — entre de novo em Configurações"),
        Triple("rate_limit", "Rate limit reached — choose how to continue", "Limite de uso atingido — escolha como continuar"),
        Triple("rate_limit", "Rate limited — continues automatically at reset", "Limite de uso — continua automaticamente na renovação"),
        Triple("rate_limit", "Rate limit reached", "Limite de uso atingido"),
        Triple("rate_limit", "Usage limit reached", "Limite de uso atingido"),
        Triple("outcome_unknown", "Outcome unknown — an engine restart ended the turn", "Resultado desconhecido — um reinício da engine encerrou o turno"),
        Triple("outcome_unknown", "Outcome unknown — the server restarted mid-turn", "Resultado desconhecido — o servidor reiniciou no meio do turno"),
        Triple("interrupted", "Interrupted by the watchdog", "Interrompido pelo watchdog"),
        Triple("interrupted", "Interrupted by shutdown", "Interrompido pelo desligamento"),
        Triple("error", "Turn failed", "Turno falhou"),
        Triple("error", "Turn failed: boom", "Turno falhou: boom"),
        Triple("approval", "Approval needed: Bash", "Aprovação necessária: Bash"),
        Triple("approval", "Approval needed: Tool approval", "Aprovação necessária: Aprovação de ferramenta"),
    )

    @Test
    fun `attention labels, summaries and excerpts by kind`() {
        fun excerpt(kind: String, text: String, status: String = "waiting", pending: List<OverviewPending> = emptyList()) =
            OverviewPhrases.excerpt(card("x", status, null, null, pending), OverviewExcerpt(kind, text))
        val named = listOf(request("a", "approval", "Bash"))
        val asked = listOf(request("q", "question", "Which one?"))
        for ((kind, english, _) in labels) assertEquals(english, OverviewPhrases.attention(kind, english))
        assertEquals("Approve Bash: ls", excerpt("request", "Approve Bash: ls", pending = named))
        I18n.use("pt-BR") {
            for ((kind, english, portuguese) in labels) assertEquals(portuguese, OverviewPhrases.attention(kind, english))
            // A prefix counts only for its own kind; unknown text is as it came.
            assertEquals("Approval needed: Bash", OverviewPhrases.attention("error", "Approval needed: Bash"))
            assertEquals("Turn failed: x", OverviewPhrases.attention("approval", "Turn failed: x"))
            assertEquals("Something new", OverviewPhrases.attention("error", "Something new"))
            assertEquals("Aprovação necessária: " + "n".repeat(97) + "…", OverviewPhrases.attention("approval", "Approval needed: " + "n".repeat(200)))

            assertEquals("Aprovação de ferramenta", OverviewPhrases.pendingSummary("approval", "Tool approval"))
            assertEquals("Bash", OverviewPhrases.pendingSummary("approval", "Bash"))
            assertEquals("Pergunta para você", OverviewPhrases.pendingSummary("question", "Question for you"))
            assertEquals("Tool approval", OverviewPhrases.pendingSummary("question", "Tool approval"))

            assertEquals("Aprovar Bash: ls", excerpt("request", "Approve Bash: ls", pending = named))
            assertEquals("Aprovar Bas…", excerpt("request", "Approve Bas…", pending = named))
            assertEquals("Run it?", excerpt("request", "Run it?", pending = named))
            assertEquals("Approve this?", excerpt("request", "Approve this?", pending = asked))
            assertEquals("Approve Bash: ls", excerpt("request", "Approve Bash: ls"))
            assertEquals("O último turno falhou: boom", excerpt("error", "Last turn failed: boom", status = "ready"))
            assertEquals("Last turn failed: boom", excerpt("error", "Last turn failed: boom", status = "attention"))
            assertEquals("Ferramenta", excerpt("tool", "Tool"))
            assertEquals("Bash: npm test", excerpt("tool", "Bash: npm test"))
            assertEquals("Approve Bash", excerpt("assistant", "Approve Bash"))
        }
    }

    /** The web's `overviewText` table, where the English is equal. */
    @Test
    fun `the activity lines use the web's Portuguese`() {
        fun line(phrase: String) = OverviewPhrases.activity(OverviewActivity(id = "a", text = "t", phrase = Json.parseToJsonElement(phrase)))
        I18n.use("pt-BR") {
            for ((phrase, portuguese) in listOf(
                """{"code":"approval_requested","name":"Bash"}""" to "Aprovação solicitada: Bash",
                """{"code":"approval_requested","name":"Bash","detail":"ls"}""" to "Aprovação solicitada: Bash — ls",
                """{"code":"approval_requested"}""" to "Aprovação solicitada: ferramenta",
                """{"code":"question","detail":"x"}""" to "Pergunta: x",
                """{"code":"question"}""" to "Pergunta: resposta solicitada",
                """{"code":"tool_error","name":"Bash"}""" to "Bash informou um erro",
                """{"code":"tool_error"}""" to "Ferramenta informou um erro",
                """{"code":"turn_completed"}""" to "Turno concluído",
                """{"code":"turn_completed","detail":"x"}""" to "Concluído: x",
                """{"code":"account_signed_out"}""" to "Conta sem login",
                """{"code":"usage_limit"}""" to "Limite de uso atingido",
                """{"code":"turn_failed"}""" to "Turno falhou",
                """{"code":"turn_failed","detail":"x"}""" to "Turno falhou: x",
                """{"code":"restart_unknown"}""" to "Resultado desconhecido — um reinício da engine encerrou o turno",
                """{"code":"outcome_unknown"}""" to "Resultado desconhecido — o servidor reiniciou no meio do turno",
                """{"code":"rate_limit"}""" to "Limite de uso atingido",
            )) assertEquals(portuguese, line(phrase))
        }
    }

    @Test
    fun `workspace counts over 999 are grouped in Portuguese only`() {
        assertEquals("1500 active workspaces", OverviewPhrases.activeWorkspaces(1500))
        I18n.use("pt-BR") {
            assertEquals("1.500 espaços ativos", OverviewPhrases.activeWorkspaces(1500))
            assertEquals("999 espaços ativos", OverviewPhrases.activeWorkspaces(999))
        }
    }
}

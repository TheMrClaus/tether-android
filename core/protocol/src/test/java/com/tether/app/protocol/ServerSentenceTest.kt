package com.tether.app.protocol

import com.tether.app.protocol.i18n.I18n
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class ServerSentenceTest {
    /*
     * resources/web-server-sent.tsv is a copy of the web's `server.sent.*` rows (key, TAB, English).
     * To refresh it, from a web checkout:
     *   sed -nE 's/^ *"(server\.sent\.[^"]+)": "(.*)",$/\1\t\2/p' lib/i18n/en/server.ts
     * then change the lists in ServerSentence.kt to match and translate through tools/i18n/ptbr.py.
     */
    private val web: List<Pair<String, String>> =
        requireNotNull(javaClass.getResourceAsStream("/web-server-sent.tsv"))
            .bufferedReader(Charsets.UTF_8).readLines().filter { it.isNotEmpty() }
            .map { it.substringBefore('\t') to it.substringAfter('\t') }

    private val statusRows = web.filter { it.first.startsWith("server.sent.status.") }.map { it.second }
    private val sentenceRows = web.filterNot { it.first.startsWith("server.sent.status.") }.map { it.second }

    @Test
    fun theListsAreTheWebs() {
        assertEquals(sentenceRows.toSet(), SERVER_SENTENCES)
        assertEquals(statusRows.toSet(), SERVER_STATUS_WORDS)
    }

    @Test
    fun aKnownSentenceIsPortugueseInPortuguese() {
        I18n.use(I18n.PT_BR) {
            assertEquals("Essa sessão não existe mais.", serverSentence("That session no longer exists."))
            assertEquals("Pronto", serverStatusWord("Ready"))
            SERVER_SENTENCES.forEach { assertNotEquals(it, serverSentence(it)) }
            SERVER_STATUS_WORDS.forEach { assertNotEquals(it, serverStatusWord(it)) }
        }
    }

    @Test
    fun englishAndUnknownTextPassThrough() {
        I18n.use(I18n.ENGLISH) {
            SERVER_SENTENCES.forEach { assertEquals(it, serverSentence(it)) }
            SERVER_STATUS_WORDS.forEach { assertEquals(it, serverStatusWord(it)) }
        }
        I18n.use(I18n.PT_BR) {
            for (other in listOf("", "Something newer.", "That session no longer exists", "Save")) {
                assertEquals(other, serverSentence(other))
                assertEquals(other, serverStatusWord(other))
            }
        }
    }

    /** W127 design findings 5 and 6: the sign-in limits card and the New session refusal. */
    @Test
    fun theSentencesTheWebWordsItselfAreLookedUpToo() {
        I18n.use(I18n.ENGLISH) { APP_SERVER_SENTENCES.forEach { assertEquals(it, serverSentence(it)) } }
        I18n.use(I18n.PT_BR) {
            APP_SERVER_SENTENCES.forEach { assertNotEquals(it, serverSentence(it)) }
            assertEquals(
                "Pular aprovações de ferramentas exige o login do proprietário.",
                serverSentence("Skipping tool approvals needs an owner sign-in."),
            )
        }
    }
}

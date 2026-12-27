package com.tether.app.ui.chat

import org.junit.Assert.assertEquals
import org.junit.Test

/** W127: the English of the plurals and merged sentences in the chat composer, cards and panels. */
class ChatSentencesEnglishTest {
    private val counts = listOf(0, 1, 2, 1500)

    private fun pin(expected: List<String>, line: (Int) -> String) = assertEquals(expected, counts.map(line))

    @Test
    fun countedLines() {
        pin(listOf("Message queue, 0 messages", "Message queue, 1 message", "Message queue, 2 messages", "Message queue, 1500 messages"), ::queueRegionLabel)
        pin(listOf("0 tools reported", "1 tool reported", "2 tools reported", "1500 tools reported")) { toolsReported(it.toLong()) }
        pin(
            listOf(
                "Options, 0 suggestions replaced", "Options, 1 suggestion replaced",
                "Options, 2 suggestions replaced", "Options, 1500 suggestions replaced",
            ),
            ::replacedOptionsDescription,
        )
        pin(
            listOf(0, 1, 2, 1500).map { "$EXTENSION_PROMPT_LABEL · $it waiting" },
            ::extensionPromptsWaiting,
        )
        pin(listOf(0, 1, 2, 1500).map { "Resets soon · $it minute window" }) { rateResetLine("soon", it.toLong()) }
        pin(listOf(0, 1, 2, 1500).map { "Reset time unavailable · $it minute window" }) { rateResetLine(null, it.toLong()) }
    }

    @Test
    fun resetWithoutAWindow() {
        assertEquals("Resets soon", rateResetLine("soon", null))
        assertEquals("Reset time unavailable", rateResetLine(null, null))
    }

    @Test
    fun tabAnnouncements() {
        assertEquals("Switched to tab 2 of 3", tabSwitchedAnnouncement(2, 3, ""))
        assertEquals("Switched to tab 2 of 3: Docs", tabSwitchedAnnouncement(2, 3, "Docs"))
    }

    @Test
    fun sessionSettingsNames() {
        assertEquals("Session settings: Opus", sessionSettingsName("Opus", autoOn = false, unknownMode = false))
        assertEquals("Session settings: Opus, Auto approve on", sessionSettingsName("Opus", autoOn = true, unknownMode = false))
        assertEquals("Session settings: Opus, unknown mode", sessionSettingsName("Opus", autoOn = false, unknownMode = true))
        assertEquals("Session settings: Opus, Auto approve on, unknown mode", sessionSettingsName("Opus", autoOn = true, unknownMode = true))
    }

    @Test
    fun mergedSentences() {
        assertEquals("End this session: run its teardown?", TeardownConfirmCopy.title(null))
        assertEquals("End \u2068api\u2069: run its teardown?", TeardownConfirmCopy.title("api"))
        assertEquals(AskFirstCopy.HINT + " A change applies when this turn ends.", AskFirstCopy.hint(true))
        assertEquals(AskFirstCopy.HINT, AskFirstCopy.hint(false))
    }
}

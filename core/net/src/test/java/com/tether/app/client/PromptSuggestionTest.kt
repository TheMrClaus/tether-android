package com.tether.app.client

import com.tether.app.protocol.ServerMessage
import com.tether.app.protocol.TetherJson
import com.tether.app.protocol.model.AgentSession
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** v188 (W118 SUGGEST-1): the chip's visibility rules, the Settings row's gate (protocol 188). */
class PromptSuggestionTest {
    private fun session(suggestion: String? = null, provider: String = "claude") = AgentSession(
        id = "s1", provider = provider, name = "n", cwd = "/w", status = "ready", startedAt = 1, updatedAt = 1,
        promptSuggestion = suggestion?.let { JsonPrimitive(it) },
    )

    private fun visible(
        suggestion: String? = "Run the tests", dismissed: String? = null, draft: String = "", busy: Boolean = false,
        readOnly: Boolean = false, handover: Boolean = false, reply: Boolean = false,
    ) = PromptSuggestionChip.visible(suggestion, dismissed, draft, busy, readOnly, handover, reply)

    // ---- the chip ------------------------------------------------------------------------------

    @Test fun anEmptyFieldOnAnIdleSessionShowsTheChip() = assertTrue(visible())

    @Test fun aNonEmptyFieldHidesIt() = assertFalse(visible(draft = "x"))

    @Test fun aRunningTurnHidesIt() = assertFalse(visible(busy = true))

    @Test fun aReadOnlyHandoverOrReplyComposerHidesIt() {
        assertFalse(visible(readOnly = true))
        assertFalse(visible(handover = true))
        assertFalse(visible(reply = true))
    }

    @Test fun typingDismissesThatSuggestionAndADifferentOneShowsAgain() {
        val dismissed = PromptSuggestionChip.dismissedAfterInput("a", "Run the tests", null)
        assertEquals("Run the tests", dismissed)
        assertFalse("the field is cleared again: the same text stays dismissed", visible(dismissed = dismissed))
        assertTrue("a different suggestion shows", visible(suggestion = "Ship it", dismissed = dismissed))
        assertEquals("an empty field dismisses nothing", null, PromptSuggestionChip.dismissedAfterInput("", "Run the tests", null))
    }

    @Test fun theChipReadsTheRowAndARowWithoutTheFieldClearsIt() {
        assertEquals("Run the tests", PromptSuggestionChip.textOf(session("Run the tests")))
        assertNull("the next row without the field", PromptSuggestionChip.textOf(session(null)))
        assertNull("blank", PromptSuggestionChip.textOf(session("  ")))
        assertNull("Claude only", PromptSuggestionChip.textOf(session("Run the tests", provider = "codex")))
        assertNull(PromptSuggestionChip.textOf(null))
    }

    // ---- the Settings row ----------------------------------------------------------------------

    private fun view(settings: String) =
        ServerSettingsView.of(ServerMessage.parse("""{"type":"server-settings","settings":$settings,"envForced":{},"restartRequired":false,"discovered":[],"detected":{}}""") as ServerMessage.ServerSettings)

    @Test fun theSettingsRowParsesWritesItsKeyAndIsGated() {
        assertEquals("promptSuggestions", ServerSetting.PromptSuggestions.key)
        assertEquals(SettingKind.Toggle, ServerSetting.PromptSuggestions.kind)
        val on = view("""{"promptSuggestions":true}""")
        assertTrue(on.toggle(ServerSetting.PromptSuggestions))
        assertEquals(TetherJson.parseToJsonElement("""{"promptSuggestions":false}"""), ServerSettingsPatch.toggle(on, ServerSetting.PromptSuggestions))
        val off = view("""{"promptSuggestions":false}""")
        assertEquals(TetherJson.parseToJsonElement("""{"promptSuggestions":true}"""), ServerSettingsPatch.toggle(off, ServerSetting.PromptSuggestions))
        assertFalse(promptSuggestionsRowSupported(187, on))
        assertFalse(promptSuggestionsRowSupported(null, on))
        assertTrue(promptSuggestionsRowSupported(188, on))
        assertFalse("a server that sends no key", promptSuggestionsRowSupported(188, view("""{"claudePersistent":true}""")))
        assertNotNull(PromptSuggestionCopy.TIP)
    }

    @Test fun theStringsAreTheWebsBytes() {
        assertEquals("Suggested next message", PromptSuggestionCopy.LABEL)
        assertEquals("Off hides suggestions at once. On applies from each session’s next start.", PromptSuggestionCopy.CAPTION)
        assertEquals("Use suggestion", PromptSuggestionCopy.CHIP_LABEL)
        assertTrue(PromptSuggestionCopy.TIP.startsWith("When on (default), Claude sessions can show a suggested next message in the empty message box after a reply; press Tab (or tap Use suggestion)"))
    }
}

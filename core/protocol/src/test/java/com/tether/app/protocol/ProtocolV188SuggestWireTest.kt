package com.tether.app.protocol

import com.tether.app.protocol.model.AgentSession
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** v188 (W118 SUGGEST-1): the session row's `promptSuggestion` / `promptSuggestions` and the `set-prompt-suggestions` frame. */
class ProtocolV188SuggestWireTest {
    private fun row(extra: String, id: String = "sess-1") =
        ServerMessage.parse("""{"type":"session","session":{"id":"$id","provider":"claude","name":"n","cwd":"/w","status":"idle","startedAt":1,"updatedAt":2$extra}}""")
            .let { (it as ServerMessage.SessionUpdate).session }

    @Test fun theRowCarriesTheSuggestionAndTheRetiredChoiceDoesNotBreakIt() {
        val s = row(""","promptSuggestion":"Run the tests again","promptSuggestions":false""")
        assertEquals("Run the tests again", s.promptSuggestionText)
    }

    @Test fun aRowWithoutTheFieldsHasNoSuggestion() {
        val s = row("")
        assertNull(s.promptSuggestionText)
    }

    @Test fun onlyAStringThatIsNotBlankIsASuggestion() {
        for (bad in listOf("42", "true", "null", "[\"x\"]", "{\"a\":1}", "\"\"", "\"   \"")) {
            val s = row(""","promptSuggestion":$bad,"promptSuggestions":$bad""", id = "bad")
            assertEquals("row survives $bad", "bad", s.id)
            assertNull("no suggestion from $bad", s.promptSuggestionText)
        }
    }

    @Test fun theSuggestionSurvivesTheMirrorRowRoundTrip() {
        val s = row(""","promptSuggestion":"Ship it","promptSuggestions":false""")
        val back = TetherJson.decodeFromString(AgentSession.serializer(), TetherJson.encodeToString(AgentSession.serializer(), s))
        assertEquals("Ship it", back.promptSuggestionText)
    }

    @Test fun theSwitchFrameIsTheWebsShape() {
        val frame = ClientMessage.SetPromptSuggestions("s1", false).toJsonObject()
        assertEquals(
            JsonObject(mapOf("type" to JsonPrimitive("set-prompt-suggestions"), "sessionId" to JsonPrimitive("s1"), "enabled" to JsonPrimitive(false))),
            frame,
        )
        assertEquals(ClientMessage.SetPromptSuggestions("s1", false), ClientMessage.decode(frame).getOrThrow())
    }
}

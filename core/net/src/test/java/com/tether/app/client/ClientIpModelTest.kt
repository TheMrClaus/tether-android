package com.tether.app.client

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The dialog's pure model (the web's table) and the exact JSON of the Overview question's writes. */
class ClientIpModelTest {
    private fun json(s: String) = Json.parseToJsonElement(s)

    @Test fun chooseIsAmbiguousWithNoPreselectAndSaveDisabled() {
        val d = ClientIpModel.detection("choose", null)
        val a = ClientIpModel.initialAnswer(d)
        assertEquals(ClientIpModel.Variant.Ambiguous, ClientIpModel.variant(d, a))
        assertNull(a.source)
        assertFalse(ClientIpModel.answerReady(a))
        assertEquals("Save", ClientIpModel.primaryLabel(ClientIpModel.variant(d, a)))
    }

    @Test fun confirmPreselectsTheSuggestionAndSaysYes() {
        val d = ClientIpModel.detection("confirm", "cloudflare")
        val a = ClientIpModel.initialAnswer(d)
        assertEquals("cloudflare", d.detected)
        assertEquals(ClientIpModel.Variant.Confirm, ClientIpModel.variant(d, a))
        assertEquals("cloudflare", a.source)
        assertTrue(ClientIpModel.answerReady(a))
        assertEquals("Yes, that's right", ClientIpModel.primaryLabel(ClientIpModel.Variant.Confirm))
        assertEquals("Cloudflare", ClientIpModel.proxyLabel("cloudflare"))
        assertEquals("a proxy", ClientIpModel.proxyLabel("mystery"))
        assertEquals("direct", ClientIpModel.detection("confirm", "none").detected)
        assertEquals("none", ClientIpModel.initialChoice(ClientIpModel.detection("confirm", "none")))
    }

    @Test fun confirmWithoutASuggestionIsFound() {
        val d = ClientIpModel.detection("confirm", null)
        assertEquals("forwarded-for", d.detected)
        assertEquals(ClientIpModel.Variant.Found, ClientIpModel.variant(d, ClientIpModel.initialAnswer(d)))
    }

    @Test fun noChangeItEditsIntoTheListKeepingTheSelection() {
        val d = ClientIpModel.detection("confirm", "traefik")
        val a = ClientIpModel.initialAnswer(d).copy(editing = true)
        assertEquals(ClientIpModel.Variant.Ambiguous, ClientIpModel.variant(d, a))
        assertEquals("traefik", a.source)
        assertEquals("Save", ClientIpModel.primaryLabel(ClientIpModel.variant(d, a)))
    }

    @Test fun customNeedsANonBlankHeader() {
        assertFalse(ClientIpModel.answerReady(ClientIpModel.Answer("custom", "   ")))
        assertTrue(ClientIpModel.answerReady(ClientIpModel.Answer("custom", " X-Real-IP ")))
        assertFalse(ClientIpModel.answerReady(ClientIpModel.Answer(null, "x")))
    }

    @Test fun theWritesAreTheWebsExactFrames() {
        assertEquals(json("""{"clientIpSource":"nginx","clientIpSourceConfirmed":true}"""), ClientIpModel.savePatch(ClientIpModel.Answer("nginx", "ignored")))
        assertEquals(
            json("""{"clientIpSource":"custom","clientIpHeader":"X-Real-IP","clientIpSourceConfirmed":true}"""),
            ClientIpModel.savePatch(ClientIpModel.Answer("custom", "  X-Real-IP ")),
        )
        assertNull(ClientIpModel.savePatch(ClientIpModel.Answer(null)))
        assertEquals(json("""{"clientIpSourceConfirmed":true}"""), ClientIpModel.skipPatch())
    }
}

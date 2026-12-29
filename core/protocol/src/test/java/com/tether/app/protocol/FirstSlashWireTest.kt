package com.tether.app.protocol

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** v201 (tth-7yrb): `create.firstSlash { head, key }` on the wire; a create without it is as before. */
class FirstSlashWireTest {
    private val frame = ClientMessage.Create(
        provider = "claude",
        cwd = "/w",
        requestId = "r1",
        firstSlash = ClientMessage.FirstSlash("/panel x", "key-1"),
    )

    @Test
    fun theFieldIsWrittenAsTheServerReadsItAndReadBack() {
        val json = Json.parseToJsonElement(frame.encode()).jsonObject
        val first = json.getValue("firstSlash").jsonObject
        assertEquals(setOf("head", "key"), first.keys)
        assertEquals("/panel x", first.getValue("head").jsonPrimitive.content)
        assertEquals("key-1", first.getValue("key").jsonPrimitive.content)
        assertEquals(frame, ClientMessage.decode(json).getOrThrow())
    }

    @Test
    fun aCreateWithoutOneHasNoField() {
        assertNull(Json.parseToJsonElement(frame.copy(firstSlash = null).encode()).jsonObject["firstSlash"])
    }
}

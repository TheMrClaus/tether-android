package com.tether.app.client

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Office (L8a, office-model.ts:52-59): the catalog rows keep `order` and `available` as the server sent them. */
class ProviderCatalogOfficeFieldsTest {
    private fun parse(json: String): ProviderCatalogEntry =
        ProviderCatalogEntry.parse(listOf(Json.parseToJsonElement(json).jsonObject as JsonObject)).single()

    @Test fun orderAndAvailableAreKept() {
        val e = parse("""{"key":"k","provider":"claude","status":"ready","models":[],"profileId":"p","order":2,"available":false}""")
        assertEquals(2.0, e.order)
        assertEquals(false, e.available)
    }

    @Test fun absentOrOfAnotherTypeReadsNull() {
        val e = parse("""{"key":"k","provider":"claude","status":"ready","models":[],"order":"2","available":"yes"}""")
        assertNull(e.order)
        assertNull(e.available)
    }
}

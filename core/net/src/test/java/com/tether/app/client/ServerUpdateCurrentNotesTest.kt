package com.tether.app.client

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** `currentNotes` (tether lib/server/update-http.ts :224): the running version's own notes, read as the web's `parseGroups` reads them. */
class ServerUpdateCurrentNotesTest {
    private fun doc(currentNotes: String?): UpdateDoc {
        val base = ServerUpdateFixtures.doc(pending = "false", latest = "v0.2.6")
        val raw = if (currentNotes == null) base else base.dropLast(1) + ""","currentNotes":$currentNotes}"""
        return ServerUpdateJson.document(200, Json.parseToJsonElement(raw).jsonObject as JsonObject)!!
    }

    @Test fun theRunningVersionsGroupsAreRead() {
        val d = doc("""[{"category":"whats-new","title":"What's new","notes":["Faster session list."]},{"category":"bug-fixes","title":"Bug fixes","notes":["Fixed a blank Usage page."," "]}]""")
        assertEquals(
            listOf(
                UpdateNoteGroup("whats-new", "What's new", listOf("Faster session list.")),
                UpdateNoteGroup("bug-fixes", "Bug fixes", listOf("Fixed a blank Usage page.")),
            ),
            d.currentNotes,
        )
    }

    @Test fun anOlderServerWithoutTheFieldIsNull() {
        assertNull(doc(null).currentNotes)
    }

    @Test fun aNullFromTheServerIsKnownToHaveNone() {
        assertEquals(emptyList<UpdateNoteGroup>(), doc("null").currentNotes)
    }

    @Test fun unknownCategoriesDuplicatesEmptyGroupsAndWrongTypesAreDropped() {
        val d = doc("""[{"category":"other","notes":["x"]},{"category":"whats-new","notes":[]},{"category":"whats-new","notes":[1,"Kept."]},{"category":"whats-new","notes":["Second group of the same kind."]},"junk"]""")
        assertEquals(listOf(UpdateNoteGroup("whats-new", "What's new", listOf("Kept."))), d.currentNotes)
    }

    @Test fun aNoteIsCutAndAGroupIsBounded() {
        val many = (1..50).joinToString(",") { "\"n$it\"" }
        val d = doc("""[{"category":"bug-fixes","notes":[$many,"${"y".repeat(500)}"]}]""")
        val notes = d.currentNotes!!.single().notes
        assertEquals(40, notes.size)
        assertEquals("n1", notes.first())
    }
}

package com.tether.app.client

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Test

/** `versions` (tether lib/update-view.ts `parseVersions`): the versions the update would install, each with its grouped notes. */
class ServerUpdateVersionsTest {
    private fun doc(versions: String?): UpdateDoc {
        val base = ServerUpdateFixtures.doc()
        val field = Regex(""""versions":\[.*?\]\}\],""")
        val raw = base.replace(field, if (versions == null) "" else "\"versions\":$versions,")
        return ServerUpdateJson.document(200, Json.parseToJsonElement(raw).jsonObject as JsonObject)!!
    }

    @Test fun oneVersionsGroupsAreRead() {
        val d = doc("""[{"version":" v0.2.7 ","groups":[{"category":"whats-new","notes":["Faster resume."]},{"category":"bug-fixes","notes":["Fewer restarts."]}]}]""")
        assertEquals(
            listOf(
                UpdateVersion(
                    "v0.2.7",
                    listOf(UpdateNoteGroup("whats-new", "What's new", listOf("Faster resume.")), UpdateNoteGroup("bug-fixes", "Bug fixes", listOf("Fewer restarts."))),
                ),
            ),
            d.versions,
        )
    }

    @Test fun anOlderServerWithoutTheFieldHasNone() {
        assertEquals(emptyList<UpdateVersion>(), doc(null).versions)
    }

    @Test fun blankDuplicateAndWrongTypedVersionsAreDroppedAndTheListIsBounded() {
        val many = (1..8).joinToString(",") { """{"version":"v0.3.$it","groups":[]}""" }
        val d = doc("""[{"version":" "},{"version":1},"junk",{"version":"v0.3.1","groups":"x"},$many]""")
        assertEquals(listOf("v0.3.1", "v0.3.2", "v0.3.3", "v0.3.4", "v0.3.5"), d.versions.map { it.version })
        assertEquals(emptyList<UpdateNoteGroup>(), d.versions.first().groups)
    }
}

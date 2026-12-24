package com.tether.app.protocol

import com.tether.app.protocol.model.HistorySession
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** v194 (tth-xl8): `unseenTurns` reads as absent when it is missing or not a count; the row itself always stays. */
class UnseenTurnsDecodeTest {
    private fun read(extra: String) =
        TetherJson.decodeFromString(HistorySession.serializer(), """{"historyId":"h","provider":"pi","name":"n","cwd":"/w","updatedAt":5$extra}""")

    @Test fun aCountDecodes() = assertEquals(3, read(""","unseenTurns":3""").unseenTurns)

    @Test fun anythingElseIsAbsent() {
        for (extra in listOf("", ""","unseenTurns":null""", ""","unseenTurns":"3"""", ""","unseenTurns":-1""", ""","unseenTurns":1.5""", ""","unseenTurns":{}""")) {
            assertNull(extra, read(extra).unseenTurns)
        }
    }
}

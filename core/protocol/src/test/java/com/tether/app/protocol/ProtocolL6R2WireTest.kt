package com.tether.app.protocol

import com.tether.app.protocol.model.TurnBlock
import com.tether.app.protocol.model.TurnProjection
import com.tether.app.protocol.tree.JsCodec
import com.tether.app.protocol.tree.JsObj
import com.tether.app.protocol.tree.sameFinalTurn
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** L6 R2: v173 planName, v191 limitsReading, v182 seen.prior, v162 TurnBlock.endedAt, v184 contentVersion (lib/history-paging.ts sameFinalTurn). */
class ProtocolL6R2WireTest {
    private fun metrics(extra: String) =
        (ServerMessage.parse("""{"type":"session","session":{"id":"s1","provider":"antigravity","name":"n","cwd":"/w","status":"idle","startedAt":1,"updatedAt":2,"metrics":{$extra}}}""") as ServerMessage.SessionUpdate).session.metrics!!

    @Test fun planNameAndLimitsReadingDecodeAndAHostileReadingNeverDropsTheRow() {
        val m = metrics(""""planName":"Pro","limitsReading":{"id":"r1","at":5,"source":"session","rateLimited":false}""")
        assertEquals("Pro", m.planName)
        assertEquals("r1", m.limitsReadingValue!!.id)
        assertNull(metrics(""""limitsReading":"junk"""").limitsReadingValue)
        assertNull(metrics("").planName)
    }

    @Test fun seenCarriesPriorOnlyOnTheAnswerToItsOwnMarkSeen() {
        val own = ServerMessage.parse("""{"type":"seen","historyId":"h","seenAt":9,"prior":4}""") as ServerMessage.Seen
        assertEquals(4L, own.prior)
        assertNull((ServerMessage.parse("""{"type":"seen","historyId":"h","seenAt":9}""") as ServerMessage.Seen).prior)
    }

    @Test fun aToolBlockKeepsItsEndedAtAndATurnItsContentVersion() {
        val block = TetherJson.decodeFromString(TurnBlock.serializer(), """{"blockId":"b","kind":"tool","endedAt":1234}""")
        assertEquals(1234L, block.endedAt)
        val turn = TetherJson.decodeFromString(TurnProjection.serializer(), """{"turnId":"t","contentVersion":3}""")
        assertEquals(3, turn.contentVersion)
    }

    private fun turn(json: String) = JsCodec.parse(json) as JsObj

    @Test fun aHeldBodyIsKeptOnlyWhileTheFinalTurnIsUnchanged() {
        val held = turn("""{"status":"done","endedAt":10,"runCount":1}""")
        assertTrue(sameFinalTurn(held, turn("""{"status":"done","endedAt":10,"runCount":1,"contentVersion":0}""")))
        assertFalse("a bumped contentVersion drops the held body", sameFinalTurn(held, turn("""{"status":"done","endedAt":10,"runCount":1,"contentVersion":1}""")))
        assertFalse("another endedAt", sameFinalTurn(held, turn("""{"status":"done","endedAt":11,"runCount":1}""")))
        assertFalse("another runCount", sameFinalTurn(held, turn("""{"status":"done","endedAt":10,"runCount":2}""")))
        assertFalse("a stub still running", sameFinalTurn(held, turn("""{"status":"running","endedAt":10,"runCount":1}""")))
    }
}

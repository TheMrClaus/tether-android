package com.tether.app.client.sync

import com.tether.app.client.ConnectionState
import com.tether.app.client.snapshotFrame
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * ta-81s0: a session the server no longer lists, restored from the saved copy with a cursor, is not
 * re-attached on ready (the server refuses it with "That session no longer exists."); a listed one is.
 */
@RunWith(RobolectricTestRunner::class)
class StaleSessionAttachTest {
    private val h = MirrorHarness()

    @Before
    fun setUp() = h.startServer()

    @After
    fun tearDown() = h.close()

    private fun sessionJson(id: String) =
        """{"id":"$id","provider":"claude","name":"n-$id","cwd":"/w","status":"active","startedAt":1,"updatedAt":1,
            "pinned":false,"runtimeArchived":false,"mode":"headless"}"""

    private fun ready(vararg sessions: String) =
        """{"type":"ready","protocolVersion":143,"nativeProtocolFloor":129,"providers":[],"workspaceRoot":null,
            "sessions":[${sessions.joinToString(",")}]}"""

    private fun state(id: String) =
        """{"tetherSessionId":"$id","provider":"claude","cwd":"/w","turnOrder":[],"turnsById":{},"activeTurnId":null,"queuedMessages":[]}"""

    private fun mirrorBoth() {
        h.boot(ready = ready(sessionJson("s1"), sessionJson("s2")))
        for (id in listOf("s1", "s2")) {
            h.client.attach(id)
            h.expectFrame("attach")
            h.ws.send(snapshotFrame(id, 3, state(id)))
        }
        h.serverBarrier()
        h.kill(flushFirst = true)
    }

    private fun attachedAfterReady(vararg listed: String): List<String> {
        h.boot(ready = ready(*listed.map(::sessionJson).toTypedArray()))
        return h.framesUntilBarrier().filter { it["type"]?.jsonPrimitive?.content == "attach" }
            .map { it["sessionId"]!!.jsonPrimitive.content }
    }

    @Test
    fun aSessionTheServerNoLongerListsIsNotReAttachedOnTheFirstReady() {
        mirrorBoth()
        // The server lost s1 since; the mirror still holds its cursor and s1 is not yet marked gone.
        val attached = attachedAfterReady("s2")
        assertTrue("the listed session is re-attached: $attached", "s2" in attached)
        assertTrue("the unlisted one is not: $attached", "s1" !in attached)
    }

    @Test
    fun aRowAlreadyMarkedGoneIsNotReAttachedOnTheNextBoot() {
        mirrorBoth()
        attachedAfterReady("s2") // this ready marks s1 gone_from_server in the mirror
        h.await(h.client.connection) { it == ConnectionState.Connected }
        h.serverBarrier()
        h.kill(flushFirst = true)
        val attached = attachedAfterReady("s2")
        assertEquals(listOf("s2"), attached)
    }
}

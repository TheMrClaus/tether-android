package com.tether.app.client

import com.tether.app.protocol.Attachment
import com.tether.app.protocol.helpers.PendingInput as Web
import com.tether.app.protocol.reduce.freshTree
import com.tether.app.protocol.tree.JsCodec
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.WebSocket
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ta-coik.19 (web issue #135 at 90fbb9f): the client's send states, as the chat draws them.
 * `pendingSends` is lib/pending-input.mjs describePending over the store (use-tether.ts :409-424
 * syncPendingState): `sending` while on the wire, `waiting` while the link is down, the record is
 * not (re)transmitted yet, or nothing came back for UNACKED_CLOSE_MS. `failedSends` is
 * use-tether.ts :450-497: a send given up on, until dismissed, retracted by a later proof of
 * acceptance. An archived session keeps them and turns its pending sends into them.
 */
class SendStatusClientTest {

    private val h = ConnectionHarness()

    @After
    fun tearDown() = h.close()

    private val picture = Attachment("pic.png", "image/png", "iVBORw0KGgo=") // 8 bytes behind it
    private val notes = Attachment("notes.txt", "text/plain", "aGVsbG8=") // 5 bytes behind it

    private fun ready(archived: Boolean = false): String =
        """{"type":"ready","protocolVersion":${com.tether.app.protocol.PROTOCOL_VERSION},"nativeProtocolFloor":129,"sessions":[""" +
            sessionJson(archived) +
            """],"providers":[{"id":"claude","label":"claude","glyph":"c","available":true,"capabilities":{}}],"workspaceRoot":null}"""

    private fun sessionJson(archived: Boolean): String =
        """{"id":"s1","provider":"claude","name":"n","cwd":"/w","status":"active","startedAt":1,"updatedAt":1,"endedAt":null,""" +
            """"exitCode":null,"pinned":false,"runtimeArchived":$archived,"mode":"headless"}"""

    private fun idleState(): String = JsCodec.toJson(freshTree()).toString()

    /** A journal that holds one turn started under [key]: the durable proof it was accepted. */
    private fun acceptedState(key: String): String =
        """{"tetherSessionId":"s1","provider":"claude","cwd":"/w","status":"ready","turnOrder":["t1"],""" +
            """"turnsById":{"t1":{"turnId":"t1","status":"completed","idempotencyKey":"$key","blocks":[],"blocksById":{}}},""" +
            """"activeTurnId":null,"queuedMessages":[]}"""

    /** Wire-order proof (a barrier frame): no send or queue-add went out. */
    private fun noSends(): Boolean = h.framesUntilBarrier().none { it["type"]!!.toString().trim('"') in setOf("send", "queue-add") }

    private fun runningState(): String =
        """{"tetherSessionId":"s1","provider":"claude","cwd":"/w","status":"running","turnOrder":["t0"],""" +
            """"turnsById":{"t0":{"turnId":"t0","status":"running","blocks":[],"blocksById":{}}},"activeTurnId":"t0","queuedMessages":[]}"""

    private fun connected(sweepIntervalMs: Long = 3_600_000): Pair<RealTetherClient, WebSocket> {
        val client = h.newClient(sweepIntervalMs = sweepIntervalMs)
        h.enqueueConnect()
        client.start()
        val ws = h.nextSocket()
        h.handshake(ws, ready())
        client.attach("s1")
        h.expectFrame("attach")
        ws.send(snapshotFrame("s1", 5, idleState()))
        h.await(client.liveSessions) { "s1" in it }
        return client to ws
    }

    private fun sentKey(): String = (h.expectFrame("send")["idempotencyKey"] as JsonPrimitive).content

    private fun dropLink(client: RealTetherClient, ws: WebSocket) {
        ws.close(1001, null)
        h.await(client.connection) { it == ConnectionState.Disconnected }
    }

    private fun reconnect(client: RealTetherClient): WebSocket {
        h.enqueueConnect()
        client.reconnectIfIdle()
        val next = h.nextSocket()
        h.handshake(next, ready())
        h.expectFrame("attach")
        return next
    }

    /** A text send given up on: filed, the link drops, and it ages out (MAX_AGE_MS) on the sweep. */
    private fun givenUp(text: String): Pair<RealTetherClient, String> {
        val (client, ws) = connected(sweepIntervalMs = 50)
        client.send("s1", text)
        val key = sentKey()
        dropLink(client, ws)
        h.now.addAndGet(Web.MAX_AGE_MS.toLong())
        h.await(client.failedSends) { list -> list.any { it.key == key } }
        return client to key
    }

    // --- sending / waiting --------------------------------------------------------------------

    @Test
    fun aSendOnALiveLinkReadsSendingUntilItsTurnStarts() {
        val (client, ws) = connected()
        client.send("s1", "hello")
        val key = sentKey()
        val row = h.await(client.pendingSends) { it.isNotEmpty() }.single()
        assertEquals(PendingSendRow(key, "s1", PendingInput.KIND_SEND, "hello", SendStatus.Sending, 0, 0, 0.0, null, true), row)
        // use-tether.ts :1050-1063: the live ack clears it; the real turn bubble takes its place.
        ws.send(turnStartedEvent("s1", "t1", 6, key))
        h.await(client.pendingSends) { it.isEmpty() }
        assertTrue(client.failedSends.value.isEmpty())
    }

    @Test
    fun aQueuedMessageIsARowToo() {
        val (client, _) = connected()
        client.queueAdd("s1", "later")
        h.expectFrame("queue-add")
        val row = h.await(client.pendingSends) { it.isNotEmpty() }.single()
        assertEquals(PendingInput.KIND_QUEUE, row.kind)
        assertEquals("later", row.text)
        assertEquals(SendStatus.Sending, row.status)
    }

    @Test
    fun aDroppedLinkReadsWaitingUntilTheReconnectSendsItAgain() {
        val (client, ws) = connected()
        client.send("s1", "through the tunnel")
        val key = sentKey()
        h.await(client.pendingSends) { rows -> rows.singleOrNull()?.status == SendStatus.Sending }
        dropLink(client, ws)
        // use-tether.ts :727-729 / pending-input.mjs :397: link down -> waiting.
        h.await(client.pendingSends) { rows -> rows.singleOrNull()?.status == SendStatus.Waiting }
        val ws2 = reconnect(client)
        // Open again, but not re-sent before the session's snapshot: still waiting.
        h.serverBarrier(ws2)
        assertEquals(SendStatus.Waiting, client.pendingSends.value.single().status)
        ws2.send(snapshotFrame("s1", 5, idleState()))
        assertEquals(key, sentKey())
        h.await(client.pendingSends) { rows -> rows.singleOrNull()?.status == SendStatus.Sending }
    }

    @Test
    fun noFrameBackForTheWatchdogWindowReadsWaiting() {
        val (client, _) = connected(sweepIntervalMs = 50)
        client.send("s1", "into the void")
        sentKey()
        h.await(client.pendingSends) { rows -> rows.singleOrNull()?.status == SendStatus.Sending }
        // pending-input.mjs :399-400: in flight past UNACKED_CLOSE_MS with no inbound frame either.
        h.now.addAndGet(Web.UNACKED_CLOSE_MS.toLong() + 1)
        h.await(client.pendingSends) { rows -> rows.singleOrNull()?.status == SendStatus.Waiting }
    }

    @Test
    fun anAttachmentSendCarriesItsCountsAndSize() {
        val (client, _) = connected()
        assertEquals(AttachmentSendResult.Sent, client.sendAttachments("s1", "look", listOf(picture, notes), null, client.consentOrigin.value))
        sentKey()
        val row = h.await(client.pendingSends) { it.isNotEmpty() }.single()
        assertEquals(2, row.attachmentCount)
        assertEquals(1, row.imageCount)
        assertEquals(13.0, row.bytes, 0.0)
        assertEquals(SendStatus.Sending, row.status)
    }

    @Test
    fun anAttachmentSendRefusedOfflineShowsNoBubble() {
        val (client, ws) = connected()
        dropLink(client, ws)
        // use-tether.ts :677-683: the composer keeps the draft and the chips; no bubble at all.
        assertEquals(AttachmentSendResult.NotConnected, client.sendAttachments("s1", "x", listOf(picture), null, client.consentOrigin.value))
        assertTrue(client.pendingSends.value.isEmpty())
        assertTrue(client.failedSends.value.isEmpty())
    }

    // --- not delivered ------------------------------------------------------------------------

    @Test
    fun aSendGivenUpOnBecomesAFailedBubbleWithItsTextUntilDismissed() {
        val (client, key) = givenUp("lost words")
        val failed = client.failedSends.value.single()
        assertEquals(FailedSend(key, "s1", PendingInput.KIND_SEND, "lost words", 0, 0, 0.0, FailedSendReason.Expired, canSendAgain = true), failed)
        assertTrue("the record is gone from the pending rows", client.pendingSends.value.isEmpty())
        client.dismissFailedSend("not-a-key")
        assertEquals(1, client.failedSends.value.size)
        client.dismissFailedSend(key)
        assertTrue(client.failedSends.value.isEmpty())
    }

    @Test
    fun anAttachmentSendGivenUpOnKeepsItsCounts() {
        val (client, ws) = connected(sweepIntervalMs = 50)
        assertEquals(AttachmentSendResult.Sent, client.sendAttachments("s1", "aged", listOf(picture, notes), null, client.consentOrigin.value))
        sentKey()
        dropLink(client, ws)
        h.now.addAndGet(Web.MAX_AGE_MS.toLong())
        val failed = h.await(client.failedSends) { it.isNotEmpty() }.single()
        assertEquals("aged", failed.text)
        assertEquals(2, failed.attachmentCount)
        assertEquals(1, failed.imageCount)
        assertEquals(13.0, failed.bytes, 0.0)
        assertEquals(FailedSendReason.Expired, failed.reason)
    }

    @Test
    fun aSnapshotProvingTheKeyWasAcceptedTakesTheFailedBubbleBack() {
        val (client, key) = givenUp("it did land")
        val ws = reconnect(client)
        ws.send(snapshotFrame("s1", 6, acceptedState(key)))
        h.await(client.failedSends) { it.isEmpty() }
    }

    @Test
    fun aLiveAckOfTheKeyTakesTheFailedBubbleBack() {
        val (client, key) = givenUp("acked late")
        val ws = reconnect(client)
        ws.send(snapshotFrame("s1", 5, idleState()))
        h.serverBarrier(ws)
        assertEquals("an idle snapshot proves nothing", 1, client.failedSends.value.size)
        ws.send(turnStartedEvent("s1", "t1", 6, key))
        h.await(client.failedSends) { it.isEmpty() }
    }

    @Test
    fun anAdoptedArchivedChatThatIsOpenStaysThroughTheNextFullList() {
        val (client, ws) = connected()
        val adopted = client.sessions.value.single().copy(id = "old", runtimeArchived = true)
        client.adoptArchived(adopted)
        client.attach("old")
        h.expectFrame("attach")
        dropLink(client, ws)
        h.enqueueConnect()
        client.reconnectIfIdle()
        val next = h.nextSocket()
        h.handshake(next, ready())
        h.serverBarrier(next)
        assertTrue(client.sessions.value.map { it.id }.containsAll(listOf("s1", "old")))
    }

    @Test
    fun anArchivedSessionKeepsItsFailedBubblesAndRefusesSendAgain() {
        val (client, key) = givenUp("archived")
        val ws = reconnect(client)
        ws.send("""{"type":"session","session":${sessionJson(archived = true)}}""")
        h.serverBarrier(ws)
        client.sendAgain(key)
        assertEquals(listOf(key), client.failedSends.value.map { it.key })
        assertTrue(client.pendingSends.value.isEmpty())
    }

    @Test
    fun archivingTurnsAPendingSendIntoANotDeliveredMessage() {
        val (client, ws) = connected()
        client.send("s1", "still on the way")
        val key = sentKey()
        ws.send("""{"type":"session","session":${sessionJson(archived = true)}}""")
        val row = h.await(client.failedSends) { it.isNotEmpty() }.single()
        assertEquals(key, row.key)
        assertEquals("still on the way", row.text)
        h.await(client.pendingSends) { it.isEmpty() }
    }

    @Test
    fun anArchiveLearnedThroughReadyParksThePendingSend() {
        val (client, ws) = connected()
        client.send("s1", "cut off")
        val key = sentKey()
        dropLink(client, ws)
        h.enqueueConnect()
        client.reconnectIfIdle()
        val next = h.nextSocket()
        h.handshake(next, ready(archived = true))
        h.expectFrame("attach")
        next.send(snapshotFrame("s1", 5, idleState()))
        h.serverBarrier(next)
        assertTrue(noSends())
        assertEquals(listOf(key), client.failedSends.value.map { it.key })
        assertTrue(client.pendingSends.value.isEmpty())
    }

    @Test
    fun anArchiveBetweenTheDrainAndTheSendKeepsTheFrameOffTheWire() {
        val (client, ws) = connected()
        client.raceHook = { point, _ ->
            if (point == RacePoint.DrainComputed) {
                client.raceHook = null
                ws.send("""{"type":"session","session":${sessionJson(archived = true)}}""")
                h.await(client.failedSends) { it.isNotEmpty() }
            }
        }
        client.send("s1", "too late")
        assertTrue(noSends())
        assertEquals(listOf("too late"), client.failedSends.value.map { it.text })
    }

    @Test
    fun staleSendsOfAnArchivedChatAreParkedAtRestoreNotCappedAway() {
        val client = h.newClient()
        var store = PendingInput.emptyStore()
        for (i in 0 until 31) store = PendingInput.addRecord(store, "k$i", PendingInput.KIND_SEND, "s1", "t$i", h.now.get()).store
        val origin = serverOrigin(h.server.url("/").toString())!!
        kotlinx.coroutines.runBlocking { h.settings.writePendingInput(origin, PendingInput.toPersistable(store)) }
        h.now.addAndGet(Web.MAX_AGE_MS.toLong())
        client.adoptArchived(
            com.tether.app.protocol.model.AgentSession(
                id = "s1", provider = "claude", name = "n", cwd = "/w", status = "exited",
                startedAt = 1, updatedAt = 1, runtimeArchived = true,
            ),
        )
        h.enqueueConnect()
        client.start()
        val rows = h.await(client.failedSends) { it.size >= 31 }
        assertEquals((0 until 31).map { "k$it" }.toSet(), rows.map { it.key }.toSet())
        assertTrue(client.pendingSends.value.isEmpty())
    }

    @Test
    fun sendAgainOfAParkedReplyKeepsWhatItAnswers() {
        val (client, ws) = connected()
        val reply = com.tether.app.protocol.MessageContext("reply", "Here are three drafts:", sourceSessionId = "s1", sourceTurnId = "t0", sourceBlockId = "msg-1")
        client.sendWithContext("s1", "the second", reply)
        val first = h.expectFrame("send")
        val key = (first["idempotencyKey"] as JsonPrimitive).content
        ws.send("""{"type":"session","session":${sessionJson(archived = true)}}""")
        h.await(client.failedSends) { it.isNotEmpty() }
        ws.send("""{"type":"session","session":${sessionJson(archived = false)}}""")
        h.serverBarrier(ws)
        client.sendAgain(key)
        assertEquals(first["context"], h.expectFrame("send")["context"])
    }

    @Test
    fun aRowParkedByAnArchiveOutlivesTheThirtyRowCapAndTheSlotKeepsItApart() {
        var store = PendingInput.emptyStore()
        for (i in 0 until 41) store = PendingInput.addRecord(store, "k$i", PendingInput.KIND_SEND, "s1", "t$i", 1L).store
        val records = store.records
        var failed = PendingInput.recordFailed(emptyList(), records.take(1), FailedSendReason.Expired, keep = setOf("k0"))
        failed = PendingInput.recordFailed(failed, records.drop(1), FailedSendReason.Expired, keep = setOf("k0"))
        assertEquals(listOf("k0") + (11 until 41).map { "k$it" }, failed.map { it.key })

        val empty = PendingInput.toPersistable(PendingInput.emptyStore())
        val payload = PendingInput.withParked(empty, records.take(2).map { PendingInput.ParkedRecord(it) }, null)
        assertTrue("never restored as something to send", PendingInput.fromPersisted(payload).records.isEmpty())
        assertTrue(PendingInput.hasParked(payload))
        assertEquals(setOf("k0", "k1"), PendingInput.persistedKeys(payload))
        assertEquals(listOf("t0", "t1"), PendingInput.parkedFromPersisted(payload, null).map { it.record.text })
    }

    @Test
    fun aParkedSendStaysInTheOutboxSlotUntilDismissed() {
        val (client, ws) = connected()
        client.send("s1", "keep me")
        val key = sentKey()
        ws.send("""{"type":"session","session":${sessionJson(archived = true)}}""")
        h.await(client.failedSends) { it.isNotEmpty() }
        awaitSlot { slot -> PendingInput.parkedFromPersisted(slot, null).any { it.record.key == key } }
        client.dismissFailedSend(key)
        awaitSlot { slot -> !PendingInput.hasParked(slot) }
    }

    private fun awaitSlot(check: (String) -> Boolean) {
        val deadline = System.currentTimeMillis() + 5_000
        while (System.currentTimeMillis() < deadline) {
            val slots = kotlinx.coroutines.runBlocking {
                h.settings.pendingInputOrigins().mapNotNull { h.settings.readPendingInput(it) }
            }
            if (slots.any(check)) return
            Thread.sleep(10)
        }
        throw AssertionError("the outbox slot never matched")
    }

    @Test
    fun signingOutDropsTheFailedBubbles() {
        val (client, _) = givenUp("signed out")
        client.stop()
        h.await(client.failedSends) { it.isEmpty() }
    }

    // --- A9: Send again ---------------------------------------------------------------------------

    @Test
    fun sendAgainFilesTheSameTextUnderTheOriginalKeyAndSendsExactlyOneFrame() {
        val (client, key) = givenUp("say it again")
        val ws = reconnect(client)
        ws.send(snapshotFrame("s1", 5, idleState()))
        h.serverBarrier(ws)
        assertTrue("bar 3: the reconnect re-sent nothing", noSends())
        client.sendAgain(key)
        val frame = h.expectFrame("send")
        assertEquals(key, (frame["idempotencyKey"] as JsonPrimitive).content)
        assertEquals("say it again", (frame["text"] as JsonPrimitive).content)
        assertTrue("the bubble left", client.failedSends.value.isEmpty())
        assertEquals(key, client.pendingSends.value.single().key)
        client.sendAgain(key) // a second tap finds nothing
        assertTrue(noSends())
    }

    @Test
    fun sendAgainWhileATurnRunsIsAQueueAddUnderTheSameKey() {
        val (client, key) = givenUp("later then")
        val ws = reconnect(client)
        ws.send(snapshotFrame("s1", 5, runningState()))
        h.serverBarrier(ws)
        client.sendAgain(key)
        val frame = h.expectFrame("queue-add")
        assertEquals(key, (frame["queueId"] as JsonPrimitive).content)
        assertEquals("later then", (frame["text"] as JsonPrimitive).content)
    }

    @Test
    fun aFailedBubbleAndAReconnectSendNothingByThemselves() {
        val (client, _) = givenUp("never on its own")
        val ws = reconnect(client)
        ws.send(snapshotFrame("s1", 5, idleState()))
        h.serverBarrier(ws)
        assertTrue(noSends())
        assertEquals(1, client.failedSends.value.size)
    }

    @Test
    fun theServersAckOfTheOriginalKeyClearsThePendingBubbleWithoutASecondOne() {
        val (client, key) = givenUp("it did land")
        val ws = reconnect(client)
        ws.send(snapshotFrame("s1", 5, idleState()))
        h.serverBarrier(ws)
        client.sendAgain(key)
        h.expectFrame("send")
        ws.send(turnStartedEvent("s1", "t1", 6, key))
        h.await(client.pendingSends) { it.isEmpty() }
        assertTrue(client.failedSends.value.isEmpty())
    }

    /** tth-87eo: an aged-out attachment message keeps its bytes in memory and so shows Send again (it used to never). */
    @Test
    fun anAgedOutAttachmentMessageOffersSendAgainAndRefilesItsAttachments() {
        val (client, ws) = connected(sweepIntervalMs = 50)
        assertEquals(AttachmentSendResult.Sent, client.sendAttachments("s1", "aged", listOf(picture), null, client.consentOrigin.value))
        sentKey()
        dropLink(client, ws)
        h.now.addAndGet(Web.MAX_AGE_MS.toLong())
        val failed = h.await(client.failedSends) { it.isNotEmpty() }.single()
        assertEquals(true, failed.canSendAgain)
        client.sendAgain(failed.key)
        h.await(client.pendingSends) { rows -> rows.any { it.key == failed.key && it.attachmentCount == 1 } }
        assertTrue(client.failedSends.value.isEmpty())
    }

    // --- the pure record (use-tether.ts :450-471) ----------------------------------------------

    @Test
    fun recordFailedKeepsTheFirstCopyOfAKeyAndTheNewestThirty() {
        var store = PendingInput.emptyStore()
        for (i in 0 until 40) store = PendingInput.addRecord(store, "k$i", PendingInput.KIND_SEND, "s1", "t$i", 1L).store
        val records = store.records
        var failed = PendingInput.recordFailed(emptyList(), records.take(1), FailedSendReason.Link)
        failed = PendingInput.recordFailed(failed, records.take(1), FailedSendReason.Expired)
        assertEquals(listOf(FailedSendReason.Link), failed.map { it.reason })
        failed = PendingInput.recordFailed(failed, records.drop(1), FailedSendReason.Expired)
        assertEquals(MAX_FAILED_SENDS, failed.size)
        assertEquals((10 until 40).map { "k$it" }, failed.map { it.key })
        assertTrue(PendingInput.recordFailed(failed, emptyList(), FailedSendReason.Expired) === failed)
    }
}

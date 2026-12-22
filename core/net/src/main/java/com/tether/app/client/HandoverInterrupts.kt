package com.tether.app.client

import com.tether.app.protocol.model.SessionProjection

/**
 * ta-dznd (owner C18): the second half of "Interrupt and hand over" (use-tether.ts handoverInterruptRef and its effect).
 * The press is a plain settings `handover-request`; once the source's queue shows the instruction row while the turn that
 * was running at the press still runs, the queue's "Interrupt and send" names that row, once. The wish is forgotten after
 * [EXPIRY_MS] or when that turn ends: the handover then waits for the turn end, as a plain one does. In memory only.
 * Not thread-safe; the view model calls it from the main scope.
 */
class HandoverInterrupts {
    private data class Wish(val turnId: String, val origin: String?, val at: Long)

    /** One `interrupt` to send, bound to the turn and the server the press was made on. */
    data class Send(val sessionId: String, val queueId: String, val turnId: String, val origin: String?)

    private val wishes = LinkedHashMap<String, Wish>()

    fun arm(sessionId: String, turnId: String, origin: String?, now: Long) {
        wishes[sessionId] = Wish(turnId, origin, now)
    }

    fun forget(sessionId: String) {
        wishes.remove(sessionId)
    }

    fun clear() = wishes.clear()

    /** What [projections] calls for now. A wish returned here is spent: it is never sent twice. */
    fun step(projections: Map<String, SessionProjection>, now: Long): List<Send> {
        if (wishes.isEmpty()) return emptyList()
        val out = mutableListOf<Send>()
        val iterator = wishes.entries.iterator()
        while (iterator.hasNext()) {
            val (sessionId, wish) = iterator.next()
            val projection = projections[sessionId]
            if (now - wish.at > EXPIRY_MS || projection?.activeTurnId != wish.turnId) {
                iterator.remove()
                continue
            }
            val row = projection.queuedMessages.firstOrNull { it.isHandoverRequest && !it.held } ?: continue
            iterator.remove()
            out += Send(sessionId, row.queueId, wish.turnId, wish.origin)
        }
        return out
    }

    companion object {
        const val EXPIRY_MS = 30_000L
    }
}

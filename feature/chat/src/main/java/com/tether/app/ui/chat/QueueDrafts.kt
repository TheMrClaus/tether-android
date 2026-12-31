package com.tether.app.ui.chat

import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * GH #350: what the operator typed in a waiting message's sheet and has not sent or thrown away. It lives outside the sheet,
 * because an archive takes the sheet away with the composer. By queue id; held for the process only.
 */
@Stable
internal class QueueDrafts {
    private val typed = mutableStateMapOf<String, Pair<String, String>>()

    fun keep(sessionId: String, queueId: String, text: String) {
        typed[queueId] = sessionId to text
    }

    fun drop(queueId: String) {
        typed.remove(queueId)
    }

    fun text(queueId: String): String? = typed[queueId]?.second

    /** (queue id, typed text) of one chat. */
    fun of(sessionId: String): List<Pair<String, String>> = typed.entries.filter { it.value.first == sessionId }.map { it.key to it.value.second }
}

/** One per process by default, so a rotation or a session switch does not lose it. */
internal val LocalQueueDrafts = staticCompositionLocalOf { QueueDrafts() }

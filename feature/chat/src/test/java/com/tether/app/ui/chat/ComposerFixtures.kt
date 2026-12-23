package com.tether.app.ui.chat

import com.tether.app.ui.theme.VisualStyle
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import com.tether.app.protocol.model.AgentSession
import com.tether.app.protocol.AgentEvent
import com.tether.app.protocol.reduce.ev
import com.tether.app.protocol.reduce.evNullTurn
import com.tether.app.ui.theme.LocalReducedMotion
import com.tether.app.ui.theme.TetherSkin
import com.tether.app.ui.theme.TetherTheme
import kotlinx.serialization.json.put

/**
 * T7.1: composer fixtures folded by the real v128 reducer, mirroring the S0.4 web scenarios the
 * composer appears in: `idle-session` (an idle Claude session, empty draft) and `streaming` (a
 * turn running for 9 minutes with 960 live tokens — the web shot reads "Working… 9m · 960
 * tokens"). The queue state adds two `queued_message_added` events, the second with
 * `flushMode: "next-call"` (issue #183), as the wire corpus's queue scenario sends them.
 */
object ComposerFixtures {
    const val SESSION_ID = "sess-0001"
    const val T_START = ChatFixtures.T_STREAM

    /** The event-anchored "now" of the busy shots: 9 minutes into the run. */
    const val BUSY_NOW = T_START + 9 * 60_000L

    val session: AgentSession = AgentSession(
        id = SESSION_ID, provider = "claude", name = "Run the tests", cwd = "/w", status = "ready",
        startedAt = T_START, updatedAt = T_START, historyId = "h-1",
    )

    val idle: ChatFixtures.Folded get() = ChatFixtures.idle

    private val busyEvents = arrayOf(
        ev("turn_started", "t1", ts = T_START) { put("idempotencyKey", "k-t1") },
        ev("user_message_accepted", "t1", ts = T_START) { put("text", "Run the test suite and tell me what fails.") },
        ev("token_progress", "t1", ts = T_START) { put("tokens", 960) },
    )

    val busy: ChatFixtures.Folded by lazy { ChatFixtures.fold(*busyEvents) }

    val queued: ChatFixtures.Folded by lazy {
        ChatFixtures.fold(
            *busyEvents,
            ev("queued_message_added", null, ts = T_START) {
                put("queueId", "parity-queue-1")
                put("text", "Then fix the snapshot test and rerun only that suite.")
            },
            ev("queued_message_added", null, ts = T_START) {
                put("queueId", "parity-queue-2")
                put("text", "Also bump the changelog.")
                put("flushMode", "next-call")
            },
        )
    }

    /** ta-ceo: when the deferred message of [deferred] was queued: 7 minutes before [BUSY_NOW]. */
    const val QUEUED_AT = T_START + 2 * 60_000L

    /**
     * ta-ceo (issue #229): turn t1 owns live work — [tools] running Bash calls and [background] live
     * background tasks — and the operator's message waits behind it as `next-call`, journal-stamped
     * at [queuedAt] (null: an unstamped, pre-v136 row). The web's #229 example is "7 background tasks
     * live"; the default is one running tool and seven tasks.
     */
    fun deferred(tools: Int = 1, background: Int = 7, queuedAt: Long? = QUEUED_AT, turnId: String = "t1"): ChatFixtures.Folded = ChatFixtures.fold(
        ev("turn_started", turnId, ts = T_START) { put("idempotencyKey", "k-$turnId") },
        ev("user_message_accepted", turnId, ts = T_START) { put("text", "Run the test suite and tell me what fails.") },
        ev("token_progress", turnId, ts = T_START) { put("tokens", 960) },
        *liveWork(turnId, tools, background),
        ev("queued_message_added", null, ts = queuedAt) {
            put("queueId", "parity-queue-2")
            put("text", "Also bump the changelog.")
            put("flushMode", "next-call")
        },
    )

    /** One queued row for [delivery]; [held] marks it via `queued_message_updated` as the server does. */
    data class QueueSpec(
        val id: String,
        val text: String = "Message $id",
        val held: Boolean = false,
        val reason: String? = null,
        val origin: String? = null,
        val kind: String? = null,
        val attachmentIds: List<String>? = null,
        val flushMode: String? = null,
    )

    /**
     * Delivery (spec §1): turn [turnId] owns [tools] running Bash calls and [background] background tasks, [rows] wait in the
     * queue (journal order), and [steered] texts were already delivered INTO the turn (`queued_message_delivered`, steer).
     */
    fun delivery(
        vararg rows: QueueSpec,
        tools: Int = 1,
        background: Int = 0,
        turnId: String = "t1",
        steered: List<String> = emptyList(),
    ): ChatFixtures.Folded = ChatFixtures.fold(
        ev("turn_started", turnId, ts = T_START) { put("idempotencyKey", "k-$turnId") },
        ev("user_message_accepted", turnId, ts = T_START) { put("text", "Run the test suite and tell me what fails.") },
        ev("token_progress", turnId, ts = T_START) { put("tokens", 960) },
        *liveWork(turnId, tools, background),
        *steered.mapIndexed { i, text ->
            ev("queued_message_delivered", turnId, ts = T_START + 1_000) { put("queueId", "sent-$i"); put("text", text); put("via", "steer") }
        }.toTypedArray(),
        *rows.flatMap { r ->
            listOfNotNull(
                ev("queued_message_added", null, ts = T_START) {
                    put("queueId", r.id)
                    put("text", r.text)
                    r.origin?.let { put("origin", it) }
                    r.kind?.let { put("noticeKind", it) }
                    r.flushMode?.let { put("flushMode", it) }
                    r.attachmentIds?.let { ids -> put("attachmentIds", kotlinx.serialization.json.buildJsonArray { ids.forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) } }) }
                },
                if (r.held) {
                    evNullTurn("queued_message_updated") {
                        put("queueId", r.id); put("text", r.text); put("held", true)
                        r.reason?.let { put("heldReason", it) }
                    }
                } else null,
            )
        }.toTypedArray(),
    )

    private fun liveWork(turnId: String, tools: Int, background: Int): Array<AgentEvent> = buildList {
        repeat(tools) { i ->
            add(ev("tool_start", turnId, ts = T_START) { put("toolId", "tool-$turnId-$i"); put("name", "Bash"); put("input", kotlinx.serialization.json.buildJsonObject { put("command", "npm test") }) })
        }
        repeat(background) { i ->
            add(evNullTurn("task_started", ts = T_START) { put("taskId", "task-$turnId-$i"); put("taskType", "local_agent") })
        }
    }.toTypedArray()

    /**
     * T15.6 (v133, tests/queued-message.test.mjs): the queue folded from a legacy (origin-less)
     * draft, Tether's system notices of every kind, and the operator's own. Only the legacy and
     * the operator's rows are his; the web composer lists nothing else.
     */
    val mixedOrigins: ChatFixtures.Folded by lazy {
        ChatFixtures.fold(
            *busyEvents,
            ev("queued_message_added", null, ts = T_START) {
                put("queueId", "legacy")
                put("text", "Then fix the snapshot test and rerun only that suite.")
            },
            *systemNotices(),
            ev("queued_message_added", null, ts = T_START) {
                put("queueId", "user")
                put("text", "Also bump the changelog.")
                put("origin", "user")
            },
        )
    }

    /** T15.6: a queue holding nothing but Tether's notices (hostile text included). */
    val systemOnly: ChatFixtures.Folded by lazy { ChatFixtures.fold(*busyEvents, *systemNotices()) }

    private fun systemNotices() = arrayOf(
        ev("queued_message_added", null, ts = T_START) {
            put("queueId", "run")
            put("text", "SYSTEM spawn notice \u202Egnp.exe <b>x</b>")
            put("origin", "system")
            put("noticeKind", "spawn")
        },
        ev("queued_message_added", null, ts = T_START) {
            put("queueId", "cmd")
            put("text", "SYSTEM command notice")
            put("origin", "system")
            put("noticeKind", "command")
        },
        ev("queued_message_added", null, ts = T_START) {
            put("queueId", "cont")
            put("text", "SYSTEM continuation notice")
            put("origin", "system")
            put("noticeKind", "continuation")
        },
    )

    const val DRAFT ="Summarize the failures as a table:\nsuite, test, first error line.\nSkip the passing ones."
}

/** The composer as the shell stacks it under the transcript: full width, content height. */
@Composable
fun ComposerHost(
    skin: TetherSkin,
    width: Dp? = null,
    /** ta-hcps: the visual style, as UiRoot hands it to the theme; [probe] composes inside that theme. */
    style: VisualStyle = VisualStyle.LiquidGlass,
    probe: @Composable () -> Unit = {},
    content: @Composable () -> Unit,
) {
    TetherTheme(choiceFor(skin), style) {
        probe()
        CompositionLocalProvider(LocalReducedMotion provides true) {
            Box((if (width != null) Modifier.width(width) else Modifier.fillMaxWidth()).testTag(ComposerTag)) { content() }
        }
    }
}

const val ComposerTag = "composer-deck"

/** AW.3: [folded] as a server that reported the running CLI's [version] (`cliVersion` on the projection tree; F.1 reads it). */
fun withCliVersion(folded: ChatFixtures.Folded, version: String?): ChatFixtures.Folded =
    if (version == null) folded else folded.copy(tree = folded.tree.put("cliVersion", com.tether.app.protocol.tree.JsStr(version)))

package com.tether.app.protocol.helpers

import com.tether.app.protocol.i18n.tr
import com.tether.app.protocol.i18n.trn

/** Line-for-line port of lib/restart-engine-ui.ts (tether 83ac0ea5): the words and rules of the "Restart engine…" UI. Pure. */
object RestartEngineUi {
    const val RESTART_ENGINE_MIN_PROTOCOL = 158
    const val RESTART_NOTICE_CODE = "engine_restarted"
    val RESTART_ROW_LABEL: String get() = tr("Restart engine…")
    val RESTART_PANEL_HEADING: String get() = tr("Restart this session’s engine?")
    val RESTART_CANCEL_LABEL: String get() = tr("Cancel")
    val RESTART_COMMIT_LABEL: String get() = tr("Restart engine")
    val RESTART_COMMIT_FORCE_LABEL: String get() = tr("Stop turn and restart")
    val RESTART_REFUSAL_LINE: String get() = tr("A turn started. Restarting now stops it.")
    val RESTART_LIVE_LABEL: String get() = tr("Restarting engine…")
    val RESTART_LIVE_FORCE_LABEL: String get() = tr("Stopping the turn, then restarting the engine…")
    val RESTART_NO_REPLY_FLASH: String get() = tr("Restart engine got no reply. If it went through, a notice appears here.")
    val RESTART_NOT_RUNNING_FLASH: String get() = tr("The engine had already stopped. Your next message starts it.")
    val RESTART_BUSY_FLASH: String get() = tr("The engine is starting or stopping. Try Restart engine again in a moment.")
    val RESTART_UNSUPPORTED_FLASH: String get() = tr("Restart engine isn’t available on this server.")
    const val RESTART_DRY_TIMEOUT_MS = 5000L
    const val RESTART_COMMIT_TIMEOUT_MS = 30000L
    const val RESTART_RECHECK_DEBOUNCE_MS = 250L

    data class Counts(val killedSubagents: Int = 0, val killedBackgroundTasks: Int = 0, val killedBackgroundTerminals: Int = 0)

    /** The reply fields the UI reads (a dry or a real `restart_engine_result`). */
    data class Reply(
        val restarted: Boolean = false,
        val reason: String? = null,
        val turnActive: Boolean = false,
        val error: String? = null,
        val counts: Counts = Counts(),
        val dryRun: Boolean = false,
    )

    /** A "Restart engine…" menu row as the menus draw it: [enabled] (not pending, not blocked) and its second [line]. */
    data class MenuRow(val enabled: Boolean, val line: String)

    sealed interface DryView {
        data object Checking : DryView
        data object Unknown : DryView
        data class Ready(val reply: Reply) : DryView
    }

    private fun num(n: Int) = if (n > 0) n else 0
    fun stopTotal(c: Counts): Int = num(c.killedBackgroundTasks) + num(c.killedBackgroundTerminals) + num(c.killedSubagents)

    fun restartItems(c: Counts): String {
        val items = ArrayList<String>(3)
        val tasks = num(c.killedBackgroundTasks)
        val terminals = num(c.killedBackgroundTerminals)
        val subagents = num(c.killedSubagents)
        if (tasks > 0) items += trn(tasks, "{n} background task", "{n} background tasks")
        if (terminals > 0) items += trn(terminals, "{n} background terminal", "{n} background terminals")
        if (subagents > 0) items += trn(subagents, "{n} subagent", "{n} subagents")
        return if (items.size <= 1) items.joinToString("")
        else tr("{head} and {last}", "head" to items.dropLast(1).joinToString(", "), "last" to items.last())
    }

    fun noticeMessage(c: Counts): String {
        val parts = arrayListOf(tr("Engine restarted"))
        val tasks = num(c.killedBackgroundTasks)
        val terminals = num(c.killedBackgroundTerminals)
        val subagents = num(c.killedSubagents)
        if (tasks > 0) parts += trn(tasks, "{n} background task stopped", "{n} background tasks stopped")
        if (terminals > 0) parts += trn(terminals, "{n} background terminal stopped", "{n} background terminals stopped")
        if (subagents > 0) parts += trn(subagents, "{n} subagent stopped", "{n} subagents stopped")
        return parts.joinToString(" · ")
    }

    fun noticeLevel(c: Counts): String = if (stopTotal(c) > 0) "warning" else "info"

    /** A dry run during a turn answers reason "turn active" WITH counts. */
    fun dryFromReply(reply: Reply?): DryView = when {
        reply == null -> DryView.Unknown
        reply.reason == "failed" || reply.error != null -> DryView.Unknown
        else -> DryView.Ready(reply)
    }

    fun dryBlocked(dry: DryView?): String? {
        if (dry !is DryView.Ready) return null
        return if (dry.reply.reason == "not running" || dry.reply.reason == "busy") dry.reply.reason else null
    }

    fun menuLine(dry: DryView?, pending: Boolean = false): String {
        if (pending) return tr("Restarting…")
        if (dry == null || dry is DryView.Checking) return tr("Checking what’s running…")
        if (dry is DryView.Unknown) return tr("Couldn’t check what’s running.")
        val ready = dry as DryView.Ready
        when (dryBlocked(dry)) {
            "not running" -> return tr("Not running. Your next message starts it.")
            "busy" -> return tr("Starting or stopping. Try again in a moment.")
        }
        val items = restartItems(ready.reply.counts)
        return if (ready.reply.turnActive) {
            if (items.isNotEmpty()) tr("Stops the running turn and {items}.", "items" to items) else tr("A turn is running; restarting stops it.")
        } else {
            if (items.isNotEmpty()) tr("Stops {items}.", "items" to items) else tr("No turn or background work running.")
        }
    }

    fun needsForce(dry: DryView?, busy: Boolean): Boolean = busy || (dry is DryView.Ready && dry.reply.turnActive)

    fun commitLabel(force: Boolean): String = if (force) RESTART_COMMIT_FORCE_LABEL else RESTART_COMMIT_LABEL

    fun panelSentence(dry: DryView?, busy: Boolean, spawnedRunning: Int, backgroundCommands: Int = 0, queuedRows: Int = 0): String {
        if (dry == null || dry is DryView.Checking) return tr("Checking what’s running…")
        val turn = needsForce(dry, busy)
        val parts = ArrayList<String>()
        if (turn) parts += tr("Stops the running turn first; it is not sent again. If it hasn’t stopped within 10 seconds, the engine closes anyway.")
        if (dry is DryView.Unknown) {
            parts += tr("Couldn’t check what’s running, so restarting may stop background work.")
        } else {
            val items = restartItems((dry as DryView.Ready).reply.counts)
            if (items.isNotEmpty()) parts += if (turn) tr("Also stops {items}; they won’t report back. The agent is told at your next message.", "items" to items) else tr("Stops {items}; they won’t report back. The agent is told at your next message.", "items" to items)
            else if (!turn) parts += tr("No turn or background work is running.")
        }
        if (num(backgroundCommands) > 0) parts += tr("Your background commands keep running.")
        if (num(queuedRows) > 0) parts += trn(num(queuedRows), "Your queued message goes after the restart.", "Your queued messages go after the restart.")
        val spawned = num(spawnedRunning)
        if (spawned > 0) parts += trn(spawned, "{n} spawned agent keeps running.", "{n} spawned agents keep running.")
        parts += tr("Same session and history; your next message reopens the engine.")
        return parts.joinToString(" ")
    }

    /** `data-loses`: a turn running, anything to stop, or an unknown preview. */
    fun loses(dry: DryView?, busy: Boolean): Boolean = when {
        dry == null || dry is DryView.Checking -> false
        dry is DryView.Unknown -> true
        else -> needsForce(dry, busy) || stopTotal((dry as DryView.Ready).reply.counts) > 0
    }

    /** No row = a permanent impossibility; [serverProtocol] null = unknown (the web passes none). */
    fun rowFacts(persistentSessions: Boolean, readOnly: Boolean, runtimeArchived: Boolean, handedOff: Boolean, serverProtocol: Int? = null): Boolean {
        if (!persistentSessions || readOnly || runtimeArchived || handedOff) return false
        return serverProtocol == null || serverProtocol >= RESTART_ENGINE_MIN_PROTOCOL
    }

    fun replyFlash(reply: Reply): String? {
        if (reply.restarted) return null
        if (reply.reason == "turn active") return null
        if (reply.reason == "not running") return RESTART_NOT_RUNNING_FLASH
        if (reply.reason == "busy") return RESTART_BUSY_FLASH
        val error = reply.error?.replace(Regex("\\s+"), " ")?.trim()?.takeIf { it.isNotEmpty() } ?: tr("the engine did not close.")
        return tr("Restart engine failed: {error}", "error" to error)
    }
}

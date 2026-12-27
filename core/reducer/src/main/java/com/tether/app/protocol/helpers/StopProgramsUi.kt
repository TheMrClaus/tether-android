package com.tether.app.protocol.helpers

import com.tether.app.protocol.ServerMessage.StopSessionProgramsResult
import com.tether.app.protocol.StopProgram
import com.tether.app.protocol.StopProgramId
import com.tether.app.protocol.i18n.perLanguage
import com.tether.app.protocol.i18n.tr
import com.tether.app.protocol.i18n.trn

/**
 * W122 DMN-4A (AND-122): the pure copy + state rules of "Stop programs this session started…", ported from tether lib/stop-programs-ui.ts
 * (bk/w122-int e777c7dd). No I/O, no Compose, no clock (the caller passes `now`). The server owns every decision; this turns its
 * `stop_session_programs_result` replies into the confirm's state and words. The ONE source of these strings on Android.
 */
object StopProgramsUi {
    /** The first protocol that knows the stop-session-programs frame (the row and the send are gated on it). */
    const val STOP_PROGRAMS_MIN_PROTOCOL = 193

    /** A dry run with no reply within this window is the error state. */
    const val STOP_PROGRAMS_DRY_TIMEOUT_MS = 5_000L

    /** A commit with no reply within this window is the no-reply state; the client never re-sends. */
    const val STOP_PROGRAMS_COMMIT_TIMEOUT_MS = 30_000L

    /** The server lists at most this many programs; the rest are counted in `total`. */
    const val STOP_PROGRAMS_SHOWN_MAX = 100

    val ROW_LABEL: String get() = tr("Stop programs this session started…")
    val ROW_LINE: String get() = tr("Shows each one before anything stops.")
    val TITLE: String get() = tr("Stop programs this session started?")
    val TITLE_EMPTY: String get() = tr("Nothing to stop")
    val TITLE_CUSTOM_LAUNCH: String get() = tr("Can’t list these programs yet")
    val TITLE_DONE: String get() = tr("Programs stopped")
    val TITLE_PARTIAL: String get() = tr("Some programs are still running")
    val TITLE_ERROR: String get() = tr("Couldn’t check what’s running")
    val TITLE_BUSY: String get() = tr("Busy with another stop")
    val TITLE_STOP_FAILED: String get() = tr("Couldn’t finish stopping")
    val CHECKING: String get() = tr("Checking what’s running…")
    val ENGINE_LINE: String get() = tr("The agent’s engine closes first. Your next message starts it again.")
    val TURN_LINE: String get() = tr("A turn is running. Stopping ends the turn first; it is not sent again.")
    val TURN_STARTED_LINE: String get() = tr("A turn started. Stopping now ends it too.")
    val EMPTY_BODY: String get() = tr("Nothing this session started is still running.")
    val EMPTY_RESTART_HINT: String get() = tr("To restart the agent’s engine, use Restart engine.")
    val CUSTOM_LAUNCH_BODY: String get() = tr("This session was started by a custom launch command, so Tether can’t list the programs it started yet. Nothing was stopped.")
    val CANCEL: String get() = tr("Cancel")
    val CLOSE: String get() = tr("Close")
    val DONE_KEY: String get() = tr("Done")
    val RECHECK_KEY: String get() = tr("Check again")
    val RETRY_KEY: String get() = tr("Try again")
    val COMMIT_LIVE: String get() = tr("Stopping…")
    val COMMIT_IDLE: String get() = tr("Stop programs")
    val ERROR_BODY: String get() = tr("Tether couldn’t read this session’s programs. Nothing was stopped.")
    val NO_REPLY: String get() = tr("Got no reply. If it went through, Check again shows what is left.")
    val REFUSED_OWNER: String get() = tr("Only the owner of this console can stop a session’s programs.")
    val UNAVAILABLE: String get() = tr("This server can’t list a session’s programs (it needs Linux with systemd).")
    val BUSY: String get() = tr("This session is still busy with another stop or a restart, so nothing new was stopped. Check again in a moment to see what is left.")
    val STOP_FAILED_BODY: String get() = tr("Something went wrong while stopping. Some programs may have stopped; Check again shows what is left.")

    /** The server lines the confirm may show as they are (Tether's own words); any other `error` text is replaced by the standard body. */
    val SERVER_LINES: Set<String> = setOf("Nothing was listed to stop.")

    val FAIL_REASON: Map<String, String> by perLanguage {
        mapOf(
            "refused" to tr("The system would not let Tether stop it."),
            "timeout" to tr("It did not stop in time."),
            "other" to tr("Couldn’t stop it."),
        )
    }

    fun failReasonLine(reason: String?): String = FAIL_REASON[reason] ?: FAIL_REASON.getValue("other")

    /** none = idle at list time; running = the list said a turn runs; started = the server refused a commit because a turn started. */
    enum class Turn { None, Running, Started }

    sealed interface View {
        data object Checking : View
        data class Listed(val programs: List<StopProgram>, val moreIds: List<StopProgramId>, val total: Int, val engineWarm: Boolean, val turn: Turn) : View
        data class Empty(val engineWarm: Boolean, val customLaunch: Boolean) : View
        data class Stopping(val programs: List<StopProgram>, val moreIds: List<StopProgramId>, val total: Int, val engineWarm: Boolean, val turn: Turn) : View
        data object Busy : View
        data class StopFailed(val message: String) : View
        data class Done(val stopped: Int, val engineWarm: Boolean, val newSince: Int) : View
        data class Partial(val stopped: Int, val total: Int, val stillRunning: List<StopProgram>, val newSince: Int) : View
        data object NoReply : View
        data class Error(val message: String) : View
        data class Refused(val message: String) : View
    }

    /** The commit the danger key sends: exactly the counted identities (shown rows + moreIds); `force` only when a turn line showed. */
    data class Commit(val force: Boolean, val expect: List<StopProgramId>)

    private fun count(value: Int?): Int = if (value != null && value > 0) value else 0
    private fun oneLine(text: String?): String = text?.replace(Regex("\\s+"), " ")?.trim().orEmpty()

    private fun listedView(reply: StopSessionProgramsResult, turn: Turn): View {
        val programs = reply.programs
        if (programs.isEmpty()) return View.Empty(reply.engineWarm, reply.customLaunch)
        val moreIds = reply.moreIds.orEmpty()
        return View.Listed(programs, moreIds, maxOf(count(reply.total), programs.size + moreIds.size), reply.engineWarm, turn)
    }

    /** The row is offered for every row backed by a Tether session on a server that knows the frame (null = not known yet: hidden). */
    fun rowAvailable(hasLive: Boolean, serverProtocol: Int?): Boolean = hasLive && serverProtocol != null && serverProtocol >= STOP_PROGRAMS_MIN_PROTOCOL

    /** A server `error` line as shown: only one of Tether's own lines ([SERVER_LINES]), else [fallback]. */
    fun serverLine(error: String?, fallback: String): String {
        val line = oneLine(error)
        return if (line in SERVER_LINES) line else fallback
    }

    private fun refusalView(reply: StopSessionProgramsResult, commit: Boolean): View? {
        if (reply.reason == "not_owner") return View.Refused(REFUSED_OWNER)
        if (reply.reason == "unavailable") return View.Refused(UNAVAILABLE)
        if (reply.reason == "busy") return View.Busy
        if (reply.reason == "failed" || (reply.error != null && reply.reason != "turn active")) {
            return if (commit) View.StopFailed(serverLine(reply.error, STOP_FAILED_BODY)) else View.Error(serverLine(reply.error, ERROR_BODY))
        }
        return null
    }

    /** A dry-run reply (null = none within [STOP_PROGRAMS_DRY_TIMEOUT_MS], or the frame could not be sent) as the confirm's view. */
    fun fromDry(reply: StopSessionProgramsResult?): View {
        if (reply == null) return View.Error(ERROR_BODY)
        refusalView(reply, commit = false)?.let { return it }
        return listedView(reply, if (reply.turnActive) Turn.Running else Turn.None)
    }

    fun commitOf(view: View): Commit? {
        if (view !is View.Listed) return null
        return Commit(force = view.turn != Turn.None, expect = view.programs.map { it.id } + view.moreIds)
    }

    fun stopping(view: View): View = if (view is View.Listed) View.Stopping(view.programs, view.moreIds, view.total, view.engineWarm, view.turn) else view

    /**
     * A commit reply (null = none within [STOP_PROGRAMS_COMMIT_TIMEOUT_MS]) from the stopping view. "turn active": nothing stopped; the
     * confirm goes back to its list (the server's fresh one) with the turn-started line, and only another press of the danger key stops.
     */
    fun fromCommit(view: View, reply: StopSessionProgramsResult?): View {
        if (reply == null) return View.NoReply
        if (reply.reason == "turn active") return listedView(reply, Turn.Started)
        refusalView(reply, commit = true)?.let { return it }
        val engineWarm = if (view is View.Stopping) view.engineWarm else reply.engineWarm
        val stillRunning = reply.stillRunning.orEmpty()
        val stopped = count(reply.stopped)
        val newSince = count(reply.newSince)
        if (stillRunning.isNotEmpty()) return View.Partial(stopped, maxOf(count(reply.total), stopped + stillRunning.size), stillRunning, newSince)
        return View.Done(stopped, engineWarm, newSince)
    }

    fun commitLabel(n: Int, turn: Turn): String {
        return if (turn == Turn.None) trn(n, "Stop {n} program", "Stop {n} programs")
        else trn(n, "Stop turn and {n} program", "Stop turn and {n} programs")
    }

    fun lead(name: String): String = tr("{name} started these programs and they are still running. Stopping ends each one now; anything it had not saved is lost.", "name" to name)

    fun listLabel(total: Int): String = tr("Programs that will stop ({total})", "total" to total)

    fun moreRow(n: Int): String = tr("…and {n} more, also stopped", "n" to n)

    fun countSentence(total: Int): String = trn(total, "{n} program will stop.", "{n} programs will stop.")

    fun liveStatus(n: Int, engineWarm: Boolean): String =
        if (engineWarm) trn(n, "Closing the engine, then stopping {n} program…", "Closing the engine, then stopping {n} programs…")
        else trn(n, "Stopping {n} program…", "Stopping {n} programs…")

    fun doneBody(stopped: Int, engineWarm: Boolean): String =
        if (engineWarm) {
            trn(stopped, "Stopped {n} program. The agent’s engine is closed; your next message starts it again.", "Stopped {n} programs. The agent’s engine is closed; your next message starts it again.")
        } else {
            trn(stopped, "Stopped {n} program.", "Stopped {n} programs.")
        }

    fun partialBody(stopped: Int, total: Int): String = tr("Stopped {stopped} of {total}. These are still running:", "stopped" to stopped, "total" to total)

    fun newSinceLine(n: Int): String =
        trn(n, "{n} program started after the list was shown and kept running. Check again to see it.", "{n} programs started after the list was shown and kept running. Check again to see them.")

    fun emptyBody(customLaunch: Boolean, engineWarm: Boolean, restartAvailable: Boolean): String {
        if (customLaunch) return CUSTOM_LAUNCH_BODY
        return if (engineWarm && restartAvailable) "$EMPTY_BODY $EMPTY_RESTART_HINT" else EMPTY_BODY
    }

    fun title(view: View): String = when (view) {
        is View.Empty -> if (view.customLaunch) TITLE_CUSTOM_LAUNCH else TITLE_EMPTY
        View.Busy -> TITLE_BUSY
        is View.StopFailed -> TITLE_STOP_FAILED
        is View.Done -> TITLE_DONE
        is View.Partial -> TITLE_PARTIAL
        is View.Error, is View.Refused -> TITLE_ERROR
        else -> TITLE
    }

    /** The body line under the title (null = none), and the polite status announced for the state. */
    fun lead(view: View, name: String, restartAvailable: Boolean): String? = when (view) {
        View.Checking -> null
        is View.Listed, is View.Stopping -> lead(name)
        is View.Empty -> emptyBody(view.customLaunch, view.engineWarm, restartAvailable)
        is View.Done -> doneBody(view.stopped, view.engineWarm)
        is View.Partial -> partialBody(view.stopped, view.total)
        View.NoReply -> NO_REPLY
        View.Busy -> BUSY
        is View.Error -> view.message
        is View.Refused -> view.message
        is View.StopFailed -> view.message
    }

    fun status(view: View, name: String, restartAvailable: Boolean): String {
        val base = when (view) {
            View.Checking -> CHECKING
            is View.Listed -> countSentence(view.total)
            is View.Stopping -> liveStatus(view.total, view.engineWarm)
            else -> lead(view, name, restartAvailable).orEmpty()
        }
        val newSince = newSinceOf(view)
        return if (newSince > 0) "$base ${newSinceLine(newSince)}" else base
    }

    fun newSinceOf(view: View): Int = when (view) {
        is View.Done -> view.newSince
        is View.Partial -> view.newSince
        else -> 0
    }

    /** `pid 48213 · started 2 h ago` (the start is left out without a startedAt). */
    fun meta(program: StopProgram, now: Long): String {
        val parts = mutableListOf("pid ${program.pid}")
        program.startedAt?.let { parts += tr("started {ago}", "ago" to ago(now - it)) }
        return parts.joinToString(" · ")
    }

    private fun ago(ms: Long): String {
        val minutes = maxOf(0L, ms) / 60_000L
        if (minutes < 1) return tr("just now")
        if (minutes < 60) return tr("{minutes} min ago", "minutes" to minutes)
        val hours = minutes / 60
        if (hours < 48) return tr("{hours} h ago", "hours" to hours)
        return tr("{days} days ago", "days" to (hours / 24))
    }

    /** The program name (the first word) and the rest of a command, for the heavier first-word span. Blank first word: no split. */
    fun splitCommand(command: String): Pair<String, String>? {
        val m = Regex("^(\\S+)([\\s\\S]*)$").find(command) ?: return null
        return m.groupValues[1] to m.groupValues[2]
    }
}

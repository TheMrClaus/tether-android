package com.tether.app.protocol.helpers

import com.tether.app.protocol.fold.truthy
import com.tether.app.protocol.i18n.perLanguage
import com.tether.app.protocol.i18n.tr
import com.tether.app.protocol.model.AgentSession
import com.tether.app.protocol.model.SessionActivity
import com.tether.app.protocol.tree.JsNum
import com.tether.app.protocol.tree.JsStr
import com.tether.app.protocol.tree.JsValue

/**
 * W126: the one client rule for the state a session is SHOWN and counted in, ported from tether lib/session-display.ts. Pure; the
 * clock is a parameter. The server's `activity` is read when present; an older server sends none and `status` decides alone.
 * `status` keeps meaning "a turn is open": the chat and the seen marks go on reading it directly.
 */
object SessionDisplayRule {
    enum class State { Waiting, Active, Background, Failed, Ready, Exited }

    /** [reason] is set on [State.Failed] only. [working] = what the Active filter keeps; never on Failed. */
    data class Display(val state: State, val reason: String? = null, val working: Boolean = false, val archived: Boolean = false)

    val BACKGROUND_WORD: String get() = tr("Working in background")
    val FAILED_WORD: String get() = tr("Failed")

    /** The web's `navigation.overviewCard.*` words. A plain turn error has none: it is just "Failed". */
    private val REASON_WORDS: Map<String, String> by perLanguage {
        mapOf(
            "auth" to tr("Signed out"),
            "rate_limit" to tr("Rate limited"),
            "outcome_unknown" to tr("Outcome unknown"),
            "interrupted" to tr("Interrupted"),
        )
    }

    /**
     * [movedOn]: handed off or archived, so it never reads Failed (the server may still say failed). [archived]: with nothing
     * running it reads Archived, never Ready or Ended (GH #350).
     */
    fun display(status: String?, activity: SessionActivity?, movedOn: Boolean, now: Long, archived: Boolean = false): Display {
        if (status == "exited") return Display(State.Exited, archived = archived)
        if (status == "waiting" || activity?.state == SessionActivity.NEEDS_YOU) return Display(State.Waiting, working = true)
        if (status == "active") return Display(State.Active, working = true)
        val agents = (activity?.agents ?: 0) > 0
        val until = activity?.until
        if (!movedOn && activity?.state == SessionActivity.FAILED && !(until != null && until <= now)) {
            return Display(State.Failed, reason = activity.reason)
        }
        if (activity?.state == SessionActivity.RUNNING || agents) return Display(State.Background, working = true)
        return Display(State.Ready, archived = archived)
    }

    /** [display] over a wire session row. */
    fun of(session: AgentSession, now: Long): Display = display(
        status = session.status,
        activity = session.sessionActivity,
        movedOn = !session.handedOffTo.isNullOrEmpty() || session.runtimeArchived,
        now = now,
        archived = session.runtimeArchived,
    )

    /** `live.activity` of a sidebar row, read as tolerantly as [SessionActivity.of]. */
    fun activityOf(live: JsValue?): SessionActivity? {
        val raw = live["activity"]
        val state = (raw["state"] as? JsStr)?.value?.takeIf {
            it == SessionActivity.NEEDS_YOU || it == SessionActivity.RUNNING || it == SessionActivity.FAILED || it == SessionActivity.READY
        } ?: return null
        val since = (raw["since"] as? JsNum)?.value ?: return null
        return SessionActivity(
            state,
            since.toLong(),
            (raw["reason"] as? JsStr)?.value,
            (raw["agents"] as? JsNum)?.value?.toInt() ?: 0,
            (raw["until"] as? JsNum)?.value?.toLong(),
        )
    }

    /** [display] over a sidebar row's `live`. */
    fun of(live: JsValue?, now: Long): Display = display(
        status = (live["status"] as? JsStr)?.value,
        activity = activityOf(live),
        movedOn = truthy(live["handedOffTo"]) || truthy(live["runtimeArchived"]),
        now = now,
        archived = truthy(live["runtimeArchived"]),
    )

    /** The words of the states `status` cannot say; null = the status word ([Format.statusCopy]) stands. */
    fun words(display: Display): String? = if (display.archived) tr("Archived", ctx = "state") else when (display.state) {
        State.Background -> BACKGROUND_WORD
        State.Failed -> REASON_WORDS[display.reason]?.let { "$FAILED_WORD · $it" } ?: FAILED_WORD
        else -> null
    }

    /** A turn failure wears the danger tone, every other failure the attention one. */
    fun isTurnError(display: Display): Boolean = display.state == State.Failed && display.reason !in REASON_WORDS
}

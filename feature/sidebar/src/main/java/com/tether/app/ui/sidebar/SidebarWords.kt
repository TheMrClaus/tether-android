package com.tether.app.ui.sidebar

import com.tether.app.protocol.i18n.tr
import com.tether.app.protocol.i18n.trn

/** The sidebar's counted and merged sentences, one whole template per case. No Compose: unit-tested on the JVM. */
internal object SidebarWords {
    fun models(count: Int) = trn(count, "{n} model", "{n} models")

    fun matches(count: Int) = trn(count, "{n} match", "{n} matches")

    fun sessions(count: Int) = trn(count, "{n} session", "{n} sessions")

    fun delegates(count: Int) = trn(count, "{n} delegate", "{n} delegates")

    fun hiddenRuns(count: Int) = trn(count, "{n} background CLI run", "{n} background CLI runs")

    fun workspacesOpen(count: Int) = trn(count, "Workspaces, {n} open", "Workspaces, {n} open")

    /** RM:204-212, the menu digest's head; [shown] is the capped count as drawn. */
    fun turnsSinceLeft(turns: Int, shown: String = turns.toString()) =
        trn(turns, "{n} new turn since you left", "{n} new turns since you left", "n" to shown)

    /** The same words as one more part of a row's description. */
    fun alsoTurnsSinceLeft(turns: Int) = trn(turns, ", {n} new turn since you left", ", {n} new turns since you left")

    /** A workspace header's activity part; [offline] counts come from a saved list, so they are what WAS. */
    fun activity(waiting: Int, active: Int, offline: Boolean): String? = when {
        offline && waiting > 0 -> trn(waiting, ", {n} was waiting", ", {n} were waiting")
        offline && active > 0 -> trn(active, ", {n} was active", ", {n} were active")
        waiting > 0 -> trn(waiting, ", {n} waiting", ", {n} waiting")
        active > 0 -> trn(active, ", {n} active", ", {n} active")
        else -> null
    }

    fun switchState(on: Boolean, state: String) =
        if (on) tr("On. {state}", "state" to state) else tr("Off. {state}", "state" to state)
}

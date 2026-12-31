package com.tether.app.ui.chat

import com.tether.app.protocol.helpers.SessionDisplayRule
import com.tether.app.protocol.i18n.tr
import com.tether.app.protocol.model.AgentSession
import com.tether.app.ui.components.FreshnessCopy
import com.tether.app.ui.components.StatusTone
import com.tether.app.ui.components.statusToneOf

/**
 * W126: the words and tone of a session's header badge, phone bar and inspector identity line, by the session list's own rule
 * ([SessionDisplayRule], tether lib/session-display.ts). Offline (not [listLive]) nothing claims to be running: the words say
 * "was" on a still dot; a failure is a past fact and keeps its words.
 */
fun sessionStatusPill(session: AgentSession, listLive: Boolean, now: Long): Pair<String, StatusTone> {
    val display = SessionDisplayRule.of(session, now)
    val words = SessionDisplayRule.words(display)
    // GH #350: a fact that needs no live list, on a still grey dot.
    if (display.archived) return words!! to StatusTone.Exited
    return when (display.state) {
        SessionDisplayRule.State.Background ->
            if (listLive) words!! to StatusTone.Active else tr("Was working in background") to StatusTone.History
        SessionDisplayRule.State.Failed -> words!! to when {
            !listLive -> StatusTone.History
            SessionDisplayRule.isTurnError(display) -> StatusTone.Danger
            else -> StatusTone.Failed
        }
        SessionDisplayRule.State.Waiting -> FreshnessCopy.statusPill("waiting", listLive, null, now)
        SessionDisplayRule.State.Active -> FreshnessCopy.statusPill("active", listLive, null, now)
        // Ready and ended keep the server's own word (one this build does not know included).
        else -> FreshnessCopy.statusPill(session.status, listLive, null, now)
    }
}

/** The tone of the inspector's line, which has no "was" form. */
fun sessionStatusTone(session: AgentSession, now: Long): StatusTone = sessionStatusPill(session, listLive = true, now = now).second

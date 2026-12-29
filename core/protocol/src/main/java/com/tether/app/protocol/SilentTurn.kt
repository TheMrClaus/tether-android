package com.tether.app.protocol

import com.tether.app.protocol.i18n.tr
import com.tether.app.protocol.i18n.trn

/**
 * lib/silent-turn.ts silentNoticeText: the notice for a running turn silent since [since] (the wire's `silentSince`):
 * 30 minutes, then whole hours. A device clock behind the server's never reads under 30 minutes.
 */
fun silentNoticeText(since: Long, now: Long): String {
    val hours = ((now - since) / 3_600_000L).toInt()
    return if (hours < 1) tr("No output for 30 minutes") else trn(hours, "No output for {n} hour", "No output for {n} hours")
}

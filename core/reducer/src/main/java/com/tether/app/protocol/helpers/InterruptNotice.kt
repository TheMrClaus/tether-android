package com.tether.app.protocol.helpers

import com.tether.app.protocol.fold.isNullish
import com.tether.app.protocol.fold.isInteger
import com.tether.app.protocol.fold.jsToString
import com.tether.app.protocol.fold.numberToString
import com.tether.app.protocol.fold.truthy
import com.tether.app.protocol.i18n.perLanguage
import com.tether.app.protocol.i18n.tr
import com.tether.app.protocol.i18n.trn
import com.tether.app.protocol.tree.JsNum
import com.tether.app.protocol.tree.JsStr
import com.tether.app.protocol.tree.JsValue
import java.time.ZoneId

/** T2.2: faithful port of lib/interrupt-notice.mjs (issue #184). The web reads the host zone. */
object InterruptNotice {

    // lib/interrupt-notice.mjs:9
    private val BY_COPY: Map<String, String> by perLanguage {
        mapOf(
            "message-send" to tr("by your message"),
            "operator-stop" to tr("by Stop"),
            "control-api" to tr("by a Control API client"),
            "parent-cancel" to tr("by its parent session"),
            "watchdog" to tr("by the watchdog (no output for too long)"),
            "teardown" to tr("when the session was ended"),
        )
    }

    // lib/interrupt-notice.mjs:18 — zero-padded local HH:MM:SS.
    private fun clockTime(timestamp: JsValue?, zone: ZoneId): String {
        val ts = (timestamp as? JsNum)?.value
        if (ts == null || !ts.isFinite()) return ""
        val date = jsDate(ts, zone) ?: return "NaN:NaN:NaN"
        return "${pad2(date.hour)}:${pad2(date.minute)}:${pad2(date.second)}"
    }

    // lib/interrupt-notice.mjs:33 — "Interrupted at 09:58:53 by your message · 1 tool stopped · …".
    fun interruptedNoticeCopy(notice: JsValue?, zone: ZoneId = ZoneId.systemDefault()): String {
        if (!truthy(notice)) return ""
        val time = clockTime(notice["at"], zone)
        val by = notice["by"].let { if (it == null) null else BY_COPY[jsToString(it)] } ?: ""
        val head = when {
            time.isNotEmpty() && by.isNotEmpty() -> tr("Interrupted at {time} {by}", "time" to time, "by" to by)
            time.isNotEmpty() -> tr("Interrupted at {time}", "time" to time)
            by.isNotEmpty() -> tr("Interrupted {by}", "by" to by)
            else -> tr("Interrupted")
        }
        val parts = mutableListOf(head)
        val tools = notice["stoppedTools"].let { if (isInteger(it)) (it as JsNum).value else 0.0 }
        val background = notice["stoppedBackground"].let { if (isInteger(it)) (it as JsNum).value else 0.0 }
        if (tools > 0) parts.add(trn(tools.toInt(), "{n} tool stopped", "{n} tools stopped", "n" to numberToString(tools)))
        if (background > 0) parts.add(trn(background.toInt(), "{n} background task killed", "{n} background tasks killed", "n" to numberToString(background)))
        return parts.joinToString(" · ")
    }

    // lib/interrupt-notice.mjs:51 — turn_interrupted notices keyed by the turn they explain; latest wins.
    fun interruptNoticesByTurn(notices: JsValue?): Map<String, JsValue> {
        val byTurn = LinkedHashMap<String, JsValue>()
        if (isNullish(notices)) return byTurn
        for (notice in jsIterate(notices)) {
            if (notice["kind"].isStr("turn_interrupted")) {
                val turnId = notice["interruptedTurnId"] as? JsStr ?: continue
                byTurn[turnId.value] = notice!!
            }
        }
        return byTurn
    }
}
